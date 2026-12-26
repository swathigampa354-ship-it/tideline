package app.tideline.cleaner.data.session

import app.tideline.cleaner.data.billing.EntitlementRepository
import app.tideline.cleaner.data.local.db.DecisionDao
import app.tideline.cleaner.data.local.db.DecisionEntity
import app.tideline.cleaner.data.local.db.SessionDao
import app.tideline.cleaner.data.local.db.SessionEntity
import app.tideline.cleaner.data.media.MediaRepository
import app.tideline.cleaner.data.model.MediaItem
import app.tideline.cleaner.data.stats.StatsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/**
 * The keep/delete decision log plus per-scope progress. This is the single source
 * of truth for "what did the user decide" and it is what makes undo and resume
 * reliable across process death.
 */
class SessionRepository(
    private val decisions: DecisionDao,
    private val sessions: SessionDao,
    private val media: MediaRepository,
    private val stats: StatsRepository,
    private val entitlements: EntitlementRepository,
) {

    data class DecisionOutcome(val accepted: Boolean, val limitReached: Boolean, val decision: DecisionEntity?)

    fun scopeKeyFor(categoryKey: String, extra: String? = null): String =
        if (extra.isNullOrBlank()) "cat:$categoryKey" else "cat:$categoryKey:$extra"

    fun monthScopeKey(year: Int, month: Int): String = "month:%04d-%02d".format(year, month)

    suspend fun record(
        item: MediaItem,
        keep: Boolean,
        scopeKey: String,
        categoryKey: String,
        title: String,
        total: Int,
    ): DecisionOutcome = withContext(Dispatchers.IO) {
        val premium = entitlements.isPremium()
        if (!premium) {
            val allowed = entitlements.consumeFreeSwipe()
            if (!allowed) return@withContext DecisionOutcome(false, true, null)
        }
        val entity = DecisionEntity(
            mediaId = item.id,
            scopeKey = scopeKey,
            keep = keep,
            decidedAt = System.currentTimeMillis(),
            sizeBytes = item.sizeBytes,
            isVideo = item.isVideo,
            label = item.name,
        )
        decisions.upsert(entity)
        val existing = sessions.find(scopeKey)
        val reviewed = decisions.count(scopeKey)
        sessions.upsert(
            SessionEntity(
                scopeKey = scopeKey,
                categoryKey = categoryKey,
                title = title,
                total = if ((existing?.total ?: 0) > 0) existing!!.total else total,
                reviewed = reviewed,
                startedAt = existing?.startedAt ?: System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis(),
                completedAt = existing?.completedAt,
            ),
        )
        stats.recordDecision(keep, item.sizeBytes)
        DecisionOutcome(true, false, entity)
    }

    /** Removes the newest decision in this scope and returns it (used for undo). */
    suspend fun undoLast(scopeKey: String): DecisionEntity? = withContext(Dispatchers.IO) {
        val latest = decisions.all(scopeKey).firstOrNull() ?: return@withContext null
        decisions.remove(scopeKey, latest.mediaId)
        val reviewed = decisions.count(scopeKey)
        sessions.updateProgress(scopeKey, reviewed, System.currentTimeMillis())
        stats.recordUndo(latest.keep)
        latest
    }

    suspend fun undo(scopeKey: String, mediaId: Long): Boolean = withContext(Dispatchers.IO) {
        decisions.find(scopeKey, mediaId)?.let {
            decisions.remove(scopeKey, mediaId)
            sessions.updateProgress(scopeKey, decisions.count(scopeKey), System.currentTimeMillis())
            stats.recordUndo(it.keep)
            true
        } ?: false
    }

    suspend fun markKeep(scopeKey: String, mediaId: Long): Boolean = withContext(Dispatchers.IO) {
        val existing = decisions.find(scopeKey, mediaId)
        val item = media.find(mediaId) ?: return@withContext false
        decisions.upsert(
            DecisionEntity(
                mediaId = mediaId,
                scopeKey = scopeKey,
                keep = true,
                decidedAt = System.currentTimeMillis(),
                sizeBytes = item.sizeBytes,
                isVideo = item.isVideo,
                label = item.name,
            ),
        )
        if (existing != null && !existing.keep) stats.recordUndo(false)
        sessions.updateProgress(scopeKey, decisions.count(scopeKey), System.currentTimeMillis())
        true
    }

    suspend fun markDelete(scopeKey: String, mediaId: Long): Boolean = withContext(Dispatchers.IO) {
        val existing = decisions.find(scopeKey, mediaId)
        val item = media.find(mediaId) ?: return@withContext false
        decisions.upsert(
            DecisionEntity(
                mediaId = mediaId,
                scopeKey = scopeKey,
                keep = false,
                decidedAt = System.currentTimeMillis(),
                sizeBytes = item.sizeBytes,
                isVideo = item.isVideo,
                label = item.name,
            ),
        )
        if (existing != null && existing.keep) stats.recordDecision(keep = false, sizeBytes = item.sizeBytes)
        sessions.updateProgress(scopeKey, decisions.count(scopeKey), System.currentTimeMillis())
        true
    }

    fun deletions(scopeKey: String): Flow<List<DecisionEntity>> = decisions.deletions(scopeKey)

    suspend fun deletionItems(scopeKey: String): List<DecisionEntity> = decisions.deletionList(scopeKey)

    suspend fun pendingBytes(scopeKey: String): Long = decisions.pendingBytes(scopeKey)

    suspend fun reviewedCount(scopeKey: String): Int = decisions.count(scopeKey)

    suspend fun decisionIds(scopeKey: String): List<Long> =
        decisions.all(scopeKey).map { it.mediaId }

    suspend fun decidedIds(scopeKey: String): Set<Long> =
        decisions.all(scopeKey).map { it.mediaId }.toSet()

    suspend fun complete(scopeKey: String) =
        sessions.markComplete(scopeKey, System.currentTimeMillis())

    suspend fun clearScope(scopeKey: String) = decisions.clearScope(scopeKey)

    suspend fun clearForMedia(ids: List<Long>) = decisions.clearForMedia(ids)

    fun observeSessions(): Flow<List<SessionEntity>> = sessions.observeAll()

    fun observeUnfinished(): Flow<SessionEntity?> = sessions.observeUnfinished()

    suspend fun unfinishedSession(): SessionEntity? = sessions.mostRecentUnfinished()

    suspend fun session(scopeKey: String): SessionEntity? = sessions.find(scopeKey)

    suspend fun setSessionTotal(scopeKey: String, categoryKey: String, title: String, total: Int) {
        val existing = sessions.find(scopeKey)
        val now = System.currentTimeMillis()
        sessions.upsert(
            SessionEntity(
                scopeKey = scopeKey,
                categoryKey = categoryKey,
                title = title,
                total = total,
                reviewed = existing?.reviewed ?: 0,
                startedAt = existing?.startedAt ?: now,
                updatedAt = now,
                completedAt = existing?.completedAt,
            ),
        )
    }
}

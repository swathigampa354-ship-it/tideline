package app.tideline.cleaner.data.stats

import app.tideline.cleaner.core.Formatters
import app.tideline.cleaner.data.local.db.DailyStatEntity
import app.tideline.cleaner.data.local.db.DecisionDao
import app.tideline.cleaner.data.local.db.HistoryDao
import app.tideline.cleaner.data.local.db.MilestoneEntity
import app.tideline.cleaner.data.local.db.StatsDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

data class ProgressStats(
    val streakDays: Int = 0,
    val reviewedTotal: Int = 0,
    val keptTotal: Int = 0,
    val deletedTotal: Int = 0,
    val bytesRecovered: Long = 0,
    val reviewedThisWeek: Int = 0,
    val reviewedThisMonth: Int = 0,
    val deletedThisWeek: Int = 0,
    val lastCleanupAt: Long = 0,
    val combinedDays: Int = 0,
    val milestones: List<String> = emptyList(),
)

data class CleanupHistoryEntry(
    val id: Long,
    val title: String,
    val deletedCount: Int,
    val failedCount: Int,
    val bytesRecovered: Long,
    val finishedAt: Long,
    val usedTrash: Boolean,
)

/**
 * Local-only statistics. Streak rules: a day counts when at least one decision
 * was made; the streak continues while consecutive days (ending today or
 * yesterday) have activity.
 */
class StatsRepository(
    private val decisions: DecisionDao,
    private val history: HistoryDao,
    private val stats: StatsDao,
) {
    fun observeStats(): Flow<ProgressStats> = combine(
        stats.observeAll(),
        history.observeTotalRecovered(),
        history.observeLastCleanupAt(),
        stats.observeMilestones(),
    ) { daily, recovered, lastCleanup, milestones ->
        val now = System.currentTimeMillis()
        val weekAgo = now - TimeUnit.DAYS.toMillis(7)
        val monthAgo = now - TimeUnit.DAYS.toMillis(30)
        val reviewed = daily.sumOf { it.reviewed }
        val kept = daily.sumOf { it.kept }
        val deleted = daily.sumOf { it.deleted }
        ProgressStats(
            streakDays = streakFrom(daily.map { it.epochDay }),
            reviewedTotal = reviewed,
            keptTotal = kept,
            deletedTotal = deleted,
            bytesRecovered = recovered,
            reviewedThisWeek = daily.filter { epochDayToMillis(it.epochDay) >= weekAgo }.sumOf { it.reviewed },
            reviewedThisMonth = daily.filter { epochDayToMillis(it.epochDay) >= monthAgo }.sumOf { it.reviewed },
            deletedThisWeek = daily.filter { epochDayToMillis(it.epochDay) >= weekAgo }.sumOf { it.deleted },
            lastCleanupAt = lastCleanup ?: 0L,
            combinedDays = daily.count { it.reviewed > 0 },
            milestones = milestones,
        )
    }

    fun observeHistory(limit: Int = 20): Flow<List<CleanupHistoryEntry>> =
        history.observeRecent(limit).map { list ->
            list.map {
                CleanupHistoryEntry(
                    id = it.id,
                    title = it.title,
                    deletedCount = it.deletedCount,
                    failedCount = it.failedCount,
                    bytesRecovered = it.bytesRecovered,
                    finishedAt = it.finishedAt,
                    usedTrash = it.usedTrash,
                )
            }
        }

    fun observeAllHistory(): Flow<List<CleanupHistoryEntry>> =
        history.observeAll().map { list ->
            list.map {
                CleanupHistoryEntry(
                    id = it.id,
                    title = it.title,
                    deletedCount = it.deletedCount,
                    failedCount = it.failedCount,
                    bytesRecovered = it.bytesRecovered,
                    finishedAt = it.finishedAt,
                    usedTrash = it.usedTrash,
                )
            }
        }

    suspend fun recordDecision(keep: Boolean, sizeBytes: Long) = withContext(Dispatchers.IO) {
        val day = Formatters.epochDay()
        val existing = stats.find(day)
        stats.upsert(
            DailyStatEntity(
                epochDay = day,
                reviewed = (existing?.reviewed ?: 0) + 1,
                kept = (existing?.kept ?: 0) + if (keep) 1 else 0,
                deleted = (existing?.deleted ?: 0) + if (keep) 0 else 1,
                bytesRecovered = existing?.bytesRecovered ?: 0L,
            ),
        )
        stats.unlock(MilestoneEntity("first_swipe", System.currentTimeMillis()))
        val total = (existing?.reviewed ?: 0) + 1
        TOTAL_MILESTONES.forEach { (threshold, key) ->
            if (total == threshold) stats.unlock(MilestoneEntity(key, System.currentTimeMillis()))
        }
    }

    /** Undo must not leave inflated streak/stat numbers behind. */
    suspend fun recordUndo(keep: Boolean) = withContext(Dispatchers.IO) {
        val day = Formatters.epochDay()
        val existing = stats.find(day) ?: return@withContext
        stats.upsert(
            existing.copy(
                reviewed = (existing.reviewed - 1).coerceAtLeast(0),
                kept = (existing.kept - if (keep) 1 else 0).coerceAtLeast(0),
                deleted = (existing.deleted - if (keep) 0 else 1).coerceAtLeast(0),
            ),
        )
    }

    suspend fun recordDeletion(bytesRecovered: Long, deletedCount: Int) = withContext(Dispatchers.IO) {
        val day = Formatters.epochDay()
        val existing = stats.find(day)
        if (existing != null) {
            stats.upsert(existing.copy(bytesRecovered = existing.bytesRecovered + bytesRecovered))
        } else {
            stats.upsert(
                DailyStatEntity(
                    epochDay = day,
                    reviewed = 0,
                    kept = 0,
                    deleted = 0,
                    bytesRecovered = bytesRecovered,
                ),
            )
        }
        if (deletedCount >= 100) stats.unlock(MilestoneEntity("cleanup_100", System.currentTimeMillis()))
    }

    suspend fun streakNow(): Int = streakFrom(stats.observeAllSnapshot())

    private suspend fun StatsDao.observeAllSnapshot(): List<Long> =
        since(0L).map { it.epochDay }

    suspend fun loadWeekSeries(days: Int = 7): List<Pair<Long, Int>> = withContext(Dispatchers.IO) {
        val today = Formatters.epochDay()
        val rows = stats.since(today - days).associateBy { it.epochDay }
        (days downTo 0).map { back -> today - back to (rows[today - back]?.reviewed ?: 0) }
    }

    companion object {
        val TOTAL_MILESTONES = mapOf(
            25 to "reviewed_25",
            100 to "reviewed_100",
            500 to "reviewed_500",
            1000 to "reviewed_1000",
            5000 to "reviewed_5000",
        )

        fun epochDayToMillis(epochDay: Long): Long = TimeUnit.DAYS.toMillis(epochDay)

        /**
         * Calculates the run of consecutive active days ending today or
         * yesterday. Missing today shouldn't break a streak built yesterday.
         */
        fun streakFrom(activeDays: Collection<Long>, todayEpochDay: Long = Formatters.epochDay()): Int {
            if (activeDays.isEmpty()) return 0
            val set = activeDays.toHashSet()
            var cursor = when {
                todayEpochDay in set -> todayEpochDay
                (todayEpochDay - 1) in set -> todayEpochDay - 1
                else -> return 0
            }
            var streak = 0
            while (cursor in set) {
                streak++
                cursor--
            }
            return streak
        }
    }
}

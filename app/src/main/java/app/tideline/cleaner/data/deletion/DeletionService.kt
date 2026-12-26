package app.tideline.cleaner.data.deletion

import android.app.PendingIntent
import android.content.ContentResolver
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import app.tideline.cleaner.data.media.MediaSource
import app.tideline.cleaner.data.model.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Everything about deletion lives here so the safety rules are in one auditable
 * place:
 *  - Android 11+: a user-confirmed `MediaStore.createDeleteRequest`, which lets
 *    the platform move files to Trash / Recently deleted.
 *  - Android 8–10: per-item `ContentResolver.delete`, surfacing
 *    RecoverableSecurityException so the caller can show the system prompt.
 *  - We only ever report storage as recovered for files we re-queried and found
 *    genuinely gone.
 */
class DeletionService(
    private val resolver: ContentResolver,
    private val source: MediaSource,
) {

    data class DeletionRequestIds(val ids: List<Long>, val totalBytes: Long)

    data class DeletionReport(
        val requested: Int,
        val deletedIds: List<Long>,
        val failedIds: List<Long>,
        val verifiedBytes: Long,
        val usedTrash: Boolean,
        val failuresArePermissionRelated: Boolean = false,
    ) {
        val deletedCount: Int get() = deletedIds.size
        val failedCount: Int get() = failedIds.size
        val allSucceeded: Boolean get() = failedIds.isEmpty()
    }

    val supportsTrash: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    /**
     * Builds the platform deletion dialog for the given media. Returns null when
     * the platform can't build one (e.g. legacy OS) — callers then fall back to
     * [deleteLegacy].
     */
    fun createSystemDeleteRequest(items: List<MediaItem>): IntentSender? {
        if (items.isEmpty()) return null
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        if (items.size > MAX_SYSTEM_REQUEST) {
            Log.w(TAG, "Request exceeds platform batch size; caller should chunk")
        }
        return runCatching {
            val uris = items.map { it.uri }
            val pending: PendingIntent = MediaStore.createDeleteRequest(resolver, uris)
            pending.intentSender
        }.recoverCatching { t ->
            Log.w(TAG, "createDeleteRequest failed, will fall back", t)
            null
        }.getOrNull()
    }

    /** Explicit Trash placement (Android 11+). Still user-confirmed by the OS. */
    fun createTrashRequest(items: List<MediaItem>): IntentSender? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || items.isEmpty()) return null
        return runCatching {
            MediaStore.createTrashRequest(
                resolver,
                items.map { it.uri },
                true,
            ).intentSender
        }.getOrNull()
    }

    /**
     * Verified re-query after the user accepted the system dialog. Only ids that
     * disappeared count as deleted — this is what makes the "recovered" figure
     * trustworthy.
     */
    suspend fun verifyDeletion(items: List<MediaItem>, usedTrash: Boolean): DeletionReport =
        withContext(Dispatchers.IO) {
            if (items.isEmpty()) {
                return@withContext DeletionReport(0, emptyList(), emptyList(), 0L, usedTrash)
            }
            val deleted = mutableListOf<Long>()
            val failed = mutableListOf<Long>()
            var bytes = 0L
            for (chunk in items.chunked(250)) {
                val ids = chunk.map { it.id }
                val stillThere = runCatching { source.findByIds(ids) }.getOrDefault(emptyList())
                    .map { it.id }.toSet()
                for (item in chunk) {
                    if (item.id in stillThere) failed += item.id else {
                        deleted += item.id
                        bytes += item.sizeBytes
                    }
                }
            }
            DeletionReport(
                requested = items.size,
                deletedIds = deleted,
                failedIds = failed,
                verifiedBytes = bytes,
                usedTrash = usedTrash,
            )
        }

    /**
     * Legacy path (API 26–29). MediaStore requires per-item user consent for
     * files we didn't create, delivered as RecoverableSecurityException.
     */
    suspend fun deleteLegacy(items: List<MediaItem>): LegacyResult = withContext(Dispatchers.IO) {
        val deleted = mutableListOf<Long>()
        val failed = mutableListOf<Long>()
        var pendingSender: IntentSender? = null
        var pendingItems: List<MediaItem> = emptyList()
        for (item in items) {
            try {
                val rows = resolver.delete(item.uri, null, null)
                if (rows > 0) deleted += item.id else failed += item.id
            } catch (se: SecurityException) {
                val recoverable = runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        (se as? android.app.RecoverableSecurityException)?.userAction?.actionIntent?.intentSender
                    } else {
                        null
                    }
                }.getOrNull()
                if (recoverable != null) {
                    pendingSender = recoverable
                    pendingItems = items.dropWhile { it.id != item.id }
                    break
                } else {
                    failed += item.id
                }
            } catch (t: Throwable) {
                Log.w(TAG, "delete failed for ${item.id}", t)
                failed += item.id
            }
        }
        LegacyResult(deleted, failed, pendingSender, pendingItems)
    }

    data class LegacyResult(
        val deletedIds: List<Long>,
        val failedIds: List<Long>,
        val pendingConsent: IntentSender?,
        val pendingItems: List<MediaItem>,
    )

    /**
     * Puts a single item in Trash without the system dialog when the app is the
     * owner of the file (e.g. media it exported). Used by Secret Space when the
     * user moves a file in and we must remove the library copy afterwards.
     */
    suspend fun trashOwned(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val values = android.content.ContentValues().apply {
                    put("is_trashed", 1)
                }
                resolver.update(uri, values, null, null) > 0
            } else {
                resolver.delete(uri, null, null) > 0
            }
        }.getOrDefault(false)
    }

    companion object {
        private const val TAG = "DeletionService"

        /** Android's createDeleteRequest accepts up to 2000 uris per request. */
        const val MAX_SYSTEM_REQUEST = 2000
    }
}

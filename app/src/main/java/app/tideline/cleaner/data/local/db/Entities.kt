package app.tideline.cleaner.data.local.db

import androidx.room.Entity
import androidx.room.Index

/** A keep/delete decision made during a swipe session. */
@Entity(
    tableName = "decisions",
    primaryKeys = ["mediaId", "scopeKey"],
    indices = [Index("scopeKey"), Index("decidedAt")],
)
data class DecisionEntity(
    val mediaId: Long,
    val scopeKey: String,
    val keep: Boolean,
    val decidedAt: Long,
    val sizeBytes: Long,
    val isVideo: Boolean,
    val label: String,
)

/** Progress of one reviewable scope (a month, a category, a duplicate group…). */
@Entity(tableName = "sessions")
data class SessionEntity(
    @androidx.room.PrimaryKey val scopeKey: String,
    val categoryKey: String,
    val title: String,
    val total: Int,
    val reviewed: Int,
    val startedAt: Long,
    val updatedAt: Long,
    val completedAt: Long?,
)

/** One completed deletion run. */
@Entity(tableName = "history")
data class HistoryEntity(
    @androidx.room.PrimaryKey(autoGenerate = true) val id: Long = 0,
    val scopeKey: String,
    val title: String,
    val deletedCount: Int,
    val failedCount: Int,
    val bytesRecovered: Long,
    val finishedAt: Long,
    val usedTrash: Boolean,
)

/** Cached fingerprints so a re-scan only hashes new or changed media. */
@Entity(tableName = "fingerprints")
data class FingerprintEntity(
    @androidx.room.PrimaryKey val mediaId: Long,
    val sizeBytes: Long,
    val dateModifiedMs: Long,
    val fullHash: String?,
    val perceptualHash: Long,
    val width: Int,
    val height: Int,
    val sharpness: Double? = null,
    val luminance: Double? = null,
    val scannedAt: Long,
)

/** Media the user told us to stop suggesting. */
@Entity(tableName = "ignored_suggestions", primaryKeys = ["mediaId", "reason"])
data class IgnoredSuggestionEntity(
    val mediaId: Long,
    val reason: String,
    val ignoredAt: Long,
)

/** Save-for-later list ("keep but don't show me again"). */
@Entity(tableName = "archived")
data class ArchivedEntity(
    @androidx.room.PrimaryKey val mediaId: Long,
    val addedAt: Long,
    val name: String,
)

/** Locally-owned favorite marker (needed pre-Android 11 where MediaStore has no column). */
@Entity(tableName = "local_favorites")
data class LocalFavoriteEntity(
    @androidx.room.PrimaryKey val mediaId: Long,
    val addedAt: Long,
)

@Entity(tableName = "collections")
data class CollectionEntity(
    @androidx.room.PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long,
)

@Entity(tableName = "collection_items", primaryKeys = ["collectionId", "mediaId"])
data class CollectionItemEntity(
    val collectionId: Long,
    val mediaId: Long,
    val addedAt: Long,
)

/** Metadata for a file moved into Secret Space. Ciphertext lives on disk. */
@Entity(tableName = "secret_items")
data class SecretItemEntity(
    @androidx.room.PrimaryKey val id: String,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val addedAt: Long,
    val dateTakenMs: Long,
    val encryptedFileName: String,
    val encryptedThumbName: String?,
    val isVideo: Boolean,
)

/** Resume-able scan bookkeeping (duplicates, blur, …). */
@Entity(tableName = "scan_jobs")
data class ScanJobEntity(
    @androidx.room.PrimaryKey val jobKey: String,
    val status: String,
    val processed: Int,
    val total: Int,
    val updatedAt: Long,
    val lastMediaId: Long,
)

/** Daily counters powering the streak and stats charts. */
@Entity(tableName = "daily_stats")
data class DailyStatEntity(
    @androidx.room.PrimaryKey val epochDay: Long,
    val reviewed: Int,
    val kept: Int,
    val deleted: Int,
    val bytesRecovered: Long,
)

@Entity(tableName = "milestones")
data class MilestoneEntity(
    @androidx.room.PrimaryKey val key: String,
    val unlockedAt: Long,
)

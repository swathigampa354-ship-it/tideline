package app.tideline.cleaner.data.local.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface DecisionDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(decision: DecisionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(decisions: List<DecisionEntity>)

    @Query("SELECT * FROM decisions WHERE scopeKey = :scope AND keep = 0 ORDER BY decidedAt DESC")
    fun deletions(scope: String): Flow<List<DecisionEntity>>

    @Query("SELECT * FROM decisions WHERE scopeKey = :scope AND keep = 0 ORDER BY decidedAt DESC")
    suspend fun deletionList(scope: String): List<DecisionEntity>

    @Query("SELECT * FROM decisions WHERE scopeKey = :scope ORDER BY decidedAt DESC")
    suspend fun all(scope: String): List<DecisionEntity>

    @Query("SELECT * FROM decisions WHERE scopeKey = :scope AND mediaId = :mediaId LIMIT 1")
    suspend fun find(scope: String, mediaId: Long): DecisionEntity?

    @Query("DELETE FROM decisions WHERE scopeKey = :scope AND mediaId = :mediaId")
    suspend fun remove(scope: String, mediaId: Long)

    @Query("DELETE FROM decisions WHERE scopeKey = :scope")
    suspend fun clearScope(scope: String)

    @Query("DELETE FROM decisions WHERE mediaId IN (:ids)")
    suspend fun clearForMedia(ids: List<Long>)

    @Query("SELECT COUNT(*) FROM decisions WHERE scopeKey = :scope")
    suspend fun count(scope: String): Int

    @Query("SELECT COUNT(*) FROM decisions WHERE scopeKey = :scope AND keep = 0")
    suspend fun deleteCount(scope: String): Int

    @Query("SELECT COALESCE(SUM(sizeBytes), 0) FROM decisions WHERE scopeKey = :scope AND keep = 0")
    suspend fun pendingBytes(scope: String): Long

    @Query("SELECT * FROM decisions WHERE keep = 0 ORDER BY decidedAt DESC LIMIT :limit")
    suspend fun recentDeletions(limit: Int): List<DecisionEntity>

    @Query("SELECT COUNT(*) FROM decisions WHERE decidedAt >= :from AND decidedAt < :to")
    suspend fun reviewedBetween(from: Long, to: Long): Int

    @Query("SELECT COUNT(*) FROM decisions WHERE keep = 1 AND decidedAt >= :from AND decidedAt < :to")
    suspend fun keptBetween(from: Long, to: Long): Int

    @Query("SELECT COUNT(*) FROM decisions WHERE keep = 0 AND decidedAt >= :from AND decidedAt < :to")
    suspend fun deletedBetween(from: Long, to: Long): Int

    @Query("SELECT DISTINCT decidedAt FROM decisions ORDER BY decidedAt DESC")
    suspend fun allDecisionTimes(): List<Long>

    @Query("DELETE FROM decisions")
    suspend fun clearAll()
}

@Dao
interface SessionDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(session: SessionEntity)

    @Query("SELECT * FROM sessions WHERE scopeKey = :scope")
    suspend fun find(scope: String): SessionEntity?

    @Query("SELECT * FROM sessions ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<SessionEntity>>

    @Query("SELECT * FROM sessions WHERE completedAt IS NULL AND reviewed > 0 ORDER BY updatedAt DESC LIMIT 1")
    suspend fun mostRecentUnfinished(): SessionEntity?

    @Query("SELECT * FROM sessions WHERE completedAt IS NULL AND reviewed > 0 ORDER BY updatedAt DESC LIMIT 1")
    fun observeUnfinished(): Flow<SessionEntity?>

    @Query("UPDATE sessions SET reviewed = :reviewed, updatedAt = :now WHERE scopeKey = :scope")
    suspend fun updateProgress(scope: String, reviewed: Int, now: Long)

    @Query("UPDATE sessions SET completedAt = :now, updatedAt = :now WHERE scopeKey = :scope")
    suspend fun markComplete(scope: String, now: Long)

    @Query("DELETE FROM sessions")
    suspend fun clearAll()
}

@Dao
interface HistoryDao {
    @Insert
    suspend fun insert(history: HistoryEntity): Long

    @Query("SELECT * FROM history ORDER BY finishedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<HistoryEntity>>

    @Query("SELECT * FROM history ORDER BY finishedAt DESC")
    fun observeAll(): Flow<List<HistoryEntity>>

    @Query("SELECT COALESCE(SUM(bytesRecovered), 0) FROM history")
    fun observeTotalRecovered(): Flow<Long>

    @Query("SELECT COALESCE(SUM(deletedCount), 0) FROM history")
    fun observeTotalDeleted(): Flow<Int>

    @Query("SELECT MAX(finishedAt) FROM history")
    suspend fun lastCleanupAt(): Long?

    @Query("SELECT MAX(finishedAt) FROM history")
    fun observeLastCleanupAt(): Flow<Long?>

    @Query("DELETE FROM history")
    suspend fun clearAll()
}

@Dao
interface FingerprintDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(fingerprint: FingerprintEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(fingerprints: List<FingerprintEntity>)

    @Query("SELECT * FROM fingerprints WHERE mediaId IN (:ids)")
    suspend fun forIds(ids: List<Long>): List<FingerprintEntity>

    @Query("SELECT * FROM fingerprints")
    suspend fun all(): List<FingerprintEntity>

    @Query("SELECT COUNT(*) FROM fingerprints")
    suspend fun count(): Int

    @Query("DELETE FROM fingerprints WHERE mediaId IN (:ids)")
    suspend fun deleteIds(ids: List<Long>)

    @Query("DELETE FROM fingerprints")
    suspend fun clear()
}

@Dao
interface IgnoreDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun ignore(entity: IgnoredSuggestionEntity)

    @Query("SELECT mediaId FROM ignored_suggestions WHERE reason = :reason")
    suspend fun ignoredIds(reason: String): List<Long>

    @Query("SELECT * FROM ignored_suggestions ORDER BY ignoredAt DESC")
    fun observeAll(): Flow<List<IgnoredSuggestionEntity>>

    @Query("DELETE FROM ignored_suggestions WHERE mediaId = :mediaId AND reason = :reason")
    suspend fun unignore(mediaId: Long, reason: String)

    @Query("DELETE FROM ignored_suggestions")
    suspend fun clear()
}

@Dao
interface ArchiveDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun archive(entity: ArchivedEntity)

    @Query("DELETE FROM archived WHERE mediaId = :mediaId")
    suspend fun remove(mediaId: Long)

    @Query("SELECT mediaId FROM archived ORDER BY addedAt DESC")
    fun observeIds(): Flow<List<Long>>

    @Query("SELECT mediaId FROM archived ORDER BY addedAt DESC")
    suspend fun ids(): List<Long>

    @Query("SELECT EXISTS(SELECT 1 FROM archived WHERE mediaId = :mediaId)")
    suspend fun isArchived(mediaId: Long): Boolean

    @Query("DELETE FROM archived WHERE mediaId IN (:ids)")
    suspend fun removeAll(ids: List<Long>)

    @Query("DELETE FROM archived")
    suspend fun clear()
}

@Dao
interface FavoriteDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun add(entity: LocalFavoriteEntity)

    @Query("DELETE FROM local_favorites WHERE mediaId = :mediaId")
    suspend fun remove(mediaId: Long)

    @Query("SELECT mediaId FROM local_favorites")
    fun observeAll(): Flow<List<Long>>

    @Query("SELECT mediaId FROM local_favorites")
    suspend fun ids(): List<Long>

    @Query("SELECT EXISTS(SELECT 1 FROM local_favorites WHERE mediaId = :mediaId)")
    suspend fun isFavorite(mediaId: Long): Boolean

    @Query("DELETE FROM local_favorites")
    suspend fun clear()
}

@Dao
interface CollectionDao {
    @Insert
    suspend fun insert(collection: CollectionEntity): Long

    @Query("SELECT * FROM collections ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<CollectionEntity>>

    @Query("SELECT * FROM collections WHERE id = :id")
    suspend fun find(id: Long): CollectionEntity?

    @Query("DELETE FROM collections WHERE id = :id")
    suspend fun delete(id: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addItem(item: CollectionItemEntity)

    @Query("DELETE FROM collection_items WHERE collectionId = :collectionId AND mediaId = :mediaId")
    suspend fun removeItem(collectionId: Long, mediaId: Long)

    @Query("SELECT mediaId FROM collection_items WHERE collectionId = :collectionId ORDER BY addedAt DESC")
    fun observeItemIds(collectionId: Long): Flow<List<Long>>

    @Query("SELECT COUNT(*) FROM collection_items WHERE collectionId = :collectionId")
    suspend fun itemCount(collectionId: Long): Int

    @Query("SELECT mediaId FROM collection_items WHERE collectionId = :collectionId ORDER BY addedAt DESC")
    suspend fun itemIds(collectionId: Long): List<Long>

    @Query("DELETE FROM collection_items WHERE collectionId = :collectionId")
    suspend fun clearItems(collectionId: Long)

    @Query("DELETE FROM collection_items")
    suspend fun clearAllItems()

    @Query("DELETE FROM collections")
    suspend fun clearAll()
}

@Dao
interface SecretDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: SecretItemEntity)

    @Query("SELECT * FROM secret_items ORDER BY addedAt DESC")
    fun observeAll(): Flow<List<SecretItemEntity>>

    @Query("SELECT * FROM secret_items ORDER BY addedAt DESC")
    suspend fun observeAllOnce(): List<SecretItemEntity>

    @Query("SELECT * FROM secret_items WHERE id = :id")
    suspend fun find(id: String): SecretItemEntity?

    @Query("DELETE FROM secret_items WHERE id = :id")
    suspend fun delete(id: String)

    @Query("SELECT COUNT(*) FROM secret_items")
    suspend fun count(): Int

    @Query("SELECT COALESCE(SUM(sizeBytes), 0) FROM secret_items")
    suspend fun totalBytes(): Long

    @Query("DELETE FROM secret_items")
    suspend fun clearAll()
}

@Dao
interface ScanJobDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(job: ScanJobEntity)

    @Query("SELECT * FROM scan_jobs WHERE jobKey = :key")
    suspend fun find(key: String): ScanJobEntity?

    @Query("SELECT * FROM scan_jobs WHERE jobKey = :key")
    fun observe(key: String): Flow<ScanJobEntity?>

    @Query("DELETE FROM scan_jobs WHERE jobKey = :key")
    suspend fun delete(key: String)

    @Query("DELETE FROM scan_jobs")
    suspend fun clearAll()
}

@Dao
interface StatsDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(stat: DailyStatEntity)

    @Query("SELECT * FROM daily_stats WHERE epochDay = :epochDay")
    suspend fun find(epochDay: Long): DailyStatEntity?

    @Query("SELECT * FROM daily_stats WHERE epochDay >= :from ORDER BY epochDay ASC")
    suspend fun since(from: Long): List<DailyStatEntity>

    @Query("SELECT * FROM daily_stats ORDER BY epochDay DESC")
    fun observeAll(): Flow<List<DailyStatEntity>>

    @Query("DELETE FROM daily_stats")
    suspend fun clearAll()

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun unlock(milestone: MilestoneEntity)

    @Query("SELECT key FROM milestones")
    fun observeMilestones(): Flow<List<String>>

    @Query("SELECT key FROM milestones")
    suspend fun milestones(): List<String>

    @Query("DELETE FROM milestones")
    suspend fun clearMilestones()
}

@Dao
interface PurgeDao {
    @Transaction
    suspend fun purgeEverything(
        decisionDao: DecisionDao,
        sessionDao: SessionDao,
        historyDao: HistoryDao,
        fingerprintDao: FingerprintDao,
        ignoreDao: IgnoreDao,
        archiveDao: ArchiveDao,
        favoriteDao: FavoriteDao,
        collectionDao: CollectionDao,
        scanJobDao: ScanJobDao,
        statsDao: StatsDao,
    ) {
        decisionDao.clearAll()
        sessionDao.clearAll()
        historyDao.clearAll()
        fingerprintDao.clear()
        ignoreDao.clear()
        archiveDao.clear()
        favoriteDao.clear()
        collectionDao.clearAllItems()
        collectionDao.clearAll()
        scanJobDao.clearAll()
        statsDao.clearAll()
        statsDao.clearMilestones()
    }
}

package app.tideline.cleaner.data.local.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        DecisionEntity::class,
        SessionEntity::class,
        HistoryEntity::class,
        FingerprintEntity::class,
        IgnoredSuggestionEntity::class,
        ArchivedEntity::class,
        LocalFavoriteEntity::class,
        CollectionEntity::class,
        CollectionItemEntity::class,
        SecretItemEntity::class,
        ScanJobEntity::class,
        DailyStatEntity::class,
        MilestoneEntity::class,
    ],
    version = AppDatabase.VERSION,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun decisions(): DecisionDao
    abstract fun sessions(): SessionDao
    abstract fun history(): HistoryDao
    abstract fun fingerprints(): FingerprintDao
    abstract fun ignores(): IgnoreDao
    abstract fun archive(): ArchiveDao
    abstract fun favorites(): FavoriteDao
    abstract fun collections(): CollectionDao
    abstract fun secret(): SecretDao
    abstract fun scanJobs(): ScanJobDao
    abstract fun stats(): StatsDao
    abstract fun purge(): PurgeDao

    companion object {
        const val VERSION = 2
        const val NAME = "tideline.db"

        /** v1 -> v2: added local favorites + collection items bookkeeping columns. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `local_favorites` (" +
                        "`mediaId` INTEGER NOT NULL, `addedAt` INTEGER NOT NULL, PRIMARY KEY(`mediaId`))",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `collection_items` (" +
                        "`collectionId` INTEGER NOT NULL, `mediaId` INTEGER NOT NULL, " +
                        "`addedAt` INTEGER NOT NULL, PRIMARY KEY(`collectionId`, `mediaId`))",
                )
                db.execSQL("ALTER TABLE `fingerprints` ADD COLUMN `sharpness` REAL")
                db.execSQL("ALTER TABLE `fingerprints` ADD COLUMN `luminance` REAL")
            }
        }

        @Volatile
        private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: build(context.applicationContext).also { instance = it }
        }

        private fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, NAME)
                .addMigrations(MIGRATION_1_2)
                .fallbackToDestructiveMigrationOnDowngrade()
                .build()
    }
}

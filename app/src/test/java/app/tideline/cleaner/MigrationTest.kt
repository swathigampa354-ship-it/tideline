package app.tideline.cleaner

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import app.tideline.cleaner.data.local.db.AppDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Migration coverage for v1 -> v2. The v1 database is created with the exact DDL
 * the previous release shipped, then opened through Room so Room's own schema
 * validation proves the migration is correct.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class MigrationTest {

    private val dbName = "migration-test.db"

    private fun createV1(context: Context) {
        context.deleteDatabase(dbName)
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(1) {
                    override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                        V1_SCHEMA.forEach { db.execSQL(it) }
                    }

                    override fun onUpgrade(
                        db: androidx.sqlite.db.SupportSQLiteDatabase,
                        oldVersion: Int,
                        newVersion: Int,
                    ) = Unit
                })
                .build(),
        )
        helper.writableDatabase
        helper.close()
    }

    @Test
    fun `migrating v1 to v2 adds favourites, collection items and analysis columns`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        createV1(context)

        val room = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addMigrations(AppDatabase.MIGRATION_1_2)
            .allowMainThreadQueries()
            .build()

        // Any missing column or table fails Room's post-migration validation here.
        val fingerprints = room.fingerprints()
        val favorites = room.favorites()
        val collections = room.collections()

        kotlinx.coroutines.runBlocking {
            fingerprints.upsert(
                app.tideline.cleaner.data.local.db.FingerprintEntity(
                    mediaId = 1,
                    sizeBytes = 10,
                    dateModifiedMs = 0,
                    fullHash = "abc",
                    perceptualHash = 1L,
                    width = 10,
                    height = 10,
                    sharpness = 12.5,
                    luminance = 200.0,
                    scannedAt = 1,
                ),
            )
            favorites.add(app.tideline.cleaner.data.local.db.LocalFavoriteEntity(1, 1))
            val id = collections.insert(
                app.tideline.cleaner.data.local.db.CollectionEntity(name = "Trip", createdAt = 1),
            )
            collections.addItem(app.tideline.cleaner.data.local.db.CollectionItemEntity(id, 1, 1))

            assertEquals(1, fingerprints.count())
            assertEquals(1, favorites.ids().size)
            assertEquals(listOf(1L), collections.itemIds(id))
            assertEquals(12.5, fingerprints.forIds(listOf(1L)).first().sharpness!!, 0.001)
        }
        room.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun `fresh database is created at the current version`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase("fresh.db")
        val room = Room.databaseBuilder(context, AppDatabase::class.java, "fresh.db").build()
        kotlinx.coroutines.runBlocking {
            assertEquals(0, room.decisions().count("x"))
            assertTrue(room.history().lastCleanupAt() == null)
        }
        assertEquals(AppDatabase.VERSION, room.openHelper.writableDatabase.version)
        room.close()
        context.deleteDatabase("fresh.db")
    }

    companion object {
        /** Exactly what version 1 of the app shipped. */
        private val V1_SCHEMA = listOf(
            "CREATE TABLE IF NOT EXISTS `decisions` (`mediaId` INTEGER NOT NULL, `scopeKey` TEXT NOT NULL, " +
                "`keep` INTEGER NOT NULL, `decidedAt` INTEGER NOT NULL, `sizeBytes` INTEGER NOT NULL, " +
                "`isVideo` INTEGER NOT NULL, `label` TEXT NOT NULL, PRIMARY KEY(`mediaId`, `scopeKey`))",
            "CREATE INDEX IF NOT EXISTS `index_decisions_scopeKey` ON `decisions` (`scopeKey`)",
            "CREATE INDEX IF NOT EXISTS `index_decisions_decidedAt` ON `decisions` (`decidedAt`)",
            "CREATE TABLE IF NOT EXISTS `sessions` (`scopeKey` TEXT NOT NULL, `categoryKey` TEXT NOT NULL, " +
                "`title` TEXT NOT NULL, `total` INTEGER NOT NULL, `reviewed` INTEGER NOT NULL, " +
                "`startedAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `completedAt` INTEGER, " +
                "PRIMARY KEY(`scopeKey`))",
            "CREATE TABLE IF NOT EXISTS `history` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`scopeKey` TEXT NOT NULL, `title` TEXT NOT NULL, `deletedCount` INTEGER NOT NULL, " +
                "`failedCount` INTEGER NOT NULL, `bytesRecovered` INTEGER NOT NULL, `finishedAt` INTEGER NOT NULL, " +
                "`usedTrash` INTEGER NOT NULL)",
            "CREATE TABLE IF NOT EXISTS `fingerprints` (`mediaId` INTEGER NOT NULL, `sizeBytes` INTEGER NOT NULL, " +
                "`dateModifiedMs` INTEGER NOT NULL, `fullHash` TEXT, `perceptualHash` INTEGER NOT NULL, " +
                "`width` INTEGER NOT NULL, `height` INTEGER NOT NULL, `scannedAt` INTEGER NOT NULL, " +
                "PRIMARY KEY(`mediaId`))",
            "CREATE TABLE IF NOT EXISTS `ignored_suggestions` (`mediaId` INTEGER NOT NULL, `reason` TEXT NOT NULL, " +
                "`ignoredAt` INTEGER NOT NULL, PRIMARY KEY(`mediaId`, `reason`))",
            "CREATE TABLE IF NOT EXISTS `archived` (`mediaId` INTEGER NOT NULL, `addedAt` INTEGER NOT NULL, " +
                "`name` TEXT NOT NULL, PRIMARY KEY(`mediaId`))",
            "CREATE TABLE IF NOT EXISTS `collections` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`name` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)",
            "CREATE TABLE IF NOT EXISTS `secret_items` (`id` TEXT NOT NULL, `displayName` TEXT NOT NULL, " +
                "`mimeType` TEXT NOT NULL, `sizeBytes` INTEGER NOT NULL, `addedAt` INTEGER NOT NULL, " +
                "`dateTakenMs` INTEGER NOT NULL, `encryptedFileName` TEXT NOT NULL, " +
                "`encryptedThumbName` TEXT, `isVideo` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            "CREATE TABLE IF NOT EXISTS `scan_jobs` (`jobKey` TEXT NOT NULL, `status` TEXT NOT NULL, " +
                "`processed` INTEGER NOT NULL, `total` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
                "`lastMediaId` INTEGER NOT NULL, PRIMARY KEY(`jobKey`))",
            "CREATE TABLE IF NOT EXISTS `daily_stats` (`epochDay` INTEGER NOT NULL, `reviewed` INTEGER NOT NULL, " +
                "`kept` INTEGER NOT NULL, `deleted` INTEGER NOT NULL, `bytesRecovered` INTEGER NOT NULL, " +
                "PRIMARY KEY(`epochDay`))",
            "CREATE TABLE IF NOT EXISTS `milestones` (`key` TEXT NOT NULL, `unlockedAt` INTEGER NOT NULL, " +
                "PRIMARY KEY(`key`))",
        )
    }
}

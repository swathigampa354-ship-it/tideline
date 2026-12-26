package app.tideline.cleaner.core

import android.content.Context
import app.tideline.cleaner.data.billing.BillingRepository
import app.tideline.cleaner.data.billing.EntitlementRepository
import app.tideline.cleaner.data.deletion.DeletionService
import app.tideline.cleaner.data.duplicates.DuplicateRepository
import app.tideline.cleaner.data.local.db.AppDatabase
import app.tideline.cleaner.data.local.prefs.UserPreferences
import app.tideline.cleaner.data.media.MediaRepository
import app.tideline.cleaner.data.media.MediaSource
import app.tideline.cleaner.data.media.MediaStoreDataSource
import app.tideline.cleaner.data.scan.MediaScanner
import app.tideline.cleaner.data.scan.ScanScheduler
import app.tideline.cleaner.data.secret.SecretSpaceManager
import app.tideline.cleaner.data.session.SessionRepository
import app.tideline.cleaner.data.smart.SmartSuggestionEngine
import app.tideline.cleaner.data.stats.StatsRepository

/**
 * Hand-rolled dependency graph. Deliberately explicit: one place to see every
 * singleton, no annotation processing cost, and trivially swappable in tests.
 */
class AppGraph(
    context: Context,
    mediaSourceOverride: MediaSource? = null,
    databaseOverride: AppDatabase? = null,
    preferencesOverride: UserPreferences? = null,
) {
    val appContext: Context = context.applicationContext

    val preferences: UserPreferences = preferencesOverride ?: UserPreferences(appContext)
    val database: AppDatabase = databaseOverride ?: AppDatabase.get(appContext)

    val mediaSource: MediaSource = mediaSourceOverride ?: MediaStoreDataSource(appContext.contentResolver)
    val media: MediaRepository = MediaRepository(
        context = appContext,
        source = mediaSource,
        favorites = database.favorites(),
        archive = database.archive(),
    )

    val stats: StatsRepository = StatsRepository(
        decisions = database.decisions(),
        history = database.history(),
        stats = database.stats(),
    )

    val entitlements: EntitlementRepository = EntitlementRepository(preferences)
    val sessions: SessionRepository = SessionRepository(
        decisions = database.decisions(),
        sessions = database.sessions(),
        media = media,
        stats = stats,
        entitlements = entitlements,
    )

    val deletion: DeletionService = DeletionService(appContext.contentResolver, mediaSource)
    val deletionResults = app.tideline.cleaner.data.deletion.DeletionResultBus()
    val deletionCoordinator: app.tideline.cleaner.data.deletion.DeletionCoordinator =
        app.tideline.cleaner.data.deletion.DeletionCoordinator(
            history = database.history(),
            sessions = sessions,
            stats = stats,
            media = media,
        )
    val duplicates: DuplicateRepository = DuplicateRepository(database.fingerprints(), media)
    val mediaScanner: MediaScanner = MediaScanner(appContext.contentResolver, media, database.fingerprints())
    val smartSuggestions: SmartSuggestionEngine =
        SmartSuggestionEngine(media, database.fingerprints(), database.ignores())
    val secretSpace: SecretSpaceManager = SecretSpaceManager(appContext, database.secret())
    val billing: BillingRepository = BillingRepository(appContext, preferences)
    val scheduler: ScanScheduler = ScanScheduler(appContext)
}

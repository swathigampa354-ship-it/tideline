package app.tideline.cleaner.data.billing

import app.tideline.cleaner.BuildConfig
import app.tideline.cleaner.core.Formatters
import app.tideline.cleaner.data.local.prefs.AppPreferences
import app.tideline.cleaner.data.local.prefs.UserPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class Entitlement(
    val isPremium: Boolean,
    val source: String,
    val checkedAt: Long,
    val offlineGraceActive: Boolean,
    val freeSwipesRemainingToday: Int,
    val dailyFreeSwipes: Int,
)

/**
 * Free tier rules and premium resolution, including the offline grace window.
 * A cached entitlement older than [BuildConfig.OFFLINE_GRACE_MS] is not trusted.
 */
class EntitlementRepository(private val prefs: UserPreferences) {

    val entitlement: Flow<Entitlement> = prefs.flow.map { p ->
        compute(p, System.currentTimeMillis())
    }

    /** Pure so the offline grace window can be unit tested without Android. */
    fun compute(
        p: AppPreferences,
        now: Long,
        graceMs: Long = BuildConfig.OFFLINE_GRACE_MS,
        debugAllowed: Boolean = BuildConfig.ALLOW_DEBUG_ENTITLEMENT_TOGGLE,
    ): Entitlement {
        val withinGrace = p.premiumCheckedAt > 0 && now - p.premiumCheckedAt <= graceMs
        val debugPremium = debugAllowed && p.debugUnlocked
        val premium = debugPremium || (p.premiumCached && withinGrace)
        val used = if (p.swipesDayEpoch == todayEpochDay(now)) p.swipesToday else 0
        return Entitlement(
            isPremium = premium,
            source = when {
                debugPremium -> "debug"
                p.premiumCached && withinGrace -> p.premiumSource.ifBlank { "cached" }
                else -> "free"
            },
            checkedAt = p.premiumCheckedAt,
            offlineGraceActive = p.premiumCached && !withinGrace,
            freeSwipesRemainingToday = (DAILY_FREE_SWIPES - used).coerceAtLeast(0),
            dailyFreeSwipes = DAILY_FREE_SWIPES,
        )
    }

    private fun todayEpochDay(now: Long): Long =
        java.util.concurrent.TimeUnit.MILLISECONDS.toDays(
            now - java.util.TimeZone.getDefault().getOffset(now),
        )

    suspend fun isPremium(): Boolean {
        val p = prefs.current()
        if (BuildConfig.ALLOW_DEBUG_ENTITLEMENT_TOGGLE && p.debugUnlocked) return true
        val now = System.currentTimeMillis()
        return p.premiumCached && p.premiumCheckedAt > 0 && now - p.premiumCheckedAt <= BuildConfig.OFFLINE_GRACE_MS
    }

    suspend fun consumeFreeSwipe(): Boolean {
        val p = prefs.current()
        if (p.premiumCached) return true
        val today = Formatters.epochDay()
        val used = if (p.swipesDayEpoch == today) p.swipesToday else 0
        if (used >= DAILY_FREE_SWIPES) return false
        prefs.recordSwipe(today)
        return true
    }

    suspend fun setDebugPremium(enabled: Boolean) {
        if (BuildConfig.ALLOW_DEBUG_ENTITLEMENT_TOGGLE) prefs.setDebugUnlocked(enabled)
    }

    companion object {
        const val DAILY_FREE_SWIPES = 50
    }
}

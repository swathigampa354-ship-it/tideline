package app.tideline.cleaner.data.local.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.tideline.cleaner.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore("tideline_prefs")

data class AppPreferences(
    val onboardingComplete: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val remindersEnabled: Boolean = false,
    val reminderHour: Int = 19,
    val reminderMinute: Int = 0,
    val notificationPromptShown: Boolean = false,
    val analyticsConsent: Boolean = false,
    val premiumCached: Boolean = false,
    val premiumCheckedAt: Long = 0L,
    val premiumSource: String = "",
    val debugUnlocked: Boolean = false,
    val secretPasscodeEnabled: Boolean = false,
    val secretBiometricEnabled: Boolean = false,
    val secretLockTimeoutMinutes: Int = 1,
    val swipesToday: Int = 0,
    val swipesDayEpoch: Long = 0,
    val lastSuggestionRefresh: Long = 0,
)

/**
 * All user state that is not relational. Secrets (the Secret Space verifier and
 * Keystore-wrapped keys) are NOT stored here — see SecretSpaceManager.
 */
class UserPreferences(context: Context, fileName: String? = null) {

    /**
     * Defaults to the process-wide DataStore; tests pass a unique name so each
     * test starts with clean preferences.
     */
    private val store: DataStore<Preferences> = if (fileName == null) {
        context.dataStore
    } else {
        androidx.datastore.preferences.core.PreferenceDataStoreFactory.create(
            produceFile = {
                java.io.File(context.filesDir, "datastore/$fileName.preferences_pb")
                    .also { it.parentFile?.mkdirs() }
            },
        )
    }

    val flow: Flow<AppPreferences> = store.data.map { p ->
        AppPreferences(
            onboardingComplete = p[KEY_ONBOARDED] ?: false,
            themeMode = runCatching { ThemeMode.valueOf(p[KEY_THEME] ?: "SYSTEM") }.getOrDefault(ThemeMode.SYSTEM),
            dynamicColor = p[KEY_DYNAMIC] ?: true,
            hapticsEnabled = p[KEY_HAPTICS] ?: true,
            remindersEnabled = p[KEY_REMINDERS] ?: false,
            reminderHour = p[KEY_REMINDER_HOUR] ?: 19,
            reminderMinute = p[KEY_REMINDER_MINUTE] ?: 0,
            notificationPromptShown = p[KEY_NOTIF_PROMPT] ?: false,
            analyticsConsent = p[KEY_CONSENT] ?: false,
            premiumCached = p[KEY_PREMIUM] ?: false,
            premiumCheckedAt = p[KEY_PREMIUM_AT] ?: 0L,
            premiumSource = p[KEY_PREMIUM_SOURCE] ?: "",
            debugUnlocked = p[KEY_DEBUG_UNLOCK] ?: false,
            secretPasscodeEnabled = p[KEY_SECRET_ENABLED] ?: false,
            secretBiometricEnabled = p[KEY_SECRET_BIO] ?: false,
            secretLockTimeoutMinutes = p[KEY_SECRET_TIMEOUT] ?: 1,
            swipesToday = p[KEY_SWIPES] ?: 0,
            swipesDayEpoch = p[KEY_SWIPES_DAY] ?: 0L,
            lastSuggestionRefresh = p[KEY_SUGGEST_AT] ?: 0L,
        )
    }

    suspend fun current(): AppPreferences = flow.first()

    suspend fun setOnboardingComplete(value: Boolean) = edit { it[KEY_ONBOARDED] = value }
    suspend fun setThemeMode(mode: ThemeMode) = edit { it[KEY_THEME] = mode.name }
    suspend fun setDynamicColor(value: Boolean) = edit { it[KEY_DYNAMIC] = value }
    suspend fun setHaptics(value: Boolean) = edit { it[KEY_HAPTICS] = value }
    suspend fun setReminders(value: Boolean) = edit { it[KEY_REMINDERS] = value }
    suspend fun setReminderTime(hour: Int, minute: Int) = edit {
        it[KEY_REMINDER_HOUR] = hour
        it[KEY_REMINDER_MINUTE] = minute
    }
    suspend fun setNotificationPromptShown() = edit { it[KEY_NOTIF_PROMPT] = true }
    suspend fun setAnalyticsConsent(value: Boolean) = edit { it[KEY_CONSENT] = value }
    suspend fun setPremium(cached: Boolean, checkedAt: Long, source: String) = edit {
        it[KEY_PREMIUM] = cached
        it[KEY_PREMIUM_AT] = checkedAt
        it[KEY_PREMIUM_SOURCE] = source
    }
    suspend fun setDebugUnlocked(value: Boolean) = edit { it[KEY_DEBUG_UNLOCK] = value }
    suspend fun setSecretPasscodeEnabled(value: Boolean) = edit { it[KEY_SECRET_ENABLED] = value }
    suspend fun setSecretBiometric(value: Boolean) = edit { it[KEY_SECRET_BIO] = value }
    suspend fun setSecretLockTimeout(minutes: Int) = edit { it[KEY_SECRET_TIMEOUT] = minutes.coerceIn(0, 60) }
    suspend fun setLastSuggestionRefresh(at: Long) = edit { it[KEY_SUGGEST_AT] = at }

    suspend fun recordSwipe(epochDay: Long): Int {
        var newCount = 0
        store.edit { p ->
            val day = p[KEY_SWIPES_DAY] ?: 0L
            val count = p[KEY_SWIPES] ?: 0
            newCount = if (day == epochDay) count + 1 else 1
            p[KEY_SWIPES_DAY] = epochDay
            p[KEY_SWIPES] = newCount
        }
        return newCount
    }

    suspend fun swipesToday(epochDay: Long): Int {
        val p = current()
        return if (p.swipesDayEpoch == epochDay) p.swipesToday else 0
    }

    suspend fun clearAll() {
        store.edit { it.clear() }
    }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        store.edit(block)
    }

    private companion object {
        val KEY_ONBOARDED = booleanPreferencesKey("onboarded")
        val KEY_THEME = stringPreferencesKey("theme")
        val KEY_DYNAMIC = booleanPreferencesKey("dynamic_color")
        val KEY_HAPTICS = booleanPreferencesKey("haptics")
        val KEY_REMINDERS = booleanPreferencesKey("reminders")
        val KEY_REMINDER_HOUR = intPreferencesKey("reminder_hour")
        val KEY_REMINDER_MINUTE = intPreferencesKey("reminder_minute")
        val KEY_NOTIF_PROMPT = booleanPreferencesKey("notif_prompt")
        val KEY_CONSENT = booleanPreferencesKey("consent")
        val KEY_PREMIUM = booleanPreferencesKey("premium")
        val KEY_PREMIUM_AT = longPreferencesKey("premium_at")
        val KEY_PREMIUM_SOURCE = stringPreferencesKey("premium_source")
        val KEY_DEBUG_UNLOCK = booleanPreferencesKey("debug_unlock")
        val KEY_SECRET_ENABLED = booleanPreferencesKey("secret_enabled")
        val KEY_SECRET_BIO = booleanPreferencesKey("secret_bio")
        val KEY_SECRET_TIMEOUT = intPreferencesKey("secret_timeout")
        val KEY_SWIPES = intPreferencesKey("swipes")
        val KEY_SWIPES_DAY = longPreferencesKey("swipes_day")
        val KEY_SUGGEST_AT = longPreferencesKey("suggest_at")
    }
}

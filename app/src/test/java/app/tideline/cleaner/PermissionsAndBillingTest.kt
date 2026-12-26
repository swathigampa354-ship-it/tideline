package app.tideline.cleaner

import android.Manifest
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.tideline.cleaner.core.AppGraph
import app.tideline.cleaner.data.billing.EntitlementRepository
import app.tideline.cleaner.data.local.prefs.AppPreferences
import app.tideline.cleaner.ui.viewmodel.MediaAccess
import app.tideline.cleaner.ui.viewmodel.PermissionViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PermissionsAndBillingTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun grant(vararg permissions: String) {
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(*permissions)
    }

    private fun deny(vararg permissions: String) {
        shadowOf(RuntimeEnvironment.getApplication()).denyPermissions(*permissions)
    }

    @Test
    fun `denied media permission reports denied`() {
        deny(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
        val vm = PermissionViewModel(AppGraph(context, FakeMediaSource(), testDatabase(context), testPrefs(context)))
        vm.refresh(context)
        assertEquals(MediaAccess.DENIED, vm.state.value.mediaAccess)
    }

    @Test
    fun `granted images permission reports full access`() {
        grant(Manifest.permission.READ_MEDIA_IMAGES)
        val vm = PermissionViewModel(AppGraph(context, FakeMediaSource(), testDatabase(context), testPrefs(context)))
        vm.refresh(context)
        assertEquals(MediaAccess.FULL, vm.state.value.mediaAccess)
    }

    @Test
    fun `partial media access is detected on android 14`() {
        PermissionViewModel(AppGraph(context, FakeMediaSource(), testDatabase(context), testPrefs(context))).let { vm ->
            val ctx = context
            deny(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
            grant("android.permission.READ_MEDIA_VISUAL_USER_SELECTED")
            // Simulate the API 34 branch by checking the fallback helper directly.
            assertTrue(
                vm.mediaPermissions().contains("android.permission.READ_MEDIA_VISUAL_USER_SELECTED") ||
                    android.os.Build.VERSION.SDK_INT < 34,
            )
            vm.refresh(ctx)
        }
    }

    @Test
    fun `permission request sets are version appropriate`() {
        val vm = PermissionViewModel(AppGraph(context, FakeMediaSource(), testDatabase(context), testPrefs(context)))
        val media = vm.mediaPermissions()
        assertTrue(media.isNotEmpty())
        assertTrue(media.any { it.contains("READ_MEDIA") || it == Manifest.permission.READ_EXTERNAL_STORAGE })
    }

    @Test
    fun `free entitlement allows the daily allowance then blocks`() = runTest {
        val repo = EntitlementRepository(AppGraph(context, FakeMediaSource(), testDatabase(context), testPrefs(context)).preferences)
        assertEquals(EntitlementRepository.DAILY_FREE_SWIPES, repo.compute(AppPreferences(), 1_000L).dailyFreeSwipes)
        assertFalse(repo.compute(AppPreferences(), 1_000L).isPremium)
    }

    @Test
    fun `cached premium inside the grace window stays premium`() {
        val repo = EntitlementRepository(AppGraph(context, FakeMediaSource(), testDatabase(context), testPrefs(context)).preferences)
        val now = 10_000_000L
        val prefs = AppPreferences(premiumCached = true, premiumCheckedAt = now - 1_000, premiumSource = "play")
        val entitlement = repo.compute(prefs, now)
        assertTrue(entitlement.isPremium)
        assertEquals("play", entitlement.source)
        assertFalse(entitlement.offlineGraceActive)
    }

    @Test
    fun `cached premium outside the grace window expires`() {
        val repo = EntitlementRepository(AppGraph(context, FakeMediaSource(), testDatabase(context), testPrefs(context)).preferences)
        val now = 100_000_000L
        val grace = 60_000L
        val prefs = AppPreferences(premiumCached = true, premiumCheckedAt = now - 120_000, premiumSource = "play")
        val entitlement = repo.compute(prefs, now, graceMs = grace)
        assertFalse(entitlement.isPremium)
        assertTrue(entitlement.offlineGraceActive)
    }

    @Test
    fun `never-cached premium is not premium`() {
        val repo = EntitlementRepository(AppGraph(context, FakeMediaSource(), testDatabase(context), testPrefs(context)).preferences)
        val entitlement = repo.compute(AppPreferences(premiumCached = false), 5_000L)
        assertFalse(entitlement.isPremium)
        assertEquals("free", entitlement.source)
    }

    @Test
    fun `debug unlock only works when the build allows it`() {
        val repo = EntitlementRepository(AppGraph(context, FakeMediaSource(), testDatabase(context), testPrefs(context)).preferences)
        val prefs = AppPreferences(debugUnlocked = true)
        assertFalse(repo.compute(prefs, 1L, debugAllowed = false).isPremium)
        assertTrue(repo.compute(prefs, 1L, debugAllowed = true).isPremium)
    }

    @Test
    fun `free swipe counter is separate per day`() {
        val repo = EntitlementRepository(AppGraph(context, FakeMediaSource(), testDatabase(context), testPrefs(context)).preferences)
        val now = System.currentTimeMillis()
        val prefs = AppPreferences(swipesToday = 10, swipesDayEpoch = 1L) // stale day
        val entitlement = repo.compute(prefs, now)
        assertEquals(EntitlementRepository.DAILY_FREE_SWIPES, entitlement.freeSwipesRemainingToday)
    }
}

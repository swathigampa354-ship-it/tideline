package app.tideline.cleaner

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.tideline.cleaner.core.AppGraph
import app.tideline.cleaner.data.secret.VaultState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Vault behaviour that can be checked on the JVM.
 *
 * The JVM has no AndroidKeyStore, so these tests assert the *degradation path*:
 * the vault reports itself unavailable and refuses to operate instead of
 * crashing or silently storing plaintext. The happy path (setup/unlock/lock,
 * biometric sealing, encrypted import and restore) runs in
 * `app/src/androidTest/.../SecretSpaceInstrumentedTest.kt` on a device or
 * emulator, which is the only place a real keystore exists.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SecretSpaceTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test
    fun `vault reports unavailable secure storage instead of crashing`() = runTest {
        val graph = AppGraph(context, FakeMediaSource(), testDatabase(context), testPrefs(context))
        assertFalse(graph.secretSpace.isSecureStorageAvailable)
        assertFalse(graph.secretSpace.isConfigured)
        assertEquals(VaultState.NotConfigured, graph.secretSpace.state.value)
        graph.database.close()
    }

    @Test
    fun `setup fails cleanly without secure storage`() = runTest {
        val graph = AppGraph(context, FakeMediaSource(), testDatabase(context), testPrefs(context))
        val result = graph.secretSpace.setup("correct-passcode".toCharArray())
        assertTrue(result.isFailure)
        assertFalse(graph.secretSpace.isConfigured)
        assertEquals(VaultState.NotConfigured, graph.secretSpace.state.value)
        graph.database.close()
    }

    @Test
    fun `unlock cannot succeed without secure storage`() = runTest {
        val graph = AppGraph(context, FakeMediaSource(), testDatabase(context), testPrefs(context))
        assertFalse(graph.secretSpace.unlock("correct-passcode".toCharArray()))
        assertFalse(graph.secretSpace.isUnlocked())
        graph.database.close()
    }

    @Test
    fun `short passcodes are rejected before any storage is touched`() = runTest {
        val graph = AppGraph(context, FakeMediaSource(), testDatabase(context), testPrefs(context))
        val result = graph.secretSpace.setup("123".toCharArray())
        assertTrue(result.isFailure)
        graph.database.close()
    }

    @Test
    fun `locking an unconfigured vault stays not configured`() = runTest {
        val graph = AppGraph(context, FakeMediaSource(), testDatabase(context), testPrefs(context))
        graph.secretSpace.lock()
        assertEquals(VaultState.NotConfigured, graph.secretSpace.state.value)
        graph.secretSpace.lockIfIdle(timeoutMinutes = 0)
        assertEquals(VaultState.NotConfigured, graph.secretSpace.state.value)
        graph.database.close()
    }

    @Test
    fun `destroying an unconfigured vault is a safe no-op`() = runTest {
        val graph = AppGraph(context, FakeMediaSource(), testDatabase(context), testPrefs(context))
        graph.secretSpace.destroyVault()
        assertEquals(VaultState.NotConfigured, graph.secretSpace.state.value)
        assertEquals(0, graph.secretSpace.count())
        graph.database.close()
    }

    @Test
    fun `locked vault exposes no items`() = runTest {
        val graph = AppGraph(context, FakeMediaSource(), testDatabase(context), testPrefs(context))
        assertTrue(graph.secretSpace.items().isEmpty())
        graph.database.close()
    }
}

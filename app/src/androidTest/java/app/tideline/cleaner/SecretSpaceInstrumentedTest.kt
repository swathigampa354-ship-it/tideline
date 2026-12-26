package app.tideline.cleaner

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.tideline.cleaner.core.AppGraph
import app.tideline.cleaner.data.secret.VaultState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Vault happy path. Runs on a device/emulator because it needs the real
 * AndroidKeyStore that backs EncryptedSharedPreferences.
 */
@RunWith(AndroidJUnit4::class)
class SecretSpaceInstrumentedTest {

    private val graph: AppGraph by lazy {
        AppGraph(ApplicationProvider.getApplicationContext())
    }

    @Test
    fun vaultLifecycle() = runBlocking {
        if (!graph.secretSpace.isSecureStorageAvailable) return@runBlocking
        graph.secretSpace.destroyVault()
        assertFalse(graph.secretSpace.isConfigured)

        assertTrue(graph.secretSpace.setup("correct-passcode".toCharArray()).isSuccess)
        assertTrue(graph.secretSpace.isConfigured)
        assertTrue(graph.secretSpace.state.value is VaultState.Unlocked)

        graph.secretSpace.lock()
        assertTrue(graph.secretSpace.state.value is VaultState.Locked)
        assertFalse(graph.secretSpace.unlock("wrong-passcode".toCharArray()))
        assertTrue(graph.secretSpace.unlock("correct-passcode".toCharArray()))

        graph.secretSpace.destroyVault()
        assertEquals(VaultState.NotConfigured, graph.secretSpace.state.value)
    }
}

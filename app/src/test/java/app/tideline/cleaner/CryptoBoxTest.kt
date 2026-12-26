package app.tideline.cleaner

import app.tideline.cleaner.data.secret.CryptoBox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.random.Random

class CryptoBoxTest {

    private fun roundTrip(passphrase: String, payload: ByteArray): ByteArray {
        val salt = CryptoBox.newSalt()
        val key = CryptoBox.deriveKey(passphrase.toCharArray(), salt)
        val cipherOut = ByteArrayOutputStream()
        CryptoBox.encrypt(ByteArrayInputStream(payload), cipherOut, key)
        val decrypted = ByteArrayOutputStream()
        CryptoBox.decrypt(ByteArrayInputStream(cipherOut.toByteArray()), decrypted, key)
        return decrypted.toByteArray()
    }

    @Test
    fun `small file round-trips byte for byte`() {
        val payload = "hello tideline".toByteArray()
        assertTrue(payload.contentEquals(roundTrip("correct horse", payload)))
    }

    @Test
    fun `large multi chunk file round-trips`() {
        val payload = Random(7).nextBytes(700_000)
        assertTrue(payload.contentEquals(roundTrip("passphrase-123", payload)))
    }

    @Test
    fun `empty file round-trips`() {
        assertEquals(0, roundTrip("passphrase-123", ByteArray(0)).size)
    }

    @Test
    fun `ciphertext differs from plaintext`() {
        val payload = "secret bytes".toByteArray()
        val salt = CryptoBox.newSalt()
        val key = CryptoBox.deriveKey("a-passphrase".toCharArray(), salt)
        val out = ByteArrayOutputStream()
        CryptoBox.encrypt(ByteArrayInputStream(payload), out, key)
        assertFalse(out.toByteArray().contentEquals(payload))
    }

    @Test
    fun `wrong passcode cannot decrypt`() {
        val salt = CryptoBox.newSalt()
        val right = CryptoBox.deriveKey("right-pass".toCharArray(), salt)
        val wrong = CryptoBox.deriveKey("wrong-pass".toCharArray(), salt)
        val out = ByteArrayOutputStream()
        CryptoBox.encrypt(ByteArrayInputStream("payload".toByteArray()), out, right)
        var failed = false
        try {
            CryptoBox.decrypt(ByteArrayInputStream(out.toByteArray()), ByteArrayOutputStream(), wrong)
        } catch (e: CryptoBox.CryptoException) {
            failed = true
        }
        assertTrue("decryption with the wrong key must throw", failed)
    }

    @Test
    fun `verifier accepts the right passcode and rejects others`() {
        val salt = CryptoBox.newSalt()
        val verifier = CryptoBox.verifier("my-pass-1".toCharArray(), salt)
        assertEquals(verifier, CryptoBox.verifier("my-pass-1".toCharArray(), salt))
        assertNotEquals(verifier, CryptoBox.verifier("my-pass-2".toCharArray(), salt))
        assertNotEquals(verifier, CryptoBox.verifier("my-pass-1".toCharArray(), CryptoBox.newSalt()))
    }

    @Test
    fun `tampered ciphertext is rejected`() {
        val salt = CryptoBox.newSalt()
        val key = CryptoBox.deriveKey("passphrase".toCharArray(), salt)
        val out = ByteArrayOutputStream()
        CryptoBox.encrypt(ByteArrayInputStream("some content".toByteArray()), out, key)
        val bytes = out.toByteArray()
        bytes[bytes.size - 1] = (bytes.last().toInt() xor 0xFF).toByte()
        var failed = false
        try {
            CryptoBox.decrypt(ByteArrayInputStream(bytes), ByteArrayOutputStream(), key)
        } catch (e: CryptoBox.CryptoException) {
            failed = true
        }
        assertTrue(failed)
    }

    @Test
    fun `metadata text encryption round-trips`() {
        val salt = CryptoBox.newSalt()
        val key = CryptoBox.deriveKey("passphrase".toCharArray(), salt)
        val encrypted = CryptoBox.encryptText("IMG_20240101_120000.jpg", key)
        assertNotEquals("IMG_20240101_120000.jpg", encrypted)
        assertEquals("IMG_20240101_120000.jpg", CryptoBox.decryptText(encrypted, key))
    }

    @Test
    fun `garbage input is rejected instead of crashing`() {
        val salt = CryptoBox.newSalt()
        val key = CryptoBox.deriveKey("passphrase".toCharArray(), salt)
        var failed = false
        try {
            CryptoBox.decrypt(ByteArrayInputStream("not encrypted".toByteArray()), ByteArrayOutputStream(), key)
        } catch (e: CryptoBox.CryptoException) {
            failed = true
        }
        assertTrue(failed)
    }
}

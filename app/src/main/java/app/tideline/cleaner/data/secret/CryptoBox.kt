package app.tideline.cleaner.data.secret

import java.io.InputStream
import java.io.OutputStream
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Passcode based streaming encryption (AES-256-GCM, per-chunk random IVs).
 *
 * Format: MAGIC(4) | chunk*  where chunk = ivLen(1) iv ivLen cipherLen(4) ciphertext
 * GCM tags are carried inside each chunk, so tampering is detected per chunk.
 * Pure JVM so it is fully unit-testable.
 */
object CryptoBox {

    private val MAGIC = byteArrayOf(0x54, 0x4C, 0x30, 0x31) // "TL01"
    private const val TAG_BITS = 128
    private const val NONCE_LEN = 12
    private const val CHUNK = 64 * 1024
    private const val ITERATIONS = 120_000
    private const val KEY_BITS = 256

    class CryptoException(message: String, cause: Throwable? = null) : Exception(message, cause)

    fun newSalt(): ByteArray = ByteArray(16).also { SecureRandom().nextBytes(it) }

    fun deriveKey(passphrase: CharArray, salt: ByteArray): SecretKey {
        val spec = PBEKeySpec(passphrase, salt, ITERATIONS, KEY_BITS)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val raw = factory.generateSecret(spec).encoded
        spec.clearPassword()
        return SecretKeySpec(raw, "AES")
    }

    /** Verifier stored on device: lets us check a passcode without storing the key. */
    fun verifier(passphrase: CharArray, salt: ByteArray): String {
        val key = deriveKey(passphrase, salt)
        val md = java.security.MessageDigest.getInstance("SHA-256")
        md.update(key.encoded)
        md.update("tideline-verifier".toByteArray())
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun encrypt(input: InputStream, output: OutputStream, key: SecretKey) {
        val random = SecureRandom()
        output.write(MAGIC)
        val buffer = ByteArray(CHUNK)
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            val iv = ByteArray(NONCE_LEN).also { random.nextBytes(it) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
            }
            val cipherText = cipher.doFinal(buffer, 0, read)
            output.write(iv.size)
            output.write(iv)
            output.write(
                byteArrayOf(
                    (cipherText.size ushr 24 and 0xFF).toByte(),
                    (cipherText.size ushr 16 and 0xFF).toByte(),
                    (cipherText.size ushr 8 and 0xFF).toByte(),
                    (cipherText.size and 0xFF).toByte(),
                ),
            )
            output.write(cipherText)
        }
        output.flush()
    }

    fun decrypt(input: InputStream, output: OutputStream, key: SecretKey) {
        val magic = ByteArray(4)
        if (input.read(magic) != 4 || !magic.contentEquals(MAGIC)) {
            throw CryptoException("Not a Tideline encrypted file")
        }
        while (true) {
            val ivLen = input.read()
            if (ivLen <= 0) break
            val iv = ByteArray(ivLen)
            readFully(input, iv)
            val lenBytes = ByteArray(4)
            readFully(input, lenBytes)
            val length = ((lenBytes[0].toInt() and 0xFF) shl 24) or
                ((lenBytes[1].toInt() and 0xFF) shl 16) or
                ((lenBytes[2].toInt() and 0xFF) shl 8) or
                (lenBytes[3].toInt() and 0xFF)
            if (length <= 0 || length > CHUNK + 64) throw CryptoException("Corrupt chunk header")
            val cipherText = ByteArray(length)
            readFully(input, cipherText)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
            }
            val plain = try {
                cipher.doFinal(cipherText)
            } catch (t: Throwable) {
                throw CryptoException("Wrong passcode or corrupted data", t)
            }
            output.write(plain)
        }
        output.flush()
    }

    /** Small helper for encrypting metadata strings (names, mime types). */
    fun encryptText(text: String, key: SecretKey): String {
        val iv = ByteArray(NONCE_LEN).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        }
        val cipherText = cipher.doFinal(text.toByteArray(Charsets.UTF_8))
        return (iv + cipherText).joinToString("") { "%02x".format(it) }
    }

    fun decryptText(encoded: String, key: SecretKey): String? = runCatching {
        val bytes = encoded.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val iv = bytes.copyOfRange(0, NONCE_LEN)
        val body = bytes.copyOfRange(NONCE_LEN, bytes.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        }
        String(cipher.doFinal(body), Charsets.UTF_8)
    }.getOrNull()

    private fun readFully(input: InputStream, target: ByteArray) {
        var offset = 0
        while (offset < target.size) {
            val n = input.read(target, offset, target.size - offset)
            if (n <= 0) throw CryptoException("Truncated encrypted data")
            offset += n
        }
    }
}

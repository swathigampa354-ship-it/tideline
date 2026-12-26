package app.tideline.cleaner.data.secret

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Optional biometric convenience layer. The vault's data key is sealed with a
 * hardware-backed Keystore key that requires user authentication, so a biometric
 * unlock does not weaken the passcode guarantee: without the Android key store we
 * cannot recover the data key.
 */
class BiometricVault(private val activity: FragmentActivity) {

    fun canUseBiometrics(): Boolean {
        val manager = BiometricManager.from(activity)
        return manager.canAuthenticate(ALLOWED) == BiometricManager.BIOMETRIC_SUCCESS
    }

    /** Prepares the cipher the prompt will authorise. */
    fun prepareEncryptCipher(): Cipher {
        val key = getOrCreateKey()
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, key)
        }
    }

    fun prepareDecryptCipher(sealed: SealedKey): Cipher {
        val key = getOrCreateKey()
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, sealed.iv))
        }
    }

    fun sealWithCipher(cipher: Cipher, dataKey: ByteArray): SealedKey {
        val cipherText = cipher.doFinal(dataKey)
        return SealedKey(iv = cipher.iv, cipherText = cipherText)
    }

    fun unsealWithCipher(cipher: Cipher, sealed: SealedKey): ByteArray = cipher.doFinal(sealed.cipherText)

    fun showPrompt(
        cipher: Cipher,
        title: String,
        subtitle: String,
        onSuccess: (Cipher) -> Unit,
        onError: (String) -> Unit,
    ) {
        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    val authorized = result.cryptoObject?.cipher
                    if (authorized == null) onError("cipher unavailable") else onSuccess(authorized)
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    onError(errString.toString())
                }
            },
        )
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setAllowedAuthenticators(ALLOWED)
                .setNegativeButtonText("Use passcode")
                .build(),
            BiometricPrompt.CryptoObject(cipher),
        )
    }

    private fun getOrCreateKey(): SecretKey {
        val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (store.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        val builder = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        } else {
            @Suppress("DEPRECATION")
            builder.setUserAuthenticationValidityDurationSeconds(-1)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            builder.setInvalidatedByBiometricEnrollment(true)
        }
        generator.init(builder.build())
        return generator.generateKey()
    }

    data class SealedKey(val iv: ByteArray, val cipherText: ByteArray) {
        fun encode(): String = (iv + cipherText).joinToString("") { "%02x".format(it) }

        companion object {
            fun decode(value: String): SealedKey? = runCatching {
                val bytes = value.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
                SealedKey(bytes.copyOfRange(0, 12), bytes.copyOfRange(12, bytes.size))
            }.getOrNull()
        }
    }

    companion object {
        private const val KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "tideline_secret_biometric"
        private val ALLOWED = BiometricManager.Authenticators.BIOMETRIC_STRONG
    }
}

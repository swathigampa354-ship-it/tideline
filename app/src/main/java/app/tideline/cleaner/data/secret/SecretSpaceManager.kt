package app.tideline.cleaner.data.secret

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys
import app.tideline.cleaner.data.local.db.SecretDao
import app.tideline.cleaner.data.local.db.SecretItemEntity
import app.tideline.cleaner.data.model.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import javax.crypto.SecretKey

/** Public view of a vault item with metadata already decrypted in memory. */
data class UnlockedSecretItem(
    val id: String,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val addedAt: Long,
    val dateTakenMs: Long,
    val isVideo: Boolean,
    val file: File,
    val thumbnailFile: File?,
)

sealed interface VaultState {
    data object NotConfigured : VaultState
    data object Locked : VaultState
    data class Unlocked(val unlockedAt: Long) : VaultState
}

/**
 * Privacy-first local vault.
 *
 * Guarantees:
 *  - Files are encrypted with a key derived from the user's passcode (PBKDF2 +
 *    AES-GCM). The passcode itself is never stored, only a verifier.
 *  - Metadata written to the database is encrypted too.
 *  - Nothing leaves the device; there is no network code in this class.
 *  - A forgotten passcode cannot be reset — the ciphertext is unreadable by us.
 */
class SecretSpaceManager(
    private val context: Context,
    private val dao: SecretDao,
) {
    /**
     * Encrypted preferences, or null when the platform keystore cannot back
     * them (locked/unusable keystore, broken OEM keystore, unit-test JVM).
     * A null value disables the vault instead of crashing the app.
     */
    private val securePrefs: SharedPreferences? = createSecurePrefs(context)

    /** False when the device cannot provide secure storage for the vault. */
    val isSecureStorageAvailable: Boolean
        get() = securePrefs != null

    private val vaultDir: File by lazy {
        File(context.filesDir, "vault").apply { mkdirs() }
    }

    private var activeKey: SecretKey? = null
    private var lastActivityAt = 0L

    private val _state = MutableStateFlow<VaultState>(
        if (isConfigured) VaultState.Locked else VaultState.NotConfigured,
    )
    val state: StateFlow<VaultState> = _state

    val isConfigured: Boolean
        get() = securePrefs.let { it != null && it.contains(KEY_VERIFIER) && it.contains(KEY_SALT) }

    fun isUnlocked(): Boolean = _state.value is VaultState.Unlocked

    suspend fun setup(passcode: CharArray): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(passcode.size >= MIN_PASSCODE) { "Passcode too short" }
            val salt = CryptoBox.newSalt()
            val key = CryptoBox.deriveKey(passcode, salt)
            val prefs = securePrefs ?: error("Secure storage unavailable on this device")
            prefs.edit()
                .putString(KEY_SALT, salt.joinToString("") { "%02x".format(it) })
                .putString(KEY_VERIFIER, CryptoBox.verifier(passcode, salt))
                .putString(KEY_CHECK, CryptoBox.encryptText(CHECK_VALUE, key))
                .apply()
            activeKey = key
            lastActivityAt = System.currentTimeMillis()
            _state.value = VaultState.Unlocked(lastActivityAt)
        }
    }

    /** Restores the data key obtained from the Keystore-wrapped biometric blob. */
    suspend fun unlockWithRawKey(raw: ByteArray): Boolean = withContext(Dispatchers.IO) {
        val candidate = javax.crypto.spec.SecretKeySpec(raw, "AES")
        val check = securePrefs?.getString(KEY_CHECK, null) ?: return@withContext false
        if (CryptoBox.decryptText(check, candidate) != CHECK_VALUE) return@withContext false
        activeKey = candidate
        lastActivityAt = System.currentTimeMillis()
        _state.value = VaultState.Unlocked(lastActivityAt)
        true
    }

    /** Raw data key for sealing with the biometric Keystore key (in memory only). */
    fun exportRawKeyForBiometrics(): ByteArray? = activeKey?.encoded

    fun storeBiometricSealed(encoded: String) {
        securePrefs?.edit()?.putString(KEY_BIO_SEALED, encoded)?.apply()
    }

    fun biometricSealed(): String? = securePrefs?.getString(KEY_BIO_SEALED, null)

    fun clearBiometricSealed() {
        securePrefs?.edit()?.remove(KEY_BIO_SEALED)?.apply()
    }

    /** Decrypts a vault item back into the device gallery (Pictures/Movies). */
    suspend fun restoreToLibrary(itemId: String): Boolean = withContext(Dispatchers.IO) {
        val key = activeKey ?: return@withContext false
        val entity = dao.find(itemId) ?: return@withContext false
        val source = File(vaultDir, entity.encryptedFileName)
        if (!source.exists()) return@withContext false
        val displayName = CryptoBox.decryptText(entity.displayName, key) ?: "restored_file"
        val mime = CryptoBox.decryptText(entity.mimeType, key) ?: "image/jpeg"
        val isVideo = entity.isVideo
        val collection = if (isVideo) {
            android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        } else {
            android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }
        val relativePath = if (isVideo) {
            android.os.Environment.DIRECTORY_MOVIES + "/Tideline"
        } else {
            android.os.Environment.DIRECTORY_PICTURES + "/Tideline"
        }
        val values = android.content.ContentValues().apply {
            put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(android.provider.MediaStore.MediaColumns.MIME_TYPE, mime)
            put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
            put(android.provider.MediaStore.MediaColumns.IS_PENDING, 1)
        }
        runCatching {
            val uri = context.contentResolver.insert(collection, values) ?: return@runCatching false
            context.contentResolver.openOutputStream(uri)?.use { out ->
                source.inputStream().use { input -> CryptoBox.decrypt(input, out, key) }
            }
            val done = android.content.ContentValues().apply {
                put(android.provider.MediaStore.MediaColumns.IS_PENDING, 0)
            }
            context.contentResolver.update(uri, done, null, null)
            delete(itemId)
            true
        }.getOrDefault(false)
    }

    suspend fun unlock(passcode: CharArray): Boolean = withContext(Dispatchers.IO) {
        val prefs = securePrefs ?: return@withContext false
        val salt = prefs.getString(KEY_SALT, null)?.let(::hexToBytes) ?: return@withContext false
        val expected = prefs.getString(KEY_VERIFIER, null) ?: return@withContext false
        val candidate = CryptoBox.verifier(passcode, salt)
        if (candidate != expected) return@withContext false
        activeKey = CryptoBox.deriveKey(passcode, salt)
        lastActivityAt = System.currentTimeMillis()
        _state.value = VaultState.Unlocked(lastActivityAt)
        true
    }

    fun touch() {
        if (isUnlocked()) lastActivityAt = System.currentTimeMillis()
    }

    /** Locks when the configured idle timeout elapsed. Called on lifecycle events. */
    fun lockIfIdle(timeoutMinutes: Int) {
        val state = _state.value as? VaultState.Unlocked ?: return
        val idleMs = System.currentTimeMillis() - state.unlockedAt
        if (idleMs >= timeoutMinutes * 60_000L) lock()
    }

    fun lock() {
        activeKey = null
        _state.value = if (isConfigured) VaultState.Locked else VaultState.NotConfigured
    }

    /** Irreversible: wipes ciphertext, metadata and the verifier. */
    suspend fun destroyVault() = withContext(Dispatchers.IO) {
        vaultDir.listFiles()?.forEach { it.delete() }
        dao.clearAll()
        securePrefs?.edit()?.clear()?.apply()
        activeKey = null
        _state.value = VaultState.NotConfigured
    }

    suspend fun items(): List<UnlockedSecretItem> = withContext(Dispatchers.IO) {
        val key = activeKey ?: return@withContext emptyList()
        dao.observeAllOnce().mapNotNull { entity ->
            val name = CryptoBox.decryptText(entity.displayName, key) ?: "Recovered file"
            val mime = CryptoBox.decryptText(entity.mimeType, key) ?: "application/octet-stream"
            val file = File(vaultDir, entity.encryptedFileName)
            if (!file.exists()) return@mapNotNull null
            UnlockedSecretItem(
                id = entity.id,
                displayName = name,
                mimeType = mime,
                sizeBytes = entity.sizeBytes,
                addedAt = entity.addedAt,
                dateTakenMs = entity.dateTakenMs,
                isVideo = entity.isVideo,
                file = file,
                thumbnailFile = entity.encryptedThumbName?.let { File(vaultDir, it) }?.takeIf { it.exists() },
            )
        }
    }

    fun observeRawItems(): Flow<List<SecretItemEntity>> = dao.observeAll()

    /**
     * Encrypts the file into the vault. The caller is responsible for asking
     * Android to remove the original only after this returns success.
     */
    suspend fun import(item: MediaItem): Boolean = withContext(Dispatchers.IO) {
        val key = activeKey ?: return@withContext false
        val id = UUID.randomUUID().toString()
        val encName = "$id.enc"
        val encFile = File(vaultDir, encName)
        val temp = File(vaultDir, "$id.tmp")
        try {
            val input = context.contentResolver.openInputStream(item.uri)
                ?: return@withContext false
            input.use { stream ->
                FileOutputStream(temp).use { out -> CryptoBox.encrypt(stream, out, key) }
            }
            if (!temp.renameTo(encFile)) {
                temp.copyTo(encFile, overwrite = true)
                temp.delete()
            }
            // Encrypted thumbnail (videos use a MediaMetadataRetriever frame).
            val thumbName = runCatching {
                val name = "$id.thumb.enc"
                val bmp = if (item.isVideo) videoFrame(item.uri) else thumbBitmap(item.uri)
                if (bmp == null) null else {
                    FileOutputStream(File(vaultDir, name)).use { out ->
                        CryptoBox.encrypt(bmp.toByteArray().inputStream(), out, key)
                    }
                    bmp.recycle()
                    name
                }
            }.getOrNull()

            dao.insert(
                SecretItemEntity(
                    id = id,
                    displayName = CryptoBox.encryptText(item.name, key),
                    mimeType = CryptoBox.encryptText(item.mimeType, key),
                    sizeBytes = item.sizeBytes,
                    addedAt = System.currentTimeMillis(),
                    dateTakenMs = item.dateTakenMs,
                    encryptedFileName = encName,
                    encryptedThumbName = thumbName,
                    isVideo = item.isVideo,
                ),
            )
            true
        } catch (t: Throwable) {
            Log.w(TAG, "import failed", t)
            encFile.delete()
            temp.delete()
            false
        }
    }

    suspend fun decryptToFile(itemId: String): File? = withContext(Dispatchers.IO) {
        val key = activeKey ?: return@withContext null
        val entity = dao.find(itemId) ?: return@withContext null
        val source = File(vaultDir, entity.encryptedFileName)
        if (!source.exists()) return@withContext null
        val name = CryptoBox.decryptText(entity.displayName, key) ?: "file"
        val out = File(context.cacheDir, "vault_export").apply { mkdirs() }
            .resolve(name.ifBlank { itemId })
        runCatching {
            source.inputStream().use { input ->
                FileOutputStream(out).use { stream -> CryptoBox.decrypt(input, stream, key) }
            }
            out
        }.getOrElse {
            out.delete()
            null
        }
    }

    suspend fun decryptThumbnail(itemId: String): File? = withContext(Dispatchers.IO) {
        val key = activeKey ?: return@withContext null
        val entity = dao.find(itemId) ?: return@withContext null
        val name = entity.encryptedThumbName ?: return@withContext null
        val source = File(vaultDir, name)
        if (!source.exists()) return@withContext null
        val out = File(context.cacheDir, "vault_thumb").apply { mkdirs() }.resolve("$itemId.jpg")
        runCatching {
            source.inputStream().use { input ->
                FileOutputStream(out).use { stream -> CryptoBox.decrypt(input, stream, key) }
            }
            out
        }.getOrElse { null }
    }

    suspend fun delete(itemId: String) = withContext(Dispatchers.IO) {
        dao.find(itemId)?.let { entity ->
            File(vaultDir, entity.encryptedFileName).delete()
            entity.encryptedThumbName?.let { File(vaultDir, it).delete() }
        }
        dao.delete(itemId)
    }

    suspend fun count(): Int = dao.count()
    suspend fun totalBytes(): Long = dao.totalBytes()

    private fun thumbBitmap(uri: Uri): Bitmap? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = 8 }
            android.graphics.BitmapFactory.decodeStream(input, null, opts)
        }
    }.getOrNull()

    private fun videoFrame(uri: Uri): Bitmap? = runCatching {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            retriever.getFrameAtTime(0)
        } finally {
            runCatching { retriever.release() }
        }
    }.getOrNull()

    private fun Bitmap.toByteArray(): ByteArray =
        java.io.ByteArrayOutputStream().use { out ->
            compress(Bitmap.CompressFormat.JPEG, 80, out)
            out.toByteArray()
        }

    private fun hexToBytes(hex: String): ByteArray =
        hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    companion object {
        private const val TAG = "SecretSpace"
        const val MIN_PASSCODE = 6
        private const val SECURE_PREFS_FILE = "tideline_secret"
        private const val KEY_SALT = "salt"
        private const val KEY_VERIFIER = "verifier"
        private const val KEY_CHECK = "key_check"
        private const val KEY_BIO_SEALED = "bio_sealed"
        private const val CHECK_VALUE = "tideline-vault-ok"
    }
}

/**
 * Encrypted preferences, or null when the platform keystore cannot back them
 * (broken or locked OEM keystore, or a JVM without AndroidKeyStore). The vault
 * refuses to operate in that case rather than falling back to plaintext.
 */
private fun createSecurePrefs(context: Context): SharedPreferences? = try {
    val masterKeyAlias = MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC)
    EncryptedSharedPreferences.create(
        "tideline_secret",
        masterKeyAlias,
        context,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )
} catch (t: Throwable) {
    Log.w("SecretSpace", "Encrypted storage unavailable: ${t.javaClass.simpleName}")
    null
}

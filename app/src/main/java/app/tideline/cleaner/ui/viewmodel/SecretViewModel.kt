package app.tideline.cleaner.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tideline.cleaner.core.AppGraph
import app.tideline.cleaner.data.secret.UnlockedSecretItem
import app.tideline.cleaner.data.secret.VaultState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SecretUiState(
    val vault: VaultState = VaultState.NotConfigured,
    val items: List<UnlockedSecretItem> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
    val message: String? = null,
    val importProgress: Pair<Int, Int>? = null,
    val premiumRequired: Boolean = false,
    val thumbnails: Map<String, java.io.File> = emptyMap(),
)

class SecretViewModel(private val graph: AppGraph) : ViewModel() {

    private val _state = MutableStateFlow(SecretUiState())
    val state: StateFlow<SecretUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            graph.secretSpace.state.collect { vault ->
                _state.value = _state.value.copy(vault = vault)
                if (vault is VaultState.Unlocked) refreshItems()
            }
        }
    }

    fun checkPremium() {
        viewModelScope.launch {
            val premium = withContext(Dispatchers.IO) { graph.entitlements.isPremium() }
            _state.value = _state.value.copy(premiumRequired = !premium)
        }
    }

    fun setup(passcode: String, confirm: String) {
        viewModelScope.launch {
            when {
                passcode.length < 6 -> _state.value = _state.value.copy(error = "Use at least 6 characters")
                passcode != confirm -> _state.value = _state.value.copy(error = "Passcodes don't match")
                else -> {
                    val result = graph.secretSpace.setup(passcode.toCharArray())
                    result.onSuccess {
                        graph.preferences.setSecretPasscodeEnabled(true)
                        _state.value = _state.value.copy(error = null, message = "Secret Space created")
                        refreshItems()
                    }.onFailure {
                        _state.value = _state.value.copy(error = it.message ?: "Could not create Secret Space")
                    }
                }
            }
        }
    }

    fun unlock(passcode: String) {
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, error = null)
            val ok = graph.secretSpace.unlock(passcode.toCharArray())
            _state.value = _state.value.copy(
                loading = false,
                error = if (ok) null else "That passcode doesn't match",
            )
            if (ok) refreshItems()
        }
    }

    fun unlockWithBiometricKey(rawKey: ByteArray) {
        viewModelScope.launch {
            val ok = graph.secretSpace.unlockWithRawKey(rawKey)
            if (!ok) _state.value = _state.value.copy(error = "Biometric unlock failed")
            else refreshItems()
        }
    }

    fun lock() {
        graph.secretSpace.lock()
        _state.value = _state.value.copy(items = emptyList())
    }

    fun refreshItems() {
        viewModelScope.launch {
            val items = withContext(Dispatchers.IO) { graph.secretSpace.items() }
            _state.value = _state.value.copy(items = items)
            val thumbs = withContext(Dispatchers.IO) {
                items.mapNotNull { item ->
                    graph.secretSpace.decryptThumbnail(item.id)?.let { item.id to it }
                }.toMap()
            }
            _state.value = _state.value.copy(thumbnails = thumbs)
        }
    }

    /** Adds items chosen through the system photo picker. */
    fun importUris(uris: List<android.net.Uri>, onNeedSystemConsent: (android.content.IntentSender, Int) -> Unit) {
        val ids = uris.mapNotNull { uri ->
            runCatching { android.content.ContentUris.parseId(uri) }.getOrNull()
        }
        if (ids.isEmpty()) {
            _state.value = _state.value.copy(error = "Those items can't be imported")
            return
        }
        importItems(ids, onNeedSystemConsent)
    }

    /**
     * Encrypts the chosen library items, then asks Android to remove the
     * originals through the normal delete request (never silently).
     */
    fun importItems(ids: List<Long>, onNeedSystemConsent: (android.content.IntentSender, Int) -> Unit) {
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, importProgress = 0 to ids.size)
            val items = withContext(Dispatchers.IO) { graph.media.findByIds(ids) }
            var done = 0
            val imported = mutableListOf<app.tideline.cleaner.data.model.MediaItem>()
            withContext(Dispatchers.IO) {
                for (item in items) {
                    val ok = graph.secretSpace.import(item)
                    if (ok) imported += item
                    done++
                    _state.value = _state.value.copy(importProgress = done to items.size)
                }
            }
            val sender = withContext(Dispatchers.IO) {
                graph.deletion.createSystemDeleteRequest(imported)
            }
            _state.value = _state.value.copy(
                loading = false,
                importProgress = null,
                message = "Encrypted ${imported.size} item(s)",
            )
            refreshItems()
            if (sender != null) onNeedSystemConsent(sender, imported.size)
        }
    }

    fun restoreToLibrary(item: UnlockedSecretItem) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { graph.secretSpace.restoreToLibrary(item.id) }
            _state.value = _state.value.copy(
                message = if (ok) "Restored to your library" else "Could not restore that file",
            )
            refreshItems()
        }
    }

    fun exportCopy(item: UnlockedSecretItem) {
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) { graph.secretSpace.decryptToFile(item.id) }
            _state.value = _state.value.copy(
                message = if (file != null) "Exported to ${file.name}" else "Export failed",
            )
        }
    }

    fun deleteItem(item: UnlockedSecretItem) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { graph.secretSpace.delete(item.id) }
            refreshItems()
        }
    }

    fun destroyVault() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { graph.secretSpace.destroyVault() }
            graph.preferences.setSecretPasscodeEnabled(false)
            _state.value = _state.value.copy(items = emptyList(), message = "Secret Space removed")
        }
    }

    fun consumeMessage() {
        _state.value = _state.value.copy(message = null, error = null)
    }
}

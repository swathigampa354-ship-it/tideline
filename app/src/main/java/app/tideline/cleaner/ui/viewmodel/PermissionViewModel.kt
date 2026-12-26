package app.tideline.cleaner.ui.viewmodel

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import app.tideline.cleaner.core.AppGraph
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class MediaAccess { FULL, PARTIAL, DENIED }

data class PermissionUiState(
    val mediaAccess: MediaAccess = MediaAccess.DENIED,
    val notificationsGranted: Boolean = false,
    val notificationsRequestable: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
    val firstRequestDone: Boolean = false,
)

/**
 * Centralises the Android 13/14 media permission matrix:
 *  - 34+ READ_MEDIA_IMAGES/VIDEO + READ_MEDIA_VISUAL_USER_SELECTED => partial access
 *  - 33  READ_MEDIA_IMAGES/VIDEO
 *  - 26-32 READ_EXTERNAL_STORAGE
 */
class PermissionViewModel(private val graph: AppGraph) : ViewModel() {

    private val _state = MutableStateFlow(PermissionUiState())
    val state: StateFlow<PermissionUiState> = _state.asStateFlow()

    fun refresh(context: Context) {
        val app = context.applicationContext
        val access = when {
            granted(app, Manifest.permission.READ_MEDIA_IMAGES) || granted(app, "android.permission.READ_MEDIA_VIDEO") -> MediaAccess.FULL
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                granted(app, "android.permission.READ_MEDIA_VISUAL_USER_SELECTED") -> MediaAccess.PARTIAL
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU &&
                granted(app, Manifest.permission.READ_EXTERNAL_STORAGE) -> MediaAccess.FULL
            else -> MediaAccess.DENIED
        }
        val notifications = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            granted(app, Manifest.permission.POST_NOTIFICATIONS)
        } else {
            true
        }
        _state.value = _state.value.copy(
            mediaAccess = access,
            notificationsGranted = notifications,
        )
    }

    fun mediaPermissions(): Array<String> = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
            "android.permission.READ_MEDIA_VISUAL_USER_SELECTED",
        )
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
        )
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    fun notificationPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            emptyArray()
        }

    fun markRequested() {
        _state.value = _state.value.copy(firstRequestDone = true)
    }

    private fun granted(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}

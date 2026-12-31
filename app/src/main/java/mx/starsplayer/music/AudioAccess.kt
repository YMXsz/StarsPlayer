package mx.starsplayer.music

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

internal data class AudioAccess(
    val granted: Boolean,
    val showWelcome: Boolean,
    val isRequesting: Boolean,
    val needsSettings: Boolean,
    val wasDenied: Boolean,
    val request: () -> Unit,
    val finishOnboarding: () -> Unit,
)

// Getting the media permission is only the first step, not completion of onboarding.
internal fun showFirstLaunchWelcome(completed: Boolean): Boolean = !completed

internal fun openAudioSettings(denials: Int, shouldShowRationale: Boolean): Boolean =
    denials >= 2 && !shouldShowRationale

@Composable
internal fun rememberAudioAccess(activity: ComponentActivity): AudioAccess {
    val preferences = remember(activity) {
        activity.getSharedPreferences("stars_player_first_launch", Context.MODE_PRIVATE)
    }
    val permission = if (Build.VERSION.SDK_INT >= 33) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
    fun isGranted() = ContextCompat.checkSelfPermission(activity, permission) == PackageManager.PERMISSION_GRANTED
    fun shouldShowRationale() = ActivityCompat.shouldShowRequestPermissionRationale(activity, permission)

    var granted by remember(activity) { mutableStateOf(isGranted()) }
    var completed by remember(preferences) { mutableStateOf(preferences.getBoolean("completed", false)) }
    var denials by remember(preferences) { mutableIntStateOf(preferences.getInt("audio_denials", 0)) }
    var rationale by remember(activity) { mutableStateOf(shouldShowRationale()) }
    var requesting by rememberSaveable { mutableStateOf(false) }

    fun refreshPermission() {
        granted = isGranted()
        rationale = shouldShowRationale()
        if (granted && denials > 0) {
            denials = 0
            preferences.edit { remove("audio_denials") }
        }
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { accepted ->
        requesting = false
        if (!accepted && !isGranted()) {
            denials = (denials + 1).coerceAtMost(2)
            preferences.edit { putInt("audio_denials", denials) }
        }
        refreshPermission()
    }
    DisposableEffect(activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshPermission()
        }
        activity.lifecycle.addObserver(observer)
        onDispose { activity.lifecycle.removeObserver(observer) }
    }

    return AudioAccess(
        granted = granted,
        showWelcome = showFirstLaunchWelcome(completed),
        isRequesting = requesting,
        needsSettings = openAudioSettings(denials, rationale),
        wasDenied = denials > 0,
        finishOnboarding = {
            if (isGranted() && !completed) {
                preferences.edit { putBoolean("completed", true) }
                completed = true
            }
        },
        request = {
            if (!requesting) {
                refreshPermission()
                if (!granted) {
                    if (openAudioSettings(denials, rationale)) {
                        activity.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", activity.packageName, null))
                        )
                    } else {
                        requesting = true
                        launcher.launch(permission)
                    }
                }
            }
        },
    )
}

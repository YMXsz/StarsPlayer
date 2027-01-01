package mx.starsplayer.music

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaRoute2Info
import android.media.MediaRouter2
import android.media.RouteDiscoveryPreference
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioMixedText as Text
import kotlinx.coroutines.delay

internal enum class OutputGlyph { Local, Headphones, BluetoothSpeaker, External }
internal data class MediaOutput(val glyph: OutputGlyph = OutputGlyph.Local, val name: String? = null)

private val headphoneName = Regex(
    """(?i)(airpods|earbuds?|headphones?|headset|earphones?|tws|(?:^|[\s_-])buds(?:$|[\s_-])|galaxy buds|freebuds|freeclip|freebuds|redmi buds|beats (?:fit|studio|solo|flex)|(?:^|\s)(?:wf|wh)-\d|耳机|耳塞)"""
)
private val speakerName = Regex("""(?i)(speaker|soundbar|音箱|音响|扬声器|车载|car audio)""")

// A2DP is a transport, not a product category. Unknown devices deliberately keep
// the generic Bluetooth speaker glyph rather than assuming every pairing is a headset.
internal fun outputGlyph(type: Int, name: String): OutputGlyph = when (type) {
    AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE,
    AudioDeviceInfo.TYPE_BUILTIN_EARPIECE, AudioDeviceInfo.TYPE_UNKNOWN -> OutputGlyph.Local
    AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
    AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_BLE_HEADSET,
    AudioDeviceInfo.TYPE_HEARING_AID -> OutputGlyph.Headphones
    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO ->
        if (!speakerName.containsMatchIn(name) && headphoneName.containsMatchIn(name))
            OutputGlyph.Headphones else OutputGlyph.BluetoothSpeaker
    AudioDeviceInfo.TYPE_BLE_SPEAKER, AudioDeviceInfo.TYPE_BLE_BROADCAST -> OutputGlyph.BluetoothSpeaker
    else -> OutputGlyph.External
}

private val mediaAttributes by lazy { AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build() }

private fun readMediaOutput(audio: AudioManager, router: MediaRouter2): MediaOutput {
    val selected = runCatching { router.systemController.selectedRoutes }.getOrDefault(emptyList())
    val route = selected.firstOrNull()
    val devices = if (Build.VERSION.SDK_INT >= 33)
        runCatching { audio.getAudioDevicesForAttributes(mediaAttributes) }.getOrDefault(emptyList())
    else {
        // On 31–32, match the system controller's selected route, never merely
        // the first connected Bluetooth device.
        val chosen = route?.name?.toString()
        runCatching { audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).filter {
            it.productName.toString().equals(chosen, ignoreCase = true)
        } }.getOrDefault(emptyList())
    }
    val device = devices.firstOrNull { outputGlyph(it.type, it.productName.toString()) != OutputGlyph.Local }
        ?: devices.firstOrNull()
    if (device != null) {
        val name = device.productName.toString()
        val glyph = outputGlyph(device.type, name)
        return MediaOutput(glyph, name.takeIf { glyph != OutputGlyph.Local && it.isNotBlank() })
    }
    if (Build.VERSION.SDK_INT >= 34 && route != null) {
        val name = route.name.toString()
        val glyph = when (route.type) {
            MediaRoute2Info.TYPE_BUILTIN_SPEAKER, MediaRoute2Info.TYPE_UNKNOWN -> OutputGlyph.Local
            MediaRoute2Info.TYPE_BLE_HEADSET, MediaRoute2Info.TYPE_HEARING_AID,
            MediaRoute2Info.TYPE_WIRED_HEADPHONES, MediaRoute2Info.TYPE_WIRED_HEADSET,
            MediaRoute2Info.TYPE_USB_HEADSET -> OutputGlyph.Headphones
            MediaRoute2Info.TYPE_BLUETOOTH_A2DP -> outputGlyph(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, name)
            else -> OutputGlyph.External
        }
        return MediaOutput(glyph, name.takeIf { glyph != OutputGlyph.Local && it.isNotBlank() })
    }
    return MediaOutput()
}

@Composable
private fun rememberMediaOutput(audio: AudioManager, router: MediaRouter2, active: Boolean): State<MediaOutput> {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    return produceState(remember(audio, router) { readMediaOutput(audio, router) }, audio, router, active, lifecycle) {
        if (!active) return@produceState
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val refresh = { value = readMediaOutput(audio, router) }
            val callback = object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = refresh()
                override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = refresh()
            }
            audio.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
            try {
                // Device callbacks cover physical connections; periodic reconciliation
                // also catches transfers between two already-connected devices.
                while (true) {
                    refresh()
                    delay(350)
                }
            } finally {
                audio.unregisterAudioDeviceCallback(callback)
            }
        }
    }
}

private fun Context.openMediaOutput(router: MediaRouter2) {
    if (Build.VERSION.SDK_INT >= 34 && runCatching { router.showSystemOutputSwitcher() }.getOrDefault(false)) return
    // Android 12/13 and OEMs without the system dialog: expose only the public
    // controller's selected and transferable routes, and invoke a real transfer.
    val controller = router.systemController
    val transferable = if (Build.VERSION.SDK_INT >= 35) controller.transferableRoutes else router.routes
    val routes = (controller.selectedRoutes + transferable).distinctBy { it.id }
    val current = controller.selectedRoutes.firstOrNull()?.id
    AlertDialog.Builder(this)
        .setTitle(R.string.player_output_device)
        .setSingleChoiceItems(routes.map { it.name }.toTypedArray(), routes.indexOfFirst { it.id == current }) { dialog, index ->
            val route = routes[index]
            if (route.id != current) runCatching { router.transferTo(route) }
            dialog.dismiss()
        }
        .setNeutralButton(R.string.player_output_bluetooth_settings) { _, _ ->
            runCatching { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
        }
        .setNegativeButton(android.R.string.cancel, null)
        .show()
}

private const val OutputIconTransitionMillis = 220

// Match the optical sizes of the reference controls, not the 48dp touch target.
internal fun mediaOutputIconSize(glyph: OutputGlyph, idle: Boolean): Dp =
    (when (glyph) {
        OutputGlyph.BluetoothSpeaker -> 26
        OutputGlyph.Headphones -> 22
        else -> 20
    } - if (idle) 2 else 0).dp

/** Visible source-asset bounds: SF icons fit 88% of their slots; the
 * Bluetooth vector already reserves its own calibrated padding. */
internal fun mediaOutputVisualWidth(glyph: OutputGlyph, idle: Boolean): Dp =
    mediaOutputIconSize(glyph, idle) * (if (glyph == OutputGlyph.BluetoothSpeaker) 1f else .88f)

@Composable
internal fun MediaOutputButton(
    audioManager: AudioManager, active: Boolean, enabled: Boolean, idle: Boolean,
    showName: Boolean, touchSize: Dp, modifier: Modifier = Modifier, visualStartAligned: Boolean = false,
) {
    val context = LocalContext.current
    val router = remember(context) { MediaRouter2.getInstance(context) }
    val output by rememberMediaOutput(audioManager, router, active)
    // Register discovery only while the expanded player can show the output picker.
    DisposableEffect(router, active) {
        if (active) {
            val callback = object : MediaRouter2.RouteCallback() {}
            router.registerRouteCallback(context.mainExecutor, callback,
                RouteDiscoveryPreference.Builder(listOf(MediaRoute2Info.FEATURE_LIVE_AUDIO), false).build())
            onDispose { router.unregisterRouteCallback(callback) }
        } else onDispose {}
    }
    val controlScale = LocalTabletPortraitPlayerMetrics.current?.scale ?: 1f
    val description = stringResource(R.string.player_output_device)
    val tint = Color.White.copy(alpha = if (idle) .62f else .56f)
    Box(modifier.width(if (showName) 140.dp else touchSize).height(touchSize), contentAlignment = Alignment.Center) {
        Box(Modifier.size(touchSize).clickable(enabled = enabled, interactionSource = null,
            indication = null, role = Role.Button, onClickLabel = description,
            onClick = { context.openMediaOutput(router) }), contentAlignment = Alignment.Center) {
            AnimatedContent(targetState = output.glyph, contentAlignment = Alignment.Center,
                transitionSpec = {
                    val spec = tween<Float>(OutputIconTransitionMillis, easing = FastOutSlowInEasing)
                    (fadeIn(spec) + scaleIn(spec, initialScale = .72f)) togetherWith
                        (fadeOut(spec) + scaleOut(spec, targetScale = .72f))
                }, label = "output device icon") { glyph ->
                val size = mediaOutputIconSize(glyph, idle) * controlScale
                val optical = if (visualStartAligned) Modifier.offset(
                    x = (mediaOutputVisualWidth(glyph, idle) - mediaOutputVisualWidth(OutputGlyph.Local, false)) / 2
                ) else Modifier
                when (glyph) {
                    OutputGlyph.BluetoothSpeaker -> Icon(
                        painterResource(R.drawable.icon_media_output_bluetooth), description,
                        optical.size(size), tint = tint)
                    OutputGlyph.Headphones -> SfIcon("headphones", description, modifier = optical, tint = tint,
                        size = size, weight = FontWeight.Medium)
                    else -> AmllPlaybackIcon("airplay.audio", description, modifier = optical, tint = tint,
                        size = size, weight = FontWeight.Medium)
                }
            }
        }
        if (showName) AnimatedContent(
            targetState = output.name, modifier = Modifier.align(Alignment.BottomCenter).offset(y = 9.dp),
            transitionSpec = { fadeIn(tween(OutputIconTransitionMillis)) togetherWith fadeOut(tween(OutputIconTransitionMillis)) },
            label = "output device name"
        ) { name ->
            if (name != null) Text(name, color = tint, fontSize = 11.sp * controlScale, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

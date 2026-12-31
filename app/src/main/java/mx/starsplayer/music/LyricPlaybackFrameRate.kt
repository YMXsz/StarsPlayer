package mx.starsplayer.music

import android.os.Build
import android.view.View
import android.view.Window
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.abs

/** Prefer the display's current high refresh rate. If a smart-refresh panel has
 * already dropped to 60 Hz, request a supported high cadence instead of waiting
 * for the next touch gesture. Never request a different screen resolution. */
internal fun lyricPreferredRefreshRate(current: Float, matchingModes: List<Float>): Float {
    val rates = matchingModes.filter { it.isFinite() && it > 60.5f }
    if (rates.isEmpty()) return 0f
    if (current >= 89f) rates.firstOrNull { abs(it - current) < .5f }?.let { return it }
    return rates.filter { it >= 89f }.minOrNull() ?: rates.maxOrNull() ?: 0f
}

/** A sustained timed-lyric animation is equivalent to an active scroll. Give
 * Android the preference for this window only, for the full visible playing
 * session. A short touch/transition-time hint loses the vote between lines on
 * variable-refresh hardware. The OS may still limit the mode for power/thermal
 * policy; never change device settings. Restore on pause, exit and background. */
@Composable
internal fun PreferLyricPlaybackFrameRate(window: Window, host: View, active: Boolean) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(window, host, lifecycle, active) {
        var previousWindowRate: Float? = null
        var previousViewRate: Float? = null
        fun request() {
            if (!active || previousWindowRate != null) return
            val display = host.display ?: return
            val mode = display.mode
            val rate = lyricPreferredRefreshRate(mode.refreshRate, display.supportedModes
                .filter { it.physicalWidth == mode.physicalWidth && it.physicalHeight == mode.physicalHeight }
                .map { it.refreshRate })
            if (rate == 0f) return
            previousWindowRate = window.attributes.preferredRefreshRate
            if (abs(window.attributes.preferredRefreshRate - rate) > .5f) {
                window.attributes = window.attributes.apply { preferredRefreshRate = rate }
            }
            if (Build.VERSION.SDK_INT >= 35) {
                previousViewRate = host.requestedFrameRate
                host.requestedFrameRate = View.REQUESTED_FRAME_RATE_CATEGORY_HIGH
            }
        }
        fun restore() {
            previousWindowRate?.let { rate ->
                if (window.attributes.preferredRefreshRate != rate) {
                    window.attributes = window.attributes.apply { preferredRefreshRate = rate }
                }
            }
            previousWindowRate = null
            if (Build.VERSION.SDK_INT >= 35) {
                previousViewRate?.let { host.requestedFrameRate = it }
                previousViewRate = null
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> request()
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP, Lifecycle.Event.ON_DESTROY -> restore()
                else -> Unit
            }
        }
        if (active) {
            lifecycle.addObserver(observer)
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) request()
        }
        onDispose {
            if (active) lifecycle.removeObserver(observer)
            restore()
        }
    }
}

package mx.starsplayer.music

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import android.content.pm.ApplicationInfo
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.collectLatest
import kotlin.coroutines.coroutineContext


/** The stationary underlay uses a centered aspect-fill, not a stretched thumbnail. */
internal fun lyricifyUnderlayScale(viewAspect: Float, artworkAspect: Float, horizontal: Boolean): Float =
    if (horizontal) (artworkAspect / viewAspect).coerceAtLeast(1f)
    else (viewAspect / artworkAspect).coerceAtLeast(1f)

internal fun lyricCoverQuarterBounds(width: Int, height: Int, end: Boolean): IntArray {
    require(width > 0 && height > 0)
    val x = width / 2
    val y = height / 2
    return if (end) intArrayOf(x, y, width, height)
        else intArrayOf(0, 0, x.coerceAtLeast(1), y.coerceAtLeast(1))
}

private class FluidPulseTrace {
    private var started = 0L
    private var frames = 0
    private var peak = 0f
    private var low = Float.POSITIVE_INFINITY
    private var high = 0f
    fun record(output: Boolean, samples: Int, ms: Long, level: Float, travel: Float) {
        val now = SystemClock.uptimeMillis()
        if (started == 0L) started = now
        frames++
        peak = maxOf(peak, level)
        low = minOf(low, travel)
        high = maxOf(high, travel)
        if (now - started >= 1000L) {
            Log.i("StarsLyricPulse", "output=$output samples=$samples position=$ms peak=$peak travel=$low..$high frames=$frames")
            started=now; frames=0; peak=0f; low=Float.POSITIVE_INFINITY; high=0f
        }
    }
}

@Composable
internal fun rememberLyricsFluid(
    show: Boolean,
    motionActive: Boolean,
    audioOutputActive: Boolean,
    breathTrack: State<LyricBreathTrack>,
    positionMs: () -> Long,
    coverTexture: Bitmap?,
    portraitTexture: Bitmap?,
    coverBaseColor: Int,
    rawArtwork: Bitmap? = null,
    drawEnabled: () -> Boolean = { true },
): Modifier {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val strength = animateFloatAsState(if (show) 1f else 0f, tween(310), label = "lyric fluid coverage")
    val position = rememberUpdatedState(positionMs)
    val time = remember { mutableFloatStateOf(.8f) }
    val rendererContext = LocalContext.current
    val pulseEnvelope = remember { LyricifyPulseEnvelope() }
    val pulseTrace = remember { FluidPulseTrace() }
    val debugPulse = (rendererContext.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    val renderer = remember(debugPulse) { PlaybackFluidRenderer() }
    val motionAllowed = remember { mutableStateOf(true) }
    val artwork = remember(coverTexture, portraitTexture, coverBaseColor, rawArtwork, debugPulse) {
        coverTexture?.let { SharedFluidCover(portraitTexture ?: it, coverBaseColor, rawArtwork.takeIf { debugPulse }) }
    }
    var currentCover by remember { mutableStateOf<SharedFluidCover?>(null) }
    var previousCover by remember { mutableStateOf<SharedFluidCover?>(null) }
    val coverMix = remember { Animatable(1f) }
    LaunchedEffect(artwork, motionActive) {
        if (!motionActive || currentCover == null) {
            previousCover = null
            currentCover = artwork
            coverMix.snapTo(1f)
        } else if (currentCover !== artwork) {
            coverMix.snapTo(0f)
            previousCover = currentCover
            currentCover = artwork
            coverMix.animateTo(1f, tween(400))
            previousCover = null
        }
    }
    LaunchedEffect(motionActive, lifecycle) {
        if (!motionActive) return@LaunchedEffect
        val scale = coroutineContext[MotionDurationScale]
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            snapshotFlow { scale?.scaleFactor ?: 1f }.collectLatest { factor ->
                motionAllowed.value = factor > 0f
                if (factor <= 0f) return@collectLatest
                var previous = withFrameNanos { it }
                while (true) {
                    val now = withFrameNanos { it }
                    val elapsed = now - previous
                    if (elapsed >= 32_000_000L) {
                        time.floatValue = (time.floatValue +
                            elapsed.coerceAtMost(90_000_000L) / (1e9f * factor.coerceAtLeast(.5f))) % SharedFluidLoopSeconds
                        previous = now
                    }
                }
            }
        }
    }

    return Modifier.drawWithCache {
        onDrawBehind {
            // The original fallback remains ready for initial EGL draw or surface loss,
            // but must not execute a second full-screen renderer under an opaque native frame.
            if (!drawEnabled()) return@onDrawBehind
            if (currentCover == null && previousCover == null || size.width < 1f || size.height < 1f) return@onDrawBehind
            val amount = strength.value
            val hasOutput = show && audioOutputActive && motionAllowed.value
            val seconds = time.floatValue
            val ms = if (hasOutput || (debugPulse && show)) position.value() else 0L
            val track = breathTrack.value
            val liveLevel = if (hasOutput) track.levelAt(ms) else 0f
            val imageScale = if (hasOutput) {
                pulseEnvelope.update(seconds, true, track.levelAt((ms - 25).coerceAtLeast(0)),
                    track.levelAt((ms - 17).coerceAtLeast(0)), track.levelAt((ms - 8).coerceAtLeast(0)), liveLevel)
            } else pulseEnvelope.update(seconds, false, 0f, 0f, 0f, 0f)
            if (debugPulse && show) pulseTrace.record(hasOutput, track.levels.size, ms, liveLevel, sharedFluidPulseTravel(imageScale))
            renderer.update(size.width, size.height, seconds, imageScale, amount)
            drawIntoCanvas {
                val mix = coverMix.value
                renderer.draw(it.nativeCanvas, previousCover, if (currentCover == null) 1f-mix else 1f)
                renderer.draw(it.nativeCanvas, currentCover, mix)
                renderer.drawShade(it.nativeCanvas)
            }
        }
    }
}
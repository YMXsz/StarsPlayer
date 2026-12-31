package mx.starsplayer.music

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ComposeShader
import android.graphics.LinearGradient
import android.graphics.PorterDuff
import android.graphics.Shader
import android.net.Uri
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.collectLatest
import kotlin.coroutines.coroutineContext
import kotlin.math.cos
import kotlin.math.sin

private const val SampleSize = 48
private val fadeCurve = CubicBezierEasing(0.2f, 0.55f, 0.36f, 1f)

internal data class PlayerArtwork(
    val bitmap: Bitmap?, val colors: List<Int>, val lyricTexture: Bitmap? = null,
    val portraitLyricTexture: Bitmap? = null,
    val pearFluidTexture: Bitmap? = null,
)

// Publish the new cover and its palette together. Keep the old pair while decoding.
@Composable
internal fun rememberPlayerArtwork(context: Context, uri: Uri?, fallbackUri: Uri? = null): State<PlayerArtwork> =
    produceState(PlayerArtwork(null, defaultAlbumPalette), uri, fallbackUri) {
        value = withContext(Dispatchers.IO) {
            val bitmap = uri?.let { loadArtwork(context, it, 768) }
                ?: fallbackUri?.takeIf { it != uri }?.let { loadArtwork(context, it, 768) }
            if (bitmap == null) {
                PlayerArtwork(null, defaultAlbumPalette)
            } else {
                val pixels = sampleAlbumPixels(bitmap)
                val colors = albumPalette(pixels, SampleSize)
                val thumbnail = lyricifyArtworkPixels(pixels, SampleSize, colors[0])
                val texture = Bitmap.createBitmap(thumbnail,
                    LyricTextureSide, LyricTextureSide, Bitmap.Config.ARGB_8888)
                val portrait = Bitmap.createBitmap(lyricifyPortraitCoverRegions(thumbnail, LyricTextureSide),
                    LyricTextureSide, LyricTextureSide, Bitmap.Config.ARGB_8888)
                val pear = Bitmap.createBitmap(pearSoftArtwork(thumbnail, LyricTextureSide),
                    LyricTextureSide, LyricTextureSide, Bitmap.Config.ARGB_8888)
                PlayerArtwork(bitmap, colors, texture, portrait, pear)
            }
        }
    }

internal fun sampleAlbumPalette(bitmap: Bitmap): List<Int> =
    albumPalette(sampleAlbumPixels(bitmap), SampleSize)

internal fun sampleAlbumPixels(bitmap: Bitmap, size: Int = SampleSize, inset: Int = 0): IntArray {
    require(size > 0 && inset >= 0 && inset <= (size - 1) / 2)
    val sample = Bitmap.createScaledBitmap(bitmap, size, size, true)
    val side = size - 2 * inset
    val pixels = IntArray(side * side)
    sample.getPixels(pixels, 0, side, inset, inset, side, side)
    if (sample !== bitmap) sample.recycle()
    return pixels
}

private fun albumBrush(colors: List<Int>, width: Float, height: Float): Brush {
    fun column(i: Int) = LinearGradient(0f, 0f, 0f, height,
        intArrayOf(colors[i], colors[i + 2], colors[i + 4]), floatArrayOf(0f, 0.4f, 1f), Shader.TileMode.CLAMP)
    val mask = LinearGradient(0f, 0f, width, 0f, 0, -1, Shader.TileMode.CLAMP)
    val right = ComposeShader(column(1), mask, PorterDuff.Mode.DST_IN)
    return ShaderBrush(ComposeShader(column(0), right, PorterDuff.Mode.SRC_OVER))
}

private data class DriftSpot(
    val anchor: Offset, val travel: Offset, val radius: Size, val phaseOffset: Float, val harmonic: Float,
) {
    fun center(phase: Float) = Offset(
        anchor.x + travel.x * cos(phase + phaseOffset),
        anchor.y + travel.y * sin(phase * harmonic + phaseOffset),
    )
}

private val driftSpots = listOf(
    DriftSpot(Offset(.35f, .19f), Offset(.32f, .145f), Size(.73f, .51f), .65f, 1f),
    DriftSpot(Offset(.65f, .40f), Offset(.29f, .14f), Size(.68f, .46f), 2.35f, 1f),
    DriftSpot(Offset(.47f, .59f), Offset(.25f, .12f), Size(.76f, .51f), 4.45f, 2f),
)

private const val DriftFrameNanos = 33_000_000L
private const val DriftLoopSeconds = 37.0
internal fun playbackDriftPhase(seconds: Double): Float =
    ((seconds % DriftLoopSeconds) / DriftLoopSeconds * 2.0 * Math.PI).toFloat()

internal class PlayerBackgroundFrame(
    val base: Brush,
    val lights: List<Brush>,
    val width: Float,
    val height: Float,
    val colors: List<Int>,
)

/** One shared color field in sheet coordinates. Only its cached soft regions move. */
internal class PlayerBackground(
    private val frame: State<PlayerBackgroundFrame>,
    private val time: State<Double>,
) {
    val colors: List<Int> get() = frame.value.colors

    fun draw(scope: DrawScope, origin: Offset = Offset.Zero, opacity: Float = 1f) = with(scope) {
        val field = frame.value
        val viewport = size
        clipRect {
            translate(left = -origin.x, top = -origin.y) {
                drawRect(field.base, topLeft = origin, size = viewport, alpha = opacity)
                if (field.lights.isNotEmpty()) {
                    val phase = playbackDriftPhase(time.value)
                    for (index in driftSpots.indices) {
                        val spot = driftSpots[index]
                        val center = spot.center(phase)
                        withTransform({
                            translate(field.width * center.x, field.height * center.y)
                            scale(field.width * spot.radius.width, field.height * spot.radius.height, Offset.Zero)
                        }) {
                            drawCircle(field.lights[index], radius = 1f, center = Offset.Zero, alpha = opacity)
                        }
                    }
                }
            }
        }
    }
}

private fun playbackDriftBrush(color: Int, opacity: Float): Brush {
    val tint = Color(color)
    return ShaderBrush(android.graphics.RadialGradient(
        0f, 0f, 1f,
        intArrayOf(tint.copy(alpha = opacity).toArgb(), tint.copy(alpha = opacity * .59f).toArgb(),
            tint.copy(alpha = opacity * .16f).toArgb(), tint.copy(alpha = 0f).toArgb()),
        floatArrayOf(0f, .47f, .78f, 1f), Shader.TileMode.CLAMP,
    ))
}

@Composable
internal fun rememberPlayerBackground(
    target: List<Int>, idle: Boolean, expanded: Boolean, width: Float, height: Float,
    artworkAvailable: Boolean, motionActive: Boolean,
): PlayerBackground {
    val displayed = remember { mutableStateOf(target) }
    LaunchedEffect(target, expanded) {
        val start = displayed.value
        if (expanded && start != target) {
            animate(0f, 1f, animationSpec = tween(400, easing = fadeCurve)) { t, _ ->
                displayed.value = start.indices.map { ColorUtils.blendARGB(start[it], target[it], t) }
            }
        }
        displayed.value = target
    }
    val frame = remember(idle, artworkAvailable, width, height) {
        derivedStateOf {
            val colors = displayed.value
            val lights = if (idle || !artworkAvailable) emptyList() else listOf(
                playbackDriftBrush(ColorUtils.blendARGB(colors[0], android.graphics.Color.WHITE, .14f), .74f),
                playbackDriftBrush(ColorUtils.blendARGB(colors[3], colors[5], .52f), .64f),
                playbackDriftBrush(ColorUtils.blendARGB(colors[2], colors[4], .21f), .60f),
            )
            PlayerBackgroundFrame(if (idle) idlePlayerBrush(height) else albumBrush(colors, width, height),
                lights, width, height, colors)
        }
    }
    val time = remember { mutableDoubleStateOf(2.0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(motionActive, artworkAvailable, lifecycle) {
        if (!motionActive || !artworkAvailable) return@LaunchedEffect
        val motionScale = coroutineContext[MotionDurationScale]
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            snapshotFlow { motionScale?.scaleFactor ?: 1f }.collectLatest { scale ->
                if (scale <= 0f) return@collectLatest
                var previous = withFrameNanos { it }
                while (true) {
                    val now = withFrameNanos { it }
                    val elapsed = now - previous
                    if (elapsed >= DriftFrameNanos) {
                        time.doubleValue = (time.doubleValue +
                            elapsed.coerceAtMost(100_000_000L) / (1e9 * scale.coerceAtLeast(.5f))) % DriftLoopSeconds
                        previous = now
                    }
                }
            }
        }
    }
    return remember(frame, time) { PlayerBackground(frame, time) }
}

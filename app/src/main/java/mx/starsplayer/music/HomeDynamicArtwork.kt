package mx.starsplayer.music

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.cos
import kotlin.math.sin

/** Stable style identifiers; saved recommendations keep their original identity. */
internal enum class HomeMixStyle(
    val ground: Color,
    val wash: Color,
    val light: Color,
    val accent: Color,
    val deep: Color,
) {
    Flow(Color(0xff152d6c), Color(0xff177b8f), Color(0xff52d9c7), Color(0xff566fca), Color(0xff0d183c)),
    Prism(Color(0xff42217c), Color(0xff6946a1), Color(0xfff49ac6), Color(0xffa36cec), Color(0xff25143f)),
    Rings(Color(0xff163854), Color(0xff2f7894), Color(0xff9ee2ef), Color(0xffffb85f), Color(0xff101e3b)),
    Bloom(Color(0xff681f47), Color(0xffa23b65), Color(0xfff3979b), Color(0xfff58a66), Color(0xff391b3d)),
    Dunes(Color(0xff61422c), Color(0xffb26b3d), Color(0xffe5b36f), Color(0xffe17c4c), Color(0xff36201e)),
    Mosaic(Color(0xff23295e), Color(0xff4656a5), Color(0xff85bffc), Color(0xffaf91ee), Color(0xff181b42)),
    Aurora(Color(0xff163b4e), Color(0xff1a6966), Color(0xff86e0ab), Color(0xff5d8dde), Color(0xff0c2634)),
    Constellation(Color(0xff262457), Color(0xff4a407f), Color(0xffd4c6ff), Color(0xfff6bb83), Color(0xff181630)),
    Loom(Color(0xff66293d), Color(0xffa44446), Color(0xffefb482), Color(0xffdf727c), Color(0xff361b30)),
    Eclipse(Color(0xff24295a), Color(0xff704b78), Color(0xfff5c487), Color(0xffdb8f96), Color(0xff141c40)),
}

/** The personal station has a warm signal palette, distinct from the collection. */
internal fun homeDynamicPalette(style: HomeMixStyle): PlaylistPagePalette = when (style) {
    HomeMixStyle.Flow -> PlaylistPagePalette(Color(0xffff7028), Color(0xffec155a), Color(0xffbd0841))
    else -> PlaylistPagePalette(style.ground, style.wash, style.deep)
}

/** Soft, saturated colour fields carry the collection's identity into its detail. */
internal fun homeCuratedPalette(style: HomeMixStyle): PlaylistPagePalette = when (style) {
    HomeMixStyle.Flow -> PlaylistPagePalette(Color(0xff071b52), Color(0xff008c52), Color(0xff03273e))
    HomeMixStyle.Prism -> PlaylistPagePalette(Color(0xff50125d), Color(0xffba267c), Color(0xff32184e))
    HomeMixStyle.Rings -> PlaylistPagePalette(Color(0xff123a82), Color(0xff2479d6), Color(0xff132953))
    else -> PlaylistPagePalette(style.ground, style.wash, style.deep)
}

private fun collectionHighlights(style: HomeMixStyle): Pair<Color, Color> = when (style) {
    HomeMixStyle.Flow -> Color(0xff19c56b) to Color(0xff00cbd4)
    HomeMixStyle.Prism -> Color(0xffed4d92) to Color(0xff8258e9)
    HomeMixStyle.Rings -> Color(0xff5578ec) to Color(0xff2ad9ec)
    else -> style.accent to style.light
}

private fun stationColors(style: HomeMixStyle): List<Color> = when (style) {
    HomeMixStyle.Flow -> listOf(Color(0xfffa3976), Color(0xffff6250), Color(0xffff8130), Color(0xffffac4a))
    else -> listOf(style.accent, style.wash, lerp(style.wash, style.light, .58f), style.light)
}

// Covered recommendations retain their last frame rather than competing with the player.
internal val LocalHomeArtworkMotionAllowed = compositionLocalOf { true }

private const val Turn = 6.2831855f
private const val CycleNanos = 13_000_000_000f
private const val DrawIntervalNanos = 16_000_000L

/**
 * Editorial motion is entirely draw-stage. There are no decoded images,
 * offscreen layers or layout changes. Brushes and paths are cached by size.
 * Curated lists drift gently; continuous stations send a wave across nested fans.
 */
@Composable
internal fun HomeMixColorField(modifier: Modifier, active: Boolean, style: HomeMixStyle, curated: Boolean = false,
    sharedPhase: androidx.compose.runtime.MutableFloatState? = null) {
    val phase = sharedPhase ?: remember(style, curated) { mutableFloatStateOf(style.ordinal * .51f) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by lifecycle.currentStateFlow.collectAsState()
    val motionAllowed = LocalHomeArtworkMotionAllowed.current
    LaunchedEffect(active, motionAllowed, lifecycleState, style, curated) {
        if (!active || !motionAllowed || !lifecycleState.isAtLeast(Lifecycle.State.RESUMED)) return@LaunchedEffect
        var previous = 0L
        while (true) {
            withFrameNanos { now ->
                if (previous == 0L) {
                    previous = now
                } else if (now - previous >= DrawIntervalNanos) {
                    val elapsed = (now - previous).coerceAtMost(100_000_000L)
                    phase.floatValue = (phase.floatValue + Turn * elapsed / CycleNanos) % Turn
                    previous = now
                }
            }
        }
    }
    val palette = if (curated) homeCuratedPalette(style) else homeDynamicPalette(style)
    Box(modifier.drawWithCache {
        val w = size.width.coerceAtLeast(1f)
        val h = size.height.coerceAtLeast(1f)
        val extent = maxOf(w, h)
        val ground = if (curated) Brush.linearGradient(
            listOf(palette.left, palette.left, palette.right, palette.bottom),
            start = Offset(0f, h * .10f), end = Offset(w * 1.18f, h * .94f),
        ) else Brush.linearGradient(
            listOf(palette.left, palette.right, palette.bottom),
            start = Offset(0f, 0f), end = Offset(w, h),
        )
        val (upper, lower) = collectionHighlights(style)
        val upperCenter = Offset(w * 1.00f, h * .06f)
        val lowerCenter = Offset(w * .94f, h * .69f)
        val upperRadius = extent * .85f
        val lowerRadius = extent * .72f
        fun field(color: Color, center: Offset, radius: Float) = Brush.radialGradient(
            0f to color,
            .32f to color.copy(alpha = .94f),
            .68f to color.copy(alpha = .52f),
            1f to color.copy(alpha = 0f),
            center = center, radius = radius,
        )
        val upperField = field(upper, upperCenter, upperRadius)
        val lowerField = field(lower, lowerCenter, lowerRadius)
        val fanColors = stationColors(style)
        val fans = List(fanColors.size) { Path() }
        val fanBrushes = fanColors.mapIndexed { i, color ->
            Brush.horizontalGradient(
                colors = listOf(lerp(color, fanColors.last(), .2f), color, lerp(color, palette.right, .22f)),
                startX = -w * .12f, endX = w * (1.22f - i * .12f),
            )
        }
        val readingShade = Brush.verticalGradient(
            0f to palette.bottom.copy(alpha = .08f),
            .18f to Color.Transparent,
            .59f to Color.Transparent,
            .82f to palette.bottom.copy(alpha = if (curated) .18f else .10f),
            1f to palette.bottom.copy(alpha = if (curated) .43f else .35f),
            endY = h,
        )
        onDrawBehind {
            val t = phase.floatValue
            drawRect(ground)
            if (curated) {
                // Slow independent drifts, with no visible outlines or orbiting motifs.
                translate(w * .095f * sin(t), h * .055f * cos(t)) {
                    drawCircle(upperField, upperRadius, upperCenter)
                }
                translate(w * .12f * cos(t + .8f), h * .065f * sin(t - .5f)) {
                    drawCircle(lowerField, lowerRadius, lowerCenter)
                }
            } else {
                // Nested signal fans share a left origin. The delayed motion
                // propagates through the layers instead of rotating the artwork.
                fans.forEachIndexed { i, path ->
                    val x = w * (1.22f - i * .22f + .145f * sin(t - i * .61f))
                    val y = h * (.43f + .045f * sin(t + i * .32f))
                    val spread = h * (.66f - i * .115f + .045f * cos(t - i * .51f))
                    path.reset()
                    path.moveTo(-w * .13f, y - spread)
                    path.lineTo(x, y)
                    path.lineTo(-w * .13f, y + spread)
                    path.close()
                    drawPath(path, fanBrushes[i])
                }
            }
            drawRect(readingShade)
        }
    })
}

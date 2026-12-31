package mx.starsplayer.music

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.constrainWidth
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

internal const val TrackMarqueeDwellMillis = 7_000L

/** Each line has its own distance/time; only the departure clock is shared. */
internal data class TrackMarqueeTiming(
    val gapPx: Int,
    val stridePx: Int,
    val durationMillis: Int,
    val brakeMillis: Float,
)

internal data class TrackMarqueePlan(
    val title: TrackMarqueeTiming?,
    val artist: TrackMarqueeTiming?,
) {
    val cycleMillis: Int get() = maxOf(title?.durationMillis ?: 0, artist?.durationMillis ?: 0)
    val sharesFadeMask: Boolean get() = title != null && artist != null
}

internal fun trackMarqueeTiming(
    textWidth: Int, availableTextWidth: Int, gutterWidth: Int, emPx: Float, cruisePxPerSecond: Float,
): TrackMarqueeTiming? {
    if (availableTextWidth <= 0 || textWidth <= availableTextWidth || cruisePxPerSecond <= 0f) return null
    // The leading gutter is part of the moving copy, so subtract it from the
    // desired visible space between its last glyph and the next copy's first.
    val gap = ((emPx * 2.5f).roundToInt() - gutterWidth).coerceAtLeast(0)
    val stride = textWidth + gutterWidth + gap
    val linearMillis = stride.toFloat() / cruisePxPerSecond * 1000f
    val brakeMillis = minOf(500f, linearMillis / 2f)
    // Cruise speed is unchanged. Add half of the braking time to account for
    // the distance not traveled while the velocity eases from cruise to zero.
    val duration = ceil(linearMillis + brakeMillis / 2f).toInt().coerceAtLeast(1)
    return TrackMarqueeTiming(gap, stride, duration, brakeMillis)
}

internal fun trackMarqueeTravelFraction(timing: TrackMarqueeTiming, elapsedMillis: Float): Float {
    val t = (elapsedMillis / timing.durationMillis).coerceIn(0f, 1f)
    val brake = (timing.brakeMillis / timing.durationMillis).coerceIn(0f, 1f)
    val cruiseEnd = 1f - brake
    val distance = if (t <= cruiseEnd || brake <= 0f) t else {
        val u = (t - cruiseEnd) / brake
        cruiseEnd + brake * (u - .5f * u * u)
    }
    return (distance / (1f - brake / 2f)).coerceIn(0f, 1f)
}

/** A completed row is at exactly its first pose (the equivalent next copy). */
internal fun trackMarqueeOffset(timing: TrackMarqueeTiming, elapsedMillis: Float, actualStride: Float): Float =
    if (elapsedMillis >= timing.durationMillis) 0f
    else actualStride * trackMarqueeTravelFraction(timing, elapsedMillis)

@Composable
internal fun rememberTrackMarqueeClock(plan: TrackMarqueePlan?, resetKey: Any): State<Float> {
    val clock = remember(plan, resetKey) { Animatable(0f) }
    LaunchedEffect(clock, plan) {
        val cycle = plan?.cycleMillis ?: 0
        if (cycle <= 0) return@LaunchedEffect
        while (isActive) {
            clock.snapTo(0f)
            delay(TrackMarqueeDwellMillis)
            // Each row reads this shared elapsed time from its draw pass, then
            // computes its own travel and leaves its first pose once per cycle.
            clock.animateTo(cycle.toFloat(), tween(durationMillis = cycle, easing = LinearEasing))
        }
    }
    return clock.asState()
}

private class TrackMarqueeGeometry {
    var contentWidth = 0
    var containerWidth = 0
}

/** Measures the same unlimited text lane as basicMarquee. Motion repeats one
 * retained child recording instead of recomposing or relaying out per frame. */
@Composable
internal fun Modifier.trackMarquee(timing: TrackMarqueeTiming, elapsedMillis: State<Float>): Modifier {
    val geometry = remember { TrackMarqueeGeometry() }
    val layer = rememberGraphicsLayer()
    return drawWithContent {
        val width = geometry.contentWidth
        val viewport = geometry.containerWidth
        if (width <= viewport || viewport <= 0 || size.height <= 0f) {
            drawContent()
        } else {
            val stride = (width + timing.gapPx).toFloat()
            val travel = trackMarqueeOffset(timing, elapsedMillis.value, stride)
            // Two adjacent copies allow continuously rolling into the next
            // initial pose. The stationary parent supplies the edge fade.
            val window = if (layoutDirection == LayoutDirection.Ltr) travel
                else width.toFloat() + stride - viewport - travel
            layer.record(size = IntSize(width, size.height.roundToInt().coerceAtLeast(1))) {
                this@drawWithContent.drawContent()
            }
            clipRect(right = viewport.toFloat()) {
                if (window < width) translate(left = -window) { drawLayer(layer) }
                if (window + viewport > stride) translate(left = stride - window) { drawLayer(layer) }
            }
        }
    }.layout { measurable, constraints ->
        val placeable = measurable.measure(constraints.copy(maxWidth = Constraints.Infinity))
        val width = constraints.constrainWidth(placeable.width)
        geometry.contentWidth = placeable.width
        geometry.containerWidth = width
        layout(width, placeable.height) {
            placeable.placeWithLayer(0, 0)
        }
    }
}
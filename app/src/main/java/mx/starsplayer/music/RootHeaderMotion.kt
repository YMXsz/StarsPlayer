package mx.starsplayer.music

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.collectLatest

internal enum class HeadingTarget { Follow, Return, Collapse }

internal fun releaseHeading(lift: Float, titleHeight: Float): HeadingTarget = when {
    lift <= 0f -> HeadingTarget.Follow
    lift > titleHeight.coerceAtLeast(1f) -> HeadingTarget.Collapse
    else -> HeadingTarget.Return
}

internal fun headingTargetDuringDrag(
    release: HeadingTarget, collapseDuringDrag: Boolean, previous: HeadingTarget,
): HeadingTarget = if (release == HeadingTarget.Collapse &&
    (collapseDuringDrag || previous == HeadingTarget.Collapse)) HeadingTarget.Collapse else HeadingTarget.Follow

internal fun carriedHeadingOffset(contentLift: Float, correction: Float): Float =
    correction.coerceIn(0f, contentLift.coerceAtLeast(0f))

internal data class HeadingGeometry(val y: Float, val rest: Float, val height: Float) {
    val lift: Float get() = (rest - y).coerceAtLeast(0f)
}

internal class HeadingSettle(
    val target: State<HeadingTarget>,
    val hide: State<Float>,
    private val correction: State<Float>,
) {
    val hasCarry: Boolean get() = correction.value > .5f

    fun returnOffset(geometry: HeadingGeometry): Float = carriedHeadingOffset(geometry.lift, correction.value)
}

@Composable
internal fun rememberHeadingSettle(
    state: ScrollableState,
    collapseDuringDrag: Boolean = false,
    returnOnRelease: Boolean = true,
    geometry: () -> HeadingGeometry,
): HeadingSettle {
    val drag = when (state) {
        is LazyListState -> state.interactionSource.collectIsDraggedAsState()
        is LazyGridState -> state.interactionSource.collectIsDraggedAsState()
        else -> null
    }
    val latestGeometry by androidx.compose.runtime.rememberUpdatedState(geometry)
    val target = remember(state) { mutableStateOf(HeadingTarget.Follow) }
    val correction = remember(state) { Animatable(0f) }
    LaunchedEffect(state, drag, collapseDuringDrag, returnOnRelease) {
        var wasDragging = false
        snapshotFlow {
            Triple(latestGeometry(), drag?.value ?: state.isScrollInProgress, state.isScrollInProgress)
        }.collectLatest { (position, dragging, scrolling) ->
            val rawRelease = releaseHeading(position.lift, position.height)
            val release = if (!returnOnRelease && rawRelease == HeadingTarget.Return) HeadingTarget.Follow else rawRelease
            target.value = when {
                dragging -> headingTargetDuringDrag(release, collapseDuringDrag, target.value)
                wasDragging || !scrolling -> release
                // A fling can cross the threshold after release.
                release == HeadingTarget.Collapse -> HeadingTarget.Collapse
                else -> target.value
            }
            wasDragging = dragging
            if (dragging) {
                // Cancelling the spring preserves its current offset. The next drag starts
                // from the visible title position, while the list keeps its own scroll offset.
                val kept = carriedHeadingOffset(position.lift, correction.value)
                if (kept != correction.value) correction.snapTo(kept)
            } else {
                val destination = if (target.value == HeadingTarget.Return) position.lift else 0f
                if (correction.value != destination) {
                    correction.animateTo(destination, spring(dampingRatio = .82f, stiffness = 480f))
                }
            }
        }
    }
    val hide = animateFloatAsState(if (target.value == HeadingTarget.Collapse) 1f else 0f,
        tween(if (target.value == HeadingTarget.Collapse) 260 else 170, easing = FastOutSlowInEasing),
        label = "Collapse heading")
    val rebound = correction.asState()
    return remember(target, hide, rebound) { HeadingSettle(target, hide, rebound) }
}

internal class RootHeaderMotion(private val settle: HeadingSettle, private val controlOffset: Dp) {
    fun Density.titleY(state: ScrollableState, statusTop: Dp): Int = rootTabTitleY(state, statusTop, controlOffset)

    private fun Density.geometry(y: Int, statusTop: Dp): HeadingGeometry =
        HeadingGeometry(y.toFloat(), (statusTop + controlOffset).toPx(), TopChromeControlHeight.toPx())

    val returning: Boolean get() = settle.target.value != HeadingTarget.Collapse &&
        (settle.target.value == HeadingTarget.Return || settle.hasCarry)

    fun Density.offset(y: Int, statusTop: Dp): Float =
        y + settle.returnOffset(geometry(y, statusTop)) - 34.dp.toPx() * settle.hide.value

    fun Density.opacity(y: Int, statusTop: Dp): Float =
        rootTabTitleOpacity(offset(y, statusTop), TopChromeControlHeight.toPx(), statusTop.toPx()) * (1f - settle.hide.value)

    fun Density.blur(y: Int, statusTop: Dp): Float =
        ((geometry(y, statusTop).lift - settle.returnOffset(geometry(y, statusTop))) / 26.dp.toPx())
            .coerceIn(0f, 1f) * 2.2.dp.toPx() + 5.dp.toPx() * settle.hide.value
}

@Composable
internal fun rememberRootHeaderMotion(state: ScrollableState, statusTop: Dp, density: Density): RootHeaderMotion {
    val controlOffset = if (isPhoneLandscapeLayout())
        PhoneLandscapeHomeToolbarTop else TopChromeControlOffset
    val settle = rememberHeadingSettle(state) {
        with(density) {
            HeadingGeometry(rootTabTitleY(state, statusTop, controlOffset).toFloat(),
                (statusTop + controlOffset).roundToPx().toFloat(), TopChromeControlHeight.toPx())
        }
    }
    return remember(settle, controlOffset) { RootHeaderMotion(settle, controlOffset) }
}
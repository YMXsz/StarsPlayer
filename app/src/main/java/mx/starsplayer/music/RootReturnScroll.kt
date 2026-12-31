package mx.starsplayer.music

import androidx.compose.animation.core.DecayAnimationSpec
import androidx.compose.animation.core.calculateTargetValue
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState

/** Invert the platform's actual inertial distance to choose a fling velocity. */
internal fun rootReturnFlingVelocity(distance: Float, distanceAtVelocity: (Float) -> Float): Float {
    if (distance <= 0f) return 0f
    var low = 0f
    var high = 1000f
    while (distanceAtVelocity(high) < distance && high < 100_000f) high *= 2f
    repeat(22) {
        val middle = (low + high) / 2f
        if (distanceAtVelocity(middle) < distance) low = middle else high = middle
    }
    return high
}

private suspend fun ScrollableState.returnRootNaturally(
    fling: FlingBehavior,
    decay: DecayAnimationSpec<Float>,
    geometry: () -> Pair<Float, Boolean>,
) {
    // Normal fling mutation: a real touch cancels it, and no lazy item is teleported.
    scroll {
        while (canScrollBackward) {
            val (estimatedDistance, exact) = geometry()
            // A lazy list cannot know all offscreen row heights. Give the first
            // fling a small margin, then finish any remaining distance naturally.
            val distance = estimatedDistance.coerceAtLeast(1f) * if (exact) 1.01f else 1.12f
            val velocity = rootReturnFlingVelocity(distance) { decay.calculateTargetValue(0f, it) }
            var traveled = 0f
            val tracking = object : androidx.compose.foundation.gestures.ScrollScope {
                override fun scrollBy(pixels: Float): Float {
                    val consumed = this@scroll.scrollBy(pixels)
                    traveled += kotlin.math.abs(consumed)
                    return consumed
                }
            }
            with(fling) { tracking.performFling(-velocity) }
            if (traveled < .5f && canScrollBackward) {
                // The default fling ignores subpixel velocities; consume only the
                // final pixel, never skip a row or change the page's identity.
                if (kotlin.math.abs(scrollBy(-1f)) < .01f) break
            }
        }
    }
}

internal suspend fun LazyListState.returnRootNaturally(
    fling: FlingBehavior, decay: DecayAnimationSpec<Float>,
) = (this as ScrollableState).returnRootNaturally(fling, decay) {
    val info = layoutInfo
    val viewport = (info.viewportEndOffset - info.viewportStartOffset).coerceAtLeast(1).toFloat()
    val average = info.visibleItemsInfo.map { it.size }.average().takeIf { it.isFinite() }?.toFloat() ?: viewport
    (firstVisibleItemScrollOffset + firstVisibleItemIndex * average) to (firstVisibleItemIndex == 0)
}

internal suspend fun LazyGridState.returnRootNaturally(
    fling: FlingBehavior, decay: DecayAnimationSpec<Float>,
) = (this as ScrollableState).returnRootNaturally(fling, decay) {
    val info = layoutInfo
    val viewport = (info.viewportEndOffset - info.viewportStartOffset).coerceAtLeast(1).toFloat()
    val visible = info.visibleItemsInfo
    val average = visible.map { it.size.height }.average().takeIf { it.isFinite() }?.toFloat() ?: viewport
    val columns = visible.groupBy { it.row }.values.maxOfOrNull { it.size }?.coerceAtLeast(1) ?: 1
    (firstVisibleItemScrollOffset + firstVisibleItemIndex * average / columns) to (firstVisibleItemIndex == 0)
}
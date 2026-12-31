package mx.starsplayer.music

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Velocity
import kotlin.math.roundToInt

/** Measure rendered row coordinates, not raw edge drag or LazyLayout's untransformed offsets. */
internal class TabletCollectionMaskTracker(private val maskBottom: Int) {
    private var root: LayoutCoordinates? = null
    private val rows = mutableMapOf<Any, LayoutCoordinates>()
    private var lastActivityNanos = 0L
    var sampling by mutableStateOf(false)
        private set
    var overlap by mutableStateOf<Boolean?>(null)
        private set

    private fun wake() {
        lastActivityNanos = System.nanoTime()
        sampling = true
    }

    val connection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (available.y != 0f) wake()
            return Offset.Zero
        }
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (consumed.y != 0f || available.y != 0f) wake()
            return Offset.Zero
        }
        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
            wake()
            return Velocity.Zero
        }
    }

    fun placeRoot(coordinates: LayoutCoordinates) {
        root = coordinates
        wake()
    }
    fun placeRow(key: Any, coordinates: LayoutCoordinates) {
        rows[key] = coordinates
        wake()
    }
    fun removeRow(key: Any) {
        if (rows.remove(key) != null) wake()
    }

    private fun measure(): Int {
        val viewport = root?.takeIf { it.isAttached } ?: return 0
        var measured = false
        var covered = false
        var geometry = 1
        for (row in rows.values) {
            if (!row.isAttached || row.size.height <= 0 || row.size.width <= 0) continue
            val top = viewport.localPositionOf(row, Offset.Zero).y
            if (!top.isFinite()) continue
            measured = true
            val y = top.roundToInt()
            geometry = 31 * geometry + y
            geometry = 31 * geometry + row.size.height
            if (itemOverlapsTopMask(y, row.size.height, maskBottom)) covered = true
        }
        overlap = covered.takeIf { measured }
        return geometry
    }

    suspend fun sampleUntilStill(state: ScrollableState) {
        var previous = Int.MIN_VALUE
        var stillFrames = 0
        while (sampling) {
            withFrameNanos { }
            val geometry = measure()
            stillFrames = if (geometry == previous) stillFrames + 1 else 0
            previous = geometry
            // Observe the real native spring tail; a finger-up does not mean the
            // translated rows have settled. No timer controls mask presence.
            if (!state.isScrollInProgress && stillFrames >= 3 &&
                System.nanoTime() - lastActivityNanos >= 120_000_000L) sampling = false
        }
    }
}

internal val LocalTabletCollectionMaskTracker = compositionLocalOf<TabletCollectionMaskTracker?> { null }

@Composable
internal fun Modifier.tabletCollectionMaskRow(): Modifier {
    val tracker = LocalTabletCollectionMaskTracker.current ?: return this
    val key = remember(tracker) { Any() }
    DisposableEffect(tracker, key) { onDispose { tracker.removeRow(key) } }
    return onGloballyPositioned { tracker.placeRow(key, it) }
}

@Composable
internal fun RememberTabletCollectionMaskSamples(tracker: TabletCollectionMaskTracker?, state: ScrollableState) {
    val sampling = tracker?.sampling == true
    LaunchedEffect(tracker, state, sampling) {
        if (sampling) tracker?.sampleUntilStill(state)
    }
}

internal fun tabletCollectionMaskPresence(renderedOverlap: Boolean?, sampling: Boolean, ordinaryOverlap: Boolean): Boolean =
    if (sampling && renderedOverlap != null) renderedOverlap else (renderedOverlap == true || ordinaryOverlap)
package mx.starsplayer.music

import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import kotlin.math.abs

internal val PlayerSheetReturnSpring = spring<Float>(dampingRatio = .85f, stiffness = 300f)
internal val PlayerSheetCloseSpring = spring<Float>(dampingRatio = .9f, stiffness = 300f, visibilityThreshold = .005f)

internal enum class SheetPullRelease { Return, Close, Fling }

internal fun playbackSheetPullRelease(
    pullPx: Float, heightPx: Float, releaseVelocityPx: Float?, fastVelocityPx: Float,
): SheetPullRelease = when {
    pullPx <= 0f || releaseVelocityPx == null -> SheetPullRelease.Return
    releaseVelocityPx > fastVelocityPx -> SheetPullRelease.Fling
    pullPx > heightPx / 2f -> SheetPullRelease.Close
    else -> SheetPullRelease.Return
}

internal class PlayerSheetDrag(
    private val onStart: () -> Unit,
    private val onDelta: (Float) -> Unit,
    private val onFinish: (Float?) -> Unit,
) {
    private val tracker = VelocityTracker()
    private var distance = 0f

    fun start() {
        tracker.resetTracking()
        distance = 0f
        onStart()
    }

    fun move(time: Long, delta: Float) {
        distance += delta
        tracker.addPosition(time, Offset(0f, distance))
        onDelta(delta)
    }

    fun finish(cancelled: Boolean = false) = onFinish(if (cancelled) null else tracker.calculateVelocity().y)
}

/** The native lyric viewport is a different scroll owner from the Compose sheet.
 * Store actual placed coordinates, including the pane's current translation/scale,
 * rather than assuming that a native AndroidView consumes a Compose Main-pass drag. */
internal class PlayerSheetLyricViewport {
    var sheet: LayoutCoordinates? = null
    var body: LayoutCoordinates? = null
    var obstructionPx: () -> Float = { Float.POSITIVE_INFINITY }

    fun ownsDown(pointInSheet: Offset): Boolean {
        val host = sheet?.takeIf { it.isAttached } ?: return false
        val lyrics = body?.takeIf { it.isAttached } ?: return false
        return playerLyricViewportOwnsTouch(
            lyrics.localPositionOf(host, pointInSheet),
            lyrics.size.width.toFloat(), lyrics.size.height.toFloat(), obstructionPx(),
        )
    }
}

internal fun playerLyricViewportOwnsTouch(point: Offset, width: Float, height: Float, obstruction: Float): Boolean =
    point.x >= 0f && point.x < width && point.y >= 0f &&
        point.y < (height - obstruction.coerceAtLeast(0f)).coerceAtLeast(0f)

/** Same slop/consumption as the ordinary Compose detector, except ownership
 * is decided once at touch-down before the outer sheet can claim a drag.
 * The lyric surface keeps its own queueGestures edge-dismiss policy. */
internal suspend fun PointerInputScope.detectPlayerVerticalDragGestures(
    lyricViewport: PlayerSheetLyricViewport?,
    onDragStart: (Offset) -> Unit,
    onVerticalDrag: (PointerInputChange, Float) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
) {
    if (lyricViewport == null) {
        detectVerticalDragGestures(onDragStart, onDragEnd, onDragCancel, onVerticalDrag)
        return
    }
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        if (lyricViewport.ownsDown(down.position)) return@awaitEachGesture
        var overSlop = 0f
        val drag = awaitVerticalTouchSlopOrCancellation(down.id) { change, amount ->
            change.consume()
            overSlop = amount
        } ?: return@awaitEachGesture
        onDragStart(drag.position)
        onVerticalDrag(drag, overSlop)
        if (verticalDrag(drag.id) {
                onVerticalDrag(it, it.positionChange().y)
                it.consume()
            }) onDragEnd()
        else onDragCancel()
    }
}

internal class QueueGestureState : NestedScrollConnection {
    var pixels by mutableFloatStateOf(0f)
    var viewport: LayoutCoordinates? = null
    var currentRow: LayoutCoordinates? = null

    // Include the overscroll transform, which is not reflected in lazy item offsets.
    fun currentContains(point: Offset): Boolean {
        val parent = viewport?.takeIf { it.isAttached } ?: return false
        val row = currentRow?.takeIf { it.isAttached } ?: return false
        return parent.localBoundingBoxOf(row).contains(point)
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source == NestedScrollSource.UserInput && available.y != 0f) {
            pixels = if (available.y > 0f) pixels.coerceAtLeast(0f) + available.y
                else pixels.coerceAtMost(0f) + available.y
        }
        return Offset.Zero
    }

    fun reverse(delta: Float) {
        if (pixels * delta >= 0f) return
        pixels = if (pixels > 0f) (pixels + delta).coerceAtLeast(0f) else (pixels + delta).coerceAtMost(0f)
    }
}

// Decide at touch-down, before the lazy list can catch a running fling or recycle the current row.
internal fun Modifier.queueGestures(
    list: LazyListState,
    sheet: PlayerSheetDrag,
    gestures: QueueGestureState,
    enabled: State<Boolean>,
) = queueGestures(list, sheet, gestures, enabled,
    canScrollBackward = { list.canScrollBackward },
    isScrolling = { list.isScrollInProgress },
)

internal fun Modifier.queueGestures(
    scrollOwner: Any,
    sheet: PlayerSheetDrag,
    gestures: QueueGestureState,
    enabled: State<Boolean>,
    canScrollBackward: () -> Boolean,
    isScrolling: () -> Boolean,
) = onPlaced { gestures.viewport = it }.pointerInput(scrollOwner, sheet) {
    awaitEachGesture {
        val down = awaitFirstDown(pass = PointerEventPass.Initial)
        if (!enabled.value) return@awaitEachGesture
        val atTop = !canScrollBackward()
        val onCurrent = gestures.currentContains(down.position)
        var deciding = onCurrent || atTop
        var movingSheet = false
        var released = false
        var distance = 0f
        val startX = down.position.x
        try {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (change.isConsumed) break
                if (!change.pressed) {
                    if (movingSheet) change.consume()
                    released = true
                    break
                }
                var delta = change.position.y - change.previousPosition.y
                gestures.reverse(delta)
                if (deciding) {
                    distance += delta
                    val slop = viewConfiguration.touchSlop
                    // Horizontal row actions (and swiping the current track) must
                    // win over the sheet, even when the queue is scrolled to the top.
                    val horizontal = abs(change.position.x - startX)
                    if (horizontal > slop && horizontal >= abs(distance)) break
                    if (abs(distance) < slop) {
                        if (onCurrent && isScrolling()) change.consume()
                        continue
                    }
                    deciding = false
                    if (!onCurrent && distance < 0f) continue
                    movingSheet = true
                    sheet.start()
                    delta = if (distance > 0f) distance - slop else distance + slop
                }
                if (movingSheet) {
                    change.consume()
                    sheet.move(change.uptimeMillis, delta)
                }
            }
        } finally {
            gestures.pixels = 0f
            if (movingSheet) sheet.finish(cancelled = !released)
        }
    }
}

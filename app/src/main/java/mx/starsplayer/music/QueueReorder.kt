package mx.starsplayer.music

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.spring
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.glass.render.drawBackdrop
import mx.starsplayer.music.ui.theme.StarsGlass
import io.github.neoruaa.glasmio.glass.render.effects.blur
import io.github.neoruaa.glasmio.glass.render.effects.lens
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt

// Map each displayed slot back to its song without copying the queue on every crossing.
internal fun previewIndex(slot: Int, from: Int, to: Int): Int = when {
    slot == to -> from
    slot >= from && slot < to -> slot + 1
    slot > to && slot <= from -> slot - 1
    else -> slot
}

private const val edgeRows = 2.6f
private const val maxRowsPerSecond = 40f

internal fun edgeSpeed(center: Float, start: Float, end: Float, row: Float): Float {
    val band = minOf(row * edgeRows, (end - start) / 2f)
    if (band <= 0f) return 0f
    val edge = ((center - end + band).coerceAtLeast(0f) -
        (start + band - center).coerceAtLeast(0f)) / band
    // Reach full speed just inside the display, including the system gesture area.
    val strength = (edge / 0.86f).coerceIn(-1f, 1f)
    return strength * abs(strength) * row * maxRowsPerSecond
}

// The lifted row can overlap the lower quarter of the cover, never the history above it.
internal fun liftedTop(pointerTop: Float, now: Int?, coverLimit: Int, end: Int): Float {
    val minTop = if (now == null) 0 else (now + coverLimit).coerceAtLeast(0)
    return pointerTop.coerceIn(minTop.toFloat(), end.coerceAtLeast(minTop).toFloat())
}

internal fun reorderScrollDelta(
    center: Float, viewport: Int, row: Int, now: Int?, coverLimit: Int, seconds: Float,
): Float {
    val speed = edgeSpeed(center, 0f, viewport.toFloat(), row.toFloat())
    if (now == null) return speed * seconds
    // Keep the cover and lifted song visible even with a very long history.
    val limit = viewport - row - coverLimit
    if (speed < 0f) return (speed * seconds).coerceAtLeast((now - limit).coerceAtMost(0).toFloat())
    // As the finger leaves the top edge, unwind the history reveal before moving down the queue.
    if (now > 0 && speed == 0f) {
        return ((center - row * edgeRows).coerceIn(0f, row.toFloat()) * maxRowsPerSecond * seconds).coerceAtMost(now.toFloat())
    }
    return speed * seconds
}

// A preview must never move the lazy list's first visible key under the pinned modes.
// The floating row can move above that boundary independently of its insertion slot.
internal fun previewSlot(
    top: Float, modesBottom: Int, anchorSlot: Int, anchorTop: Int, height: Int, lastSlot: Int,
): Int {
    val insertionTop = top.coerceAtLeast(modesBottom.toFloat())
    return (anchorSlot + ((insertionTop - anchorTop) / height).roundToInt()).coerceIn(0, lastSlot)
}

internal class QueueDrag(
    val song: DeviceSong,
    val from: Int,
    private val first: Int,
    private val height: Int,
    private val initialTop: Float,
    private val coverLimit: Int,
    private val grab: Float,
    private val compactViewport: Boolean,
    private val slotBase: Int = 0,
    private val slotCount: Int = Int.MAX_VALUE,
) {
    var target by mutableIntStateOf(from)
        private set
    var released by mutableStateOf(false)
    var top by mutableFloatStateOf(initialTop)
        private set
    var lift by mutableFloatStateOf(1f)
        private set
    private var lastFrame = Long.MIN_VALUE
    private var moved = false
    var pointerTop = initialTop
        set(value) {
            field = value
            if (abs(value - initialTop) > height * 0.08f) moved = true
        }

    fun update(layout: LazyListLayoutInfo) {
        val items = layout.visibleItemsInfo
        val now = items.firstOrNull { it.key == "now" }
        val modes = activeQueueStickyHeader(items)
        top = if (compactViewport && modes != null) {
            val start = (modes.offset + modes.size).coerceAtLeast(0)
            pointerTop.coerceIn(start.toFloat(), (layout.viewportEndOffset - height).coerceAtLeast(start).toFloat())
        } else liftedTop(pointerTop, now?.offset, coverLimit, layout.viewportEndOffset - height)
        val count = minOf(slotCount, layout.totalItemsCount - first).coerceAtLeast(1)
        val anchor = items.firstOrNull { it.index >= first && it.index - first < count }
        if (anchor == null) {
            if (now != null) target = slotBase
            return
        }
        if (modes == null) return
        target = slotBase + previewSlot(top, modes.offset + modes.size, anchor.index - first,
            anchor.offset, height, count - 1)
    }

    suspend fun follow(list: LazyListState) {
        list.scroll(MutatePriority.UserInput) {
            lastFrame = withFrameNanos { it }
            while (!released) {
                val frame = withFrameNanos { it }
                // The release can arrive while suspended. Never scroll or change the
                // committed slot for one extra frame after the finger has lifted.
                if (released) break
                val seconds = (frame - lastFrame).coerceAtMost(32_000_000L) / 1_000_000_000f
                lastFrame = frame
                val layout = list.layoutInfo
                // Only the finger drives scrolling. The lifted row follows the cover into history.
                if (moved) {
                    val now = layout.visibleItemsInfo.firstOrNull { it.key == "now" }?.offset
                    val modes = activeQueueStickyHeader(layout.visibleItemsInfo)
                    val delta = if (compactViewport) compactQueueEdgeDelta(
                        pointerTop + grab, modes?.let { it.offset + it.size } ?: 0,
                        layout.viewportEndOffset, height, seconds,
                    ) else reorderScrollDelta(pointerTop + grab, layout.viewportEndOffset,
                        height, now, coverLimit, seconds)
                    if ((delta < 0f && list.canScrollBackward) || (delta > 0f && list.canScrollForward)) {
                        scrollBy(delta)
                    }
                }
                update(list.layoutInfo)
            }
        }
    }

    // A rising control panel can move the target outside the viewport. All upcoming
    // rows are the same height, so any visible row gives its exact position.
    private fun slotTop(layout: LazyListLayoutInfo): Int? {
        val items = layout.visibleItemsInfo
        val anchor = items.firstOrNull { it.index >= first && it.index - first < slotCount }
        if (anchor != null) return anchor.offset + (first + target - slotBase - anchor.index) * height
        return if (slotBase == 0) items.firstOrNull { it.key == "modes" }?.let { it.offset + it.size + target * height } else null
    }

    suspend fun settle(list: LazyListState, visibleBottom: Int, revealHistory: Boolean) {
        val layout = list.layoutInfo
        val destination = slotTop(layout) ?: return
        val releaseTop = top
        val reveal = layout.visibleItemsInfo.firstOrNull { it.key == "now" }?.offset ?: 0
        val scroll = queueDropScroll(destination, height, visibleBottom, reveal, revealHistory)
        list.scroll {
            var consumed = 0f
            AnimationState(0f, lastFrameTimeNanos = lastFrame).animateTo(
                1f, queueDropSpring(),
                sequentialAnimation = lastFrame != Long.MIN_VALUE,
            ) {
                if (scroll > 0) consumed += scrollBy(scroll * value - consumed)
                lift = (1f - value).coerceIn(0f, 1f)
                val anchor = slotTop(list.layoutInfo)?.toFloat() ?: (destination - consumed)
                top = queueDropPosition(releaseTop, anchor, 1f - lift)
            }
        }
    }
}

// Select the next section only when it actually reaches the sticky top.
internal fun queueStickyHeaderKey(autoOffset: Int?, continuedOffset: Int? = null): String = when {
    autoOffset != null && autoOffset <= 0 -> "autoplay_header"
    continuedOffset != null && continuedOffset <= 0 -> "continued_header"
    else -> "modes"
}

internal fun activeQueueStickyHeader(items: List<androidx.compose.foundation.lazy.LazyListItemInfo>): androidx.compose.foundation.lazy.LazyListItemInfo? {
    val auto = items.firstOrNull { it.key == "autoplay_header" }
    val continued = items.firstOrNull { it.key == "continued_header" }
    return items.firstOrNull { it.key == queueStickyHeaderKey(auto?.offset, continued?.offset) }
}

// Listen on the viewport so recycling the source row during a long drag can't cancel it.
internal fun Modifier.queueHandles(
    list: LazyListState,
    queue: PlaybackQueue,
    enabled: Boolean,
    endInset: Dp,
    compactViewport: Boolean = false,
    revealedRemoval: State<Long?>,
    onStart: (QueueDrag) -> Unit,
    onFinish: (QueueDrag, Boolean) -> Unit,
) = pointerInput(list, queue.order, queue.source?.kind, queue.autoplayUpcoming, queue.autoplay, queue.repeat, queue.index, queue.nowIndex, enabled, compactViewport) {
    if (!enabled) return@pointerInput
    val first = queue.nowIndex + 2
    val right = size.width - endInset.toPx()
    awaitEachGesture {
        val down = awaitFirstDown(pass = PointerEventPass.Initial)
        if (down.position.x !in (right - 42.dp.toPx())..right) return@awaitEachGesture
        val layout = list.layoutInfo
        val modes = activeQueueStickyHeader(layout.visibleItemsInfo) ?: return@awaitEachGesture
        if (down.position.y < modes.offset + modes.size) return@awaitEachGesture
        val hit = layout.visibleItemsInfo.firstOrNull {
            it.index >= first && down.position.y >= it.offset && down.position.y < it.offset + it.size
        } ?: return@awaitEachGesture
        val presentation = queue.presentation()
        val normal = presentation.normalRows
        val all = presentation.songs
        val from = all.indexOfFirst { it.id == hit.key }
        val song = all.getOrNull(from) ?: return@awaitEachGesture
        if (song.id == revealedRemoval.value) return@awaitEachGesture
        val auto = from >= normal.size
        val base = if (auto) normal.size else 0
        val count = if (auto) presentation.autoplayRows.size else normal.size
        val sectionFirst = hit.index - (from - base)
        val grab = down.position.y - hit.offset
        val drag = QueueDrag(song, from, sectionFirst, hit.size, hit.offset.toFloat(),
            if (compactViewport) 0 else (queueCoverSize * .75f).roundToPx(), grab, compactViewport, base, count)
        down.consume()
        onStart(drag)
        var dropped = false
        try {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val finger = event.changes.firstOrNull { it.id == down.id } ?: break
                if (finger.isConsumed) break
                finger.consume()
                drag.pointerTop = finger.position.y - grab
                drag.update(list.layoutInfo)
                if (!finger.pressed) {
                    dropped = true
                    break
                }
            }
        } finally {
            onFinish(drag, dropped)
        }
    }
}

internal fun queueDropSpring() =
    spring<Float>(dampingRatio = 0.92f, stiffness = 390f, visibilityThreshold = 0.001f)

internal fun Modifier.liftedSong(backdrop: Backdrop) = liftedQueueShadow().queueReorderGlass(backdrop) {
    drawRect(Color.White.copy(alpha = 0.07f))
}

internal fun Modifier.liftedQueueShadow() = drawWithCache {
    val depth = 16.dp.toPx()
    val shade = Color.Black.copy(alpha = 0.23f)
    val above = Brush.verticalGradient(listOf(Color.Transparent, shade.copy(alpha = 0.06f), shade), -depth, 0f)
    val below = Brush.verticalGradient(listOf(shade, shade.copy(alpha = 0.06f), Color.Transparent), size.height, size.height + depth)
    val shadow = Size(size.width, depth)
    onDrawBehind {
        drawRect(above, Offset(0f, -depth), shadow)
        drawRect(below, Offset(0f, size.height), shadow)
    }
}

internal fun Modifier.queueReorderGlass(backdrop: Backdrop, tint: DrawScope.() -> Unit) =
    reorderStyleGlass(backdrop, frost = StarsGlass.liftedRowFrost, sample = StarsGlass.liftedRowSampling, tint = tint)

private fun Modifier.reorderStyleGlass(
    backdrop: Backdrop,
    frost: androidx.compose.ui.unit.Dp,
    sample: Float,
    tint: DrawScope.() -> Unit,
) = drawBackdrop(
    backdrop = backdrop,
    shape = { RectangleShape },
    effects = {
        padding = StarsGlass.liftedRowPadding.toPx()
        blur(frost.toPx())
        lens(StarsGlass.liftedRowLensHeight.toPx(), StarsGlass.liftedRowLensAmount.toPx())
    },
    samplingScale = { _, _ -> sample },
    shadow = null,
    highlight = null,
    onDrawSurface = tint,
)

internal fun queueDropScroll(destination: Int, rowHeight: Int, visibleBottom: Int, oldHeader: Int, revealHistory: Boolean): Int =
    maxOf(0, if (revealHistory) oldHeader else 0, destination + rowHeight - visibleBottom)

internal fun queueDropPosition(releaseTop: Float, measuredSlot: Float, progress: Float): Float =
    releaseTop + (measuredSlot - releaseTop) * progress.coerceIn(0f, 1f)
/** On a short landscape pane, only the outer halves of the edge rows should scroll. */
internal fun compactQueueEdgeDelta(pointer: Float, start: Int, end: Int, row: Int, seconds: Float): Float {
    val band = minOf(row * .55f, (end - start) / 2f)
    if (band <= 0f) return 0f
    val strength = ((pointer - end + band).coerceAtLeast(0f) -
        (start + band - pointer).coerceAtLeast(0f)).div(band).coerceIn(-1f, 1f)
    return strength * abs(strength) * row * 12f * seconds
}
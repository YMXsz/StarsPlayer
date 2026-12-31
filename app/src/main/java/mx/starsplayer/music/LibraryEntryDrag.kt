package mx.starsplayer.music

import androidx.compose.animation.core.animate
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridLayoutInfo
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.abs
import kotlin.math.roundToInt

internal data class LibraryEntryLane(val start: Int, val end: Int, val gap: Int, val first: Int, val second: Int) {
    val secondStart: Int get() = start + first + gap
    fun faceStart(column: Int): Int = if (column == 0) start else secondStart
    fun faceWidth(column: Int): Int = if (column == 0) first else second
}

internal fun libraryEntryLane(width: Int, gap: Int, start: Int, end: Int): LibraryEntryLane {
    val leading = start.coerceIn(0, (width - gap - 2).coerceAtLeast(0))
    val trailing = end.coerceIn(0, (width - gap - leading - 2).coerceAtLeast(0))
    val available = (width - gap - leading - trailing).coerceAtLeast(2)
    val first = available / 2
    return LibraryEntryLane(leading, trailing, gap, first, available - first)
}

/** Keep full-span grid items full-window. Only the two entry faces share the
 * actual foreground lane; their slots include the leading/trailing gutters. */
internal class LibraryEntryGridCells(private val sides: PhoneLandscapeSideInsets) : GridCells {
    override fun Density.calculateCrossAxisCellSizes(availableSize: Int, spacing: Int): List<Int> {
        val lane = libraryEntryLane(availableSize, spacing, sides.start.roundToPx(), sides.end.roundToPx())
        return listOf(lane.start + lane.first, lane.second + lane.end)
    }
}

/** Read the animated dock inset in layout rather than composing both items
 * on each sidebar frame. The padding is logical, including RTL. */
internal fun libraryEntryCellPadding(sides: PhoneLandscapeSideInsets, column: Int): PaddingValues =
    object : PaddingValues {
        override fun calculateLeftPadding(layoutDirection: LayoutDirection): Dp =
            if (layoutDirection == LayoutDirection.Ltr) {
                if (column == 0) sides.start else 0.dp
            } else if (column == 1) sides.end else 0.dp
        override fun calculateRightPadding(layoutDirection: LayoutDirection): Dp =
            if (layoutDirection == LayoutDirection.Ltr) {
                if (column == 1) sides.end else 0.dp
            } else if (column == 0) sides.start else 0.dp
        override fun calculateTopPadding(): Dp = 0.dp
        override fun calculateBottomPadding(): Dp = 0.dp
    }

internal fun libraryEntryKey(entry: LibraryCategory) = "library-entry:" + entry.route

internal fun libraryEntryDropSlot(row: Int, column: Int, columns: Int, count: Int): Int =
    (row.coerceAtLeast(0) * columns + column.coerceIn(0, columns - 1)).coerceAtMost(count - 1)

internal class LibraryEntryDrag(
    val entry: LibraryCategory,
    val from: Int,
    private val count: Int,
    private val rowHeight: Int,
    initialTop: Float,
    val grab: Float,
    private val columns: Int = 1,
    val faceWidth: Float = 0f,
    private val leadingFace: Float = 0f,
    private val trailingFace: Float = 0f,
    private val grabX: Float = 0f,
) {
    private var pointerLeft = faceX(from)
    var left by mutableFloatStateOf(pointerLeft)
        private set
    var pointerTop = initialTop
    private fun faceX(slot: Int): Float = if (slot % columns == 0) leadingFace else trailingFace
    var target by mutableIntStateOf(from)
        private set
    var top by mutableFloatStateOf(initialTop)
        private set
    var lift by mutableFloatStateOf(1f)
        private set
    var released by mutableStateOf(false)
        private set
    private var hasMoved = false

    fun update(info: LazyGridLayoutInfo) {
        val start = info.viewportStartOffset
        val height = info.viewportEndOffset - start
        val items = info.visibleItemsInfo.filter { it.index in 1..count }
        val firstRow = items.firstOrNull { it.index == 1 }
        val minTop = (firstRow?.offset?.y?.minus(start) ?: 0).coerceAtLeast(0)
        val lastRow = items.firstOrNull { it.index == count }
        val maxTop = minOf(lastRow?.offset?.y?.minus(start) ?: height, height - rowHeight)
        top = pointerTop.coerceIn(minTop.toFloat(), maxTop.coerceAtLeast(minTop).toFloat())
        val anchor = items.firstOrNull() ?: return
        val row = (anchor.index - 1) / columns + ((top - (anchor.offset.y - start)) / rowHeight).roundToInt()
        left = if (columns == 1) 0f else pointerLeft.coerceIn(leadingFace, trailingFace)
        val column = if (columns == 2 && left >= (leadingFace + trailingFace) * .5f) 1 else 0
        target = libraryEntryDropSlot(row, column, columns, count)
    }

    fun move(localX: Float, localY: Float, info: LazyGridLayoutInfo) {
        if (abs(localY - grab - pointerTop) > .3f || (columns > 1 && abs(localX - grabX - pointerLeft) > .3f)) hasMoved = true
        pointerTop = localY - grab
        pointerLeft = localX - grabX
        update(info)
    }

    fun release() { released = true }

    suspend fun follow(grid: LazyGridState) {
        grid.scroll(MutatePriority.UserInput) {
            var last = withFrameNanos { it }
            while (!released) {
                val frame = withFrameNanos { it }
                if (released) break
                if (hasMoved) {
                    val info = grid.layoutInfo
                    val height = info.viewportEndOffset - info.viewportStartOffset
                    val header = info.visibleItemsInfo.firstOrNull { it.index == 0 }
                    val start = (header?.let { it.offset.y + it.size.height - info.viewportStartOffset } ?: 0)
                        .coerceAtLeast(0)
                    val end = height - info.afterContentPadding
                    val seconds = (frame - last).coerceAtMost(32_000_000L) / 1_000_000_000f
                    val delta = edgeSpeed(pointerTop + grab, start.toFloat(), end.toFloat(), rowHeight.toFloat()) * seconds
                    if ((delta < 0f && grid.canScrollBackward) || (delta > 0f && grid.canScrollForward)) scrollBy(delta)
                    update(grid.layoutInfo)
                }
                last = frame
            }
        }
    }

    suspend fun settle(grid: LazyGridState, slot: Int) {
        val info = grid.layoutInfo
        val anchor = info.visibleItemsInfo.firstOrNull { it.index in 1..count }
        val end = anchor?.let { (it.offset.y - info.viewportStartOffset + (slot / columns - (it.index - 1) / columns) * rowHeight).toFloat() } ?: top
        val begin = top
        val beginX = left
        val endX = faceX(slot)
        animate(0f, 1f, animationSpec = queueDropSpring()) { fraction, _ ->
            lift = (1f - fraction).coerceIn(0f, 1f)
            top = begin + (end - begin) * fraction
            left = beginX + (endX - beginX) * fraction
        }
    }
}

internal fun Modifier.libraryEntryHandles(
    grid: LazyGridState,
    entries: List<LibraryCategory>,
    enabled: Boolean,
    columns: Int,
    gutter: Dp,
    direction: LayoutDirection,
    rowContentInset: Dp = LibraryEntrySideInset,
    tabletLaneSides: PhoneLandscapeSideInsets? = null,
    onStart: (LibraryEntryDrag) -> Unit,
    onEnd: (LibraryEntryDrag, Boolean) -> Unit,
) = pointerInput(grid, entries, enabled, columns, gutter, direction, rowContentInset, tabletLaneSides) {
    if (!enabled) return@pointerInput
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        fun logicalX(physical: Float): Float = if (direction == LayoutDirection.Rtl) size.width - physical else physical
        val x = logicalX(down.position.x)
        val layout = grid.layoutInfo
        val tabletLane = tabletLaneSides?.takeIf { columns == 2 }?.let {
            libraryEntryLane(size.width, 13.dp.roundToPx(), it.start.roundToPx(), it.end.roundToPx())
        }
        val hit = layout.visibleItemsInfo.firstOrNull {
            if (it.index !in 1..entries.size) return@firstOrNull false
            val top = it.offset.y - layout.viewportStartOffset
            val column = (it.index - 1) % columns
            val right = if (columns == 1) size.width - rowContentInset.toPx()
                else if (tabletLane != null) tabletLane.faceStart(column) + tabletLane.faceWidth(column) - 17.dp.toPx()
                else if (column == 0) it.size.width - 17.dp.toPx()
                else size.width - gutter.toPx() - 17.dp.toPx()
            val height = if (columns == 1) it.size.height.toFloat() else 43.dp.toPx()
            x in (right - 38.dp.toPx())..right && down.position.y >= top && down.position.y < top + height
        } ?: return@awaitEachGesture
        val entry = entries[hit.index - 1]
        if (hit.key != libraryEntryKey(entry)) return@awaitEachGesture
        val top = (hit.offset.y - layout.viewportStartOffset).toFloat()
        val column = (hit.index - 1) % columns
        val firstFace = tabletLane?.start?.toFloat() ?: if (columns == 1) 0f else gutter.toPx()
        val secondFace = tabletLane?.secondStart?.toFloat() ?: if (columns == 1) 0f else (size.width - hit.size.width).toFloat()
        val faceX = if (column == 0) firstFace else secondFace
        val faceWidth = tabletLane?.faceWidth(column)?.toFloat()
            ?: if (columns == 1) 0f else (hit.size.width - gutter.toPx()).coerceAtLeast(1f)
        val drag = LibraryEntryDrag(entry, hit.index - 1, entries.size, hit.size.height, top, down.position.y - top,
            columns, faceWidth, firstFace, secondFace, x - faceX)
        down.consume()
        onStart(drag)
        var dropped = false
        try {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val finger = event.changes.firstOrNull { it.id == down.id } ?: break
                if (finger.isConsumed) break
                finger.consume()
                drag.move(logicalX(finger.position.x), finger.position.y, grid.layoutInfo)
                if (!finger.pressed) { dropped = true; break }
            }
        } finally {
            onEnd(drag, dropped)
        }
    }
}

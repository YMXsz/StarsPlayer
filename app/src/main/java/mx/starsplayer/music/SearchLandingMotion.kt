package mx.starsplayer.music

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.OverscrollFactory
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt

internal val SearchLandingTitleSpace = 44.dp
internal val SearchLandingFieldInset = 16.dp
internal val SearchLandingFieldHeight = 44.dp
internal val SearchLandingPinnedInset = 12.dp
internal val SearchLandingRestOffset = SearchLandingTitleSpace + SearchLandingFieldInset
internal val SearchLandingLandscapeTitleSpace = 58.dp
internal val SearchLandingLandscapeFieldInset = 6.dp
internal val SearchLandscapeFieldHeight = 36.dp
internal val PhoneLandscapeCollectionBodyTop = 64.dp

/** Tab navigation restores a settled search scene. Only explicit open/close on
 * the currently selected Search tab animates the field. Re-entering a tab even
 * mid-morph starts at the saved endpoint, rather than replaying the entrance. */
@Composable
internal fun rememberSearchFieldProgress(active: Boolean, searchTabSelected: Boolean): State<Float> =
    key(searchTabSelected) {
        animateFloatAsState(
            targetValue = if (active && searchTabSelected) 1f else 0f,
            animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
            label = "Search field morph",
        )
    }

/** Shared by the landing field and the activation handoff. Pull changes its material, not its position. */
internal class SearchLandingMotion(val sidebarOpticalBackdrop: io.github.neoruaa.glasmio.glass.render.backdrops.LayerBackdrop) {
    val dock = Animatable(0f)
    val edgeGlass = Animatable(0f)
    // The same read-only title geometry drives both resting field and the active
    // search handoff, rather than starting a second positional spring after scroll.
    private data class FollowedTitle(val travel: () -> Float, val pageTop: Dp, val pinnedOnly: Boolean, val tabletGeometry: (() -> TabletSearchLandingGeometry)? = null)
    private val followedTitle = mutableStateOf<FollowedTitle?>(null)
    fun followTitle(reader: () -> Float, pageTop: Dp, pinnedOnly: Boolean,
        tabletGeometry: (() -> TabletSearchLandingGeometry)? = null) {
        val next = FollowedTitle(reader, pageTop, pinnedOnly, tabletGeometry)
        if (followedTitle.value != next) followedTitle.value = next
    }

    fun material(): Float = searchLandingGlassProgress(dock.value, edgeGlass.value)

    fun top(density: Density, statusTop: Dp, phoneLandscape: Boolean = false, tablet: Boolean = false): Int = with(density) {
        val follow = followedTitle.value
        follow?.tabletGeometry?.invoke()?.let { geometry ->
            return searchLandingTopPx(
                (geometry.pageTop + geometry.restOffset).roundToPx(),
                (geometry.pageTop + SearchLandingPinnedInset).roundToPx(),
                follow.travel(),
            )
        }
        val anchor = follow?.pageTop ?: statusTop
        val pinnedOnly = follow?.pinnedOnly ?: tablet
        val restOffset = if (pinnedOnly) SearchLandingPinnedInset else if (phoneLandscape) SearchLandingLandscapeTitleSpace + SearchLandingLandscapeFieldInset
            else SearchLandingRestOffset
        searchLandingTopPx(
            (anchor + restOffset).roundToPx(),
            (anchor + SearchLandingPinnedInset).roundToPx(),
            follow?.travel?.invoke() ?: dock.value,
        )
    }
}

/** Map the actual displayed title travel to the field's continuous rest→pin
 * interval, ending exactly when the title's bottom leaves the title viewport. */
internal fun searchLandingHasScrollingTitle(tablet: Boolean, dockedSidebarTitle: Boolean): Boolean =
    !tablet || dockedSidebarTitle

internal fun searchLandingTitleTravel(restTitleTop: Float, titleTop: Float, titleHeight: Float, viewportTop: Float): Float {
    val travel = restTitleTop + titleHeight - viewportTop
    return if (!travel.isFinite() || travel <= 0f || !titleTop.isFinite()) 0f
    else ((restTitleTop - titleTop) / travel).coerceIn(0f, 1f)
}

/** Landing geometry follows the same live sidebar progress as the active row.
 * Keep both endpoint layouts, but never switch the title reservation all at once. */
internal data class TabletSearchLandingGeometry(
    val pageTop: Dp, val titleSpace: Dp, val fieldInset: Dp, val restOffset: Dp,
)
internal fun tabletSearchLandingGeometry(closedTop: Dp, actualTop: Dp, progress: Float): TabletSearchLandingGeometry {
    val p = progress.coerceIn(0f, 1f)
    val title = SearchLandingTitleSpace * p
    val inset = SearchLandingPinnedInset + (SearchLandingFieldInset - SearchLandingPinnedInset) * p
    return TabletSearchLandingGeometry(
        closedTop + (actualTop - closedTop) * p, title.coerceAtLeast(1.dp), inset, title + inset,
    )
}

/** The lazy item offset already excludes start padding, so it stays valid
 * while the sidebar transition is remeasuring the list. */
internal fun tabletSearchTitleScrollPx(firstIndex: Int, firstOffset: Int, titleOffset: Int?): Float =
    titleOffset?.let { -it.toFloat() } ?: if (firstIndex == 0) firstOffset.toFloat() else Float.POSITIVE_INFINITY

/** Actual active search row top: closed Tab reservation -> shared sidebar toolbar. */
internal fun activeSearchToolbarTop(closedPageTop: Dp, actualStatusTop: Dp, sidebarProgress: Float): Dp {
    val closed = closedPageTop + SearchLandingPinnedInset
    val docked = actualStatusTop + 8.dp
    return closed + (docked - closed) * sidebarProgress.coerceIn(0f, 1f)
}

internal fun searchLandingTopPx(rest: Int, pinned: Int, dockProgress: Float): Int =
    (rest + (pinned - rest) * dockProgress.coerceIn(0f, 1f)).roundToInt()

internal fun searchLandingTitleHasLeft(titleBottom: Int, statusBottom: Int): Boolean =
    titleBottom <= statusBottom

internal fun searchLandingGlassProgress(dockProgress: Float, edgeGlass: Float): Float =
    maxOf(dockProgress, edgeGlass).coerceIn(0f, 1f)

internal fun Density.searchLandingShouldDock(list: LazyListState, statusTop: Dp, titleSpace: Dp = SearchLandingTitleSpace): Boolean =
    searchLandingTitleHasLeft(
        rootTabTitleSlotY(list, statusTop) + TopChromeControlOffset.roundToPx() + titleSpace.roundToPx(),
        statusTop.roundToPx(),
    )

/**
 * Keep the actual Glasmio page overscroll effect, including its draw node and spring.
 * Observe its displacement on frame boundaries; a finger-up is not a settle signal.
 */
internal class SearchReboundTracker {
    private var effect: OverscrollEffect? = null
    private var body: LayoutCoordinates? = null
    private val items = mutableMapOf<Any, LayoutCoordinates>()

    fun track(factory: OverscrollFactory): OverscrollFactory = TrackedFactory(this, factory)

    private data class TrackedFactory(
        val tracker: SearchReboundTracker,
        val delegate: OverscrollFactory,
    ) : OverscrollFactory {
        override fun createOverscrollEffect(): OverscrollEffect =
            delegate.createOverscrollEffect().also { tracker.effect = it }
    }

    fun bodyModifier(modifier: Modifier): Modifier =
        modifier.onGloballyPositioned { body = it }

    fun itemModifier(key: Any): Modifier =
        Modifier.onGloballyPositioned { items[key] = it }

    fun hasRenderedRowBehind(list: LazyListState, maskBottom: Int): Boolean {
        val viewport = body?.takeIf { it.isAttached } ?: return false
        return list.layoutInfo.visibleItemsInfo.any { visible ->
            val child = items[visible.key]?.takeIf { it.isAttached } ?: return@any false
            val drawnTop = viewport.localPositionOf(child, Offset.Zero).y
            drawnTop.isFinite() && itemOverlapsTopMask(drawnTop.roundToInt(), visible.size, maskBottom)
        }
    }

    fun hasRenderedRowBehindField(list: LazyListState, fieldTop: Int, fieldBottom: Int, excluded: Set<Any>): Boolean {
        val viewport = body?.takeIf { it.isAttached } ?: return false
        return list.layoutInfo.visibleItemsInfo.any { visible ->
            if (visible.key in excluded) return@any false
            val child = items[visible.key]?.takeIf { it.isAttached } ?: return@any false
            val drawnTop = viewport.localPositionOf(child, Offset.Zero).y
            drawnTop.isFinite() && searchFieldOverlapsRow(drawnTop.roundToInt(), visible.size, fieldTop, fieldBottom)
        }
    }
    fun nativeSpringMoving(): Boolean = effect?.isInProgress == true

    fun isMoving(list: LazyListState): Boolean =
        searchReboundIsMoving(effect?.isInProgress == true, renderedShiftPx(list))

    fun renderedShiftPx(list: LazyListState): Float {
        val viewport = body?.takeIf { it.isAttached } ?: return 0f
        val layout = list.layoutInfo
        // Measure an actual placed child so we see both the list-level spring and
        // Glasmio's outer fallback spring, even when only one received the gesture.
        for (visible in layout.visibleItemsInfo) {
            val child = items[visible.key]?.takeIf { it.isAttached } ?: continue
            val drawnTop = viewport.localPositionOf(child, Offset.Zero).y
            if (drawnTop.isFinite()) return drawnTop - (visible.offset - layout.viewportStartOffset)
        }
        return 0f
    }

    /** Root title slot is a real placed marker inside either lazy collection.
     * Comparing it with the logical offset exposes the native visual spring. */
    fun renderedRootShiftPx(state: ScrollableState, key: Any): Float {
        val viewport = body?.takeIf { it.isAttached } ?: return 0f
        val child = items[key]?.takeIf { it.isAttached } ?: return 0f
        val lazyTop = when (state) {
            is LazyListState -> state.layoutInfo.let { info ->
                info.visibleItemsInfo.firstOrNull { it.key == key }
                    ?.let { it.offset - info.viewportStartOffset }
            }
            is LazyGridState -> state.layoutInfo.let { info ->
                info.visibleItemsInfo.firstOrNull { it.key == key }
                    ?.let { it.offset.y - info.viewportStartOffset }
            }
            else -> null
        } ?: return 0f
        val drawnTop = viewport.localPositionOf(child, Offset.Zero).y
        return if (drawnTop.isFinite()) drawnTop - lazyTop else 0f
    }
    suspend fun awaitSettled(list: LazyListState) {
        var stillFrames = 0
        var firstFrame = Long.MIN_VALUE
        var elapsed = 0L
        do {
            withFrameNanos { frame ->
                if (firstFrame == Long.MIN_VALUE) firstFrame = frame
                elapsed = frame - firstFrame
                stillFrames = nextSearchReboundStillFrames(stillFrames, isMoving(list))
            }
        } while (!searchLandingReboundFinished(stillFrames, elapsed))
    }
}

internal const val SearchReboundStillFrames = 3

internal fun searchLandingPullDirection(pullPx: Float, thresholdPx: Float): Int = when {
    pullPx < -thresholdPx -> -1
    pullPx > thresholdPx -> 1
    else -> 0
}

// A detached or misreported native effect must never lock the material in its rebound state.
internal fun searchLandingReboundFinished(stillFrames: Int, elapsedNanos: Long): Boolean =
    stillFrames >= SearchReboundStillFrames || elapsedNanos >= 850_000_000L

internal fun nextSearchReboundStillFrames(previous: Int, inProgress: Boolean): Int =
    if (inProgress) 0 else previous + 1

internal fun searchReboundIsMoving(nativeInProgress: Boolean, renderedShiftPx: Float): Boolean =
    nativeInProgress || abs(renderedShiftPx) > 1.5f

internal fun searchFieldOverlapsRow(rowTop: Int, rowHeight: Int, fieldTop: Int, fieldBottom: Int): Boolean =
    rowHeight > 0 && fieldBottom > fieldTop && rowTop < fieldBottom - 1 && rowTop + rowHeight > fieldTop + 1

/** Only the visible foreground title can need protection; the status gradient
 * and the search field own their separate regions. A small anticipation band
 * lets the frost fade in just before a moving card reaches the title. */
internal fun searchLandingTitleBand(
    titleTop: Int, titleHeight: Int, statusBottom: Int, fieldTop: Int, anticipation: Int = 0,
): IntRange? {
    val start = maxOf(titleTop, statusBottom)
    val end = minOf(titleTop + titleHeight, fieldTop)
    return if (end > start) start until minOf(end + anticipation.coerceAtLeast(0), fieldTop) else null
}

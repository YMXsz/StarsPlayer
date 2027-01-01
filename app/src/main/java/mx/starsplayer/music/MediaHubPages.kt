package mx.starsplayer.music

import android.content.ContentUris
import androidx.compose.animation.core.animateFloatAsState

import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.abs
import kotlinx.coroutines.flow.collectLatest


import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import io.github.neoruaa.glasmio.ui.GlasmioMixedText as Text
import mx.starsplayer.music.ui.theme.StarsTextButton as TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import io.github.neoruaa.glasmio.glass.render.backdrops.conditionalLayerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop

import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext


import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Density

import io.github.neoruaa.glasmio.glass.render.backdrops.LayerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.layerBackdrop
import io.github.neoruaa.glasmio.glass.trackBackdropPosition
import io.github.neoruaa.glasmio.glass.GlassSurface
import mx.starsplayer.music.ui.theme.StarsGlass
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.scaffold.GlasmioOverscrollHost
import mx.starsplayer.music.scrollbar.GlasmioVerticalScrollBar

internal const val ArtistIconName = "stars.artist"

@Composable
internal fun ArtistGlyph(modifier: Modifier = Modifier, tint: Color = GlasmioTheme.colors.content) {
    Icon(painterResource(R.drawable.icon_artist_custom), contentDescription = null, modifier = modifier, tint = tint)
}

internal fun artistPlaceholderBackground(dark: Boolean, foreground: Color): Color =
    if (dark) foreground.copy(alpha = .085f) else Color(0xFFD1D1D6)

@Composable
internal fun ArtistPlaceholder(modifier: Modifier = Modifier) {
    val foreground = GlasmioTheme.colors.content
    val background = artistPlaceholderBackground(GlasmioTheme.colors.isDark, foreground)
    BoxWithConstraints(
        modifier.clip(CircleShape).background(background),
        contentAlignment = Alignment.Center,
    ) {
        ArtistGlyph(Modifier.size((minOf(maxWidth, maxHeight) * .59f).coerceAtLeast(1.dp)),
            tint = foreground.copy(alpha = .48f))
    }
}

private val HubMargin = 18.dp
private val HubCardGap = 11.dp
private val HubPalette = listOf(
    Color(0xFF305FBD), Color(0xFF9C2D68), Color(0xFF5942A4),
    Color(0xFFAC472C), Color(0xFF197465), Color(0xFF77387F),
)

internal data class HubPagesData(
    val catalog: HubCatalog,
    val recent: List<DeviceSong>,
    val saved: List<DeviceSong>,
    val browsePlays: List<BrowsePlay> = emptyList(),
    val chartStats: Map<Long, ChartTrackStats> = chartStatsFromPlays(browsePlays),
    val chartNow: Long = System.currentTimeMillis(),
) {
    val chartDay: java.time.LocalDate get() = java.time.Instant.ofEpochMilli(chartNow).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
    val browse: BrowseFeed by lazy { buildBrowseFeed(catalog, recent, browsePlays, now = chartNow, chartStats = chartStats) }
    fun tracks(shelf: HubShelf): List<DeviceSong> = when (shelf) {
        HubShelf.Latest -> browse.freshSongs
        HubShelf.Recent -> recent
        HubShelf.Saved -> saved
        HubShelf.RecentHot, HubShelf.FreshChart, HubShelf.WeekChart, HubShelf.MonthChart, HubShelf.YearChart ->
            browse.charts.firstOrNull { it.shelf == shelf }?.tracks.orEmpty()
        HubShelf.Artists, HubShelf.Albums, HubShelf.Released, HubShelf.FrequentAlbums, HubShelf.AddedAlbums, HubShelf.ExploreArtists -> emptyList()
    }

    fun cover(shelf: HubShelf): DeviceSong? = when (shelf) {
        HubShelf.Artists, HubShelf.ExploreArtists -> null
        HubShelf.Albums -> catalog.newestAlbums.firstOrNull()?.cover
        HubShelf.Released -> releasedHomeAlbums(catalog.albums).firstOrNull()?.cover
        HubShelf.FrequentAlbums -> browse.frequentAlbums.firstOrNull()?.cover
        HubShelf.AddedAlbums -> browse.addedAlbums.firstOrNull()?.cover
        else -> tracks(shelf).firstOrNull()
    }

    fun count(shelf: HubShelf): Int = when (shelf) {
        HubShelf.Artists -> catalog.artists.size
        HubShelf.ExploreArtists -> browse.artists.size
        HubShelf.Albums -> catalog.albums.size
        HubShelf.Released -> releasedHomeAlbums(catalog.albums).size
        HubShelf.FrequentAlbums -> browse.frequentAlbums.size
        HubShelf.AddedAlbums -> browse.addedAlbums.size
        else -> tracks(shelf).size
    }
}

internal val LocalTabletShowsRootTitle = compositionLocalOf { false }
internal val LocalTabletTopNavigation = compositionLocalOf { false }
internal val LocalTabletRootTitleVisibility = compositionLocalOf<() -> Float> { { 1f } }
internal val LocalTabletRootTitleSlotMarker = compositionLocalOf<Modifier> { Modifier }
internal const val RootTabTitleSlot = "root-tab-title"
internal val RootTabPortraitTitleSpace = 44.dp
// One visual content line: the first heading, small caption, or row/capsule
// lands at the same position. Their own font and icon insets differ.
internal fun rootTabFirstContentTop(landscape: Boolean): Dp = if (landscape) 76.dp else 82.dp
internal fun rootTabTitleSpace(landscape: Boolean): Dp = if (landscape) PhoneLandscapeHomeHeaderHeight else RootTabPortraitTitleSpace
internal fun rootHomeFirstInset(landscape: Boolean): Dp =
    rootTabFirstContentTop(landscape) - rootTabTitleSpace(landscape) - (if (landscape) 4.dp else 9.dp)
internal fun rootBrowseFirstInset(landscape: Boolean): Dp =
    rootTabFirstContentTop(landscape) - rootTabTitleSpace(landscape) - (if (landscape) 1.dp else 9.dp)
internal fun rootLibraryTitleSpace(landscape: Boolean): Dp =
    rootTabFirstContentTop(landscape) - (if (landscape) 0.dp else 18.dp)

internal fun Density.rootTabTitleSlotY(state: ScrollableState, top: Dp): Int {
    val slot = when (state) {
        is LazyListState -> state.layoutInfo.let { info ->
            info.visibleItemsInfo.firstOrNull { it.key == RootTabTitleSlot }
                ?.let { it.offset - info.viewportStartOffset }
                ?: if (state.firstVisibleItemIndex == 0) top.roundToPx() else -10000
        }
        is LazyGridState -> state.layoutInfo.let { info ->
            info.visibleItemsInfo.firstOrNull { it.key == RootTabTitleSlot }
                ?.let { it.offset.y - info.viewportStartOffset }
                ?: if (state.firstVisibleItemIndex == 0) top.roundToPx() else -10000
        }
        else -> top.roundToPx()
    }
    return slot
}

internal fun Density.rootTabTitleY(state: ScrollableState, top: Dp, controlOffset: Dp = TopChromeControlOffset): Int =
    (rootTabTitleSlotY(state, top) + controlOffset.roundToPx()).coerceAtLeast(-TopChromeControlHeight.roundToPx())

// The native overscroll effect can consume the final delta before the parent's
// nested-scroll connection sees it. Observe the pointer without consuming it.
internal fun Modifier.observeRootEdgePull(state: ScrollableState, pull: MutableFloatState,
    ignorePull: () -> Boolean = { false }) =
    pointerInput(state, pull, ignorePull) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
            var displacement = Offset.Zero
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Final)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) break
                    val delta = change.position - change.previousPosition
                    displacement += delta
                    // A search-header drag is not a page edge pull. Do not
                    // start the status frost while its own slot is collapsing.
                    if (ignorePull()) {
                        pull.floatValue = 0f
                        continue
                    }
                    if (abs(displacement.y) <= viewConfiguration.touchSlop ||
                        abs(displacement.y) <= abs(displacement.x)) continue
                    val atEdge = (delta.y > 0f && !state.canScrollBackward) ||
                        (delta.y < 0f && !state.canScrollForward)
                    val oldPull = pull.floatValue
                    if (delta.y * oldPull < 0f) {
                        val next = oldPull + delta.y
                        pull.floatValue = if (next * oldPull > 0f) next else 0f
                    } else if (atEdge) {
                        pull.floatValue = oldPull + delta.y
                    } else if (state.canScrollForward && state.canScrollBackward) {
                        pull.floatValue = 0f
                    }
                }
            } finally {
                pull.floatValue = 0f
            }
        }
    }


/** When the sidebar changes the first slot's height, preserve a genuinely
 * scrolled page. A page at its initial edge must keep the first (heading) key
 * anchored rather than inheriting the first album/card as its new top. */
@Composable
private fun TabletRootSlotAnchor(state: ScrollableState, titleVisible: Boolean, top: Dp) {
    var previous by remember(state) { mutableStateOf<Pair<Boolean, Dp>?>(null) }
    val nearStartPx = with(androidx.compose.ui.platform.LocalDensity.current) { 64.dp.roundToPx() }
    LaunchedEffect(state, titleVisible, top) {
        val changed = previous != (titleVisible to top)
        previous = titleVisible to top
        if (changed) when (state) {
            is LazyListState -> if (state.firstVisibleItemIndex <= 1 && state.firstVisibleItemScrollOffset <= nearStartPx) state.scrollToItem(0)
            is LazyGridState -> if (state.firstVisibleItemIndex <= 1 && state.firstVisibleItemScrollOffset <= nearStartPx) state.scrollToItem(0)
            else -> Unit
        }
    }
}
@Composable
internal fun RootTabPage(
    title: String,
    state: ScrollableState,
    top: Dp,
    pull: () -> Float,
    modifier: Modifier = Modifier,
    bottom: Dp = 0.dp,
    headingMotion: RootHeaderMotion,
    compactLandscapeHeading: Boolean = false,
    ground: Color = starsPageBackground(),
    tabletSidebarBackdrop: LayerBackdrop? = null,
    tabletSidebarCaptureEnabled: Boolean = false,
    content: @Composable () -> Unit,
) {
    val touchPull = remember(state) { mutableFloatStateOf(0f) }
    val pagePull = { touchPull.floatValue.takeUnless { it == 0f } ?: pull() }
    // The closed sidebar leaves the selected top tab as the sole root heading.
    // When the drawer opens, restore the normal scrolling heading and content.
    if (LocalTabletTopNavigation.current) {
        val showsTitle = LocalTabletShowsRootTitle.current
        TabletRootSlotAnchor(state, false, top)
        val realTop = starsNavigationStatusInset()
        val maskHeight = realTop + 8.dp + 44.dp
        val backdrop = tabletSidebarBackdrop ?: rememberLayerBackdrop()
        val sidebarCapture = tabletSidebarBackdrop != null && tabletSidebarCaptureEnabled &&
            showsTitle && isTabletLandscapeLayout() && phoneLandscapeFullViewportWidth() >= 840.dp
        val density = androidx.compose.ui.platform.LocalDensity.current
        val rebound = remember(state) { SearchReboundTracker() }
        val renderedShift = remember(state) { mutableFloatStateOf(0f) }
        // The lazy layout's offsets do not include the native spring. Measure
        // the actual placed title-slot marker while the title stays in its row.
        val latestPull by rememberUpdatedState(pagePull)
        LaunchedEffect(rebound, state, showsTitle) {
            if (!showsTitle) {
                renderedShift.floatValue = 0f
                return@LaunchedEffect
            }
            snapshotFlow { Triple(latestPull(), state.isScrollInProgress, rebound.nativeSpringMoving()) }.collectLatest {
                var still = 0
                var first = 0L
                var elapsed = 0L
                do {
                    withFrameNanos { frame ->
                        if (first == 0L) first = frame
                        elapsed = frame - first
                        renderedShift.floatValue = rebound.renderedRootShiftPx(state, RootTabTitleSlot)
                        still = nextSearchReboundStillFrames(still,
                            searchReboundIsMoving(rebound.nativeSpringMoving(), renderedShift.floatValue))
                    }
                } while (state.isScrollInProgress || !searchLandingReboundFinished(still, elapsed))
            }
        }
        val titleVisibility = LocalTabletRootTitleVisibility.current
        val latestTitleVisibility by rememberUpdatedState(titleVisibility)
        fun titleOpacity(): Float = with(density) {
            val y = rootTabTitleSlotY(state, top).toFloat() - top.toPx() + realTop.toPx() + 8.dp.toPx()
            ((y + 44.dp.toPx() - realTop.toPx()) / 44.dp.toPx()).coerceIn(0f, 1f) * latestTitleVisibility()
        }
        fun contentBehindTitle(anticipation: Dp): Boolean = with(density) {
            if (!showsTitle || titleOpacity() <= .002f ||
                (!state.canScrollBackward && renderedShift.floatValue >= -.5f && latestPull() >= -10.dp.toPx())) return@with false
            val y = rootTabTitleSlotY(state, top).toFloat() - top.toPx() + realTop.toPx() + 8.dp.toPx()
            val start = maxOf(y.toInt(), realTop.roundToPx())
            val end = (y + 44.dp.toPx() + anticipation.toPx()).toInt()
            tabletRootContentOverlapsTitle(state, start, end, renderedShift.floatValue.toInt())
        }
        val actualOverlap by remember(state, showsTitle, top, realTop, density) {
            derivedStateOf { contentBehindTitle(0.dp) }
        }
        val approaching by remember(state, showsTitle, top, realTop, density) {
            derivedStateOf { contentBehindTitle(12.dp) }
        }
        val animatedPresence = rememberTopMaskPresence(approaching)
        val maskPresence = remember(animatedPresence, state, showsTitle, density, top, realTop) {
            derivedStateOf { (if (actualOverlap) 1f else animatedPresence.value) * titleOpacity() }
        }
        val maskVisible by remember(maskPresence) { derivedStateOf { maskPresence.value > .002f } }
        // A title-less top-Tab root still shares the phone's short-list
        // upward rebound frost, without inventing a duplicate title.
        val untitledPull = rememberRootUpwardMask(state, pagePull)
        val untitledMaskVisible by remember(untitledPull, showsTitle) {
            derivedStateOf { !showsTitle && untitledPull.value > .002f }
        }
        val activeMaskHeight = if (showsTitle) maskHeight else top
        val capture = GlasmioTheme.appearance.usesBackdrop &&
            (sidebarCapture || approaching || maskVisible || untitledMaskVisible)
        Box(modifier.fillMaxSize().clipToBounds().observeRootEdgePull(state, touchPull)) {
            // The same recording feeds the title frost and the live docked
            // sidebar, excluding the title/frost/scrollbar painted above it.
            Box(rebound.bodyModifier(Modifier.matchParentSize()).conditionalLayerBackdrop(backdrop,
                captureEnabled = capture, maxCaptureHeight = if (sidebarCapture) Dp.Unspecified
                    else activeMaskHeight + 48.dp, reuseContent = true)
                .then(if (tabletSidebarBackdrop != null) Modifier.trackBackdropPosition(backdrop) else Modifier)
                .background(ground)) {
                StarsScrollableBody(Modifier.matchParentSize()) {
                    val factory = LocalOverscrollFactory.current
                    val trackedFactory = remember(factory, rebound) { factory?.let(rebound::track) }
                    val slotMarker = remember(rebound) { rebound.itemModifier(RootTabTitleSlot) }
                    CompositionLocalProvider(
                        LocalOverscrollFactory provides trackedFactory,
                        LocalTabletRootTitleSlotMarker provides slotMarker,
                    ) { content() }
                }
            }
            if (showsTitle && maskVisible) FrostedTopMask(backdrop, maskHeight, ground,
                Modifier.graphicsLayer { alpha = maskPresence.value }, blendBelowStatusBar = realTop,
                dividerOwnsStatusBar = false, touchOpacity = { maskPresence.value })
            if (untitledMaskVisible) FrostedTopMask(backdrop, activeMaskHeight, ground,
                Modifier.graphicsLayer { alpha = untitledPull.value }, dividerOwnsStatusBar = false,
                touchOpacity = { untitledPull.value })
            if (showsTitle) TabletRootTitleLayer(title, state, top)
            GlasmioVerticalScrollBar(state = state, modifier = Modifier.align(Alignment.CenterEnd),
                trackPadding = PaddingValues(top = top + 12.dp, bottom = bottom), contentEdgePullPx = pagePull())
        }
        return
    }
    val backdrop = rememberLayerBackdrop()
    val height = top + if (compactLandscapeHeading) PhoneLandscapeHomeToolbarTop + TopChromeControlHeight else TopChromeMaskBottom
    val upwardMask = rememberRootUpwardMask(state, pagePull)
    val capture by remember(upwardMask) { derivedStateOf { upwardMask.value > .001f } }
    val glass = GlasmioTheme.appearance.usesBackdrop
    val pullMaskVisible = state.isShortTab() && capture
    val density = androidx.compose.ui.platform.LocalDensity.current
    val returnMaskWanted by remember(state, top, headingMotion, density, compactLandscapeHeading) {
        derivedStateOf {
            with(density) { returnedTitleCoversContent(state, top, headingMotion) }
        }
    }
    val returnPresence = rememberTopMaskPresence(returnMaskWanted)
    val returnMask by remember(returnPresence) { derivedStateOf { returnPresence.value > .002f } }
    Box(modifier.fillMaxSize().clipToBounds().observeRootEdgePull(state, touchPull)) {
        Box(Modifier.matchParentSize().conditionalLayerBackdrop(backdrop,
            captureEnabled = glass && (pullMaskVisible || returnMask),
            maxCaptureHeight = height + 48.dp, reuseContent = true).background(ground)) {
            StarsScrollableBody(Modifier.matchParentSize()) { content() }
            if (!returnMask && !pullMaskVisible) RootTabTitleLayer(title, state, top, headingMotion)
        }
        RootTabHeadingMask(title, state, top, headingMotion, backdrop, ground,
            returnMask = returnMask, returnPresence = returnPresence,
            returnHeight = height, pullVisible = pullMaskVisible,
            pullHeight = { height }, pullProgress = upwardMask)
        GlasmioVerticalScrollBar(
            state = state,
            modifier = Modifier.align(Alignment.CenterEnd),
            trackPadding = PaddingValues(top = libraryCollectionBodyTop(top), bottom = bottom),
            contentEdgePullPx = pagePull(),
        )
    }
}

private fun tabletRootContentOverlapsTitle(
    state: ScrollableState, start: Int, end: Int, shift: Int,
): Boolean = when (state) {
    is LazyListState -> state.layoutInfo.let { info ->
        info.visibleItemsInfo.any {
            it.key != RootTabTitleSlot &&
                searchFieldOverlapsRow(it.offset - info.viewportStartOffset + shift, it.size, start, end)
        }
    }
    is LazyGridState -> state.layoutInfo.let { info ->
        info.visibleItemsInfo.any {
            it.key != RootTabTitleSlot &&
                searchFieldOverlapsRow(it.offset.y - info.viewportStartOffset + shift, it.size.height, start, end)
        }
    }
    else -> false
}

@Composable
private fun rememberRootUpwardMask(state: ScrollableState, pull: () -> Float): androidx.compose.runtime.State<Float> {
    val threshold = with(androidx.compose.ui.platform.LocalDensity.current) { 10.dp.toPx() }
    val latestPull by rememberUpdatedState(pull)
    val active by remember(state, threshold) { derivedStateOf { state.isShortTab() && latestPull() < -threshold } }
    return animateFloatAsState(if (active) 1f else 0f, tween(if (active) 70 else 310),
        label = "Root upward glass")
}

private fun ScrollableState.isShortTab(): Boolean = !canScrollBackward && !canScrollForward

private fun Density.returnedTitleCoversContent(
    state: ScrollableState, top: Dp, heading: RootHeaderMotion,
): Boolean {
    if (!heading.returning || !state.canScrollBackward) return false
    val upper = with(heading) { offset(titleY(state, top), top).toInt() }
    val lower = upper + TopChromeControlHeight.roundToPx()
    if (lower <= top.roundToPx()) return false
    return when (state) {
        is LazyListState -> state.layoutInfo.let { info ->
            info.visibleItemsInfo.any {
                val y = it.offset - info.viewportStartOffset
                it.key != RootTabTitleSlot && it.key != SearchFieldSlot && y < lower && y + it.size > upper
            }
        }
        is LazyGridState -> state.layoutInfo.let { info ->
            info.visibleItemsInfo.any {
                val y = it.offset.y - info.viewportStartOffset
                it.key != RootTabTitleSlot && y < lower && y + it.size.height > upper
            }
        }
        else -> false
    }
}

internal fun rootTabTitleOpacity(titleTop: Float, titleHeight: Float, statusHeight: Float): Float =
    ((titleTop + titleHeight - statusHeight * .5f) / titleHeight.coerceAtLeast(1f)).coerceIn(0f, 1f)

/** A local divider belongs behind the standing title; the status gradient lives at the app shell. */
@Composable
private fun RootTabHeadingMask(
    title: String, state: ScrollableState, top: Dp, motion: RootHeaderMotion,
    backdrop: LayerBackdrop, ground: Color,
    returnMask: Boolean, returnPresence: androidx.compose.runtime.State<Float>,
    returnHeight: Dp, pullVisible: Boolean,
    pullHeight: () -> Dp, pullProgress: androidx.compose.runtime.State<Float>,
    gradientPull: Boolean = false,
    dividerOwnsStatusBar: Boolean = true,
    drawTitle: Boolean = true,
) {
    val landscape = isPhoneLandscapeLayout()
    when {
        landscape && (returnMask || (pullVisible && !gradientPull)) -> {
            val height = top + PhoneLandscapeHomeToolbarTop + TopChromeControlHeight
            val density = androidx.compose.ui.platform.LocalDensity.current
            FrostedTopMask(backdrop, height, ground, Modifier.graphicsLayer {
                with(motion) {
                    val y = titleY(state, top)
                    alpha = (if (returnMask) returnPresence.value else pullProgress.value) * opacity(y, top)
                }
            }, dividerInsetPx = { with(density) { with(motion) {
                height.toPx() - offset(titleY(state, top), top) - TopChromeControlHeight.toPx()
            } }.coerceAtLeast(0f) }, dividerOwnsStatusBar = false,
                touchOpacity = { with(density) { with(motion) {
                    (if (returnMask) returnPresence.value else pullProgress.value) * opacity(titleY(state, top), top)
                } } })
        }
        returnMask -> FrostedTopMask(backdrop, returnHeight, ground,
            Modifier.graphicsLayer { alpha = returnPresence.value }, blendBelowStatusBar = top,
            dividerOpacity = { if (dividerOwnsStatusBar) 1f else 0f }, dividerOwnsStatusBar = dividerOwnsStatusBar,
            touchOpacity = { returnPresence.value })
        pullVisible -> FrostedTopMask(
            backdrop, pullHeight(), ground, Modifier.graphicsLayer { alpha = pullProgress.value },
            fadesAtBottom = gradientPull, fadeHeight = statusBarMaskFadeDistance(top), blendBelowStatusBar = top,
            touchOpacity = { pullProgress.value },
        )
        else -> Unit
    }
    if (drawTitle && (returnMask || pullVisible)) RootTabTitleLayer(title, state, top, motion)
}

@Composable
private fun TabletRootTitleLayer(title: String, state: ScrollableState, top: Dp) {
    // The actual status inset and list slot, never the precomputed closed-tab
    // heading animation, determine the title's resting position. It shares the
    // toolbar row at status + 8dp and scrolls away with the real content slot.
    val titleHeight = 44.dp
    val realTop = starsNavigationStatusInset()
    val titleVisibility = LocalTabletRootTitleVisibility.current
    Box(Modifier.fillMaxWidth().height(titleHeight).graphicsLayer {
        val naturalTop = rootTabTitleSlotY(state, top).toFloat() - top.toPx() + realTop.toPx() + 8.dp.toPx()
        translationY = naturalTop
        alpha = ((naturalTop + titleHeight.toPx() - realTop.toPx()) / titleHeight.toPx()).coerceIn(0f, 1f) * titleVisibility()
    }.padding(phoneLandscapePageSides(24.dp).contentPadding(0.dp)), contentAlignment = Alignment.CenterStart) {
        Text(title, Modifier.semantics { heading() }, color = GlasmioTheme.colors.content,
            fontSize = 30.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
@Composable
private fun RootTabTitleLayer(title: String, state: ScrollableState, top: Dp, motion: RootHeaderMotion,
    blurOnTravel: Boolean = true) {
    val landscape = isPhoneLandscapeLayout()
    val travel = Modifier.graphicsLayer {
        with(motion) {
            val y = titleY(state, top)
            translationY = offset(y, top)
            alpha = opacity(y, top)
            val radius = if (blurOnTravel) blur(y, top) else 0f
            renderEffect = if (radius > .5f && alpha > 0f) BlurEffect(radius, radius, TileMode.Decal) else null
        }
    }
    if (landscape) PhoneLandscapePageTitle(title, 0.dp, leading = title == stringResource(R.string.tab_search), modifier = travel)
    else Box(Modifier.fillMaxWidth().then(travel).padding(phoneLandscapePageSides(24.dp).contentPadding(0.dp))) {
        RootTabTitle(title)
    }
}

@Composable
private fun RootTabTitle(title: String) {
    Box(Modifier.fillMaxWidth().height(44.dp), contentAlignment = Alignment.CenterStart) {
        Text(title, Modifier.semantics { heading() },
            style = GlasmioTheme.typography.headlineLarge.copy(fontSize = 32.sp, fontWeight = FontWeight.SemiBold))
    }
}

@Composable
internal fun HubTitle(title: String, modifier: Modifier = Modifier) {
    Text(title, modifier.semantics { heading() }, color = GlasmioTheme.colors.content,
        fontSize = 32.sp, fontWeight = FontWeight.Bold, lineHeight = 39.sp)
}

@Composable
private fun HubHeading(
    title: String, onClick: (() -> Unit)?, compact: Boolean = false, modifier: Modifier = Modifier,
    margin: PaddingValues = PaddingValues(horizontal = HubMargin),
) {
    Row(
        modifier.fillMaxWidth().padding(margin)
            .then(if (onClick == null) Modifier else Modifier.clickable(onClick = onClick))
            .padding(top = if (compact) 17.dp else 25.dp, bottom = if (compact) 8.dp else 11.dp).semantics { heading() },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, fontSize = if (compact) 18.sp else 20.sp, fontWeight = FontWeight.SemiBold, color = GlasmioTheme.colors.content)
        if (onClick != null) {
            Spacer(Modifier.width(6.dp))
            EntryChevron()
        }
    }
}

@Composable
private fun HubArtwork(
    song: DeviceSong?, tone: Color, shape: RoundedCornerShape, modifier: Modifier,
    pixels: Int, symbol: String, coloredOverlay: Boolean = false, shadeBottom: Boolean = false,
    artworkShadow: Dp = 0.dp, catalogPending: Boolean = false,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val context = LocalContext.current
    // A media track is never a source of portrait artwork.
    val coverSong = song.takeIf { symbol != ArtistIconName }
    val coverUri = remember(coverSong?.id, coverSong?.albumId, coverSong?.artworkStamp) {
        coverSong?.let(::songArtworkUri)
    }
    val loader = rememberListArtwork(context, coverUri, pixels, allowSmallerPreview = pixels < 600, fadeMissing = true)
    val load by loader
    val gridSong = coverSong.takeIf { coverUri != null && pixels >= 256 && !coloredOverlay }
    var gridTarget by remember(gridSong?.id) { mutableIntStateOf(0) }
    val original by rememberGridAlbumArtwork(context, gridSong, gridTarget)
    val bitmap = preferGridArtwork(original, load.bitmap, gridTarget)
    val image = remember(bitmap) { bitmap?.asImageBitmap() }
    Box(if (gridSong == null) modifier else modifier.onSizeChanged {
        gridTarget = gridArtworkDecodeSize(minOf(it.width, it.height))
    }) {
        if (!(catalogPending && song == null) && (load != ArtworkLoad.Loading || bitmap != null)) {
            // A cover is one painted unit: never show a shadow or white caption ahead of its image.
            Box(Modifier.matchParentSize().then(if (original == null) loader.fade else Modifier)
                .shadow(artworkShadow, shape, clip = false).clip(shape)) {
                if (image != null) {
                    Image(image, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
                    if (coloredOverlay) Box(Modifier.matchParentSize().background(tone.copy(alpha = .58f)))
                } else {
                    Box(Modifier.matchParentSize().background(Brush.linearGradient(listOf(tone, Color(0xFF151B39)))))
                    val fallback = Modifier.align(Alignment.CenterEnd).padding(end = 24.dp)
                    val tint = Color.White.copy(alpha = .32f)
                    if (symbol == ArtistIconName) ArtistPlaceholder(fallback.size(77.dp))
                    else SfIcon(symbol, null, size = 63.dp, tint = tint, modifier = fallback)
                }
                if (shadeBottom) Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                    .28f to Color.Transparent, 1f to Color.Black.copy(alpha = .83f),
                )))
                content()
            }
        }
        Box(Modifier.matchParentSize().clip(shape).listArtworkOutline(shape))
    }
}

@Composable
private fun HubCoverCaption(title: String, subtitle: String, compact: Boolean = false) {
    MixedMusicText(title, Modifier.padding(top = if (compact) 5.dp else 6.dp), color = GlasmioTheme.colors.content, fontSize = if (compact) 13.sp else 14.sp,
        fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    if (subtitle.isNotBlank()) MixedMusicText(subtitle, color = GlasmioTheme.colors.secondaryContent, fontSize = if (compact) 12.sp else 13.sp,
        maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun HubPermission(onPermission: () -> Unit) {
    Column(Modifier.padding(pagePlaceholderPadding(HubMargin)).padding(vertical = 12.dp)) {
        Text(stringResource(R.string.audio_permission_required), color = GlasmioTheme.colors.secondaryContent)
        StarsAudioAccessButton(onPermission)
    }
}

@Composable
private fun HubEmpty(text: Int) {
    Text(stringResource(text), Modifier.padding(pagePlaceholderPadding(HubMargin)).padding(vertical = 12.dp),
        color = GlasmioTheme.colors.secondaryContent)
}

private fun LazyListScope.hubTracks(
    title: Int, tracks: List<DeviceSong>, emptyText: Int? = null,
    onMore: (() -> Unit)? = null, compact: Boolean = false, recentState: LazyListState? = null,
    margin: PaddingValues = PaddingValues(horizontal = HubMargin),
    onPlay: (DeviceSong) -> Unit,
) {
    if (tracks.isEmpty() && emptyText == null) return
    item("tracks-heading-" + title) { HubHeading(stringResource(title), onMore, compact, animateTrackItem(), margin) }
    if (tracks.isEmpty()) {
        item("tracks-empty-" + title) { HubEmpty(checkNotNull(emptyText)) }
        return
    }
    item("tracks-shelf-" + title) {
        HubTrackShelf(tracks, compact, animateTrackItem(), recentState, margin, onPlay)
    }
}

@Composable
internal fun HubTrackShelf(
    tracks: List<DeviceSong>, compact: Boolean, modifier: Modifier = Modifier,
    recentState: LazyListState? = null, margin: PaddingValues = PaddingValues(horizontal = HubMargin), onPlay: (DeviceSong) -> Unit,
) {
    BoxWithConstraints(modifier) {
        val width = phoneLandscapeShelfArtwork()
            ?: if (compact) (maxWidth * .34f).coerceIn(96.dp, 154.dp) else (maxWidth * .41f).coerceIn(118.dp, 196.dp)
        val rowState = recentState ?: rememberLazyListState()
        if (recentState != null) {
            val firstId = tracks.firstOrNull()?.id
            val previous = remember(rowState) { arrayOfNulls<Long>(1) }
            androidx.compose.runtime.SideEffect {
                val oldFirstId = previous[0]
                previous[0] = firstId
                if (oldFirstId != null && firstId != oldFirstId &&
                    rowState.firstVisibleItemIndex == 0 && rowState.firstVisibleItemScrollOffset == 0
                ) {
                    // Override LazyRow's keyed-anchor policy just for this update.
                    // A shelf already being browsed keeps its usual keyed scroll position.
                    rowState.requestScrollToItem(0)
                }
            }
        }
        StarsCardRail(state = rowState, contentPadding = margin,
            horizontalArrangement = Arrangement.spacedBy(HubCardGap)) {
            items(tracks, key = DeviceSong::id) { track ->
                Column(animateTrackItem().width(width).clickable { onPlay(track) }) {
                    HubArtwork(track, HubPalette[(track.id % HubPalette.size).toInt().coerceAtLeast(0)],
                        RoundedCornerShape(7.dp), Modifier.fillMaxWidth().aspectRatio(1f), 384, "music.note")
                    HubCoverCaption(track.title, track.artist, compact)
                }
            }
        }
    }
}

private fun LazyListScope.hubGroups(
    title: Int, groups: List<HubGroup>, onMore: () -> Unit, onOpen: (String) -> Unit, compact: Boolean = false,
    margin: PaddingValues = PaddingValues(horizontal = HubMargin),
) {
    if (groups.isEmpty()) return
    item("groups-heading-" + title) { HubHeading(stringResource(title), onMore, compact, animateTrackItem(), margin) }
    item("groups-shelf-" + title) {
        BoxWithConstraints(animateTrackItem()) {
            val width = phoneLandscapeShelfArtwork()
                ?: if (compact) (maxWidth * .34f).coerceIn(96.dp, 154.dp) else (maxWidth * .41f).coerceIn(118.dp, 196.dp)
            StarsCardRail(contentPadding = margin,
                horizontalArrangement = Arrangement.spacedBy(HubCardGap)) {
                items(groups, key = HubGroup::route) { group ->
                    val origin = rememberAlbumOrigin(group.route, 7.dp)
                    val centered = rememberCenteredCardOpen(group.route, onOpen)
                    Column(animateTrackItem().width(width).albumPreviewAction(group) {
                        if (group.route.startsWith("hubArtist:")) centered() else origin.open(onOpen)
                    }) {
                        val coverModifier = Modifier.fillMaxWidth().aspectRatio(1f)
                        if (group.route.startsWith("hubArtist:")) ArtistListCover(group.route, coverModifier)
                        else origin.Artwork(group.cover, coverModifier, 384)
                        HubCoverCaption(group.title, group.subtitle, compact)
                    }
                }
            }
        }
    }
}

@Composable
internal fun HubHome(
    data: HubPagesData, state: LazyListState, modifier: Modifier, top: Dp, bottom: Dp,
    hasPermission: Boolean, onPermission: () -> Unit, onOpen: (String) -> Unit,
    reducedArtists: Set<String> = emptySet(),
    reducedAlbums: Set<String> = emptySet(),
    phoneLandscape: Boolean = false,
    favorites: Set<Long> = emptySet(),
    reducedSongs: Set<Long> = emptySet(),
    stations: List<HomeStationCard> = emptyList(),
    onStation: (HomeStationCard) -> Unit = {},
    onRecommendation: (DiscoveryEntry) -> Unit,
    onArtistStation: (HomeArtistMix, String) -> Unit,
    preparedFeed: androidx.compose.runtime.State<HomeFeed?>? = null,
    recentHomeCards: List<HomeRecentCard>? = null,
    onRecentPlaylist: (HomeRecentCard.Playlist) -> Unit = {},
    recentPlaylistCoverFor: (String) -> android.net.Uri? = { null },
    recentPlaylistAlbumIdsFor: (String) -> List<Long> = { emptyList() },
) {
    val hideRootTitle = LocalTabletTopNavigation.current
    val recentState = rememberLazyListState()
    val featuredVisible by remember(state) { derivedStateOf { state.layoutInfo.visibleItemsInfo.any { it.key == "home-featured" } } }
    val feedState = if (preparedFeed != null) preparedFeed.value else produceState<HomeFeed?>(null, data.catalog, data.recent, data.saved, reducedArtists, reducedAlbums, favorites, reducedSongs, data.browsePlays) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            buildHomeFeed(data.catalog, data.recent, data.saved, reducedArtists, reducedAlbums, favorites, reducedSongs, plays = data.browsePlays)
        }
    }.value
    BoxWithConstraints(modifier) {
        val direction = androidx.compose.ui.platform.LocalLayoutDirection.current
        val safe = WindowInsets.safeDrawing.asPaddingValues()
        val landscape = if (phoneLandscape) PhoneLandscapeHomeLayout(
            maxWidth, safe.calculateStartPadding(direction), safe.calculateEndPadding(direction),
        ) else null
        val shelfMargin = phoneLandscapePageSides(HubMargin).contentPadding(0.dp)
        val gap = if (phoneLandscape) LandscapeAlbumCardGap else HubCardGap
        val featuredGap = landscape?.gap ?: HubCardGap
        LazyColumn(Modifier.fillMaxSize(), state, contentPadding = PaddingValues(top = top, bottom = bottom)) {
            item(RootTabTitleSlot) { Spacer(LocalTabletRootTitleSlotMarker.current.height(if (hideRootTitle) 1.dp else rootTabTitleSpace(phoneLandscape))) }
            if (!hasPermission) {
                item { HubPermission(onPermission) }
                return@LazyColumn
            }
            if (data.catalog.songs.isEmpty()) {
                item("home-empty") { Box(animateTrackItem()) { HubEmpty(R.string.hub_home_empty) } }
                return@LazyColumn
            }
            val feed = feedState ?: return@LazyColumn
            if (feed.featured.isNotEmpty()) {
                item("home-featured-heading") {
                    Box(animateTrackItem()) { HomeShelfHeading(stringResource(R.string.home_featured_for_you), shelfMargin, phoneLandscape, first = true) }
                }
                item("home-featured") {
                    Box(animateTrackItem()) { HomeFeaturedRail(feed, landscape, shelfMargin, featuredGap, featuredVisible, onRecommendation = onRecommendation, onArtistStation = onArtistStation) }
                }
            }
            homeRecentRail((recentHomeCards ?: feed.recent.map { HomeRecentCard.Album(it) }).take(12),
                shelfMargin, gap, phoneLandscape, recentState, onOpen, { onOpen(HubShelf.Recent.route) }, onArtistStation,
                onRecentPlaylist, recentPlaylistCoverFor, recentPlaylistAlbumIdsFor, featuredAbove = feed.featured.isNotEmpty())
            feed.genres.firstOrNull()?.let { homeAlbumRail(it, shelfMargin, gap, phoneLandscape, onOpen) }
            if (stations.isNotEmpty()) item("home-radio") { Box(animateTrackItem()) { HomeRadioShelf(stations, shelfMargin, gap, phoneLandscape, onStation) } }
            feed.decades.firstOrNull()?.let { homeAlbumRail(it, shelfMargin, gap, phoneLandscape, onOpen) }
            if (feed.latest.isNotEmpty()) {
                homeAlbumRail(HomeAlbumRail("released", feed.latest), shelfMargin, gap, phoneLandscape, onOpen,
                    titleRes = R.string.home_latest_release, onMore = { onOpen(HubShelf.Released.route) })
            } else {
                homeAlbumRail(HomeAlbumRail("added", feed.recentlyAdded), shelfMargin, gap, phoneLandscape, onOpen,
                    titleRes = R.string.hub_home_albums, onMore = { onOpen(HubShelf.Albums.route) })
            }
            val remainingGenres = feed.genres.drop(1)
            val remainingDecades = feed.decades.drop(1)
            repeat(maxOf(remainingGenres.size, remainingDecades.size, feed.relatedArtists.size, feed.similarAlbums.size)) { index ->
                feed.relatedArtists.getOrNull(index)?.let { homeAlbumRail(it, shelfMargin, gap, phoneLandscape, onOpen) }
                remainingGenres.getOrNull(index)?.let { homeAlbumRail(it, shelfMargin, gap, phoneLandscape, onOpen) }
                feed.similarAlbums.getOrNull(index)?.let { homeAlbumRail(it, shelfMargin, gap, phoneLandscape, onOpen) }
                remainingDecades.getOrNull(index)?.let { homeAlbumRail(it, shelfMargin, gap, phoneLandscape, onOpen) }
            }
            item("home-bottom-space") { Spacer(Modifier.height(22.dp)) }
        }
    }
}

@Composable
internal fun HubBrowse(
    data: HubPagesData, discovery: BrowseDiscovery, state: LazyListState, updateRailState: LazyListState, chartRailState: LazyListState, modifier: Modifier, top: Dp, bottom: Dp,
    hasPermission: Boolean, onPermission: () -> Unit, onOpen: (String) -> Unit,
    onPlay: (DeviceSong, List<DeviceSong>) -> Unit, catalogPending: Boolean,
    preparedFeed: androidx.compose.runtime.State<BrowseFeed?>? = null,
    row: @Composable (DeviceSong, List<DeviceSong>, Boolean) -> Unit,
) {
    val landscape = isPhoneLandscapeLayout()
    val hideRootTitle = LocalTabletTopNavigation.current
    val shelfMargin = phoneLandscapePageSides(HubMargin).contentPadding(0.dp)
    val feed = if (preparedFeed != null) preparedFeed.value else produceState<BrowseFeed?>(null, data.catalog, data.recent, data.browsePlays, data.chartStats, data.chartNow) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { data.browse }
    }.value
    LazyColumn(modifier, state, contentPadding = PaddingValues(top = top, bottom = bottom)) {
        item(RootTabTitleSlot) { Spacer(LocalTabletRootTitleSlotMarker.current.height(if (hideRootTitle) 1.dp else rootTabTitleSpace(landscape))) }
        if (!hasPermission) {
            item { HubPermission(onPermission) }
            return@LazyColumn
        }
        if (catalogPending) return@LazyColumn
        if (data.catalog.songs.isEmpty()) {
            item("browse-empty") { Box(animateTrackItem()) { HubEmpty(R.string.no_songs_found) } }
            return@LazyColumn
        }
        val ready = feed ?: return@LazyColumn
        if (discovery.latest.isNotEmpty()) item("browse-featured") {
            Box(animateTrackItem()) { BrowseUpdateRail(discovery.latest, updateRailState, shelfMargin, HubCardGap, landscape, onOpen) }
        }
        browseAlbumRail("browse-frequent", R.string.browse_frequent_albums, ready.frequentAlbums,
            shelfMargin, HubCardGap, landscape, { onOpen(HubShelf.FrequentAlbums.route) }, onOpen)
        if (ready.freshSongs.isNotEmpty()) {
            item("browse-songs-heading") {
                Box(animateTrackItem()) {
                    HomeShelfHeading(stringResource(R.string.browse_added_songs), shelfMargin, landscape,
                        onOpen = { onOpen(HubShelf.Latest.route) })
                }
            }
            item("browse-songs") { Box(animateTrackItem()) { BrowseSongShelf(ready.freshSongs, shelfMargin, HubCardGap, landscape, row) } }
        }
        browseAlbumRail("browse-releases", R.string.home_latest_release, ready.releases, shelfMargin, HubCardGap,
            landscape, { onOpen(HubShelf.Released.route) }, onOpen)
        browseAlbumRail("browse-added", R.string.browse_added_albums, ready.addedAlbums, shelfMargin, HubCardGap,
            landscape, { onOpen(HubShelf.AddedAlbums.route) }, onOpen)
        if (ready.charts.isNotEmpty()) {
            item("browse-charts-heading") { Box(animateTrackItem()) { HomeShelfHeading(stringResource(R.string.browse_local_charts), shelfMargin, landscape) } }
            item("browse-charts") { Box(animateTrackItem()) { BrowseSpotlights(ready, shelfMargin, HubCardGap, landscape, chartRailState, onOpen) } }
        }
        item("browse-bottom-space") { Spacer(Modifier.height(22.dp)) }
    }
}
/** The resting search capsule is the ordinary raised control, not active glass.
 * Keep its light recipe and share the dark theme's calibrated control surface. */
internal fun idleHubSearchFill(contentColor: Color, elevatedBackground: Color, isDark: Boolean): Color =
    if (isDark) elevatedBackground else contentColor.copy(alpha = .064f)

/** A non-refracting dark substitute should match the calibrated glass face. */
internal fun flatHubSearchFill(panel: Color, isDark: Boolean): Color =
    if (isDark) Color(0xFF1F1F1F) else panel
internal fun hubSearchGlassReveal(progress: Float): Float = ((progress - .20f) / .64f).coerceIn(0f, 1f)
// The inline scope rail samples the landing page even while the search field is
// resting and no scrolling chrome is visible. Both wide layouts need that source.
internal fun searchLandingNeedsBackdrop(usesBackdrop: Boolean, inlineScope: Boolean, otherConsumers: Boolean): Boolean =
    usesBackdrop && (inlineScope || otherConsumers)

private const val SearchFieldSlot = "search-field-slot"

@Composable
internal fun HubSearch(
    data: HubPagesData, state: LazyListState, modifier: Modifier, top: Dp, bottom: Dp,
    hasPermission: Boolean, onPermission: () -> Unit, onActivate: () -> Unit, onOpen: (String) -> Unit,
    inLibrary: Boolean = false,
    onScope: (Boolean) -> Unit = {},
    hideSearchBar: Boolean = false,
    backdrop: LayerBackdrop,
    motion: SearchLandingMotion,
    headingMotion: RootHeaderMotion,
    pull: () -> Float,
    preparedGenreArt: PreparedSearchGenreArt? = null,
) {
    val landscape = isPhoneLandscapeLayout()
    val inlineScope = landscape || isTabletContentLayout()
    val tablet = LocalTabletTopNavigation.current
    val actualStatusTop = starsNavigationStatusInset()
    val dockedTablet = tablet && isTabletLandscapeLayout() && phoneLandscapeFullViewportWidth() >= 840.dp
    val dockedTitle = dockedTablet && LocalTabletShowsRootTitle.current
    val hideRootTitle = !searchLandingHasScrollingTitle(tablet, dockedTitle)
    // Interpolate list padding, title reservation and field inset from the
    // shared sidebar morph. The visibility flag is for drawing the title only.
    // A floating portrait drawer does not reflow the page it covers.
    val sidebarProgress = LocalTabletRootTitleVisibility.current
    val readTabletGeometry = remember(top, actualStatusTop, sidebarProgress, dockedTablet) {
        if (dockedTablet) { { tabletSearchLandingGeometry(top, actualStatusTop, sidebarProgress()) } } else null
    }
    val tabletGeometry = readTabletGeometry?.invoke()
    val landingTop = tabletGeometry?.pageTop ?: top
    if (tablet && !dockedTablet) TabletRootSlotAnchor(state, !hideRootTitle, landingTop)
    val searchSides = phoneLandscapeSideInsets()
    val searchContentPadding = phoneLandscapePageSides(HubMargin).contentPadding(0.dp)
    val titleSpace = tabletGeometry?.titleSpace ?: if (hideRootTitle) 0.dp else if (landscape) SearchLandingLandscapeTitleSpace else SearchLandingTitleSpace
    val fieldInset = tabletGeometry?.fieldInset ?: if (hideRootTitle) SearchLandingPinnedInset else if (landscape) SearchLandingLandscapeFieldInset else SearchLandingFieldInset
    val fieldHeight = if (landscape) SearchLandscapeFieldHeight else SearchLandingFieldHeight
    // The foreground field and its optional inline scope remain separate siblings.
    // Only the landing cards fade, up to the field's actual window-space upper edge.
    val fieldTopInWindow = remember(state) { mutableFloatStateOf(Float.NaN) }
    val readLandingFadeBottom = remember(fieldTopInWindow) { { fieldTopInWindow.floatValue } }
    val columns = if (isTabletContentLayout()) tabletFullViewportAlbumColumns() else if (landscape) 4 else 2
    val cardGap = if (landscape) 13.dp else HubCardGap
    val tiles = remember(data.catalog.searchGenreSlots, columns) { data.catalog.searchGenreSlots.chunked(columns) }
    val touchPull = remember(state) { mutableFloatStateOf(0f) }
    val pagePull = { touchPull.floatValue.takeUnless { it == 0f } ?: pull() }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val edgeThreshold = with(density) { 10.dp.toPx() }
    val readTitleTravel = remember(state, headingMotion, density, landingTop, actualStatusTop, tablet, hideRootTitle, landscape, dockedTablet) {
        {
            with(density) {
                if (dockedTablet) {
                    val scrollPx = tabletSearchTitleScrollPx(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset,
                        state.layoutInfo.visibleItemsInfo.firstOrNull { it.key == RootTabTitleSlot }?.offset)
                    (scrollPx / 52.dp.toPx()).coerceIn(0f, 1f)
                } else if (hideRootTitle) 1f
                else if (tablet) {
                    val rest = (actualStatusTop + 8.dp).toPx()
                    val visibleTitleTop = rootTabTitleSlotY(state, landingTop).toFloat() - landingTop.toPx() + rest
                    searchLandingTitleTravel(rest, visibleTitleTop, 44.dp.toPx(), actualStatusTop.toPx())
                } else {
                    val rest = (landingTop + if (landscape) PhoneLandscapeHomeToolbarTop else TopChromeControlOffset).toPx()
                    val visibleTitleTop = with(headingMotion) { offset(titleY(state, landingTop), landingTop) }
                    searchLandingTitleTravel(rest, visibleTitleTop, TopChromeControlHeight.toPx(), landingTop.toPx())
                }
            }
        }
    }
    SideEffect { motion.followTitle(readTitleTravel, landingTop, hideRootTitle, readTabletGeometry) }
    val wantsDock by remember(state, landingTop, density, titleSpace, hideRootTitle) {
        derivedStateOf { if (hideRootTitle) state.canScrollBackward else with(density) { searchLandingShouldDock(state, landingTop, titleSpace) } }
    }
    // Only the local pointer owns the gesture. The parent scroll accumulator may retain
    // a bottom-edge delta when native overscroll swallows the end of a fling.
    val edgePullDirection by remember(touchPull, edgeThreshold) {
        derivedStateOf { searchLandingPullDirection(touchPull.floatValue, edgeThreshold) }
    }
    val scrolled by remember(state) { derivedStateOf { state.canScrollBackward } }
    LaunchedEffect(motion, wantsDock) {
        motion.dock.animateTo(if (wantsDock) 1f else 0f,
            spring(dampingRatio = .92f, stiffness = 500f, visibilityThreshold = .001f))
    }
    val rebound = remember(state) { SearchReboundTracker() }
    // The native overscroll can move actual cards while the LazyColumn's
    // scroll offset and the local pull stay at zero. Observe rendered rows,
    // not spacer slots or just the gesture accumulator.
    var renderedFieldOverlap by remember(state) { mutableStateOf(false) }
    var renderedTitleOverlap by remember(state) { mutableStateOf(false) }
    var renderedTitleApproach by remember(state) { mutableStateOf(false) }
    val readPagePull by rememberUpdatedState(pagePull)
    val excludedFieldRows = remember { setOf<Any>(RootTabTitleSlot, SearchFieldSlot) }
    val fieldHeightPx = with(density) { fieldHeight.roundToPx() }
    val titleHeightPx = with(density) { TopChromeControlHeight.roundToPx() }
    val statusBottomPx = with(density) { landingTop.roundToPx() }
    val titleGuardPx = with(density) { 12.dp.roundToPx() }
    LaunchedEffect(state, rebound, motion, headingMotion, density, landingTop, landscape, fieldHeightPx, tiles) {
        snapshotFlow { Triple(readPagePull(), state.isScrollInProgress, rebound.nativeSpringMoving()) }.collectLatest {
            var still = 0
            var first = 0L
            var elapsed = 0L
            do {
                withFrameNanos { frame ->
                    if (first == 0L) first = frame
                    elapsed = frame - first
                    val fieldTop = motion.top(density, landingTop, landscape, hideRootTitle)
                    renderedFieldOverlap = rebound.hasRenderedRowBehindField(
                        state, fieldTop, fieldTop + fieldHeightPx, excludedFieldRows)
                    // Native edge springs may render a card far above its logical
                    // LazyColumn offset, including on an otherwise short page.
                    val titleTop = with(density) {
                        if (tablet) rootTabTitleSlotY(state, landingTop) - landingTop.roundToPx() + (actualStatusTop + 8.dp).roundToPx()
                        else with(headingMotion) { offset(titleY(state, landingTop), landingTop).toInt() }
                    }
                    fun behindTitle(anticipation: Int): Boolean =
                        searchLandingTitleBand(titleTop, titleHeightPx, statusBottomPx, fieldTop, anticipation)
                            ?.let { rebound.hasRenderedRowBehindField(state, it.first, it.last + 1, excludedFieldRows) } == true
                    renderedTitleOverlap = !hideRootTitle && behindTitle(0)
                    renderedTitleApproach = !hideRootTitle && behindTitle(titleGuardPx)
                    still = nextSearchReboundStillFrames(still, rebound.isMoving(state) || state.isScrollInProgress)
                }
            } while (state.isScrollInProgress || !searchLandingReboundFinished(still, elapsed))
        }
    }
    var reboundingDirection by remember(state) { mutableIntStateOf(0) }
    LaunchedEffect(rebound, edgePullDirection) {
        if (edgePullDirection != 0) reboundingDirection = edgePullDirection
        else if (reboundingDirection != 0) {
            rebound.awaitSettled(state)
            reboundingDirection = 0
        }
    }
    val pullDirection = if (edgePullDirection != 0) edgePullDirection else reboundingDirection
    val upwardInMotion = pullDirection < 0 || (renderedFieldOverlap && state.isShortTab())
    val upwardMask = animateFloatAsState(if (upwardInMotion) 1f else 0f,
        tween(if (upwardInMotion) 70 else 145), label = "Search upward glass")
    val showUpwardMask by remember(state, upwardMask) { derivedStateOf { state.isShortTab() && upwardMask.value > .001f } }
    val wantsFloatingGlass = upwardInMotion || scrolled || renderedFieldOverlap
    LaunchedEffect(motion, wantsFloatingGlass, hideSearchBar) {
        // Retain the material during the focus handoff; the active field continues from it.
        if (!hideSearchBar) motion.edgeGlass.animateTo(if (wantsFloatingGlass) 1f else 0f,
            tween(if (wantsFloatingGlass) 70 else 145))
    }
    val sampleGlass by remember(motion) { derivedStateOf { motion.material() > .001f } }
    val returnMaskWanted by remember(state, landingTop, headingMotion, density, hideRootTitle) {
        derivedStateOf { !hideRootTitle && (renderedTitleApproach || with(density) { returnedTitleCoversContent(state, landingTop, headingMotion) }) }
    }
    val animatedReturnPresence = rememberTopMaskPresence(returnMaskWanted)
    // If the moving artwork actually reaches the title before the animation
    // can finish, it must already be behind the frost, not over the title.
    val returnPresence = remember(animatedReturnPresence) {
        derivedStateOf { if (renderedTitleOverlap) 1f else animatedReturnPresence.value }
    }
    val returnMask by remember(returnPresence) { derivedStateOf { returnPresence.value > .002f } }
    // Preserve the short-page gradient material during its upward rebound.
    // Protect an overlapping title with that same mask, not a second divider.
    val shortPullMask = state.isShortTab() && (showUpwardMask || upwardInMotion || renderedTitleApproach)
    val protectedPullPresence = remember(upwardMask, animatedReturnPresence) {
        derivedStateOf { if (renderedTitleOverlap) 1f else maxOf(upwardMask.value, animatedReturnPresence.value) }
    }
    val ground = starsPageBackground()
    val usesBackdrop = GlasmioTheme.appearance.usesBackdrop
    val capture = searchLandingNeedsBackdrop(usesBackdrop, inlineScope,
        sampleGlass || returnMaskWanted || returnMask || hideSearchBar || upwardInMotion || showUpwardMask)

    Box(modifier.clipToBounds().observeRootEdgePull(state, touchPull)) {
        Box(rebound.bodyModifier(Modifier.matchParentSize()).conditionalLayerBackdrop(backdrop,
            captureEnabled = capture, reuseContent = true,
            // The docked sidebar needs the same live raw page beneath its entire
            // height. Reuse this body capture, never the field/scope/frost above it.
            maxCaptureHeight = if (dockedTitle) Dp.Unspecified
                else landingTop + titleSpace + fieldInset + fieldHeight + 48.dp)
            .trackBackdropPosition(backdrop).background(ground)) {
        StarsScrollableBody(fadeBottomInWindow = if (hideSearchBar) null else readLandingFadeBottom) {
        val pageFactory = LocalOverscrollFactory.current
        val trackedFactory = remember(pageFactory, rebound) { pageFactory?.let(rebound::track) }
        CompositionLocalProvider(LocalOverscrollFactory provides trackedFactory) {
        LazyColumn(
            Modifier.fillMaxSize(),
            state, contentPadding = PaddingValues(top = landingTop, bottom = bottom),
        ) {
            item(RootTabTitleSlot) { Spacer(rebound.itemModifier(RootTabTitleSlot).height(tabletGeometry?.titleSpace ?: if (hideRootTitle) 1.dp else titleSpace)) }
            item(SearchFieldSlot) { Spacer(rebound.itemModifier(SearchFieldSlot).height(fieldInset + fieldHeight + (if (landscape) 4.dp else 11.dp))) }
            if (landscape && tiles.isNotEmpty()) item("genre-heading") {
                HubHeading(stringResource(R.string.hub_browse_genres), null, compact = true,
                    modifier = animateTrackItem().then(rebound.itemModifier("genre-heading")), margin = searchContentPadding)
            }
            if (hasPermission && tiles.isEmpty()) item("genre-empty") { Box(animateTrackItem().then(rebound.itemModifier("genre-empty"))) { HubEmpty(R.string.hub_no_genres) } }
            tiles.forEach { pair ->
                val key = "genres:" + pair.first().route
                item(key) {
                    Row(animateTrackItem().then(rebound.itemModifier(key)).fillMaxWidth().padding(searchContentPadding).padding(bottom = cardGap),
                        horizontalArrangement = Arrangement.spacedBy(cardGap)) {
                        val entryCovers = preparedGenreArt?.covers.orEmpty()
                        // The entry batch is already decoded. Beyond its bounded
                        // window, publish an entire row's covers at once, never
                        // hide a card or fade its title while a decoder is busy.
                        val covers = if (pair.all { it.albumId <= 0L || it.albumId in entryCovers }) entryCovers else {
                            val context = LocalContext.current.applicationContext
                            key(pair, entryCovers) {
                                produceState(entryCovers) {
                                    value = prepareSearchGenreCovers(context, pair, entryCovers)
                                }.value
                            }
                        }
                        val presented = rememberPreviouslyPresentedRowKeys(pair.map { it.route })
                        pair.forEach { genre -> key(genre.route) {
                            val shape = RoundedCornerShape(13.dp)
                            val tone = Color(genre.toneArgb)
                            val bitmap = covers[genre.albumId]
                            val image = remember(bitmap) { bitmap?.asImageBitmap() }
                            Box(Modifier.weight(1f).animateRowInsertion(genre.route !in presented).aspectRatio(1.78f).clip(shape).background(tone)
                                .clickable { onOpen(genre.route) }) {
                                if (image != null) {
                                    // Same image and two source-over overlays, without measuring
                                    // two extra full-card children for every visible genre.
                                    Image(image, null, Modifier.matchParentSize().drawWithCache {
                                        val shade = Brush.verticalGradient(
                                            .28f to Color.Transparent, 1f to Color.Black.copy(alpha = .83f),
                                        )
                                        val tint = tone.copy(alpha = .58f)
                                        onDrawWithContent {
                                            drawContent()
                                            drawRect(tint)
                                            drawRect(shade)
                                        }
                                    }, contentScale = ContentScale.Crop)
                                }
                                Text(genre.title, Modifier.align(Alignment.BottomStart).padding(if (landscape) 8.dp else 11.dp),
                                    color = if (image == null && tone.luminance() > .42f) Color.Black else Color.White,
                                    fontWeight = FontWeight.SemiBold, fontSize = if (landscape) 14.sp else 16.sp,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        } }
                        repeat(columns - pair.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
            if (!hasPermission) item("search-permission") {
                Box(rebound.itemModifier("search-permission").padding(searchSides.contentPadding(0.dp))) { HubPermission(onPermission) }
            }
        }
        }
        }
        }

        // Use the common layering; only the measured search field defines its protected edge.
        if (!tablet) RootTabHeadingMask(stringResource(R.string.tab_search), state, landingTop, headingMotion,
            backdrop, ground, returnMask = returnMask && !shortPullMask, returnPresence = returnPresence,
            returnHeight = if (returnMask) with(density) { minOf(landingTop + TopChromeMaskBottom, motion.top(this, landingTop, landscape, hideRootTitle).toDp()) }
                else landingTop + TopChromeMaskBottom,
            pullVisible = shortPullMask, pullHeight = { with(density) { motion.top(this, landingTop, landscape, hideRootTitle).toDp() } },
            pullProgress = protectedPullPresence, gradientPull = true, dividerOwnsStatusBar = !hideSearchBar, drawTitle = false)
        if (tablet && !hideSearchBar && (returnMask || shortPullMask)) {
            val frostHeight = with(density) {
                motion.top(this, landingTop, landscape, hideRootTitle).toDp()
            }
            // Same search protection as phone: show only on real row overlap or
            // upward short-page rebound; field remains a separate sharp sibling.
            FrostedTopMask(backdrop, frostHeight, ground,
                modifier = Modifier.graphicsLayer {
                    alpha = if (shortPullMask) protectedPullPresence.value else returnPresence.value
                }, fadesAtBottom = shortPullMask, fadeHeight = statusBarMaskFadeDistance(actualStatusTop),
                dividerOwnsStatusBar = false,
                touchOpacity = { if (shortPullMask) protectedPullPresence.value else returnPresence.value })
        }
        // Always a single sharp foreground title. Never capture it into the
        // artwork backdrop sampled by the glass or reparent it when a mask toggles.
        if (tablet) { if (LocalTabletShowsRootTitle.current) TabletRootTitleLayer(stringResource(R.string.tab_search), state, landingTop) }
        else RootTabTitleLayer(stringResource(R.string.tab_search), state, landingTop, headingMotion, blurOnTravel = false)

        if (!hideSearchBar) {
            Box(Modifier.fillMaxWidth()
                .offset { IntOffset(0, motion.top(this, landingTop, landscape, hideRootTitle)) }
                .onGloballyPositioned { fieldTopInWindow.floatValue = it.positionInWindow().y }
                .padding(searchContentPadding).height(fieldHeight)) {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(if (inlineScope) 19.dp else 0.dp)) {
                SharedIdleSearchField(
                    hint = stringResource(if (inLibrary) R.string.hub_search_your_library else R.string.hub_search_all_hint),
                    onActivate = onActivate, modifier = Modifier.weight(.69f).fillMaxHeight(),
                    backdrop = backdrop, glassProgress = { hubSearchGlassReveal(motion.material()) }, sampleGlass = sampleGlass,
                )
                if (inlineScope) SearchScopeRail(inLibrary, onScope, backdrop, fieldHeight,
                    modifier = Modifier.weight(.31f))
                }
            }
            GlasmioVerticalScrollBar(
                state = state,
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = searchSides.end),
                trackPadding = PaddingValues(top = landingTop, bottom = bottom),
                contentEdgePullPx = pagePull(),
            )
        }
    }
}

@Composable
internal fun HubCollection(
    route: String, data: HubPagesData, state: LazyListState, modifier: Modifier, top: Dp, bottom: Dp,
    hasPermission: Boolean, onPermission: () -> Unit, onOpen: (String) -> Unit,
    showEmptyMessage: Boolean = true,
    ground: Color = starsPageBackground(),
    row: @Composable (DeviceSong, List<DeviceSong>) -> Unit,
    rankedRow: (@Composable (DeviceSong, List<DeviceSong>, Int) -> Unit)? = null,
    recentHomeCards: List<HomeRecentCard>? = null,
    onRecentPlaylist: (HomeRecentCard.Playlist) -> Unit = {},
    recentPlaylistCoverFor: (String) -> android.net.Uri? = { null },
    recentPlaylistAlbumIdsFor: (String) -> List<Long> = { emptyList() },
    onRecentStation: (HomeArtistMix, String) -> Unit = { _, _ -> },
) {
    val shelf = HubShelf.byRoute[route]
    val group = data.catalog.groups[route]
    val genre = data.catalog.genresByRoute[route]
    val groups = when (shelf) {
        HubShelf.Artists -> data.catalog.artists
        HubShelf.ExploreArtists -> data.browse.artists
        HubShelf.Albums -> data.catalog.albums
        HubShelf.Released -> remember(data.catalog) { releasedHomeAlbums(data.catalog.albums) }
        HubShelf.FrequentAlbums -> data.browse.frequentAlbums
        HubShelf.AddedAlbums -> data.browse.addedAlbums
        else -> null
    }
    val tracks = genre?.tracks ?: group?.tracks ?: shelf?.let(data::tracks).orEmpty()
    val chart = if (shelf in browseChartShelves)
        data.browse.charts.firstOrNull { it.shelf == shelf } else null
    val title = genre?.title ?: group?.title ?: stringResource(shelf?.label ?: R.string.hub_media_library)
        val portraitTitle = !isPhoneLandscapeLayout()
    val sides = phoneLandscapePageSides(HubMargin)
    CollectionScrollChrome(title, state, top, modifier, ground = ground) { titleProgress ->
    StarsScrollableBody {
    LazyColumn(Modifier.fillMaxSize(), state, contentPadding = PaddingValues(top = libraryCollectionBodyTop(top), bottom = bottom)) {
        if (portraitTitle) item(LibraryBigTitleSlot) {
            if (isTabletContentLayout()) {
                if (LocalTabletCollectionTitleInToolbar.current || LocalTabletCollectionTitleInTab.current) Spacer(Modifier.height(1.dp))
                else LibraryCollectionHeading(title, Modifier.libraryLargeTitleMotion { titleProgress.value }
                    .padding(sides.contentPadding(0.dp)).padding(bottom = 12.dp))
            } else HubTitle(title, Modifier.libraryLargeTitleMotion { titleProgress.value }
                .padding(horizontal = HubMargin).padding(bottom = 12.dp))
        }
        when {
            !hasPermission -> item { HubPermission(onPermission) }
            shelf == HubShelf.Recent && recentHomeCards != null -> {
                if (recentHomeCards.isEmpty() && showEmptyMessage) item("empty-recent") { Box(animateTrackItem()) { HubEmpty(R.string.hub_no_recent) } }
                items(recentHomeCards, key = HomeRecentCard::key) { card ->
                    RecentHomeListRow(card, animateTrackItem().padding(sides.contentPadding(0.dp)), onOpen, onRecentStation,
                        onRecentPlaylist, recentPlaylistCoverFor, recentPlaylistAlbumIdsFor)
                }
            }
            groups != null -> {
                if (groups.isEmpty() && showEmptyMessage) item("empty-groups") { Box(animateTrackItem()) { HubEmpty(R.string.hub_empty_collection) } }
                items(groups, key = HubGroup::route) { entry ->
                    if (shelf == HubShelf.Artists || shelf == HubShelf.ExploreArtists) {
                        LibraryArtistRow(entry, animateTrackItem()) { onOpen(entry.route) }
                    } else {
                        val origin = rememberAlbumOrigin(entry.route)
                        Row(animateTrackItem().fillMaxWidth().padding(sides.contentPadding(0.dp)).albumPreviewAction(entry) { origin.open(onOpen) }.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            origin.Artwork(entry.cover, Modifier.size(45.dp), 144)
                            Column(Modifier.weight(1f).padding(horizontal = 11.dp)) { HubCoverCaption(entry.title, entry.subtitle) }
                            EntryChevron()
                        }
                    }
                }
            }
            tracks.isEmpty() -> if (showEmptyMessage) item("empty-tracks") {
                Box(animateTrackItem()) {
                    HubEmpty(when (shelf) {
                        HubShelf.Recent -> R.string.hub_no_recent
                        HubShelf.Saved -> R.string.library_empty_songs
                        else -> R.string.no_songs_found
                    })
                }
            }
            else -> itemsIndexed(tracks, key = { _, track -> track.id }) { index, track ->
                Box(animateTrackItem()) {
                    if (chart != null && rankedRow != null) rankedRow(track, tracks, index + 1) else row(track, tracks)
                }
            }
        }
    }
    }
    }
}

@Composable
internal fun LibraryArtists(
    groups: List<HubGroup>,
    state: LazyListState,
    top: Dp,
    bottom: Dp,
    modifier: Modifier = Modifier,
    titleProgress: () -> Float = { 0f },
    title: String = stringResource(R.string.library_albums),
    search: LibraryListSearchState? = null,
    onOpen: (String) -> Unit,
) {
    val landscape = isPhoneLandscapeLayout()
    val sides = phoneLandscapePageSides(HubMargin)
    LazyColumn(modifier, state, contentPadding = PaddingValues(top = libraryCollectionBodyTop(top), bottom = bottom)) {
        if (!landscape) item(key = LibraryBigTitleSlot) {
            LibraryListHeading(stringResource(R.string.library_artists), search, titleProgress)
        }
        if (search != null) item(LibrarySearchSlot) { LibrarySearchHeader(search) }
        if (groups.isEmpty() && search?.query?.isNotBlank() == true) item("library-search-empty") {
            Box(animateTrackItem()) { LibraryListNoResults() }
        }
        itemsIndexed(groups, key = { _, artist -> artist.route }) { index, artist ->
            val top = if (index == 0 && !landscape) 6.dp * (1f - (search?.fraction ?: 0f)) else 0.dp
            LibraryArtistRow(artist, animateTrackItem().padding(top = top)) { onOpen(artist.route) }
        }
    }
}

/** A single outlined circle surrounds both real portraits and placeholders.
 * The border is outside the image reveal, so neither a fade nor a background can cover it. */
@Composable
internal fun ArtistAvatarFrame(
    photo: android.graphics.Bitmap?, modifier: Modifier = Modifier,
    loading: Boolean = false, reveal: Modifier = Modifier,
) {
    Box(modifier.clip(CircleShape).listArtworkOutline(CircleShape)) {
        if (photo != null) Image(remember(photo) { photo.asImageBitmap() }, contentDescription = null,
            modifier = Modifier.matchParentSize().then(reveal), contentScale = ContentScale.Crop)
        else if (!loading) ArtistPlaceholder(Modifier.matchParentSize())
    }
}

@Composable
internal fun ArtistListCover(route: String, modifier: Modifier = Modifier) {
    val cover = LocalArtistCoverSource.current(route)
    val loader = rememberListArtwork(LocalContext.current, cover, 256)
    val artwork by loader
    ArtistAvatarFrame(artwork.bitmap, modifier, artwork == ArtworkLoad.Loading, loader.fade)
}

@Composable
private fun LibraryArtistRow(artist: HubGroup, modifier: Modifier, onClick: () -> Unit) {
    val landscape = isPhoneLandscapeLayout()
    val sides = phoneLandscapePageSides(HubMargin)
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().heightIn(min = if (landscape) 48.dp else 66.dp).clickable(onClick = onClick)
            .padding(sides.contentPadding(0.dp)).padding(vertical = if (landscape) 4.dp else 8.dp), verticalAlignment = Alignment.CenterVertically) {
            ArtistListCover(artist.route, Modifier.size(if (landscape) 38.dp else 49.dp))
            MixedMusicText(artist.title, Modifier.weight(1f).padding(horizontal = 11.dp),
                color = GlasmioTheme.colors.content, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            EntryChevron()
        }
        Spacer(Modifier.fillMaxWidth().padding(start = sides.start + (if (landscape) 49.dp else 60.dp), end = sides.end).height(1.dp)
            .background(GlasmioTheme.colors.separator))
    }
}

@Composable
internal fun LibraryAlbums(
    groups: List<HubGroup>,
    state: LazyGridState,
    top: Dp,
    bottom: Dp,
    modifier: Modifier = Modifier,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    titleProgress: () -> Float = { 0f },
    title: String = stringResource(R.string.library_albums),
    search: LibraryListSearchState? = null,
    onOpen: (String) -> Unit,
) {
    val landscape = isPhoneLandscapeLayout()
    val tiles = phoneLandscapeAlbumTiles()
    val sides = phoneLandscapePageSides(HubMargin)
    LazyVerticalGrid(
        columns = GridCells.Fixed(tiles?.columns ?: 2),
        modifier = modifier,
        state = state,
        contentPadding = PaddingValues(start = sides.start, end = sides.end, top = libraryCollectionBodyTop(top), bottom = bottom),
        horizontalArrangement = Arrangement.spacedBy(HubCardGap),
    ) {
        if (!landscape) item(key = LibraryBigTitleSlot, span = { GridItemSpan(maxLineSpan) }) {
            LibraryListHeading(title, search, titleProgress, withinGridPadding = true)
        }
        if (search != null) item(LibrarySearchSlot, span = { GridItemSpan(maxLineSpan) }) { LibrarySearchHeader(search, withinGridPadding = true) }
        if (groups.isEmpty() && search?.query?.isNotBlank() == true) item("library-search-empty", span = { GridItemSpan(maxLineSpan) }) {
            Box(animateTrackItem()) { LibraryListNoResults(withinGridPadding = true) }
        }
        if (groups.isNotEmpty()) item(key = "album-playback", span = { GridItemSpan(maxLineSpan) }) {
            LibraryCollectionPlaybackButtons(onPlay, onShuffle, search, animateTrackItem(), withinGridPadding = true)
        }
        items(groups, key = HubGroup::route) { album ->
            val origin = rememberAlbumOrigin(album.route, 7.dp)
            Column(animateTrackItem().fillMaxWidth().padding(bottom = 16.dp).albumPreviewAction(album) { origin.open(onOpen) }) {
                origin.Artwork(album.cover, Modifier.fillMaxWidth().aspectRatio(1f), LibraryGridArtworkSize)
                HubCoverCaption(album.title, album.subtitle)
            }
        }
    }
}

@Composable
internal fun LibraryAlbumList(
    groups: List<HubGroup>,
    state: LazyListState,
    top: Dp,
    bottom: Dp,
    modifier: Modifier = Modifier,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    titleProgress: () -> Float = { 0f },
    title: String = stringResource(R.string.library_albums),
    search: LibraryListSearchState? = null,
    onOpen: (String) -> Unit,
) {
    val landscape = isPhoneLandscapeLayout()
    val sides = phoneLandscapePageSides(HubMargin)
    LazyColumn(modifier, state, contentPadding = PaddingValues(top = libraryCollectionBodyTop(top), bottom = bottom)) {
        if (!landscape) item(key = LibraryBigTitleSlot) {
            LibraryListHeading(title, search, titleProgress)
        }
        if (search != null) item(LibrarySearchSlot) { LibrarySearchHeader(search) }
        if (groups.isEmpty() && search?.query?.isNotBlank() == true) item("library-search-empty") {
            Box(animateTrackItem()) { LibraryListNoResults() }
        }
        if (groups.isNotEmpty()) item(key = "album-playback") {
            LibraryCollectionPlaybackButtons(onPlay, onShuffle, search, animateTrackItem())
        }
        items(groups, key = HubGroup::route) { album ->
            val origin = rememberAlbumOrigin(album.route)
            Column(animateTrackItem().fillMaxWidth()) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = if (landscape) 48.dp else 66.dp).albumPreviewAction(album) { origin.open(onOpen) }
                        .padding(sides.contentPadding(0.dp)).padding(vertical = if (landscape) 4.dp else 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    origin.Artwork(album.cover, Modifier.size(if (landscape) 38.dp else 49.dp), 144)
                    Column(Modifier.weight(1f).padding(horizontal = 11.dp)) {
                        MixedMusicText(album.title, color = GlasmioTheme.colors.content, fontSize = 16.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (album.subtitle.isNotBlank()) {
                            MixedMusicText(album.subtitle, color = GlasmioTheme.colors.secondaryContent, fontSize = 13.sp,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    EntryChevron()
                }
                Spacer(Modifier.fillMaxWidth().padding(start = sides.start + (if (landscape) 49.dp else 60.dp), end = sides.end).height(1.dp)
                    .background(GlasmioTheme.colors.separator))
            }
        }
    }
}

@Composable
internal fun HubSearchGroupRow(hit: HubSearchHit.Group, modifier: Modifier = Modifier, onClick: (String) -> Unit) {
    val group = hit.entry
    val landscape = isPhoneLandscapeLayout()
    val coverSize = if (landscape) 37.dp else 49.dp
    val origin = rememberAlbumOrigin(group.route, SearchResultCoverRadius)
    val shape = RoundedCornerShape(SearchResultCoverRadius)
    val kind = stringResource(if (hit.isArtist) R.string.hub_result_artist else R.string.hub_result_album)
    val caption = if (group.subtitle.isBlank()) kind
        else stringResource(R.string.hub_result_kind_and_artist, kind, group.subtitle)
    Column(modifier) {
        Box(Modifier.fillMaxWidth().padding(start = 77.dp, end = HubMargin).height(1.dp)
            .background(GlasmioTheme.colors.separator))
        Row(Modifier.fillMaxWidth().albumPreviewAction(group) { origin.open(onClick) }.heightIn(min = if (landscape) 47.dp else 66.dp)
            .padding(horizontal = HubMargin, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (hit.isArtist) ArtistListCover(group.route, Modifier.size(coverSize))
            else origin.Artwork(group.cover, Modifier.size(coverSize), 144)
            Column(Modifier.weight(1f).padding(horizontal = 11.dp)) {
                MixedMusicText(group.title, color = GlasmioTheme.colors.content, fontSize = 15.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(caption, color = GlasmioTheme.colors.secondaryContent, fontSize = 13.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            EntryChevron()
        }

    }
}

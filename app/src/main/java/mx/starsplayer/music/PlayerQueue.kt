package mx.starsplayer.music

import android.view.HapticFeedbackConstants
import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import com.kyant.capsule.ContinuousCapsule
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import io.github.neoruaa.glasmio.ui.GlasmioMixedText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow

import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.glass.render.Backdrop
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.text.style.TextAlign
import io.github.neoruaa.glasmio.ui.GlasmioAlertDialog
import io.github.neoruaa.glasmio.glass.render.backdrops.layerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCombinedBackdrop
import io.github.neoruaa.glasmio.glass.trackBackdropPosition
import io.github.neoruaa.glasmio.scaffold.GlasmioOverscrollHost
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import mx.starsplayer.music.scrollbar.GlasmioVerticalScrollBar
import kotlin.math.abs
import kotlin.math.roundToInt

private fun queueSongRowHeight(tabletPane: Boolean) = if (tabletPane) 56.dp else 46.dp
private fun queueSongArtworkSize(tabletPane: Boolean) = if (tabletPane) 48.dp else 40.dp
private fun queueSongArtworkGap(tabletPane: Boolean) = if (tabletPane) 12.dp else 10.dp
private fun queueHeadingFontSize(tabletPane: Boolean) = if (tabletPane) 17.sp else 14.sp
private fun queueSubtitleFontSize(tabletPane: Boolean) = if (tabletPane) 13.sp else 11.sp
private val queueFadeHeight = 36.dp

internal fun queueSongHasDivider(tabletWide: Boolean, tabletPortrait: Boolean, index: Int, lastIndex: Int, followingGroup: Boolean = false): Boolean =
    (tabletWide || tabletPortrait) && (index < lastIndex || followingGroup)

@Composable
private fun Modifier.playerPanelBottomFade(fadeHeight: Dp = queueFadeHeight): Modifier {
    val fadePx = with(LocalDensity.current) { fadeHeight.toPx() }
    val mask = remember(fadePx) {
        ShaderBrush(LinearGradientShader(Offset.Zero, Offset(0f, fadePx), listOf(Color.Black, Color.Transparent)))
    }
    return graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val fade = fadePx.coerceAtMost(size.height)
            if (fade > 0f) {
                // The mask itself does not get taller with the queue: move the
                // same strip with the bottom edge instead of rebuilding it.
                val brush = if (fade == fadePx) mask
                    else Brush.verticalGradient(listOf(Color.Black, Color.Transparent), 0f, fade)
                translate(top = size.height - fade) {
                    drawRect(brush, size = Size(size.width, fade), blendMode = BlendMode.DstIn)
                }
            }
        }
}
private val historyHeaderHeight = 42.dp
private val historyGap = 17.dp
private val modesGap = 12.dp
private val modeHeight = 32.dp
internal fun queueModeControlAnchor(modesOffset: Int?): Int = (modesOffset ?: 0).coerceAtLeast(0)

internal fun boundedPlayerScrollbarHeight(viewportHeight: Int, buttonTop: Int): Int =
    minOf(viewportHeight, buttonTop).coerceAtLeast(0)

// The final sticky section needs enough scroll range to reach the viewport top,
// even when its actual rows are shorter than the available viewport.
internal fun queueStickyTailPadding(base: Int, viewport: Int, sectionHeight: Int): Int =
    maxOf(base, viewport - sectionHeight)
private val modeFill = Color.White.copy(alpha = 0.085f)
private const val QueueRowDepartureMillis = 185
private const val QueueRowFillMillis = 260
internal const val QueueRowExitMillis = QueueRowDepartureMillis + QueueRowFillMillis

/** Keep the old slot through the fade, then close the gap before clearing the row. */
internal fun queueRowsWithDepartures(
    previous: List<DeviceSong>,
    live: List<DeviceSong>,
    currentIds: Set<Long> = live.mapTo(hashSetOf(), DeviceSong::id),
): List<DeviceSong> {
    if (previous.all { it.id in currentIds }) return live
    val departures = mutableMapOf<Long?, ArrayList<DeviceSong>>()
    var nextSurvivor: Long? = null
    for (song in previous.asReversed()) {
        if (song.id in currentIds) nextSurvivor = song.id
        else departures.getOrPut(nextSurvivor, ::ArrayList).add(song)
    }
    return buildList {
        for (song in live) {
            departures[song.id]?.let { addAll(it.asReversed()) }
            add(song)
        }
        departures[null]?.let { addAll(it.asReversed()) }
    }
}

internal val PlaybackQueue.nowIndex get() = if (history.isEmpty()) 0 else history.size + 1
internal val queueCoverSize = 60.dp
internal val PhoneLandscapeQueueHeaderHeight = 44.dp
internal val PlayerPanelSideInset = 28.dp

private val coverCorner = 8.dp
private val secondary = Color.White.copy(alpha = 0.56f)
internal val PlayerPanelShortcutFace = 34.dp

@Composable
internal fun QueueToggle(queue: PlaybackQueue, open: Boolean, idle: Boolean, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val controlScale = LocalTabletPortraitPlayerMetrics.current?.scale ?: 1f
    Box(modifier, contentAlignment = Alignment.Center) {
        PlayerPanelToggle(open, idle, false, enabled, "list.bullet", stringResource(R.string.show_playback_queue), Modifier.matchParentSize(), onClick)
        val badge = queue.modeBadge(open)
        if (badge != null) {
            val symbol = when (badge) {
                QueueModeBadge.RepeatAll -> "repeat"
                QueueModeBadge.RepeatOne -> "repeat.1"
                QueueModeBadge.Shuffle -> PlaybackShuffleSymbol
                QueueModeBadge.Autoplay -> "infinity"
            }
            val label = when (badge) {
                QueueModeBadge.RepeatAll -> R.string.queue_repeat
                QueueModeBadge.RepeatOne -> R.string.queue_repeat_one
                QueueModeBadge.Shuffle -> R.string.queue_shuffle
                QueueModeBadge.Autoplay -> R.string.queue_autoplay
            }
            Box(Modifier.offset(x = 17.dp * controlScale, y = (-16).dp * controlScale).size(18.dp * controlScale)
                .background(Color.White.copy(alpha = .10f), CircleShape), contentAlignment = Alignment.Center) {
                AmllPlaybackIcon(symbol, contentDescription = stringResource(label), tint = Color.White,
                    size = (if (badge == QueueModeBadge.Autoplay) 12.dp else 11.dp) * controlScale, weight = FontWeight.Bold)
            }
        }
    }
}

@Composable
internal fun PlayerPanelToggle(
    open: Boolean, idle: Boolean, unavailable: Boolean, enabled: Boolean, symbol: String,
    description: String, modifier: Modifier, onClick: () -> Unit,
) {
    val portraitMetrics = LocalTabletPortraitPlayerMetrics.current
    Box(modifier.semantics { selected = open }.clickable(
        enabled = enabled, interactionSource = null,
        indication = null, onClick = onClick,
    ), contentAlignment = Alignment.Center) {
        val fill = if (idle) Color.White.copy(alpha = 0.62f) else secondary
        Box(Modifier.size(portraitMetrics?.toolFace ?: if (idle) 32.dp else PlayerPanelShortcutFace)
            .graphicsLayer { if (open) compositingStrategy = CompositingStrategy.Offscreen }
            .background(if (open) fill else Color.Transparent, CircleShape),
            contentAlignment = Alignment.Center) {
            AmllPlaybackIcon(symbol, contentDescription = description,
                // Punch the selected symbol through its disc to reveal the exact
                // player background beneath it, including an animating album gradient.
                modifier = if (open) Modifier.symbolCutout() else Modifier,
                tint = when {
                    open -> Color.White
                    unavailable -> Color.White.copy(alpha = 0.12f)
                    idle -> fill
                    else -> Color.White.copy(alpha = 0.5f)
                },
                size = portraitMetrics?.toolIcon ?: if (idle) 20.dp else 22.dp, weight = FontWeight.SemiBold)
        }
    }
}

// Clear the scrolled rows underneath a pinned header in the list's own offscreen layer.
// The player gradient remains visible through the header, including the mode buttons.
private fun Modifier.queueHeader() = drawWithContent {
    drawRect(Color.Transparent, blendMode = BlendMode.Clear)
    drawContent()
}

// Glasmio bounces the entire LazyColumn after sticky headers have been placed.
// Clamp the header in viewport coordinates so only the songs slide past its top edge.
private fun Modifier.pinModes(gestures: QueueGestureState, list: LazyListState, key: String) = layout { measurable, constraints ->
    val header = measurable.measure(constraints)
    layout(header.width, header.height) {
        val viewport = gestures.viewport
        val origin = coordinates
        val top = if (viewport != null && viewport.isAttached && origin != null) {
            viewport.localPositionOf(origin, Offset.Zero).y
        } else 0f
        // Preserve the deliberate displacement caused by the next sticky header.
        val intended = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }?.offset ?: 0
        header.place(0, (minOf(0, intended) - top).roundToInt().coerceAtLeast(0))
    }
}

// Scroll distances are positive toward upcoming songs. The bottom stop is just
// below the list fade, or the start of history when there are fewer rows.
internal fun queueSnapDistance(top: Int, height: Int, viewport: Int, historyHeight: Int): Int {
    if (top >= viewport || top <= -height) return 0
    val target = when {
        top < 0 -> if (-top * 2 < height) 0 else -height
        historyHeight < viewport -> if (top * 2 < historyHeight) 0 else historyHeight
        top * 2 + height < viewport -> 0
        else -> viewport
    }
    return top - target
}

// A pinned header reports offset zero even when its natural position is far above the viewport.
internal fun distanceToNow(
    rowsPastNow: Int, offset: Int, nowHeight: Int, modesHeight: Int, rowHeight: Int,
): Int = when {
    rowsPastNow <= 0 -> offset
    rowsPastNow == 1 -> nowHeight + offset
    else -> nowHeight + modesHeight + (rowsPastNow - 2) * rowHeight + offset
}

@Composable
private fun rememberQueueFling(list: LazyListState, queue: PlaybackQueue, tabletPane: Boolean): FlingBehavior {
    val historySize = queue.history.size
    val nowIndex = queue.nowIndex
    val modesIndex = nowIndex + 1
    val normal = ScrollableDefaults.flingBehavior()
    val rowPixels = with(LocalDensity.current) { queueSongRowHeight(tabletPane).roundToPx() }
    val nowPixels = with(LocalDensity.current) {
        if (tabletPane) 1.dp.roundToPx()
        else queueCoverSize.roundToPx() + modesGap.roundToPx()
    }
    val historyHeight = with(LocalDensity.current) {
        if (historySize == 0) 0 else historyHeaderHeight.roundToPx() +
            historySize * rowPixels + historyGap.roundToPx()
    }
    return remember(list, normal, historyHeight, nowIndex, rowPixels, nowPixels) {
        object : FlingBehavior {
            override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
                // A fast fling out of history must not skip the current row. Once
                // at the top, the next swipe can scroll freely into upcoming tracks.
                val fromHistory = initialVelocity > 0f && list.firstVisibleItemIndex < nowIndex
                val fromUpcoming = initialVelocity < 0f && (list.firstVisibleItemIndex >= modesIndex ||
                    (list.firstVisibleItemIndex == nowIndex && list.firstVisibleItemScrollOffset > 0))
                var springDistance: Int? = null
                val scroll = this
                val bounded = if (!fromHistory && !fromUpcoming) scroll else object : ScrollScope {
                    override fun scrollBy(pixels: Float): Float {
                        val layout = list.layoutInfo
                        val distance = if (fromUpcoming) {
                            val modes = layout.visibleItemsInfo.firstOrNull { it.key == "modes" }
                            -distanceToNow(list.firstVisibleItemIndex - nowIndex,
                                list.firstVisibleItemScrollOffset, nowPixels, modes?.size ?: 0, rowPixels)
                        } else {
                            layout.visibleItemsInfo.firstOrNull { it.key == "now" }?.offset
                                ?: layout.viewportEndOffset
                        }
                        // Let inertia reach the modes, then reveal the cover with a slower spring.
                        val handoff = if (fromUpcoming) nowPixels else rowPixels
                        if (abs(distance) <= handoff + abs(pixels)) {
                            springDistance = distance
                            return 0f
                        }
                        return scroll.scrollBy(pixels)
                    }
                }
                val remaining = with(normal) { bounded.performFling(initialVelocity) }
                if (fromHistory && list.firstVisibleItemIndex == nowIndex) return 0f
                val layout = list.layoutInfo
                val now = layout.visibleItemsInfo.firstOrNull { it.key == "now" }
                val distance = springDistance ?: when {
                    now != null -> queueSnapDistance(now.offset, now.size, layout.viewportEndOffset, historyHeight)
                    list.firstVisibleItemIndex == modesIndex && list.firstVisibleItemScrollOffset <= rowPixels / 2 ->
                        list.firstVisibleItemScrollOffset
                    else -> return remaining
                }
                if (distance == 0) return if (springDistance != null) 0f else remaining
                val reveal = fromUpcoming && springDistance != null
                val spec = if (reveal) spring<Float>(dampingRatio = 1f, stiffness = 92f, visibilityThreshold = 0.5f)
                    else spring<Float>(dampingRatio = 0.84f, stiffness = 265f, visibilityThreshold = 0.5f)
                var consumed = 0f
                animate(0f, distance.toFloat(), animationSpec = spec) { position, _ ->
                    consumed += scrollBy(position - consumed)
                }
                return 0f
            }
        }
    }
}

// Keep the transition outside the lazy items so it cannot replay when a row is recycled.
@Composable
private fun rememberHistoryInsertion(list: LazyListState, history: List<DeviceSong>): Modifier {
    var previous by remember(list) { mutableStateOf(history) }
    val insertion = remember(list, history) {
        val appended = history.size > previous.size ||
            (history.size == previous.size && history.lastOrNull()?.id != previous.lastOrNull()?.id)
        val showingHistory = previous.isNotEmpty() && list.firstVisibleItemIndex <= previous.size
        if (appended && showingHistory) Animatable(0f) else null
    }
    SideEffect { previous = history }
    if (insertion == null) return Modifier
    LaunchedEffect(insertion) {
        insertion.animateTo(1f, spring(dampingRatio = 0.92f, stiffness = 225f, visibilityThreshold = 0.001f))
    }
    return Modifier.clipToBounds().layout { measurable, constraints ->
        val row = measurable.measure(constraints)
        val progress = insertion.value.coerceIn(0f, 1f)
        val height = (row.height * progress).roundToInt()
        layout(row.width, height) {
            row.placeWithLayer(0, (height - row.height) / 3) { alpha = progress }
        }
    }
}

@Composable
internal fun QueueNowPlayingHeader(
    song: DeviceSong, artwork: Bitmap?, showArtwork: Boolean, enabled: Boolean,
    onShowCover: () -> Unit, modifier: Modifier = Modifier,
    trackQueue: PlaybackQueue? = null, onTrackSwipe: ((PlaybackQueue) -> Boolean)? = null,
    phoneLandscape: Boolean = false,
    titleAppearance: Modifier = Modifier,
    artistMenu: PlayerArtistMenuSpec? = null,
    sideInset: Dp = PlayerPanelSideInset,
    actions: @Composable RowScope.() -> Unit,
) {
    val headerHeight = if (phoneLandscape) PhoneLandscapeQueueHeaderHeight else queueCoverSize
    val headerSize = if (phoneLandscape) Modifier.heightIn(min = headerHeight) else Modifier.height(headerHeight)
    Row(Modifier.fillMaxWidth().then(headerSize).then(modifier).padding(horizontal = sideInset),
        verticalAlignment = Alignment.CenterVertically) {
        val swipe = remember { TrackSwipeInteraction() }
        val gesture = if (trackQueue != null && onTrackSwipe != null) {
            Modifier.trackSwipeGesture(swipe, trackQueue, enabled, onTrackSwipe)
        } else Modifier
        Row(Modifier.weight(1f).then(headerSize).then(gesture),
            verticalAlignment = Alignment.CenterVertically) {
            val shape = RoundedCornerShape(coverCorner)
            if (!phoneLandscape) Box(Modifier.size(queueCoverSize)
                .then(if (showArtwork) Modifier.dropShadow(shape) {
                    radius = 9.dp.toPx()
                    spread = (-5).dp.toPx()
                    offset = Offset(0f, 6.dp.toPx())
                    color = Color.Black
                    alpha = 0.11f
                } else Modifier)
                .clip(shape).clickable(enabled = enabled, onClick = onShowCover)) {
                if (showArtwork) ArtworkImage(artwork, stringResource(R.string.queue_cover), Modifier.fillMaxSize())
            }
            SwipeTrackMetadata(song, trackQueue, enabled, onTrackSwipe,
                leadingInset = if (phoneLandscape && trackQueue != null) 0.dp else 10.dp,
                modifier = Modifier.weight(1f).padding(end = 10.dp).then(titleAppearance),
                nowPlaying = true, marqueeAtRest = showArtwork || phoneLandscape, panelHeader = !phoneLandscape || trackQueue == null,
                interaction = swipe, listenOnText = false, artistMenu = artistMenu)
        }
        actions()
    }
}

@Composable
internal fun PlayerQueue(
    modifier: Modifier,
    queue: PlaybackQueue,
    list: LazyListState,
    artwork: Bitmap?,
    showArtwork: Boolean,
    showHeader: Boolean,
    headerAppearance: Modifier,
    titleAppearance: Modifier = Modifier,
    sheetDrag: PlayerSheetDrag,
    allowGestures: Boolean,
    fluidBackdrop: Backdrop,
    restingHeight: Dp,
    playerBackdrop: Backdrop,
    enabled: Boolean,
    onShuffle: () -> Unit,
    smartMixEnabled: Boolean = false,
    transitionStyle: SongTransitionStyle = SongTransitionStyle.Automatic,
    onSmartMixToggle: () -> Unit = {},
    onChange: (PlaybackQueue) -> Unit,
    onClearHistory: () -> Unit,
    onAddSongs: () -> Unit = {},
    onPick: (DeviceSong) -> Unit,
    onHistoryPick: (DeviceSong) -> Unit,
    onMove: (Long, Long) -> Unit,
    onRemove: (Long) -> Unit,
    onDragging: (Boolean) -> Unit,
    onShowCover: () -> Unit,
    onContextMenu: ((DeviceSong, ContextMenuPreview, Boolean) -> Unit)? = null,
    onTrackSwipe: ((PlaybackQueue) -> Boolean)? = null,
    phoneLandscape: Boolean = false,
    tabletPane: Boolean = false,
    portraitTransportModes: Boolean = false,
    artistMenu: PlayerArtistMenuSpec? = null,
    sideInset: Dp = PlayerPanelSideInset,
    scrollbarViewportHeight: Dp? = null,
    scrollbarEndSpace: Dp = 0.dp,
    actions: @Composable RowScope.() -> Unit,
) {
    val current = queue.current
    // Landscape and portrait tablets already own shuffle/repeat in transport.
    // Both therefore use the exact same compact trailing queue-mode header.
    val trailingModeHeader = tabletPane || portraitTransportModes
    if (current == null) {
        // No scrollable content here. A drag anywhere on the empty queue belongs to the sheet.
        BoxWithConstraints(modifier.padding(end = scrollbarEndSpace).padding(horizontal = sideInset)) {
            val gap = 7.dp
            val headerSize = if (tabletPane) 1.dp else if (phoneLandscape) PhoneLandscapeQueueHeaderHeight else queueCoverSize
            val headerHeight = headerSize + gap + modeHeight + if (tabletPane) TabletPlayerQueueHeaderLead else 0.dp
            Column {
                if (showHeader) Row(Modifier.fillMaxWidth().then(headerAppearance), verticalAlignment = Alignment.CenterVertically) {
                    if (!phoneLandscape) Box(Modifier.size(queueCoverSize).clip(RoundedCornerShape(coverCorner))
                        .clickable(enabled = enabled, onClick = onShowCover)) {
                        if (showArtwork) IdleArtwork(1f, stringResource(R.string.queue_cover))
                    }
                    Text(stringResource(R.string.player_not_playing), Modifier.padding(start = 10.dp),
                        fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
                if (!showHeader) Spacer(Modifier.height(headerSize))
                Spacer(Modifier.height(gap + if (tabletPane) TabletPlayerQueueHeaderLead else 0.dp))
                QueueModes(queue, enabled, onShuffle, onChange, smartMixEnabled, transitionStyle, onSmartMixToggle, trailingModeHeader)
            }
            // Keep the centered caption clear of the buttons on short screens.
            val shift = (headerHeight + 16.dp - maxHeight / 2).coerceAtLeast(0.dp)
            Text(stringResource(R.string.queue_no_music), Modifier.align(Alignment.Center).offset(y = shift),
                color = Color.White.copy(alpha = 0.76f), fontSize = 14.sp)
        }
        return
    }
    var confirmClear by remember(list) { mutableStateOf(false) }
    var confirmClearQueue by remember(list) { mutableStateOf(false) }
    HistoryStyleConfirmDialog(visible = confirmClearQueue, backdrop = playerBackdrop,
        prompt = stringResource(R.string.queue_clear_manual_prompt),
        neutralLabel = stringResource(android.R.string.cancel),
        destructiveLabel = stringResource(R.string.queue_clear_manual),
        onNeutral = { confirmClearQueue = false },
        onDestructive = { confirmClearQueue = false; onChange(queue.clearManualQueue()); list.requestScrollToItem(queue.nowIndex) })
    HistoryStyleConfirmDialog(
        visible = confirmClear,
        backdrop = playerBackdrop,
        prompt = stringResource(R.string.queue_clear_prompt),
        neutralLabel = stringResource(android.R.string.cancel),
        destructiveLabel = stringResource(R.string.queue_clear),
        onNeutral = { confirmClear = false },
        onDestructive = {
            if (confirmClear) {
                confirmClear = false
                onChange(queue.copy(history = emptyList()))
                onClearHistory()
                list.requestScrollToItem(0)
            }
        },
    )
    val currentIndex = queue.nowIndex
    val rowHeight = queueSongRowHeight(tabletPane)
    val artworkSize = queueSongArtworkSize(tabletPane)
    val artworkGap = queueSongArtworkGap(tabletPane)
    val historyInsertion = rememberHistoryInsertion(list, queue.history)
    val historyKeys = remember(queue.history) {
        val occurrences = mutableMapOf<Long, Int>()
        queue.history.map { song ->
            val occurrence = occurrences.getOrDefault(song.id, 0)
            occurrences[song.id] = occurrence + 1
            "history:" + song.id + ":" + occurrence
        }
    }
    val view = LocalView.current
    fun tick() { view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY) }
    var drag by remember(list, current.id) { mutableStateOf<QueueDrag?>(null) }
    val active = drag
    val preview = active?.takeUnless { it.released }
    val target = preview?.target ?: -1
    val presentation = remember(queue.order, queue.index, queue.source?.kind, queue.autoplay, queue.repeat, queue.autoplayUpcoming) {
        queue.presentation()
    }
    val upcoming = remember(presentation) { presentation.songs }
    val normalCount = presentation.normalRows.size
    val autoIds = remember(presentation.autoplayRows) { presentation.autoplayRows.mapTo(hashSetOf(), DeviceSong::id) }
    val continuing = queue.isAutoplayContinuing
    val manualCount = queue.manualUpcoming.size
    val visibleManualCount = minOf(manualCount, normalCount)
    val ordered = remember(upcoming, preview?.from, target) {
        if (preview == null) upcoming else upcoming.indices.map { upcoming[previewIndex(it, preview.from, target)] }
    }
    val liveSections = remember(ordered, visibleManualCount, autoIds) {
        queueMotionSections(ordered, visibleManualCount, autoIds)
    }
    var retainedSections by remember(list) { mutableStateOf(liveSections) }
    val liveIds = remember(upcoming) { upcoming.mapTo(hashSetOf(), DeviceSong::id) }
    val visibleSections = remember(retainedSections, liveSections, active, enabled) {
        if (active != null || !enabled) liveSections
        else queueSectionsWithDepartures(retainedSections, liveSections)
    }
    val visibleUpcoming = remember(visibleSections) { visibleSections.songs }
    val hasManual = manualCount > 0 || visibleSections.manual.isNotEmpty()
    val hasAutoSection = (visibleSections.manual.isNotEmpty() || visibleSections.normal.isNotEmpty()) &&
        visibleSections.auto.isNotEmpty()
    val latestLiveIds by rememberUpdatedState(liveIds)
    val departingIds = remember(visibleUpcoming, liveIds) {
        visibleUpcoming.mapNotNullTo(linkedSetOf()) { it.id.takeUnless(liveIds::contains) }
    }
    if (retainedSections != visibleSections) SideEffect { retainedSections = visibleSections }
    LaunchedEffect(departingIds) {
        if (departingIds.isNotEmpty()) {
            delay(QueueRowExitMillis.toLong() + 60L)
            retainedSections = retainedSections.withoutDepartures(departingIds, latestLiveIds)
        }
    }
    val repeatCycleSize = queue.repeatCycleSize
    var revealedRemoval by remember(list, current.id) { mutableStateOf<Long?>(null) }
    LaunchedEffect(list.isScrollInProgress, enabled) {
        if (list.isScrollInProgress || !enabled) revealedRemoval = null
    }
    val handles = Modifier.queueHandles(list, queue, enabled && departingIds.isEmpty() && active?.released != true, sideInset - 10.dp,
        compactViewport = phoneLandscape,
        revealedRemoval = rememberUpdatedState(revealedRemoval),
        onStart = {
            revealedRemoval = null
            drag = it
            onDragging(true)
            tick()
        },
        onFinish = { held, dropped ->
            if (dropped) {
                held.released = true
                if (held.from != held.target) upcoming.getOrNull(held.target)?.let { onMove(held.song.id, it.id) }
            } else drag = null
            onDragging(false)
        },
    )
    val fadeHeight = if (tabletPane) TabletPlayerPanelBottomFade else queueFadeHeight
    val visibleBottom = with(LocalDensity.current) { (restingHeight - fadeHeight).roundToPx() }
    LaunchedEffect(active, active?.released) {
        if (active == null) return@LaunchedEffect
        if (active.released) {
            try { active.settle(list, visibleBottom, revealHistory = !phoneLandscape) } finally { if (drag === active) drag = null }
        } else active.follow(list)
    }
    // Ignore the few pixels of overshoot when the spring returns to the current row.
    val historyThreshold = with(LocalDensity.current) { 3.dp.roundToPx() }
    LaunchedEffect(list, currentIndex, current.id, historyThreshold) {
        if (currentIndex == 0) return@LaunchedEffect
        snapshotFlow {
            list.firstVisibleItemIndex < currentIndex &&
                (list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "now" }?.offset ?: Int.MAX_VALUE) > historyThreshold
        }.drop(1).collect { tick() }
    }
    DisposableEffect(Unit) { onDispose { onDragging(false) } }
    val gestures = remember(list) { QueueGestureState() }
    // The returning sheet blocks button taps, but the next pointer must reach the list on down.
    // queueGestures consumes sheet drags in Initial, before the list handles the same gesture.
    val gesturesEnabled = rememberUpdatedState(allowGestures && preview == null)
    val backdrop = rememberLayerBackdrop()
    // Capture only the transparent rows. Sample the real shared fluid field
    // underneath separately, rather than repainting its stationary fallback.
    val liftedBackdrop = rememberCombinedBackdrop(fluidBackdrop, backdrop)
    val capture = if (active == null) Modifier else Modifier.layerBackdrop(backdrop, reuseContent = true)
        .trackBackdropPosition(backdrop)
    val listLayer = Modifier.fillMaxSize().then(capture).then(if (tabletPane) Modifier else Modifier.playerPanelBottomFade())
    // One mask covers rows, pinned titles and lifted drag previews, but
    // the scrollbar is a separately clipped overlay and remains opaque.
    val viewportFade = if (tabletPane) Modifier.playerPanelBottomFade(fadeHeight) else Modifier
    BoxWithConstraints(modifier.clipToBounds()) {
        // Leave room to pin the mode buttons even with just one upcoming song.
        val repeatFooterHeight = if (repeatCycleSize > 0) 44.dp else 0.dp
        val source = queue.source.takeUnless { continuing || it?.kind == PlaybackSourceKind.LibrarySong }
        val sourceBottomLeading = with(LocalDensity.current) { 1.33.sp.toDp() }
        // Compensate for the smaller subtitle glyphs' shorter trailing line leading.
        // The common 10.dp gap stays the same after either visible line.
        val sourceExtraHeight = if (source != null || continuing) with(LocalDensity.current) { 14.sp.toDp() } + sourceBottomLeading else 0.dp
        val tabletModeHeadingHeight = if (trailingModeHeader && !hasManual && (source != null || continuing))
            maxOf(modeHeight, with(LocalDensity.current) { 40.sp.toDp() } + sourceBottomLeading) else modeHeight
        val baseBottomSpace = when {
            phoneLandscape -> fadeHeight
            visibleUpcoming.isEmpty() && repeatCycleSize == 0 -> 0.dp
            trailingModeHeader -> (maxHeight - (if (tabletPane) 7.dp + TabletPlayerQueueHeaderLead else queueCoverSize + modesGap) - tabletModeHeadingHeight - 10.dp - rowHeight * (visibleUpcoming.size + if (presentation.mergedNormalCount > 0) 1 else 0) -
                repeatFooterHeight - (if (hasAutoSection) 62.dp else 0.dp) - (if (hasManual) 96.dp else 0.dp) + fadeHeight).coerceAtLeast(fadeHeight)
            else -> (maxHeight - queueCoverSize - modesGap - rowHeight * (visibleUpcoming.size + if (presentation.mergedNormalCount > 0) 1 else 0) -
                repeatFooterHeight - sourceExtraHeight - (if (hasAutoSection) 54.dp else 0.dp) - (if (hasManual) 86.dp else 0.dp)).coerceAtLeast(fadeHeight)
        }
        val lastHeader = when {
            hasAutoSection -> "autoplay_header"
            hasManual && visibleSections.normal.isNotEmpty() -> "continued_header"
            else -> "modes"
        }
        var measuredLastHeaderPx by remember(tabletPane, trailingModeHeader, lastHeader) { mutableIntStateOf(0) }
        val bottomSpace = if (visibleUpcoming.isNotEmpty()) with(LocalDensity.current) {
            val estimate = if (lastHeader == "modes") {
                (if (tabletPane) TabletPlayerQueueHeaderLead + 6.dp else 0.dp) +
                    tabletModeHeadingHeight + 10.dp + if (trailingModeHeader) 0.dp else 14.dp + 32.sp.toDp()
            } else if (tabletPane) TabletPlayerQueueHeaderLead + 6.dp + 10.dp +
                40.sp.toDp() + sourceBottomLeading else 26.dp + 32.sp.toDp() + sourceBottomLeading
            val headerPx = measuredLastHeaderPx.takeIf { it > 0 } ?: estimate.roundToPx()
            val lastRows = when(lastHeader) {
                "autoplay_header" -> visibleSections.auto.size
                "continued_header" -> visibleSections.normal.size
                else -> visibleUpcoming.size + if (hasManual && manualCount < MaxDisplayedUpcoming) 1 else 0
            }
            val sectionPx = headerPx + rowHeight.roundToPx() * (lastRows +
                if (presentation.mergedNormalCount > 0) 1 else 0) + repeatFooterHeight.roundToPx()
            queueStickyTailPadding(baseBottomSpace.roundToPx(), maxHeight.roundToPx(), sectionPx).toDp()
        } else baseBottomSpace
        Box(Modifier.fillMaxSize().padding(end = scrollbarEndSpace).then(viewportFade)) {
        GlasmioOverscrollHost(listLayer.then(handles).queueGestures(list, sheetDrag, gestures, gesturesEnabled)) {
            LazyColumn(state = list, modifier = Modifier.fillMaxSize().nestedScroll(gestures),
                userScrollEnabled = gesturesEnabled.value,
                flingBehavior = rememberQueueFling(list, queue, tabletPane),
                contentPadding = PaddingValues(bottom = bottomSpace)) {
                if (queue.history.isNotEmpty()) {
                    stickyHeader(key = "history") {
                        Row(Modifier.fillMaxWidth().offset {
                            val now = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "now" }
                            val top = now?.offset ?: if (list.firstVisibleItemIndex >= currentIndex) 0 else Int.MAX_VALUE
                            IntOffset(0, (top - historyHeaderHeight.roundToPx()).coerceAtMost(0))
                        }.queueHeader().height(historyHeaderHeight).padding(horizontal = sideInset),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.queue_history), Modifier.weight(1f),
                                color = Color.White, fontSize = queueHeadingFontSize(tabletPane), fontWeight = FontWeight.SemiBold)
                            Text(stringResource(R.string.queue_clear), Modifier.clickable(enabled) {
                                confirmClear = true
                            }.padding(vertical = 8.dp), color = secondary, fontSize = queueHeadingFontSize(tabletPane))
                        }
                    }
                    itemsIndexed(queue.history, key = { index, _ -> historyKeys[index] }) { index, song ->
                        val newest = index == queue.history.lastIndex
                        val insertion = if (newest) historyInsertion else Modifier
                        QueueSong(song, enabled, onClick = { onHistoryPick(song) },
                            modifier = animateTrackItem(fadeIn = insertion == Modifier, move = false).then(insertion), sideInset = sideInset, tabletPane = tabletPane, onContextMenu = onContextMenu, divider = queueSongHasDivider(tabletPane, portraitTransportModes, index, queue.history.lastIndex, visibleUpcoming.isNotEmpty()))
                        if (newest) Spacer(Modifier.height(historyGap))
                    }
                }
                item(key = "now") {
                    if (showHeader) {
                        QueueNowPlayingHeader(current, artwork, showArtwork, enabled, onShowCover,
                            Modifier.onPlaced { gestures.currentRow = it }.then(headerAppearance),
                            trackQueue = queue, onTrackSwipe = onTrackSwipe, phoneLandscape = phoneLandscape,
                            titleAppearance = titleAppearance, artistMenu = artistMenu, sideInset = sideInset, actions = actions)
                    } else {
                        Spacer(Modifier.height(if (tabletPane) 1.dp else if (phoneLandscape) PhoneLandscapeQueueHeaderHeight else queueCoverSize).onPlaced { gestures.currentRow = it })
                    }
                    // Scroll the gap away with the cover, leaving the modes flush at the top.
                    Spacer(Modifier.height(if (tabletPane) 0.dp else if (phoneLandscape) 8.dp else modesGap))
                }
                stickyHeader(key = "modes") {
                    // Keep the breathing room inside the pinned header; queueHeader clears
                    // the complete measured area, including the otherwise transparent top.
                    Column(Modifier.fillMaxWidth().onSizeChanged { if (lastHeader == "modes") measuredLastHeaderPx = it.height }
                        .pinModes(gestures, list, "modes").queueHeader()
                        .padding(top = if (tabletPane) TabletPlayerQueueHeaderLead + 6.dp else 0.dp)
                        .padding(horizontal = sideInset)) {
                        if (trailingModeHeader) Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                if (hasManual) Text(stringResource(R.string.queue_manual), color = Color.White,
                                    fontSize = queueHeadingFontSize(true), lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)
                                else if (visibleUpcoming.isNotEmpty() || (source != null && queue.upcoming.isNotEmpty())) {
                                    Text(stringResource(R.string.queue_up_next), fontSize = queueHeadingFontSize(true), lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                                    if (source != null || continuing) Text(
                                        if (continuing) stringResource(R.string.queue_autoplay_active) else stringResource(R.string.queue_playback_source, source!!.displayQueueTitle()),
                                        modifier = Modifier.padding(bottom = sourceBottomLeading), fontSize = queueSubtitleFontSize(true), lineHeight = 18.sp, color = secondary,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            if (hasManual) Text(stringResource(R.string.queue_clear), Modifier.clickable(enabled) { confirmClearQueue = true }.padding(8.dp),
                                color = secondary, fontSize = queueHeadingFontSize(true))
                            // Preserve the original controls' width/height in the title row.
                            Spacer(Modifier.width(if (queue.isRadio) 76.dp else 162.dp).height(modeHeight))
                        } else {
                            QueueModes(queue, enabled, onShuffle, onChange, smartMixEnabled, transitionStyle, onSmartMixToggle, false)
                        if (hasManual) {
                            Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(stringResource(R.string.queue_manual), Modifier.weight(1f), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                Text(stringResource(R.string.queue_clear), Modifier.clickable(enabled) { confirmClearQueue = true }.padding(4.dp), color = secondary, fontSize = 14.sp)
                            }
                        } else if (visibleUpcoming.isNotEmpty() || (source != null && queue.upcoming.isNotEmpty())) {
                            Column(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                                Text(stringResource(R.string.queue_up_next),
                                    fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                                if (source != null || continuing) Text(
                                    if (continuing) stringResource(R.string.queue_autoplay_active) else stringResource(R.string.queue_playback_source, source!!.displayQueueTitle()),
                                    Modifier.padding(bottom = sourceBottomLeading),
                                    fontSize = 11.sp, lineHeight = 14.sp, color = secondary,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        }
                    }
                }
                if (visibleUpcoming.isEmpty() && repeatCycleSize == 0) item(key = "empty") {
                    val header = if (portraitTransportModes) queueCoverSize + modesGap + tabletModeHeadingHeight + 10.dp
                    else (if (tabletPane) 7.dp + TabletPlayerQueueHeaderLead else queueCoverSize + modesGap) + modeHeight + 14.dp + if (source != null) 34.dp else 0.dp
                    val space = (this@BoxWithConstraints.maxHeight - header).coerceAtLeast(48.dp)
                    Box(animateTrackItem(move = false).fillMaxWidth().height(space).padding(horizontal = sideInset),
                        contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.queue_no_music),
                            Modifier.offset(y = -minOf(header, space - 48.dp) / 2),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            color = Color.White.copy(alpha = 0.84f), fontSize = 14.sp)
                    }
                }
                fun LazyListScope.songRows(rows: List<DeviceSong>, followingGroup: Boolean = false) = itemsIndexed(rows, key = { _, song -> song.id }) { index, song ->
                    val leaving = song.id in departingIds
                    // During departure the full slot stays put; only the second phase moves other rows.
                    val placement = if (song.id == active?.song?.id) {
                        Modifier.clearAndSetSemantics { }.drawWithContent { }
                    } else {
                        animateTrackItem(move = departingIds.isEmpty())
                    }
                    Box(placement.then(if (leaving) queueRowExitMotion(song.id) else Modifier)) {
                        QueueRemovalRow(
                            modifier = Modifier,
                            enabled = !leaving && enabled && allowGestures && active == null,
                            revealed = revealedRemoval == song.id,
                            onReveal = { show ->
                                if (show) revealedRemoval = song.id
                                else if (revealedRemoval == song.id) revealedRemoval = null
                            },
                            onRemove = { if (!leaving) onRemove(song.id) },
                            sideInset = sideInset,
                        ) { motion ->
                            QueueSong(song, !leaving && enabled && active == null, onClick = {
                                if (revealedRemoval != null) revealedRemoval = null else onPick(song)
                            }, modifier = motion, handle = true, sideInset = sideInset, tabletPane = tabletPane, onContextMenu = onContextMenu, divider = queueSongHasDivider(tabletPane, portraitTransportModes, index, rows.lastIndex, followingGroup))
                        }
                    }
                }
                if (hasManual) {

                    songRows(visibleSections.manual, visibleSections.normal.isNotEmpty() || visibleSections.auto.isNotEmpty())
                    if (manualCount < MaxDisplayedUpcoming) item(key = "queue_add") {
                        Row(Modifier.fillMaxWidth().height(rowHeight).clickable(enabled) { onAddSongs() }.padding(horizontal = sideInset),
                            verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(artworkSize).clip(RoundedCornerShape(5.dp)).background(Color.White.copy(alpha = .15f)), contentAlignment = Alignment.Center) {
                                AmllPlaybackIcon("plus", contentDescription = null, size = 18.dp, tint = Color.White, weight = FontWeight.SemiBold)
                            }
                            Spacer(Modifier.width(artworkGap))
                            Text(stringResource(R.string.queue_add_songs), color = Color.White, fontSize = if (tabletPane) 16.sp else 14.sp, lineHeight = if (tabletPane) 22.sp else 18.sp)
                        }
                    }
                    val continuation = visibleSections.normal
                    if (continuation.isNotEmpty()) {
                        stickyHeader(key = "continued_header") {
                            Column(Modifier.fillMaxWidth().onSizeChanged { if (lastHeader == "continued_header") measuredLastHeaderPx = it.height }
                                .pinModes(gestures, list, "continued_header").queueHeader()
                                .padding(start = sideInset, end = sideInset, top = if (tabletPane) TabletPlayerQueueHeaderLead + 6.dp else 16.dp, bottom = 10.dp)
                                .padding(end = if (trailingModeHeader) (if (queue.isRadio) 76.dp else 162.dp) else 0.dp)) {
                                Text(stringResource(R.string.queue_up_next), color = Color.White, fontSize = queueHeadingFontSize(tabletPane), fontWeight = FontWeight.SemiBold)
                                if (source != null) Text(stringResource(R.string.queue_playback_source, source.displayQueueTitle()), color = secondary, fontSize = queueSubtitleFontSize(tabletPane), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        songRows(continuation, hasAutoSection)
                    }
                } else if (hasAutoSection) songRows(visibleSections.normal, followingGroup = true)
                if (hasAutoSection) {
                    stickyHeader(key = "autoplay_header") {
                        Column(Modifier.fillMaxWidth().onSizeChanged { if (lastHeader == "autoplay_header") measuredLastHeaderPx = it.height }
                            .pinModes(gestures, list, "autoplay_header").queueHeader()
                            .padding(start = sideInset, end = sideInset, top = if (tabletPane) TabletPlayerQueueHeaderLead + 6.dp else 16.dp, bottom = 10.dp)) {
                            Column(Modifier.fillMaxWidth().padding(end = if (trailingModeHeader) (if (queue.isRadio) 76.dp else 162.dp) else 0.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(painterResource(R.drawable.icon_queue_autoplay_header), contentDescription = null, modifier = Modifier.size(18.dp, 8.8.dp), tint = Color.White)
                                Text(stringResource(R.string.queue_autoplay), fontSize = queueHeadingFontSize(tabletPane), lineHeight = if (tabletPane) 22.sp else 18.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                            }
                            Text(stringResource(R.string.queue_autoplay_description), Modifier.padding(bottom = sourceBottomLeading),
                                fontSize = queueSubtitleFontSize(tabletPane), lineHeight = if (tabletPane) 18.sp else 14.sp, color = secondary)
                            }
                        }
                    }
                    songRows(visibleSections.auto)
                } else if (!hasManual) songRows(visibleUpcoming)
                if (presentation.mergedNormalCount > 0) item(key = "merged_upcoming") {
                    QueueMergedUpcoming(presentation.mergedNormalCount, sideInset, tabletPane)
                }
                if (repeatCycleSize > 0) item(key = "repeatCycle") {
                    Row(
                        animateTrackItem(move = false).fillMaxWidth().height(repeatFooterHeight)
                            .padding(horizontal = sideInset),
                        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AmllPlaybackIcon("repeat", contentDescription = null, size = 16.dp, tint = secondary)
                        Text(pluralStringResource(R.plurals.queue_repeating_songs, repeatCycleSize, repeatCycleSize),
                            color = secondary, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center)
                    }
                }
            }
        }
        if (trailingModeHeader) {
            // The modes stay fixed as the upcoming and autoplay titles exchange.
            val showModes by remember(list, currentIndex) { derivedStateOf {
                list.firstVisibleItemIndex >= currentIndex || list.layoutInfo.visibleItemsInfo.any { it.key == "modes" }
            } }
            if (showModes) Box(Modifier.align(Alignment.TopEnd).offset {
                val mode = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "modes" }
                val rowTop = queueModeControlAnchor(mode?.offset)
                val lead = if (tabletPane) TabletPlayerQueueHeaderLead + 6.dp else 0.dp
                IntOffset(0, rowTop + (lead + (tabletModeHeadingHeight - modeHeight) / 2).roundToPx())
            }.padding(end = sideInset)) {
                QueueModes(queue, enabled, onShuffle, onChange, smartMixEnabled, transitionStyle, onSmartMixToggle, true)
            }
        }
        if (!tabletPane) QueueScrollIndicator(list, gestures, scrollbarViewportHeight)
        if (active != null) {
            Box(Modifier.offset { IntOffset(0, active.top.roundToInt()) }.then(if (phoneLandscape) Modifier else Modifier.behindCurrentCover(list, active, sideInset))) {
                Box(Modifier.matchParentSize().graphicsLayer {
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                    alpha = active.lift
                }.liftedSong(liftedBackdrop))
                QueueSong(active.song, enabled = false, onClick = {}, handle = true, sideInset = sideInset, tabletPane = tabletPane)
            }
        }
        }
        // This sibling is outside the DstIn content mask. It still shares the
        // same bounded viewport and scroll state, including rebound and drag.
        if (tabletPane) QueueScrollIndicator(list, gestures, scrollbarViewportHeight)
    }
}

@Composable
private fun BoxScope.QueueScrollIndicator(
    list: LazyListState,
    gestures: QueueGestureState,
    scrollbarViewportHeight: Dp?,
) {
    GlasmioVerticalScrollBar(
        state = list, modifier = Modifier.align(Alignment.TopEnd).layout { measurable, constraints ->
            val height = boundedPlayerScrollbarHeight(constraints.maxHeight,
                scrollbarViewportHeight?.roundToPx() ?: constraints.maxHeight)
            val child = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
            layout(child.width, child.height) { child.placeRelative(0, 0) }
        },
        contentEdgePullPx = gestures.pixels, color = Color.White,
    )
}

// Cut the cover out of the whole lifted layer, including the artwork, glass and shadows.
private fun Modifier.behindCurrentCover(list: LazyListState, drag: QueueDrag, sideInset: Dp) = drawWithCache {
    val mask = Path()
    val cover = queueCoverSize.roundToPx().toFloat()
    val inset = sideInset.roundToPx().toFloat()
    val left = if (layoutDirection == LayoutDirection.Ltr) inset else size.width - inset - cover
    val radius = CornerRadius(coverCorner.toPx())
    onDrawWithContent {
        val now = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "now" }
        if (now == null) {
            drawContent()
        } else {
            val y = (now.offset - drag.top.roundToInt()).toFloat()
            mask.reset()
            mask.addRoundRect(RoundRect(left, y, left + cover, y + cover, radius))
            clipPath(mask, ClipOp.Difference) { this@onDrawWithContent.drawContent() }
        }
    }
}

@Composable
internal fun QueueReplacementPrompt(playback: DevicePlayback, backdrop: Backdrop) {
    HistoryStyleConfirmDialog(
        visible = playback.pendingQueueReplacement != null, backdrop = backdrop,
        prompt = stringResource(R.string.queue_replace_prompt),
        neutralLabel = stringResource(android.R.string.cancel),
        destructiveLabel = stringResource(R.string.queue_clear_manual),
        onNeutral = playback::cancelQueueReplacement,
        onDestructive = playback::confirmQueueReplacement,
        onBack = playback::cancelQueueReplacement,
    )
}

@Composable
internal fun HistoryStyleConfirmDialog(
    visible: Boolean,
    backdrop: Backdrop,
    prompt: String,
    neutralLabel: String,
    destructiveLabel: String,
    onNeutral: () -> Unit,
    onDestructive: () -> Unit,
    onBack: (() -> Unit)? = null,
) {
    GlasmioTheme(isDark = false, appearance = GlasmioTheme.appearance) {
        val targets = remember { HistoryTargets() }
        val neutral by rememberUpdatedState(onNeutral)
        val destructive by rememberUpdatedState(onDestructive)
        GlasmioAlertDialog(
            visible = visible,
            backdrop = backdrop,
            title = prompt,
            titlePadding = PaddingValues(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 13.dp),
            modifier = Modifier.widthIn(max = 268.dp)
                .onPlaced { targets.panel = it }
                .pointerInput(visible) {
                    if (!visible) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(pass = PointerEventPass.Initial)
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val finger = event.changes.singleOrNull() ?: break
                            if (finger.id != down.id || finger.isConsumed) break
                            if (finger.pressed) continue
                            finger.consume()
                            when {
                                targets.hit(targets.cancel, finger.position) -> neutral()
                                targets.hit(targets.clear, finger.position) -> destructive()
                            }
                            break
                        }
                    }
                },
            titleContent = {
                Text(prompt, Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
                    fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium, color = Color.Black)
            },
            properties = DialogProperties(
                dismissOnBackPress = onBack != null, dismissOnClickOutside = false, usePlatformDefaultWidth = false,
            ),
            onDismissRequest = { onBack?.invoke() },
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HistoryAction(neutralLabel, Color.Black, visible, { targets.cancel = it }, neutral)
                HistoryAction(destructiveLabel, Color(0xFFD71920), visible,
                    { targets.clear = it }, destructive)
            }
        }
    }
}

private class HistoryTargets {
    var panel: LayoutCoordinates? = null
    var cancel: LayoutCoordinates? = null
    var clear: LayoutCoordinates? = null

    fun hit(button: LayoutCoordinates?, point: Offset): Boolean {
        val parent = panel ?: return false
        if (!parent.isAttached || button == null || !button.isAttached) return false
        val local = button.localPositionOf(parent, point)
        val radius = button.size.height / 2f
        val x = local.x.coerceIn(radius, (button.size.width - radius).coerceAtLeast(radius))
        return (local - Offset(x, radius)).getDistanceSquared() <= radius * radius
    }
}

@Composable
private fun RowScope.HistoryAction(
    label: String, color: Color, enabled: Boolean, placed: (LayoutCoordinates) -> Unit, onClick: () -> Unit,
) {
    Box(Modifier.weight(1f).height(40.dp).onPlaced(placed).clip(CircleShape).background(Color.Black.copy(alpha = 0.16f))
        .starsButtonAction(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center) {
        Text(label, Modifier.fillMaxWidth(), textAlign = TextAlign.Center, color = color,
            fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun QueueModes(
    queue: PlaybackQueue, enabled: Boolean,
    onShuffle: () -> Unit, onChange: (PlaybackQueue) -> Unit,
    smartMixEnabled: Boolean, transitionStyle: SongTransitionStyle, onSmartMixToggle: () -> Unit, tabletPane: Boolean = false,
) {
    val idle = queue.current == null
    val single = queue.repeat == QueueRepeat.One
    Row(if (tabletPane) Modifier.width(if (queue.isRadio) 76.dp else 162.dp) else Modifier.padding(bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (!tabletPane) ModeButton(PlaybackShuffleSymbol, R.string.queue_shuffle, queue.shuffle, idle, enabled, available = !queue.isRadio, onClick = onShuffle)
        if (!tabletPane) ModeButton(if (single) "repeat.1" else "repeat",
            if (single) R.string.queue_repeat_one else R.string.queue_repeat,
            queue.repeat != QueueRepeat.Off, idle, enabled, available = !queue.isRadio) {
            onChange(queue.cycleRepeat())
        }
        if (!queue.isRadio) ModeButton("infinity", R.string.queue_autoplay, queue.autoplay, idle, enabled) { onChange(queue.toggleAutoplay()) }
        ModeButton(null, if (transitionStyle == SongTransitionStyle.Automatic) R.string.song_transition_automatic else R.string.song_transition_crossfade,
            smartMixEnabled, idle, enabled, transitionStyle = transitionStyle, onClick = onSmartMixToggle)
    }
}

internal const val PlaybackShuffleSymbol = "shuffle"

@Composable
internal fun PlaybackShuffleGlyph(modifier: Modifier = Modifier, tint: Color = Color.White, amll: Boolean = false) {
    if (amll) AmllPlaybackIcon(PlaybackShuffleSymbol, contentDescription = null, modifier = modifier, tint = tint,
        size = 17.dp, weight = FontWeight.Bold)
    else SfIcon(PlaybackShuffleSymbol, contentDescription = null, modifier = modifier, tint = tint,
        size = 17.dp, weight = FontWeight.Bold)
}

internal fun Modifier.symbolCutout() = graphicsLayer {
    compositingStrategy = CompositingStrategy.Offscreen
    blendMode = BlendMode.DstOut
}

@Composable
private fun RowScope.ModeButton(
    symbol: String?, label: Int, selected: Boolean, idle: Boolean, enabled: Boolean,
    available: Boolean = true, transitionStyle: SongTransitionStyle = SongTransitionStyle.Automatic, onClick: () -> Unit,
) {
    val description = stringResource(label)
    val canClick = enabled && available && !idle
    val active = available && !idle && selected
    val symbolModifier = when {
        !available -> Modifier.graphicsLayer { alpha = 0.24f }
        idle -> Modifier.graphicsLayer { alpha = 0.15f }
        active -> Modifier.symbolCutout()
        else -> Modifier
    }
    Box(Modifier.weight(1f).height(modeHeight)
        .graphicsLayer { compositingStrategy = if (active) CompositingStrategy.Offscreen else CompositingStrategy.Auto }
        // Paint the same-sized G2 capsule directly so curved edges remain antialiased.
        .background(when {
            !available -> Color.White.copy(alpha = 0.055f)
            idle -> Color.White.copy(alpha = 0.14f)
            active -> Color.White.copy(alpha = 0.5f)
            else -> modeFill
        }, shape = ContinuousCapsule)
        .semantics(mergeDescendants = true) {
            role = Role.Button
            this.selected = active
            contentDescription = description
            if (!canClick) disabled()
        }
        .then(if (canClick) Modifier.clickable(interactionSource = null, indication = null, onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center) {
        if (symbol == PlaybackShuffleSymbol) {
            PlaybackShuffleGlyph(modifier = symbolModifier, amll = true)
        } else if (symbol != null) {
            AmllPlaybackIcon(symbol, contentDescription = null, modifier = symbolModifier, tint = Color.White,
                size = if (symbol == "infinity") 21.dp else 17.dp, weight = FontWeight.Bold)
        } else {
            SongTransitionGlyph(transitionStyle,
                symbolModifier.size(18.4.dp,if (transitionStyle == SongTransitionStyle.Crossfade) 12.4.dp else 10.8.dp),
                Color.White, secondaryAlpha = if (active || idle || transitionStyle == SongTransitionStyle.Crossfade) .45f else 1f)
        }
    }
}

/** The 100th slot is a summary, not a song and never a reorder/removal target. */
@Composable
private fun QueueMergedUpcoming(count: Int, sideInset: Dp, tabletPane: Boolean) {
    val rowHeight = queueSongRowHeight(tabletPane)
    val artworkSize = queueSongArtworkSize(tabletPane)
    Row(Modifier.fillMaxWidth().height(rowHeight).padding(start = sideInset, end = sideInset),
        verticalAlignment = Alignment.CenterVertically) {
        // Four equal rounded cells occupy exactly the same slot as the cover.
        Canvas(Modifier.size(artworkSize)) {
            val gap = 2.7.dp.toPx()
            val cell = (size.width - gap) / 2f
            val radius = 4.2.dp.toPx()
            for (r in 0..1) for (c in 0..1) {
                drawRoundRect(secondary, topLeft = Offset(c * (cell + gap), r * (cell + gap)),
                    size = Size(cell, cell), cornerRadius = CornerRadius(radius))
            }
        }
        Spacer(Modifier.width(queueSongArtworkGap(tabletPane)))
        Text(pluralStringResource(R.plurals.queue_other_songs, count, count), color = secondary,
            fontSize = if (tabletPane) 16.sp else 14.sp, lineHeight = if (tabletPane) 22.sp else 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun QueueSong(song: DeviceSong, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, handle: Boolean = false, sideInset: Dp,
    tabletPane: Boolean = false,
    onContextMenu: ((DeviceSong, ContextMenuPreview, Boolean) -> Unit)? = null,
    divider: Boolean = false,
) {
    val rowHeight = queueSongRowHeight(tabletPane)
    val artworkSize = queueSongArtworkSize(tabletPane)
    val previewSource = remember(song.id) { ContextPreviewSource() }
    val interaction = if (onContextMenu == null) Modifier.clickable(enabled = enabled, onClick = onClick)
        else Modifier.contextPreviewSource(previewSource).combinedClickable(enabled = enabled, onClick = onClick, onLongClick = {
            previewSource.songPreview(song, player = true, sourceArtSize = artworkSize, sourceInset = sideInset)?.let { onContextMenu(song, it, handle) }
        })
    Row(modifier.fillMaxWidth().height(rowHeight)
        .then(interaction)
        .then(if (divider) Modifier.drawWithContent {
            drawContent()
            val start = (sideInset + artworkSize + queueSongArtworkGap(tabletPane)).toPx()
            val end = size.width - sideInset.toPx()
            if (end > start) {
                val y = size.height - .5f
                drawLine(Color.White.copy(alpha = .14f), Offset(start, y), Offset(end, y), strokeWidth = 1f)
            }
        } else Modifier)
        .padding(start = sideInset, end = sideInset - 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        SongThumbnail(song.albumId, Modifier.size(artworkSize), corner = 5.dp, darkOutline = true)
        Spacer(Modifier.width(queueSongArtworkGap(tabletPane)))
        Column(Modifier.weight(1f)) {
            MixedMusicText(song.title, color = Color.White, fontSize = if (tabletPane) 16.sp else 14.sp, lineHeight = if (tabletPane) 22.sp else 18.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            MixedMusicText(song.artist, color = secondary, fontSize = if (tabletPane) 13.sp else 11.5.sp, lineHeight = if (tabletPane) 18.sp else 15.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (handle) Box(Modifier.size(42.dp, rowHeight), contentAlignment = Alignment.Center) {
            SfIcon("line.3.horizontal", contentDescription = stringResource(R.string.queue_move),
                tint = Color.White.copy(alpha = 0.28f), size = 20.dp, weight = FontWeight.Medium)
        }
    }
}


/** A resting row does not create an animation or effect. Fade completes before the slot shrinks. */
@Composable
private fun queueRowExitMotion(songId: Long): Modifier {
    val clock = remember(songId) { Animatable(0f) }
    val fillFraction by remember(clock) {
        derivedStateOf {
            val fill = ((clock.value - QueueRowDepartureMillis) / QueueRowFillMillis).coerceIn(0f, 1f)
            LinearOutSlowInEasing.transform(fill)
        }
    }
    LaunchedEffect(clock) {
        clock.animateTo(QueueRowExitMillis.toFloat(), tween(QueueRowExitMillis, easing = LinearEasing))
    }
    return Modifier.clearAndSetSemantics { }.layout { measurable, constraints ->
        val child = measurable.measure(constraints)
        val slotHeight = (child.height * (1f - fillFraction)).roundToInt()
        layout(child.width, slotHeight) { child.placeRelative(0, 0) }
    }.graphicsLayer {
        alpha = 1f - (clock.value / QueueRowDepartureMillis).coerceIn(0f, 1f)
    }
}

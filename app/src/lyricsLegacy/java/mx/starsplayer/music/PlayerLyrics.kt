package mx.starsplayer.music

import android.content.Context
import android.graphics.Bitmap
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.EdgeEffect
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import mx.starsplayer.music.ui.theme.PlayerGlassMenuTheme
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop
import io.github.neoruaa.glasmio.glass.LocalGlassSurfaceEdgeAlpha
import io.github.neoruaa.glasmio.glass.LocalGlassSurfaceShadowAlpha
import io.github.neoruaa.glasmio.glass.LocalGlassSurfaceFixedPressGeometry
import io.github.neoruaa.glasmio.glass.LocalLiquidMenuFixedSourceLanding
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.glass.glasmioMenuAnchor
import io.github.neoruaa.glasmio.glass.rememberGlasmioMenuAnchorState
import mx.starsplayer.music.ui.theme.StarsGlassMenu
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.core.view.doOnPreDraw
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.MutatorMutex

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.layout


import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize

import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.zennmn.lyrickt.InlinePronunciationLayout
import io.github.zennmn.lyrickt.LyricTypography
import io.github.zennmn.lyrickt.NativeLyricsView
import mx.starsplayer.music.scrollbar.GlasmioScrollBarController
import mx.starsplayer.music.scrollbar.GlasmioScrollBarDragScope
import mx.starsplayer.music.scrollbar.GlasmioScrollBarMetrics
import mx.starsplayer.music.scrollbar.GlasmioVerticalScrollBar
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

import kotlin.math.abs
import kotlin.math.roundToInt

internal const val LyricsControlsTimeoutMs = 5_000L

/** Multiple simultaneous presses/overlays may own the idle timer independently.
 * Each edge advances a revision even if a short tap is coalesced by snapshotFlow. */
internal data class LyricControlHolds(
    val sources: Set<Any> = emptySet(),
    val revision: Long = 0L,
) {
    val busy: Boolean get() = sources.isNotEmpty()
    fun set(source: Any, active: Boolean): LyricControlHolds {
        if ((source in sources) == active) return this
        return copy(sources = if (active) sources + source else sources - source, revision = revision + 1L)
    }
}

internal fun lyricControlsMayAutoCollapse(
    collapsed: Boolean,
    holds: LyricControlHolds,
    scrubbing: Boolean,
    browsing: Boolean,
    modal: Boolean,
    windowFocused: Boolean,
): Boolean = !collapsed && !holds.busy && !scrubbing && !browsing && !modal && windowFocused

/** Keep the timer held for the actual lifetime of an independently composited menu. */
@Composable
internal fun HoldLyricControlInteraction(active: Boolean, report: (Any, Boolean) -> Unit) {
    val token = remember { Any() }
    val latestReport by rememberUpdatedState(report)
    DisposableEffect(active) {
        if (active) latestReport(token, true)
        onDispose { if (active) latestReport(token, false) }
    }
}
private const val LyricsSlowLoadMs = 220L
private const val LyricsLoaderExitMs = 100
private val lyricTopFade = 32.dp
private val lyricFocusInset = 56.dp
private val plainLyricTopInset = 18.dp
private val plainLyricBottomFade = 112.dp
private val PlainPlayerLyricTypography = LyricTypography(
    mainTextSizeSp = 18f,
    latinTextSizeScale = .9f,
    lineSpacingDp = 0f,
    leftContentInsetDp = PlayerPanelSideInset.value,
    rightContentInsetDp = PlayerPanelSideInset.value,
    staticMainWeight = 700,
    staticMainInkAlpha = 255,
)
private val PlayerLyricTypography = LyricTypography(
    // Use LyricKt's authored word-column start alignment, not centered readings.
    inlinePronunciationLayout = InlinePronunciationLayout.AMLL,
    mainTextSizeSp = 30f,
    translationTextSizeSp = 16f,
    backgroundTranslationTextSizeSp = 12f,
    pronunciationTextSizeSp = 16f,
    backgroundPronunciationTextSizeSp = 12f,
    inlinePronunciationPaddingEm = .10f,
    pronunciationLineGapDp = 2f,
    pronunciationRowPaddingDp = 4f,
    latinTextSizeScale = .9f,
    alignInterludeToLyricLine = true,
    focusedWordBaseOpacity = .40f,
    lineSpacingDp = 10f,
    leftContentInsetDp = PlayerPanelSideInset.value,
    rightContentInsetDp = PlayerPanelSideInset.value,
)

internal fun playerLyricTypography(timed: Boolean, sideInset: Dp): LyricTypography =
    (if (timed) PlayerLyricTypography else PlainPlayerLyricTypography).copy(
        leftContentInsetDp = sideInset.value, rightContentInsetDp = sideInset.value,
    )

// Holds at most one detached viewport, and only until the first Lyrics mount.
internal class PlayerLyricsWarmup {
    internal class Candidate(
        val view: PlayerLyricView,
        val document: NativeLyricsView.PreparedSong,
        val prepared: NativeLyricsView.PreparedSong,
        val widthPx: Int,
        val direction: Int,
        val sideInset: Dp,
        val translation: Boolean,
        val pronunciation: Boolean,
    ) {
        fun matches(document: NativeLyricsView.PreparedSong, widthPx: Int, direction: Int, sideInset: Dp,
            translation: Boolean, pronunciation: Boolean) =
            this.document === document && this.widthPx == widthPx && this.direction == direction &&
                this.sideInset == sideInset && this.translation == translation && this.pronunciation == pronunciation
    }

    private var ready: Candidate? = null
    private var consumed = false

    internal suspend fun prepare(
        context: Context,
        document: NativeLyricsView.PreparedSong,
        widthPx: Int,
        direction: Int,
        sideInset: Dp,
        translation: Boolean,
        pronunciation: Boolean,
        position: () -> Long,
    ) {
        ready = null
        if (consumed || widthPx <= 0) return
        // Let the expansion commit before doing native-view initialization on the UI thread.
        repeat(2) { withFrameNanos { } }
        if (consumed) return
        val view = PlayerLyricView(context).apply {
            layoutDirection = direction
            writerCreditsFollowLastLyric = true
            showAnnotations(translation, pronunciation)
        }
        val prepared = view.prepareSongLayouts(
            document, widthPx, playerLyricTypography(document.isTimed, sideInset),
            initialPositionMs = position(),
        )
        if (!consumed) ready = Candidate(view, document, prepared, widthPx, direction, sideInset, translation, pronunciation)
    }

    internal fun take(context: Context, document: NativeLyricsView.PreparedSong, widthPx: Int, direction: Int, sideInset: Dp,
        translation: Boolean, pronunciation: Boolean): Candidate? {
        consumed = true
        return ready.also { ready = null }
            ?.takeIf { it.view.context === context && it.matches(document, widthPx, direction, sideInset, translation, pronunciation) }
    }
}

@Composable
internal fun StagePlayerLyrics(
    warmup: PlayerLyricsWarmup,
    document: NativeLyricsView.PreparedSong?,
    viewportWidthPx: Int,
    sideInset: Dp,
    showTranslation: Boolean,
    showPronunciation: Boolean,
    eligible: Boolean,
    position: () -> Long,
) {
    val context = LocalContext.current
    val direction = LocalLayoutDirection.current.toAndroidLyricDirection()
    val latestPosition = rememberUpdatedState(position)
    val translation = showTranslation && document?.hasTranslation == true
    val pronunciation = showPronunciation && document?.hasPronunciation == true
    LaunchedEffect(warmup, context, document, viewportWidthPx, direction, sideInset, translation, pronunciation, eligible) {
        if (eligible && document != null) {
            // Use the actual annotation state: a precomputed layout without
            // translations cannot satisfy a first viewport that shows them.
            warmup.prepare(context, document, viewportWidthPx, direction, sideInset, translation, pronunciation) { latestPosition.value() }
        }
    }
}

private fun LayoutDirection.toAndroidLyricDirection() =
    if (this == LayoutDirection.Rtl) android.view.View.LAYOUT_DIRECTION_RTL else android.view.View.LAYOUT_DIRECTION_LTR

/** Map the stationary transport-panel edge back through the lyrics pane's entrance
 * translation and optional swap scale. Keep the native row layout and rebound
 * drawing offset unchanged; only the visible ink/touch viewport follows this edge. */
internal fun playerLyricVisiblePanelHeight(
    stableHeight: Float,
    transportEdge: Float,
    paneTranslation: Float,
    paneScale: Float,
): Float {
    if (stableHeight <= 0f || !stableHeight.isFinite()) return 0f
    if (!transportEdge.isFinite() || !paneTranslation.isFinite() || !paneScale.isFinite() || paneScale <= 0f) return 0f
    // The existing queue/lyric dissolve scales around 37% of the pane height.
    val pivot = stableHeight * .37f
    return (pivot + (transportEdge - paneTranslation - pivot) / paneScale).coerceIn(0f, stableHeight)
}

@Composable
internal fun PlayerLyricsPane(
    song: DeviceSong,
    lyrics: NativeLyricsView.PreparedSong?,
    warmup: PlayerLyricsWarmup,
    expectedWidthPx: Int,
    sideInset: Dp,
    artwork: Bitmap?,
    showArtwork: Boolean,
    showHeader: Boolean,
    headerAppearance: Modifier,
    titleAppearance: Modifier = Modifier,
    enabled: Boolean,
    allowGestures: Boolean,
    canSeek: Boolean,
    headerDragModifier: Modifier,
    sheetDrag: PlayerSheetDrag,
    scrubPositionMs: Long?,
    collapsedControlsTop: Dp?,
    controlsFoldProgress: () -> Float,
    onBrowseStateChanged: (Boolean) -> Unit,
    onSwipeControls: (collapse: Boolean) -> Unit,
    onRevealControls: () -> Unit,
    positionSample: () -> Long,
    playing: Boolean,
    playbackIntent: Boolean,
    seekRevision: Long,
    readPosition: () -> Long?,
    onSeek: (Long) -> LyricTapPlayback?,
    onShowCover: () -> Unit,
    modifier: Modifier = Modifier,
    trackQueue: PlaybackQueue? = null,
    onTrackSwipe: ((PlaybackQueue) -> Boolean)? = null,
    phoneLandscape: Boolean = false,
    tabletPane: Boolean = false,
    timedFocusCenter: Dp? = null,
    showTranslation: Boolean,
    showPronunciation: Boolean,
    stablePanelHeight: Dp,
    visiblePanelHeight: () -> Dp,
    scrollbarViewportHeight: Dp? = null,
    scrollbarEndSpace: Dp = 0.dp,
    artistMenu: PlayerArtistMenuSpec? = null,
    onControlInteraction: (Any, Boolean) -> Unit = { _, _ -> },
    sheetLyricViewport: PlayerSheetLyricViewport? = null,
    actions: @Composable RowScope.() -> Unit,
) {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current.toAndroidLyricDirection()
    var shareRequest by remember { mutableStateOf<LyricShareRequest?>(null) }
    HoldLyricControlInteraction(shareRequest != null, onControlInteraction)
    val native = remember { arrayOfNulls<PlayerLyricView>(1) }


    val translationAvailable = lyrics?.hasTranslation == true
    val pronunciationAvailable = lyrics?.hasPronunciation == true
    val showTranslationNow = showTranslation && translationAvailable
    val showPronunciationNow = showPronunciation && pronunciationAvailable
    val plainText = lyrics?.isTimed == false
    val typography = remember(plainText, sideInset) { playerLyricTypography(!plainText, sideInset) }
    val focusInsetPx = with(density) { (if (plainText) plainLyricTopInset else lyricFocusInset).roundToPx() }
    val focusCenterPx = timedFocusCenter?.takeUnless { plainText }?.let { with(density) { it.toPx() } }
    val topFadePx = with(density) { (if (tabletPane) 100.dp else if (plainText) plainLyricTopInset else lyricTopFade).toPx() }
    val plainEndPaddingPx = if (plainText) with(density) { (if (tabletPane) TabletPlayerPanelBottomFade else plainLyricBottomFade).roundToPx() } else null
    val sheetGesturesEnabled = rememberUpdatedState(allowGestures)
    val latestBrowseStateChanged = rememberUpdatedState(onBrowseStateChanged)
    val headerHeight = if (tabletPane) 0.dp else if (phoneLandscape) PhoneLandscapeQueueHeaderHeight else queueCoverSize
    val revealFromY = collapsedControlsTop?.let {
        with(density) { (it - headerHeight).toPx().coerceAtLeast(0f) }
    }
    // Animate the clipped opening without relaying out or re-anchoring the lyrics.
    val stableBodyHeightPx = with(density) { (stablePanelHeight.roundToPx() - headerHeight.roundToPx()).coerceAtLeast(1) }
    fun obstructionPx() = with(density) {
        (stableBodyHeightPx - (visiblePanelHeight().roundToPx() - headerHeight.roundToPx()).coerceAtLeast(0))
            .coerceAtLeast(0).toFloat()
    }
    fun bottomFadePx() = with(density) {
        (if (tabletPane) TabletPlayerPanelBottomFade else if (phoneLandscape) 20.dp + 16.dp * controlsFoldProgress()
         else if (plainText) plainLyricBottomFade else 60.dp + 36.dp * controlsFoldProgress()).toPx()
    }
    // Keep the rendered viewport and its bounded glyph cache alive across song changes,
    // but release both when the host actually closes the lyrics pane.
    var lyricsLaidOut by remember { mutableStateOf(false) }
    var showSlowIndicator by remember { mutableStateOf(false) }
    var fadeAfterIndicator by remember { mutableStateOf(false) }
    LaunchedEffect(song.id, enabled, lyricsLaidOut) {
        showSlowIndicator = false
        if (enabled && !lyricsLaidOut) {
            delay(LyricsSlowLoadMs)
            showSlowIndicator = true
        }
    }
    val handoff = updateTransition(lyricsLaidOut, label = "lyricEntrance")
    val lyricsAlpha = handoff.animateFloat(
        transitionSpec = { tween(420, delayMillis = if (fadeAfterIndicator) LyricsLoaderExitMs else 0) },
        label = "lyricContentAlpha",
    ) {
        if (it) 1f else 0f
    }
    Column(modifier.clipToBounds()) {
        if (showHeader) {
            QueueNowPlayingHeader(
                song, artwork, showArtwork, enabled, onShowCover,
                modifier = headerAppearance.then(if (allowGestures) headerDragModifier else Modifier),
                trackQueue = trackQueue, onTrackSwipe = onTrackSwipe, phoneLandscape = phoneLandscape,
                titleAppearance = titleAppearance, artistMenu = artistMenu, sideInset = sideInset, actions = actions,
            )
        } else {
            Spacer(Modifier.height(headerHeight))
        }
        Box(Modifier.fillMaxWidth().weight(1f).clipToBounds(), contentAlignment = Alignment.Center) {
            if (lyrics != null) {
                run {
                    val lastSeek = remember { longArrayOf(seekRevision) }
                    val firstSync = remember { booleanArrayOf(true) }
                    val lastPlaying = remember { booleanArrayOf(playing) }
                    val lastSample = remember { longArrayOf(Long.MIN_VALUE) }
                    val scrubbing = remember { booleanArrayOf(false) }
                    // The native view already reads the live player on its own frame clock.
                    // The Compose progress timer must not recompose the entire lyric pane.
                    fun currentPosition() = readPosition() ?: Snapshot.withoutReadObservation(positionSample)
                    val thumb = remember { LyricScrollBar { latestBrowseStateChanged.value(it) } }
                    val lyricGestureState = remember { QueueGestureState() }
                    val staged = remember { arrayOfNulls<PlayerLyricsWarmup.Candidate>(1) }
                    val bounceScope = rememberCoroutineScope()
                    val reboundRange = rememberUpdatedState(LocalWindowInfo.current.containerSize.height.toFloat())
                    val rebound = remember {
                        LyricBoundaryRebound(bounceScope, { reboundRange.value }) { offset ->
                            native[0]?.setHostEdgeDrawingOffset(offset)
                        }
                    }
                    val readBottomPresentation by rememberUpdatedState({ obstructionPx() to bottomFadePx() })
                    var edgePull by remember { mutableFloatStateOf(0f) }
                    var pendingView by remember { mutableStateOf<PlayerLyricView?>(null) }
                    var viewport by remember { mutableStateOf(IntSize.Zero) }
                    var installed by remember(song.id, lyrics) { mutableStateOf(false) }
                    val presentedSongId by rememberUpdatedState(song.id)
                    val presentedLyrics by rememberUpdatedState(lyrics)
                    // A new track holds the previous lyric frame until its new layout is ready.
                    val incomingInk = remember { androidx.compose.animation.core.Animatable(1f) }
                    val playbackForInstall by rememberUpdatedState({ (scrubPositionMs ?: currentPosition()) to playing })
                    val playbackForResume by rememberUpdatedState({ currentPosition() to playing })
                    val lifecycle = LocalLifecycleOwner.current.lifecycle
                    DisposableEffect(pendingView, lifecycle) {
                        val view = pendingView
                        val observer = LifecycleEventObserver { _, event ->
                            when (event) {
                                Lifecycle.Event.ON_PAUSE -> view?.suspendHostPlaybackPresentation()
                                Lifecycle.Event.ON_RESUME -> {
                                    val (position, isPlaying) = playbackForResume()
                                    view?.resumeHostPlaybackPresentation(position, isPlaying)
                                }
                                else -> Unit
                            }
                        }
                        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
                            view?.suspendHostPlaybackPresentation()
                        lifecycle.addObserver(observer)
                        onDispose { lifecycle.removeObserver(observer) }
                    }
                    LaunchedEffect(pendingView) {
                        val view = pendingView ?: return@LaunchedEffect
                        // Only the clip, fade and touch cutoff follow the spring.
                        // Never rerun the full AndroidView playback/seek update per fold frame.
                        snapshotFlow { readBottomPresentation() }.collect { (obstruction, fade) ->
                            view.hostTouchObstruction = obstruction
                            view.setHostBottomPresentation(obstruction, fade)
                            thumb.refreshViewport()
                        }
                    }
                    LaunchedEffect(pendingView, viewport.width, song.id, lyrics) {
                        val view = pendingView ?: return@LaunchedEffect
                        if (installed || viewport.width <= 0 || viewport.height <= 0) return@LaunchedEffect
                        rebound.reset()
                        edgePull = 0f
                        val reused = staged[0]?.takeIf {
                            it.view === view && it.matches(lyrics, viewport.width, layoutDirection, sideInset, showTranslationNow, showPronunciationNow)
                        }
                        staged[0] = null
                        view.showAnnotations(showTranslationNow, showPronunciationNow)
                        val prepared = reused?.prepared ?: view.prepareSongLayouts(
                            lyrics, viewport.width, typography, initialPositionMs = playbackForInstall().first,
                        )
                        val (at, isPlaying) = playbackForInstall()
                        val replacing = lyricsLaidOut
                        if (replacing) incomingInk.snapTo(.80f)
                        view.setViewport(focusCenterPx, typography, topInsetPx = focusInsetPx)
                        view.hostHorizontalFadeEnabled = !tabletPane
                        view.setHostTopFadeHeight(topFadePx)
                        view.setHostEndPadding(plainEndPaddingPx)
                        view.seedDistanceBlurOnBind = !plainText
                        view.smoothLineHandoffs = !plainText
                        view.enableHeldLyricFocus = !plainText
                        firstSync[0] = true
                        lastSeek[0] = seekRevision
                        scrubbing[0] = false
                        thumb.setProgressScrubActive(false)
                        view.awaitingFirstVisibleInk = !replacing
                        view.setPreparedSong(prepared, at, isPlaying)
                        installed = true
                        view.doOnPreDraw {
                            bounceScope.launch {
                                if (native[0] !== view || presentedSongId != song.id || presentedLyrics !== lyrics) return@launch
                                if (view.awaitingFirstVisibleInk) view.warmAttachedLyricInk()
                                if (native[0] === view && presentedSongId == song.id && presentedLyrics === lyrics) {
                                    if (view.awaitingFirstVisibleInk) {
                                        // Record the real rows while the host layer is still transparent.
                                        // Only reveal after the first recording has populated rendering caches.
                                        view.recordFirstLyricViewport()
                                        fadeAfterIndicator = showSlowIndicator
                                    }
                                    view.awaitingFirstVisibleInk = false
                                    lyricsLaidOut = true
                                    view.importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                                    if (replacing) incomingInk.animateTo(1f, tween(240))
                                }
                            }
                        }
                    }
                    // Register only this real body (not the title/header) with the sheet.
                    // Include the scrollbar; the folded transport obstruction remains outside.
                    val sheetObstruction = rememberUpdatedState {
                        if (allowGestures) obstructionPx() else Float.POSITIVE_INFINITY
                    }
                    DisposableEffect(sheetLyricViewport) {
                        sheetLyricViewport?.obstructionPx = { sheetObstruction.value() }
                        onDispose {
                            sheetLyricViewport?.body = null
                            sheetLyricViewport?.obstructionPx = { Float.POSITIVE_INFINITY }
                        }
                    }
                    Box(Modifier.fillMaxSize().graphicsLayer {
                        alpha = lyricsAlpha.value * incomingInk.value
                    }.onPlaced { sheetLyricViewport?.body = it }) {
                        AndroidView(
                            factory = { context ->
                                val ready = warmup.take(context, lyrics, expectedWidthPx, layoutDirection, sideInset, showTranslationNow, showPronunciationNow)
                                staged[0] = ready
                                (ready?.view ?: PlayerLyricView(context)).apply {
                                    this.layoutDirection = layoutDirection
                                    native[0] = this
                                    browseFollowDelayMs = LyricsFollowResumeDelayMs
                                    showTapSeekHighlight = true
                                    fadeInterludeOnSeek = false
                                    onlyEmphasizeCurrentLyric = true
                                    distanceBlurStrength = 1.20f
                                    seedDistanceBlurOnBind = !plainText
                                    sweepOverlappingLyrics = !plainText
                                    smoothPlaybackReader = !plainText
                                    smoothLineHandoffs = !plainText
                                    prepareUpcomingLyricRows = false
                                    disableLyricHaptics = true
                                    playbackIntentForPresentation = playbackIntent
                                    setViewport(focusCenterPx, typography, topInsetPx = focusInsetPx)
                                    pinLastLyricToFocus = true
                                    writerCreditsFollowLastLyric = true
                                    followAtLyricEnd = true
                                    enableHeldLyricFocus = !plainText
                                    hostHorizontalFadeEnabled = !tabletPane
                                    setHostTopFadeHeight(topFadePx)
                                    val (obstruction, fade) = Snapshot.withoutReadObservation { readBottomPresentation() }
                                    hostTouchObstruction = obstruction
                                    setHostBottomPresentation(obstruction, fade)
                                    setHostEndPadding(plainEndPaddingPx)
                                    animateInitialAlignment = false
                                    importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                                    onLyricRowLongPress = { index ->
                                        val rows = lyricShareLines(lyrics.lyricLines)
                                        if (rows.any { it.sourceIndex == index }) {
                                            val visual = beginLyricShareFocus(index)
                                            shareRequest = LyricShareRequest(song, rows, index, fromPlayback = true,
                                                sourceVisual = visual, sourceTextSize = if (plainText) 18f else 30f)
                                            true
                                        } else false
                                    }
                                    pendingView = this
                                    thumb.attach(this)
                                    onAutomaticFollow = thumb::hideForAutomaticFollow
                                    onEdgePull = { delta ->
                                        edgePull = if (edgePull * delta < 0f && abs(delta) >= abs(edgePull)) 0f
                                            else edgePull + delta
                                        rebound.pull(delta)
                                    }
                                    onEdgeRelease = { velocity ->
                                        edgePull = 0f
                                        rebound.release(velocity)
                                    }
                                }
                            },
                            update = { view ->
                                view.revealFromY = revealFromY
                                view.acceptLyricsTouches = installed && lyricsLaidOut && allowGestures && shareRequest == null
                                view.onLyricRowLongPress = { index ->
                                    val rows = lyricShareLines(lyrics.lyricLines)
                                    if (installed && lyricsLaidOut && allowGestures && rows.any { it.sourceIndex == index }) {
                                        val visual = view.beginLyricShareFocus(index)
                                        shareRequest = LyricShareRequest(song, rows, index, fromPlayback = true,
                                            sourceVisual = visual, sourceTextSize = if (plainText) 18f else 30f)
                                        true
                                    } else false
                                }
                                view.onReveal = onRevealControls.takeIf { installed && lyricsLaidOut && allowGestures }
                                view.onSwipeControls = onSwipeControls.takeIf { installed && lyricsLaidOut && allowGestures && !plainText }
                                view.playbackPositionReader = readPosition.takeIf { installed }
                                if (!installed) {
                                    view.onSeek = null
                                    view.playbackIntentForPresentation = false
                                    lastSample[0].takeIf { it != Long.MIN_VALUE }?.let { view.syncPlayback(it, false) }
                                    return@AndroidView
                                }
                                view.showAnnotations(showTranslationNow, showPronunciationNow)
                                view.setViewport(focusCenterPx, typography, topInsetPx = focusInsetPx)
                                view.playbackIntentForPresentation = playbackIntent
                                view.sweepOverlappingLyrics = !plainText
                                view.smoothPlaybackReader = !plainText
                                view.onSeek = if (lyricsLaidOut && canSeek && !plainText) { target ->
                                    val accepted = onSeek(target)
                                    if (accepted == null) {
                                        view.rejectLyricTap(currentPosition(), playing, target)
                                    } else {
                                        view.playbackIntentForPresentation = accepted.playIntent
                                        view.confirmSeek(accepted.positionMs, accepted.playing, requestedPositionMs = target)
                                    }
                                } else null
                                val jumped = lastSeek[0] != seekRevision
                                lastSeek[0] = seekRevision
                                if (scrubPositionMs != null && !plainText) {
                                    if (!scrubbing[0]) thumb.setProgressScrubActive(true)
                                    scrubbing[0] = true
                                    view.scrubLyricsTo(scrubPositionMs)
                                } else if (scrubbing[0]) {
                                    scrubbing[0] = false
                                    thumb.setProgressScrubActive(false)
                                    val sample = currentPosition()
                                    view.finishLyricScrub(sample, playing)
                                    lastSample[0] = sample
                                } else {
                                    // Only the AndroidView's update observes the periodic sample.
                                    // Keep native seek fallback and playback-state receipts unchanged.
                                    val sample = if (firstSync[0]) currentPosition() else positionSample()
                                    if (firstSync[0] || jumped || lastPlaying[0] != playing || lastSample[0] != sample) {
                                        view.syncPlayback(sample, playing, discontinuity = jumped)
                                        lastSample[0] = sample
                                    }
                                }
                                firstSync[0] = false
                                lastPlaying[0] = playing
                            },
                            onRelease = {
                                rebound.reset()
                                if (native[0] === it) native[0] = null
                                if (pendingView === it) pendingView = null
                                thumb.detach(it)
                                it.endLyricShareFocus()
                                it.onLyricRowLongPress = null
                                it.onSeek = null
                                it.onReveal = null
                                it.onSwipeControls = null
                                it.playbackPositionReader = null
                                it.onAutomaticFollow = null
                                it.onEdgePull = null
                                it.onEdgeRelease = null
                            },
                            modifier = Modifier.matchParentSize().padding(end = scrollbarEndSpace)
                                .onSizeChanged { viewport = it }.queueGestures(
                                native, sheetDrag, lyricGestureState, sheetGesturesEnabled,
                                canScrollBackward = { native[0]?.canScrollVertically(-1) != false },
                                isScrolling = { native[0]?.scrollState?.let { it != RecyclerView.SCROLL_STATE_IDLE } == true },
                            ),
                        )

                        if (lyricsLaidOut && allowGestures) GlasmioVerticalScrollBar(
                            adapter = thumb, modifier = Modifier.align(Alignment.TopEnd).layout { measurable, constraints ->
                                // Restrict both the visual handle and its hit area to the live lyric viewport.
                                val available = lyricThumbViewportHeight(constraints.maxHeight, obstructionPx(), 0)
                                val height = boundedPlayerScrollbarHeight(available,
                                    scrollbarViewportHeight?.let { (it - headerHeight).roundToPx() } ?: available)
                                val child = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
                                layout(child.width, child.height) { child.placeRelative(0, 0) }
                            }, color = Color.White,
                            contentEdgePullPx = edgePull, revealOnPositionChange = false,
                        )
                    }
                }
            }
            LyricsSlowSpinner(
                visible = showSlowIndicator && !lyricsLaidOut && enabled,
                modifier = Modifier.align(Alignment.Center).offset(x = -scrollbarEndSpace / 2).graphicsLayer {
                    translationY = -obstructionPx() / 2f
                },
            )
        }
    }
    shareRequest?.let { request ->
        LyricShareSheet(request, onSourceHidden = { native[0]?.setLyricShareSourceHidden(it) }) {
            native[0]?.endLyricShareFocus()
            shareRequest = null
        }
    }
}

internal const val LyricAnnotationVisibilityMs = 180

internal data class PlayerLyricAnnotationAvailability(
    val translation: Boolean = false,
    val pronunciation: Boolean = false,
) {
    val visible: Boolean get() = translation || pronunciation
}

/** The most recent completed result is authoritative until the new track resolves.
 * A resolved result with both flags false is distinct from a pending result. */
internal fun playerLyricAnnotationAvailability(
    currentTrackId: Long?,
    latestResolved: Pair<Long, PlayerLyricAnnotationAvailability>?,
): PlayerLyricAnnotationAvailability =
    if (currentTrackId == null) PlayerLyricAnnotationAvailability()
    else latestResolved?.second ?: PlayerLyricAnnotationAvailability()

/** A transport control: availability animates independently of the lyric viewport. */
@Composable
internal fun PlayerLyricsAnnotationControl(
    backdrop: Backdrop,
    translationAvailable: Boolean,
    pronunciationAvailable: Boolean,
    translationOn: Boolean,
    pronunciationOn: Boolean,
    onTranslation: () -> Unit,
    onPronunciation: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean,
    tabletPane: Boolean = false,
    onControlInteraction: (Any, Boolean) -> Unit = { _, _ -> },
) {
    val available = translationAvailable || pronunciationAvailable
    AnimatedVisibility(
        visible = available, modifier = modifier,
        enter = fadeIn(tween(LyricAnnotationVisibilityMs)), exit = fadeOut(tween(LyricAnnotationVisibilityMs)),
    ) {
        LyricsAnnotationMenu(
            backdrop, translationAvailable, pronunciationAvailable,
            translationOn && translationAvailable, pronunciationOn && pronunciationAvailable,
            onTranslation, onPronunciation, enabled = enabled && available, tabletPane = tabletPane, onControlInteraction = onControlInteraction,
        )
    }
}

@Composable
private fun LyricsAnnotationMenu(
    backdrop: Backdrop,
    translationAvailable: Boolean,
    pronunciationAvailable: Boolean,
    translationOn: Boolean,
    pronunciationOn: Boolean,
    onTranslation: () -> Unit,
    onPronunciation: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean,
    tabletPane: Boolean = false,
    onControlInteraction: (Any, Boolean) -> Unit = { _, _ -> },
) {
    val anchor = rememberGlasmioMenuAnchorState()
    val menuRight = if (tabletPane) anchor.bounds?.right?.roundToInt() else
        anchor.bounds?.left?.roundToInt()?.plus(with(LocalDensity.current) { 205.dp.roundToPx() })
    val row = maxOf(38f, 17f * LocalDensity.current.fontScale + 12f).dp
    var expanded by remember { mutableStateOf(false) }
    HoldLyricControlInteraction(expanded, onControlInteraction)
    LaunchedEffect(enabled) { if (!enabled) expanded = false }
    val selected = translationOn || pronunciationOn
    PlayerGlassMenuTheme {
    CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
    // Retain the stock liquid glass refraction, press response and menu anchor.
    // Only attenuate the dark keyline and shadow on this small circle.
    CompositionLocalProvider(
        LocalGlassSurfaceEdgeAlpha provides .24f,
        LocalGlassSurfaceShadowAlpha provides .30f,
        LocalGlassSurfaceFixedPressGeometry provides true,
    ) {
        StarsGlassIconButton(onClick = { expanded = true }, size = PlayerLyricsAnnotationFace,
            enabled = enabled, modifier = modifier.glasmioMenuAnchor(anchor).semantics { this.selected = selected }) {
            // Only the bright foreground disc owns the destructive cutout. Clearing
            // the entire glass surface can erase its sampled background in the menu's
            // temporary capture layer, exposing black during the return animation.
            if (selected) {
                Box(Modifier.matchParentSize()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .clip(CircleShape).background(Color.White.copy(alpha = .78f)),
                    contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.icon_ref_lyrics_translation),
                        stringResource(R.string.song_lyrics_annotation_options),
                        Modifier.size(26.dp).symbolCutout(), tint = Color.White)
                }
            } else {
                Icon(painterResource(R.drawable.icon_ref_lyrics_translation),
                    stringResource(R.string.song_lyrics_annotation_options),
                    Modifier.size(26.dp), tint = Color.White)
            }
        }
    }
    }
    CompositionLocalProvider(LocalLiquidMenuFixedSourceLanding provides true) {
    StarsGlassMenu(expanded, { expanded = it }, 2, backdrop,
        menuWidth = 205.dp, heightOverride = 20.dp + row * 2,
        menuAnchorState = anchor, forceAboveAnchor = !tabletPane, anchorEnabled = enabled,
        targetRightInWindowPx = menuRight) { panel, close ->
        StarsDetailMenuAction(
            if (pronunciationOn) R.string.song_lyrics_hide_pronunciation else R.string.song_lyrics_show_pronunciation,
            panel, row, { close(); onPronunciation() },
            drawable = if (pronunciationOn) R.drawable.icon_ref_lyrics_hide_pronunciation else R.drawable.icon_ref_lyrics_pronunciation, enabled = pronunciationAvailable,
        )
        StarsDetailMenuAction(
            if (translationOn) R.string.song_lyrics_hide_translation else R.string.song_lyrics_show_translation,
            panel, row, { close(); onTranslation() },
            drawable = if (translationOn) R.drawable.icon_ref_lyrics_hide_translation else R.drawable.icon_ref_lyrics_show_translation, enabled = translationAvailable,
        )
    }
    }
    }
}
@Composable
private fun LyricsSlowSpinner(visible: Boolean, modifier: Modifier) {
    AnimatedVisibility(
        visible = visible, modifier = modifier,
        enter = fadeIn(tween(120)),
        exit = fadeOut(tween(LyricsLoaderExitMs)),
    ) {
        GlobalLoadingPage(Modifier.wrapContentSize(), label = null, tone = Color.White.copy(alpha = .72f))
    }
}

/** A tap in the old controls area reveals them; a swipe there still goes to RecyclerView. */
internal class PlayerLyricView(context: Context) :
    NativeLyricsView(context, theme = PlayerLyricInkTheme, applyViewportFade = true) {
    var acceptLyricsTouches = false
    var hostTouchObstruction = 0f
    var revealFromY: Float? = null
    var onReveal: (() -> Unit)? = null
    var onSwipeControls: ((collapse: Boolean) -> Unit)? = null
    var onEdgePull: ((Float) -> Unit)? = null
    var onEdgeRelease: ((Float) -> Unit)? = null

    init {
        isForceDarkAllowed = false
        reflowAnnotationsInPlace = true
        preferNarrowHostFadeLayers = true
        overScrollMode = OVER_SCROLL_ALWAYS
        edgeEffectFactory = object : EdgeEffectFactory() {
            override fun createEdgeEffect(view: RecyclerView, direction: Int): EdgeEffect =
                when (direction) {
                    DIRECTION_TOP -> LyricEdgeEffect(this@PlayerLyricView, 1f)
                    DIRECTION_BOTTOM -> LyricEdgeEffect(this@PlayerLyricView, -1f)
                    else -> super.createEdgeEffect(view, direction)
                }
        }
    }
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var revealCandidate = false
    private var downX = 0f
    private var downY = 0f
    private var lastRawY = 0f
    private val directions = LyricsScrollDirection(NavigationCompactDistance.value * resources.displayMetrics.density)

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (!acceptLyricsTouches) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (event.y >= height - hostTouchObstruction) return false
                downX = event.x
                downY = event.y
                lastRawY = event.rawY
                directions.reset()
                // Sample once on down so a row change during the press cannot change the action.
                revealCandidate = revealFromY?.let { downY >= it } == true &&
                    scrollState == SCROLL_STATE_IDLE &&
                    shouldRevealFoldedLyricControls(isFollowingLyricPlayback, canSeekFromLyricRows)
            }
            MotionEvent.ACTION_MOVE -> if (!withinSlop(event)) revealCandidate = false
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> revealCandidate = false
            MotionEvent.ACTION_UP -> {
                val reveal = onReveal?.takeIf {
                    revealCandidate && revealFromY != null && withinSlop(event) && scrollState == SCROLL_STATE_IDLE
                }
                revealCandidate = false
                if (reveal != null) {
                    val cancel = MotionEvent.obtain(event)
                    try {
                        cancel.action = MotionEvent.ACTION_CANCEL
                        super.dispatchTouchEvent(cancel)
                    } finally {
                        cancel.recycle()
                    }
                    reveal()
                    return true
                }
            }
        }
        val handled = super.dispatchTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_MOVE && event.pointerCount == 1) {
            val delta = event.rawY - lastRawY
            lastRawY = event.rawY
            if (scrollState == SCROLL_STATE_DRAGGING) {
                directions.move(delta, collapsed = revealFromY != null)?.let { onSwipeControls?.invoke(it) }
            }
        }
        return handled || (event.actionMasked == MotionEvent.ACTION_DOWN && revealCandidate)
    }

    private fun withinSlop(event: MotionEvent) =
        abs(event.x - downX) <= touchSlop && abs(event.y - downY) <= touchSlop
}

/** Feeds RecyclerView's unconsumed touch movement into the queue's Compose spring without
 * drawing Android's stretch/glow. Signed release lets RecyclerView unwind before scrolling. */
private class LyricEdgeEffect(private val view: PlayerLyricView, private val direction: Float) :
    EdgeEffect(view.context) {
    private var pull = 0f

    override fun getDistance(): Float = pull
    override fun isFinished(): Boolean = pull == 0f
    override fun draw(canvas: android.graphics.Canvas): Boolean = false

    override fun onPull(deltaDistance: Float) { onPullDistance(deltaDistance, .5f) }
    override fun onPull(deltaDistance: Float, displacement: Float) {
        onPullDistance(deltaDistance, displacement)
    }

    override fun onPullDistance(deltaDistance: Float, displacement: Float): Float {
        val old = pull
        pull = (old + deltaDistance).coerceIn(0f, 1f)
        val consumed = pull - old
        if (consumed != 0f) view.onEdgePull?.invoke(direction * consumed * view.height)
        return consumed
    }

    override fun onRelease() {
        if (pull == 0f) return
        pull = 0f
        view.onEdgeRelease?.invoke(0f)
    }

    override fun finish() = onRelease()

    override fun onAbsorb(velocity: Int) {
        pull = 0f
        view.onEdgeRelease?.invoke(direction * velocity)
    }
}

private class LyricScrollBar(private val onBrowseStateChanged: (Boolean) -> Unit) : GlasmioScrollBarController {
    private var reportedBrowsing = false


    private fun publishBrowsing() {
        val active = isScrollInProgress || progressScrubbing
        if (reportedBrowsing == active) return
        reportedBrowsing = active
        onBrowseStateChanged(active)
    }
    private var view: PlayerLyricView? = null
    private val dragMutex = MutatorMutex()
    private var nativeScrolling by mutableStateOf(false)
    private var manualSession = false
    private var progressScrubbing by mutableStateOf(false)
    private var dragging by mutableStateOf(false)
    private var requestedFraction: Float? = null
    private var rowStridePx: Int? = null
    override val isScrollInProgress: Boolean get() = !progressScrubbing && (nativeScrolling || dragging)
    override var metrics: GlasmioScrollBarMetrics? by mutableStateOf(null)
        private set

    private val onScroll = object : RecyclerView.OnScrollListener() {
        override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) = update()
        override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
            when (newState) {
                RecyclerView.SCROLL_STATE_DRAGGING -> if (!progressScrubbing) {
                    manualSession = true
                    requestedFraction = null
                    nativeScrolling = true
                }
                RecyclerView.SCROLL_STATE_IDLE -> nativeScrolling = false
            }
            publishBrowsing()
            update()
        }
    }
    private val onLayout = android.view.View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> update() }

    fun attach(view: PlayerLyricView) {
        this.view = view
        view.addOnScrollListener(onScroll)
        view.addOnLayoutChangeListener(onLayout)
    }

    fun detach(view: PlayerLyricView) {
        view.removeOnScrollListener(onScroll)
        view.removeOnLayoutChangeListener(onLayout)
        if (this.view === view) {
            this.view = null
            metrics = null
            nativeScrolling = false
            dragging = false
            progressScrubbing = false
            publishBrowsing()
        }
    }

    fun setProgressScrubActive(active: Boolean) {
        progressScrubbing = active
        if (active) {
            // Scrubbing uses the progress control, not a manual lyric browse session.
            manualSession = false
            nativeScrolling = false
            requestedFraction = null
            metrics = null
        }
        publishBrowsing()
    }

    fun hideForAutomaticFollow() {
        if (dragging || nativeScrolling || progressScrubbing) return
        manualSession = false
        requestedFraction = null
        metrics = null
    }

    fun refreshViewport() { if (metrics != null) update() }

    private fun update() {
        // RecyclerView may report old/intermediate bounds while a new row is being laid out.
        // Never feed those observations back into the handle being dragged.
        if (!manualSession || progressScrubbing || dragging || requestedFraction != null) return
        val target = view ?: return
        val layout = target.layoutManager as? LinearLayoutManager ?: return
        val first = layout.findFirstVisibleItemPosition()
        val row = layout.findViewByPosition(first)
        val count = layout.itemCount
        val canGoBack = target.canScrollVertically(-1)
        val canGoForward = target.canScrollVertically(1)
        if (row == null || count < 2 || (!canGoBack && !canGoForward)) {
            metrics = null
            return
        }
        val rowHeight = layout.getDecoratedMeasuredHeight(row).coerceAtLeast(1)
        val stride = rowStridePx ?: stableStride(target, layout, rowHeight).also { rowStridePx = it }
        val axis = track(target, count, stride)
        val pastRow = ((target.paddingTop - layout.getDecoratedTop(row)).toDouble() / rowHeight).coerceIn(0.0, 1.0)
        val fraction = when {
            !canGoBack -> 0.0
            !canGoForward -> 1.0
            else -> axis.fractionAt(first, pastRow)
        }
        val proportion = (lyricThumbViewportHeight(target.height, target.hostTouchObstruction, target.paddingTop + target.paddingBottom).toFloat() /
            (stride.toFloat() * count)).coerceIn(.04f, .85f)
        metrics = GlasmioScrollBarMetrics(fraction, proportion)
    }

    private fun stableStride(target: PlayerLyricView, layout: LinearLayoutManager, fallback: Int): Int {
        val heights = (0 until target.childCount).mapNotNull {
            target.getChildAt(it)?.let(layout::getDecoratedMeasuredHeight)?.takeIf { size -> size > 0 }
        }.sorted()
        return heights.getOrNull(heights.size / 2) ?: fallback
    }

    private fun track(target: PlayerLyricView, count: Int, stride: Int): LyricThumbTrack {
        val available = lyricThumbViewportHeight(target.height, target.hostTouchObstruction, target.paddingTop + target.paddingBottom)
        return LyricThumbTrack(count, available.toDouble() / stride)
    }

    override suspend fun drag(priority: MutatePriority, block: suspend GlasmioScrollBarDragScope.() -> Unit) {
        dragMutex.mutate(priority) {
            val target = view ?: return@mutate
            val layout = target.layoutManager as? LinearLayoutManager ?: return@mutate
            val initialMetrics = metrics ?: return@mutate
            val stride = rowStridePx ?: return@mutate
            if (layout.itemCount < 2) return@mutate
            val axis = track(target, layout.itemCount, stride)
            dragging = true
            publishBrowsing()
            manualSession = true
            target.setExternalBrowseActive(true)
            try {
                block(GlasmioScrollBarDragScope { fraction ->
                    if (!fraction.isFinite() || layout.itemCount == 0) return@GlasmioScrollBarDragScope
                    val clamped = fraction.coerceIn(0f, 1f)
                    if (requestedFraction == clamped) return@GlasmioScrollBarDragScope
                    requestedFraction = clamped
                    metrics = initialMetrics.copy(fraction = clamped.toDouble())
                    if (clamped == 1f) {
                        layout.scrollToPositionWithOffset(layout.itemCount - 1, 0)
                    } else {
                        val destination = axis.positionAt(clamped)
                        val row = destination.toInt().coerceIn(0, layout.itemCount - 1)
                        val height = layout.findViewByPosition(row)?.let(layout::getDecoratedMeasuredHeight)
                            ?.takeIf { it > 0 } ?: stride
                        val inset = ((destination - destination.toInt()) * height).roundToInt()
                        layout.scrollToPositionWithOffset(row, -inset)
                    }
                })
            } finally {
                target.setExternalBrowseActive(false)
                dragging = false
                publishBrowsing()
                // Keep the last thumb coordinate as it fades, rather than snapping back
                // to an estimate based on the newly visible variable-height rows.
                update()
            }
        }
    }
}
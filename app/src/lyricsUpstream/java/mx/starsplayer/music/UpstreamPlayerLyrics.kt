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
/** Upstream defaults, with only the host's actual content lane inset. */
internal fun playerLyricTypography(timed: Boolean, sideInset: Dp): LyricTypography =
    LyricTypography(leftContentInsetDp = sideInset.value, rightContentInsetDp = sideInset.value)

internal class PlayerLyricsWarmup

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
) { /* Upstream handles preparation; no legacy warmup. */ }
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
    val direction = LocalLayoutDirection.current
    val native = remember { arrayOfNulls<NativeLyricsView>(1) }
    val browseCallback by rememberUpdatedState(onBrowseStateChanged)
    val headerHeight = if (tabletPane) 0.dp else if (phoneLandscape) PhoneLandscapeQueueHeaderHeight else queueCoverSize
    val bodyHeight = (stablePanelHeight - headerHeight).coerceAtLeast(1.dp)
    val obstruction by rememberUpdatedState({
        with(density) { (bodyHeight - (visiblePanelHeight() - headerHeight).coerceAtLeast(0.dp)).coerceAtLeast(0.dp).toPx() }
    })
    val latestGestures by rememberUpdatedState(allowGestures)
    DisposableEffect(sheetLyricViewport) {
        sheetLyricViewport?.obstructionPx = { if (latestGestures) obstruction() else Float.POSITIVE_INFINITY }
        onDispose {
            sheetLyricViewport?.body = null
            sheetLyricViewport?.obstructionPx = { Float.POSITIVE_INFINITY }
            browseCallback(false)
        }
    }
    Column(modifier.clipToBounds()) {
        if (showHeader) {
            QueueNowPlayingHeader(song, artwork, showArtwork, enabled, onShowCover,
                modifier = headerAppearance.then(if (allowGestures) headerDragModifier else Modifier),
                trackQueue = trackQueue, onTrackSwipe = onTrackSwipe, phoneLandscape = phoneLandscape,
                titleAppearance = titleAppearance, artistMenu = artistMenu, sideInset = sideInset, actions = actions)
        } else Spacer(Modifier.height(headerHeight))
        Box(Modifier.fillMaxWidth().weight(1f).clipToBounds().onPlaced { sheetLyricViewport?.body = it },
            contentAlignment = Alignment.Center) {
            if (lyrics != null) key(song.id, lyrics) {
                var view by remember { mutableStateOf<NativeLyricsView?>(null) }
                val currentPosition by rememberUpdatedState({ readPosition() ?: Snapshot.withoutReadObservation(positionSample) })
                val latestSeek by rememberUpdatedState(onSeek)
                val latestPlaying by rememberUpdatedState(playing)
                val latestCanSeek by rememberUpdatedState(canSeek && allowGestures && lyrics.isTimed)
                val lifecycle = LocalLifecycleOwner.current.lifecycle
                val lastSeek = remember { longArrayOf(seekRevision) }
                val scrub = remember { booleanArrayOf(false) }
                val gestures = remember { QueueGestureState() }
                val gestureEnabled = rememberUpdatedState(allowGestures)
                DisposableEffect(view, lifecycle) {
                    val target = view
                    val observer = LifecycleEventObserver { _, event ->
                        when (event) {
                            Lifecycle.Event.ON_PAUSE -> target?.setMotionPaused(true)
                            Lifecycle.Event.ON_RESUME -> {
                                target?.setMotionPaused(false)
                                target?.syncPlayback(currentPosition(), latestPlaying, discontinuity = true)
                            }
                            else -> Unit
                        }
                    }
                    target?.setMotionPaused(!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
                    lifecycle.addObserver(observer)
                    onDispose { lifecycle.removeObserver(observer) }
                }
                LaunchedEffect(view) {
                    val target = view ?: return@LaunchedEffect
                    snapshotFlow { obstruction() }.collect { target.setBottomObstruction(it) }
                }
                AndroidView(
                    factory = { context ->
                        NativeLyricsView(context).apply {
                            isForceDarkAllowed = false
                            layoutDirection = if (direction == LayoutDirection.Rtl) android.view.View.LAYOUT_DIRECTION_RTL else android.view.View.LAYOUT_DIRECTION_LTR
                            setViewport(timedFocusCenter?.let { with(density) { it.toPx() } }, playerLyricTypography(lyrics.isTimed, sideInset))
                            showAnnotations(showTranslation && lyrics.hasTranslation, showPronunciation && lyrics.hasPronunciation)
                            setBottomObstruction(obstruction())
                            this.onSeek = { target ->
                                if (latestCanSeek) {
                                    val accepted = latestSeek(target)
                                    if (accepted == null) confirmSeek(currentPosition(), latestPlaying)
                                    else confirmSeek(accepted.positionMs, accepted.playing, requestedPositionMs = target)
                                } else confirmSeek(currentPosition(), latestPlaying)
                            }
                            addOnScrollListener(object : RecyclerView.OnScrollListener() {
                                override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                                    browseCallback(newState == RecyclerView.SCROLL_STATE_DRAGGING)
                                }
                            })
                            setPreparedSong(lyrics, currentPosition(), latestPlaying)
                            native[0] = this
                            view = this
                        }
                    },
                    update = { target ->
                        target.setViewport(timedFocusCenter?.let { with(density) { it.toPx() } },
                            playerLyricTypography(lyrics.isTimed, sideInset))
                        target.showAnnotations(showTranslation && lyrics.hasTranslation, showPronunciation && lyrics.hasPronunciation)
                        target.playbackPositionReader = readPosition
                        val position = positionSample()
                        val changed = seekRevision != lastSeek[0]
                        lastSeek[0] = seekRevision
                        if (scrubPositionMs != null && lyrics.isTimed) {
                            target.previewSeek(scrubPositionMs, dragging = true)
                            scrub[0] = true
                        } else if (scrub[0]) {
                            scrub[0] = false
                            target.confirmSeek(currentPosition(), playing)
                        } else target.syncPlayback(position, playing, discontinuity = changed)
                    },
                    onRelease = { target ->
                        target.playbackPositionReader = null
                        target.onSeek = null
                        target.setMotionPaused(true)
                        if (native[0] === target) native[0] = null
                        if (view === target) view = null
                        browseCallback(false)
                    },
                    modifier = Modifier.matchParentSize().padding(end = scrollbarEndSpace).queueGestures(
                        native, sheetDrag, gestures, gestureEnabled,
                        canScrollBackward = { native[0]?.canScrollVertically(-1) != false },
                        isScrolling = { native[0]?.scrollState?.let { it != RecyclerView.SCROLL_STATE_IDLE } == true }),
                )
            }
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

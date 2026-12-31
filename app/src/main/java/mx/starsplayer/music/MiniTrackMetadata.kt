package mx.starsplayer.music

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalDragOrCancellation
import androidx.compose.foundation.gestures.awaitHorizontalPointerSlopOrCancellation
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import io.github.neoruaa.glasmio.ui.measureMixedText
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.neoruaa.glasmio.core.GlasmioTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

internal enum class MiniTrackDirection(val offsetSign: Int) {
    Next(-1), Previous(1),
}

internal fun PlaybackQueue.miniTrackTarget(direction: MiniTrackDirection): PlaybackQueue? {
    val currentId = current?.id ?: return null
    val target = when (direction) {
        MiniTrackDirection.Next -> next(automatic = false)
        // The gesture previews a different track, not the current track at 0:00.
        MiniTrackDirection.Previous -> previous(positionMs = 0L)
    }
    return target?.takeIf { it.current?.id != currentId && it.current != null }
}

internal fun miniArtistShouldSlide(from: String, to: String): Boolean = from != to

internal data class MiniSwipeLanding(val outgoingId: Long, val track: DeviceSong) {
    fun applies(shownId: Long, queueId: Long?): Boolean =
        shownId == track.id || (shownId == outgoingId && queueId == track.id)
}

private val MiniTrackLeadingFade = 8.dp
private val MiniTrackTrailingFade = 12.dp
private val MiniTrackSlideGap = 20.dp

internal data class MiniTrackDrag(val outgoing: DeviceSong, val incoming: DeviceSong, val direction: MiniTrackDirection)

 // The full-player gesture spans the window while its labels remain clipped to
 // their own lane. A linear phase mapping keeps the adjacent title visible
 // throughout the gesture even when the tablet lane is much narrower.
internal fun trackSwipeRange(laneWidth: Float, windowWidth: Float, fullPlayer: Boolean): Float =
    if (fullPlayer) maxOf(laneWidth, windowWidth).coerceAtLeast(1f) else laneWidth.coerceAtLeast(1f)

internal fun trackSwipeStride(textLaneWidth: Float, leadingFade: Float, gap: Float): Float =
    (textLaneWidth - leadingFade + gap).coerceAtLeast(1f)

internal fun trackSwipeVisualOffset(distance: Float, range: Float, stride: Float): Float =
    (distance / range.coerceAtLeast(1f)).coerceIn(-1f, 1f) * stride

// A full-player title completes a slow swipe only after crossing half of the
// same window-wide travel used by its preview. A directional release fling
// uses the player's own 1000dp/s speed threshold instead of a short distance.
internal fun fullPlayerTrackSwipeShouldCommit(
    distance: Float, range: Float, releaseVelocity: Float?, fastVelocity: Float,
): Boolean {
    if (!distance.isFinite() || !range.isFinite() || range <= 0f ||
        distance == 0f || releaseVelocity == null) return false
    val forwardVelocity = if (distance < 0f) -releaseVelocity else releaseVelocity
    return abs(distance) >= range / 2f ||
        (forwardVelocity.isFinite() && forwardVelocity > fastVelocity)
}

internal fun trackSwipeRecentVelocity(velocity: Float, millisSinceMove: Long): Float =
    if (millisSinceMove in 0L until 80L && velocity.isFinite()) velocity else 0f

internal class TrackSwipeInteraction {
    internal var drag by mutableStateOf<MiniTrackDrag?>(null)
    internal var offsetX by mutableFloatStateOf(0f)
    internal var swipeLanding by mutableStateOf<MiniSwipeLanding?>(null)
    internal var settleJob: Job? = null
    internal var laneWidthPx: Float = 0f
    internal var textLaneWidthPx: Float = 0f
    internal var fullPlayerCycle: Boolean = false
}

@Composable
internal fun Modifier.trackSwipeGesture(
    interaction: TrackSwipeInteraction,
    queue: PlaybackQueue,
    enabled: Boolean,
    onSwitch: (PlaybackQueue) -> Boolean,
): Modifier {
    if (!enabled) return this
    val latestQueue by rememberUpdatedState(queue)
    val switchTrack by rememberUpdatedState(onSwitch)
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val windowInfo = LocalWindowInfo.current
    val settleSpec = androidx.compose.animation.core.CubicBezierEasing(.2f, .70f, .26f, 1f)
    return pointerInput(enabled, interaction, view) {
        if (!enabled) return@pointerInput
        var rawDistance = 0f
        var fullPlayerCycle = false
        var gestureRange = 1f
        var visualStride = 1f
        var releaseThreshold = 1f
        var ownsGesture = false
        fun finish(commit: Boolean, releaseVelocity: Float? = null) {
            val slide = interaction.drag
            val reachedRelease = if (fullPlayerCycle)
                fullPlayerTrackSwipeShouldCommit(rawDistance, gestureRange, releaseVelocity, 1000.dp.toPx())
                else abs(rawDistance) >= releaseThreshold
            val takeTrack = commit && slide != null && reachedRelease
            val end = if (takeTrack && slide != null) visualStride * slide.direction.offsetSign else 0f
            interaction.settleJob?.cancel()
            interaction.settleJob = scope.launch {
                if (!fullPlayerCycle || abs(interaction.offsetX - end) > .5f) {
                    animate(interaction.offsetX, end, animationSpec = tween(if (takeTrack) 205 else 220, easing = settleSpec)) {
                        value, _ -> interaction.offsetX = value
                    }
                } else interaction.offsetX = end
                if (takeTrack && slide != null && latestQueue.current?.id == slide.outgoing.id) {
                    latestQueue.miniTrackTarget(slide.direction)?.takeIf { it.current?.id == slide.incoming.id }?.let {
                        // The incoming text has already finished moving. Keep that exact
                        // frame as the display source across the playback-state handoff.
                        interaction.swipeLanding = MiniSwipeLanding(slide.outgoing.id, slide.incoming)
                        if (switchTrack(it)) {
                            // One tick only after the new track really became current.
                            // Respect the phone's system touch-feedback setting.
                            val effect = if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.SEGMENT_TICK
                                else HapticFeedbackConstants.CLOCK_TICK
                            view.performHapticFeedback(effect)
                        } else interaction.swipeLanding = null
                    }
                }
                interaction.drag = null
                interaction.offsetX = 0f
            }
        }
        fun startDrag() {
            ownsGesture = true
            interaction.settleJob?.cancel()
            rawDistance = 0f
            fullPlayerCycle = interaction.fullPlayerCycle
            val laneWidth = interaction.laneWidthPx.takeIf { it > 0f } ?: size.width.toFloat().coerceAtLeast(1f)
            gestureRange = trackSwipeRange(laneWidth, windowInfo.containerSize.width.toFloat(), fullPlayerCycle)
            visualStride = if (fullPlayerCycle) trackSwipeStride(
                interaction.textLaneWidthPx.takeIf { it > 0f } ?: laneWidth + MiniTrackLeadingFade.toPx(),
                MiniTrackLeadingFade.toPx(), MiniTrackSlideGap.toPx(),
            ) else laneWidth + MiniTrackSlideGap.toPx()
            releaseThreshold = (laneWidth * .27f).coerceIn(26.dp.toPx(), 64.dp.toPx())
            interaction.drag = null
            interaction.offsetX = 0f
        }
        fun dragBy(amount: Float) {
            rawDistance = (rawDistance + amount).coerceIn(-gestureRange, gestureRange)
            val direction = if (rawDistance < 0f) MiniTrackDirection.Next else MiniTrackDirection.Previous
            val from = latestQueue.current
            val to = latestQueue.miniTrackTarget(direction)?.current
            if (from != null && to != null) {
                interaction.drag = MiniTrackDrag(from, to, direction)
                interaction.offsetX = if (fullPlayerCycle)
                    trackSwipeVisualOffset(rawDistance, gestureRange, visualStride) else rawDistance
            } else {
                interaction.drag = null
                interaction.offsetX = 0f
            }
        }
        try {
            if (!interaction.fullPlayerCycle) {
                // Retain the mini-player's original detector and lane threshold.
                detectHorizontalDragGestures(
                    onDragStart = { startDrag() },
                    onHorizontalDrag = { change, amount ->
                        change.consume()
                        dragBy(amount)
                    },
                    onDragEnd = { finish(true) },
                    onDragCancel = { finish(false) },
                )
            } else awaitEachGesture {
                // Same axis/slop arbitration as detectHorizontalDragGestures;
                // retain the actual up event so a paused drag cannot count as a fling.
                val down = awaitFirstDown(requireUnconsumed = false)
                var overSlop = 0f
                val first = awaitHorizontalPointerSlopOrCancellation(down.id, down.type) { change, over ->
                    change.consume()
                    overSlop = over
                } ?: return@awaitEachGesture
                startDrag()
                val velocity = VelocityTracker()
                var lastMoveTime = first.uptimeMillis
                var velocityDistance = 0f
                if (first.id == down.id) {
                    velocity.addPosition(down.uptimeMillis, Offset.Zero)
                    velocityDistance = first.position.x - down.position.x
                }
                velocity.addPosition(first.uptimeMillis, Offset(velocityDistance, 0f))
                dragBy(overSlop)
                var pointer = first.id
                while (true) {
                    val change = awaitHorizontalDragOrCancellation(pointer)
                    if (change == null) {
                        finish(false)
                        break
                    }
                    if (change.id != pointer) {
                        pointer = change.id
                        velocity.resetTracking()
                        velocityDistance = 0f
                        velocity.addPosition(change.previousUptimeMillis, Offset.Zero)
                    }
                    if (!change.pressed) {
                        // A stationary hold longer than the same 80ms gesture
                        // window used by album dismissal has no release momentum.
                        if (change.uptimeMillis > lastMoveTime)
                            velocity.addPosition(change.uptimeMillis, Offset(velocityDistance, 0f))
                        finish(true, trackSwipeRecentVelocity(
                            velocity.calculateVelocity().x, change.uptimeMillis - lastMoveTime))
                        break
                    }
                    val amount = change.positionChange().x
                    velocityDistance += amount
                    lastMoveTime = change.uptimeMillis
                    velocity.addPosition(lastMoveTime, Offset(velocityDistance, 0f))
                    change.consume()
                    dragBy(amount)
                }
            }
        } finally {
            if (ownsGesture) {
                interaction.settleJob?.cancel()
                interaction.drag = null
                interaction.offsetX = 0f
            }
        }
    }
}

@Composable
internal fun SwipeTrackMetadata(
    song: DeviceSong,
    queue: PlaybackQueue?,
    enabled: Boolean,
    onSwitch: ((PlaybackQueue) -> Boolean)?,
    leadingInset: Dp,
    modifier: Modifier = Modifier,
    nowPlaying: Boolean = false,
    marqueeAtRest: Boolean = false,
    panelHeader: Boolean = false,
    interaction: TrackSwipeInteraction = remember { TrackSwipeInteraction() },
    listenOnText: Boolean = true,
    artistMenu: PlayerArtistMenuSpec? = null,
) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val fullPlayerCycle = nowPlaying && !LocalWideMiniMetadata.current
    SideEffect { interaction.fullPlayerCycle = fullPlayerCycle }
    val landed = interaction.swipeLanding?.takeIf { it.applies(song.id, queue?.current?.id) }
    val presented = if (landed != null && song.id != landed.track.id) landed.track else song
    LaunchedEffect(song.id, queue?.current?.id, interaction) {
        if (interaction.swipeLanding?.applies(song.id, queue?.current?.id) == false) interaction.swipeLanding = null
    }
    val hitRegion = if (listenOnText && queue != null && onSwitch != null) {
        Modifier.trackSwipeGesture(interaction, queue, enabled, onSwitch)
    } else Modifier
    var laneWidth by remember { mutableIntStateOf(0) }
    val slide = interaction.drag?.takeIf { it.outgoing.id == presented.id }
    val textWidth = laneWidth - with(density) { MiniTrackLeadingFade.roundToPx() }
    val marqueePlan = if (marqueeAtRest && slide == null)
        rememberTrackMarqueePlan(presented.title, presented.artist, nowPlaying, panelHeader, textWidth)
        else null
    val marqueeClock = rememberTrackMarqueeClock(marqueePlan, Triple(presented.id, presented.title, presented.artist))
    val usePairMarquee = marqueePlan?.sharesFadeMask == true
    Column(
        modifier.clipToBounds().onSizeChanged { size ->
            interaction.laneWidthPx = (size.width - with(density) { leadingInset.roundToPx() }).toFloat().coerceAtLeast(1f)
        }.then(hitRegion).padding(start = (leadingInset - MiniTrackLeadingFade).coerceAtLeast(0.dp)),
        verticalArrangement = Arrangement.Center,
    ) {
        // The two overflowing lines share one stationary mask and a departure
        // clock, but each travels its own width before waiting at its first pose.
        Column(Modifier.fillMaxWidth().onSizeChanged {
            laneWidth = it.width
            interaction.textLaneWidthPx = it.width.toFloat()
        }
            .then(if (usePairMarquee) Modifier.clipToBounds().miniTrackEdgeFade() else Modifier)) {
            MiniTrackLine(presented.title, title = true, settledSwipe = landed != null,
                nowPlaying = nowPlaying, panelHeader = panelHeader, marqueeTiming = marqueePlan?.title, marqueeClock = marqueeClock,
                pairedMarquee = usePairMarquee, outgoing = slide?.outgoing?.title, incoming = slide?.incoming?.title,
                direction = slide?.direction, offset = { interaction.offsetX })
            val artistSlide = slide?.takeIf { miniArtistShouldSlide(it.outgoing.artist, it.incoming.artist) }
            val artistOrigin = remember(presented.id) { arrayOfNulls<Offset>(1) }
            val artistWidth = if (artistMenu != null) {
                val measurer = rememberTextMeasurer()
                val style = trackLineStyle(false, nowPlaying, panelHeader)
                remember(measurer, presented.artist, style) { measureTrackLineWidth(measurer, presented.artist, style) }
            } else 0
            val artistLine: @Composable (Modifier) -> Unit = { artistModifier ->
                val sourceModifier = if (artistMenu != null) Modifier.onGloballyPositioned { coordinates ->
                    // Use the visible text, not the full-width swipe lane or its right edge.
                    val leading = with(density) { MiniTrackLeadingFade.toPx() }
                    val y = coordinates.size.height / 2f
                    artistOrigin[0] = trackArtistMenuOrigin(coordinates.boundsInWindow(),
                        coordinates.localToWindow(Offset(leading, y)),
                        coordinates.localToWindow(Offset(leading + artistWidth, y)))
                } else Modifier
                MiniTrackLine(presented.artist, title = false, settledSwipe = landed != null,
                    nowPlaying = nowPlaying, panelHeader = panelHeader, marqueeTiming = marqueePlan?.artist, marqueeClock = marqueeClock,
                    pairedMarquee = usePairMarquee, outgoing = artistSlide?.outgoing?.artist, incoming = artistSlide?.incoming?.artist,
                    direction = artistSlide?.direction, offset = { interaction.offsetX }, modifier = artistModifier.then(sourceModifier))
            }
            // The visible artist belongs to the same layout and motion as the title.
            // The popup anchor is a hit target over it, never a second text layout
            // whose measurement or menu lifecycle can shift the artist separately.
            Box(Modifier.fillMaxWidth()) {
                artistLine(Modifier)
                if (artistMenu != null) key(presented.id) {
                    Box(Modifier.matchParentSize()) {
                        PlayerArtistNavigationMenu(presented, artistMenu.copy(enabled = artistMenu.enabled && slide == null),
                            animationOrigin = { artistOrigin[0] },
                            anchor = { anchorModifier -> Box(Modifier.fillMaxSize().then(anchorModifier)) })
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniTrackLine(
    text: String,
    title: Boolean,
    settledSwipe: Boolean,
    nowPlaying: Boolean,
    panelHeader: Boolean,
    marqueeTiming: TrackMarqueeTiming?,
    marqueeClock: State<Float>,
    pairedMarquee: Boolean,
    outgoing: String?,
    incoming: String?,
    direction: MiniTrackDirection?,
    offset: () -> Float,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxWidth().clipToBounds()
        .then(if (pairedMarquee) Modifier else Modifier.miniTrackEdgeFade())) {
        // Prepare the ordinary-change buffer offscreen. The final swipe frame renders
        // directly, so an interrupted/snap crossfade cannot reveal the previous line
        // or a blank frame when the gesture layer is removed.
        val hideCrossfade = direction != null || settledSwipe
        AnimatedContent(text, modifier = Modifier.fillMaxWidth()
            .then(if (hideCrossfade) Modifier.clearAndSetSemantics { } else Modifier)
            .graphicsLayer { alpha = if (hideCrossfade) 0f else 1f },
            transitionSpec = {
                if (settledSwipe) fadeIn(snap()).togetherWith(fadeOut(snap()))
                else fadeIn(tween(200)).togetherWith(fadeOut(tween(150)))
            }, label = if (title) "Track title" else "Track artist",
        ) {
            MiniTrackLineText(it, title, nowPlaying, panelHeader,
                marqueeTiming = marqueeTiming?.takeIf { _ -> !hideCrossfade && it == text }, marqueeClock = marqueeClock)
        }
        if (settledSwipe && direction == null) {
            MiniTrackLineText(text, title, nowPlaying, panelHeader, marqueeTiming = marqueeTiming, marqueeClock = marqueeClock)
        }
        if (direction != null && outgoing != null && incoming != null) {
            MiniTrackLineText(outgoing, title, nowPlaying, panelHeader,
                modifier = Modifier.graphicsLayer { translationX = offset() })
            MiniTrackLineText(incoming, title, nowPlaying, panelHeader, modifier = Modifier.graphicsLayer {
                val spacing = trackSwipeStride(size.width, MiniTrackLeadingFade.toPx(), MiniTrackSlideGap.toPx())
                translationX = offset() - direction.offsetSign * spacing
            })
        }
    }
}

// Mask the stationary lane itself, so both titles disappear at the same edges
// regardless of how long the individual titles are or which way they move.
private fun Modifier.miniTrackEdgeFade(): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithCache {
            val width = size.width.coerceAtLeast(1f)
            val left = MiniTrackLeadingFade.toPx().coerceAtMost(width / 2) / width
            val right = 1f - MiniTrackTrailingFade.toPx().coerceAtMost(width / 2) / width
            val mask = Brush.horizontalGradient(
                0f to Color.Transparent, left to Color.Black,
                right to Color.Black, 1f to Color.Transparent, endX = width,
            )
            onDrawWithContent {
                drawContent()
                drawRect(mask, blendMode = BlendMode.DstIn)
            }
        }

// The fixed lane handles the edges beside the cover/transport. This second,
// local mask travels with a long label, so its own clipped end never appears as
// a hard line when the label moves away from the fixed right edge.
private fun Modifier.fadedTrackOverflow() = graphicsLayer {
    compositingStrategy = CompositingStrategy.Offscreen
}.drawWithCache {
    val end = size.width.coerceAtLeast(1f)
    val start = (end - MiniTrackTrailingFade.toPx()).coerceAtLeast(0f)
    val mask = Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = start, endX = end)
    onDrawWithContent {
        drawContent()
        drawRect(mask, blendMode = BlendMode.DstIn)
    }
}

@Composable
internal fun MiniTrackLineText(
    text: String,
    title: Boolean,
    nowPlaying: Boolean,
    panelHeader: Boolean,
    modifier: Modifier = Modifier,
    marqueeTiming: TrackMarqueeTiming? = null,
    marqueeClock: State<Float>? = null,
) {
    val fullPlayerInk = nowPlaying && !LocalWideMiniMetadata.current
    val ink = if (fullPlayerInk) Color.White else GlasmioTheme.colors.content
    val marquee = marqueeTiming != null && marqueeClock != null
    var overflows by remember(text, marquee) { mutableStateOf(false) }
    val style = trackLineStyle(title, nowPlaying, panelHeader)
    MixedMusicText(text, modifier = modifier.fillMaxWidth()
        // Marquee clips its own viewport. Keep the existing leading gutter
        // inside it, so moving ink can travel into the stationary outer edge mask.
        // At rest the gutter is empty and the first glyph remains on the same left edge.
        .then(if (marqueeTiming != null && marqueeClock != null)
            Modifier.trackMarquee(marqueeTiming, marqueeClock) else Modifier)
        .padding(start = MiniTrackLeadingFade)
        .then(if (overflows && !marquee) Modifier.fadedTrackOverflow() else Modifier),
        style = style,
        color = if (title) ink else ink.copy(alpha = ink.alpha * if (fullPlayerInk) .65f else .84f),
        maxLines = 1, softWrap = false,
        onTextLayout = { overflows = it.didOverflowWidth },
    )
}

internal fun trackArtistMenuOrigin(visible: Rect, textStart: Offset, textEnd: Offset): Offset? {
    if (visible.isEmpty || !textStart.x.isFinite() || !textStart.y.isFinite() || !textEnd.x.isFinite()) return null
    val left = minOf(textStart.x, textEnd.x).coerceIn(visible.left, visible.right)
    val right = maxOf(textStart.x, textEnd.x).coerceIn(visible.left, visible.right)
    return Offset((left + right) / 2f, textStart.y.coerceIn(visible.top, visible.bottom))
}

private fun measureTrackLineWidth(measurer: TextMeasurer, text: String, style: TextStyle): Int =
    measurer.measureMixedText(text, style = style, softWrap = false, maxLines = 1).size.width

@Composable
private fun rememberTrackMarqueePlan(
    title: String,
    artist: String,
    nowPlaying: Boolean,
    panelHeader: Boolean,
    available: Int,
): TrackMarqueePlan {
    val measurer = rememberTextMeasurer()
    val titleStyle = trackLineStyle(true, nowPlaying, panelHeader)
    val artistStyle = trackLineStyle(false, nowPlaying, panelHeader)
    val titleWidth = remember(measurer, title, titleStyle) { measureTrackLineWidth(measurer, title, titleStyle) }
    val artistWidth = remember(measurer, artist, artistStyle) { measureTrackLineWidth(measurer, artist, artistStyle) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    return with(density) {
        val gutter = MiniTrackLeadingFade.roundToPx()
        val cruise = 30.dp.toPx()
        TrackMarqueePlan(
            trackMarqueeTiming(titleWidth, available, gutter, titleStyle.fontSize.toPx(), cruise),
            trackMarqueeTiming(artistWidth, available, gutter, artistStyle.fontSize.toPx(), cruise),
        )
    }
}

@Composable
internal fun trackLineStyle(title: Boolean, nowPlaying: Boolean, panelHeader: Boolean): TextStyle =
    if (nowPlaying) LocalTextStyle.current.copy(
        fontSize = if (panelHeader) (if (title) 14.sp else 13.sp) else LocalTabletPortraitPlayerMetrics.current?.let { if (title) it.titleFont else it.artistFont } ?: 16.sp,
        lineHeight = if (panelHeader) (if (title) 18.sp else 16.sp) else LocalTabletPortraitPlayerMetrics.current?.let { if (title) it.titleLine else it.artistLine } ?: LocalTextStyle.current.lineHeight,
        fontWeight = if (title) FontWeight(750) else FontWeight.Normal,
    ) else TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = if (title) FontWeight.Bold else FontWeight.Normal,
        fontSize = if (title) 12.sp else 11.sp,
        lineHeight = if (title) 14.sp else 13.sp,
        letterSpacing = 0.sp,
        platformStyle = PlatformTextStyle(includeFontPadding = false),
    )

internal val LocalWideMiniMetadata = androidx.compose.runtime.compositionLocalOf { false }

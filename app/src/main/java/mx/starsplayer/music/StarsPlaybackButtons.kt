package mx.starsplayer.music

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import io.github.neoruaa.glasmio.ui.GlasmioMixedText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.icons.SfIcon

@Composable
internal fun StarsPlayPauseButton(
    playing: Boolean, scale: State<Float>, mini: Boolean, modifier: Modifier,
    enabled: Boolean, onClick: () -> Unit, expandedSize: Dp = 0.dp,
) = Box(
    modifier = if (mini && !enabled) modifier else modifier.starsButtonAction(enabled, feedback = false, role = null, onClick = onClick),
    contentAlignment = Alignment.Center,
) {
    PlayerPlayPauseIcon(playing, scale, mini, expandedSize)
}

@Composable
internal fun StarsSkipButton(
    progress: State<Float>, size: Dp, tint: Color, modifier: Modifier,
    enabled: Boolean, onClick: () -> Unit, mirrored: Boolean = false,
    contentFrame: Modifier? = null,
    passThroughWhenDisabled: Boolean = false,
) = Box(
    modifier = if (passThroughWhenDisabled && !enabled) modifier else modifier.starsButtonAction(enabled, feedback = false, role = null, onClick = onClick),
    contentAlignment = Alignment.Center,
) {
    if (contentFrame == null) MiniNextIcon(progress, size, mirrored, tint)
    else Box(contentFrame, contentAlignment = Alignment.Center) { MiniNextIcon(progress, size, mirrored, tint) }
}

/** The mini strip shares transport and metadata components with the player shell, not its navigation policy. */
@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
internal fun StarsMiniPlayerContent(
    modifier: Modifier,
    song: DeviceSong?,
    queue: PlaybackQueue,
    playing: Boolean,
    enabled: Boolean,
    nextEnabled: Boolean,
    height: Dp,
    coverSize: Dp,
    coverStart: Dp,
    playScale: State<Float>,
    skipProgress: State<Float>,
    compactProgress: State<Float>,
    opacity: () -> Float,
    onOpen: () -> Unit,
    onTogglePlayback: () -> Unit,
    onSkipForward: () -> Unit,
    onSwitch: (PlaybackQueue) -> Boolean,
    onContextMenu: ((DeviceSong, ContextMenuPreview) -> Unit)? = null,
    previewSource: ContextPreviewSource? = null,
) {
    val source = previewSource ?: remember(song?.id) { ContextPreviewSource() }
    // The resident mini lane becomes transparent during player expansion;
    // disabled clickables still participate in sibling hit testing, so remove
    // the hit nodes rather than just disabling them.
    val openTarget = if (!enabled) Modifier else if (song != null && onContextMenu != null)
        Modifier.combinedClickable(enabled = enabled, interactionSource = null, indication = null, onClick = onOpen, onLongClick = {
            source.songPreview(song, kind = ContextPreviewKind.Mini, sourceArtSize = coverSize,
                sourceInset = coverStart, miniPlaying = playing, miniHasNext = nextEnabled)?.let { onContextMenu(song, it) }
        }) else Modifier.starsButtonAction(enabled, feedback = false, role = null, onClick = onOpen)
    Row(modifier.then(if (previewSource == null && enabled) Modifier.contextPreviewSource(source) else Modifier).padding(start = coverStart, end = 8.dp).graphicsLayer { alpha = opacity() },
        verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).height(height).then(openTarget),
            verticalAlignment = Alignment.CenterVertically) {
            if (song == null) {
                Spacer(Modifier.width(coverSize))
                Text(stringResource(R.string.player_not_playing),
                    modifier = Modifier.weight(1f).padding(start = 8.dp),
                    fontWeight = FontWeight.Bold, fontSize = 12.sp,
                    style = GlasmioTheme.typography.bodySmall, maxLines = 1)
            } else SwipeTrackMetadata(
                song = song, queue = queue, enabled = enabled, onSwitch = onSwitch,
                leadingInset = coverSize + 10.dp, modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }
        StarsPlayPauseButton(playing, playScale, mini = true,
            modifier = Modifier.width(40.dp).height(height), enabled = enabled, onClick = onTogglePlayback)
        fun nextVisibility() = (1f - compactProgress.value).coerceIn(0f, 1f)
        val showNext by remember(compactProgress) { derivedStateOf { nextVisibility() > 0f } }
        // Only the shrinking slot is clickable; its icon keeps the original full-size face.
        if (showNext) StarsSkipButton(
            progress = skipProgress, size = if (song == null) 24.dp else 26.dp,
            tint = if (song == null) GlasmioTheme.colors.content.copy(alpha = .25f) else GlasmioTheme.colors.content,
            modifier = Modifier.chromeWidth { 40.dp * nextVisibility() }.height(height),
            enabled = nextEnabled, onClick = onSkipForward, passThroughWhenDisabled = !enabled,
            contentFrame = Modifier.requiredSize(40.dp).graphicsLayer {
                val visibleFraction = nextVisibility()
                alpha = visibleFraction
                scaleX = .82f + .18f * visibleFraction
                scaleY = scaleX
            },
        )
    }
}

private val PlayPauseFadeIn = tween<Float>(220, delayMillis = 20)
private val PlayPauseFadeOut = tween<Float>(80)

@Composable
private fun PlayerPlayPauseIcon(
    playing: Boolean, scale: State<Float>, mini: Boolean, expandedSize: Dp = 0.dp,
) {
    AnimatedContent(
        targetState = playing,
        transitionSpec = { fadeIn(PlayPauseFadeIn).togetherWith(fadeOut(PlayPauseFadeOut)) },
        label = if (mini) "miniPlayPauseIcon" else "playerPlayPauseIcon",
        modifier = Modifier.graphicsLayer { scaleX = scale.value; scaleY = scale.value },
    ) { active ->
        SfIcon(
            if (active) "pause.fill" else "play.fill",
            contentDescription = stringResource(if (active) R.string.player_pause else R.string.player_play),
            size = if (!mini || expandedSize > 0.dp) expandedSize else if (active) 18.dp else 16.dp,
            tint = if (mini) io.github.neoruaa.glasmio.icons.LocalGlasmioIconTint.current() else Color.White,
            weight = if (mini) FontWeight.SemiBold else null,
            modifier = Modifier.offset(x = if (active) 0.dp else if (mini) 1.dp else 2.dp),
        )
    }
}

// Shared 520 ms interpolation table. Placement and alpha are read by the layers,
// so a skip frame does not recompose the mini strip or the transport row.
private val SkipGlyphSamples = arrayOf(
    floatArrayOf(0f, -0.5f, 0f, 0f, 0f, 1f, 1f, 1f, 1f, 1f),
    floatArrayOf(0.1923f, -0.154f, 0.525f, 0.84f, 0.561f, 0.9f, 1f, 1.36f, 0f, 0f),
    floatArrayOf(0.3846f, 0.049f, 0.875f, 0.99f, 0.922f, 0.9f, 1f, 1.36f, 0f, 0f),
    floatArrayOf(0.5f, 0.069f, 1f, 1f, 1.031f, 0.95f, 1f, 1.36f, 0f, 0f),
    floatArrayOf(1f, 0f, 1f, 1f, 1f, 1f, 1f, 1.36f, 0f, 0f),
)

@Composable
internal fun MiniNextIcon(progress: State<Float>, size: Dp = 26.dp, mirrored: Boolean = false, tint: Color = GlasmioTheme.colors.content) {
    // The third triangle is transparent after the first keyframe segment.
    val thirdVisible by remember(progress) { derivedStateOf { progress.value < SkipGlyphSamples[1][0] } }
    Box(Modifier.size(size).graphicsLayer { scaleX = if (mirrored) -1f else 1f }, contentAlignment = Alignment.Center) {
        repeat(if (thirdVisible) 3 else 2) { index ->
            SfIcon("play.fill", contentDescription = if (index == 0) stringResource(if (mirrored) R.string.player_previous else R.string.player_next) else null,
                size = size * (24.75f / 44f), tint = tint, weight = if (size == 26.dp) FontWeight.SemiBold else FontWeight.Normal,
                modifier = Modifier.graphicsLayer {
                    val p = progress.value.coerceIn(0f, 1f)
                    var end = 1
                    while (p > SkipGlyphSamples[end][0]) end++
                    val before = SkipGlyphSamples[end - 1]
                    val after = SkipGlyphSamples[end]
                    val fraction = ((p - before[0]) / (after[0] - before[0])).coerceIn(0f, 1f)
                    val element = 1 + index * 3
                    val position = before[element] + (after[element] - before[element]) * fraction
                    val scale = before[element + 1] + (after[element + 1] - before[element + 1]) * fraction
                    translationX = (position - 0.5f) * (size * (19.32f / 44f)).toPx()
                    scaleX = scale; scaleY = scale
                    alpha = before[element + 2] + (after[element + 2] - before[element + 2]) * fraction
                })
        }
    }
}



/** The tablet's wide strip preserves the same glass shell and action components. */
internal fun tabletMiniWidth(available: Dp, safeSide: Dp = 0.dp): Dp =
    minOf(720.dp, (available - safeSide * 2) * .846f, available - 48.dp - safeSide * 2).coerceAtLeast(140.dp)

internal class TabletMiniGeometry(
    private val closedWidth: Dp, private val openedWidth: Dp = closedWidth,
    private val sidebarProgress: () -> Float = { 0f },
) {
    private fun full(width: Dp): Boolean = width >= (32f + 204f + (44f * 5f + 48f * 3f) * .85f).dp
    private val progress: Float get() = sidebarProgress().coerceIn(0f, 1f)
    val width: Dp get() = closedWidth + (openedWidth - closedWidth) * progress
    // Keep one copy of every control and continuously remove the space of only
    // the optional modes/detail buttons. The physical transport, cover and track
    // therefore move with the same reversible sidebar spring as the outside glass.
    val controlsVisibility: Float get() {
        val start = if (full(closedWidth)) 1f else 0f
        val end = if (full(openedWidth)) 1f else 0f
        return start + (end - start) * progress
    }
    val modes: Boolean get() = controlsVisibility > .999f
    val detailTools: Boolean get() = modes
    val toolCount: Int get() = if (detailTools) 3 else 1
    val transportCount: Int get() = if (modes) 5 else 3
    private val fit: Float get() {
        val v = controlsVisibility
        return ((width.value - 32f - (156f + 48f * v)) /
            (44f * (3f + 2f * v) + 48f * (1f + 2f * v))).coerceIn(.75f, 1f)
    }
    val transport: Dp get() = 44.dp * fit
    val tool: Dp get() = 48.dp * fit
    val optionalTransport: Dp get() = transport * controlsVisibility
    val optionalTool: Dp get() = tool * controlsVisibility
    val cover = 46.dp
    val coverStart: Dp get() = 12.dp + transport * 3 + optionalTransport * 2 + 8.dp
}
internal class TabletMiniActions(
    val open: () -> Unit, val play: () -> Unit, val previous: () -> Unit, val next: () -> Unit,
    val shuffle: () -> Unit, val repeat: () -> Unit, val lyrics: () -> Unit, val queue: () -> Unit,
    val switch: (PlaybackQueue) -> Boolean,
    val context: (DeviceSong, ContextMenuPreview) -> Unit,
)

@Composable
internal fun StarsWideMode(symbol: String, label: Int, selected: Boolean, enabled: Boolean,
                           tint: Color, modifier: Modifier, selectedTint: Color = tint, interactionEnabled: Boolean = enabled, onClick: () -> Unit) {
    Box(modifier.then(if (interactionEnabled) Modifier.starsButtonAction(interactionEnabled, feedback = false, role = null, onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center) {
        val ink = (if (selected && enabled) selectedTint else tint).copy(alpha = if (!enabled) .22f else if (selected) 1f else .55f)
        SfIcon(symbol, contentDescription = stringResource(label), tint = ink, size = 22.dp,
            weight = if (selected) FontWeight.Bold else FontWeight.Medium)
    }
}

@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
internal fun StarsTabletMiniPlayerContent(
    modifier: Modifier, geometry: TabletMiniGeometry, song: DeviceSong?, queue: PlaybackQueue,
    playing: Boolean, enabled: Boolean, canLyrics: Boolean, height: Dp,
    playScale: State<Float>, previousProgress: State<Float>, nextProgress: State<Float>, opacity: () -> Float,
    actions: TabletMiniActions, source: ContextPreviewSource,
    more: @Composable (Dp) -> Unit,
) {
    val tint = GlasmioTheme.colors.content
    val active = enabled && song != null
    val modeEnabled = active && !queue.isRadio
    val repeatOne = queue.repeat == QueueRepeat.One
    val transportTarget = Modifier.width(geometry.transport).height(height)
    val extraVisibility = geometry.controlsVisibility
    val extrasInteractive = enabled && extraVisibility >= .999f
    fun extraTarget(width: Dp) = Modifier.width(width).height(height).clipToBounds()
        .graphicsLayer { alpha = geometry.controlsVisibility }
        .then(if (extrasInteractive) Modifier else Modifier.clearAndSetSemantics { hideFromAccessibility() })
    val modeTarget = extraTarget(geometry.optionalTransport)
    val toolbarTarget = extraTarget(geometry.optionalTool)
    Row(modifier.padding(start = 12.dp, end = 20.dp).graphicsLayer { alpha = opacity() },
        verticalAlignment = Alignment.CenterVertically) {
        if (extraVisibility > 0f) StarsWideMode(PlaybackShuffleSymbol, R.string.queue_shuffle, queue.shuffle,
            modeEnabled, tint, modeTarget, GlasmioTheme.colors.accent, extrasInteractive && modeEnabled, actions.shuffle)
        StarsSkipButton(previousProgress, 24.dp, tint.copy(alpha = if (active) 1f else .25f), transportTarget,
            active, actions.previous, mirrored = true, passThroughWhenDisabled = !enabled)
        StarsPlayPauseButton(playing, playScale, true, transportTarget, active, actions.play, expandedSize = 24.dp)
        StarsSkipButton(nextProgress, 24.dp, tint.copy(alpha = if (active) 1f else .25f), transportTarget,
            active, actions.next, passThroughWhenDisabled = !enabled)
        if (extraVisibility > 0f) StarsWideMode(if (repeatOne) "repeat.1" else "repeat",
            if (repeatOne) R.string.queue_repeat_one else R.string.queue_repeat, queue.repeat != QueueRepeat.Off,
            modeEnabled, tint, modeTarget, GlasmioTheme.colors.accent, extrasInteractive && modeEnabled, actions.repeat)
        val openTarget = if (!enabled) Modifier else if (song != null) Modifier.combinedClickable(
            interactionSource = null, indication = null, onClick = actions.open, onLongClick = {
                source.songPreview(song, kind = ContextPreviewKind.Mini, sourceArtSize = geometry.cover,
                    sourceInset = geometry.coverStart, miniPlaying = playing, miniHasNext = true)?.let { actions.context(song, it) }
            }) else Modifier.starsButtonAction(enabled, feedback = false, role = null, onClick = actions.open)
        Row(Modifier.weight(1f).padding(start = 8.dp, end = 8.dp).height(height).then(openTarget),
            verticalAlignment = Alignment.CenterVertically) {
            if (song == null) {
                Spacer(Modifier.width(geometry.cover))
                Text(stringResource(R.string.player_not_playing), modifier = Modifier.weight(1f).padding(start = 8.dp),
                    fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
            } else CompositionLocalProvider(LocalWideMiniMetadata provides true) { SwipeTrackMetadata(song = song, queue = queue, enabled = enabled, onSwitch = actions.switch,
                leadingInset = geometry.cover + 8.dp, modifier = Modifier.weight(1f).fillMaxHeight(),
                nowPlaying = true, panelHeader = true, marqueeAtRest = enabled) }
        }
        more(geometry.tool)
        if (extraVisibility > 0f) {
            TabletMiniTool("quote.bubble", R.string.player_lyrics, canLyrics && active, tint, toolbarTarget, extrasInteractive && canLyrics && active, actions.lyrics)
            TabletMiniTool("list.bullet", R.string.show_playback_queue, enabled, tint, toolbarTarget, extrasInteractive, actions.queue)
        }
    }
}

@Composable
private fun TabletMiniTool(symbol: String, label: Int, enabled: Boolean, tint: Color, modifier: Modifier, interactionEnabled: Boolean = enabled, onClick: () -> Unit) {
    Box(modifier.then(if (interactionEnabled) Modifier.starsButtonAction(interactionEnabled, feedback = false, role = null, onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center) {
        SfIcon(symbol, contentDescription = stringResource(label), tint = tint.copy(alpha = if (enabled) 1f else .25f), size = 23.dp)
    }
}
@Composable
internal fun RowScope.StarsTabletTransportMode(
    symbol: String, label: Int, selected: Boolean, enabled: Boolean,
    songWidth: Dp, height: Dp, leading: Boolean, onClick: () -> Unit,
) {
    Box(Modifier.weight(1f).height(height), contentAlignment = Alignment.Center) {
        val shift = tabletTransportModeOffset(songWidth)
        StarsWideMode(symbol, label, selected, enabled, Color.White,
            Modifier.absoluteOffset(x = if (leading) shift else -shift)
                .width(minOf(48.dp, songWidth / 5)).height(height), onClick = onClick)
    }
}
package mx.starsplayer.music

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.*
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import io.github.neoruaa.glasmio.ui.GlasmioMixedText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.neoruaa.glasmio.icons.GlasmioVolumeWaveIcon
import io.github.neoruaa.glasmio.icons.SfIcon
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToLong

internal const val PlaybackSampleMillis = 250
private val trackSpring = spring<Float>(dampingRatio = 0.78f, stiffness = 390f, visibilityThreshold = 0.001f)

@Composable
private fun trackExpansion(pressed: Boolean): Float {
    val expansion by animateFloatAsState(if (pressed) 1f else 0f, trackSpring, label = "trackExpansion")
    return expansion
}

@Composable
internal fun PlayerProgressControl(
    positionMs: Long, durationMs: Long, playing: Boolean, enabled: Boolean, idle: Boolean,
    onSeek: (Long) -> Unit,
    onScrub: (Long?) -> Unit = {},
    readPlaybackPosition: (() -> Long)? = null,
    quality: PlaybackAudioQuality? = null,
    smartMixActive: Boolean = false,
    transitionStyle: SongTransitionStyle = SongTransitionStyle.Automatic,
    trackKey: Long? = null,
    onQualityClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val portraitMetrics = LocalTabletPortraitPlayerMetrics.current
    val controlScale = portraitMetrics?.scale ?: 1f
    var drag by remember(trackKey) { mutableStateOf<Float?>(null) }
    val press = remember(trackKey) { mutableStateOf(false) }
    val expansion = trackExpansion(press.value)
    val position = drag?.let { (it * durationMs).roundToLong() } ?: positionMs
    val shown = position.coerceIn(0L, durationMs)
    val fraction = drag ?: (shown.toFloat() / durationMs.coerceAtLeast(1L))
    // The text only needs a quarter-second sample. The moving edge follows
    // the actual media clock in draw phase, not queued 250 ms tweens that
    // can stop briefly when composition or their target update is delayed.
    val liveEdge = remember(trackKey) { mutableFloatStateOf(fraction) }
    val latestPositionReader by rememberUpdatedState(readPlaybackPosition)
    val readLiveEdge = playing && enabled && !idle && drag == null && readPlaybackPosition != null
    LaunchedEffect(readLiveEdge, trackKey, durationMs) {
        if (readLiveEdge) {
            while (true) {
                withFrameNanos {
                    latestPositionReader?.invoke()?.let { actual ->
                        liveEdge.floatValue = playbackProgressFraction(actual, durationMs)
                    }
                }
            }
        }
    }
    // Move the seek track and its readouts as a single measured control.
    Column(modifier.fillMaxWidth()) {
        key(trackKey) {
            PlayerSeekTrack(
                fraction = fraction, enabled = enabled, expansion = expansion, press = press,
                advancing = playing && drag == null, cleared = drag == null && positionMs == 0L && !readLiveEdge,
                liveFraction = liveEdge.takeIf { readLiveEdge },
                modifier = Modifier.fillMaxWidth().height(portraitMetrics?.seekTouch ?: 20.dp),
                onDrag = {
                    drag = it?.coerceIn(0f, 1f)
                    onScrub(drag?.let { fraction -> (fraction * durationMs).roundToLong().coerceIn(0L, durationMs) })
                },
                onCommit = { onSeek((it * durationMs).roundToLong().coerceIn(0L, durationMs)) },
            )
        }
        val labelStyle = TextStyle(
            color = Color.White.copy(alpha = (0.45f + 0.55f * expansion).coerceIn(0f, 1f)),
            fontSize = 11.sp * controlScale, fontWeight = FontWeight.Medium,
            fontFamily = FontFamily.SansSerif, fontFeatureSettings = "tnum",
        )
        val drop = 3.dp * expansion
        Box(
            Modifier.fillMaxWidth().heightIn(min = portraitMetrics?.progressLabelHeight ?: 16.dp).offset(y = drop),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val shift = 8.dp * expansion
                Text(if (idle) "--:--" else formatPlayerTime(shown), Modifier.offset(x = -shift), style = labelStyle)
                Text(if (idle) "--:--" else "-" + formatPlayerTime(durationMs - shown), Modifier.offset(x = shift), style = labelStyle)
            }
            val tier = quality.takeUnless { idle }
            val mix = smartMixActive && !idle
            // Time-label geometry is fixed; crossfade only when the actual quality tier changes.
            Box(Modifier.matchParentSize().padding(horizontal = 60.dp), contentAlignment = Alignment.Center) {
                AnimatedContent(
                    targetState = (if (mix) null else tier) to transitionStyle.takeIf { mix },
                    modifier = Modifier.wrapContentHeight(unbounded = true),
                    contentAlignment = Alignment.Center,
                    transitionSpec = { fadeIn(tween(175)).togetherWith(fadeOut(tween(112))).using(null) },
                    label = "playback-audio-quality",
                ) { status ->
                    val displayed = status.first
                    if (status.second != null) {
                        SmartMixShimmerLabel(if (status.second == SongTransitionStyle.Automatic)
                            R.string.playback_smart_mix else R.string.song_transition_crossfade)
                    } else if (displayed != null) {
                        val badgeColor = Color.White.copy(alpha = .64f)
                        val shape = RoundedCornerShape(5.dp)
                        val click = onQualityClick
                        Row(
                            modifier = Modifier.testTag("playback-quality-badge").heightIn(min = portraitMetrics?.progressLabelHeight ?: 16.dp)
                                .clip(shape).background(Color.White.copy(alpha = .10f))
                                .then(if (click != null && displayed == tier && !mix) Modifier.clickable(
                                    role = Role.Button, interactionSource = null,
                                    indication = null, onClick = click,
                                ) else Modifier)
                                .padding(horizontal = 5.dp, vertical = 1.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_playback_lossless), contentDescription = null,
                                modifier = Modifier.size(13.dp * controlScale, 11.5.dp * controlScale), tint = badgeColor,
                            )
                            Text(
                                audioQualityName(displayed), color = badgeColor, fontSize = 10.sp * controlScale,
                                lineHeight = 12.sp * controlScale, fontWeight = FontWeight.Medium,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SmartMixShimmerLabel(labelRes: Int) {
    val label = stringResource(labelRes)
    val controlScale = LocalTabletPortraitPlayerMetrics.current?.scale ?: 1f
    val transition = rememberInfiniteTransition(label = "smart-mix-shimmer")
    val phase = transition.animateFloat(0f, 1f,
        infiniteRepeatable(tween(1650, easing = LinearEasing), RepeatMode.Restart), label = "shimmer-phase")
    // A narrow highlight moves across the letters. The same envelope makes the
    // highlighted characters gently enlarge; their baselines never move.
    Row(Modifier.testTag("playback-smart-mix").semantics(mergeDescendants = true) { }
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val width = size.width.coerceAtLeast(1f)
            val center = (-.32f + phase.value * 1.64f) * width
            val band = (width / label.length.coerceAtLeast(1)) * 1.15f
            // Tint only the glyph pixels, not their surrounding rectangle.
            drawRect(brush = Brush.horizontalGradient(
                colors = listOf(Color.White.copy(alpha=.48f), Color.White.copy(alpha=.68f),
                    Color.White.copy(alpha=.96f), Color.White.copy(alpha=.68f), Color.White.copy(alpha=.48f)),
                startX = center-band, endX=center+band,
            ), blendMode=BlendMode.SrcIn)
        }.padding(horizontal=2.dp, vertical=1.dp),
        verticalAlignment = Alignment.CenterVertically) {
        label.forEachIndexed { index, character ->
            Text(character.toString(), color = Color.White, fontSize = 10.sp * controlScale,
                lineHeight = 12.sp * controlScale, fontWeight = FontWeight.Medium,
                modifier = Modifier.graphicsLayer {
                    val center = (-.32f + phase.value * 1.64f)*label.length - .5f
                    val distance = (index-center)/.72f
                    val light = kotlin.math.exp(-distance*distance*.5f)
                    val scale = 1f + light*.075f
                    scaleX = scale
                    scaleY = scale
                })
        }
    }
}
internal enum class PlayerTrackGestureDirection { Undecided, Horizontal, Vertical }

internal fun playerTrackGestureDirection(dx: Float, dy: Float, slop: Float): PlayerTrackGestureDirection {
    val x = abs(dx)
    val y = abs(dy)
    if (maxOf(x, y) <= slop) return PlayerTrackGestureDirection.Undecided
    return if (x > y) PlayerTrackGestureDirection.Horizontal else PlayerTrackGestureDirection.Vertical
}

// Pointer coordinates stay in the resting track, even as its drawing stretches under the finger.
@Composable
private fun PlayerSeekTrack(
    fraction: Float, enabled: Boolean, expansion: Float, press: MutableState<Boolean>,
    modifier: Modifier, advancing: Boolean = false, cleared: Boolean = false, pull: Float = 0f,
    directDrag: Boolean = false, volumeMotion: Boolean = false,
    liveFraction: FloatState? = null,
    onDrag: (Float?) -> Unit, onCommit: (Float) -> Unit,
) {
    val controlScale = LocalTabletPortraitPlayerMetrics.current?.scale ?: 1f
    val scope = rememberCoroutineScope()
    var release by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val currentFraction by rememberUpdatedState(fraction)
    val currentLiveFraction by rememberUpdatedState(liveFraction)
    val currentDrag by rememberUpdatedState(onDrag)
    val currentCommit by rememberUpdatedState(onCommit)
    // A collapsed sheet still receives playback samples. Don't run a frame clock for it.
    val sweep = if (enabled && liveFraction == null) animateFloatAsState(
        targetValue = fraction,
        animationSpec = when {
            press.value -> spring(dampingRatio = 1f, stiffness = 6400f)
            cleared -> snap()
            advancing -> tween(PlaybackSampleMillis, easing = LinearEasing)
            else -> spring(dampingRatio = 1f, stiffness = 950f)
        },
        visibilityThreshold = 0.000001f, label = "trackSweep",
    ) else null
    Canvas(
        modifier.semantics {
            progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
            if (enabled) setProgress { value -> currentCommit(value.coerceIn(0f, 1f)); true }
        }.pointerInput(enabled) {
            awaitEachGesture {
                // Own horizontal drags before the ancestor sheet sees their Main pass.
                // A gesture starting on either track never drags the player sheet.
                // Preserve directional arbitration: vertical motion consumes without seeking.
                val down = awaitFirstDown(pass = PointerEventPass.Initial)
                down.consume()
                if (!enabled) {
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        event.changes.firstOrNull { it.id == down.id }?.consume()
                    } while (event.changes.any { it.id == down.id && it.pressed })
                    return@awaitEachGesture
                }
                release?.cancel()
                press.value = true
                val width = size.width.coerceAtLeast(1)
                var origin: Float? = null
                try {
                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Initial).changes
                            .firstOrNull { it.id == down.id } ?: break
                        if (change.isConsumed) break
                        val delta = change.position - down.position
                        if (origin == null) {
                            when (playerTrackGestureDirection(delta.x, delta.y, viewConfiguration.touchSlop)) {
                                PlayerTrackGestureDirection.Undecided -> {
                                    if (!change.pressed) {
                                        change.consume()
                                        break
                                    }
                                    continue
                                }
                                PlayerTrackGestureDirection.Vertical -> {
                                    change.consume()
                                    while (true) {
                                        val ignored = awaitPointerEvent(PointerEventPass.Initial).changes
                                            .firstOrNull { it.id == down.id } ?: break
                                        ignored.consume()
                                        if (!ignored.pressed) break
                                    }
                                    break
                                }
                                PlayerTrackGestureDirection.Horizontal -> {
                                    // Freeze the value once, even as playback or system volume updates arrive.
                                    origin = currentLiveFraction?.floatValue ?: currentFraction
                                }
                            }
                        }
                        val start = origin ?: break
                        change.consume()
                        val raw = start + delta.x / width
                        if (!change.pressed) {
                            currentCommit(raw.coerceIn(0f, 1f))
                            break
                        }
                        currentDrag(raw)
                    }
                } finally {
                    if (origin != null) currentDrag(null)
                    // A quick tap may start and finish before the next rendered frame.
                    val heldMs = (currentEvent.changes.firstOrNull()?.uptimeMillis ?: down.uptimeMillis) - down.uptimeMillis
                    release = scope.launch {
                        delay((90L - heldMs).coerceAtLeast(0L))
                        press.value = false
                    }
                }
            }
        },
    ) {
        val stretch = size.width * 0.025f * expansion
        val overhang = abs(pull) * 2.dp.toPx()
        val volumePose = if (volumeMotion) volumeTrackMotion(minOf(size.width, 300.dp.toPx()), expansion, pull) else null
        val height = (volumePose?.heightDp?.dp?.toPx()
            ?: (6.dp.toPx() + 8.dp.toPx() * expansion - overhang).coerceAtLeast(1f)) * controlScale
        val left = volumePose?.left ?: (-stretch - overhang + pull * 5.dp.toPx())
        val width = if (volumePose != null) size.width + volumePose.right - volumePose.left
            else size.width + 2f * (stretch + overhang)
        val top = Offset(left, (size.height - height) / 2f)
        val bounds = Size(width, height)
        val radius = CornerRadius(height / 2f)
        val pressedLight = expansion.coerceIn(0f, 1f)
        val track = Color.White.copy(alpha = if (volumeMotion) .28f + .02f * pressedLight else .19f + .09f * pressedLight)
        val light = Color.White.copy(alpha = if (volumeMotion) .70f + .30f * pressedLight else .62f + .38f * pressedLight)
        val fill = if (cleared) 0f else if (directDrag) fraction else liveFraction?.floatValue ?: sweep?.value ?: fraction
        val edge = left + width * fill
        // A one-pixel transition preserves subpixel motion even at very low playback speeds.
        when {
            fill <= 0f -> drawRoundRect(track, top, bounds, radius)
            fill >= 1f -> drawRoundRect(light, top, bounds, radius)
            else -> drawRoundRect(
                Brush.horizontalGradient(listOf(light, track), edge - 0.5f, edge + 0.5f),
                top, bounds, radius,
            )
        }
    }
}

@Composable
internal fun PlayerVolumeControl(readFraction: () -> Float, enabled: Boolean, idle: Boolean, onSeek: (Float) -> Unit) {
    val portraitMetrics = LocalTabletPortraitPlayerMetrics.current
    val controlScale = portraitMetrics?.scale ?: 1f
    // Retain the exact finger position while Android reports discrete volume steps.
    var raw by remember { mutableStateOf<Float?>(null) }
    val press = remember { mutableStateOf(false) }
    val expansion by animateFloatAsState(
        if (press.value) 1f else 0f,
        if (press.value) spring(dampingRatio = .98f, stiffness = 180f)
        else spring(dampingRatio = 1f, stiffness = 320f),
        label = "volumeExpansion",
    )
    val drag = raw?.coerceIn(0f, 1f)
    val pullTarget = volumeRubberBand(raw)
    val pull by animateFloatAsState(pullTarget,
        spring(dampingRatio = .96f, stiffness = 310f, visibilityThreshold = .0005f), label = "volumeEdgePull")
    // Trigger once when the finger tries to go past either limit. Let the symbol
    // finish its pulse even if the user reverses direction; never loop while held.
    val edge = when {
        !enabled -> 0
        pullTarget < -.15f -> -1
        pullTarget > .15f -> 1
        else -> 0
    }
    val minPulse = remember { Animatable(1250f) }
    val maxPulse = remember { Animatable(2300f) }
    val scope = rememberCoroutineScope()
    var minJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var maxJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    LaunchedEffect(edge) {
        if (edge < 0 && minJob?.isActive != true) minJob = scope.launch {
            minPulse.snapTo(0f)
            minPulse.animateTo(1250f, tween(1250, easing = LinearEasing))
        }
        if (edge > 0 && maxJob?.isActive != true) maxJob = scope.launch {
            maxPulse.snapTo(0f)
            maxPulse.animateTo(2300f, tween(2300, easing = LinearEasing))
        }
    }
    val restingAlpha = if (idle) .68f else .60f
    val tint = Color.White.copy(alpha = (restingAlpha + (1f - restingAlpha) * expansion).coerceIn(0f, 1f))
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val span = (maxWidth - 54.dp).coerceIn(0.dp, 300.dp)
        val pose = volumeTrackMotion(span.value, expansion, pull)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SfIcon("speaker.fill", contentDescription = null, size = 14.dp * controlScale, tint = tint,
                modifier = Modifier.graphicsLayer {
                    translationX = pose.left.dp.toPx()
                    scaleX = volumeIconPulse(minPulse.value, 0f)
                    scaleY = scaleX
                })
            Spacer(Modifier.width(10.dp))
            PlayerSeekTrack(
                fraction = drag ?: readFraction(), enabled = enabled, expansion = expansion, press = press,
                modifier = Modifier.weight(1f).height(portraitMetrics?.volumeTouch ?: 40.dp), volumeMotion = true, pull = pull, directDrag = drag != null,
                onDrag = { position ->
                    raw = position
                    if (position != null) onSeek(position.coerceIn(0f, 1f))
                },
                onCommit = onSeek,
            )
            Spacer(Modifier.width(10.dp))
            GlasmioVolumeWaveIcon(waveScales = List(4) { index ->
                volumeIconPulse(maxPulse.value, index * 350f)
            }, size = 20.dp * controlScale, tint = tint,
                modifier = Modifier.graphicsLayer { translationX = pose.right.dp.toPx() })
        }
    }
}


private fun formatPlayerTime(milliseconds: Long): String {
    val totalSeconds = milliseconds.coerceAtLeast(0L) / 1000
    val seconds = (totalSeconds % 60).toString().padStart(2, '0')
    val minutes = totalSeconds / 60
    return if (minutes >= 60) "${minutes / 60}:${(minutes % 60).toString().padStart(2, '0')}:$seconds" else "$minutes:$seconds"
}

/** Clamp the real decoder clock; never extrapolate through a paused/buffering gap. */
internal fun playbackProgressFraction(positionMs: Long, durationMs: Long): Float =
    if (durationMs <= 0L) 0f else (positionMs.coerceIn(0L, durationMs).toDouble() / durationMs).toFloat()
/** A retained paused track is seekable even before its decoder is recreated. */
internal fun canSeekDisplayedTrack(durationMs: Long, prepared: Boolean, playing: Boolean): Boolean =
    durationMs > 0L && (prepared || !playing)

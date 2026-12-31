package mx.starsplayer.music

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.glass.render.Backdrop
import kotlinx.coroutines.delay
import kotlin.math.abs

internal enum class SongSwipeAction(val label: Int, val icon: Int, val color: Color) {
    AddQueue(R.string.queue_add_menu, R.drawable.icon_menu_album_play_later, Color(0xFFFF7F22)),
    InsertNext(R.string.album_play_next, R.drawable.icon_menu_album_play_next, Color(0xFF564AF5)),
    RemoveLibrary(R.string.menu_remove_from_library, R.drawable.icon_menu_delete_outline, Color(0xFFFF3037)),
    RemovePlaylist(R.string.playlist_remove_track, R.drawable.icon_menu_delete_outline, Color(0xFFFF3037)),
}

internal fun songSwipeLeadingActions(queue: PlaybackQueue, songId: Long): List<SongSwipeAction> = when {
    queue.current?.id == songId -> emptyList()
    // Continuation and autoplay recommendations are not a manually edited queue.
    songCanAddToManualQueue(queue, songId) -> listOf(SongSwipeAction.AddQueue, SongSwipeAction.InsertNext)
    else -> listOf(SongSwipeAction.InsertNext)
}

internal fun songSwipeTrailingAction(inLibrary: Boolean, inPlaylist: Boolean): SongSwipeAction? = when {
    inPlaylist -> SongSwipeAction.RemovePlaylist
    inLibrary -> SongSwipeAction.RemoveLibrary
    else -> null
}

internal enum class SongSwipeSide { Closed, Leading, Trailing }

/** Full swipes must travel half a row and approach the opposite physical edge.
 * Opening the action buttons and closing them again cannot trigger a command. */
internal fun songSwipeArmed(travel: Float, fingerX: Float, viewportWidth: Float, edge: Float, startedOpen: Boolean): Boolean =
    !startedOpen && viewportWidth > 0f && abs(travel) >= viewportWidth * .5f &&
        ((travel > 0f && fingerX >= viewportWidth - edge) || (travel < 0f && fingerX <= edge))

internal fun songSwipeReleaseSide(
    offset: Float, travel: Float, opened: SongSwipeSide, reveal: Float,
): SongSwipeSide = when {
    reveal <= 0f -> SongSwipeSide.Closed
    offset > 0f && (travel > 0f || opened == SongSwipeSide.Leading && offset >= reveal * .45f) -> SongSwipeSide.Leading
    offset < 0f && (travel < 0f || opened == SongSwipeSide.Trailing && -offset >= reveal * .45f) -> SongSwipeSide.Trailing
    else -> SongSwipeSide.Closed
}

/** At most one row owns an exposed action lane across all retained collection pages. */
@Stable
internal class SongSwipeRowsState {
    private var active by mutableStateOf<Any?>(null)
    fun isOpen(key: Any): Boolean = active === key
    fun open(key: Any) { active = key }
    fun close(key: Any): Boolean {
        if (!isOpen(key)) return false
        active = null
        return true
    }
    fun closeOther(key: Any) { if (!isOpen(key)) active = null }
    fun closeAll() { active = null }
}
internal val LocalSongSwipeRows = compositionLocalOf<SongSwipeRowsState?> { null }
internal val LocalSongSwipeLibraryMembership = compositionLocalOf<(DeviceSong) -> Boolean> { { false } }

internal data class SwipeCapsule(val left: Float, val width: Float, val scale: Float) {
    val center: Float get() = left + width / 2f
}
internal fun songSwipeForegroundRadius(height: Float, distance: Float, button: Float): Float =
    height.coerceAtLeast(0f) / 2f * (abs(distance) / (button * .45f).coerceAtLeast(1f)).coerceIn(0f, 1f)

/** Optical centers of the existing queue SF-style vectors (their line area is
 * right-heavy, and the bold row and triangle bias the top or bottom). */
internal fun songSwipeIconOpticalOffset(action: SongSwipeAction): Offset = when (action) {
    SongSwipeAction.InsertNext -> Offset(-.075f, .074f)
    SongSwipeAction.AddQueue -> Offset(-.075f, -.074f)
    else -> Offset.Zero
}

/** The outside (default) capsule expands under an extended swipe and the
 * inner capsule shrinks; both interpolate with the actual row offset. */
internal fun swipeCapsule(
    index: Int, count: Int, distance: Float, button: Float, inset: Float, gap: Float, width: Float,
    trailing: Boolean, snap: Float,
): SwipeCapsule {
    val reveal = inset + count * (button + gap)
    val progress = (distance / reveal.coerceAtLeast(1f)).coerceIn(0f, 1f)
    val excess = (distance - reveal).coerceAtLeast(0f)
    val compression = maxOf(
        (excess / (button * 1.6f).coerceAtLeast(1f)).coerceIn(0f, 1f), snap.coerceIn(0f, 1f)
    )
    val base = button * progress
    val innerScale = 1f - compression
    val expanded = excess + (count - 1) * base * compression
    val scale = if (index == 0) progress else progress * innerScale
    val capsuleWidth = if (index == 0) base + expanded else base * innerScale
    var capsuleLeft = inset * progress
    if (index > 0) capsuleLeft += base + expanded + gap * progress +
        (index - 1) * (base * innerScale + gap * progress)
    if (trailing) capsuleLeft = width - capsuleLeft - capsuleWidth
    return SwipeCapsule(capsuleLeft, capsuleWidth.coerceAtLeast(0f), scale)
}
@Composable
internal fun SongSwipeRow(
    song: DeviceSong,
    backdrop: Backdrop,
    onRemove: (DeviceSong) -> Unit,
    onRemovePlaylist: ((DeviceSong) -> Unit)?,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    divider: @Composable (Modifier) -> Unit = {},
    content: @Composable (Modifier, () -> Boolean) -> Unit,
) {
    val host = LocalSongSwipeRows.current
    if (!enabled || host == null) {
        Column(modifier) { Box(Modifier.fillMaxWidth()) { content(Modifier) { false } }; divider(Modifier) }
        return
    }
    val playback = DevicePlayback.get(LocalContext.current.applicationContext)
    val membership = LocalSongSwipeLibraryMembership.current
    val notifyQueue = LocalQueueActionNotice.current
    val leading by remember(playback, song.id) { derivedStateOf { songSwipeLeadingActions(playback.queue, song.id) } }
    val trailing by remember(song, membership, onRemovePlaylist != null) {
        derivedStateOf { songSwipeTrailingAction(membership(song), onRemovePlaylist != null) }
    }
    val key = remember(song.id) { Any() }
    val active by remember(host, key) { derivedStateOf { host.isOpen(key) } }
    DisposableEffect(host, key) { onDispose { host.close(key) } }
    val density = LocalDensity.current
    var rowWidth by remember { mutableIntStateOf(0) }
    var distance by remember { mutableFloatStateOf(0f) }
    var releaseVelocity by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    var armedSide by remember { mutableStateOf(SongSwipeSide.Closed) }
    var settled by remember { mutableStateOf(SongSwipeSide.Closed) }
    val inset = with(density) { 8.dp.toPx() }
    val gap = with(density) { 8.dp.toPx() }
    val lane = (rowWidth - inset * 2f).coerceAtLeast(0f)
    val count = leading.size.coerceAtLeast(1)
    val button = with(density) { 50.dp.toPx() }.coerceAtMost(((lane - count * gap) / count).coerceAtLeast(0f))
    val leadReveal = if (leading.isEmpty() || button <= 0f) 0f else inset + leading.size * (button + gap)
    val trailReveal = if (trailing == null || button <= 0f) 0f else inset + button + gap
    val snapShift by animateFloatAsState(
        targetValue = if (dragging && armedSide != SongSwipeSide.Closed) 1f else 0f,
        animationSpec = spring(dampingRatio = .91f, stiffness = 570f, visibilityThreshold = .002f),
        label = "Song swipe full-action cue",
    )
    var pendingRemoval by remember(song.id) { mutableStateOf<SongSwipeAction?>(null) }
    var confirmRemoval by remember(song.id) { mutableStateOf(false) }

    fun close() {
        settled = SongSwipeSide.Closed
        host.close(key)
    }
    val currentRemove by rememberUpdatedState(onRemove)
    val currentRemovePlaylist by rememberUpdatedState(onRemovePlaylist)
    val currentNotify by rememberUpdatedState(notifyQueue)
    val currentTrailing by rememberUpdatedState(trailing)
    fun perform(action: SongSwipeAction) {
        close()
        when (action) {
            SongSwipeAction.InsertNext, SongSwipeAction.AddQueue -> {
                val before = playback.queue
                // Availability is checked again at commit, not just when the gesture began.
                if (action !in songSwipeLeadingActions(before, song.id)) return
                val next = if (action == SongSwipeAction.InsertNext) before.insertNext(listOf(song)) else before.playLater(listOf(song))
                if (next == before) return
                if (before.current == null) playback.playQueue(next.copy(source = null), true)
                else playback.updateQueue(next)
                currentNotify(if (action == SongSwipeAction.InsertNext) R.string.queue_notice_next else R.string.queue_notice_added)
            }
            SongSwipeAction.RemoveLibrary, SongSwipeAction.RemovePlaylist -> if (action == currentTrailing) {
                // Swiping never deletes a track (or its file) without the existing styled confirmation.
                pendingRemoval = action
                confirmRemoval = true
            }
        }
    }
    val commit by rememberUpdatedState<(SongSwipeAction) -> Unit>(::perform)

    if (pendingRemoval != null) LaunchedEffect(confirmRemoval) {
        if (!confirmRemoval) {
            delay(350L)
            pendingRemoval = null
        }
    }

    LaunchedEffect(active, settled, dragging, leadReveal, trailReveal, lane) {
        if (!dragging) {
            if (!active || settled == SongSwipeSide.Leading && leadReveal <= 0f ||
                settled == SongSwipeSide.Trailing && trailReveal <= 0f) close()
            val end = when (settled) {
                SongSwipeSide.Leading -> leadReveal
                SongSwipeSide.Trailing -> -trailReveal
                SongSwipeSide.Closed -> 0f
            }
            if (distance != end) {
                animate(distance, end, initialVelocity = releaseVelocity, animationSpec = spring(
                    dampingRatio = .86f, stiffness = 480f, visibilityThreshold = .5f,
                )) { value, _ ->
                    distance = value.coerceIn(if (trailReveal > 0f) -lane else 0f, if (leadReveal > 0f) lane else 0f)
                }
            }
        }
    }

    val latestLeading by rememberUpdatedState(leading)
    val latestTrailing by rememberUpdatedState(trailing)
    val swipe = if (leadReveal > 0f || trailReveal > 0f || active) Modifier.pointerInput(
        host, key, rowWidth, lane, leadReveal, trailReveal,
    ) {
        val edge = 24.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            // Preserve native navigation gestures on both physical screen edges.
            if (down.position.x < edge || down.position.x > size.width - edge) return@awaitEachGesture
            host.closeOther(key)
            val initialSide = settled.takeIf { host.isOpen(key) } ?: SongSwipeSide.Closed
            val start = distance.takeIf { initialSide != SongSwipeSide.Closed } ?: 0f
            val tracker = VelocityTracker()
            tracker.addPosition(down.uptimeMillis, down.position)
            var horizontal = false
            var released = false
            var travel = 0f
            try {
                while (true) {
                    val event = awaitPointerEvent()
                    val finger = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (event.changes.count { it.pressed } > 1 || finger.isConsumed) break
                    travel = finger.position.x - down.position.x
                    val vertical = finger.position.y - down.position.y
                    if (!horizontal) {
                        if (!finger.pressed) break
                        if (abs(vertical) > viewConfiguration.touchSlop && abs(vertical) >= abs(travel)) {
                            close()
                            break
                        }
                        if (abs(travel) <= viewConfiguration.touchSlop || abs(travel) <= abs(vertical)) continue
                        if (initialSide == SongSwipeSide.Closed &&
                            (travel > 0f && leadReveal <= 0f || travel < 0f && trailReveal <= 0f)) break
                        horizontal = true
                        dragging = true
                        releaseVelocity = 0f
                        host.open(key)
                    }
                    tracker.addPosition(finger.uptimeMillis, finger.position)
                    val min = if (trailReveal > 0f && initialSide != SongSwipeSide.Leading) -lane else 0f
                    val max = if (leadReveal > 0f && initialSide != SongSwipeSide.Trailing) lane else 0f
                    distance = (start + travel).coerceIn(min, max)
                    armedSide = if (songSwipeArmed(travel, finger.position.x, size.width.toFloat(), edge, initialSide != SongSwipeSide.Closed)) {
                        if (distance > 0f) SongSwipeSide.Leading else if (distance < 0f) SongSwipeSide.Trailing else SongSwipeSide.Closed
                    } else SongSwipeSide.Closed
                    finger.consume()
                    if (!finger.pressed) {
                        released = true
                        releaseVelocity = tracker.calculateVelocity().x.coerceIn(-900.dp.toPx(), 900.dp.toPx())
                        val action = when (armedSide) {
                            SongSwipeSide.Leading -> latestLeading.firstOrNull()
                            SongSwipeSide.Trailing -> latestTrailing
                            SongSwipeSide.Closed -> null
                        }
                        if (action != null) {
                            commit(action)
                        } else {
                            settled = songSwipeReleaseSide(distance, travel, initialSide,
                                if (distance > 0f) leadReveal else trailReveal)
                            if (settled == SongSwipeSide.Closed) host.close(key)
                        }
                        break
                    }
                }
            } finally {
                if (horizontal) {
                    dragging = false
                    armedSide = SongSwipeSide.Closed
                    if (!released) {
                        settled = initialSide
                        if (initialSide == SongSwipeSide.Closed) host.close(key)
                    }
                }
            }
        }
    } else Modifier

    fun visibleOffset(): Float {
        val raw = distance
        val target = if (raw > 0f) lane else -lane
        return if (raw == 0f) 0f else raw + (target - raw) * snapShift.coerceIn(0f, 1f)
    }

    val labels = leading.map { stringResource(it.label) } + listOfNotNull(trailing?.let { stringResource(it.label) })
    val actions = leading + listOfNotNull(trailing)
    val highlight = if (GlasmioTheme.colors.isDark) Color(0xFF34343C) else Color(0xFFDFDEE6)
    val settledButtons = active && !dragging && settled != SongSwipeSide.Closed
    // Avoid mounting icons, draw passes or extra render nodes for every idle
    // song in a long list. Only its current swipe owner (or settling row) needs them.
    val moving by remember(host, key) { derivedStateOf { host.isOpen(key) || abs(distance) > .5f } }
    val motionModifier = if (moving) Modifier.graphicsLayer { translationX = visibleOffset() }
        .drawWithContent {
            val offset = visibleOffset()
            if (abs(offset) > .5f) drawRoundRect(highlight.copy(alpha = (abs(offset) / 8.dp.toPx()).coerceIn(0f, 1f)), 
                cornerRadius = CornerRadius(songSwipeForegroundRadius(size.height, offset, button)))
            drawContent()
        } else Modifier
    Column(modifier.fillMaxWidth()) {
    Box(Modifier.fillMaxWidth().onSizeChanged { rowWidth = it.width }.clipToBounds().then(swipe)) {
        if (moving) Canvas(Modifier.matchParentSize()) {
            val shift = visibleOffset()
            if (abs(shift) < .5f || button <= 0f) return@Canvas
            val shown = if (shift > 0f) leading else listOfNotNull(trailing)
            shown.forEachIndexed { i, action ->
                val capsule = swipeCapsule(i, shown.size, abs(shift), button, inset, gap, size.width,
                    shift < 0f, snapShift.coerceIn(0f, 1f))
                if (capsule.width <= .5f) return@forEachIndexed
                val height = minOf(42.dp.toPx(), size.height * .84f) * capsule.scale
                val capsuleHeight = minOf(height, capsule.width)
                drawRoundRect(action.color.copy(alpha = if (i == 0) 1f else capsule.scale), Offset(capsule.left, center.y - capsuleHeight / 2f),
                    Size(capsule.width, capsuleHeight), CornerRadius(capsuleHeight / 2f))
            }
        }
        // Icons remain independent of the stretching capsules, so they never distort.
        if (moving) leading.forEachIndexed { i, action ->
            Icon(painterResource(action.icon), null,
                Modifier.align(Alignment.CenterStart).size(20.dp).graphicsLayer {
                    val shift = visibleOffset().coerceAtLeast(0f)
                    val capsule = swipeCapsule(i, leading.size, shift, button, inset, gap, rowWidth.toFloat(), false, snapShift)
                    val optical = songSwipeIconOpticalOffset(action)
                    scaleX = capsule.scale; scaleY = capsule.scale
                    translationX = capsule.center - size.width / 2f + size.width * optical.x * capsule.scale
                    translationY = size.height * optical.y * capsule.scale
                    alpha = (capsule.width / 20.dp.toPx()).coerceIn(0f, 1f) * capsule.scale
                }, tint = Color.White)
        }
        if (moving) trailing?.let { action ->
            Icon(painterResource(action.icon), null,
                Modifier.align(Alignment.CenterStart).size(20.dp).graphicsLayer {
                    val shift = (-visibleOffset()).coerceAtLeast(0f)
                    val capsule = swipeCapsule(0, 1, shift, button, inset, gap, rowWidth.toFloat(), true, snapShift)
                    val optical = songSwipeIconOpticalOffset(action)
                    scaleX = capsule.scale; scaleY = capsule.scale
                    translationX = capsule.center - size.width / 2f + size.width * optical.x * capsule.scale
                    translationY = size.height * optical.y * capsule.scale
                    alpha = (capsule.width / 20.dp.toPx()).coerceIn(0f, 1f) * capsule.scale
                }, tint = Color.White)
        }
        content(motionModifier.semantics {
                customActions = actions.zip(labels).map { (action, label) ->
                    CustomAccessibilityAction(label) { perform(action); true }
                }
            }) {
            if (host.isOpen(key)) { close(); true } else false
        }
        if (settledButtons && settled == SongSwipeSide.Leading) {
            Row(Modifier.align(Alignment.CenterStart).padding(start = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                leading.forEach { action ->
                    val label = stringResource(action.label)
                    Box(Modifier.width(with(density) { button.toDp() }).height(42.dp).clip(CircleShape)
                        .semantics { contentDescription = label }
                        .starsButtonAction(feedback = false) { perform(action) })
                }
            }
        } else if (settledButtons && settled == SongSwipeSide.Trailing && trailing != null) {
            val action = trailing!!
            val label = stringResource(action.label)
            Box(Modifier.align(Alignment.CenterEnd).padding(end = 8.dp)
                .width(with(density) { button.toDp() }).height(42.dp).clip(CircleShape)
                .semantics { contentDescription = label }
                .starsButtonAction(feedback = false) { perform(action) })
        }
    }
    // Fade the line with translation rather than leaving a detached edge below
    // either of the exposed rounded ends. No measurement/layout changes.
    divider(if (moving) Modifier.graphicsLayer {
        alpha = 1f - (abs(visibleOffset()) / 8.dp.toPx()).coerceIn(0f, 1f)
    } else Modifier)
    }
    pendingRemoval?.let { action ->
        HistoryStyleConfirmDialog(visible = confirmRemoval, backdrop = backdrop,
            prompt = stringResource(if (action == SongSwipeAction.RemoveLibrary) R.string.song_swipe_remove_library_question else R.string.song_swipe_remove_playlist_question, song.title),
            neutralLabel = stringResource(android.R.string.cancel), destructiveLabel = stringResource(action.label),
            onNeutral = { confirmRemoval = false }, onBack = { confirmRemoval = false },
            onDestructive = {
                confirmRemoval = false
                if (action == currentTrailing) when (action) {
                    SongSwipeAction.RemoveLibrary -> currentRemove(song)
                    SongSwipeAction.RemovePlaylist -> currentRemovePlaylist?.invoke(song)
                    else -> Unit
                }
            })
    }
}
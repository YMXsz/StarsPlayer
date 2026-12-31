package mx.starsplayer.music

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.neoruaa.glasmio.glass.render.backdrops.layerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop
import io.github.neoruaa.glasmio.glass.trackBackdropPosition
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** The measured rows can have different heights. All drop slots are in the
 * same section and neighbours move by the lifted row's actual height. */
internal class CreditRosterDropSlots(val heights: List<Int>, val from: Int) {
    val height = heights[from]
    private val tops = heights.runningFold(0, Int::plus)
    val maxTop = tops.last() - height
    fun originalTop(index: Int) = tops[index]
    fun destination(index: Int): Int = if (index <= from) tops[index] else tops[index + 1] - height
    fun target(top: Float): Int = heights.indices.minBy { abs(destination(it) - top) }
    fun shift(index: Int, target: Int): Int = when {
        index > from && index <= target -> -height
        index < from && index >= target -> height
        else -> 0
    }
}

private class CreditRosterDrag(val person: CreditRosterPerson, val slots: CreditRosterDropSlots, val grab: Float) {
    var top by mutableFloatStateOf(slots.originalTop(slots.from).toFloat())
        private set
    var target by mutableIntStateOf(slots.from)
        private set
    var released by mutableStateOf(false)
        private set
    var pointerRootY = 0f
    var moved = false
    fun move(localY: Float) {
        if (released) return
        top = (localY - grab).coerceIn(0f, slots.maxTop.toFloat())
        target = slots.target(top)
        moved = moved || abs(top - slots.originalTop(slots.from)) > 1f
    }
    fun release(commit: Boolean) {
        if (!commit) target = slots.from
        released = true
    }
    suspend fun settle() {
        val start = top
        val end = slots.destination(target).toFloat()
        animate(0f, 1f, animationSpec = queueDropSpring()) { fraction, _ ->
            top = queueDropPosition(start, end, fraction)
        }
    }
}

@Composable
internal fun CreditRosterPeople(
    section: CreditRosterSection, songId: Long, editing: Boolean, editAmount: State<Float>,
    editor: SongCreditRosterEditor, locale: Locale, card: Color, ink: Color, muted: Color,
    list: LazyListState, topInset: Dp, bottomInset: Dp,
    onEdit: (CreditRosterPerson) -> Unit,
) {
    val identities = section.people.map { creditPersonIdentity(it.name) }
    val measured = remember(section.id) { mutableMapOf<String, Int>() }
    var drag by remember(section.id) { mutableStateOf<CreditRosterDrag?>(null) }
    val held = drag
    val view = LocalView.current
    val density = LocalDensity.current
    var sectionRootY by remember { mutableFloatStateOf(0f) }
    val reorderReady by remember(editAmount, editing) { derivedStateOf { editing && editAmount.value >= .999f } }
    val currentPeople by rememberUpdatedState(section.people)
    val backdrop = rememberLayerBackdrop()
    LaunchedEffect(editing, identities) { if (!editing) drag = null }
    LaunchedEffect(held, held?.released) {
        if (held == null) return@LaunchedEffect
        if (held.released) {
            held.settle()
            if (drag === held) {
                editor.move(section.id, held.person.name, held.target - held.slots.from)
                drag = null
            }
        } else {
            // The row follows the finger when scrolling a long section near the
            // viewport edge, but never travels outside that section.
            list.scroll(MutatePriority.UserInput) {
                var last = withFrameNanos { it }
                while (!held.released && drag === held) {
                    val frame = withFrameNanos { it }
                    if (held.released) break
                    val delta = with(density) {
                        if (held.moved) edgeSpeed(held.pointerRootY, topInset.toPx(),
                            view.height - bottomInset.toPx(), held.slots.height.toFloat()) *
                            ((frame - last).coerceAtMost(32_000_000L) / 1_000_000_000f) else 0f
                    }
                    if ((delta < 0f && held.top > 0f && list.canScrollBackward) ||
                        (delta > 0f && held.top < held.slots.maxTop && list.canScrollForward)) scrollBy(delta)
                    held.move(held.pointerRootY - sectionRootY)
                    last = frame
                }
            }
        }
    }
    Box(Modifier.fillMaxWidth().onGloballyPositioned { sectionRootY = it.positionInRoot().y }
        .pointerInput(section.id, identities, reorderReady) {
            if (!reorderReady || identities.size < 2) return@pointerInput
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                if (drag != null) return@awaitEachGesture
                val handleRight = size.width - 15.dp.toPx()
                if (down.position.x !in (handleRight - 38.dp.toPx())..handleRight) return@awaitEachGesture
                val heights = identities.map { measured[it] ?: 0 }
                if (heights.any { it <= 0 }) return@awaitEachGesture
                var y = 0
                val from = heights.indexOfFirst { height ->
                    val start = y
                    y += height
                    down.position.y >= start && down.position.y < y
                }
                if (from < 0) return@awaitEachGesture
                val slots = CreditRosterDropSlots(heights, from)
                val current = CreditRosterDrag(currentPeople[from], slots, down.position.y - slots.originalTop(from))
                current.pointerRootY = down.position.y + sectionRootY
                drag = current
                down.consume()
                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                var dropped = false
                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val finger = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (finger.isConsumed) break
                        finger.consume()
                        current.pointerRootY = finger.position.y + sectionRootY
                        current.move(finger.position.y)
                        if (!finger.pressed) { dropped = true; break }
                    }
                } finally { if (drag === current) current.release(dropped) }
            }
        }) {
        val capturing = held != null && !held.released
        Column(Modifier.fillMaxWidth().then(if (capturing) Modifier.layerBackdrop(backdrop, reuseContent = true)
            .trackBackdropPosition(backdrop).background(card) else Modifier)) {
            section.people.forEachIndexed { index, person ->
                val identity = identities[index]
                key(identity) {
                    // Do not mutate the actual order while fingers cross slots.
                    // The row behind the lifted face becomes an empty placeholder.
                    val isHeld = held?.person?.name == person.name
                    val shift = key(held) {
                        animateFloatAsState(held?.slots?.shift(index, held.target)?.toFloat() ?: 0f,
                            queueDropSpring(), label = "Credit reorder neighbour")
                    }
                    Column(Modifier.fillMaxWidth().onSizeChanged { measured[identity] = it.height }
                        .graphicsLayer { translationY = shift.value }
                        .then(if (isHeld) Modifier.clearAndSetSemantics { }.drawWithContent { } else Modifier)) {
                        CreditRosterRow(section, person, editing && held == null, editor, songId, locale, ink, muted, editAmount,
                            onEdit = { onEdit(person) })
                        Box(Modifier.fillMaxWidth().padding(horizontal = 15.dp).height(.8.dp)
                            .background(if (index < section.people.lastIndex) muted.copy(alpha = .20f) else Color.Transparent))
                    }
                }
            }
        }
        if (held != null) {
            Box(Modifier.fillMaxWidth().offset { IntOffset(0, held.top.roundToInt()) }
                .height(with(density) { held.slots.height.toDp() }).clearAndSetSemantics { }) {
                val face = Modifier.matchParentSize().background(card)
                Box(if (held.released) face else face.liftedQueueShadow().queueReorderGlass(backdrop) {
                    drawRect(card.copy(alpha = .42f))
                })
                CreditRosterRow(section, held.person, editing = true, editor, songId, locale, ink, muted, editAmount,
                    lifted = true, onEdit = {})
            }
        }
    }
}
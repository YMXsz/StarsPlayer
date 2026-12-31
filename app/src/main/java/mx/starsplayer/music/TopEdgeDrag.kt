package mx.starsplayer.music

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import kotlin.math.abs

/** A vertical pull must start at the top, and must win direction before taking over child scrolling. */
internal fun Modifier.topEdgeDismissDrag(
    drag: PlayerSheetDrag, canStart: () -> Boolean,
): Modifier = trackTopEdgeDismissDrag(drag, canStart, { drag.start() }, drag::move) { releasedAt ->
    drag.finish(cancelled = releasedAt == null)
}

private fun Modifier.trackTopEdgeDismissDrag(
    key: Any, canStart: () -> Boolean, onStart: (Long) -> Unit,
    onMove: (Long, Float) -> Unit, onFinish: (Long?) -> Unit,
): Modifier = pointerInput(key) {
    awaitEachGesture {
        val down = awaitFirstDown(pass = PointerEventPass.Initial)
        if (!canStart()) return@awaitEachGesture
        var owned = false
        var releasedAt: Long? = null
        try {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (change.isConsumed || event.changes.count { it.pressed } > 1) break
                if (!change.pressed) {
                    if (owned) change.consume()
                    releasedAt = change.uptimeMillis
                    break
                }
                val travel = change.position - down.position
                if (!owned) {
                    if (maxOf(abs(travel.x), abs(travel.y)) <= viewConfiguration.touchSlop) continue
                    if (travel.y <= 0f || travel.y <= abs(travel.x)) break
                    owned = true
                    onStart(change.uptimeMillis)
                    onMove(change.uptimeMillis, travel.y - viewConfiguration.touchSlop)
                } else onMove(change.uptimeMillis, change.position.y - change.previousPosition.y)
                change.consume()
            }
        } finally {
            if (owned) onFinish(releasedAt)
        }
    }
}

/** Drives the real back stack while the album follows the finger on both axes.
 * Downward dismissal wins only at the top; a rightward gesture is eligible
 * from the leading edge even when scrolled, or from the header at the top. */
@Composable
internal fun rememberAlbumPullDismiss(
    active: Boolean, widthPx: Float, heightPx: Float, edgePx: Float, fastVelocityPx: Float,
    canStart: () -> Boolean, canPull: () -> Boolean, onContact: (Boolean, AlbumDragContact) -> Unit,
): Modifier {
    val dispatcher = LocalNavigationEventDispatcherOwner.current?.navigationEventDispatcher ?: return Modifier
    val input = remember(dispatcher) { DirectNavigationEventInput() }
    val currentContact by rememberUpdatedState(onContact)
    val currentActive by rememberUpdatedState(active && widthPx > 0f && heightPx > 0f)
    val checkStart by rememberUpdatedState(canStart)
    val checkTop by rememberUpdatedState(canPull)
    var tracking by remember(input) { mutableStateOf(false) }
    DisposableEffect(dispatcher, input, active) {
        if (active) dispatcher.addInput(input)
        onDispose {
            if (active) {
                if (tracking) { tracking = false; input.backCancelled() }
                dispatcher.removeInput(input)
            }
        }
    }
    return Modifier.pointerInput(input, widthPx, heightPx, edgePx, fastVelocityPx) {
        awaitEachGesture {
            val down = awaitFirstDown(pass = PointerEventPass.Initial)
            if (!currentActive || !checkStart()) return@awaitEachGesture
            val atTop = checkTop()
            val sideEligible = down.position.x <= edgePx || (atTop && down.position.y <= heightPx * .55f)
            val velocity = VelocityTracker()
            var axisVertical: Boolean? = null
            var origin = down.position
            var contact = AlbumDragContact(Offset.Zero, origin, 0f)
            var lastMoveAt = 0L
            var lastForward = false
            var releasedAt: Long? = null
            fun navigationEvent() = NavigationEvent(swipeEdge = NavigationEvent.EDGE_NONE, progress = contact.pull,
                touchX = (origin.x + contact.travel.x).coerceAtLeast(0f),
                touchY = (origin.y + contact.travel.y).coerceAtLeast(0f))
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.changes.count { it.pressed } > 1) break
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (change.isConsumed) break
                    if (!change.pressed) {
                        if (tracking) change.consume()
                        releasedAt = change.uptimeMillis
                        break
                    }
                    val total = change.position - down.position
                    if (axisVertical == null) {
                        if (maxOf(abs(total.x), abs(total.y)) <= viewConfiguration.touchSlop) continue
                        val vertical = total.y > abs(total.x) && atTop && checkTop()
                        val horizontal = total.x > abs(total.y) && sideEligible
                        if (!vertical && !horizontal) break
                        axisVertical = vertical
                        // Use the position at gesture acquisition as the pivot,
                        // so touch-slop does not become an initial visual jump.
                        origin = down.position + if (vertical) Offset(0f, viewConfiguration.touchSlop)
                            else Offset(viewConfiguration.touchSlop, 0f)
                        contact = AlbumDragContact(Offset.Zero, origin, 0f)
                        currentContact(vertical, contact)
                        tracking = true
                        velocity.addPosition(change.uptimeMillis, origin)
                        input.backStarted(navigationEvent())
                    }
                    val vertical = checkNotNull(axisVertical)
                    val delta = change.position - origin
                    val primary = (if (vertical) delta.y else delta.x).coerceAtLeast(0f)
                    val previous = if (vertical) contact.travel.y else contact.travel.x
                    // Allow both horizontal and vertical travel after ownership.
                    // At the zero boundary let the card settle back exactly.
                    val travel = if (primary <= 0f) Offset.Zero else if (vertical) Offset(delta.x, primary) else Offset(primary, delta.y)
                    contact = AlbumDragContact(travel, origin, (primary / if (vertical) heightPx else widthPx).coerceIn(0f, .90f))
                    velocity.addPosition(change.uptimeMillis, change.position)
                    lastForward = primary > previous
                    lastMoveAt = change.uptimeMillis
                    currentContact(vertical, contact)
                    input.backProgressed(navigationEvent())
                    change.consume()
                }
            } finally {
                if (tracking) {
                    tracking = false
                    val vertical = axisVertical == true
                    val distance = if (vertical) contact.travel.y else contact.travel.x
                    val speed = releasedAt?.let {
                        if (lastForward && it - lastMoveAt < 80L) {
                            val v = velocity.calculateVelocity()
                            if (vertical) v.y else v.x
                        } else 0f
                    }
                    if (albumPullShouldClose(distance, if (vertical) heightPx else widthPx, speed, fastVelocityPx))
                        input.backCompleted() else input.backCancelled()
                }
            }
        }
    }
}
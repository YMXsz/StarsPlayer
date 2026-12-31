package mx.starsplayer.music

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first

private val RemoveRed = Color(0xFFFF393C)

internal enum class QueueSwipeStop { Closed, Revealed, Remove }

// Resting button width does not count toward how far the finger actually traveled.
internal fun queueSwipeArmed(
    fingerX: Float, travel: Float, redWidth: Float, viewportWidth: Float, edge: Float,
): Boolean {
    val halfway = viewportWidth / 2f
    return viewportWidth > 0f && fingerX <= edge && travel >= halfway && redWidth > halfway
}

internal fun queueSwipeStop(
    distance: Float, button: Float, lane: Float, startedOpen: Boolean, swipedLeft: Boolean, armed: Boolean,
): QueueSwipeStop = when {
    lane <= 0f -> QueueSwipeStop.Closed
    swipedLeft && armed -> QueueSwipeStop.Remove
    // A recognized left swipe always springs to the open capsule if not committed.
    swipedLeft || (startedOpen && distance >= button * .45f) -> QueueSwipeStop.Revealed
    else -> QueueSwipeStop.Closed
}

/** Only the swiped item's content moves. The red capsule stretches behind it. */
@Composable
internal fun QueueRemovalRow(
    modifier: Modifier, enabled: Boolean, revealed: Boolean,
    onReveal: (Boolean) -> Unit, onRemove: () -> Unit,
    sideInset: Dp = PlayerPanelSideInset,
    content: @Composable (Modifier) -> Unit,
) {
    val density = LocalDensity.current
    val inset = 8.dp
    var rowWidth by remember { mutableIntStateOf(0) }
    var distance by remember { mutableFloatStateOf(0f) }
    var releaseVelocity by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }
    var armed by remember { mutableStateOf(false) }
    val lane = (rowWidth - with(density) { (sideInset + inset).toPx() }).coerceAtLeast(0f)
    val button = with(density) { 50.dp.toPx() }.coerceAtMost(lane)
    val revealGap = with(density) { 16.dp.toPx() }
    val reveal by rememberUpdatedState(onReveal)
    val remove by rememberUpdatedState(onRemove)
    val open by rememberUpdatedState(revealed)
    val label = stringResource(R.string.queue_remove)
    val snapShift by animateFloatAsState(
        targetValue = if (removing || (dragging && armed)) 1f else 0f,
        animationSpec = spring(dampingRatio = .96f, stiffness = 640f, visibilityThreshold = .002f),
        label = "Queue removal cue",
    )

    fun commit() {
        if (!removing && enabled) {
            dragging = false
            removing = true
        }
    }

    LaunchedEffect(removing) {
        if (removing) {
            // Keep the same snap in flight after release. A second width animation
            // here would accelerate the capsule again and then hang before removal.
            snapshotFlow { snapShift }.first { it >= 1f }
            remove()
            reveal(false)
        }
    }

    LaunchedEffect(dragging, removing, revealed, enabled, lane) {
        if (!removing && !dragging) {
            val end = if (revealed && enabled) button else 0f
            if (distance != end) {
                animate(distance, end, initialVelocity = releaseVelocity, animationSpec = spring(
                    dampingRatio = .86f, stiffness = 480f, visibilityThreshold = .5f,
                )) { value, _ -> distance = value.coerceIn(0f, lane) }
            }
        }
    }

    val swipe = if (enabled && !removing) Modifier.pointerInput(rowWidth, lane, button) {
        val leftEdge = 24.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val first = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ ->
                change.consume()
            } ?: return@awaitEachGesture
            if (first.id != down.id) return@awaitEachGesture
            val startedOpen = open
            val startDistance = distance
            var swipedLeft = false
            var released = false
            val tracker = VelocityTracker()
            tracker.addPosition(down.uptimeMillis, down.position)
            tracker.addPosition(first.uptimeMillis, first.position)
            releaseVelocity = 0f
            dragging = true

            fun follow(x: Float) {
                val travel = down.position.x - x
                distance = (startDistance + travel).coerceIn(0f, lane)
                armed = queueSwipeArmed(x, travel, distance, rowWidth.toFloat(), leftEdge)
                if (!swipedLeft && travel > 0f) {
                    swipedLeft = true
                    reveal(true)
                }
            }

            try {
                follow(first.position.x)
                while (true) {
                    val finger = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    if (finger.isConsumed) break
                    tracker.addPosition(finger.uptimeMillis, finger.position)
                    follow(finger.position.x)
                    finger.consume()
                    if (!finger.pressed) {
                        releaseVelocity = (-tracker.calculateVelocity().x)
                            .coerceIn(-900.dp.toPx(), 900.dp.toPx())
                        released = true
                        when (queueSwipeStop(distance, button, lane, startedOpen, swipedLeft, armed)) {
                            QueueSwipeStop.Closed -> reveal(false)
                            QueueSwipeStop.Revealed -> reveal(true)
                            QueueSwipeStop.Remove -> commit()
                        }
                        break
                    }
                }
            } finally {
                dragging = false
                armed = false
                if (!released) reveal(startedOpen)
            }
        }
    } else Modifier

    fun visibleWidth(): Float = distance + (lane - distance) * snapShift.coerceIn(0f, 1f)

    Box(modifier.fillMaxWidth().onSizeChanged { rowWidth = it.width }.clipToBounds().then(swipe)) {
        content(Modifier.graphicsLayer {
            val width = visibleWidth()
            val gap = revealGap * (width / button.coerceAtLeast(1f)).coerceIn(0f, 1f)
            translationX = -(width + gap)
        }.then(if (enabled && !removing) Modifier.semantics {
            customActions = listOf(CustomAccessibilityAction(label) { commit(); true })
        } else Modifier))

        // The capsule and glyph share one draw pass; movement does not remeasure the row,
        // move its touch target or force Compose to rebuild the title on every frame.
        Canvas(Modifier.matchParentSize()) {
            val width = visibleWidth()
            if (width <= .5f) return@Canvas
            val right = size.width - inset.toPx()
            val height = 40.dp.toPx().coerceAtMost(size.height)
            val left = right - width
            val radius = CornerRadius(height / 2f)
            drawRoundRect(RemoveRed, Offset(left, center.y - height / 2f), Size(width, height), radius)
            if (width < 16.dp.toPx()) return@Canvas
            val shift = snapShift.coerceIn(0f, 1f)
            val middle = left + width / 2f
            val cap = left + minOf(18.dp.toPx(), width / 2f)
            val x = middle + (cap - middle) * shift
            val glyphRadius = 7.dp.toPx()
            drawCircle(Color.White, glyphRadius, Offset(x, center.y))
            val halfLine = glyphRadius * .42f
            drawLine(RemoveRed, Offset(x - halfLine, center.y),
                Offset(x + halfLine, center.y), 1.2.dp.toPx(), StrokeCap.Round)
        }
        if (revealed && !dragging && !removing && enabled && button > 0f) {
            Box(Modifier.align(Alignment.CenterEnd).padding(end = inset)
                .width(with(density) { button.toDp() }).height(40.dp)
                .clip(CircleShape).semantics { contentDescription = label }
                .starsButtonAction(feedback = false, onClick = ::commit))
        }
    }
}

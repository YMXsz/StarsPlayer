package mx.starsplayer.music.scrollbar

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.node.requireDensity
import androidx.compose.ui.node.requireLayoutDirection
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.neoruaa.glasmio.core.LocalGlassColors
import mx.starsplayer.music.R
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * A trailing-edge scroll indicator for a bounded vertical viewport. Place it above its scrollable
 * sibling in a Box with `Modifier.align(Alignment.CenterEnd)`. [trackPadding] excludes fixed
 * headers, footers and safe areas. Touch can grab the visible thumb; a mouse can also seek on
 * the track. [reverseScrolling] matches a reversed ScrollState. Lazy layouts provide their own
 * direction.
 */
@Composable
fun GlasmioVerticalScrollBar(
    state: ScrollableState,
    modifier: Modifier = Modifier,
    trackPadding: PaddingValues = PaddingValues(0.dp),
    reverseScrolling: Boolean = false,
    contentEdgePullPx: Float = 0f,
    color: androidx.compose.ui.graphics.Color = LocalGlassColors.current.content,
    showFitEdgeFeedback: Boolean = false,
) {
    val adapter = rememberGlasmioScrollBarAdapter(state, reverseScrolling)
    GlasmioVerticalScrollBar(adapter, modifier, trackPadding, contentEdgePullPx, color)
    val fits by remember(adapter) { derivedStateOf { adapter.metrics == null } }
    if (showFitEdgeFeedback && fits) {
        // A menu whose commands all fit can still rubber-band. The elastic cue
        // looks like the real thumb, without advertising a nonexistent scroll range.
        Spacer(modifier.padding(trackPadding).width(TouchWidth).fillMaxHeight().drawBehind {
            val pullPx = kotlin.math.abs(contentEdgePullPx)
            val alpha = FastOutSlowInEasing.transform((pullPx / 13.dp.toPx()).coerceIn(0f, 1f))
            val height = size.height.roundToInt()
            val length = displayedThumbLength(height, .83f, pullPx).toFloat()
            if (alpha <= 0f || length <= 0f) return@drawBehind
            val width = 3.dp.toPx()
            val inset = 3.dp.toPx()
            drawRoundRect(color = color, alpha = alpha * .43f,
                topLeft = Offset(if (layoutDirection == LayoutDirection.Rtl) inset else size.width - inset - width,
                    if (contentEdgePullPx >= 0) 0f else size.height - length),
                size = Size(width, length), cornerRadius = CornerRadius(width / 2f))
        })
    }
}

@Composable
internal fun GlasmioVerticalScrollBar(
    adapter: GlasmioScrollBarController,
    modifier: Modifier = Modifier,
    trackPadding: PaddingValues = PaddingValues(0.dp),
    contentEdgePullPx: Float = 0f,
    color: androidx.compose.ui.graphics.Color = LocalGlassColors.current.content,
    revealOnPositionChange: Boolean = true,
) {
    val interaction = remember(adapter) { ThumbInteraction() }
    val edgePull = animateFloatAsState(
        targetValue = if (interaction.dragging) interaction.endStretch else kotlin.math.abs(contentEdgePullPx),
        animationSpec = if (interaction.dragging || contentEdgePullPx != 0f) snap() else spring(dampingRatio = 0.88f, stiffness = 660f),
        label = "scrollThumbEndStretch",
    )
    val opacity = remember(adapter) { Animatable(0f) }
    val highlight by animateFloatAsState(
        if (interaction.highlighted) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.90f, stiffness = 780f),
        label = "scrollThumbWidth",
    )
    val currentPull = rememberUpdatedState(contentEdgePullPx)
    LaunchedEffect(adapter) {
        var hadMetrics = false
        snapshotFlow {
            val offset = adapter.metrics?.fraction
            val active = interaction.highlighted || adapter.isScrollInProgress || kotlin.math.abs(currentPull.value) > .5f
            // A running scroll stays visible without restarting its fade timer on every frame.
            (if (offset != null && (active || !revealOnPositionChange)) 0.0 else offset) to active
        }.collectLatest { (offset, active) ->
            val wasScrollable = hadMetrics
            hadMetrics = offset != null
            if (offset == null) {
                opacity.snapTo(0f)
            } else if (active || wasScrollable) {
                opacity.snapTo(1f)
                if (!active) {
                    delay(650)
                    opacity.animateTo(0f, tween(240))
                }
            }
        }
    }

    val scope = rememberCoroutineScope()
    val seek = remember(adapter, scope) {
        { fraction: Float ->
            val metrics = adapter.metrics
            val target = fraction.coerceIn(0f, 1f)
            val changed = metrics != null && target.isFinite() &&
                target != metrics.fraction.toFloat()
            if (changed) scope.launch { adapter.drag(MutatePriority.UserInput) { scrollToFraction(target) } }
            changed
        }
    }
    // Position changes only require placement. Remeasure the thumb when its length changes.
    val thumbProportion by remember(adapter) { derivedStateOf { adapter.metrics?.thumbProportion ?: 1f } }
    val scrollable by remember(adapter) { derivedStateOf { adapter.metrics != null } }
    val description = stringResource(R.string.scroll_position)
    Layout(
        modifier = modifier.padding(trackPadding).width(TouchWidth).fillMaxHeight()
            .then(ThumbInputElement(adapter, interaction, opacity.asState(), edgePull)),
        content = {
            Spacer(
                Modifier
                    .onFocusChanged { interaction.focused = it.isFocused }
                    .onKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                        val metrics = adapter.metrics ?: return@onKeyEvent false
                        val current = metrics.fraction.toFloat()
                        val page = metrics.thumbProportion / (1f - metrics.thumbProportion)
                        when (event.key) {
                            Key.DirectionUp -> seek(current - .05f)
                            Key.DirectionDown -> seek(current + .05f)
                            Key.PageUp -> seek(current - page)
                            Key.PageDown -> seek(current + page)
                            Key.MoveHome -> seek(0f)
                            Key.MoveEnd -> seek(1f)
                            else -> false
                        }
                    }
                    .focusable(enabled = scrollable)
                    .semantics {
                        val metrics = adapter.metrics ?: return@semantics
                        contentDescription = description
                        val fraction = metrics.fraction.toFloat()
                        progressBarRangeInfo = ProgressBarRangeInfo(fraction.coerceIn(0f, 1f), 0f..1f)
                        setProgress(action = seek)
                    }
                    .drawBehind {
                        val alpha = opacity.value
                        if (alpha <= 0f) return@drawBehind
                        val width = (3f + 3f * highlight).dp.toPx()
                        val inset = 3.dp.toPx()
                        val left = if (layoutDirection == LayoutDirection.Rtl) inset else size.width - inset - width
                        drawRoundRect(
                            color = color,
                            alpha = alpha * (.36f + .26f * highlight),
                            topLeft = Offset(left, 0f),
                            size = Size(width, size.height),
                            cornerRadius = CornerRadius(width / 2f),
                        )
                    },
            )
        },
    ) { measurables, constraints ->
        val height = if (constraints.hasBoundedHeight) constraints.maxHeight else 0
        val width = constraints.maxWidth
        val length = displayedThumbLength(height, thumbProportion, edgePull.value)
        val thumbWidth = width.coerceAtMost(TouchWidth.roundToPx())
        val thumb = measurables.single().measure(Constraints.fixed(thumbWidth, length))
        layout(width, height) {
            if (length > 0) {
                val metrics = adapter.metrics ?: return@layout
                val offset = (height - length) * (interaction.dragFraction?.toDouble() ?: metrics.fraction)
                thumb.placeRelative(width - thumbWidth, offset.roundToInt().coerceIn(0, height - length))
            }
        }
    }
}

private val TouchWidth = 24.dp
private val MinLength = 32.dp

private fun thumbLength(track: Int, proportion: Float, minimum: Int): Int =
    if (track <= minimum || proportion >= 1f) 0
    else (track * proportion).roundToInt().coerceIn(minimum, track - 1)

private fun androidx.compose.ui.unit.Density.displayedThumbLength(track: Int, proportion: Float, pull: Float): Int {
    val normal = thumbLength(track, proportion, MinLength.roundToPx())
    if (normal == 0) return 0
    // Proportional shortening, anchored at the edge. Do not collapse a long
    // indicator to a dot, and preserve the same curve across different list lengths.
    val minimum = maxOf(12.dp.roundToPx(), (normal * .32f).roundToInt()).coerceIn(1, normal)
    val progress = (pull / (pull + 115.dp.toPx())).coerceIn(0f, 1f)
    return (normal + (minimum - normal) * progress).roundToInt().coerceIn(minimum, normal)
}

private class ThumbInteraction {
    var dragFraction by mutableStateOf<Float?>(null)
    var hovered by mutableStateOf(false)
    var dragging by mutableStateOf(false)
    var focused by mutableStateOf(false)
    var endStretch by mutableStateOf(0f)
    val highlighted get() = hovered || dragging || focused
}

private data class ThumbInputElement(
    val adapter: GlasmioScrollBarController,
    val interaction: ThumbInteraction,
    val opacity: State<Float>,
    val edgePull: State<Float>,
) : ModifierNodeElement<ThumbInputNode>() {
    override fun create() = ThumbInputNode(this)
    override fun update(node: ThumbInputNode) = node.update(this)
    override fun InspectorInfo.inspectableProperties() { name = "glasmioScrollThumb" }
}

/** Share the hit path so content links, swipes and the mouse wheel keep working under the track. */
private class ThumbInputNode(private var element: ThumbInputElement) : Modifier.Node(), PointerInputModifierNode {
    private var pointer: PointerId? = null
    private var grabCenterOffset = 0f
    private var dragTravel = 1f
    private var dragThumbHalf = 0f
    private var positions: Channel<Float>? = null
    private var dragJob: Job? = null

    override fun sharePointerInputWithSiblings() = true

    fun update(newElement: ThumbInputElement) {
        if (element.adapter !== newElement.adapter) onCancelPointerInput()
        element = newElement
    }

    override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) {
        if (pass == PointerEventPass.Final && pointerEvent.type == PointerEventType.Press) {
            // Scrollable checks isScrollInProgress on the initial down to catch an ongoing fling.
            // Start our mutation after that pass or the sibling can mistake it for its own fling.
            if (pointer != null && dragJob == null) positions?.let(::startDrag)
        }
        if (pass != PointerEventPass.Initial) return
        val metrics = element.adapter.metrics
        if (metrics == null) {
            onCancelPointerInput()
            return
        }
        val length = with(requireDensity()) {
            displayedThumbLength(bounds.height, metrics.thumbProportion, element.edgePull.value)
        }
        if (length == 0) {
            onCancelPointerInput()
            return
        }
        val travel = (bounds.height - length).toFloat()
        val active = pointer
        val change = if (active == null) pointerEvent.changes.firstOrNull()
            else pointerEvent.changes.firstOrNull { it.id == active }
        if (change == null) return
        val mouse = change.type == PointerType.Mouse
        val edgeDistance = if (requireLayoutDirection() == LayoutDirection.Rtl) change.position.x
            else bounds.width - change.position.x
        val hitWidth = with(requireDensity()) { (if (mouse) 12.dp else TouchWidth).toPx() }
        val inStrip = edgeDistance in 0f..hitWidth && change.position.y in 0f..bounds.height.toFloat()
        if (mouse) element.interaction.hovered = pointerEvent.type != PointerEventType.Exit && inStrip
        if (active != null) {
            if (change.isConsumed) {
                onCancelPointerInput()
                return
            }
            if (change.position.y != change.previousPosition.y) {
                // Keep the drag reference fixed while the drawn thumb compresses at an edge.
                val rawPosition = (change.position.y - grabCenterOffset - dragThumbHalf) / dragTravel
                val beyondEnd = ((rawPosition - 1f) * dragTravel).coerceAtLeast(0f)
                val beyondStart = (-rawPosition * dragTravel).coerceAtLeast(0f)
                element.interaction.endStretch = maxOf(beyondEnd, beyondStart)
                val target = rawPosition.coerceIn(0f, 1f)
                element.interaction.dragFraction = target
                positions?.trySend(target)
            }
            change.consume()
            if (!change.pressed) {
                positions?.close()
                pointer = null
                element.interaction.dragging = false
            }
            return
        }

        if (!change.changedToDown() || !inStrip || (mouse && !pointerEvent.buttons.isPrimaryPressed)) return
        if (!mouse && element.opacity.value <= 0f) return

        val start = travel * metrics.fraction.toFloat()
        val hitSlop = if (mouse) 0f else with(requireDensity()) { ((44.dp.toPx() - length) / 2f).coerceAtLeast(0f) }
        val onThumb = change.position.y in (start - hitSlop)..(start + length + hitSlop)
        if (!mouse && !onThumb) return
        change.consume()
        val targets = Channel<Float>(Channel.CONFLATED)
        dragJob?.cancel()
        dragJob = null
        positions = targets
        pointer = change.id
        dragTravel = travel
        dragThumbHalf = length / 2f
        grabCenterOffset = if (onThumb) change.position.y - start - dragThumbHalf else 0f
        element.interaction.endStretch = 0f
        element.interaction.dragging = true
        val initial = if (onThumb) metrics.fraction.toFloat()
            else ((change.position.y - dragThumbHalf) / travel).coerceIn(0f, 1f)
        element.interaction.dragFraction = initial
        if (!onThumb) targets.trySend(initial)
    }

    private fun startDrag(targets: Channel<Float>) {
        dragJob = coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                // A shared scrollable can start its own drag asynchronously when catching a fling.
                // Keep this pointer's accepted thumb grab until its targets close on release.
                element.adapter.drag(MutatePriority.PreventUserInput) {
                    for (target in targets) scrollToFraction(target)
                }
            } finally {
                targets.cancel()
                if (positions === targets) {
                    dragJob = null
                    positions = null
                    pointer = null
                    element.interaction.dragging = false
                    element.interaction.dragFraction = null
                }
            }
        }
    }

    override fun onCancelPointerInput() {
        positions?.cancel()
        positions = null
        dragJob?.cancel()
        dragJob = null
        pointer = null
        element.interaction.dragging = false
        element.interaction.hovered = false
        element.interaction.endStretch = 0f
        element.interaction.dragFraction = null
    }

    override fun onDetach() = onCancelPointerInput()
}

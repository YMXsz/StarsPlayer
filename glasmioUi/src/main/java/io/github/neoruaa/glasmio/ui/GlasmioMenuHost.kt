package io.github.neoruaa.glasmio.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.currentCompositionLocalContext
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints

// During the morph even a non-clickable descendant (such as a scroll container)
// can win hit testing. Let the page underneath participate from the very first DOWN.
internal object MenuPassThrough : ModifierNodeElement<MenuPassThrough.Node>() {
    override fun create() = Node()
    override fun update(node: Node) = Unit
    override fun equals(other: Any?) = other === this
    override fun hashCode() = javaClass.hashCode()

    class Node : Modifier.Node(), PointerInputModifierNode {
        override fun sharePointerInputWithSiblings() = true
        override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) = Unit
        override fun onCancelPointerInput() = Unit
    }
}

private class MenuLayer(
    val expanded: State<Boolean>,
    val allowNativeOutsideDrag: State<Boolean>,
    val dismiss: State<(Boolean) -> Unit>,
    val content: State<@Composable () -> Unit>,
)

private val LocalMenuLayers = staticCompositionLocalOf<MutableList<MenuLayer>?> { null }

/** Screen-level sibling of the page, so an outside drag belongs to the original scrollable. */
@Composable
fun GlasmioMenuHost(content: @Composable () -> Unit) {
    val layers = remember { mutableStateListOf<MenuLayer>() }
    CompositionLocalProvider(LocalMenuLayers provides layers) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(false, PointerEventPass.Initial)
                    val menu = layers.lastOrNull { it.expanded.value } ?: return@awaitEachGesture
                    // Suppress the underlying click. Leave all movement, including the
                    // first slop crossing and fling velocity samples, to the page.
                    // AndroidView's touch bridge needs an unconsumed DOWN to receive
                    // the rest of the gesture. A tap is still canceled at release.
                    if (!menu.allowNativeOutsideDrag.value) down.consume()
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        val dragged = (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                        if (!change.pressed || dragged) {
                            if (!dragged) change.consume()
                            if (menu.expanded.value) menu.dismiss.value(dragged)
                            break
                        }
                    }
                }
            }) { content() }
            for (layer in layers) key(layer) {
                layer.content.value()
                BackHandler(enabled = layer.expanded.value) { layer.dismiss.value(false) }
            }
        }
    }
}

@Composable
internal fun InWindowMenu(
    expanded: Boolean,
    allowNativeOutsideDrag: Boolean,
    dismiss: (dragged: Boolean) -> Unit,
    content: @Composable () -> Unit,
) {
    val layers = checkNotNull(LocalMenuLayers.current) { "In-window menus require GlasmioMenuHost" }
    val locals = currentCompositionLocalContext
    val body = rememberUpdatedState<@Composable () -> Unit> {
        CompositionLocalProvider(locals) { content() }
    }
    val open = rememberUpdatedState(expanded)
    val close = rememberUpdatedState(dismiss)
    val nativeOutsideDrag = rememberUpdatedState(allowNativeOutsideDrag)
    val layer = remember { MenuLayer(open, nativeOutsideDrag, close, body) }
    DisposableEffect(layers, layer) {
        layers.add(layer)
        onDispose { layers.remove(layer) }
    }
}

// A fixed menu must not register a scroll gesture at all: the menu host owns drag selection.
@Composable
fun Modifier.menuContentScroll(state: ScrollState, allowScrolling: Boolean = true): Modifier =
    if (allowScrolling && LocalIosPopupMenuInteractive.current) verticalScroll(state, enabled = state.maxValue > 0)
    else clipToBounds().layout { measurable, constraints ->
        val child = measurable.measure(constraints.copy(maxHeight = Constraints.Infinity))
        layout(child.width, child.height.coerceIn(constraints.minHeight, constraints.maxHeight)) {
            child.place(0, if (allowScrolling) -state.value else 0)
        }
    }

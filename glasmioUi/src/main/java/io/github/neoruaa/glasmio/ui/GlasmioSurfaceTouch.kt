package io.github.neoruaa.glasmio.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import io.github.neoruaa.glasmio.glass.PressHighlightRenderer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import io.github.neoruaa.glasmio.glass.GlassPressHighlight
import io.github.neoruaa.glasmio.glass.InteractiveHighlight
import kotlinx.coroutines.CoroutineScope

/** Keep the finger in screen space, then project it through the live glass layer. */
class GlasmioSurfaceTouch internal constructor(scope: CoroutineScope) {
    private var point by mutableStateOf(Offset.Unspecified)
    private var start by mutableStateOf(Offset.Unspecified)
    private var target: LayoutCoordinates? = null
    private var insetPx = 0f

    private val renderer = PressHighlightRenderer()
    val highlight = InteractiveHighlight(scope) { size, _ -> localPoint(size) }
    val delta: Offset
        get() = if (point.isValid() && start.isValid()) point - start else Offset.Zero

    private fun localPoint(size: Size): Offset {
        val layer = target?.takeIf { it.isAttached }
        val screen = point
        val projected = if (layer != null && screen.isValid()) {
            runCatching { layer.screenToLocal(screen) + Offset(insetPx, insetPx) }.getOrDefault(Offset.Unspecified)
        } else Offset.Unspecified
        return boundedGlassTouch(projected, size)
    }

    fun sample(size: Size): GlassPressHighlight {
        val p = localPoint(size)
        return GlassPressHighlight(
            progress = highlight.pressProgress,
            position = Offset(p.x / size.width.coerceAtLeast(1f), p.y / size.height.coerceAtLeast(1f)),
            glowProgress = highlight.glowProgress,
            dissipationProgress = highlight.dissipationProgress,
        )
    }

    fun glowModifier(isDark: Boolean): Modifier = Modifier.drawWithContent {
        val glow = highlight.glowProgress
        if (glow > 0f) {
            renderer.draw(this, glow, localPoint(size), isDark = isDark,
                dissipationProgress = highlight.dissipationProgress)
        }
        drawContent()
    }

    fun targetModifier(inset: Float = 0f): Modifier = Modifier.onGloballyPositioned {
        target = it
        insetPx = inset
    }

    fun inputModifier(enabled: Boolean = true, followFinger: Boolean = true): Modifier = if (!enabled) Modifier
    else Modifier.composed {
        val host = remember { arrayOfNulls<LayoutCoordinates>(1) }
        Modifier.onGloballyPositioned { host[0] = it }
            .pointerInput(this@GlasmioSurfaceTouch, followFinger) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val coordinates = host[0]?.takeIf { it.isAttached } ?: return@awaitEachGesture
                    val first = coordinates.localToScreen(down.position)
                    if (!first.isValid()) return@awaitEachGesture
                    start = first
                    point = first
                    highlight.startPress(Offset.Zero)
                    try {
                        while (true) {
                            val change = awaitPointerEvent(PointerEventPass.Initial).changes
                                .firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            if (followFinger && coordinates.isAttached) {
                                val current = coordinates.localToScreen(change.position)
                                if (current.isValid()) point = current
                            }
                        }
                    } finally {
                        highlight.endPress()
                        start = Offset.Unspecified
                    }
                }
            }
    }
}

private fun Offset.isValid(): Boolean = this != Offset.Unspecified && x.isFinite() && y.isFinite()

internal fun boundedGlassTouch(point: Offset, size: Size): Offset {
    val width = size.width.takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f
    val height = size.height.takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f
    return if (!point.isValid()) Offset(width / 2f, height / 2f)
    else Offset(point.x.coerceIn(0f, width), point.y.coerceIn(0f, height))
}

@Composable
fun rememberGlasmioSurfaceTouch(): GlasmioSurfaceTouch {
    val scope = rememberCoroutineScope()
    return remember(scope) { GlasmioSurfaceTouch(scope) }
}
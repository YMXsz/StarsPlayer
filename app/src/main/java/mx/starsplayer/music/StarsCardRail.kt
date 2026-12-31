package mx.starsplayer.music

import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.min
import top.yukonga.miuix.kmp.utils.LocalOverScrollState
import top.yukonga.miuix.kmp.utils.OverScrollState
import top.yukonga.miuix.kmp.utils.overScrollHorizontal

private const val FadeLeft = 1
private const val FadeRight = 2

internal fun cardRailInteriorEdges(left: Float, right: Float, windowWidth: Int): Int {
    if (left >= right || windowWidth <= 0) return 0
    return (if (left > 1f && left < windowWidth - 1f) FadeLeft else 0) or
        (if (right > 1f && right < windowWidth - 1f) FadeRight else 0)
}

internal fun cardRailFadeEdges(
    interior: Int,
    ltr: Boolean,
    canScrollBackward: Boolean,
    canScrollForward: Boolean,
    pulling: Boolean,
): Int {
    if (pulling) return interior
    val left = if (ltr) canScrollBackward else canScrollForward
    val right = if (ltr) canScrollForward else canScrollBackward
    return interior and ((if (left) FadeLeft else 0) or (if (right) FadeRight else 0))
}

/** All artwork/song shelves use the same X-only spring, even when there is no ordinary scroll range. */
@Composable
internal fun StarsCardRail(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    horizontalArrangement: Arrangement.Horizontal = Arrangement.Start,
    snapToStart: Boolean = false,
    content: LazyListScope.() -> Unit,
) {
    val bounce = remember { OverScrollState() }
    val interiorEdges = remember { mutableIntStateOf(0) }
    val window = LocalWindowInfo.current
    val page = LocalAlbumSceneCoordinates.current
    val ltr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val fadeEdges = remember(bounce, state, ltr) {
        derivedStateOf {
            val inside = interiorEdges.intValue
            if (inside == 0) 0 else cardRailFadeEdges(
                inside, ltr, state.canScrollBackward, state.canScrollForward, bounce.isOverScrollActive,
            )
        }
    }
    CompositionLocalProvider(LocalOverScrollState provides bounce) {
        LazyRow(
            modifier = modifier.fillMaxWidth()
                .onGloballyPositioned {
                    // The navigation shell translates both pages during the paired slide. A
                    // full-width shelf still touches its own page edges: comparing against
                    // the window would briefly make every shelf fade into the page ground,
                    // producing a pale (or black on dark theme) band beside the departing page.
                    val scene = page?.layout?.takeIf { root -> root.isAttached && it.isAttached && root.size.width > 0 }
                    if (page != null && scene == null) return@onGloballyPositioned
                    val left = scene?.localPositionOf(it, Offset.Zero)?.x ?: it.positionInWindow().x
                    val right = scene?.localPositionOf(it, Offset(it.size.width.toFloat(), 0f))?.x
                        ?: (left + it.size.width)
                    interiorEdges.intValue = cardRailInteriorEdges(left, right, scene?.size?.width ?: window.containerSize.width)
                }
                .graphicsLayer {
                    // Isolate the row only when the same draw pass needs a destination alpha mask.
                    compositingStrategy = if (fadeEdges.value == 0) CompositingStrategy.Auto
                        else CompositingStrategy.Offscreen
                }
                .drawWithCache {
                    val width = min(24.dp.toPx(), size.width * .25f)
                    val clear = Color.Black.copy(alpha = 0f)
                    val left = Brush.horizontalGradient(listOf(clear, Color.Black), 0f, width)
                    val right = Brush.horizontalGradient(listOf(Color.Black, clear), size.width - width, size.width)
                    onDrawWithContent {
                        drawContent()
                        val edges = fadeEdges.value
                        if (edges == 0 || width <= 0f) return@onDrawWithContent
                        if (edges and FadeLeft != 0)
                            drawRect(left, size = Size(width, size.height), blendMode = BlendMode.DstIn)
                        if (edges and FadeRight != 0) drawRect(right, topLeft = Offset(size.width - width, 0f),
                            size = Size(width, size.height), blendMode = BlendMode.DstIn)
                    }
                }
                // The nested spring consumes only unhandled horizontal input. Unlike LazyRow's
                // overscroll effect, it also receives drags if every card fits inside the viewport.
                .overScrollHorizontal(),
            state = state,
            contentPadding = contentPadding,
            horizontalArrangement = horizontalArrangement,
            flingBehavior = if (snapToStart) rememberSnapFlingBehavior(state, snapPosition = SnapPosition.Start) else ScrollableDefaults.flingBehavior(),
            overscrollEffect = null,
            content = content,
        )
    }
}
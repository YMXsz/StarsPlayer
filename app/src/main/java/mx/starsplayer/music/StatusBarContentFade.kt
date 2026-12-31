package mx.starsplayer.music

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity

internal val LocalStatusBarContentFadeApplied = compositionLocalOf { false }

/** The fade occupies only the real, visible status-bar band in window coordinates. */
internal fun statusBarContentFadeExtent(statusHeightPx: Float, windowTopPx: Float, bodyHeightPx: Float): Float =
    if (!statusHeightPx.isFinite() || statusHeightPx <= 0f || !windowTopPx.isFinite() ||
        !bodyHeightPx.isFinite() || bodyHeightPx <= 0f) 0f
    else (statusHeightPx - windowTopPx).coerceIn(0f, bodyHeightPx)

/** Only a real measured foreground control may override the ordinary system edge. */
internal fun scrollingContentFadeBottom(statusHeightPx: Float, measuredControlTopPx: Float?): Float =
    measuredControlTopPx?.takeIf { it.isFinite() }?.coerceAtLeast(0f)
        ?: statusHeightPx.takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f

internal fun statusBarContentOpacity(windowY: Float, statusHeightPx: Float): Float =
    if (!statusHeightPx.isFinite() || statusHeightPx <= 0f || !windowY.isFinite()) 1f
    else (windowY / statusHeightPx).coerceIn(0f, 1f)

/**
 * Apply to the scrolling foreground only, after any static page background modifier.
 * The top band is isolated for DstIn; the rest is drawn normally without a full-page
 * offscreen allocation. The gradient is fixed to the actual window, not scroll offset.
 */
@Composable
internal fun Modifier.statusBarContentFade(fadeBottomInWindow: (() -> Float)? = null, singlePass: Boolean = false): Modifier {
    if (LocalStatusBarContentFadeApplied.current) return this
    val height = WindowInsets.statusBars.getTop(LocalDensity.current).toFloat()
    if (height <= 0f && fadeBottomInWindow == null) return this
    val windowTop = remember { mutableFloatStateOf(Float.POSITIVE_INFINITY) }
    return onGloballyPositioned { windowTop.floatValue = it.positionInWindow().y }
        .then(if (singlePass) Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen } else Modifier)
        .drawWithCache {
            val top = windowTop.floatValue
            val bottom = scrollingContentFadeBottom(height, fadeBottomInWindow?.invoke())
            val extent = statusBarContentFadeExtent(bottom, top, size.height)
            if (extent <= 0f || size.width <= 0f) {
                onDrawWithContent { drawContent() }
            } else {
                val mask = Brush.verticalGradient(
                    colors = listOf(Color.Transparent, Color.Black),
                    startY = -top, endY = bottom - top,
                )
                val band = Rect(0f, 0f, size.width, extent)
                val paint = Paint()
                if (singlePass) onDrawWithContent {
                    drawContent()
                    drawRect(mask, size = Size(size.width, extent), blendMode = BlendMode.DstIn)
                } else onDrawWithContent {
                    // Draw non-overlapping lower and upper bands. Never multiply the
                    // alpha of the page ground, toolbar or status icons.
                    if (extent < size.height) clipRect(top = extent) {
                        this@onDrawWithContent.drawContent()
                    }
                    val canvas = drawContext.canvas
                    canvas.saveLayer(band, paint)
                    try {
                        clipRect(bottom = extent) {
                            this@onDrawWithContent.drawContent()
                            drawRect(mask, blendMode = BlendMode.DstIn)
                        }
                    } finally {
                        canvas.restore()
                    }
                }
            }
        }
}

/** Direct lazy bodies use the same owner marker to prevent nested/double attenuation. */
@Composable
internal fun StatusBarFadeBody(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier.statusBarContentFade()) {
        CompositionLocalProvider(LocalStatusBarContentFadeApplied provides true, content = { content() })
    }
}

/** Title glass still owns its original lower region, never the system status band. */
@Composable
internal fun Modifier.excludeStatusBarBand(): Modifier {
    val height = WindowInsets.statusBars.getTop(LocalDensity.current).toFloat()
    if (height <= 0f) return this
    val windowTop = remember { mutableFloatStateOf(Float.POSITIVE_INFINITY) }
    return onGloballyPositioned { windowTop.floatValue = it.positionInWindow().y }
        .drawWithCache {
            val extent = statusBarContentFadeExtent(height, windowTop.floatValue, size.height)
            onDrawWithContent {
                if (extent <= 0f) drawContent()
                else if (extent < size.height) clipRect(top = extent) { this@onDrawWithContent.drawContent() }
            }
        }
}
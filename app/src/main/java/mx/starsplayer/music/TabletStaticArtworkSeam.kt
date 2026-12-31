package mx.starsplayer.music

import android.graphics.RenderEffect
import android.graphics.Shader
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt

/**
 * Keep the original full-bleed still sharp. A narrow, independent spill is
 * derived from its own edge pixels and drawn outside the local artwork bounds;
 * the screen's own leading edge receives no feather, and the top stays intact.
 * The existing artwork renderer controls the bottom fade.
 */
@Composable
internal fun Modifier.tabletStaticArtworkSeam(
    progress: () -> Float,
    hasLeadingMargin: () -> Boolean,
): Modifier {
    val source = rememberGraphicsLayer()
    val leading = rememberGraphicsLayer()
    val trailing = rememberGraphicsLayer()
    val leadingMask = rememberGraphicsLayer()
    val trailingMask = rememberGraphicsLayer()
    return drawWithCache {
        val pictureWidth = size.width.coerceAtLeast(1f)
        val pictureHeight = size.height.coerceAtLeast(1f)
        val sampleWidth = 112f
        val factor = sampleWidth / pictureWidth
        val sampleHeight = (pictureHeight * factor).roundToInt().coerceAtLeast(1)
        val outside = 14f
        val inside = 4f
        val sample = IntSize((outside + inside).roundToInt(), sampleHeight)
        val vertical = sampleHeight / pictureHeight
        val reflection = outside / (pictureWidth * .01f).coerceAtLeast(1f)
        for (layer in listOf(leading, trailing)) {
            layer.renderEffect = RenderEffect.createBlurEffect(2.35f, 2.35f, Shader.TileMode.CLAMP)
                .asComposeRenderEffect()
        }
        leadingMask.compositingStrategy = CompositingStrategy.Offscreen
        trailingMask.compositingStrategy = CompositingStrategy.Offscreen
        val leadBrush = Brush.horizontalGradient(
            0f to Color.Transparent, .22f to Color.Black.copy(alpha = .19f),
            .78f to Color.Black, 1f to Color.Transparent, startX = 0f, endX = sample.width.toFloat(),
        )
        val tailBrush = Brush.horizontalGradient(
            0f to Color.Transparent, .22f to Color.Black,
            .78f to Color.Black.copy(alpha = .19f), 1f to Color.Transparent,
            startX = 0f, endX = sample.width.toFloat(),
        )
        fun recordSpill(side: GraphicsLayer, mask: GraphicsLayer, left: Boolean, alpha: Float) {
            side.record(size = sample) {
                val edge = if (left) outside else inside
                if (left) {
                    clipRect(right = edge) {
                        translate(edge, 0f) { scale(-reflection, vertical, Offset.Zero) { drawLayer(source) } }
                    }
                    clipRect(left = edge) {
                        translate(edge, 0f) { scale(factor, vertical, Offset.Zero) { drawLayer(source) } }
                    }
                } else {
                    clipRect(right = edge) {
                        translate(edge - pictureWidth * factor, 0f) {
                            scale(factor, vertical, Offset.Zero) { drawLayer(source) }
                        }
                    }
                    clipRect(left = edge) {
                        translate(edge + pictureWidth * reflection, 0f) {
                            scale(-reflection, vertical, Offset.Zero) { drawLayer(source) }
                        }
                    }
                }
            }
            mask.record(size = sample) {
                drawLayer(side)
                drawRect(if (left) leadBrush else tailBrush, blendMode = BlendMode.DstIn)
            }
            mask.alpha = alpha
        }
        onDrawWithContent {
            val t = progress().coerceIn(0f, 1f)
            // No fixed bounds are drawn while the regular album card is
            // expanding. Only once its true edges reach the presentation pane
            // do their pixel-derived diffuse strips become visible.
            val alpha = ((t - .78f) / .22f).coerceIn(0f, 1f)
            if (alpha <= 0f) {
                drawContent()
            } else {
                source.record { this@onDrawWithContent.drawContent() }
                drawLayer(source)
                if (hasLeadingMargin()) {
                    recordSpill(leading, leadingMask, true, alpha)
                    translate(-outside / factor, 0f) {
                        scale(1f / factor, 1f / vertical, Offset.Zero) { drawLayer(leadingMask) }
                    }
                }
                recordSpill(trailing, trailingMask, false, alpha)
                translate(pictureWidth - inside / factor, 0f) {
                    scale(1f / factor, 1f / vertical, Offset.Zero) { drawLayer(trailingMask) }
                }
            }
        }
    }
}
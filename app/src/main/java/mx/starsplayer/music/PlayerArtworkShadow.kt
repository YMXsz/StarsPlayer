package mx.starsplayer.music

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.DropShadowScope
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import kotlin.math.ceil
import kotlin.math.max
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * One size-responsive, softly diffused shadow. Smaller covers have only a
 * faint downward shadow; large covers acquire more evenly distributed ambient
 * shadow. The existing Compose shadow node remains the sole blurred layer.
 */
internal data class PlayerArtworkShadowSpec(
    val radius: Float,
    val spread: Float,
    val offsetY: Float,
    val alpha: Float,
)

private fun artworkShadowRamp(size: Float, start: Float, end: Float): Float {
    val t = ((size - start) / (end - start)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

internal fun playerArtworkShadowSpec(edgeDp: Float): PlayerArtworkShadowSpec {
    val normal = artworkShadowRamp(edgeDp, 220f, 320f)
    val ambient = artworkShadowRamp(edgeDp, 340f, 520f)

    // A large cover needs stronger local contact contrast, not a wider
    // diffuse halo. Keep handset/small artwork exactly as before.
    val radius = 6f + 16f * normal - ambient
    return PlayerArtworkShadowSpec(
        radius = radius,
        spread = -4f * normal + 5f * ambient,
        offsetY = radius * (.64f - .43f * ambient),
        alpha = .035f + .275f * normal + .25f * ambient,
    )
}

internal fun DropShadowScope.applyPlayerArtworkShadow(
    renderedEdge: Dp,
    layerScale: Float = 1f,
    visibility: Float = 1f,
) {
    val spec = playerArtworkShadowSpec(renderedEdge.value)
    val scale = layerScale.coerceAtLeast(.01f)
    radius = spec.radius.dp.toPx() / scale
    spread = spec.spread.dp.toPx() / scale
    offset = Offset(0f, spec.offsetY.dp.toPx() / scale)
    color = Color.Black
    alpha = spec.alpha * visibility.coerceIn(0f, 1f)
}
// Render the same single cached alpha mask in the full foreground viewport,
// outside the small artwork graphics layer's raster bounds. Position/visibility
// update during draw; a stationary-size cover sliding beside the queue or lyrics
// does not rerasterize the mask. Reserve the full Gaussian tail explicitly.
internal fun Modifier.viewportPlayerArtworkShadow(
    renderedEdge: () -> Dp,
    corner: () -> Dp,
    artworkAspect: () -> Float,
    left: () -> Dp,
    top: () -> Dp,
    visibility: () -> Float,
): Modifier = drawWithCache {
    val rendered = renderedEdge()
    val edgePx = rendered.roundToPx().coerceAtLeast(1)
    val fitted = fitArtworkRectangle(edgePx, edgePx, artworkAspect())
    val spec = playerArtworkShadowSpec(rendered.value)
    val blur = spec.radius.dp.toPx()
    val spread = spec.spread.dp.toPx()
    val padding = ceil(blur * 3f + max(spread, 0f)).toInt().coerceAtLeast(1)
    val w = fitted.width
    val h = fitted.height
    val mask = android.graphics.Bitmap.createBitmap(w + padding * 2, h + padding * 2,
        android.graphics.Bitmap.Config.ALPHA_8)
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.BLACK
        maskFilter = android.graphics.BlurMaskFilter(blur.coerceAtLeast(.1f), android.graphics.BlurMaskFilter.Blur.NORMAL)
    }
    val r = (corner().toPx() + spread).coerceAtLeast(0f)
    if (w + spread * 2 > 0f && h + spread * 2 > 0f)
        android.graphics.Canvas(mask).drawRoundRect(
            padding - spread, padding - spread, padding + w + spread,
            padding + h + spread, r, r, paint)
    val image = mask.asImageBitmap()
    val tint = ColorFilter.tint(Color.Black)
    val y = spec.offsetY.dp.toPx()
    onDrawBehind {
        drawImage(image, topLeft = Offset(left().roundToPx() + (edgePx - w) / 2f - padding,
            top().roundToPx() + (edgePx - h) / 2f - padding + y),
            colorFilter = tint, alpha = spec.alpha * visibility().coerceIn(0f, 1f))
    }
}
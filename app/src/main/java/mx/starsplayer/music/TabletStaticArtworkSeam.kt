package mx.starsplayer.music

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope

/** Smooth inward feather, using the existing ambient field. No reflected strip
 * or second blurred layer. The physical leading edge is sharp in split mode. */
internal fun DrawScope.drawTabletStaticArtworkSeam(progress: Float, leadingMargin: Float) {
    val t = ((progress - .45f) / .55f).coerceIn(0f, 1f)
    val strength = t * t * (3f - 2f * t)
    if (strength <= 0f) return
    val span = (size.width * .105f).coerceAtLeast(1f)
    fun a(alpha: Float, weight: Float) = Color.Black.copy(alpha = 1f - (1f - alpha) * weight)
    val lead = strength * leadingMargin.coerceIn(0f, 1f)
    if (lead > 0f) drawRect(
        Brush.horizontalGradient(
            0f to a(0f, lead), .20f to a(.10f, lead), .50f to a(.50f, lead),
            .80f to a(.90f, lead), 1f to Color.Black, startX = 0f, endX = span,
        ),
        size = Size(span, size.height), blendMode = BlendMode.DstIn,
    )
    val start = size.width - span
    drawRect(
        Brush.horizontalGradient(
            0f to Color.Black, .20f to a(.90f, strength), .50f to a(.50f, strength),
            .80f to a(.10f, strength), 1f to a(0f, strength), startX = start, endX = size.width,
        ),
        topLeft = Offset(start, 0f), size = Size(span, size.height), blendMode = BlendMode.DstIn,
    )
}

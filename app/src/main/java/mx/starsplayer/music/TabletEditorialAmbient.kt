package mx.starsplayer.music

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt

internal fun tabletEditorialIsPortrait(aspect: Float): Boolean =
    aspect.isFinite() && aspect > 0f && aspect < .92f

internal data class TabletEditorialFrame(
    val width: Dp, val height: Dp, val top: Dp, val visibleHeight: Dp,
    val centeredLeft: Dp, val splitLeft: Dp, val staticFullBleed: Boolean = false,
    val centeredWidth: Dp = width, val centeredHeight: Dp = height,
    val centeredVisibleHeight: Dp = visibleHeight,
) {
    fun left(pane: Float) = lerp(centeredLeft, splitLeft, pane.coerceIn(0f, 1f))
    fun widthAt(pane: Float) = lerp(centeredWidth, width, pane.coerceIn(0f, 1f))
    fun heightAt(pane: Float) = lerp(centeredHeight, height, pane.coerceIn(0f, 1f))
    fun visibleHeightAt(pane: Float) = lerp(centeredVisibleHeight, visibleHeight, pane.coerceIn(0f, 1f))
    fun geometry(pane: Float = 1f): EditorialArtworkGeometry {
        val w = widthAt(pane).value
        val h = heightAt(pane).value
        val end = visibleHeightAt(pane).value.coerceIn(1f, h)
        val start = (end - w * (if (staticFullBleed) .15f else .19f)).coerceAtLeast(0f)
        return EditorialArtworkGeometry(w, h, start, end)
    }
}

private data class TabletAmbientFrames(val center: ImageBitmap, val detail: ImageBitmap)

/** One independent full-canvas colour field. The actual cropped poster is
 * sampled at small resolution, then broadened away from the clear image.
 * Both endpoints are prepared once; a pane transition never resamples artwork.
 * Video retains its one live texture in the foreground illustration layer. */
@Composable
internal fun TabletEditorialAmbient(
    poster: Bitmap?, frame: TabletEditorialFrame, viewportWidth: Dp, viewportHeight: Dp,
    pane: () -> Float, opacity: () -> Float, background: Color, modifier: Modifier = Modifier,
) {
    val frames by produceState<TabletAmbientFrames?>(null, poster, frame, viewportWidth, viewportHeight, background) {
        value = withContext(Dispatchers.Default) {
            runCatching { tabletAmbientFrames(poster, frame, viewportWidth, viewportHeight, background) }.getOrNull()
        }
    }
    val fallback = remember(background) {
        // Only during asynchronous preparation; its hue still belongs to the image.
        val maximum = maxOf(background.red, background.green, background.blue, .001f)
        val gain = minOf(.7f, .46f / maximum)
        Color(background.red * gain, background.green * gain, background.blue * gain)
    }
    Canvas(modifier.graphicsLayer { alpha = opacity().coerceIn(0f, 1f) }) {
        val field = frames
        if (field == null) drawRect(fallback)
        else {
            val target = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1))
            val p = pane().coerceIn(0f, 1f)
            if (p < 1f) drawImage(field.center, dstSize = target)
            if (p > 0f) drawImage(field.detail, dstSize = target, alpha = p)
        }
    }
}

private fun tabletAmbientFrames(
    poster: Bitmap?, frame: TabletEditorialFrame, viewportWidth: Dp, viewportHeight: Dp, background: Color,
): TabletAmbientFrames {
    val sourceWidth = 36
    val sourceHeight = (sourceWidth * frame.height.value / frame.width.value).roundToInt().coerceIn(32, 64)
    val sample = Bitmap.createBitmap(sourceWidth, sourceHeight, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(sample)
    canvas.drawColor(android.graphics.Color.rgb((background.red * 255).roundToInt(),
        (background.green * 255).roundToInt(), (background.blue * 255).roundToInt()))
    if (poster != null && !poster.isRecycled) {
        val bitmap = if (poster.config == Bitmap.Config.HARDWARE) poster.copy(Bitmap.Config.ARGB_8888, false) else poster
        if (bitmap != null) try {
            // Match the foreground Crop + TopCenter alignment rather than stretch.
            val scale = maxOf(sourceWidth.toFloat() / bitmap.width, sourceHeight.toFloat() / bitmap.height)
            val w = bitmap.width * scale
            val h = bitmap.height * scale
            val x = (sourceWidth - w) * .5f
            canvas.drawBitmap(bitmap, null, RectF(x, 0f, x + w, h), Paint(Paint.FILTER_BITMAP_FLAG))
        } finally { if (bitmap !== poster) bitmap.recycle() }
    }
    val pixels = IntArray(sourceWidth * sourceHeight)
    sample.getPixels(pixels, 0, sourceWidth, 0, 0, sourceWidth, sourceHeight)
    sample.recycle()
    // Integral sums make the progressively wider area samples constant-time.
    val stride = sourceWidth + 1
    val sums = Array(3) { FloatArray(stride * (sourceHeight + 1)) }
    for (y in 1..sourceHeight) for (x in 1..sourceWidth) {
        val pixel = pixels[(y - 1) * sourceWidth + x - 1]
        val i = y * stride + x
        for (c in 0..2) sums[c][i] = ((pixel ushr (16 - c * 8)) and 255).toFloat() +
            sums[c][i - 1] + sums[c][i - stride] - sums[c][i - stride - 1]
    }
    fun sum(c: Int, x0: Int, y0: Int, x1: Int, y1: Int) =
        sums[c][y1 * stride + x1] - sums[c][y0 * stride + x1] - sums[c][y1 * stride + x0] + sums[c][y0 * stride + x0]
    val global = FloatArray(3) { sum(it, 0, 0, sourceWidth, sourceHeight) / (sourceWidth * sourceHeight) }
    val outputWidth = 144
    val outputHeight = (outputWidth * viewportHeight.value / viewportWidth.value).roundToInt().coerceIn(48, 144)
    fun field(pane: Float, detail: Boolean): ImageBitmap {
        val left = frame.left(pane)
        val width = frame.widthAt(pane).value
        val height = frame.heightAt(pane).value
        val visibleHeight = frame.visibleHeightAt(pane).value
        val output = IntArray(outputWidth * outputHeight)
        for (y in 0 until outputHeight) for (x in 0 until outputWidth) {
            val u = ((x + .5f) / outputWidth * viewportWidth.value - left.value) / width
            val v = ((y + .5f) / outputHeight * viewportHeight.value - frame.top.value) / height
            val outside = hypot(maxOf(-u, u - 1f, 0f), maxOf(-v, v - 1f, 0f))
            val lowerBand = ((v - visibleHeight / height + .08f) / .40f).coerceIn(0f, 1f)
            val distance = (outside / .85f).coerceIn(0f, 1f)
            val spread = (.10f + .48f * distance + .22f * lowerBand).coerceAtMost(.85f)
            val cx = u.coerceIn(0f, 1f) * sourceWidth
            val cy = v.coerceIn(0f, 1f) * sourceHeight
            val radiusX = spread * sourceWidth
            val radiusY = spread * sourceHeight
            val x0 = floor(cx - radiusX).toInt().coerceIn(0, sourceWidth - 1)
            val y0 = floor(cy - radiusY).toInt().coerceIn(0, sourceHeight - 1)
            val x1 = ceil(cx + radiusX).toInt().coerceIn(x0 + 1, sourceWidth)
            val y1 = ceil(cy + radiusY).toInt().coerceIn(y0 + 1, sourceHeight)
            val area = (x1 - x0) * (y1 - y0)
            val diffuse = (.12f + .62f * distance + .17f * lowerBand).coerceAtMost(.9f)
            val r = (sum(0, x0, y0, x1, y1) / area) * (1f - diffuse) + global[0] * diffuse
            val g = (sum(1, x0, y0, x1, y1) / area) * (1f - diffuse) + global[1] * diffuse
            val b = (sum(2, x0, y0, x1, y1) / area) * (1f - diffuse) + global[2] * diffuse
            val luma = .2126f * r + .7152f * g + .0722f * b
            val textSide = if (detail) ((u - .95f) / .55f).coerceIn(0f, 1f) else 0f
            // Colour remains source-derived. Lower exposure only under the
            // playback controls and reading pane; don't add a black rectangle.
            val contrast = maxOf(lowerBand, textSide, distance * .5f)
            val ceiling = 185f - 70f * contrast
            val gain = minOf(1f - .20f * contrast, ceiling / luma.coerceAtLeast(1f))
            output[y * outputWidth + x] = android.graphics.Color.rgb(
                (r * gain).roundToInt().coerceIn(0, 255), (g * gain).roundToInt().coerceIn(0, 255), (b * gain).roundToInt().coerceIn(0, 255))
        }
        return Bitmap.createBitmap(output, outputWidth, outputHeight, Bitmap.Config.ARGB_8888).apply { prepareToDraw() }.asImageBitmap()
    }
    return TabletAmbientFrames(field(0f, false), field(1f, true))
}
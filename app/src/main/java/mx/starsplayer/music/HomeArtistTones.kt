package mx.starsplayer.music

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import kotlin.math.roundToInt

internal data class HomeArtistTones(val top: Color, val bottom: Color, val disc: Color) {
    companion object {
        val Neutral = HomeArtistTones(Color(0xFF343A40), Color(0xFF68747C), Color(0xFFC3C8CC))
    }
}

internal fun homeArtistTones(bitmap: Bitmap): HomeArtistTones {
    val side = 28
    val pixels = IntArray(side * side) { i ->
        bitmap.getPixel((i % side) * (bitmap.width - 1) / (side - 1),
            (i / side) * (bitmap.height - 1) / (side - 1))
    }
    return homeArtistTones(pixels)
}

/** Saturated logo/details contribute even when most of the portrait is white.
 * A hue is selected from the visible artwork, with a neutral fallback. */
internal fun homeArtistTones(pixels: IntArray): HomeArtistTones {
    val bins = FloatArray(24)
    var count = 0
    var valueSum = 0f
    for (pixel in pixels) {
        if ((pixel ushr 24) < 128) continue
        val r = (pixel ushr 16 and 255) / 255f
        val g = (pixel ushr 8 and 255) / 255f
        val b = (pixel and 255) / 255f
        val hi = maxOf(r,g,b)
        val lo = minOf(r,g,b)
        val delta = hi - lo
        count++
        valueSum += hi
        if (delta < .08f || hi < .15f) continue
        val hue = when (hi) {
            r -> (g - b) / delta
            g -> (b - r) / delta + 2f
            else -> (r - g) / delta + 4f
        }.let { (it * 60f + 360f) % 360f }
        bins[(hue / 15f).roundToInt() % bins.size] += delta * delta
    }
    if (count == 0) return HomeArtistTones.Neutral
    val best = bins.indices.maxBy { bins[it] + .5f * (bins[(it + 1) % 24] + bins[(it + 23) % 24]) }
    val strength = bins[best] + bins[(best + 1) % 24] + bins[(best + 23) % 24]
    val saturation = if (strength < count * .004f) 0f else .67f
    if (saturation == 0f) {
        val v = (.37f + .20f * valueSum / count).coerceIn(.37f,.57f)
        val base = Color(v,v,v)
        return HomeArtistTones(lerp(base, Color.Black, .40f), base, lerp(base, Color.White, .65f))
    }
    val hue = best * 15f
    val bottom = Color.hsv(hue, saturation, .73f)
    val legible = if (bottom.luminance() > .27f) lerp(bottom, Color.Black, .25f) else bottom
    return HomeArtistTones(Color.hsv(hue, .70f, .29f), legible, Color.hsv(hue, .30f, .84f))
}

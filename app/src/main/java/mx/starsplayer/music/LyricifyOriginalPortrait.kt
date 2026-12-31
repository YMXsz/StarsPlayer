package mx.starsplayer.music

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.roundToInt

internal const val LyricifyPortraitMaterialOpacity = .44f
private const val CoverRegionRadius = 4
private val coverRegionSpatial = FloatArray(9 * 9) { index ->
    val x = index % 9 - CoverRegionRadius
    val y = index / 9 - CoverRegionRadius
    exp(-(x * x + y * y) / 10f)
}
private val coverRegionRange = FloatArray(766) { distance ->
    val normalized = distance / 89f
    exp(-.5f * normalized * normalized)
}

/**
 * Soften the thumbnail before all cover layers contact each other. A small
 * box pass discards lettering/detail; the second pass prefers neighboring
 * colors in the same region. This runs once per artwork, not each frame.
 */
internal fun lyricifyPortraitCoverRegions(source: IntArray, side: Int): IntArray {
    require(side > 0 && source.size == side * side)
    val guide = IntArray(source.size) { i ->
        val x = i % side
        val y = i / side
        var r = 0
        var g = 0
        var b = 0
        var n = 0
        for (yy in (y - 1).coerceAtLeast(0)..(y + 1).coerceAtMost(side - 1)) {
            for (xx in (x - 1).coerceAtLeast(0)..(x + 1).coerceAtMost(side - 1)) {
                val color = source[yy * side + xx]
                r += color ushr 16 and 255
                g += color ushr 8 and 255
                b += color and 255
                n++
            }
        }
        lyricifyRgb(r / n, g / n, b / n)
    }
    return IntArray(source.size) { i ->
        val x = i % side
        val y = i / side
        val center = guide[i]
        val r0 = center ushr 16 and 255
        val g0 = center ushr 8 and 255
        val b0 = center and 255
        var r = 0f
        var g = 0f
        var b = 0f
        var sum = 0f
        for (dy in -CoverRegionRadius..CoverRegionRadius) {
            val yy = y + dy
            if (yy !in 0 until side) continue
            for (dx in -CoverRegionRadius..CoverRegionRadius) {
                val xx = x + dx
                if (xx !in 0 until side) continue
                val color = guide[yy * side + xx]
                val rr = color ushr 16 and 255
                val gg = color ushr 8 and 255
                val bb = color and 255
                val distance = abs(rr - r0) + abs(gg - g0) + abs(bb - b0)
                val weight = coverRegionSpatial[(dy + CoverRegionRadius) * 9 + dx + CoverRegionRadius] *
                    coverRegionRange[distance]
                r += rr * weight
                g += gg * weight
                b += bb * weight
                sum += weight
            }
        }
        lyricifyRgb((r / sum).roundToInt(), (g / sum).roundToInt(), (b / sum).roundToInt())
    }
}

/** Dark lyrics material from Lyricify's AppleMusicIosBackground.hlsl (Apache-2.0). */
internal fun lyricifyPortraitArtworkColor(color: Int, darken: Boolean = true): Int {
    val r0 = (color ushr 16 and 255) / 255f
    val g0 = (color ushr 8 and 255) / 255f
    val b0 = (color and 255) / 255f
    val l0 = .2126f * r0 + .7152f * g0 + .0722f * b0
    val r1 = (l0 + 1.4f * (.9999f * r0 - l0)).coerceIn(-.752941f, 1.25098f)
    val g1 = (l0 + 1.4f * (g0 - l0)).coerceIn(-.752941f, 1.25098f)
    val b1 = (l0 + 1.4f * (b0 - l0)).coerceIn(-.752941f, 1.25098f)
    val l1 = .2126f * r1 + .7152f * g1 + .0722f * b1
    // The player already provides a shaded base. Don't put the standalone
    // black scrim over the composited artwork, or cover white drops to gray.
    val brightness = if (darken) .60f else 1f
    // Separate existing shades inside this layer, without mixing in a new hue
    // or increasing its coverage of the normal playback background.
    val tone = if (darken) l1 else .60f + (l1 - .60f) * 1.14f
    val chroma = if (darken) .70f else 1.08f
    fun channel(value: Float) = ((tone + chroma * (value - l1)) * brightness)
        .coerceIn(.07f, .97f).times(255f).roundToInt()
    return lyricifyRgb(channel(.9999f * r1), channel(g1), channel(b1))
}

/**
 * Lyricify's zero-border separable Gaussian on Android's small material texture.
 * The opaque underlay covers the target: normalizing each axis is equivalent to
 * the original final coverage normalization. Kernel and edge weights are cached.
 */
internal class LyricifyPortraitGaussian(
    private val width: Int, private val height: Int, private val sigmaAt1080: Float = 170f,
) {
    private val sr = FloatArray(width * height)
    private val sg = FloatArray(sr.size)
    private val sb = FloatArray(sr.size)
    private var lastWidth = 0f
    private var lastHeight = 0f
    private var horizontal: Axis? = null
    private var vertical: Axis? = null

    private class Axis(length: Int, sigma: Float) {
        private val safeSigma = sigma.coerceAtLeast(.01f)
        val radius = ceil(safeSigma * 3.6f).toInt().coerceAtMost(length - 1)
        private val kernel = FloatArray(radius + 1) { i ->
            exp(-.5f * (i / safeSigma) * (i / safeSigma))
        }
        val first = IntArray(length) { (it - radius).coerceAtLeast(0) }
        val last = IntArray(length) { (it + radius).coerceAtMost(length - 1) }
        val weights = Array(length) { center ->
            val row = FloatArray(last[center] - first[center] + 1) { i ->
                kernel[kotlin.math.abs(first[center] + i - center)]
            }
            val sum = row.sum()
            for (i in row.indices) row[i] /= sum
            row
        }
    }

    fun apply(pixels: IntArray, viewportWidth: Float, viewportHeight: Float) {
        if (lastWidth != viewportWidth || lastHeight != viewportHeight || horizontal == null) {
            lastWidth = viewportWidth
            lastHeight = viewportHeight
            // Keep the finishing softness proportional on different portrait displays.
            val sigma = sigmaAt1080 * viewportWidth / 1080f
            horizontal = Axis(width, sigma * width / viewportWidth)
            vertical = Axis(height, sigma * height / viewportHeight)
        }
        val xAxis = checkNotNull(horizontal)
        val yAxis = checkNotNull(vertical)
        for (y in 0 until height) for (x in 0 until width) {
            var r = 0f
            var g = 0f
            var b = 0f
            val weights = xAxis.weights[x]
            val start = y * width + xAxis.first[x]
            for (j in weights.indices) {
                val p = pixels[start + j]
                val w = weights[j]
                r += (p ushr 16 and 255) * w
                g += (p ushr 8 and 255) * w
                b += (p and 255) * w
            }
            val i = y * width + x
            sr[i] = r
            sg[i] = g
            sb[i] = b
        }

        for (y in 0 until height) for (x in 0 until width) {
            var r = 0f
            var g = 0f
            var b = 0f
            val weights = yAxis.weights[y]
            var i = yAxis.first[y] * width + x
            for (w in weights) {
                r += sr[i] * w
                g += sg[i] * w
                b += sb[i] * w
                i += width
            }
            pixels[y * width + x] = lyricifyRgb(r.roundToInt(), g.roundToInt(), b.roundToInt())
        }
    }
}

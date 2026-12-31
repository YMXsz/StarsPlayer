package mx.starsplayer.music

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt

internal val defaultAlbumPalette =
    listOf(0xFF55565A, 0xFF55565A, 0xFF343539, 0xFF343539, 0xFF0D0E10, 0xFF0D0E10).map { it.toInt() }

private const val HueBins = 24
private val sourceRows = floatArrayOf(1f, .60f, 0f)

private data class Rgb(val r: Float, val g: Float, val b: Float) {
    val low get() = minOf(r, g, b)
    val high get() = maxOf(r, g, b)
    val chroma get() = high - low
    val luma get() = .299f * r + .587f * g + .114f * b

    fun hue(): Float {
        val d = chroma
        if (d == 0f) return 0f
        val sector = when (high) {
            r -> (g - b) / d
            g -> (b - r) / d + 2f
            else -> (r - g) / d + 4f
        }
        return (sector * 60f + 360f) % 360f
    }

    fun toward(other: Rgb, fraction: Float) = Rgb(
        r + (other.r - r) * fraction, g + (other.g - g) * fraction, b + (other.b - b) * fraction,
    )

    fun packed(): Int {
        fun channel(value: Float) = value.roundToInt().coerceIn(0, 255)
        return -0x1000000 or (channel(r) shl 16) or (channel(g) shl 8) or channel(b)
    }
}

private class Average {
    private var r = 0f
    private var g = 0f
    private var b = 0f
    var weight = 0f
        private set

    fun add(rgb: Rgb, w: Float) {
        r += rgb.r * w
        g += rgb.g * w
        b += rgb.b * w
        weight += w
    }

    fun color(fallback: Rgb): Rgb = if (weight > 0f) Rgb(r / weight, g / weight, b / weight) else fallback
}

private data class Sample(val rgb: Rgb, val alpha: Float, val hue: Float, val colorWeight: Float, val x: Float, val y: Float)
private fun smooth(value: Float): Float = value.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }

/** Broad left/right gradients from the cover's dominant hue family and actual neutral brightness. */
internal fun albumPalette(pixels: IntArray, side: Int): List<Int> {
    if (side <= 0) return defaultAlbumPalette
    val histogram = FloatArray(HueBins)
    val cover = Average()
    val samples = ArrayList<Sample>(pixels.size)
    for (i in pixels.indices) {
        val pixel = pixels[i]
        val alpha = (pixel ushr 24) / 255f
        if (alpha == 0f) continue
        val rgb = Rgb((pixel ushr 16 and 255).toFloat(), (pixel ushr 8 and 255).toFloat(), (pixel and 255).toFloat())
        val hue = rgb.hue()
        val colorWeight = alpha * ((rgb.chroma - 10f) / 55f).coerceIn(0f, 1f) *
            ((rgb.high - 22f) / 90f).coerceIn(0f, 1f)
        histogram[(hue / 15f).roundToInt() % HueBins] += colorWeight
        cover.add(rgb, alpha)
        samples += Sample(rgb, alpha, hue, colorWeight, (i % side + .5f) / side, (i / side + .5f) / side)
    }
    if (cover.weight == 0f) return defaultAlbumPalette
    val base = cover.color(Rgb(55f, 55f, 55f))
    fun bin(index: Int) = histogram[(index + HueBins) % HueBins]
    val hueAnchor = (0 until HueBins).maxBy { index ->
        bin(index) + .8f * (bin(index - 1) + bin(index + 1)) + .25f * (bin(index - 2) + bin(index + 2))
    } * 15f

    val dominant = Average()
    val chromatic = Array(6) { Average() }
    val regions = Array(6) { Average() }
    for (sample in samples) {
        val difference = abs((sample.hue - hueAnchor + 540f) % 360f - 180f)
        val w = sample.colorWeight * ((65f - difference) / 32f).coerceIn(0f, 1f)
        dominant.add(sample.rgb, w)
        for (index in regions.indices) {
            val dx = sample.x - if (index % 2 == 0) .1f else .9f
            val dy = sample.y - sourceRows[index / 2]
            val spot = .015f + exp(-3.6f * dx * dx - 10f * dy * dy)
            regions[index].add(sample.rgb, sample.alpha * spot)
            chromatic[index].add(sample.rgb, w * spot)
        }
    }
    // A few saturated letters or small highlights should not recolor an otherwise neutral cover.
    val tint = smooth((dominant.weight / cover.weight - .035f) / .28f)
    val mainColor = dominant.color(base)
    return regions.mapIndexed { index, region ->
        val row = index / 2
        val sampledGray = region.color(base)
        val grayLevel = 35f + .49f * base.luma + .055f * (sampledGray.luma - base.luma)
        val grayTone = when (row) { 0 -> grayLevel; 1 -> grayLevel + 6f; else -> grayLevel * .68f }
        val grayTint = when (row) { 0 -> 1.45f; 1 -> 1.2f; else -> .6f }
        val grayLuma = sampledGray.luma
        val gray = Rgb(
            grayTone + (sampledGray.r - grayLuma) * grayTint,
            grayTone + (sampledGray.g - grayLuma) * grayTint,
            grayTone + (sampledGray.b - grayLuma) * grayTint,
        )
        if (tint == 0f) return@mapIndexed gray.packed()

        val tintSample = chromatic[index].color(mainColor).toward(mainColor, .30f)
        val luma = tintSample.luma
        val spread = tintSample.chroma.coerceAtLeast(1f)
        val share = ((luma - tintSample.low) / spread).coerceIn(0f, 1f)
        val lightHue = smooth((share - .34f) / .34f)
        val warm = smooth(((tintSample.r - tintSample.b) / spread - .15f) / .55f)
        val target = .48f * base.luma + .34f * luma + 1.6f + 30f * (share - .30f)
        val tone = when (row) {
            0 -> target - 2f - warm
            1 -> target + 2f - 18f * lightHue - 13f * warm
            else -> target * (.64f - .21f * lightHue)
        }
        val saturation = (.98f + .42f * lightHue) * when (row) {
            0 -> 1f - .15f * lightHue - .15f * warm
            1 -> 1f - .20f * warm - .06f * lightHue
            else -> .67f - .27f * warm - .02f * lightHue
        }
        val blueInShadow = if (row == 2) .6f * (base.b - base.g).coerceAtLeast(0f) * warm else 0f
        val color = Rgb(
            tone + (tintSample.r - luma) * saturation,
            tone + (tintSample.g - luma) * saturation,
            tone + (tintSample.b - luma) * saturation + blueInShadow,
        )
        gray.toward(color, tint).packed()
    }
}

private const val FullCoverBinWidth = 12
private const val EdgeCoverBinWidth = 24
private const val CoverColorRadius = 3
private val fullCoverKernel = coverColorKernel(.65)
private val edgeCoverKernel = coverColorKernel(.66)

private fun coverColorKernel(sigma: Double) = DoubleArray(CoverColorRadius + 1) { i ->
    exp(-(i * i) / (2 * sigma * sigma))
}

private enum class CoverColorArea { Whole, Perimeter, PortraitBottom, BottomStrip }

private fun coverColorCluster(
    pixels: IntArray,
    side: Int,
    area: CoverColorArea,
): Int? {
    val binWidth = if (area == CoverColorArea.Whole) FullCoverBinWidth else EdgeCoverBinWidth
    val bins = 255 / binWidth + 1
    val plane = bins * bins
    val band = (side / 10).coerceAtLeast(1)
    val kernel = if (area == CoverColorArea.Whole) fullCoverKernel else edgeCoverKernel
    val counts = DoubleArray(plane * bins)
    var hasColor = false

    fun positionInArea(i: Int): Boolean {
        if (area == CoverColorArea.Whole) return true
        val x = i % side
        val y = i / side
        return when (area) {
            CoverColorArea.Whole -> true
            CoverColorArea.Perimeter -> x < band || y < band || x >= side - band || y >= side - band
            CoverColorArea.PortraitBottom -> y >= side - band || (y >= side / 2 && (x < band || x >= side - band))
            CoverColorArea.BottomStrip -> y >= side - (side / 6).coerceAtLeast(1)
        }
    }
    for (i in pixels.indices) {
        if (!positionInArea(i)) continue
        val pixel = pixels[i]
        val alpha = pixel ushr 24
        if (alpha == 0) continue
        val r = (pixel ushr 16 and 255) / binWidth
        val g = (pixel ushr 8 and 255) / binWidth
        val b = (pixel and 255) / binWidth
        counts[r * plane + g * bins + b] += alpha.toDouble()
        hasColor = true
    }
    if (!hasColor) return null

    fun smoothAxis(from: DoubleArray, to: DoubleArray, stride: Int) {
        for (i in from.indices) {
            val coordinate = i / stride % bins
            var score = from[i]
            for (d in 1..CoverColorRadius) {
                val w = kernel[d]
                if (coordinate >= d) score += from[i - d * stride] * w
                if (coordinate + d < bins) score += from[i + d * stride] * w
            }
            to[i] = score
        }
    }

    val smoothed = DoubleArray(counts.size)
    smoothAxis(counts, smoothed, plane)
    smoothAxis(smoothed, counts, bins)
    smoothAxis(counts, smoothed, 1)
    fun perimeterSupported(peak: Int): Boolean {
        val r = peak / plane
        val g = peak / bins % bins
        val b = peak % bins
        fun matches(pixel: Int): Boolean = (pixel ushr 24) >= 128 &&
            abs((pixel ushr 16 and 255) / binWidth - r) <= 1 &&
            abs((pixel ushr 8 and 255) / binWidth - g) <= 1 &&
            abs((pixel and 255) / binWidth - b) <= 1

        // A backdrop has to run along several sides and extend into the artwork,
        // not just appear at a corner, in a one-pixel frame, or in cover lettering.
        val longest = IntArray(4)
        val run = IntArray(4)
        val covered = IntArray(4)
        for (offset in band until side - band) {
            for (edge in 0..3) {
                var count = 0
                for (depth in 0 until band) {
                    val index = when (edge) {
                        0 -> depth * side + offset
                        1 -> offset * side + side - 1 - depth
                        2 -> (side - 1 - depth) * side + offset
                        else -> offset * side + depth
                    }
                    if (matches(pixels[index])) count++
                }
                if (count * 2 >= band) {
                    run[edge]++
                    covered[edge]++
                } else run[edge] = 0
                longest[edge] = maxOf(longest[edge], run[edge])
            }
        }
        // Illustration or highlights can interrupt the same background on each side.
        val repeatsAcrossSides = covered.count { it * 5 >= side } >= 3 &&
            longest.any { it * 6 >= side }
        val adjacentBand = (0..3).any { edge ->
            val next = (edge + 1) % 4
            minOf(longest[edge], longest[next]) * 6 >= side &&
                maxOf(longest[edge], longest[next]) * 10 >= 3 * side
        }
        return repeatsAcrossSides || adjacentBand
    }

    var peak = smoothed.indices.maxBy { smoothed[it] }
    if (area == CoverColorArea.Perimeter) {
        val floor = smoothed[peak] * .44
        var accepted = false
        for (candidate in 0 until 4) {
            if (smoothed[peak] < floor) break
            if (perimeterSupported(peak)) {
                accepted = true
                break
            }
            // The most common edge tone may belong to a large foreground object on just one side.
            val r = peak / plane
            val g = peak / bins % bins
            val b = peak % bins
            for (x in maxOf(r - 2, 0)..minOf(r + 2, bins - 1))
                for (y in maxOf(g - 2, 0)..minOf(g + 2, bins - 1))
                    for (z in maxOf(b - 2, 0)..minOf(b + 2, bins - 1))
                        smoothed[x * plane + y * bins + z] = 0.0
            peak = smoothed.indices.maxBy { smoothed[it] }
        }
        if (!accepted) return null
    }
    val peakR = peak / plane
    val peakG = peak / bins % bins
    val peakB = peak % bins
    var total = 0L
    var sumR = 0L
    var sumG = 0L
    var sumB = 0L
    for (i in pixels.indices) {
        if (!positionInArea(i)) continue
        val pixel = pixels[i]
        val alpha = pixel ushr 24
        if (alpha == 0) continue
        val r = pixel ushr 16 and 255
        val g = pixel ushr 8 and 255
        val b = pixel and 255
        if (abs(r / binWidth - peakR) > 1 || abs(g / binWidth - peakG) > 1 || abs(b / binWidth - peakB) > 1) continue
        total += alpha
        sumR += r * alpha
        sumG += g * alpha
        sumB += b * alpha
    }
    if (total == 0L) return null
    fun channel(sum: Long) = (sum.toDouble() / total).roundToInt()
    return -0x1000000 or (channel(sumR) shl 16) or (channel(sumG) shl 8) or channel(sumB)
}

/** Full-image fallback, also independently tested from the page preference. */
internal fun wholeAlbumCoverColor(pixels: IntArray): Int? =
    coverColorCluster(pixels, 0, CoverColorArea.Whole)

/** Keep portrait assets separate; never reinterpret a square cover by its subject or color. */
internal fun albumArtworkUsesPortraitBackdrop(width: Int, height: Int): Boolean =
    width > 0 && height > 0 && 6L * width <= 5L * height

internal fun artistCoverBottomColor(pixels: IntArray, side: Int): Int? {
    if (side <= 0 || side.toLong() * side != pixels.size.toLong()) return wholeAlbumCoverColor(pixels)
    return coverColorCluster(pixels, side, CoverColorArea.BottomStrip) ?: wholeAlbumCoverColor(pixels)
}

/**
 * Compare color-family coverage separately from the single RGB swatch. Highlights
 * cluster in a few nearly white bins; reds, blues, etc. split across many dark and
 * bright bins even when they visually dominate. Require area AND spatial support
 * before a strong hue can replace a neutral square-album backdrop.
 */
private fun albumDistributedHue(pixels: IntArray, side: Int): Rgb? {
    val histogram = IntArray(HueBins)
    val hueByPixel = IntArray(pixels.size) { -1 }
    val tileTotals = IntArray(9)
    val tileHits = IntArray(9)
    var opaque = 0
    var chromatic = 0
    fun tile(i: Int) = ((i / side) * 3 / side) * 3 + (i % side) * 3 / side
    fun rgb(pixel: Int) = Rgb((pixel ushr 16 and 255).toFloat(), (pixel ushr 8 and 255).toFloat(), (pixel and 255).toFloat())
    for (i in pixels.indices) {
        val pixel = pixels[i]
        if (pixel ushr 24 < 160) continue
        opaque++
        tileTotals[tile(i)]++
        val color = rgb(pixel)
        if (color.chroma < 58f) continue
        val bin = (color.hue() / 15f).roundToInt() % HueBins
        hueByPixel[i] = bin
        histogram[bin]++
        chromatic++
    }
    if (chromatic < opaque * .32f || opaque == 0) return null
    fun population(hue: Int) = (-2..2).sumOf { delta -> histogram[(hue + delta + HueBins) % HueBins] }
    val dominant = (0 until HueBins).maxBy(::population)
    val count = population(dominant)
    if (count < opaque * .32f || count < chromatic * .58f) return null
    val family = Average()
    for (i in hueByPixel.indices) {
        val hue = hueByPixel[i]
        if (hue < 0 || minOf(abs(hue - dominant), HueBins - abs(hue - dominant)) > 2) continue
        tileHits[tile(i)]++
        family.add(rgb(pixels[i]), 1f)
    }
    // A colored logo, banner, or single spotlight should not tint a paper-white cover.
    if (tileHits.indices.count { tileTotals[it] > 0 && tileHits[it] >= tileTotals[it] * .17f } < 5) return null
    val color = family.color(Rgb(0f, 0f, 0f))
    return if (color.luma <= 122f) color else color.toward(Rgb(0f, 0f, 0f), 1f - 122f / color.luma)
}

internal fun albumArtworkBackdrop(pixels: IntArray, side: Int, portrait: Boolean = false): Int? {
    if (side < 16 || side.toLong() * side != pixels.size.toLong()) return wholeAlbumCoverColor(pixels)
    val area = if (portrait) CoverColorArea.PortraitBottom else CoverColorArea.Perimeter
    val edge = coverColorCluster(pixels, side, area)
    val selected = edge ?: wholeAlbumCoverColor(pixels) ?: return null
    if (portrait) return selected

    val selectedColor = Rgb((selected ushr 16 and 255).toFloat(),
        (selected ushr 8 and 255).toFloat(), (selected and 255).toFloat())
    if (selectedColor.chroma < 30f) {
        albumDistributedHue(pixels, side)?.let { return it.packed() }
    }
    if (edge == null) return selected

    // Very bright, very chromatic pigments are less harsh as a page-sized surface.
    // Don't alter paper-white, dark colors or already muted tones.
    val color = Rgb((selected ushr 16 and 255).toFloat(), (selected ushr 8 and 255).toFloat(), (selected and 255).toFloat())
    val mix = ((color.chroma - 175f) / 75f).coerceIn(0f, 1f) *
        ((color.luma - 145f) / 65f).coerceIn(0f, 1f) * .27f
    val neutral = color.luma * .80f
    return color.toward(Rgb(neutral, neutral, neutral), mix).packed()
}

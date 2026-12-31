/*
 * Android adaptation of the Lyricify Backgrounds modern iOS mesh.
 * The two morph targets for portrait and the landscape target below are from
 * WXRIW/Lyricify-Backgrounds (Apache-2.0), revision cbef8a667c02a01707c78c7e76dc67d65cf161ed.
 * This Kotlin implementation adapts coordinate orientation, buffer ownership,
 * and Android Canvas drawing. See app/src/main/assets/licenses/Lyricify-Backgrounds.txt.
 */
package mx.starsplayer.music

import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.roundToInt
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

internal const val LyricTextureSide = 32
private const val SubdivisionSteps = 2

internal fun lyricifyArtworkPixels(source: IntArray, side: Int, fallback: Int): IntArray {
    require(side > 0 && source.size == side * side)
    val n = LyricTextureSide
    return IntArray(n * n) { i ->
        val x = i % n
        val y = i / n
        val pixel = source[((2 * y + 1) * side / (2 * n)) * side + (2 * x + 1) * side / (2 * n)]
        val a = (pixel ushr 24) / 255f
        fun channel(shift: Int): Int {
            val base = fallback ushr shift and 255
            return (base + ((pixel ushr shift and 255) - base) * a).roundToInt()
        }
        lyricifyRgb(channel(16), channel(8), channel(0))
    }
}

internal fun lyricifyRgb(r: Int, g: Int, b: Int): Int =
    (0xff shl 24) or (r shl 16) or (g shl 8) or b

internal fun lyricifyMeshMix(seconds: Float): Float {
    val phase = acos(sin(seconds * (PI.toFloat() / 5f)).coerceIn(-1f, 1f)) / PI.toFloat()
    return phase * phase * (3f - 2f * phase)
}

private fun identityGrid(n: Int) = FloatArray(n * n * 2) { i ->
    val vertex = i / 2
    (if (i % 2 == 0) vertex % n else vertex / n).toFloat() / (n - 1)
}

/** Structured Catmull–Clark step: face means, interior edge means and cubic boundary corners. */
internal fun lyricifySubdivide(source: FloatArray): FloatArray {
    val side = sqrt(source.size / 2f).roundToInt()
    require(side >= 2 && side * side * 2 == source.size)
    val n = side * 2 - 1
    val result = FloatArray(n * n * 2)
    for (axis in 0..1) {
        fun p(x: Int, y: Int) = source[(y * side + x) * 2 + axis]
        fun f(x: Int, y: Int) = (p(x, y) + p(x + 1, y) + p(x, y + 1) + p(x + 1, y + 1)) * .25f
        for (r in 0 until n) for (c in 0 until n) {
            val x = c / 2
            val y = r / 2
            val edgeX = c == 0 || c == n - 1
            val edgeY = r == 0 || r == n - 1
            val value = if (r % 2 != 0 && c % 2 != 0) {
                f(x, y)
            } else if (c % 2 != 0) {
                val edge = p(x, y) + p(x + 1, y)
                if (edgeY) edge * .5f else (edge + f(x, y - 1) + f(x, y)) * .25f
            } else if (r % 2 != 0) {
                val edge = p(x, y) + p(x, y + 1)
                if (edgeX) edge * .5f else (edge + f(x - 1, y) + f(x, y)) * .25f
            } else if (edgeX && edgeY) {
                p(x, y)
            } else if (edgeX) {
                (p(x, y - 1) + 6f * p(x, y) + p(x, y + 1)) * .125f
            } else if (edgeY) {
                (p(x - 1, y) + 6f * p(x, y) + p(x + 1, y)) * .125f
            } else {
                val point = p(x, y)
                val faces = (f(x - 1, y - 1) + f(x, y - 1) + f(x - 1, y) + f(x, y)) * .25f
                val edges = .5f * point + .125f * (p(x - 1, y) + p(x + 1, y) + p(x, y - 1) + p(x, y + 1))
                (faces + 2f * edges + point) * .25f
            }
            result[(r * n + c) * 2 + axis] = value
        }
    }
    return result
}

internal class LyricifyArtworkMesh(
    private val landscape: Boolean,
    private val mirrorPortrait: Boolean = !landscape,
) {
    private val target = if (landscape) landscapeGrid else portraitGrid
    val side = if (landscape) 33 else 21
    val vertices = FloatArray(side * side * 2)
    val textureCoordinates = FloatArray(vertices.size)
    val triangles = ShortArray((side - 1) * (side - 1) * 6).also { out ->
        var i = 0
        for (row in 0 until side - 1) for (col in 0 until side - 1) {
            val a = row * side + col
            val b = a + 1
            val d = a + side
            val c = d + 1
            out[i++] = a.toShort()
            out[i++] = b.toShort()
            out[i++] = c.toShort()
            out[i++] = a.toShort()
            out[i++] = c.toShort()
            out[i++] = d.toShort()
        }
    }

    fun update(width: Float, height: Float, seconds: Float, textureW: Int, textureH: Int) {
        val mix = lyricifyMeshMix(seconds)
        val (from, to) = target
        val crop = if (landscape) .8f else 1f
        val inset = (1f - crop) * .5f
        for (row in 0 until side) for (col in 0 until side) {
            val i = (row * side + col) * 2
            val sourceCol = if (mirrorPortrait) side - 1 - col else col
            val p = (row * side + sourceCol) * 2
            val x = from[p] + (to[p] - from[p]) * mix
            vertices[i] = (if (mirrorPortrait) 1f - x else x) * width
            // Reflect the curve without flipping the three blurred artwork layers.
            vertices[i + 1] = (1f - from[p + 1] - (to[p + 1] - from[p + 1]) * mix) * height
            textureCoordinates[i] = (inset + crop * col / (side - 1)) * textureW
            textureCoordinates[i + 1] = (inset + crop * (side - 1 - row) / (side - 1)) * textureH
        }
    }
}

private fun subdivided(points: FloatArray): FloatArray {
    var result = points
    repeat(SubdivisionSteps) { result = lyricifySubdivide(result) }
    return result
}

// One stable, fold-free portrait/landscape preset for the Android trial.
private val portraitGrid by lazy {
    subdivided(floatArrayOf(
        0f, 0f, 0.2f, 0f, 0.4f, 0f, 0.6f, 0f, 0.8f, 0f, 1f, 0f,
        0f, 0.2f, 0.3265f, 0.3839f, 0.4f, 0.2f, 0.462f, 0.3424f, 0.683f, 0.2797f, 1f, 0.2f,
        0f, 0.4f, 0.2f, 0.4f, 0.4f, 0.4f, 0.6f, 0.4903f, 0.6574f, 0.4903f, 1.1357f, 0.4f,
        -0.1173f, 0.4597f, 0.3771f, 0.4384f, 0.6415f, 0.5947f, 0.8254f, 0.6935f, 0.9334f, 0.5862f, 1f, 0.6f,
        -0.0437f, 0.6533f, 0.2f, 0.6618f, 0.683f, 0.7362f, 0.8139f, 0.833f, 0.9104f, 0.8085f, 1f, 0.8f,
        0f, 1f, 0.2f, 1f, 0.4f, 1f, 0.6f, 1f, 0.8f, 1f, 1f, 1f,
    )) to subdivided(floatArrayOf(
        0f, 0f, 0.2f, 0f, 0.4f, 0f, 0.6f, 0f, 0.8f, 0f, 1f, 0f,
        0f, 0.2f, 0.2437f, 0.4392f, 0.4f, 0.2f, 0.462f, 0.3424f, 0.683f, 0.2797f, 1f, 0.2f,
        0f, 0.4f, 0.1494f, 0.4787f, 0.4f, 0.5063f, 0.6966f, 0.516f, 0.8139f, 0.4478f, 1.1357f, 0.4f,
        -0.1173f, 0.4597f, 0.2437f, 0.6085f, 0.6414f, 0.5756f, 0.8254f, 0.6935f, 0.9334f, 0.5862f, 1f, 0.6f,
        -0.0437f, 0.6533f, 0.2f, 0.6618f, 0.683f, 0.7362f, 0.8139f, 0.833f, 0.9104f, 0.8085f, 1f, 0.8f,
        0f, 1f, 0.2f, 1f, 0.4f, 1f, 0.6f, 1f, 0.8f, 1f, 1f, 1f,
    ))
}
private val landscapeGrid by lazy {
    subdivided(identityGrid(9)) to subdivided(floatArrayOf(
        -0.1726f, -0.1984f, 0.0551f, -0.2593f, 0.2158f, -0.2593f, 0.3839f, -0.1984f, 0.5119f, -0.1984f, 0.6473f, -0.1243f,
        0.744f, -0.2698f, 1.0179f, -0.4259f, 1.2515f, -0.2698f, 0f, 0.0562f, 0.125f, 0.1971f, 0.2381f, 0.2679f,
        0.375f, 0.2917f, 0.5f, 0.2202f, 0.625f, 0.125f, 0.8467f, -0.1111f, 1f, -0.1528f, 1.1042f, 0.0146f,
        -0.0193f, 0.0357f, 0.125f, 0.1766f, 0.25f, 0.25f, 0.375f, 0.3082f, 0.5f, 0.25f, 0.625f, 0.1766f,
        0.7887f, 0.0146f, 0.9598f, -0.0648f, 1.0551f, -0.0172f, 0f, 0.3353f, 0.125f, 0.3896f, 0.2167f, 0.3444f,
        0.375f, 0.3231f, 0.5119f, 0.3772f, 0.625f, 0.3353f, 0.7768f, 0.1025f, 0.9464f, 0.0562f, 1.0685f, 0.1647f,
        -0.0521f, 0.5192f, 0.125f, 0.4471f, 0.2229f, 0.3824f, 0.375f, 0.3444f, 0.5119f, 0.3933f, 0.6577f, 0.4353f,
        0.75f, 0.4677f, 0.8601f, 0.4353f, 1.1473f, 0.2345f, -0.0402f, 0.6442f, 0.125f, 0.5192f, 0.2277f, 0.4f,
        0.375f, 0.3664f, 0.5119f, 0.4074f, 0.6577f, 0.4677f, 0.75f, 0.5f, 0.8527f, 0.4471f, 1.128f, 0.2345f,
        -0.0253f, 0.7718f, 0.1116f, 0.5675f, 0.2339f, 0.4353f, 0.3708f, 0.4219f, 0.5148f, 0.4353f, 0.6726f, 0.5f,
        0.7649f, 0.578f, 0.8601f, 0.5357f, 1.1622f, 0.3082f, -0.0253f, 0.9041f, 0.0982f, 0.7718f, 0.2381f, 0.6872f,
        0.375f, 0.6442f, 0.5119f, 0.6442f, 0.6577f, 0.6872f, 0.8229f, 0.7348f, 0.875f, 0.875f, 1.2411f, 1.1343f,
        -0.0521f, 1.1005f, 0.0982f, 1.0556f, 0.2277f, 1.0556f, 0.3557f, 1.0556f, 0.5f, 1.1587f, 0.625f, 1.1799f,
        0.7649f, 1.3677f, 0.8958f, 1.4841f, 1.0685f, 1.3519f,
    ))
}

private val lyricifyGaussian = intArrayOf(3, 6, 10, 15, 22, 28, 34, 38, 40, 38, 34, 28, 22, 15, 10, 6, 3)
private const val LyricifyGaussianSum = 352

/** Downsampled separable approximation of the Windows renderer's Gaussian pass. */
internal fun lyricifyBlurPass(source: IntArray, out: IntArray, width: Int, height: Int, horizontal: Boolean) {
    for (y in 0 until height) for (x in 0 until width) {
        var r = 0
        var g = 0
        var b = 0
        for (tap in lyricifyGaussian.indices) {
            val offset = tap - lyricifyGaussian.size / 2
            val i = if (horizontal) y * width + (x + offset).coerceIn(0, width - 1)
                else (y + offset).coerceIn(0, height - 1) * width + x
            val color = source[i]
            val w = lyricifyGaussian[tap]
            r += (color ushr 16 and 255) * w
            g += (color ushr 8 and 255) * w
            b += (color and 255) * w
        }
        out[y * width + x] = lyricifyRgb(r / LyricifyGaussianSum, g / LyricifyGaussianSum, b / LyricifyGaussianSum)
    }
}

/** The dark lyrics material from the public Lyricify shader (no system-audio capture). */
internal fun lyricifyTreatColor(color: Int): Int {
    val red = (color ushr 16 and 255).toFloat()
    val green = (color ushr 8 and 255).toFloat()
    val blue = (color and 255).toFloat()
    val luma = .2126f * red + .7152f * green + .0722f * blue
    fun sat(c: Float) = (luma + 1.4f * (c - luma)).coerceIn(-192f, 319f)
    val r = sat(red)
    val g = sat(green)
    val b = sat(blue)
    val l = .2126f * r + .7152f * g + .0722f * b
    fun channel(c: Float) = ((l + .70f * (c - l)) * .60f).roundToInt().coerceIn(18, 247)
    return lyricifyRgb(channel(r), channel(g), channel(b))
}

/**
 * A media-time accent envelope mapped to a restrained background breath.
 * Output gating remains authoritative; no loopback or microphone capture.
 */
internal class LyricifyPulseEnvelope {
    private var previous = Float.NaN
    private var pressure = 0f
    private var scale = 1f

    fun update(seconds: Float, hasOutput: Boolean, a: Float, b: Float, c: Float, d: Float): Float {
        if (!hasOutput) {
            previous = Float.NaN
            pressure = 0f
            scale = 1f
            return scale
        }
        if (seconds == previous) return scale
        val elapsed = (seconds - previous).takeIf { it > 0f }?.coerceAtMost(.10f) ?: (1f / 30f)
        previous = seconds
        val measuredAccent = maxOf(.72f * a, .82f * b, .92f * c, d).coerceIn(0f, 1f)
        // Preserve silence and the maximum displacement. Lift moderate real
        // accents perceptually: the shared fluid is intentionally low-contrast.
        val target = kotlin.math.sqrt(((measuredAccent - .025f) / .975f).coerceIn(0f, 1f))
        val tau = if (target > pressure) .036f else .075f
        pressure += (target - pressure) * (1f - kotlin.math.exp(-elapsed / tau))
        // SharedFluidRenderer applies another .45 multiplier: at most 8.1%
        // movement in texture coordinates instead of the old 14.85%.
        scale = 1f + .18f * pressure
        return scale
    }
}

private fun lyricifyToneWeight(start: Float, end: Float, value: Float): Float {
    val f = ((value - start) / (end - start)).coerceIn(0f, 1f)
    return f * f * (3f - 2f * f)
}

/**
 * Keep the base hue in the shadows, but allow broad highlights in the blurred
 * material to desaturate and cool independently. A uniform red overlay removes
 * the luminance gradient that makes the moving surface visible.
 */
internal fun lyricifyBlendWithBase(material: Int, base: Int, y: Float): Int {
    val v = y.coerceIn(0f, 1f)
    val depth = 1f - .30f * v * v
    val baseR = (base ushr 16 and 255).toFloat()
    val baseG = (base ushr 8 and 255).toFloat()
    val baseB = (base and 255).toFloat()
    val red = (material ushr 16 and 255).toFloat()
    val green = (material ushr 8 and 255).toFloat()
    val blue = (material and 255).toFloat()
    val baseLight = (.2126f * baseR + .7152f * baseG + .0722f * baseB) * depth
    val detailLight = .2126f * red + .7152f * green + .0722f * blue

    val highlights = lyricifyToneWeight(66f, 118f, detailLight)
    val cool = lyricifyToneWeight(-6f, 20f, blue - green)
    val redBase = lyricifyToneWeight(9f, 65f, baseR - maxOf(baseG, baseB))
    val amber = redBase * lyricifyToneWeight(5f, 38f, green - blue)
    val light = baseLight + ((detailLight - 76f) * .54f).coerceIn(-23f, 26f)
    val baseChroma = .82f - .31f * highlights - .19f * highlights * cool * redBase
    val detailChroma = .26f - .15f * amber
    val coolHighlight = redBase * highlights * (.2f + .8f * cool)

    fun channel(anchor: Float, detail: Float, accent: Float): Int =
        (light + (anchor * depth - baseLight) * baseChroma +
            (detail - detailLight) * detailChroma + accent * coolHighlight)
            .roundToInt().coerceIn(10, 247)
    return lyricifyRgb(channel(baseR, red, 3f), channel(baseG, green, -4f), channel(baseB, blue, 12f))
}

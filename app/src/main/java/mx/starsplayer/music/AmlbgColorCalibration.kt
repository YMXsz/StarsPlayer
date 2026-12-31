package mx.starsplayer.music

import kotlin.math.*

/** Artwork-wide red hue reference. Never impose a red bias on a yellow/orange,
 * neutral, or genuinely multicolored cover. Hue is signed, in red-sector units
 * of 60 degrees. Confidence only depends on the cover, not a screen region. */
internal data class AmlbgRedHueAnchor(val hue: Float = 0f, val amount: Float = 0f)

private fun hueSmooth(start: Double, end: Double, value: Double): Double {
    val t = ((value - start) / (end - start)).coerceIn(0.0, 1.0)
    return t * t * (3.0 - 2.0 * t)
}

internal fun amlbgRedHueAnchor(pixels: IntArray): AmlbgRedHueAnchor {
    if (pixels.isEmpty()) return AmlbgRedHueAnchor()
    var mass = 0.0
    var redMass = 0.0
    var vx = 0.0
    var vy = 0.0
    for (pixel in pixels) {
        val alpha = (pixel ushr 24 and 255) / 255.0
        if (alpha < .5) continue
        val r = (pixel ushr 16 and 255) / 255.0
        val g = (pixel ushr 8 and 255) / 255.0
        val b = (pixel and 255) / 255.0
        val hi = maxOf(r, g, b)
        val lo = minOf(r, g, b)
        val chroma = hi - lo
        if (chroma < 16.0 / 255.0) continue
        val hue = when (hi) {
            r -> (g - b) / chroma
            g -> 2.0 + (b - r) / chroma
            else -> 4.0 + (r - g) / chroma
        }
        val angle = hue * PI / 3.0
        val weight = chroma * sqrt(chroma) * alpha
        mass += weight
        vx += cos(angle) * weight
        vy += sin(angle) * weight
        if (abs(hue) <= 1.0 / 3.0) redMass += weight
    }
    if (mass <= 0.0) return AmlbgRedHueAnchor()
    val hue = atan2(vy, vx) * 3.0 / PI
    val coherence = hypot(vx, vy) / mass
    // In a truly red-dominant cover the red cohort must be overwhelming.
    // Warm covers with a genuinely orange/yellow mean remain unchanged.
    val amount = hueSmooth(.64, .83, redMass / mass) *
        hueSmooth(.68, .88, coherence) *
        hueSmooth(.025, .10, mass / pixels.size) *
        (1.0 - hueSmooth(12.0 / 60.0, 20.0 / 60.0, abs(hue)))
    return if (amount < .001) AmlbgRedHueAnchor()
        else AmlbgRedHueAnchor(hue.toFloat(), amount.toFloat())
}

/** Use the same temporal blend as the artwork textures. An unanchored
 * cover contributes zero, not an invented default hue. */
internal fun mixAmlbgRedHueAnchor(a: AmlbgRedHueAnchor, b: AmlbgRedHueAnchor, t: Float): AmlbgRedHueAnchor {
    val x = t.coerceIn(0f, 1f)
    val wa = a.amount * (1f - x)
    val wb = b.amount * x
    val total = wa + wb
    return if (total < .001f) AmlbgRedHueAnchor()
    else AmlbgRedHueAnchor((a.hue * wa + b.hue * wb) / total, total)
}

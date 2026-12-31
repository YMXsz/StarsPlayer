package mx.starsplayer.music

import kotlin.math.abs
import kotlin.math.exp

/**
 * The spatial breath follows measured bass energy, without a beat clock.
 *
 * The FFT already supplies a peak-release envelope. Applying an additional
 * instant-attack peak hold, followed by the nonlinear AMLBG power mapping,
 * used to turn a low-frequency attack into a single-frame zoom and color jump.
 * Smooth the final visible quantities instead, keeping the original maximum
 * contributions and calibrated static shader values. Color can move more
 * slowly than the spatial breath so the background does not flash.
 */
internal data class AmlbgBreathResponse(
    val zoom: Float = 0f,
    val contrast: Float = 0f,
    val saturation: Float = 0f,
) {
    fun advance(dtSeconds: Float, lyricsProgress: Float, energy: FloatArray): AmlbgBreathResponse {
        // Cap a delayed render just like the GL motion clock. A resumed surface
        // at dt=0 presents the preserved frame without jumping to new energy.
        val dt = dtSeconds.takeIf(Float::isFinite)?.coerceIn(0f, .08f) ?: 0f
        if (dt == 0f) return this
        val lyrics = lyricsProgress.coerceIn(0f, 1f)
        val strength = .2f + .8f * lyrics
        fun power(index: Int): Float {
            val x = (energy.getOrElse(index) { 0f }.takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: 0f) * strength
            return x * x * x * (x * (x * 6f - 15f) + 10f)
        }
        val low = power(0)
        val mid = power(1)
        val overall = power(3)
        // Keep the original tiny mid-band contribution on the ordinary player;
        // the lyric view breathes with bass, not vocals or cymbal transients.
        val spatial = low + (mid - low) * .1f * (1f - lyrics)

        return AmlbgBreathResponse(
            zoom = follow(zoom, spatial * spatial * .33f, dt, .09f, .15f, .9f, .65f),
            contrast = follow(contrast, low * .076f, dt, .24f, .30f, .17f, .17f),
            saturation = follow(saturation, overall * .166f, dt, .27f, .34f, .36f, .36f),
        )
    }

    private fun follow(
        current: Float, target: Float, dt: Float,
        attack: Float, release: Float, rise: Float, fall: Float,
    ): Float {
        val delta = target - current
        val distance = abs(delta)
        val tau = if (delta >= 0f) attack else release
        val limit = if (delta >= 0f) rise else fall
        // Exact integration of a slew-limited first-order follower. At the
        // speed limit the approach is linear; near the target it is exponential
        // with a continuous derivative. No frame-count-dependent coefficients.
        val knee = limit * tau
        val linearDistance = (distance - knee).coerceAtLeast(0f)
        val linearTime = linearDistance / limit
        val travelled = if (dt <= linearTime) limit * dt else
            linearDistance + (distance - linearDistance) * (1f - exp(-(dt - linearTime) / tau))
        val amount = travelled.coerceIn(0f, distance)
        return current + if (delta >= 0f) amount else -amount
    }
}
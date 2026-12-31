package mx.starsplayer.music

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.PI

/** Geometry is expressed relative to the resting track, never the moving hitbox. */
internal data class VolumeTrackMotion(val left: Float, val right: Float, val heightDp: Float)

internal fun volumeTrackMotion(span: Float, expansion: Float, boundaryPull: Float): VolumeTrackMotion {
    val press = expansion.coerceIn(0f, 1.04f)
    val pull = boundaryPull.coerceIn(-1f, 1f)
    val extra = span * (.025f * press + .0123f * abs(pull))
    val shift = span * .0418f * pull
    return VolumeTrackMotion(shift - extra, shift + extra,
        (6f + 7.2f * press - 2.6f * abs(pull)).coerceAtLeast(6f))
}

/** Smooth, saturating resistance. Pulling farther after the endpoint cannot stretch forever. */
internal fun volumeRubberBand(raw: Float?): Float {
    if (raw == null) return 0f
    val beyond = raw - raw.coerceIn(0f, 1f)
    val t = (abs(beyond) / .12f).coerceIn(0f, 1f)
    return if (beyond < 0) -(1f - (1f - t) * (1f - t)) else 1f - (1f - t) * (1f - t)
}

/** One smooth pulse, with a broader crest and a slower return. Each outgoing
 * sound wave enters the same envelope at a later time, moving outward. */
internal fun volumeIconPulse(elapsedMillis: Float, delayMillis: Float, durationMillis: Float = 1250f,
    amplitude: Float = .23f): Float {
    val t = ((elapsedMillis - delayMillis) / durationMillis).coerceIn(0f, 1f)
    val envelope = if (t <= .47f) {
        .5f - .5f * cos(PI.toFloat() * t / .47f)
    } else {
        .5f + .5f * cos(PI.toFloat() * (t - .47f) / .53f)
    }
    return 1f + amplitude * envelope
}

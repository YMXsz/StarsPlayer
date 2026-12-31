// Motion equations adapted from compose-miuix-ui v0.9.3 SpringUtils.kt and
// OverscrollFactory.kt. Copyright 2025 compose-miuix-ui contributors.
// SPDX-License-Identifier: Apache-2.0
package mx.starsplayer.music

import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sign

internal fun lyricBoundaryDampedOffset(raw: Float, range: Float): Float {
    if (range <= 0f || !range.isFinite() || !raw.isFinite()) return 0f
    val x = (abs(raw) / range).coerceIn(0f, 1f).toDouble()
    return sign(raw) * ((x - x * x + x * x * x / 3.0) * range).toFloat()
}

internal fun lyricBoundaryRawOffset(offset: Float, range: Float): Float {
    if (range <= 0f || !range.isFinite() || !offset.isFinite()) return 0f
    val clamped = abs(offset).coerceAtMost(range / 3f)
    val base = (range - 3.0 * clamped).coerceAtLeast(0.0)
    return sign(offset) * (range - range.toDouble().pow(2.0 / 3.0) * base.pow(1.0 / 3.0)).toFloat()
}

internal fun lyricBoundaryReleaseVelocity(offset: Float, velocity: Float): Float {
    // The Miuix effect's post-fling spring uses the unconsumed velocity.
    val remaining = when {
        abs(offset) <= 1f -> velocity
        velocity == 0f || sign(offset) == sign(velocity) -> 0f
        else -> velocity / 2.13333f
    }
    return remaining / 1.53333f
}

/** Same critically damped Miuix motion, without moving the native view or its mask. */
internal class LyricBoundaryRebound(
    private val scope: CoroutineScope,
    private val range: () -> Float,
    private val drawOffset: (Float) -> Unit,
) {
    private var raw = 0f
    private var offset = 0f
    private var job: Job? = null

    private fun present(value: Float) {
        if (round(offset) != round(value)) drawOffset(round(value))
        offset = value
    }

    fun pull(delta: Float) {
        val span = range().coerceAtLeast(1f)
        if (job?.isActive == true) raw = lyricBoundaryRawOffset(offset, span)
        job?.cancel()
        job = null
        raw = (raw + delta).coerceIn(-span, span)
        present(lyricBoundaryDampedOffset(raw, span))
    }

    fun release(velocity: Float) {
        val initialVelocity = lyricBoundaryReleaseVelocity(offset, velocity)
        job?.cancel()
        if (abs(offset) <= 1f && initialVelocity == 0f) {
            reset()
            return
        }
        val initialPosition = offset.toDouble()
        val omega = 2.0 * PI / if (abs(initialVelocity) > 5000f) .55 else .4
        var position = initialPosition
        var speed = initialVelocity.toDouble()
        job = scope.launch {
            var last = -1L
            while (true) {
                val settled = withFrameNanos { now ->
                    if (last < 0L) {
                        last = now
                        return@withFrameNanos false
                    }
                    val dt = ((now - last) / 1_000_000_000.0).coerceIn(.001, .016)
                    last = now
                    speed = speed * (1.0 - 2.0 * omega * dt) - omega * omega * position * dt
                    position += speed * dt
                    val crossed = initialPosition != 0.0 && sign(position) != sign(initialPosition)
                    val flingCrossed = initialPosition == 0.0 && sign(position) != sign(initialVelocity.toDouble())
                    if (crossed || flingCrossed || abs(position) < 1.0) {
                        raw = 0f
                        present(0f)
                        true
                    } else {
                        present(position.toFloat())
                        false
                    }
                }
                if (settled) break
            }
        }
    }

    fun reset() {
        job?.cancel()
        job = null
        raw = 0f
        present(0f)
    }
}

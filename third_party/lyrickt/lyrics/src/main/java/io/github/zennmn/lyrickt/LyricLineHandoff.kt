package io.github.zennmn.lyrickt

/** Short top-to-bottom wave for ordinary lyric advances, separate from navigation. */
internal object LyricLineHandoff {
    private fun critical(frequency: Double) =
        LyricSpring.Parameters(1.0, frequency * frequency, 2.0 * frequency)

    fun scroll(intervalMs: Long): LyricSpring.Parameters {
        // Keep a soft settle at ordinary cadence without slowing rapid cues too much.
        val cadence = intervalMs.coerceIn(200L, 800L)
        // The same spring acts on the actual layout displacement: taller rows pull farther.
        return critical(14.4 + (800L - cadence) / 600.0 * 4.2)
    }

    /** The outgoing row leads; the incoming row and each row below it follow in order. */
    fun delayMs(rowsFromOutgoing: Int, intervalMs: Long): Int {
        val cadence = intervalMs.coerceIn(200L, 800L)
        // Keep the leading rows at their original cadence, then taper the
        // downstream interval. Never merge all lower visible rows into one
        // start time: the wave must continue to the bottom of the viewport.
        val perRow = 32 + ((cadence - 200L) * 20L / 600L).toInt()
        val distance = rowsFromOutgoing.coerceAtLeast(0)
        val leading = minOf(distance, 4) * perRow
        var tail = 0.0
        var step = perRow.toDouble()
        repeat((distance - 4).coerceAtLeast(0)) {
            step = maxOf(perRow * .30, step * .90)
            tail += step
        }
        return leading + kotlin.math.round(tail).toInt()
    }


    /** Upper focus keeps its exact settle; lower rows have a soft elastic tail. */
    fun scrollForRow(intervalMs: Long, rowsFromOutgoing: Int): LyricSpring.Parameters {
        val base = scroll(intervalMs)
        val blend = ((rowsFromOutgoing - 2) / 4.0).coerceIn(0.0, 1.0)
        return base.copy(damping = base.damping * (1.0 - .22 * blend))
    }
    const val focusInkEnterMs = 155L
    val alphaMs = focusInkEnterMs.toFloat()

    fun blurMs(clearing: Boolean): Float = if (clearing) 130f else 190f
}

/** Scale interpolates on the row's original spring sample, not a second timer.
 * Layout translation can be rebased without changing the phase of this handoff. */
internal class LyricHandoffScale private constructor(
    private val from: Float,
    val target: Float,
    vertical: LyricSpringTrajectory,
    private val startMs: Long,
    parameters: LyricSpring.Parameters,
) {
    data class Frame(val scale: Float, val settled: Boolean)

    private val phase by lazy(LazyThreadSafetyMode.NONE) {
        // Don't sample a deferred spring before it starts: layout can still rebase it.
        val initialOffset = vertical.sample(startMs).offset
        if (kotlin.math.abs(initialOffset) > .5f) vertical to initialOffset
        else LyricSpring(1f, 0f, startMs, parameters) to 1f
    }

    fun sample(now: Long): Frame {
        if (from == target) return Frame(target, true)
        if (now < startMs) return Frame(from, false)
        val (displacement, initialOffset) = phase
        val movement = displacement.sample(now)
        if (movement.settled) return Frame(target, true)
        val remaining = (movement.offset / initialOffset).coerceIn(0f, 1f)
        return Frame(target + (from - target) * remaining, false)
    }

    companion object {
        fun forRow(from: Float, target: Float, vertical: LyricSpringTrajectory,
            startMs: Long, parameters: LyricSpring.Parameters): LyricHandoffScale =
            LyricHandoffScale(from, target, vertical, startMs, parameters)
    }
}

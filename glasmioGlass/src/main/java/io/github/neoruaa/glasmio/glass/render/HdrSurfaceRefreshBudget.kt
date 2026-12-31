package io.github.neoruaa.glasmio.glass.render

internal const val UsableHeadroom = 1.005f
internal const val FullOpticalHeadroom = 1.2f // Stock Glasmio clamps its shader to this value.
internal const val OpticalHeadroomWaitMs = 220L

/** At most one optical rebuild for a genuinely focused-window session. */
internal class HdrSurfaceRefreshBudget {
    private var completed = false

    fun beginForeground() {
        completed = false
    }

    fun canStart(ratio: Float): Boolean =
        !completed && ratio.isFinite() && ratio > UsableHeadroom

    /**
     * Consume only when actual HDR is still available at frame completion.
     * A cancelled or SDR attempt can retry when HDR is usable; it cannot
     * replenish the budget once the optical host has been rebuilt.
     */
    fun readyForCommit(ratio: Float, waitExpired: Boolean): Boolean =
        canStart(ratio) && (ratio >= FullOpticalHeadroom || waitExpired)

    fun complete(ratio: Float): Boolean {
        if (!canStart(ratio)) return false
        completed = true
        return true
    }
}
package mx.starsplayer.music

import androidx.compose.ui.unit.dp

internal const val LyricsFollowResumeDelayMs = 3_000L
internal val NavigationCompactDistance = 64.dp

/** In the folded controls area, offer a seek only when the reader controls the lyric viewport. */
internal fun shouldRevealFoldedLyricControls(following: Boolean, canSeek: Boolean): Boolean =
    following || !canSeek

/** Accumulate distance toward the other state and toggle at most once per touch, as the Tab bar does. */
internal class LyricsScrollDirection(private val thresholdPx: Float) {
    private var travel = 0f
    private var latched = false

    fun reset() {
        travel = 0f
        latched = false
    }

    /** Positive finger deltas move toward the top and expand the currently folded controls. */
    fun move(deltaY: Float, collapsed: Boolean): Boolean? {
        if (latched || deltaY == 0f) return null
        val towardToggle = if (collapsed) deltaY else -deltaY
        travel = (travel + towardToggle).coerceAtLeast(0f)
        if (travel < thresholdPx) return null
        latched = true
        return !collapsed
    }
}
package io.github.zennmn.lyrickt

internal const val LYRIC_SEEK_HIGHLIGHT_MS = 330L

/** Visible immediately on release, then fades as the selected line travels to the focus slot. */
internal fun lyricSeekHighlightAlpha(elapsedMs: Long, reducedMotion: Boolean = false): Float {
    if (elapsedMs < 0 || elapsedMs >= LYRIC_SEEK_HIGHLIGHT_MS) return 0f
    if (reducedMotion) return if (elapsedMs < 130L) .15f else 0f
    val fade = ((elapsedMs - 65L).coerceAtLeast(0L).toFloat() / (LYRIC_SEEK_HIGHLIGHT_MS - 65L))
    return .15f * (1f - fade)
}

internal data class LyricHighlightBand(val top: Float, val bottom: Float)

/** Match the foreground text's transform and keep the background padding symmetrical. */
internal fun lyricHighlightBand(
    textTop: Float,
    textBottom: Float,
    scale: Float,
    shift: Float,
    verticalPadding: Float,
): LyricHighlightBand {
    val center = shift + (textTop + textBottom) * .5f
    val radius = (textBottom - textTop).coerceAtLeast(0f) * scale * .5f + verticalPadding
    return LyricHighlightBand(center - radius, center + radius)
}
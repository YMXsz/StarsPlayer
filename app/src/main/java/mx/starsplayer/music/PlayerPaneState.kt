package mx.starsplayer.music

/** One playback sheet, with two interchangeable auxiliary bodies. */
internal enum class PlayerPane { Queue, Lyrics }

internal data class PlayerPaneState(
    val open: PlayerPane? = null,
    val displayed: PlayerPane = PlayerPane.Queue,
) {
    fun showsLyrics(hasTrack: Boolean, hasLyrics: Boolean): Boolean = open == PlayerPane.Lyrics && hasTrack && hasLyrics

    fun toggle(pane: PlayerPane): PlayerPaneState =
        if (open == pane) close() else PlayerPaneState(open = pane, displayed = pane)

    /** Keep the outgoing body mounted for the common exit animation. */
    fun close(): PlayerPaneState = if (open == null) this else copy(open = null)
}

internal fun playerAuxiliaryPaneAlpha(remaining: Float): Float =
    playerPanelEase((remaining - .5f) * 2f)

internal fun playerTransportEnterAlpha(remaining: Float): Float =
    playerPanelEase((.49f - remaining) / .49f)

internal fun playerTransportEnterScale(remaining: Float): Float =
    .94f + .06f * playerTransportEnterAlpha(remaining)

/** Portrait can already have a separate lower transport strip before closing.
 * Let that old strip dim in place before the same scaled return is started. */
internal fun playerOutgoingPortraitControlsAlpha(remaining: Float): Float =
    playerPanelEase((remaining - .78f) / .22f)

private fun playerPanelEase(value: Float): Float {
    val t = value.coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** The portrait title rows hand off at half of their shared positional travel.
 * Reading the same curve backward reverses the handoff without changing the timing. */
internal fun playerCoverTitleAlpha(panelProgress: Float): Float =
    playerPanelEase(1f - panelProgress * 2f)

internal fun playerCompactTitleAlpha(panelProgress: Float): Float =
    playerPanelEase(panelProgress * 2f - 1f) * panelProgress.coerceIn(0f, 1f)

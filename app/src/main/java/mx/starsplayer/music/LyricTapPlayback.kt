package mx.starsplayer.music

internal data class LyricTapPlayback(val positionMs: Long, val playing: Boolean, val playIntent: Boolean)

/** Request the new position before resuming so a paused track doesn't play from the old line. */
internal fun seekToLyricAndPlay(
    lyricStartMs: Long,
    durationMs: Long,
    seek: (Long) -> Unit,
    play: () -> Unit,
) {
    val start = if (durationMs > 0) lyricStartMs.coerceIn(0L, (durationMs - 1).coerceAtLeast(0L))
        else lyricStartMs.coerceAtLeast(0L)
    seek(start)
    play()
}

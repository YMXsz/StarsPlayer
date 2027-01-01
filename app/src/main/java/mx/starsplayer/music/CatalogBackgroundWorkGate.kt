package mx.starsplayer.music

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal enum class CatalogBackgroundWork { Metadata, Lyrics }

private data class CatalogWorkPermits(
    val quiet: Boolean = false,
    val lyricsRequested: Boolean = false,
) {
    fun allows(work: CatalogBackgroundWork) =
        quiet || (work == CatalogBackgroundWork.Lyrics && lyricsRequested)
}

/**
 * The first complete content frame and quiet foreground authorize optional media
 * inspection. Hold at most one derived-cache IO unit at a time; gestures close
 * admission without losing the current pass. Explicit lyric search can proceed
 * without waiting for navigation to settle, but playback loads its own document.
 */
internal class CatalogBackgroundWorkGate {
    private val permits = MutableStateFlow(CatalogWorkPermits())
    private val io = Mutex()

    fun setQuiet(quiet: Boolean) { permits.update { it.copy(quiet = quiet) } }
    fun setLyricsRequested(requested: Boolean) {
        permits.update { it.copy(lyricsRequested = requested) }
    }
    fun reset() { permits.value = CatalogWorkPermits() }

    suspend fun await(work: CatalogBackgroundWork) {
        permits.first { it.allows(work) }
    }

    suspend fun <T> step(work: CatalogBackgroundWork, action: suspend () -> T): T {
        while (true) {
            await(work)
            io.withLock {
                // A gesture may have closed admission while waiting for the other
                // cache's current native read. Re-check without holding the lock.
                if (permits.value.allows(work)) return action()
            }
        }
    }

    suspend fun pace(work: CatalogBackgroundWork) {
        // Do not impose per-track artificial waits on an active lyrics query.
        if (work != CatalogBackgroundWork.Lyrics || !permits.value.lyricsRequested) delay(50)
    }
}

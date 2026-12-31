package mx.starsplayer.music

import org.junit.Assert.assertEquals
import org.junit.Test

class LyricTapPlaybackTest {
    @Test fun tapSeeksBeforeResumingAPausedTrack() {
        val events = mutableListOf<String>()
        seekToLyricAndPlay(25_400L, 100_000L, { events += "seek:$it" }, { events += "play" })
        assertEquals(listOf("seek:25400", "play"), events)
    }

    @Test fun tapAtTheEndDoesNotSeekPastThePlayableTrack() {
        val events = mutableListOf<String>()
        seekToLyricAndPlay(5_001L, 5_000L, { events += "seek:$it" }, { events += "play" })
        assertEquals(listOf("seek:4999", "play"), events)
    }
}

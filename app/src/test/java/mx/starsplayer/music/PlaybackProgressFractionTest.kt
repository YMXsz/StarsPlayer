package mx.starsplayer.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class PlaybackProgressFractionTest {
    @Test fun retainedPausedTrackAllowsSeekWithoutPreparedDecoder() {
        assertTrue(canSeekDisplayedTrack(240000L, prepared = false, playing = false))
        assertTrue(canSeekDisplayedTrack(240000L, prepared = true, playing = true))
        assertFalse(canSeekDisplayedTrack(240000L, prepared = false, playing = true))
        assertFalse(canSeekDisplayedTrack(0L, prepared = false, playing = false))
    }
    @Test fun realClockKeepsSubsampleMotionAndClampsAtTrackEdges() {
        assertEquals(0f, playbackProgressFraction(-100L, 10000L), 0f)
        assertEquals(0f, playbackProgressFraction(100L, 0L), 0f)
        assertEquals(1f, playbackProgressFraction(11000L, 10000L), 0f)
        val start = playbackProgressFraction(1000L, 240000L)
        val next = playbackProgressFraction(1016L, 240000L)
        assertTrue(next > start)
        assertEquals(next, playbackProgressFraction(1016L, 240000L), 0f)
        assertTrue(playbackProgressFraction(500L, 240000L) < start)
    }
}

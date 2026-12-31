package mx.starsplayer.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricThumbTrackTest {
    @Test
    fun smallDragsMoveWithinTheSameRowInsteadOfJumpingWholeLines() {
        val track = LyricThumbTrack(24, 4.0)
        val a = track.positionAt(.2f)
        val b = track.positionAt(.22f)
        assertEquals(a.toInt(), b.toInt())
        assertTrue(b > a)
        assertEquals(.22, track.fractionAt(b.toInt(), b - b.toInt()), 1e-6)
    }

    @Test
    fun trackAccountsForRowsAlreadyInViewAtTheBottom() {
        val track = LyricThumbTrack(24, 4.5)
        assertEquals(0.0, track.positionAt(0f), 0.0)
        assertEquals(19.5, track.positionAt(1f), 0.0)
        assertEquals(1.0, track.fractionAt(19, .5), 0.0)
    }
    @Test
    fun viewportExcludesTheExpandedPlayerControls() {
        assertEquals(1700, lyricThumbViewportHeight(2800, 1000f, 100))
        assertEquals(2700, lyricThumbViewportHeight(2800, 0f, 100))
        assertEquals(1, lyricThumbViewportHeight(100, 150f, 0))
    }
}

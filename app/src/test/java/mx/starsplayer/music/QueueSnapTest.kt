package mx.starsplayer.music

import org.junit.Assert.assertEquals
import org.junit.Test

class QueueSnapTest {
    private fun snap(top: Int, history: Int = 600) =
        queueSnapDistance(top, height = 60, viewport = 440, historyHeight = history)

    @Test fun reverseFlingRevealsCurrentSongFromBothSidesOfPinnedModes() {
        fun distance(rowsPastNow: Int, offset: Int) = distanceToNow(rowsPastNow, offset, 72, 76, 46)
        assertEquals(0, distance(0, 0))
        assertEquals(71, distance(0, 71))
        assertEquals(72, distance(1, 0))
        assertEquals(147, distance(1, 75))
        assertEquals(148, distance(2, 0))
        assertEquals(250, distance(4, 10))
    }

    @Test fun longHistoryUsesCenterOfCurrentRow() {
        assertEquals(189, snap(189))
        assertEquals(-249, snap(191))
        assertEquals(0, snap(440))
    }

    @Test fun shortHistoryCanBeFullyRevealed() {
        assertEquals(35, snap(35, history = 110))
        assertEquals(-35, snap(75, history = 110))
        assertEquals(0, snap(110, history = 110))
    }

    @Test fun upcomingScrollCanHideTheCurrentRowAndContinueFreely() {
        assertEquals(-15, snap(-15))
        assertEquals(10, snap(-50))
        assertEquals(0, snap(-65))
        assertEquals(0, snap(0, history = 0))
    }
}

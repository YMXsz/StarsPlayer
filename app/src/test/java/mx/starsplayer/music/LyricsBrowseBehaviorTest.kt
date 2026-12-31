package mx.starsplayer.music

import org.junit.Assert.*
import org.junit.Test

class LyricsBrowseBehaviorTest {
    @Test fun foldedAreaRevealsWhileFollowingAndSeeksWhileBrowsing() {
        assertTrue(shouldRevealFoldedLyricControls(following = true, canSeek = true))
        assertFalse(shouldRevealFoldedLyricControls(following = false, canSeek = true))
        // Untimed lyrics have nowhere to seek to, so keep the controls accessible.
        assertTrue(shouldRevealFoldedLyricControls(following = false, canSeek = false))
    }

    @Test fun aShortDownwardDragDoesNotRevealTheFoldedControls() {
        val gesture = LyricsScrollDirection(NavigationCompactDistance.value)
        assertNull(gesture.move(40f, collapsed = true))
        assertNull(gesture.move(-8f, collapsed = true))
        assertNull(gesture.move(31f, collapsed = true))
        assertEquals(false, gesture.move(1f, collapsed = true))
    }

    @Test fun aGestureCanToggleOnlyOnceAndUpwardTravelCollapsesAfterTheSameDistance() {
        val gesture = LyricsScrollDirection(NavigationCompactDistance.value)
        assertEquals(false, gesture.move(64f, collapsed = true))
        assertNull(gesture.move(-90f, collapsed = false))
        gesture.reset()
        assertNull(gesture.move(-63f, collapsed = false))
        assertEquals(true, gesture.move(-1f, collapsed = false))
    }
}
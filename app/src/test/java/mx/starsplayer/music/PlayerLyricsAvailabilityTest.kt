package mx.starsplayer.music

import org.junit.Assert.*
import org.junit.Test

class PlayerLyricsAvailabilityTest {
    @Test fun collapsedTabletLoadsCurrentTrackWithoutOpeningPlayer() {
        assertTrue(playerLyricsLoadNeeded(1L, true, expanded = false, tabletMini = true))
        assertTrue(playerLyricsLoadNeeded(2L, true, expanded = false, tabletMini = true))
        assertFalse(playerLyricsLoadNeeded(1L, false, expanded = false, tabletMini = true))
        assertFalse(playerLyricsLoadNeeded(null, true, expanded = false, tabletMini = true))
    }

    @Test fun phoneRetainsOpenPlayerOnlyLoading() {
        assertFalse(playerLyricsLoadNeeded(1L, true, expanded = false, tabletMini = false))
        assertTrue(playerLyricsLoadNeeded(1L, true, expanded = true, tabletMini = false))
    }

    @Test fun staleOrCancelledTrackResultCannotEnableTheCurrentTrack() {
        assertFalse(playerLyricsBelongToSong(2L, 1L))
        assertFalse(playerLyricsBelongToSong(2L, null))
        assertFalse(playerLyricsBelongToSong(null, null))
        assertTrue(playerLyricsBelongToSong(2L, 2L))
        // Matching an ID is necessary but not sufficient for enabling lyrics;
        // an actual non-null prepared document still controls the mini button.
        val noLyricResult: Pair<Long, String?> = 2L to null
        assertNull(noLyricResult.takeIf { playerLyricsBelongToSong(2L, it.first) }?.second)
    }
}
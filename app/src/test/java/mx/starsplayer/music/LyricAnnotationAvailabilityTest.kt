package mx.starsplayer.music

import org.junit.Assert.*
import org.junit.Test

class LyricAnnotationAvailabilityTest {
    @Test fun pendingTrackRetainsThePreviousControlUntilTheNewResultArrives() {
        val translated = PlayerLyricAnnotationAvailability(translation = true)
        val previous = 1L to translated
        assertEquals(translated, playerLyricAnnotationAvailability(1L, previous))
        assertEquals(translated, playerLyricAnnotationAvailability(2L, previous))
        assertEquals(translated, playerLyricAnnotationAvailability(2L, 2L to translated))
        val pronunciation = PlayerLyricAnnotationAvailability(pronunciation = true)
        assertTrue(playerLyricAnnotationAvailability(2L, 2L to pronunciation).visible)
    }

    @Test fun onlyConfirmedAbsenceHidesAnAvailableControl() {
        val both = PlayerLyricAnnotationAvailability(translation = true, pronunciation = true)
        assertTrue(playerLyricAnnotationAvailability(2L, 1L to both).visible)
        assertFalse(playerLyricAnnotationAvailability(2L, 2L to PlayerLyricAnnotationAvailability()).visible)
        assertFalse(playerLyricAnnotationAvailability(null, 1L to both).visible)
        assertFalse(playerLyricAnnotationAvailability(1L, null).visible)
    }
}

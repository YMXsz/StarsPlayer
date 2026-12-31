package mx.starsplayer.music

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerNavigationOcclusionTest {
    @org.junit.Test fun playerMenuBackdropOnlyCapturesWithAConsumer() {
        org.junit.Assert.assertFalse(playerBackdropCaptureNeeded(true, false, false, false, false, false))
        org.junit.Assert.assertTrue(playerBackdropCaptureNeeded(true, false, true, false, false, false))
        org.junit.Assert.assertTrue(playerBackdropCaptureNeeded(true, false, false, true, false, false))
        org.junit.Assert.assertTrue(playerBackdropCaptureNeeded(true, false, false, false, true, false))
        org.junit.Assert.assertFalse(playerBackdropCaptureNeeded(true, true, true, false, false, false))
    }
    @Test fun fullyOpaquePlayerSkipsNavigationDraw() {
        assertTrue(playerFullyOccludesNavigation(true, false, false, 1f, 0f, true))
    }

    @Test fun openCloseDragAndReturnKeepNavigationVisible() {
        assertFalse(playerFullyOccludesNavigation(true, false, false, .999f, 0f, true))
        assertFalse(playerFullyOccludesNavigation(true, true, false, 1f, 0f, true))
        assertFalse(playerFullyOccludesNavigation(true, false, true, 1f, 0f, true))
        assertFalse(playerFullyOccludesNavigation(true, false, false, 1f, 1f, true))
        assertFalse(playerFullyOccludesNavigation(false, false, false, 1f, 0f, true))
        assertFalse(playerFullyOccludesNavigation(true, false, false, 1f, 0f, false))
    }
}
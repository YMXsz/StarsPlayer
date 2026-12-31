package mx.starsplayer.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TopMaskTapGuardTest {
    @Test fun dividerOnlyBlocksPaintedRegionDuringMotion() {
        val bottom = topMaskTouchBottom(140f, 12f, null, false)
        assertEquals(128f, bottom, .001f)
        assertTrue(topMaskBlocksPress(1f, 127f, bottom))
        assertFalse(topMaskBlocksPress(1f, 129f, bottom))
        assertFalse(topMaskBlocksPress(1f, -1f, bottom))
        assertFalse(topMaskBlocksPress(0f, 30f, bottom))
        assertFalse(topMaskBlocksPress(.004f, 30f, bottom))
        assertTrue(topMaskBlocksPress(.5f, 30f, bottom))
    }

    @Test fun transparentFadeTailDoesNotCaptureTouches() {
        val regular = topMaskTouchBottom(100f, 0f, 40f, false)
        assertTrue(topMaskBlocksPress(1f, 80f, regular))
        assertFalse(topMaskBlocksPress(1f, 98f, regular))
        val gradual = topMaskTouchBottom(100f, 0f, 100f, true)
        assertTrue(topMaskBlocksPress(1f, 90f, gradual))
        assertFalse(topMaskBlocksPress(1f, 99f, gradual))
    }
}

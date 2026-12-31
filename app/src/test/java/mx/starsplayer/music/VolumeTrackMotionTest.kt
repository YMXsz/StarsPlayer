package mx.starsplayer.music

import org.junit.Assert.*
import org.junit.Test

class VolumeTrackMotionTest {
    @Test fun referenceGeometryMatchesRestPressAndBothLimits() {
        val span = 670f
        val rest = volumeTrackMotion(span, 0f, 0f)
        assertEquals(0f, rest.left, .001f)
        assertEquals(6f, rest.heightDp, .001f)
        val pressed = volumeTrackMotion(span, 1f, 0f)
        assertEquals(-16.75f, pressed.left, .1f)
        assertEquals(16.75f, pressed.right, .1f)
        assertEquals(13.2f, pressed.heightDp, .01f)
        val min = volumeTrackMotion(span, 1f, -1f)
        val max = volumeTrackMotion(span, 1f, 1f)
        assertEquals(-53f, min.left, .5f)
        assertEquals(-3f, min.right, .5f)
        assertEquals(-min.right, max.left, .001f)
        assertEquals(-min.left, max.right, .001f)
        assertEquals(10.6f, min.heightDp, .01f)
    }
    @Test fun resistanceIsSymmetricBoundedAndReturnsToZero() {
        assertEquals(0f, volumeRubberBand(.5f), .001f)
        assertEquals(0f, volumeRubberBand(null), .001f)
        assertEquals(-1f, volumeRubberBand(-.5f), .001f)
        assertEquals(1f, volumeRubberBand(1.5f), .001f)
        assertEquals(-volumeRubberBand(-.06f), volumeRubberBand(1.06f), .001f)
    }
    @Test fun wavesPulseSequentiallyAndCompleteAtRest() {
        assertEquals(1.23f, volumeIconPulse(587.5f, 0f), .001f)
        assertEquals(1f, volumeIconPulse(200f, 350f), .001f)
        assertTrue(volumeIconPulse(937.5f, 350f) > volumeIconPulse(937.5f, 0f))
        for (i in 0..3) assertEquals(1f, volumeIconPulse(2300f, i * 350f), .001f)
    }
}
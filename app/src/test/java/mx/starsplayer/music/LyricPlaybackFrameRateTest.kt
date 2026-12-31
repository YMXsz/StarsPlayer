package mx.starsplayer.music

import org.junit.Assert.assertEquals
import org.junit.Test

class LyricPlaybackFrameRateTest {
    @Test fun retainsCurrentHighCadence() {
        assertEquals(120f, lyricPreferredRefreshRate(120f, listOf(60f, 90f, 120f, 144f)), 0f)
    }
    @Test fun requestsHighCadenceAfterAdaptiveDrop() {
        assertEquals(90f, lyricPreferredRefreshRate(60f, listOf(144f, 120f, 90f, 72f, 60f)), 0f)
    }
    @Test fun usesAvailableHighCadenceWithoutInventingMode() {
        assertEquals(120f, lyricPreferredRefreshRate(60f, listOf(60f, 120f)), 0f)
        assertEquals(72f, lyricPreferredRefreshRate(60f, listOf(60f, 72f)), 0f)
        assertEquals(0f, lyricPreferredRefreshRate(60f, listOf(60f, Float.NaN, Float.POSITIVE_INFINITY)), 0f)
    }
}

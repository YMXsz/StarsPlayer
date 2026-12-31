package mx.starsplayer.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StatusBarContentFadeTest {
    @Test fun visibleBandUsesPhysicalWindowCoordinates() {
        val h = 63f // 42dp at 240dpi
        assertEquals(0f, statusBarContentOpacity(0f, h), 0f)
        assertTrue(statusBarContentOpacity(1f, h) > 0f)
        assertEquals(.5f, statusBarContentOpacity(31.5f, h), .0001f)
        assertEquals(1f, statusBarContentOpacity(63f, h), 0f)
        assertEquals(1f, statusBarContentOpacity(65f, h), 0f)
        assertEquals(43f, statusBarContentFadeExtent(h, 20f, 400f), 0f)
        assertEquals(73f, statusBarContentFadeExtent(h, -10f, 400f), 0f)
        assertEquals(20f, statusBarContentFadeExtent(h, 12f, 20f), 0f)
        assertEquals(0f, statusBarContentFadeExtent(h, 64f, 400f), 0f)
    }
    @Test fun landingSearchUsesMeasuredFieldTopNotStatusHeight() {
        val fieldTop = 210f
        assertEquals(fieldTop, scrollingContentFadeBottom(63f, fieldTop), 0f)
        assertEquals(fieldTop, scrollingContentFadeBottom(0f, fieldTop), 0f)
        assertEquals(63f, scrollingContentFadeBottom(63f, null), 0f)
        assertEquals(63f, scrollingContentFadeBottom(63f, Float.NaN), 0f)
        assertEquals(160f, statusBarContentFadeExtent(fieldTop, 50f, 400f), 0f)
        assertEquals(.5f, statusBarContentOpacity(105f, fieldTop), 0f)
        assertEquals(1f, statusBarContentOpacity(fieldTop, fieldTop), 0f)
        assertTrue(statusBarContentOpacity(1f, fieldTop) > 0f)
    }
    @Test fun hiddenOrUnknownBandDoesNotFadePage() {
        assertEquals(0f, statusBarContentFadeExtent(0f, 0f, 400f), 0f)
        assertEquals(0f, statusBarContentFadeExtent(63f, Float.POSITIVE_INFINITY, 400f), 0f)
        assertEquals(1f, statusBarContentOpacity(-10f, 0f), 0f)
    }
}
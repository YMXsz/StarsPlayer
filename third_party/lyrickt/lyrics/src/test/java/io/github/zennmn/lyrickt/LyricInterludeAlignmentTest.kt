package io.github.zennmn.lyrickt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricInterludeAlignmentTest {
    @Test fun surroundingLyricsUseTheInsertedDotsAsTheirBlurAnchor() {
        val dotRow = 3
        assertEquals(dotRow - 1, lyricBlurRowAroundInterlude(2, dotRow))
        assertEquals(dotRow + 1, lyricBlurRowAroundInterlude(3, dotRow))
        assertEquals(dotRow + 2, lyricBlurRowAroundInterlude(4, dotRow))
        assertEquals(1, lyricBlurRowAroundInterlude(0, dotRow = 0))
    }
    @Test fun hostCanClearInterludeImmediatelyWithoutADismissalOverlayWhenSeeking() {
        assertFalse(shouldCaptureInterludeSeekDismissal(false, true, true, false))
        assertTrue(shouldCaptureInterludeSeekDismissal(true, true, true, false))
        assertFalse(shouldCaptureInterludeSeekDismissal(true, true, false, false))
        assertFalse(shouldCaptureInterludeSeekDismissal(true, true, true, true))
    }
    @Test
    fun compactInterludeUsesOneTextLineAndTheOrdinaryRowPadding() {
        val line = lyricLineBox(textHeightPx = 36f, topPaddingPx = 2f, bottomPaddingPx = 4f)
        assertEquals(42f, line.heightPx, 0f)
        assertEquals(20f, line.centerY, 0f)
        val dots = interludeDotsGeometry(400f, 2400f, 30f, 28f, false, lyricTextCenterY = line.centerY)
        assertEquals(line.centerY, dots.centerY, 0f)
    }
    @Test
    fun dotsUseTheLyricTextCenterRatherThanTheLargerSlotCenter() {
        val center = 20f
        val firstLayout = interludeDotsGeometry(400f, 720f, 30f, 28f, false, lyricTextCenterY = center)
        val largerLayout = interludeDotsGeometry(400f, 2400f, 30f, 28f, false, lyricTextCenterY = center)
        assertEquals(center, firstLayout.centerY, 0f)
        assertEquals(center, largerLayout.centerY, 0f)
        assertEquals(firstLayout.centerY, largerLayout.centerY, 0f)
    }

    @Test
    fun standAloneModeRetainsTheOriginalSlotCenter() {
        val geometry = interludeDotsGeometry(400f, 720f, 30f, 28f, false)
        assertEquals(interludeSlotHeight(30f, 720f) * .5f, geometry.centerY, 0f)
    }
}

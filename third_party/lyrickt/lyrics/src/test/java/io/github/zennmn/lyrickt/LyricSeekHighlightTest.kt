package io.github.zennmn.lyrickt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricSeekHighlightTest {
    @Test fun generousPaddingKeepsTheLargerBackgroundCenteredOnTheWords() {
        val band = lyricHighlightBand(2f, 38f, scale = 1f, shift = 0f, verticalPadding = 11f)
        assertEquals(58f, band.bottom - band.top, 0f)
        assertEquals(20f, (band.top + band.bottom) / 2f, 0f)
    }
    @Test fun highlightPadsTheTextEvenlyAboveAndBelow() {
        val band = lyricHighlightBand(2f, 38f, scale = 1f, shift = 0f, verticalPadding = 2f)
        assertEquals(0f, band.top, 0f)
        assertEquals(40f, band.bottom, 0f)
        assertEquals(20f, (band.top + band.bottom) / 2f, 0f)
    }

    @Test fun wrappedTextKeepsItsCenterWhenTheHarmonyAboveCollapses() {
        val band = lyricHighlightBand(32f, 104f, scale = .9f, shift = -28f, verticalPadding = 2f)
        assertEquals(40f, (band.top + band.bottom) / 2f, .001f)
        assertEquals(68.8f, band.bottom - band.top, .001f)
    }
    @Test fun tapFlashesImmediatelyThenFadesWithoutWaitingForTheDecoder() {
        assertEquals(.15f, lyricSeekHighlightAlpha(0), .0001f)
        assertTrue(lyricSeekHighlightAlpha(180) in 0f.. .14f)
        assertEquals(0f, lyricSeekHighlightAlpha(330), 0f)
    }

    @Test fun reducedMotionUsesABriefStaticHighlight() {
        assertEquals(.15f, lyricSeekHighlightAlpha(100, reducedMotion = true), .0001f)
        assertEquals(0f, lyricSeekHighlightAlpha(130, reducedMotion = true), 0f)
    }
}

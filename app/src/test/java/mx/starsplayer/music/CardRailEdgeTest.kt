package mx.starsplayer.music

import org.junit.Assert.assertEquals
import org.junit.Test

class CardRailEdgeTest {
    @Test fun fullBleedRailsUseTheScreenEdgeWithoutFading() {
        assertEquals(0, cardRailInteriorEdges(0f, 1080f, 1080))
        assertEquals(0, cardRailInteriorEdges(-18f, 1110f, 1080))
    }

    @Test fun pairedPageSlideUsesPageLocalEdgesNotTransientWindowEdges() {
        val width = 1080
        for (offset in listOf(-324f, -200f, -55f, -10f, 0f, 10f, 320f, 900f)) {
            val fullRailStart = offset
            val fullRailEnd = offset + width
            // Navigation changes window locations, not the rail's bounds within its page.
            assertEquals(0, cardRailInteriorEdges(fullRailStart - offset, fullRailEnd - offset, width))
            assertEquals(0, cardRailFadeEdges(0, true, true, true, true))
            val insetRailStart = offset + 140f
            val insetRailEnd = offset + 940f
            assertEquals(3, cardRailInteriorEdges(insetRailStart - offset, insetRailEnd - offset, width))
        }
        // Previously these ordinary full-width rails became falsely interior during pop/push.
        assertEquals(2, cardRailInteriorEdges(-55f, 1025f, width))
        assertEquals(1, cardRailInteriorEdges(320f, 1400f, width))
    }
    @Test fun onlyScreenInteriorEdgesFade() {
        assertEquals(1, cardRailInteriorEdges(1200f, 2400f, 2400))
        assertEquals(2, cardRailInteriorEdges(0f, 1800f, 2400))
        assertEquals(3, cardRailInteriorEdges(140f, 940f, 1080))
    }

    @Test fun unmappedAndSubpixelEdgesDoNotRequestALayer() {
        assertEquals(0, cardRailInteriorEdges(0f, 0f, 1080))
        assertEquals(0, cardRailInteriorEdges(.75f, 1079.3f, 1080))
        assertEquals(0, cardRailInteriorEdges(1300f, 1600f, 1080))
    }

    @Test fun onlyCurrentlyFadedRailsNeedAnIsolatedLayer() {
        assertEquals(0, cardRailFadeEdges(3, true, false, false, false))
        assertEquals(2, cardRailFadeEdges(3, true, false, true, false))
        assertEquals(1, cardRailFadeEdges(3, false, false, true, false))
        assertEquals(3, cardRailFadeEdges(3, true, false, false, true))
        assertEquals(1, cardRailFadeEdges(1, true, false, false, true))
        assertEquals(0, cardRailFadeEdges(0, true, true, true, true))
    }
}

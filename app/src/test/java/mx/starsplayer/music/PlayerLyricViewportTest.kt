package mx.starsplayer.music

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerLyricViewportTest {
    @Test fun openingAndClosingUseTheStationaryTransportEdge() {
        assertEquals(600f, playerLyricVisiblePanelHeight(1000f, 600f, 0f, 1f), .001f)
        assertEquals(350f, playerLyricVisiblePanelHeight(1000f, 600f, 250f, 1f), .001f)
        assertEquals(0f, playerLyricVisiblePanelHeight(1000f, 600f, 800f, 1f), .001f)
        assertEquals(1000f, playerLyricVisiblePanelHeight(1000f, 1000f, 0f, 1f), .001f)
    }

    @Test fun theDissolveScaleUsesTheSameTransformOriginAsTheMovingPane() {
        val pivot = 370f
        val scale = .94f
        val shift = 200f
        val local = playerLyricVisiblePanelHeight(1000f, 650f, shift, scale)
        val physical = shift + pivot + (local - pivot) * scale
        assertEquals(650f, physical, .001f)
    }
}

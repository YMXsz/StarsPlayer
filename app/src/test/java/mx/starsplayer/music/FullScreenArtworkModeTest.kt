package mx.starsplayer.music

import org.junit.Assert.*
import org.junit.Test

class FullScreenArtworkModeTest {
    @Test fun persistedValuesAreStableAndUnknownDefaultsToOff() {
        assertEquals(FullScreenArtworkMode.Off, FullScreenArtworkMode.decode(null))
        assertEquals(FullScreenArtworkMode.Off, FullScreenArtworkMode.decode("invalid"))
        assertEquals(FullScreenArtworkMode.Always, FullScreenArtworkMode.decode("always"))
        assertEquals(FullScreenArtworkMode.Tap, FullScreenArtworkMode.decode("tap"))
        assertEquals(FullScreenArtworkMode.Off, FullScreenArtworkMode.decode("off"))
        assertEquals(3, FullScreenArtworkMode.entries.map { it.storedValue }.distinct().size)
    }

    @Test fun allThreeModesIgnoreShapeAndTapDoesNotOverrideOtherModes() {
        assertTrue(FullScreenArtworkMode.Always.displaysFullScreen(false, true))
        assertTrue(FullScreenArtworkMode.Always.displaysFullScreen(true, true))
        assertFalse(FullScreenArtworkMode.Tap.displaysFullScreen(false, true))
        assertTrue(FullScreenArtworkMode.Tap.displaysFullScreen(true, true))
        assertFalse(FullScreenArtworkMode.Off.displaysFullScreen(false, true))
        assertFalse(FullScreenArtworkMode.Off.displaysFullScreen(true, true))
    }

    @Test fun missingArtworkAlwaysFallsBackToNormalCard() {
        FullScreenArtworkMode.entries.forEach {
            assertFalse(it.displaysFullScreen(false, false))
            assertFalse(it.displaysFullScreen(true, false))
        }
    }

    @Test fun squareAndNonSquareCanBothUseEditorialGeometryButNormalShapeIsPreserved() {
        listOf(.75f, 1f, 16f / 9f).forEach { aspect ->
            val editorial = editorialArtworkGeometry(360f, 800f, aspect, 448f, false)
            assertEquals(360f, editorial.imageWidth)
            val regular = fitArtworkRectangle(300, 300, aspect)
            assertEquals(aspect, regular.width.toFloat() / regular.height, .01f)
            assertTrue(regular.width <= 300 && regular.height <= 300)
        }
    }
}
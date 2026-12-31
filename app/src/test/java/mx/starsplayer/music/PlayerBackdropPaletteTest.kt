package mx.starsplayer.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerBackdropPaletteTest {
    private fun channel(color: Int, shift: Int) = (color ushr shift) and 255

    @Test fun vividBlueArtworkKeepsAColorfulTopAndGraduallyDarkensBelow() {
        val palette = albumPalette(IntArray(16) { 0xFF526ABA.toInt() }, 4)
        val top = palette[0]
        val bottom = palette[4]
        assertTrue(channel(top, 0) - channel(top, 16) >= 90)
        assertTrue(channel(top, 0) > channel(bottom, 0))
        assertTrue(channel(top, 8) > channel(bottom, 8))
        assertTrue(palette.all { channel(it, 24) == 255 })
    }

    @Test fun colorfulRedArtworkRetainsItsHue() {
        val color = albumPalette(IntArray(16) { 0xFFD24260.toInt() }, 4).first()
        assertTrue(channel(color, 16) > channel(color, 0))
        assertTrue(channel(color, 0) > channel(color, 8))
    }

    @Test fun neutralArtworkDoesNotAcquireAnArtificialTint() {
        val palette = albumPalette(IntArray(16) { 0xFF777777.toInt() }, 4)
        for (color in palette) {
            assertEquals(channel(color, 16), channel(color, 8))
            assertEquals(channel(color, 8), channel(color, 0))
        }
    }
}
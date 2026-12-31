package mx.starsplayer.music

import org.junit.Assert.*
import org.junit.Test

class HomeArtistTonesTest {
    @Test fun blueLogoOnWhiteStillProducesBlueGradient() {
        val pixels = IntArray(100) { if (it < 12) 0xFF229ACC.toInt() else 0xFFFFFFFF.toInt() }
        val tones = homeArtistTones(pixels)
        assertTrue(tones.bottom.blue > tones.bottom.red)
        assertTrue(tones.bottom.blue > tones.top.blue)
    }

    @Test fun redArtworkProducesRedGradient() {
        val tones = homeArtistTones(IntArray(100) { 0xFFAE3333.toInt() })
        assertTrue(tones.bottom.red > tones.bottom.blue)
        assertTrue(tones.bottom.red > tones.top.red)
    }

    @Test fun grayscaleArtworkDoesNotInventColor() {
        val tones = homeArtistTones(IntArray(100) { 0xFF999999.toInt() })
        assertEquals(tones.bottom.red, tones.bottom.green, .001f)
        assertEquals(tones.bottom.green, tones.bottom.blue, .001f)
    }
}

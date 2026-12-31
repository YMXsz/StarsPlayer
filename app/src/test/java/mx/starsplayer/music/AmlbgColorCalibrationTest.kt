package mx.starsplayer.music

import org.junit.Assert.*
import org.junit.Test

class AmlbgColorCalibrationTest {
    private fun rgb(r: Int, g: Int, b: Int) = (0xff shl 24) or (r shl 16) or (g shl 8) or b

    @Test fun dominantRedCoverGetsItsOwnMeasuredHue() {
        val red = rgb(210, 33, 48)
        val yellow = rgb(240, 205, 30)
        val neutral = rgb(220, 220, 220)
        val cover = IntArray(100) { i -> when {
            i < 82 -> red
            i < 88 -> yellow
            else -> neutral
        } }
        val anchor = amlbgRedHueAnchor(cover)
        assertTrue(anchor.amount > .7f)
        assertTrue(anchor.hue in -.20f..0.12f)
    }

    @Test fun orangeYellowBlueAndNeutralCoversAreNotGivenARedBias() {
        for (color in listOf(rgb(235, 120, 22), rgb(245, 200, 10),
            rgb(15, 90, 220), rgb(180, 180, 180), rgb(114, 107, 108))) {
            assertEquals(0f, amlbgRedHueAnchor(IntArray(100) { color }).amount, 0f)
        }
    }

    @Test fun multicolorCoversKeepTheirActualPalette() {
        val mixed = IntArray(100) { if (it < 50) rgb(220, 15, 20) else rgb(12, 80, 220) }
        assertEquals(0f, amlbgRedHueAnchor(mixed).amount, 0f)
        val warm = IntArray(100) { if (it < 52) rgb(230, 30, 25) else rgb(245, 191, 20) }
        assertEquals(0f, amlbgRedHueAnchor(warm).amount, 0f)
    }

    @Test fun trackTransitionFadesCalibrationWithoutInventingAnotherHue() {
        val red = AmlbgRedHueAnchor(-.1f, 1f)
        val none = AmlbgRedHueAnchor()
        assertEquals(red, mixAmlbgRedHueAnchor(red, none, 0f))
        val half = mixAmlbgRedHueAnchor(red, none, .5f)
        assertEquals(-.1f, half.hue, .0001f)
        assertEquals(.5f, half.amount, .0001f)
        assertEquals(none, mixAmlbgRedHueAnchor(red, none, 1f))
        assertEquals(.05f, mixAmlbgRedHueAnchor(red, AmlbgRedHueAnchor(.2f, 1f), .5f).hue, .0001f)
    }
}


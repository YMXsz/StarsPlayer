package mx.starsplayer.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IdleArtworkPaletteTest {
    @Test fun miniatureShowsItsRealBackdropButExpandedTileKeepsItsNeutralFill() {
        val tintedMini = idleArtworkFill(0f, true)
        val neutralMini = idleArtworkFill(0f, false)
        assertTrue(tintedMini.alpha < .25f)
        assertTrue(neutralMini.alpha < .35f)
        assertTrue(tintedMini.alpha < idleArtworkFill(.5f, true).alpha)
        assertEquals(1f, idleArtworkFill(1f, true).alpha, .001f)
        assertEquals(idleArtworkFill(1f, false), idleArtworkFill(1f, true))
    }
}

package mx.starsplayer.music

import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerArtworkShadowTest {
    @Test fun smallPausedCoverHasOnlyVeryFaintDownwardShadow() {
        val small = playerArtworkShadowSpec(220f)
        val normal = playerArtworkShadowSpec(320f)
        assertTrue(small.alpha < .05f)
        assertTrue(small.radius < 8f)
        assertTrue(small.offsetY > small.radius * .5f)
        assertTrue(normal.alpha > small.alpha * 5f)
        assertTrue(normal.offsetY > normal.radius * .5f)
    }

    @Test fun tabletLargeCoverHasMoreAmbientShadowThanPhone() {
        val normal = playerArtworkShadowSpec(320f)
        val large = playerArtworkShadowSpec(520f)
        
        assertTrue(large.alpha > normal.alpha)
        assertTrue(large.spread > normal.spread)
        assertTrue(large.offsetY < large.radius * .25f)
        assertEquals(.56f, large.alpha, .001f)
        assertEquals(21f, large.radius, .001f)
        assertEquals(1f, large.spread, .001f)
        assertEquals(4.41f, large.offsetY, .01f)
        assertEquals(22f, normal.radius, .001f)
        assertEquals(.31f, normal.alpha, .001f)
    }

    @Test fun shadowChangesContinuouslyWithActualCoverSize() {
        for (size in listOf(220f, 320f, 340f, 520f)) {
            val left = playerArtworkShadowSpec(size - .01f)
            val right = playerArtworkShadowSpec(size + .01f)
            assertEquals(left.alpha, right.alpha, .0001f)
            assertEquals(left.radius, right.radius, .001f)
        }
    }
}
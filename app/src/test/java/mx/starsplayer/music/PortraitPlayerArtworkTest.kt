package mx.starsplayer.music

import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Test

class PortraitPlayerArtworkTest {
    @Test fun playingArtworkAlignsWithBothControlEdgesAndKeepsPausedSize() {
        val artwork = portraitPlayerArtwork(360.dp, 320.dp)
        assertEquals(28.dp, artwork.inset)
        assertEquals(304.dp, artwork.coverSize(0f))
        assertEquals(240.dp, artwork.coverSize(1f))
        assertEquals(360.dp - artwork.inset * 2, artwork.coverSize(0f))
    }
    @Test fun shorterPortraitUsesTheActualArtworkBoundary() {
        val artwork = portraitPlayerArtwork(360.dp, 264.dp)
        assertEquals(48.dp, artwork.inset)
        assertEquals(264.dp, artwork.coverSize(0f))
        assertEquals(198.dp, artwork.coverSize(1f))
    }
    @Test fun lyricTypographyUsesActualExpandedArtworkBoundary() {
        val inset = portraitPlayerArtwork(360.dp, 264.dp).inset
        for (timed in listOf(true, false)) {
            val typography = playerLyricTypography(timed, inset)
            assertEquals(48f, typography.leftContentInsetDp!!, 0f)
            assertEquals(48f, typography.rightContentInsetDp!!, 0f)
            assertEquals(if (timed) 30f else 18f, typography.mainTextSizeSp!!, 0f)
        }
    }
}
package mx.starsplayer.music

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IdlePlayerLayoutTest {
    @Test fun artworkMatchesReferenceProportions() {
        val layout = IdlePlayerLayout(440.dp, 956.dp, 54.dp, 34.dp)
        assertEquals(274f, layout.coverSize.value, 1f)
        assertEquals(332f, (layout.coverTop + layout.coverSize / 2).value, 1f)
    }

    @Test fun shortScreensKeepArtworkAndControlsClearOfSystemBars() {
        val layout = IdlePlayerLayout(320.dp, 480.dp, 32.dp, 48.dp)
        assertTrue(layout.coverTop > layout.handleTop + 4.dp)
        assertTrue(layout.coverTop + layout.coverSize < layout.titleTop)
        assertTrue(layout.titleTop + layout.titleHeight < layout.seekTop)
        assertTrue(layout.playCenter + 32.dp <= layout.volumeCenter - 20.dp)
        assertTrue(layout.volumeCenter + 20.dp <= layout.bottomCenter - 24.dp)
        assertTrue(layout.bottomCenter + 24.dp <= 480.dp - 48.dp)
    }
}

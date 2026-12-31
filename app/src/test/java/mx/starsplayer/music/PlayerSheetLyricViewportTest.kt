package mx.starsplayer.music

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerSheetLyricViewportTest {
    @Test fun visibleLyricBodyOwnsBothVerticalDirectionsFromTouchDown() {
        assertTrue(playerLyricViewportOwnsTouch(Offset(0f, 0f), 600f, 800f, 150f))
        assertTrue(playerLyricViewportOwnsTouch(Offset(599f, 649f), 600f, 800f, 150f))
        assertFalse(playerLyricViewportOwnsTouch(Offset(-1f, 300f), 600f, 800f, 150f))
        assertFalse(playerLyricViewportOwnsTouch(Offset(300f, -1f), 600f, 800f, 150f))
        assertFalse(playerLyricViewportOwnsTouch(Offset(600f, 300f), 600f, 800f, 150f))
    }

    @Test fun coveredTransportAndInactiveLyricsDoNotClaimSheetGestures() {
        assertFalse(playerLyricViewportOwnsTouch(Offset(300f, 650f), 600f, 800f, 150f))
        assertFalse(playerLyricViewportOwnsTouch(Offset(300f, 20f), 600f, 800f, Float.POSITIVE_INFINITY))
        assertTrue(playerLyricViewportOwnsTouch(Offset(300f, 799f), 600f, 800f, 0f))
        assertFalse(playerLyricViewportOwnsTouch(Offset(300f, 800f), 600f, 800f, 0f))
    }
}

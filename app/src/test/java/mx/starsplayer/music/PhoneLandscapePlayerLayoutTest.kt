package mx.starsplayer.music

import android.content.res.Configuration
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneLandscapePlayerLayoutTest {
    @Test fun onlyLandscapePhonesUseThisLayout() {
        assertTrue(isPhoneLandscape(Configuration.ORIENTATION_LANDSCAPE, 360))
        assertFalse(isPhoneLandscape(Configuration.ORIENTATION_PORTRAIT, 360))
        assertFalse(isPhoneLandscape(Configuration.ORIENTATION_LANDSCAPE, 600))
    }

    @Test fun artworkAndRightPaneStayInsideSafeBoundsInBothDirections() {
        for ((left, right) in listOf(76.dp to 0.dp, 0.dp to 76.dp)) {
            val player = PhoneLandscapePlayerLayout(800.dp, 360.dp, left, right, 12.dp)
            assertTrue(player.coverLeft > left)
            assertTrue(player.coverLeft + player.coverSize < player.rightLeft)
            assertTrue(player.rightLeft + player.rightWidth < 800.dp - right)
            assertTrue(player.coverTop + player.coverSize <= 348.dp)
            assertEquals(player.coverTop.value, 360f - (player.coverTop + player.coverSize).value, .01f)
            assertTrue(player.togglesTop + PhoneLandscapeShortcutTouchSize <= 348.dp)
            val bottom = player.togglesTop + (PhoneLandscapeShortcutTouchSize + PlayerPanelShortcutFace) / 2
            assertEquals((player.coverTop + player.coverSize).value, bottom.value, .01f)
            assertTrue(player.panelBottom > player.panelTop)
            val screenLyricCenter = player.panelTop + PhoneLandscapeQueueHeaderHeight + player.lyricFocusCenter
            assertEquals(180f, screenLyricCenter.value, .01f)
            assertTrue(screenLyricCenter < player.auxiliaryPanelBottom(0f))
            assertTrue(screenLyricCenter < player.auxiliaryPanelBottom(1f))
        }
    }

    @Test fun albumCoverAndSharedFlightUseCompactHeightOnlyForPhoneLandscape() {
        assertEquals(164.16f, albumDetailCoverSize(800.dp, 360.dp, true).value, .01f)
        assertEquals(345f, albumDetailCoverSize(800.dp, 360.dp, false).value, .01f)
    }

    @Test fun artistsCanGrowWithinTheExistingSeekSpacingWithoutClipping() {
        assertEquals(16.dp, landscapeMetadataSeekGap(20.dp, 44.dp))
        assertEquals(60.dp, 44.dp + landscapeMetadataSeekGap(20.dp, 44.dp))
        assertEquals(4.dp, landscapeMetadataSeekGap(20.dp, 72.dp))
    }
}
package mx.starsplayer.music

import mx.starsplayer.music.ui.theme.overlaySuppressesGlassLighting
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import androidx.compose.ui.unit.dp

class UserSettingsSheetTest {
    @Test fun tabletSettingsRailUsesTwentyPercentAndKeepsNarrowAndHugeWindowsUsable() {
        assertEquals(156.dp, settingsTabletRailWidth(600.dp))
        assertEquals(192.dp, settingsTabletRailWidth(960.dp))
        assertEquals(256.dp, settingsTabletRailWidth(1280.dp))
        assertEquals(340.dp, settingsTabletRailWidth(1700.dp))
        assertEquals(360.dp, settingsTabletRailWidth(2200.dp))
    }
    @Test fun portraitTabletSettingsPanelIsCenteredInsideSafeInsets() {
        val panel = settingsTabletFloatingPanel(960.dp, 1707.dp, 0.dp, 24.dp, 0.dp, 42.dp)
        assertEquals(806.4f, panel.width.value, .01f)
        assertEquals(760.dp, panel.height)
        assertEquals(76.8f, panel.left.value, .01f)
        assertEquals(464.5f, panel.top.value, .01f)
        assertEquals(76.8f, (960.dp - panel.right).value, .01f)
        assertEquals(440.5f, (1707.dp - 42.dp - panel.bottom).value, .01f)
    }

    @Test fun landscapeTabletSettingsPanelIsCappedAndCenteredInTheSafeWindow() {
        val panel = settingsTabletFloatingPanel(1707.dp, 960.dp, 12.dp, 24.dp, 20.dp, 42.dp)
        assertEquals(1040.dp, panel.width)
        assertEquals(733.08f, panel.height.value, .01f)
        assertEquals(329.5f, panel.left.value, .01f)
        assertEquals(104.46f, panel.top.value, .01f)
        assertEquals(317.5f, (1707.dp - 20.dp - panel.right).value, .01f)
        assertEquals(80.46f, (960.dp - 42.dp - panel.bottom).value, .01f)
    }

    @Test fun narrowTabletRetainsActualOutsideTapMarginsWithoutExceedingSafeArea() {
        val panel = settingsTabletFloatingPanel(600.dp, 600.dp, 0.dp, 24.dp, 0.dp, 42.dp)
        assertEquals(552.dp, panel.width)
        assertEquals(486.dp, panel.height)
        assertEquals(24.dp, panel.left)
        assertEquals(48.dp, panel.top)
        assertEquals(24.dp, 600.dp - panel.right)
        assertEquals(24.dp, 600.dp - 42.dp - panel.bottom)
    }

    @Test fun playbackAndSettingsShareTheReleaseThresholds() {
        assertEquals(SheetPullRelease.Return, playbackSheetPullRelease(110f, 800f, 100f, 1000f))
        assertEquals(SheetPullRelease.Return, playbackSheetPullRelease(460f, 800f, null, 1000f))
        assertEquals(SheetPullRelease.Return, playbackSheetPullRelease(400f, 800f, 1000f, 1000f))
        assertEquals(SheetPullRelease.Close, playbackSheetPullRelease(405f, 800f, 100f, 1000f))
        assertEquals(SheetPullRelease.Fling, playbackSheetPullRelease(35f, 800f, 1080f, 1000f))
    }

    @Test fun modalScrimReducesBackgroundByOneQuarterAtFullPresentation() {
        assertEquals(.25f, modalBackdropDimAlpha(modalBackdropProgress(1f, 0f)), 0f)
        assertEquals(.125f, modalBackdropDimAlpha(modalBackdropProgress(.5f, 0f)), 0f)
        assertEquals(.125f, modalBackdropDimAlpha(modalBackdropProgress(1f, .5f)), 0f)
        assertEquals(0f, modalBackdropDimAlpha(modalBackdropProgress(0f, 0f)), 0f)
        assertEquals(0f, modalBackdropDimAlpha(modalBackdropProgress(1f, 2f)), 0f)
        assertEquals(0f, mx.starsplayer.music.ui.theme.coveredGlassLightingFraction(true), 0f)
        assertEquals(1f, mx.starsplayer.music.ui.theme.coveredGlassLightingFraction(false), 0f)
        assertEquals(.25f, modalBackdropDimAlpha(2f), 0f)
    }

    @Test fun glassLightingRestoresAtCommittedOverlayDismissalNotAtAnimationEnd() {
        val suppress = ::overlaySuppressesGlassLighting
        assertFalse(suppress(false, false))
        assertTrue(suppress(true, false))
        assertFalse(suppress(true, true))
        assertFalse(suppress(false, true))
    }

    @Test fun showsTitleMaskOnlyWhenContentScrollsUnderIt() {
        assertFalse(settingsContentBehindTitle(0, 63))
        assertFalse(settingsContentBehindTitle(63, 63))
        assertTrue(settingsContentBehindTitle(64, 63))
    }
}

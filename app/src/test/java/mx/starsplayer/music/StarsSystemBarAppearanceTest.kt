package mx.starsplayer.music

import org.junit.Assert.assertEquals
import org.junit.Test

class StarsSystemBarAppearanceTest {
    @Test fun welcomeKeepsDarkIconsUntilItIsRemoved() {
        assertEquals(
            StarsSystemBarAppearance(true, true),
            StarsSystemBarAppearance.forContent(false, false, welcomeVisible = true),
        )
        assertEquals(
            StarsSystemBarAppearance(false, false),
            StarsSystemBarAppearance.forContent(false, false, welcomeVisible = false),
        )
    }

    @Test fun routeSpecificStatusAndNavigationContrastRemainIndependent() {
        assertEquals(
            StarsSystemBarAppearance(true, false),
            StarsSystemBarAppearance.forContent(true, false, welcomeVisible = false),
        )
    }
    @Test fun statusAndNavigationFollowPageTheme() {
        assertEquals(StarsSystemBarAppearance(false, false), StarsSystemBarAppearance.forPageTheme(true, true, false))
        assertEquals(StarsSystemBarAppearance(true, true), StarsSystemBarAppearance.forPageTheme(false, true, false))
        assertEquals(StarsSystemBarAppearance(false, false), StarsSystemBarAppearance.forPageTheme(false, false, false))
        assertEquals(StarsSystemBarAppearance(true, true), StarsSystemBarAppearance.forPageTheme(true, false, true))
    }
}
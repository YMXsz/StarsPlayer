package mx.starsplayer.music

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class RootTabContentSpacingTest {
    @Test fun portraitRootTabsShareVisualFirstContentLine() {
        val common = rootTabFirstContentTop(false)
        assertEquals(common, rootTabTitleSpace(false) + rootHomeFirstInset(false) + 9.dp)
        assertEquals(common, rootTabTitleSpace(false) + rootBrowseFirstInset(false) + 9.dp)
        assertEquals(common, rootLibraryTitleSpace(false) + 18.dp)
    }
    @Test fun landscapeRootTabsShareVisualFirstContentLine() {
        val common = rootTabFirstContentTop(true)
        assertEquals(common, rootTabTitleSpace(true) + rootHomeFirstInset(true) + 4.dp)
        assertEquals(common, rootTabTitleSpace(true) + rootBrowseFirstInset(true) + 1.dp)
        assertEquals(common, rootLibraryTitleSpace(true))
    }
}
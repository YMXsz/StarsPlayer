package mx.starsplayer.music

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import mx.starsplayer.music.ui.theme.StarsGlass
import org.junit.Test

class LibraryTabletTabTitleTest {
    @Test fun labelExchangeUsesTheExactButtonBlurAndOpacityCurves() {
        val transition = starsTabLabelTransition()
        assertEquals(StarsGlass.actionMorphMillis, transition.durationMillis)
        assertEquals(StarsGlass.actionTransitionBlur, transition.blurRadius)
        for (step in 0..100) {
            val progress = step / 100f
            assertEquals(StarsToolbarMotion.move(progress), transition.opacityProgress(progress), 0f)
            assertEquals(StarsToolbarMotion.blur(progress), transition.blurProgress(progress), 0f)
        }
        assertEquals(0f, transition.blurProgress(0f), 0f)
        assertTrue(transition.blurProgress(.5f) > .99f)
        assertEquals(0f, transition.blurProgress(1f), 0f)
    }
    @Test fun selectedLibraryUsesCollectionTitleAndReturnsToRoot() {
        assertEquals("专辑", libraryTabLabel("资料库", "专辑", "library", false))
        assertEquals("资料库", libraryTabLabel("资料库", null, "library", false))
    }
    @Test fun otherTabsPinnedTabsAndSidebarEditingKeepLibraryLabel() {
        for (key in listOf("home", "browse", "search", "libraryAlbums")) {
            assertEquals("资料库", libraryTabLabel("资料库", "专辑", key, false))
        }
        assertEquals("资料库", libraryTabLabel("资料库", "专辑", "library", true))
    }
    @Test fun tabTitleConsumesNoAdditionalTitleBandAndOtherLayoutsKeepTheirInset() {
        assertEquals(0.dp, libraryCollectionBodyInset(false, true))
        assertEquals(56.dp, libraryCollectionBodyInset(false, false))
        assertEquals(PhoneLandscapeCollectionBodyTop, libraryCollectionBodyInset(true, false))
        assertEquals(PhoneLandscapeCollectionBodyTop, libraryCollectionBodyInset(false, false, true))
    }
}
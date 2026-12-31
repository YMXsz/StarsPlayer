package mx.starsplayer.music

import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneLandscapeHomeLayoutTest {
    @Test fun liveTabletForegroundPaddingMovesOnlyTheLeadingInsetWithoutRecreatingTheViewport() {
        var sidebar = 0.dp
        val sides = PhoneLandscapeSideInsets(0.dp, 0.dp) { sidebar + 32.dp to 32.dp }
        val padding = sides.contentPadding(4.dp)
        assertEquals(36.dp, padding.calculateLeftPadding(LayoutDirection.Ltr))
        assertEquals(36.dp, padding.calculateRightPadding(LayoutDirection.Ltr))
        sidebar = 240.dp
        assertEquals(276.dp, padding.calculateLeftPadding(LayoutDirection.Ltr))
        assertEquals(36.dp, padding.calculateRightPadding(LayoutDirection.Ltr))
        assertEquals(36.dp, padding.calculateLeftPadding(LayoutDirection.Rtl))
        assertEquals(276.dp, padding.calculateRightPadding(LayoutDirection.Rtl))
    }
    @Test fun measuredWindowWinsWhileConfigurationCatchesUp() {
        assertEquals(true, measuredPhoneLandscape(800.dp, 360.dp, 360, false))
        assertEquals(false, measuredPhoneLandscape(360.dp, 800.dp, 360, true))
        assertEquals(false, measuredPhoneLandscape(1200.dp, 800.dp, 800, true))
        assertEquals(true, measuredPhoneLandscape(0.dp, 0.dp, 360, true))
    }

    @Test fun phoneLandscapeButtonsKeepTheTitleCenterAndGivePairsSpace() {
        assertEquals(39f, (PhoneLandscapeToolbarButtonTop + PhoneLandscapeToolbarButtonSize / 2).value, .01f)
        assertEquals(37f, toolbarGlassWidth(37f, 1f, 10f, 10f, 0f), .01f)
        assertEquals(60.5f, toolbarGlassWidth(37f, 1.5f, 10f, 10f, 0f), .01f)
        assertEquals(84f, toolbarGlassWidth(37f, 2f, 10f, 10f, 0f), .01f)
        assertEquals(88f, toolbarGlassWidth(44f, 2f, 0f, 10f, 0f), .01f)
    }

    @Test fun pageContentAndToolbarHaveDistinctSymmetricGutters() {
        assertEquals(80f, landscapeContentGutter(800.dp, 36.dp).value, .01f)
        assertEquals(31.2f, landscapeToolbarGutter(800.dp).value, .01f)
        assertEquals(92f, landscapeContentGutter(800.dp, 84.dp).value, .01f)
    }

    @Test fun featuredRowKeepsThreeCardsAndAPreviewBeyondTheSafeInset() {
        val layout = PhoneLandscapeHomeLayout(800.dp, 36.dp, 0.dp)
        assertEquals(80f, layout.start.value, .01f)
        val fourthStart = layout.start + (layout.artworkWidth + layout.gap) * 3
        val preview = 800.dp - fourthStart
        assertTrue(preview > layout.artworkWidth * .35f)
        assertTrue(preview < layout.artworkWidth * .5f)
    }

    @Test fun landscapeShelvesAndLibraryGridsShareTheSameFittedArtworkSize() {
        val standard = landscapeAlbumTiles(800.dp, 36.dp)
        assertEquals(4, standard.columns)
        assertEquals(151.75f, standard.artwork.value, .01f)
        val cutout = landscapeAlbumTiles(800.dp, 84.dp)
        assertEquals(4, cutout.columns)
        assertEquals(616f, (cutout.artwork * cutout.columns + LandscapeAlbumCardGap * (cutout.columns - 1)).value, .01f)
        assertEquals(1, landscapeAlbumTiles(130.dp, 12.dp).columns)
    }

    @Test fun detailMarginsUseTheLargerSideInEitherOrientation() {
        assertEquals(PhoneLandscapeSideInsets(36.dp, 36.dp), symmetricPhoneLandscapeInsets(36.dp, 0.dp))
        assertEquals(PhoneLandscapeSideInsets(36.dp, 36.dp), symmetricPhoneLandscapeInsets(0.dp, 36.dp))
    }

    @Test fun landscapeLetterIndexLivesInTheOuterSafeGutter() {
        val gutter = 80.dp
        val safe = 24.dp
        val inset = landscapeLetterIndexEndInset(gutter, safe)
        assertEquals(41f, inset.value, .01f)
        assertTrue(inset >= safe)
        assertTrue(inset + LibraryLetterRailWidth <= gutter)
        assertEquals(29f, landscapeLetterIndexEndInset(gutter, 0.dp).value, .01f)
    }

    @Test fun landscapeLetterIndexUsesLargerTypeWithoutOverflowingTheContent() {
        assertEquals(18f, libraryLetterIndexCell(240.dp, 5, true).value, .01f)
        assertEquals(12f, libraryLetterIndexFontSize(18.dp, true), .01f)
        val dense = libraryLetterIndexCell(240.dp, 24, true)
        assertEquals(10f, dense.value, .01f)
        assertEquals(9.5f, libraryLetterIndexFontSize(dense, true), .01f)
        assertEquals(10f, libraryLetterIndexFontSize(14.dp, false), .01f)
    }

    @Test fun landscapeNavigationWidthIsCenteredAndDoesNotTouchTheCutout() {
        assertEquals(536f, phoneLandscapeChromeWidth(800.dp, 36.dp).value, .01f)
        assertTrue(phoneLandscapeChromeWidth(650.dp, 106.dp) <= 406.dp)
    }
    @Test fun tabletForegroundGridNeverChangesColumnIdentityAtSidebarEndpoint() {
        val base = tabletForegroundGridTiles(1700.dp, 1700.dp, 90.dp, 90.dp)
        var previous = base.artwork
        for (inset in listOf(40.dp, 100.dp, 200.dp, 300.dp, 400.dp)) {
            val available = 1700.dp - inset
            val safe = (90.dp - inset).coerceAtLeast(0.dp)
            val result = tabletForegroundGridTiles(1700.dp, available, 90.dp, safe)
            assertEquals(base.columns, result.columns)
            val total = result.artwork * result.columns + LandscapeAlbumCardGap * (result.columns - 1) +
                tabletContentGutter(available, 18.dp, safe) * 2
            assertEquals(available.value, total.value, .05f)
            assertTrue(kotlin.math.abs(result.artwork.value - previous.value) < 30f)
            previous = result.artwork
        }
    }

    @Test fun tabletPlaceholdersConsumeOnlyActualForegroundAndSafeArea() {
        assertEquals(64.dp to 24.dp, tabletForegroundPlaceholderInsets(0.dp, 40.dp, 0.dp, 24.dp))
        assertEquals(224.dp to 24.dp, tabletForegroundPlaceholderInsets(200.dp, 40.dp, 0.dp, 24.dp))
        assertEquals(424.dp to 40.dp, tabletForegroundPlaceholderInsets(400.dp, 40.dp, 16.dp, 24.dp))
    }

    @Test fun tabletBackAndContentShareTheForegroundStartInBothCutoutOrientations() {
        val width = 1376.dp
        val requested = LibraryCollectionSideMargin
        assertEquals(72.dp to 32.dp, tabletForegroundContentInsets(width, 0.dp, requested, 64.dp, 0.dp))
        assertEquals(32.dp to 72.dp, tabletForegroundContentInsets(width, 0.dp, requested, 0.dp, 64.dp))
        val docked = tabletForegroundContentInsets(width, 300.dp, requested, 64.dp, 0.dp)
        assertEquals(300f + 1076f * .024f, docked.first.value, .01f)
        assertEquals(1076f * .024f, docked.second.value, .01f)
    }

    @Test fun tabletGuttersDoNotDuplicateThePhysicalCutoutOnTheOtherSide() {
        val width = 1707.dp
        assertEquals(84.dp, tabletContentGutter(width, 18.dp, 76.dp))
        assertEquals(32.dp, tabletContentGutter(width, 18.dp, 0.dp))
        val base = tabletForegroundGridTiles(width, width, 76.dp, 76.dp, 0.dp, 0.dp)
        val docked = tabletForegroundGridTiles(width, width - 410.dp, 76.dp, 0.dp, 0.dp, 0.dp)
        assertEquals(base.columns, docked.columns)
        val total = base.artwork * base.columns + LandscapeAlbumCardGap * (base.columns - 1) + 84.dp + 32.dp
        assertEquals(width.value, total.value, .05f)
    }
}

package mx.starsplayer.music

import org.junit.Assert.*
import org.junit.Test
import androidx.compose.ui.unit.dp

class LibraryListSearchTest {
    @Test fun initiallyCollapsedShortListRevealsAfterUpwardBounce() {
        assertTrue(librarySearchUpwardBounce(-10f, 0f, false, false))
        assertFalse(librarySearchUpwardBounce(-10f, 0f, false, true))
        assertFalse(librarySearchUpwardBounce(-10f, 0f, true, false))
        assertFalse(librarySearchUpwardBounce(10f, 0f, false, false))
        assertFalse(librarySearchUpwardBounce(-10f, 1f, false, false))
    }
    @Test fun collapseConsumesBoundaryEventBeforeAnyListBounce() {
        assertEquals(-40f, librarySearchDragConsumption(-40f, .2f, 0f, 100f), .001f)
        assertEquals(-8f, librarySearchDragConsumption(-8f, .5f, .42f, 100f), .001f)
        assertEquals(-100f, librarySearchDragConsumption(-100f, .2f, 0f, 100f), .001f)
        assertEquals(0f, librarySearchDragConsumption(-20f, 0f, 0f, 100f), .001f)
        assertEquals(10f, librarySearchDragConsumption(20f, .9f, 1f, 100f), .001f)
    }
    @Test fun remainingShortListDragTransfersToEdgeOnlyAfterFullCollapse() {
        assertFalse(librarySearchHandoffToEdge(-20f, .1f, true, false))
        assertTrue(librarySearchHandoffToEdge(-20f, 0f, true, false))
        assertFalse(librarySearchHandoffToEdge(-20f, 0f, true, true))
        assertFalse(librarySearchHandoffToEdge(-20f, 0f, false, false))
        assertFalse(librarySearchHandoffToEdge(20f, 0f, true, false))
    }
    @Test fun collapseOnlyDoesNotLeakReleaseVelocityIntoList() {
        assertFalse(librarySearchPassFling(0f, true, 0f))
        assertFalse(librarySearchPassFling(0f, true, 1f))
        assertTrue(librarySearchPassFling(0f, true, 20f))
        assertFalse(librarySearchPassFling(1f, true, 20f))
        assertFalse(librarySearchPassFling(0f, false, 20f))
    }
    @Test fun fieldCompressesWithoutClippingTheBackground() {
        assertEquals(44.dp, librarySearchCompressedHeight(44.dp, 1f))
        assertEquals(22.dp, librarySearchCompressedHeight(44.dp, .5f))
        assertEquals(0.dp, librarySearchCompressedHeight(44.dp, 0f))
        assertEquals(44.dp, librarySearchCompressedHeight(44.dp, 1.2f))
        assertEquals(6.dp, librarySearchTitleGap(false))
        assertEquals(0.dp, librarySearchTitleGap(true))
    }
    @Test fun collectionPlaybackGapIsSharedAtEveryRevealStage() {
        assertEquals(18.dp, libraryCollectionPlaybackTopGap(false, 0f))
        assertEquals(13.dp, libraryCollectionPlaybackTopGap(false, .5f))
        assertEquals(8.dp, libraryCollectionPlaybackTopGap(false, 1f))
        assertEquals(16.dp, libraryCollectionPlaybackTopGap(true, 0f))
        assertEquals(6.dp, libraryCollectionPlaybackTopGap(true, 1f))
        assertEquals(18.dp, LibraryCollectionSideMargin)
    }
    @Test fun placeholderFadesBeforeTheCapsuleDisappears() {
        assertEquals(1f, librarySearchPlaceholderAlpha(1f), .001f)
        assertEquals(.5f, librarySearchPlaceholderAlpha(.86f), .001f)
        assertEquals(0f, librarySearchPlaceholderAlpha(.72f), .001f)
        assertEquals(0f, librarySearchPlaceholderAlpha(0f), .001f)
    }
    @Test fun startsCollapsedAndOnlyChildCollectionsHaveSearch() {
        assertNull(librarySearchCategory("library"))
        assertNull(librarySearchCategory("allSongs"))
        assertEquals(LibraryCategory.Songs, librarySearchCategory("librarySongs"))
        assertEquals(LibraryCategory.Playlists, librarySearchCategory("libraryPlaylists"))
        assertEquals(LibraryCategory.Songs, librarySearchCategory(localPlaylistRoute("My Playlist")))
        val search = LibraryListSearchState(LibraryCategory.Songs)
        assertEquals(0f, search.fraction, 0f)
        assertFalse(search.active)
    }
    @Test fun evenTinyTopBounceRevealsSearchRegardlessOfListLength() {
        assertEquals(1f, librarySearchSettle(.01f, false, true, 0f, topBounce = true), 0f)
        assertEquals(1f, librarySearchSettle(.01f, false, false, 0f, topBounce = true), 0f)
        assertEquals(0f, librarySearchSettle(0f, false, true, 0f), 0f)
    }
    @Test fun headerActivationLocksPlacementAndSharesProgress() {
        val search = LibraryListSearchState(LibraryCategory.Songs)
        search.open()
        assertTrue(search.placementLocked)
        search.activation.floatValue = .4f
        assertEquals(.6f, librarySearchRemaining(search.activation.floatValue), .001f)
        search.activationMoving = false
        assertFalse(search.placementLocked)
        search.revealMoving = true
        assertTrue(search.placementLocked)
        search.close()
        assertTrue(search.activationMoving)
    }
    @Test fun shortRevealedListSpringsBackEvenAfterFullUpwardDrag() {
        assertEquals(1f, librarySearchSettle(0f, true, false, -1500f), 0f)
    }
    @Test fun scrollableListMayCloseAndInitialPullCanReveal() {
        assertEquals(0f, librarySearchSettle(.1f, true, true, -600f), 0f)
        assertEquals(0f, librarySearchSettle(.9f, true, true, 0f, upwardFromRevealed = true), 0f)
        assertEquals(1f, librarySearchSettle(.1f, true, false, 0f, upwardFromRevealed = true), 0f)
        assertEquals(1f, librarySearchSettle(.6f, false, false, 0f), 0f)
        assertEquals(0f, librarySearchSettle(.1f, false, false, 0f), 0f)
    }
    @Test fun filteringStaysWithinTheCurrentCollectionAndMatchesMetadata() {
        assertTrue(libraryListMatches("  HOYO  无中", "无中生有", "HOYO-MiX"))
        assertFalse(libraryListMatches("定玄", "无中生有", "HOYO-MiX"))
        assertTrue(libraryListMatches("", "定玄"))
    }
    @Test fun closeSearchClearsQueryButLeavesTheBarRevealed() {
        val search = LibraryListSearchState(LibraryCategory.Songs)
        search.open()
        search.query = "定玄"
        search.close()
        assertEquals("", search.query)
        assertFalse(search.active)
        assertTrue(search.revealed)
        assertEquals(1f, search.fraction, 0f)
    }
    @Test fun searchScrollResetIsConsumedOnlyForNewCriteria() {
        val search = LibraryListSearchState(LibraryCategory.Songs)
        assertFalse(search.consumeScrollReset())
        search.open()
        assertTrue(search.consumeScrollReset())
        assertFalse(search.consumeScrollReset())
        search.query = "HOYO"
        assertTrue(search.consumeScrollReset())
        assertFalse(search.consumeScrollReset())
        search.close()
        search.open()
        assertTrue(search.consumeScrollReset())
    }
}
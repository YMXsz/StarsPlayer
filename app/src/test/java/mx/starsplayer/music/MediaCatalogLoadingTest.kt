package mx.starsplayer.music

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaCatalogLoadingTest {
    @Test fun showsWhileWaitingForTheFirstCatalog() {
        assertTrue(showMediaCatalogLoading(hasPermission = true, catalogReady = false, hasVisibleCatalog = false))
    }

    @Test fun doesNotCoverContentWhileReindexing() {
        assertFalse(showMediaCatalogLoading(hasPermission = true, catalogReady = false, hasVisibleCatalog = true))
    }

    @Test fun leavesEmptyAndPermissionStatesToTheirPages() {
        assertFalse(showMediaCatalogLoading(hasPermission = true, catalogReady = true, hasVisibleCatalog = false))
        assertFalse(showMediaCatalogLoading(hasPermission = false, catalogReady = false, hasVisibleCatalog = false))
    }

    @Test fun waitsForTheFirstRealHomeFeed() {
        assertTrue(showPageContentLoading(false, true, true, "home", false, true, true))
        assertFalse(showPageContentLoading(false, true, true, "home", true, false, false))
    }

    @Test fun browseWaitsForBothFeedAndDiscovery() {
        assertTrue(showPageContentLoading(false, true, true, "browse", true, false, true))
        assertTrue(showPageContentLoading(false, true, true, "browse", true, true, false))
        assertFalse(showPageContentLoading(false, true, true, "browse", false, true, true))
    }

    @Test fun noAdditionalCoverOnOtherRoutesEmptyLibraryOrDeniedPermission() {
        for (route in listOf("home", "browse", "library", "search", "album:1")) {
            assertFalse(showPageContentLoading(false, true, false, route, false, false, false))
            assertFalse(showPageContentLoading(false, false, true, route, false, false, false))
        }
        for (route in listOf("library", "search", "album:1")) {
            assertFalse(showPageContentLoading(false, true, true, route, false, false, false))
            assertTrue(showPageContentLoading(true, true, false, route, false, false, false))
        }
    }

    @Test fun waitsForPreparedSearchLandingOnlyWhenSongsExist() {
        assertTrue(showPageContentLoading(false, true, true, "search", true, true, true, searchLandingReady = false))
        assertFalse(showPageContentLoading(false, true, true, "search", true, true, true, searchLandingReady = true))
        assertFalse(showPageContentLoading(false, true, false, "search", true, true, true, searchLandingReady = false))
        assertFalse(showPageContentLoading(false, true, true, "library", true, true, true, searchLandingReady = false))
    }
}
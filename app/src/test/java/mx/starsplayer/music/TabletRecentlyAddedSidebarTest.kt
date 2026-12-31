package mx.starsplayer.music

import org.junit.Assert.*
import org.junit.Test

class TabletRecentlyAddedSidebarTest {
    private val oldOrder = listOf(LibraryCategory.Artists, LibraryCategory.Songs, LibraryCategory.Albums)
    @Test fun recentAppearsBeforeArtistsWithoutChangingExistingMobileCategories() {
        val recent = LibraryCategory.RecentlyAdded
        assertTrue(recent.tabletSidebarOnly)
        assertFalse(recent in LibraryCategory.mobileEntries)
        assertFalse(recent in readLibraryEntryOrder(recent.route))
        assertFalse(recent in visibleLibraryCategories(emptySet()))
        assertEquals(recent, tabletSidebarDefaultOrder(oldOrder).first())
        assertTrue(recent.route in tabletSidebarDefaultVisible(oldOrder))
    }

    @Test fun migrationPreservesOrderAndVisibilityAndLaterHidingPersists() {
        val recent = LibraryCategory.RecentlyAdded
        val stored = oldOrder.joinToString("|") { it.route }
        assertEquals(listOf(recent) + oldOrder, tabletSidebarStoredOrder(stored, oldOrder).take(4))
        val storedModern = listOf(oldOrder[0], recent, oldOrder[1]).joinToString("|") { it.route }
        assertEquals(listOf(oldOrder[0], recent, oldOrder[1]), tabletSidebarStoredOrder(storedModern, oldOrder).take(3))
        val visible = setOf(LibraryCategory.Artists.route)
        assertEquals(visible + recent.route, tabletSidebarStoredVisible(visible, oldOrder, false))
        assertEquals(visible, tabletSidebarStoredVisible(visible, oldOrder, true))
    }
}

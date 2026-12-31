package mx.starsplayer.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryCategoryTest {
    @Test fun categoriesHaveDistinctRoutesAndOnlyTheOriginalFourAreVisibleByDefault() {
        val emptyLibrary = HubCatalog(emptyList())
        assertEquals(10, LibraryCategory.byRoute.size)
        assertEquals(9, LibraryCategory.mobileEntries.size)
        assertEquals(listOf(LibraryCategory.Playlists, LibraryCategory.Artists, LibraryCategory.Albums, LibraryCategory.Songs),
            LibraryCategory.entries.filter(LibraryCategory::defaultVisible))
        LibraryCategory.entries.forEach {
            assertEquals(it, LibraryCategory.byRoute[it.route])
            assertTrue(it.isEmpty(emptyLibrary))
        }
    }

    @Test fun entryOrderTogglesAndNormalizesMissingAndRepeatedRoutes() {
        val input = "librarySongs,librarySongs,unsupported,libraryArtists"
        val order = readLibraryEntryOrder(input)
        assertEquals(listOf(LibraryCategory.Songs, LibraryCategory.Artists), order.take(2))
        assertEquals(LibraryCategory.mobileEntries.toSet(), order.toSet())
        val draft = LibraryEntryDraft(order, emptySet())
        assertEquals(draft, draft.move(LibraryCategory.Songs, -1))
        val changed = draft.move(LibraryCategory.Songs, 1).toggle(LibraryCategory.Songs)
        assertEquals(LibraryCategory.Artists, changed.order.first())
        assertTrue(LibraryCategory.Songs.route in changed.hidden)
    }

    @Test fun onlySavedTracksSupplyTheSongsArtistsAndAlbumsInTheLibraryCatalog() {
        val saved = DeviceSong(1L, "Saved song", listOf("Saved artist"), 0L, 3L, "Saved album")
        val library = HubCatalog(listOf(saved))
        assertFalse(LibraryCategory.Songs.isEmpty(library))
        assertFalse(LibraryCategory.Artists.isEmpty(library))
        assertFalse(LibraryCategory.Albums.isEmpty(library))
        assertTrue(LibraryCategory.Playlists.isEmpty(library))
        assertEquals(HubShelf.Artists, LibraryCategory.Artists.collection)
        assertEquals(HubShelf.Albums, LibraryCategory.Albums.collection)
    }
}
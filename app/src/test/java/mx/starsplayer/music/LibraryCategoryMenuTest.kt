package mx.starsplayer.music

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryCategoryMenuTest {
    @Test fun menuRowsAndDefaultsFollowEachReference() {
        with(libraryMenuSpec(LibraryCategory.Recommendations)) {
            assertEquals(listOf(LibrarySort.Title, LibrarySort.Added, LibrarySort.LastPlayed,
                LibrarySort.Updated, LibrarySort.PlaylistType), sortOptions)
            assertEquals(LibrarySort.PlaylistType, defaultSort)
            assertTrue(usePlainAll)
            assertTrue(hasLayout)
            assertFalse(defaultGrid)
        }
        with(libraryMenuSpec(LibraryCategory.MusicVideos)) {
            assertEquals(listOf(LibrarySort.Title, LibrarySort.Added, LibrarySort.Artist), sortOptions)
            assertEquals(LibrarySort.Title, defaultSort)
            assertTrue(defaultGrid)
            assertFalse(usePlainAll)
        }
        with(libraryMenuSpec(LibraryCategory.Compilations)) {
            assertEquals(listOf(LibrarySort.Title, LibrarySort.Added, LibrarySort.Artist, LibrarySort.Year), sortOptions)
            assertEquals(LibrarySort.Title, defaultSort)
            assertTrue(defaultGrid)
            assertTrue(hasLayout)
        }
        assertEquals(listOf(LibraryFilter.All, LibraryFilter.Favorites), LibraryFilter.entries)
        assertEquals(LibrarySortOrder(LibrarySort.PlaylistType),
            LibrarySortOrder(LibrarySort.PlaylistType).select(LibrarySort.PlaylistType))
    }

    @Test fun compilationFavoritesAndSortingOperateOnMatchingAlbumsOnly() {
        val a = DeviceSong(1, "Track", listOf("Z"), 0, 1, "Z pack", year = 2012, isCompilation = true)
        val b = DeviceSong(2, "Track", listOf("A"), 0, 2, "A pack", albumArtist = "Various Artists", year = 2022)
        val c = DeviceSong(3, "Track", listOf("Other"), 0, 3, "Ordinary album", year = 2024)
        val catalog = HubCatalog(listOf(a, b, c))
        fun titles(filter: LibraryFilter, order: LibrarySortOrder) =
            libraryCompilationAlbums(catalog, setOf(1L, 3L), filter, order, mapOf(1L to 0, 2L to 1), Locale.US).map { it.title }
        assertEquals(listOf("A pack", "Z pack"), titles(LibraryFilter.All, LibrarySortOrder(LibrarySort.Title)))
        assertEquals(listOf("Z pack", "A pack"), titles(LibraryFilter.All, LibrarySortOrder(LibrarySort.Title, true)))
        assertEquals(listOf("Z pack", "A pack"), titles(LibraryFilter.All, LibrarySortOrder(LibrarySort.Added)))
        assertEquals(listOf("A pack", "Z pack"), titles(LibraryFilter.All, LibrarySortOrder(LibrarySort.Year)))
        assertEquals(listOf("Z pack"), titles(LibraryFilter.Favorites, LibrarySortOrder(LibrarySort.Title)))
    }

    @Test fun genreAndComposerUseTheSharedMusicEmptyGlyph() {
        assertEquals(LibraryCategory.Songs, LibraryCategory.Genres.emptyStateGlyph)
        assertEquals(LibraryCategory.Genres.emptyStateGlyph, LibraryCategory.Composers.emptyStateGlyph)
        assertEquals(LibraryCategory.Compilations, LibraryCategory.Compilations.emptyStateGlyph)
    }

    @Test fun artistToolbarHasAFilterButDoesNotRequireSortRows() {
        val category = LibraryCategory.Artists
        assertTrue(category.hasToolbarActions)
        val spec = libraryMenuSpec(category)
        assertTrue(spec.sortOptions.isEmpty())
        assertFalse(spec.hasLayout)
        val toolbar = resolveToolbarScene("library", false, false, category.hasToolbarActions,
            spec.sortOptions.isNotEmpty(), false)
        assertEquals(StarsToolbarAction.Filter, toolbar.actions.leading)
        assertEquals(null, toolbar.actions.trailing)
    }
}

package mx.starsplayer.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryEmptyPresentationTest {
    @Test fun regularLibraryCategoriesUseTheSameEmptyGlyphAsSongs() {
        val categoryGlyphs = setOf(LibraryCategory.Playlists, LibraryCategory.Artists)
        LibraryCategory.entries.filterNot { it.hasReferenceEmptyPage || it in categoryGlyphs }.forEach { category ->
            assertEquals(LibraryCategory.Songs, category.emptyStateGlyph)
        }
    }

    @Test fun playlistAndArtistEmptyPagesUseTheirOwnCategoryArtwork() {
        assertEquals(LibraryCategory.Playlists, LibraryCategory.Playlists.emptyStateGlyph)
        assertEquals(LibraryCategory.Artists, LibraryCategory.Artists.emptyStateGlyph)
    }

    @Test fun artistEmptyPageUsesItsOwnCopyRatherThanTheGenericMusicHint() {
        assertEquals(R.string.library_empty_artists, LibraryCategory.Artists.emptyStateDescription)
        assertEquals(R.string.library_empty_music, LibraryCategory.Songs.emptyStateDescription)
    }

    @Test fun playlistPlusIsIndependentOfTheUnchangedRootToolbarAndOtherLists() {
        val playlist = resolveToolbarScene("library", false, false, false, false, false, playlistPage = true)
        val root = resolveToolbarScene("library", true, false, false, false, false)
        assertEquals(StarsToolbarAction.CreatePlaylist, playlist.actions.leading)
        assertEquals(StarsToolbarAction.Filter, playlist.actions.trailing)
        assertFalse(playlist.followsTitle)
        assertEquals(StarsToolbarAction.AddPlaylist, root.actions.leading)
        assertEquals(StarsToolbarAction.EntrySettings, root.actions.trailing)
        assertEquals(0, resolveToolbarScene("browse", false, false, false, false, false).actions.count)
    }

    @Test fun onlyUnimplementedLibraryDestinationsAreUnavailable() {
        assertEquals(setOf(LibraryCategory.MusicVideos),
            LibraryCategory.entries.filterNot { it.available }.toSet())
    }

    @Test fun referencePagesKeepTheirOwnGlyphsAndEnableBothHeaderControls() {
        val recommended = LibraryCategory.Recommendations
        val videos = LibraryCategory.MusicVideos
        for (category in listOf(recommended, videos)) {
            assertTrue(category.hasReferenceEmptyPage)
            assertTrue(category.hasToolbarActions)
            assertEquals(category, category.emptyStateGlyph)
        }
        assertFalse(LibraryCategory.Playlists.hasToolbarActions)
        val individual = resolveToolbarScene("library", false, false, true, true, false, separateActions = true).actions
        val joined = resolveToolbarScene("library", false, false, true, true, false).actions
        assertEquals(StarsToolbarAction.Filter, individual.leading)
        assertEquals(StarsToolbarAction.More, individual.trailing)
        assertEquals(1f, StarsToolbarMotion.separation(individual, joined, 0f))
        assertTrue(StarsToolbarMotion.separation(individual, joined, .5f) in .01f..0.99f)
        assertEquals(0f, StarsToolbarMotion.separation(individual, joined, 1f))
    }
}

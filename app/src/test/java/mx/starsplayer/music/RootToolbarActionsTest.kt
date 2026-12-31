package mx.starsplayer.music

import org.junit.Assert.assertEquals
import org.junit.Test

class RootToolbarActionsTest {
    @Test fun namedPlaylistsSurviveStorageWithoutLosingOrderOrSpecialCharacters() {
        val names = listOf("清宵 | A+B", "夜晚，月亮", "% / #")
        assertEquals(names, decodeLocalPlaylists(encodeLocalPlaylists(names)))
        assertEquals(emptyList<String>(), decodeLocalPlaylists(null))
        assertEquals("清宵", localPlaylistName("  清宵  "))
    }

    @Test fun hidingAnEntryDoesNotChangeCanonicalOrderAndCanBeUndone() {
        val artists = LibraryCategory.Artists
        val hidden = setOf(artists.route)
        assertEquals(LibraryCategory.mobileEntries.filterNot { it == artists }, visibleLibraryCategories(hidden))
        assertEquals(LibraryCategory.mobileEntries, visibleLibraryCategories(hidden - artists.route))
    }
}

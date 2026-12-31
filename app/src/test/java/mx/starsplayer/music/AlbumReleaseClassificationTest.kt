package mx.starsplayer.music

import java.util.Locale
import org.junit.Assert.*
import org.junit.Test

class AlbumReleaseClassificationTest {
    @Test fun onlyExplicitTitleSuffixDeterminesSingleOrEp() {
        for (title in listOf("Song - Single", "Song – single  ", "Song (Single)", "歌曲-单曲", "歌曲（单曲）")) {
            assertEquals(title, AlbumReleaseType.Single, albumReleaseType(title))
        }
        for (title in listOf("Song - EP", "Song—ep", "Song [EP]", "歌曲（EP）")) {
            assertEquals(title, AlbumReleaseType.EP, albumReleaseType(title))
        }
        for (title in listOf("STEP", "Single Life", "The EP Sessions", "Original Game Soundtrack", "普通专辑")) {
            assertEquals(title, AlbumReleaseType.Album, albumReleaseType(title))
        }
    }

    @Test fun compilationUsesExplicitTagsOrAlbumArtistNotTrackArtistOrCount() {
        val song = DeviceSong(1, "Title", listOf("Various Artists"), 0, 1, "An Album")
        assertFalse(HubCatalog(listOf(song)).albums.single().isCompilationRelease())
        assertTrue(HubCatalog(listOf(song.copy(albumArtist = "  VARIOUS ARTISTS  "))).albums.single().isCompilationRelease())
        assertTrue(HubCatalog(listOf(song.copy(albumArtist = "群星"))).albums.single().isCompilationRelease())
        assertTrue(HubCatalog(listOf(song.copy(albumArtist = "Artist", isCompilation = true))).albums.single().isCompilationRelease())
        assertFalse(HubCatalog(listOf(song.copy(artists = listOf("A", "B"), albumArtist = "Artist"))).albums.single().isCompilationRelease())
    }

    @Test fun jointlyCreditedArtistSeesOwnEpRatherThanGuestAppearance() {
        val own = DeviceSong(1, "Song", listOf("Artist", "Other"), 0, 1, "Release - EP",
            albumArtist = "Artist & Other")
        val guest = own.copy(id = 2, albumId = 2, album = "Another - Single", albumArtist = "Other")
        val catalog = HubCatalog(listOf(own, guest))
        val sections = artistReleaseSections(catalog.albums, "Artist").toMap()
        assertEquals(listOf("Release - EP"), sections[R.string.artist_singles_ep]?.map(HubGroup::title))
        assertEquals(listOf("Another - Single"), sections[R.string.artist_appears_on]?.map(HubGroup::title))
    }

    @Test fun librarySubsetRetainsClassificationFromCompleteMediaAlbum() {
        val a = DeviceSong(1, "One", listOf("Artist"), 0, 1, "Album")
        val b = a.copy(id = 2, title = "Two", isCompilation = true)
        val saved = HubCatalog(listOf(a))
        val full = HubCatalog(listOf(a, b))
        val result = libraryCompilationAlbums(saved, emptySet(), LibraryFilter.All,
            LibrarySortOrder(LibrarySort.Title), emptyMap(), Locale.US, full)
        assertEquals(listOf(a), result.single().tracks)
    }
}
package mx.starsplayer.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicMetadataTest {
    private val labels = MissingMusicLabels("未知歌曲", "未知艺人", "未知专辑")
    private fun track(id: Long = 1, title: String = "曲名", artists: List<String> = listOf("歌曲艺人"),
        album: String = "专辑名", albumArtist: String = "") =
        DeviceSong(id, title, artists, 1000L, 20L, album, albumArtist = albumArtist).withDisplayMetadata(labels)

    @Test fun absentSongTitleRetainsPresentTrackArtist() {
        val song = track(title = "  ")
        assertEquals("未知歌曲", song.title)
        assertEquals("歌曲艺人", song.artist)
        assertEquals(listOf("歌曲艺人"), song.artists)
        assertEquals("曲名", track(artists = listOf("", "<unknown>")).title)
        assertEquals("未知艺人", track(artists = listOf("", "<unknown>")).artist)
    }

    @Test fun blankAlbumTitleSuppressesEvenAPresentAlbumArtist() {
        val a = track(album = " ", albumArtist = "现有专辑艺人")
        val b = track(id = 2, album = "", albumArtist = "另一个艺人")
        val catalog = HubCatalog(listOf(a, b))
        assertTrue(a.albumTitleMissing)
        assertEquals("未知专辑", a.album)
        assertEquals("歌曲艺人", a.artist)
        assertEquals(0L, a.albumId)
        assertEquals(0L, b.albumId)
        assertTrue(catalog.albums.isEmpty())
        assertEquals(listOf(1L, 2L), listOf(a.id, b.id))
        assertEquals(a.artist, b.artist)
    }

    @Test fun invalidArtistTokensDoNotCreateDisplayedOrIndexedArtists() {
        val names = listOf("\u9ec4\u9f84", "\u9ec4\u9704\u4e91", "\uFFFD\uFFFD", "\uFFFD\uFFFD\uFFFD", " \u9ec4\u9f84 ")
        val expected = names.take(2)
        assertEquals(expected, track(artists = names).artists)
        assertEquals(expected, indexedSongArtists(names, "Song"))
        assertEquals(emptyList<String>(), titleGuestArtists("Song (feat. \uFFFD\uFFFD)"))
        assertNull(knownArtistMetadata("\uFFFD"))
        assertEquals("?", knownArtistMetadata("?"))
    }

    @Test fun folderFallbackDetectionMatchesParentOnly() {
        assertTrue(isPossibleFolderAlbum("Folder", "/Music/Folder/file.flac"))
        assertTrue(isPossibleFolderAlbum("folder", "C:\\Music\\Folder\\file.flac"))
        assertFalse(isPossibleFolderAlbum("Music", "/Music/Folder/file.flac"))
        assertFalse(isPossibleFolderAlbum("Folder", "file.flac"))
        assertFalse(isPossibleFolderAlbum("Folder", null))
    }

    @Test fun titledAlbumUsesAlbumThenTrackThenUnknownArtist() {
        assertEquals("专辑艺人", albumDisplayArtist(listOf(track(albumArtist = " 专辑艺人 "))))
        assertEquals("歌曲艺人", albumDisplayArtist(listOf(track(albumArtist = "<unknown>"))))
        assertEquals("未知艺人", albumDisplayArtist(listOf(track(artists = emptyList()))))
        assertEquals("歌曲艺人", albumDisplayArtist(listOf(track(title = "", artists = listOf("歌曲艺人")))))
    }

    @Test fun aNonEmptyTitleMatchingAnyPlaceholderDoesNotSuppressTheArtist() {
        for (title in listOf("未知歌曲", "Unknown Song", "<UNKNOWN>")) {
            val song = track(title = title)
            assertEquals(title, song.title)
            assertEquals("歌曲艺人", song.artist)
            assertEquals("歌曲艺人", albumDisplayArtist(listOf(song)))
        }
        for (title in listOf("未知专辑", "Unknown Album", "<UNKNOWN>")) {
            val song = track(album = title, albumArtist = "真实专辑艺人")
            assertFalse(song.albumTitleMissing)
            val album = HubCatalog(listOf(song)).albums.single()
            assertEquals(title, album.title)
            assertEquals("真实专辑艺人", album.subtitle)
        }
    }

    @Test fun optionalMissingTextAndAmbiguousFilenameAreDistinguished() {
        assertNull(knownMusicMetadata("  <unknown> "))
        assertNull(knownMusicMetadata(null))
        assertEquals("℗ 2026", knownMusicMetadata(" ℗ 2026 "))
        assertTrue(isPossibleFilenameTitle("Fallback", "Fallback.m4a"))
        assertFalse(isPossibleFilenameTitle("Tagged Title", "Different.mp3"))
    }
}

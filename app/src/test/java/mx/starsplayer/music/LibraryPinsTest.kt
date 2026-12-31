package mx.starsplayer.music

import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryPinsTest {
    @Test fun libraryPinMenuAndEditorHaveDistinctToolbarActions() {
        val without = resolveToolbarScene("library", true, false, false, false, false).actions
        val withPins = resolveToolbarScene("library", true, false, false, false, false, hasPinnedItems = true).actions
        val editing = resolveToolbarScene("library", true, true, false, false, false, hasPinnedItems = true).actions
        assertEquals(StarsToolbarAction.EntrySettings, without.trailing)
        assertEquals(StarsToolbarAction.More, withPins.trailing)
        assertEquals(StarsToolbarAction.AddPlaylist, withPins.leading)
        assertEquals(StarsToolbarAction.Done, editing.trailing)
    }

    @Test fun pinReorderingClampsAndRemainsStableForSingleItem() {
        assertEquals(listOf("a"), moveLibraryPinnedItem(listOf("a"), "a", 8))
        assertEquals(listOf("b", "c", "a"), moveLibraryPinnedItem(listOf("a", "b", "c"), "a", 2))
        assertEquals(listOf("c", "a", "b"), moveLibraryPinnedItem(listOf("a", "b", "c"), "c", -1))
    }

    @Test fun locatePinnedSongAccountsForSectionHeadersAndLeadingRows() {
        val songs = (1L..3L).map { DeviceSong(it, "Song $it", emptyList(), 30_000, it, "Album") }
        val sections = listOf(SongSection("A", songs.take(2)), SongSection("B", songs.takeLast(1)))
        assertEquals(6, libraryPinnedSongIndex(sections, 3L, 2, true))
        assertEquals(4, libraryPinnedSongIndex(sections, 3L, 2, false))
        assertEquals(null, libraryPinnedSongIndex(sections, 99L, 2, true))
    }

    @Test fun songTapChoiceUsesAnIndependentPersistentKey() {
        assertEquals("library_pin_tap_play:1", libraryPinTapActionKey(1))
        assertEquals("library_pin_tap_play:2", libraryPinTapActionKey(2))
    }

    @Test fun albumTapActionDefaultsToGoAndRetainsIndependentThreeChoices() {
        assertEquals(PinnedAlbumTapAction.Go, pinnedAlbumTapAction(null))
        assertEquals(PinnedAlbumTapAction.Go, pinnedAlbumTapAction("unknown"))
        assertEquals(PinnedAlbumTapAction.Play, pinnedAlbumTapAction("Play"))
        assertEquals(PinnedAlbumTapAction.Shuffle, pinnedAlbumTapAction("Shuffle"))
        assertEquals("library_pin_album_tap:album:one", pinnedAlbumTapActionKey("album:one"))
    }

    @Test fun portraitThreeAndLandscapeSixColumns() {
        assertEquals(3, libraryPinColumns(false))
        assertEquals(6, libraryPinColumns(true))
    }

    @Test fun maintainsPinOrderAcrossTypesAndIgnoresStaleItems() {
        assertEquals(listOf("song", "album", "artist"), mergeLibraryPinOrder(
            listOf("song", "missing", "album"), listOf("album", "artist", "song")))
    }
}
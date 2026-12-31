package mx.starsplayer.music

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class SongPlaylistPickerTest {
    private val parent = LocalPlaylistEntry("Folder", null, folderId = "f")
    private val child = LocalPlaylistEntry("Subfolder", "f", folderId = "s")
    private val rootMix = LocalPlaylistEntry("Root Mix", null)
    private val nestedMix = LocalPlaylistEntry("Nested Mix", "s")
    private val folderMix = LocalPlaylistEntry("Folder Mix", "f")
    private val entries = listOf(parent, child, rootMix, nestedMix, folderMix)
    private val order = LibrarySortOrder(LibrarySort.PlaylistType)

    @Test fun blankQueryShowsDirectChildrenOnly() {
        assertEquals(listOf(parent, rootMix), songPlaylistPickerEntries(entries, null, "", order, Locale.US))
        assertEquals(listOf(child, folderMix), songPlaylistPickerEntries(entries, "f", " ", order, Locale.US))
    }

    @Test fun searchFindsDescendantsAndRetainsActualParent() {
        assertEquals(listOf(folderMix, nestedMix, rootMix), songPlaylistPickerEntries(entries, null, "mix", order, Locale.US))
        assertEquals(listOf(folderMix, nestedMix), songPlaylistPickerEntries(entries, "f", "mix", order, Locale.US))
    }

    @Test fun folderCannotBecomeAPlaylistDestination() {
        assertEquals(emptySet<String>(), toggleSongPlaylistSelection(emptySet(), parent))
        val selected = toggleSongPlaylistSelection(emptySet(), rootMix)
        assertEquals(setOf("Root Mix", "Nested Mix"), toggleSongPlaylistSelection(selected, nestedMix))
        assertEquals(emptySet<String>(), toggleSongPlaylistSelection(selected, rootMix))
    }
}


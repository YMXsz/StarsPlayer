package mx.starsplayer.music

import org.junit.Assert.assertEquals
import org.junit.Test

class TabletSidebarPlaylistEntriesTest {
    @Test fun rootRowsUseOnlyRealPlaylistsAndFoldersAndDoNotFlattenChildren() {
        val favorite = LocalPlaylistEntry("Favorites", null, systemFavorite = true)
        val folder = LocalPlaylistEntry("Folder", null, folderId = "folder-id")
        val playlist = LocalPlaylistEntry("Playlist", null)
        val child = LocalPlaylistEntry("Child", "folder-id")
        assertEquals(listOf(favorite, folder, playlist),
            tabletSidebarPlaylistEntries(listOf(favorite, folder, child, playlist)))
        assertEquals(listOf(folder, playlist), tabletSidebarPlaylistEntries(listOf(folder, child, playlist)))
        assertEquals(emptyList<LocalPlaylistEntry>(), tabletSidebarPlaylistEntries(emptyList()))
    }
}
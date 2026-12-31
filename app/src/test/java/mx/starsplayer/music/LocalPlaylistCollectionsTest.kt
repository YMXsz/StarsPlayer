package mx.starsplayer.music

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class LocalPlaylistCollectionsTest {
    private val rows = listOf(
        LocalPlaylistEntry("Z", null, added = 10, updated = 33, lastPlayed = 1, favorite = true),
        LocalPlaylistEntry("A", null, added = 20, updated = 10, lastPlayed = 4),
        LocalPlaylistEntry("Folder", null, folderId = "f", added = 21),
        LocalPlaylistEntry("Nested", "f", added = 22, favorite = true),
    )
    private fun names(
        parent: String? = null, mode: LibraryFilter = LibraryFilter.All, sort: LibrarySort = LibrarySort.PlaylistType,
    ) = localPlaylistEntriesIn(rows, parent, mode, LibrarySortOrder(sort), Locale.CHINA).map(LocalPlaylistEntry::name)

    @Test fun separatesFoldersAndSupportsBrowseAndEverySortKey() {
        assertEquals(listOf("Folder", "A", "Z"), names())
        assertEquals(listOf("Nested"), names("f"))
        assertEquals(listOf("A", "Folder", "Z"), names(sort = LibrarySort.Title))
        assertEquals(listOf("Folder", "A", "Z"), names(sort = LibrarySort.Added))
        assertEquals(listOf("Z", "Folder", "A"), names(sort = LibrarySort.Updated))
        assertEquals(listOf("A", "Z", "Folder"), names(sort = LibrarySort.LastPlayed))
    }

    @Test fun countsDirectPlaylistsWithoutCountingSubfoldersOrRootPlaylists() {
        val nested = rows + listOf(
            LocalPlaylistEntry("Subfolder", "f", folderId = "child"),
            LocalPlaylistEntry("Child playlist", "child"),
            LocalPlaylistEntry("Another playlist", "f"),
            LocalPlaylistEntry("Empty folder", null, folderId = "empty"),
        )
        assertEquals(mapOf("f" to 2, "child" to 1), playlistFolderPlaylistCounts(nested))
    }

    @Test fun onlyPlaylistLeavesUseCoverOriginRoutes() {
        val leaf = localPlaylistRoute("mix / 01")
        val instance = albumCardRoute(leaf, "instance")
        assertEquals(leaf, albumContentRoute(instance))
        assertEquals("mix / 01", playlistNameForRoute(instance))
        assertEquals(false, isAlbumRoute(instance))
        val folder = playlistFolderRoute("child")
        assertEquals(folder, albumCardRoute(folder, "instance"))
        assertEquals(null, playlistNameForRoute(folder))
    }

    @Test fun favoritesShowMatchingEntriesAndTheirParentFolders() {
        assertEquals(listOf("Folder", "Z"), names(mode = LibraryFilter.Favorites))
        assertEquals(listOf("Nested"), names("f", mode = LibraryFilter.Favorites))
    }

    @Test fun folderMoveExcludesItsOwnBranchCurrentParentAndNamingConflicts() {
        val parent = LocalPlaylistFolder("parent", "Parent", null, 0)
        val folder = LocalPlaylistFolder("source", "Mix", parent.id, 1)
        val child = LocalPlaylistFolder("child", "Child", folder.id, 2)
        val grandchild = LocalPlaylistFolder("grand", "Grandchild", child.id, 3)
        val other = LocalPlaylistFolder("other", "Other", null, 4)
        val conflict = LocalPlaylistFolder("conflict", "MIX", other.id, 5)
        val available = LocalPlaylistFolder("ok", "Available", null, 6)
        assertEquals(listOf(null, conflict.id, available.id),
            playlistFolderDestinations(folder, listOf(parent, folder, child, grandchild, other, conflict, available)))
    }

    @Test fun removingFolderIncludesAllDescendantsButNotItsSiblingsOrParent() {
        val parent = LocalPlaylistFolder("parent", "Parent", null, 0)
        val folder = LocalPlaylistFolder("source", "Mix", parent.id, 1)
        val child = LocalPlaylistFolder("child", "Child", folder.id, 2)
        val grandchild = LocalPlaylistFolder("grand", "Grandchild", child.id, 3)
        val sibling = LocalPlaylistFolder("sibling", "Sibling", parent.id, 4)
        assertEquals(setOf(folder.id, child.id, grandchild.id),
            playlistFolderSubtree(folder.id, listOf(parent, folder, child, grandchild, sibling)))
    }

    @Test fun dateSortHintsMatchTheActualDirection() {
        assertEquals(listOf(LibraryFilter.All, LibraryFilter.Favorites), LibraryFilter.entries)
        for (key in listOf(LibrarySort.Added, LibrarySort.Updated)) {
            val newestFirst = LibrarySortOrder(key)
            val newestLast = newestFirst.select(key)
            fun sorted(order: LibrarySortOrder) =
                localPlaylistEntriesIn(rows, null, LibraryFilter.All, order, Locale.CHINA)
            assertEquals(R.string.library_menu_sort_newest_first, newestFirst.directionLabelRes())
            assertEquals(R.string.library_menu_sort_newest_last, newestLast.directionLabelRes())
            assertEquals(sorted(newestFirst).asReversed(), sorted(newestLast))
        }
        assertEquals(R.string.library_menu_sort_oldest, LibrarySortOrder(LibrarySort.Year, true).directionLabelRes())
    }
}

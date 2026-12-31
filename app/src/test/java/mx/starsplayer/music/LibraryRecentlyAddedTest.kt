package mx.starsplayer.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryRecentlyAddedTest {
    private fun song(id: Long, album: Long = id, addedSeconds: Long = 0) =
        DeviceSong(id, "Track $id", listOf("Artist"), 1000L, album, "Album $album", dateAdded = addedSeconds)

    @Test fun mixesAlbumsAndPlaylistsByActualAdditionTimeAndLeavesFoldersOut() {
        val songs = listOf(song(1, 10, 40), song(2, 20, 30), song(3, 10, 20))
        val playlists = listOf(
            LocalPlaylistEntry("New list", null, added = 90_000),
            LocalPlaylistEntry("Nested list", "folder", added = 60_000),
            LocalPlaylistEntry("Folder", null, folderId = "folder", added = 100_000),
            LocalPlaylistEntry("Old list", null, added = 10_000, updated = 100_000),
        )
        val catalog = HubCatalog(songs)
        val recent = recentLibraryItems(songs, catalog, catalog, playlists,
            mapOf(1L to 80_000L, 2L to 50_000L, 3L to 20_000L))
        assertEquals(listOf("New list", "Album 10", "Nested list", "Album 20", "Old list"), recent.map { it.title })
        assertEquals(listOf(90_000L, 80_000L, 60_000L, 50_000L, 10_000L), recent.map { it.addedAt })
        assertEquals(songs[0].hubAlbumRoute(), recent[1].route)
        assertEquals(localPlaylistRoute("Nested list"), recent[2].route)
    }

    @Test fun legacyFileDatesCannotReversePersistedSavedOrder() {
        val songs = listOf(song(1, addedSeconds = 100), song(2, addedSeconds = 400), song(3, addedSeconds = 50))
        val c = HubCatalog(songs)
        val recent = recentLibraryItems(songs, c, c, listOf(LocalPlaylistEntry("New", null, added = 110_000)))
        assertEquals(listOf("New", "Album 1", "Album 2", "Album 3"), recent.map { it.title })
        assertEquals(listOf(110_000L, 100_000L, 100_000L, 50_000L), recent.map { it.addedAt })
    }

    @Test fun oneHundredIsACombinedLimitNotOneHundredPerType() {
        val songs = (250L downTo 1L).map { song(it, addedSeconds = it) }
        val playlists = (1..80).map { LocalPlaylistEntry("List $it", null, added = 100_000L + it * 3000L) }
        val c = HubCatalog(songs)
        val recent = recentLibraryItems(songs, c, c, playlists)
        assertEquals(100, recent.size)
        assertTrue(recent.any { it is LibraryRecentItem.Album })
        assertTrue(recent.any { it is LibraryRecentItem.Playlist })
        assertTrue(recent.zipWithNext().all { (a, b) -> a.addedAt >= b.addedAt })
        assertEquals(100, recent.map { it.route }.distinct().size)
        assertEquals(100, recentLibraryAlbums(songs, c).size)
    }

    @Test fun timestampPersistencePreservesExistingMembershipTimesAndClearsRemovedIds() {
        val before = SavedSongs.decode("1,2")
        val added = before.addAll(listOf(3, 4, 1))
        val times = updatedLibraryAddedTimes(mapOf(1L to 700L, 2L to 800L), before, added, 900)
        assertEquals(mapOf(1L to 700L, 2L to 800L, 3L to 900L, 4L to 900L), times)
        val removed = added.remove(1)
        val next = updatedLibraryAddedTimes(times, added, removed, 1000)
        assertEquals(mapOf(2L to 800L, 3L to 900L, 4L to 900L), next)
        assertEquals(next, decodeLibraryAddedTimes(encodeLibraryAddedTimes(next)))
        assertEquals(emptyMap<Long, Long>(), updatedLibraryAddedTimes(next, removed, SavedSongs.decode(null), 1100))
    }
}


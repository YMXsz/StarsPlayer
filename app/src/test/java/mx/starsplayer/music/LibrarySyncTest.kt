package mx.starsplayer.music

import org.junit.Assert.*
import org.junit.Test

class LibrarySyncTest {
    private val manual = SavedSongs.decode("2,7")

    @Test fun newLibrariesLinkPlaylistsAndFavoritesButDoNotEnableMediaSync() {
        assertTrue(LibrarySongOptions().linkPlaylists)
        assertTrue(LibrarySongOptions().linkFavorites)
        assertFalse(LibrarySync().enabled)
    }

    @Test fun enablingImportsExistingSongsAndTracksTheSnapshot() {
        val enabled = LibrarySync().start(manual, listOf(1, 2, 3))
        assertEquals(listOf(3L, 1L, 2L, 7L), enabled.saved.newestFirst)
        assertEquals(setOf(1L, 2L, 3L), enabled.sync.seen)
    }

    @Test fun rescansAfterManualRemovalNeverAddKnownSongsBack() {
        val enabled = LibrarySync().start(manual, listOf(1, 2, 3))
        val removed = enabled.saved.remove(1).remove(2)
        val durable = enabled.sync.copy()
        val rescan = durable.scan(removed, listOf(2, 3, 4))
        assertEquals(listOf(4L, 3L, 7L), rescan.saved.newestFirst)
        assertEquals(rescan, rescan.sync.scan(rescan.saved, listOf(1, 2, 3, 4)))
    }

    @Test fun stoppingPreservesBothManualAndSyncedSongs() {
        val enabled = LibrarySync().start(manual, listOf(1, 2, 3))
        val stopped = enabled.sync.stop(enabled.saved)
        assertEquals(enabled.saved, stopped.saved)
        assertFalse(stopped.sync.enabled)
        assertEquals(stopped, stopped.sync.scan(stopped.saved, listOf(1, 5)))
        assertEquals(setOf(1L, 2L, 3L, 7L), stopped.sync.start(stopped.saved, listOf(1, 2, 3)).saved.ids)
    }

    @Test fun clearingDoesNotRestoreKnownMediaButContinuesImportingNewSongs() {
        val sync = LibrarySync().start(manual, listOf(1, 2, 3)).sync.afterLibraryClear(listOf(1, 2, 3, 4))
        val empty = SavedSongs.decode(null)
        assertTrue(sync.enabled)
        assertEquals(empty, sync.scan(empty, listOf(1, 2, 3, 4)).saved)
        assertEquals(setOf(5L), sync.scan(empty, listOf(1, 2, 3, 4, 5)).saved.ids)
        assertFalse(LibrarySync().afterLibraryClear(listOf(1, 2)).enabled)
    }

    @Test fun clearingLibraryRemovesPlaylistMetadataButKeepsUnrelatedSettings() {
        val playlist = "mix"
        val metadata = listOf("cover:", "playlist_created:", "playlist_played:", "playlist_updated:",
            "playlist_pinned:", "playlist_reduced:", "playlist_tracks:", "playlist_track_order:", "playlist_parent:")
        val records = mutableMapOf<String, Any>(
            "song_ids" to "1,2", "local_playlists" to "mix",
            "local_playlist_folders" to "folder", "local_playlist_favorites" to setOf("mix"),
            "library_sync_enabled" to true, "library_sync_seen" to setOf("1"),
            "library_sync_imported" to setOf("1"), "profile_display_name" to "Name",
            "library_link_playlist_songs" to false,
        )
        metadata.forEach { records[it + playlist] = "playlist data" }
        val type = android.content.SharedPreferences.Editor::class.java
        val editor = java.lang.reflect.Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { proxy, method, args ->
            when (method.name) {
                "remove" -> records.remove(args[0] as String)
                "putStringSet" -> records[args[0] as String] = args[1]
                else -> throw IllegalStateException(method.name)
            }
            proxy
        } as android.content.SharedPreferences.Editor
        editor.removeLibraryContents(listOf(playlist), LibrarySync(enabled = true, seen = setOf(1, 2)))
        assertEquals(mapOf("library_sync_enabled" to true, "library_sync_seen" to setOf("1", "2"),
            "profile_display_name" to "Name", "library_link_playlist_songs" to false), records)
    }

    @Test fun enablingBeforeFirstMediaScanStillImportsItsSnapshot() {
        val enabled = LibrarySync().start(manual, emptyList())
        assertTrue(enabled.sync.enabled)
        assertEquals(manual, enabled.saved)
        assertEquals(setOf(2L, 7L, 9L), enabled.sync.scan(enabled.saved, listOf(9)).saved.ids)
    }
}
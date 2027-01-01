package mx.starsplayer.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedSongsTest {
    private fun track(id: Long, albumId: Long = id, title: String = "Song $id", artist: String = "Artist") =
        DeviceSong(id, title, listOf(artist), 1000L, albumId, "Album")

    @Test fun albumClosesOnlyWhenItsLastSavedTrackIsRemoved() {
        val tracks = listOf(track(2, 8), track(7, 8))
        assertTrue(libraryAlbumLosesLastTrack(tracks, setOf(2, 11), setOf(11)))
        assertTrue(libraryAlbumLosesLastTrack(tracks, setOf(2, 7, 11), setOf(11)))
        assertEquals(false, libraryAlbumLosesLastTrack(tracks, setOf(2, 7), setOf(7)))
        assertEquals(false, libraryAlbumLosesLastTrack(tracks, setOf(11), emptySet()))
    }

    @Test fun addedSongsAreUniqueAndRetainTheirOrderAfterReload() {
        val library = SavedSongs.decode(null).add(2).add(7).add(2)
        assertEquals(listOf(7L, 2L), library.newestFirst)
        assertEquals(library, SavedSongs.decode(library.encode()))
        assertEquals(setOf(2L, 7L), library.ids)
    }

    @Test fun albumCheckmarkRequiresAllTracksAndBatchAddKeepsExistingOrder() {
        val album = listOf(track(4), track(2), track(4), track(8))
        val partial = SavedSongs.decode("2,9")
        assertEquals(false, partial.containsAlbum(album))
        assertEquals(false, partial.containsAlbum(emptyList()))
        val updated = partial.addAlbum(album)
        assertEquals(listOf(8L, 4L, 2L, 9L), updated.newestFirst)
        assertTrue(SavedSongs.decode(updated.encode()).containsAlbum(album))
        assertEquals(updated, updated.addAlbum(album))
    }

    @Test fun cancelCollectionAdditionClearsCheckmarkAndPreservesUnrelatedTracks() {
        val collection = listOf(track(1, 5), track(2, 5), track(2, 5))
        val saved = SavedSongs.decode("9,1").addAlbum(collection)
        assertTrue(saved.containsAlbum(collection))
        val removed = saved.removeAll(collection.map(DeviceSong::id).toSet())
        assertEquals(listOf(9L), removed.newestFirst)
        assertEquals(false, removed.containsAlbum(collection))
        assertTrue(libraryAlbumLosesLastTrack(collection, saved.ids, removed.ids))
        assertEquals(listOf(1L, 2L, 2L), collection.map(DeviceSong::id))
        assertTrue(SavedSongs.decode(removed.addAlbum(collection).encode()).containsAlbum(collection))
    }

    @Test fun showMoreIsOnlyAvailableForPartialLibraryAlbums() {
        val full = listOf(track(1), track(2), track(3))
        assertTrue(albumHasMoreTracks(true, listOf(track(1)), full))
        assertEquals(false, albumHasMoreTracks(true, full, full))
        assertEquals(false, albumHasMoreTracks(false, listOf(track(1)), full))
        assertEquals(false, albumHasMoreTracks(true, emptyList(), full))
    }

    @Test fun removeDoesNotDeleteOrAlterTheMediaStoreTracks() {
        val tracks = listOf(track(2), track(7))
        val library = SavedSongs.decode("2,7").remove(2)
        assertEquals(listOf(7L), library.available(tracks).map { it.id })
        assertEquals(listOf(2L, 7L), tracks.map { it.id })
        assertTrue(library.remove(7).ids.isEmpty())
    }

    @Test fun missingTracksAreNotDisplayedButStaySaved() {
        val library = SavedSongs.decode("9,2,bad,2")
        assertEquals(listOf(2L), library.available(listOf(track(2))).map { it.id })
        assertEquals("9,2", library.encode())
    }

    @Test fun recentlyAddedShowsOneCardPerAlbumInNewestOrder() {
        val tracks = listOf(track(9, 12), track(8, 21), track(7, 12), track(6, 0), track(5, 0))
        val recent = recentLibraryAlbums(tracks, HubCatalog(tracks))
        assertEquals(listOf(9L, 8L, 6L), recent.map { it.tracks.first().id })
        assertEquals(listOf(9L, 7L), recent.first().tracks.map(DeviceSong::id))
        assertEquals(3, recent.map(HubGroup::route).distinct().size)
    }

    @Test fun newTrackPromotesExistingAlbumWithoutChangingItsGridKey() {
        val olderAlbumTrack = track(1, 12)
        val newerAlbumTrack = track(2, 21)
        val newTrack = track(3, 12)
        val media = listOf(newTrack, newerAlbumTrack, olderAlbumTrack)
        val catalog = HubCatalog(media)
        val initial = SavedSongs.decode(null).add(olderAlbumTrack.id).add(newerAlbumTrack.id)
        fun display(library: SavedSongs): List<String> {
            val songs = library.available(media)
            return recentLibraryAlbums(songs, HubCatalog(songs), catalog).map(HubGroup::route)
        }
        val before = display(initial)
        val after = listOf(olderAlbumTrack.hubAlbumRoute(), newerAlbumTrack.hubAlbumRoute())
        assertEquals(after.reversed(), before)
        assertEquals(after, display(initial.add(newTrack.id)))
        assertEquals(after, display(initial.addAlbum(listOf(olderAlbumTrack, newTrack))))
        assertEquals(after, display(SavedSongs.decode(initial.add(newTrack.id).encode())))
        assertEquals(before, display(initial.add(olderAlbumTrack.id)))
    }

    @Test fun reselectingSortReversesSectionsAndTheSongsInsideThem() {
        val normal = LibrarySortOrder(LibrarySort.Artist)
        val reverse = normal.select(LibrarySort.Artist)
        val entries = listOf(SongSection("A", listOf(track(1), track(2))), SongSection("Z", listOf(track(3))))
        assertEquals(listOf("Z", "A"), reverse.applyToSections(entries).map { it.label })
        assertEquals(listOf(3L, 2L, 1L), reverse.applyToSections(entries).flatMap { it.songs }.map { it.id })
        assertEquals(normal, reverse.select(LibrarySort.Artist))
        assertEquals(LibrarySortOrder(LibrarySort.Added), reverse.select(LibrarySort.Added))
        val byDate = LibrarySortOrder(LibrarySort.Added).select(LibrarySort.Added)
        assertEquals(listOf(1, 2, 3), byDate.applyTo(listOf(3, 2, 1)))
    }

    @Test fun nameAndArtistAreTheOnlySortsWithLetters() {
        assertEquals(false, showLibraryLetterIndex(20))
        assertTrue(showLibraryLetterIndex(21))
        assertTrue(LibrarySort.Title.hasLetterIndex())
        assertTrue(LibrarySort.Artist.hasLetterIndex())
        assertEquals(false, LibrarySort.Added.hasLetterIndex())
        assertEquals(LibrarySort.Title, libraryMenuSpec(LibraryCategory.Songs).defaultSort)
        assertEquals(LibrarySort.Title, libraryMenuSpec(LibraryCategory.Albums).defaultSort)
        assertEquals(LibrarySort.Title, libraryMenuSpec(LibraryCategory.Playlists).defaultSort)
    }

    @Test fun letterAnchorsSkipHeadersAndUseTheFirstRealRowOfEachLetter() {
        val sections = listOf(SongSection("Z", listOf(track(1), track(2))), SongSection("A", listOf(track(3))))
        assertEquals(listOf(LibraryLetterAnchor("Z", 2), LibraryLetterAnchor("A", 5)),
            librarySectionAnchors(sections, 2))
        assertEquals(listOf(LibraryLetterAnchor("Z", 1), LibraryLetterAnchor("A", 3), LibraryLetterAnchor("#", 4)),
            libraryLetterAnchors(listOf("Z", "Z", "A", "#"), 1))
    }

    @Test fun localSearchMatchesTermsAcrossTheTrackMetadata() {
        val tracks = listOf(track(1, title = "流光记", artist = "银临"), track(2, title = "Flow"))
        assertEquals(listOf(1L), searchDeviceSongs(tracks, "银临 流光").map { it.id })
        assertEquals(listOf(2L), searchDeviceSongs(tracks, "FLOW").map { it.id })
        assertTrue(searchDeviceSongs(tracks, "  ").isEmpty())
    }
}

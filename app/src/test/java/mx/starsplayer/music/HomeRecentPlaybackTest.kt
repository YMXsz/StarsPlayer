package mx.starsplayer.music

import org.junit.Assert.*
import org.junit.Test

class HomeRecentPlaybackTest {
    private fun song(id: Long, album: Long, artist: String) =
        DeviceSong(id, "Song $id", listOf(artist), 1000, album, "Album $album")

    @Test fun stationTracksContributeOneStationRatherThanAlbums() {
        val a = song(1, 10, "A")
        val b = song(2, 20, "B")
        val c = song(3, 30, "C")
        val catalog = HubCatalog(listOf(a,b,c))
        val artist = catalog.artists.first { it.title == "A" }
        val radio = PlaybackQueueSource(PlaybackSourceKind.Radio, "A radio", listOf(1,2), artist.route)
        var history = decodeHomeRecent(null, listOf(3))
        history = recordHomeRecent(history, 1, radio)
        history = recordHomeRecent(history, 2, radio)
        assertEquals(2, history.size)
        assertEquals(history, decodeHomeRecent(encodeHomeRecent(history), emptyList()))
        val cards = resolveHomeRecent(catalog, history)
        val station = cards.first() as HomeRecentCard.Radio
        assertEquals(listOf(1L,2L), station.mix.tracks.map(DeviceSong::id))
        assertEquals(artist.route, station.mix.artist.route)
        assertEquals(c.hubAlbumRoute(), cards.last().key)
        val normal = recordHomeRecent(history, 2, null)
        assertEquals(b.hubAlbumRoute(), resolveHomeRecent(catalog, normal).first().key)
    }

    @Test fun recentHistoryKeepsAtMost100AndMovesStationToFront() {
        var history = emptyList<HomeRecentRecord>()
        repeat(105) { history = recordHomeRecent(history, it.toLong()+1, null) }
        assertEquals(MaxPlaybackHistory, history.size)
        val station = PlaybackQueueSource(PlaybackSourceKind.Radio, "A radio", listOf(1,2), "hubArtist:a")
        history = recordHomeRecent(history, 1, station)
        history = recordHomeRecent(history, 2, station)
        assertEquals(MaxPlaybackHistory, history.size)
        assertEquals(1, history.filterIsInstance<HomeRecentRecord.Station>().size)
    }

    @Test fun stationIdentitySurvivesSessionAndAutoplayContinuation() {
        val a = song(1,10,"A")
        val b = song(2,20,"B")
        val radio = PlaybackQueueSource(PlaybackSourceKind.Radio, "Tank Lu 与类似艺人", listOf(1), "hubArtist:tank lu")
        val queue = PlaybackQueue(order=listOf(a),source=radio,autoplay=true,autoplayUpcoming=listOf(b))
        val decoded = StoredPlaybackSession.decode(StoredPlaybackSession.capture(queue,0,false).encode())
        assertEquals(radio, decoded?.source)
        assertEquals(radio, queue.next(automatic=true)?.source)
        assertEquals("Tank Lu与类似艺人", radio.displayQueueTitle())
        assertEquals("Tank Lu 与类似艺人", radio.copy(kind=PlaybackSourceKind.Playlist).displayQueueTitle())
    }
    @Test fun directLibrarySongUsesSavedAlbumRatherThanWholeMediaAlbum() {
        val a = song(1,10,"A")
        val b = song(2,10,"A")
        val catalog = HubCatalog(listOf(a,b))
        val saved = HubCatalog(listOf(a))
        val history = recordHomeRecent(emptyList(), a.id, librarySongSource())
        val card = resolveHomeRecent(catalog, history, saved).single() as HomeRecentCard.Album
        assertTrue(card.library)
        assertEquals(listOf(a.id), card.group.tracks.map(DeviceSong::id))
        assertTrue(isHomeLibraryAlbumRoute(card.destination))
        assertEquals(a.hubAlbumRoute(), albumContentRoute(card.destination))
        val latest = recordHomeRecent(history,b.id,null)
        val full = resolveHomeRecent(catalog, latest, saved).single() as HomeRecentCard.Album
        assertFalse(full.library)
        assertEquals(2,full.group.tracks.size)
    }

    @Test fun playlistRemainsOneCardWithStableOriginAcrossSongsAndSessions() {
        val a = song(1,10,"A")
        val b = song(2,20,"B")
        val catalog = HubCatalog(listOf(a,b))
        val playlist = LocalPlaylistEntry("Mix", null)
        val source = PlaybackQueueSource(PlaybackSourceKind.Playlist,"Mix", listOf(1,2), collectionRoute=playlist.route)
        val first = recordHomeRecent(emptyList(),1,source)
        val second = recordHomeRecent(first,2,source)
        assertEquals(first,second)
        val recent = resolveHomeRecent(catalog,decodeHomeRecent(encodeHomeRecent(second),emptyList()),playlists=listOf(playlist))
        val card = recent.single() as HomeRecentCard.Playlist
        assertEquals(playlist,card.local)
        assertEquals(playlist.route,card.entry.route)
        val queue = PlaybackQueue(order=listOf(a,b),source=source)
        assertEquals(source,StoredPlaybackSession.decode(StoredPlaybackSession.capture(queue,0,false).encode())?.source)
    }
}

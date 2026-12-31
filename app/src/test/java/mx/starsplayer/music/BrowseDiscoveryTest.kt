package mx.starsplayer.music

import org.junit.Assert.*
import org.junit.Test

class BrowseDiscoveryTest {
    private val now = 2_000_000_000_000L
    private fun song(id: Long, albumId: Long, album: String, genre: String = "", title: String = "Song $id", date: Long = id) =
        DeviceSong(id, title, listOf("Artist $albumId"), 1000, albumId, album, date, genre)

    @Test fun onlyAlbumsAreDiscoveredEvenWhenGenresCouldFormPlaylists() {
        val songs = (1L..5L).map { song(it, it, "Album $it", "Soundtrack") }
        val previous = mapOf(
            "browseSmart:soundtrack" to DiscoveryLedgerEntry("old", now - 500, false),
            "browseLocal:manual" to DiscoveryLedgerEntry("old", now - 400, false),
        )
        val result = buildBrowseDiscovery(HubCatalog(songs), emptyMap(), previous, now)
        assertEquals(5, result.latest.size)
        assertTrue(result.latest.all { it.kind == DiscoveryKind.Album })
        assertEquals(songs.map(DeviceSong::hubAlbumRoute).toSet(), result.ledger.keys)
        assertEquals(5_000L, result.latest.first().updatedAt)
    }

    @Test fun embeddedGenreDoesNotGenerateExtraEntries() {
        val songs = (1L..3L).map { song(it, it, "Album $it", "Anime") }
        val result = buildBrowseDiscovery(HubCatalog(songs), emptyMap(), emptyMap(), now)
        assertEquals(3, result.latest.size)
        assertTrue(result.latest.all { it.kind == DiscoveryKind.Album })
        assertEquals(3, result.ledger.size)
    }

    @Test fun updateLedgerRetainsIdenticalAlbumsAndMovesOnlyRealChangesToFront() {
        val a = song(1, 1, "A", "Anime", date = 100)
        val b = song(2, 2, "B", "Anime", date = 200)
        val c = song(3, 3, "C", "Anime", date = 300)
        val initial = HubCatalog(listOf(a,b,c))
        val first = buildBrowseDiscovery(initial, emptyMap(), emptyMap(), now)
        assertEquals(first.ledger, decodeDiscoveryLedger(encodeDiscoveryLedger(first.ledger)))
        val unchanged = buildBrowseDiscovery(initial, emptyMap(), first.ledger, now+1000)
        assertEquals(first.ledger, unchanged.ledger)
        val d = song(4, 1, "A", "Anime", date = 400)
        val changed = buildBrowseDiscovery(HubCatalog(listOf(a,b,c,d)), emptyMap(), unchanged.ledger, now+2000)
        assertEquals(a.hubAlbumRoute(), changed.latest.first().route)
        assertEquals(now+2000, changed.ledger.getValue(a.hubAlbumRoute()).updatedAt)
        assertFalse(changed.ledger.getValue(a.hubAlbumRoute()).isNew)
        assertEquals(first.ledger.getValue(b.hubAlbumRoute()), changed.ledger.getValue(b.hubAlbumRoute()))
    }

    @Test fun onlyFifteenMostRecentlyChangedAppearAndNewAlbumMovesToTop() {
        val tracks = (1L..25L).map { song(it,it,"Album $it",date=it) }
        val catalog = HubCatalog(tracks)
        val first = buildBrowseDiscovery(catalog, emptyMap(), emptyMap(), now)
        assertEquals(15, first.latest.size)
        assertEquals(25L, first.latest.first().tracks.first().id)
        val new = song(26,26,"New",date=26)
        val next = buildBrowseDiscovery(HubCatalog(tracks + new), emptyMap(), first.ledger, now+100)
        assertEquals(new.hubAlbumRoute(), next.latest.first().route)
        assertEquals(15, next.latest.size)
    }
}

package mx.starsplayer.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationEntryWarmupTest {
    private fun song(id: Long, albumId: Long) =
        DeviceSong(id, "Song $id", listOf("Artist"), 1000, albumId,
            "Album $albumId", id, "Pop", year = 2025)

    @Test fun leadingShelvesArePrioritizedWithoutWarmingEveryAlbum() {
        val catalog = HubCatalog((1L..12).map { song(it, it) })
        fun group(id: Long) = catalog.groups.getValue(song(id, id).hubAlbumRoute())
        val shelves = listOf(listOf(group(1), group(4), group(7)), listOf(group(2), group(5)), listOf(group(3), group(6)))
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L, 6L), detailWarmupAlbums(catalog, shelves).map { it.cover.albumId })
        assertTrue(detailWarmupAlbums(catalog, shelves, limit = 0).isEmpty())
    }

    @Test fun duplicateSavedAlbumUsesCanonicalCompleteMetadataIdentity() {
        val a = song(1, 10)
        val b = song(2, 10)
        val c = song(3, 20)
        val catalog = HubCatalog(listOf(a, b, c))
        val full = catalog.groups.getValue(a.hubAlbumRoute())
        val partial = full.copy(tracks = listOf(b), cover = b)
        val other = catalog.groups.getValue(c.hubAlbumRoute())
        val result = detailWarmupAlbums(catalog, listOf(listOf(partial, full), listOf(other, full)))
        assertEquals(listOf(full, other), result)
        assertEquals(2, result.first().tracks.size)
    }
}
package mx.starsplayer.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertSame
import org.junit.Test

class CatalogAlbumReconciliationTest {
    private fun song(id: Long, albumId: Long, track: Int, title: String = "Release", artist: String = "Artist") =
        DeviceSong(id, "Track $id", listOf(artist), 1_000L, albumId, title,
            albumArtist = artist, year = 2019, albumTrack = track)

    @Test fun actualReleaseIdMakesSplitProviderRowsOneAlbumWithStableAliasesAndCover() {
        val tracks = listOf(song(1, 99, 1001), song(2, 42, 1002), song(3, 42, 1003))
        val actual = reconcileCatalogAlbumIds(tracks,
            { CatalogAlbumEvidence("Release", "Artist", 6774674834) }, { null },
            { error("Release ID suffices; never read artwork") })
        assertEquals(tracks.map(DeviceSong::id), actual.map(DeviceSong::id))
        assertTrue(actual.all { it.albumId == 42L && it.albumArtworkTrackId == 2L })
        val catalog = HubCatalog(actual)
        val album = catalog.albums.single()
        assertEquals("hubAlbum:album:42", album.route)
        assertEquals(2L, album.cover.id)
        assertSame(album, catalog.groups["hubAlbum:album:99"])
        val subset = HubCatalog(listOf(actual.first()))
        assertEquals(album.route, subset.albums.single().route)
        assertEquals(2L, subset.albums.single().cover.albumArtworkTrackId)
        assertEquals(album.route, subset.groups["hubAlbum:album:99"]?.route)
        assertEquals(mapOf("hubAlbum:album:99" to album.route), catalogAlbumRouteAliases(actual))
    }

    @Test fun distinctReleaseIdsOrDuplicateTrackNumbersCannotBeMerged() {
        val tracks = listOf(song(1, 99, 1001), song(2, 42, 1002))
        assertEquals(tracks, reconcileCatalogAlbumIds(tracks,
            { CatalogAlbumEvidence("Release", "Artist", it.albumId) }, { "/same" }, { "same" }))
        val overlapping = listOf(song(1, 99, 1001), song(2, 42, 1))
        assertEquals(overlapping, reconcileCatalogAlbumIds(overlapping,
            { CatalogAlbumEvidence("Release", "Artist", 123) }, { "/same" }, { "same" }))
    }

    @Test fun withoutReleaseIdRequireSameFolderArtworkAndContiguousTrackNumbers() {
        val tracks = listOf(song(1, 99, 1001), song(2, 42, 1002), song(3, 42, 1003))
        val evidence = { _: DeviceSong -> CatalogAlbumEvidence("Release", "Artist", null) }
        var pictureReads = 0
        val unified = reconcileCatalogAlbumIds(tracks, evidence, { "/same" }) { pictureReads++; "same" }
        assertEquals(2, pictureReads)
        assertTrue(unified.all { it.albumId == 42L })
        assertEquals(tracks, reconcileCatalogAlbumIds(tracks, evidence, { "/${it.albumId}" }, { "same" }))
        assertEquals(tracks, reconcileCatalogAlbumIds(tracks, evidence, { "/same" }, { "${it.albumId}" }))
        val gap = listOf(song(1, 99, 1001), song(2, 42, 1003))
        assertEquals(gap, reconcileCatalogAlbumIds(gap, evidence, { "/same" }, { "same" }))
    }

    @Test fun ordinaryAlbumsAndDistinctTitleEditionsDoNotReadExtraFiles() {
        val tracks = listOf(song(1, 99, 1001), song(2, 42, 1001, title = "Release - Single"))
        assertSame(tracks, reconcileCatalogAlbumIds(tracks, { error("No duplicate candidates") },
            { error("No duplicate candidates") }, { error("No duplicate candidates") }))
    }
}

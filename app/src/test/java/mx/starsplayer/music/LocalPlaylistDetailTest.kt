package mx.starsplayer.music

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class LocalPlaylistDetailTest {
    @Test fun releasedChromePaletteDoesNotRemoveTheOutgoingPlaylistGradient() {
        val first = PlaylistPagePalette(androidx.compose.ui.graphics.Color.Red, androidx.compose.ui.graphics.Color.Yellow, androidx.compose.ui.graphics.Color(0xff412d25))
        val next = PlaylistPagePalette(androidx.compose.ui.graphics.Color.Blue, androidx.compose.ui.graphics.Color.Cyan, androidx.compose.ui.graphics.Color(0xff092934))
        assertEquals(first, retainedPlaylistPagePalette(first, null, true))
        assertEquals(first, retainedPlaylistPagePalette(null, first, true))
        assertEquals(next, retainedPlaylistPagePalette(next, first, true))
        assertEquals(null, retainedPlaylistPagePalette(null, first, false))
    }
    @Test fun customCoverLayoutIsDecidedBeforeDecoding() {
        assertEquals(true, playlistUsesFullCustomCover(true, false, false, true))
        assertEquals(true, playlistUsesFullCustomCover(true, false, true, false))
        assertEquals(false, playlistUsesFullCustomCover(true, true, false, true))
        assertEquals(false, playlistUsesFullCustomCover(false, false, false, true))
        assertEquals(false, playlistUsesFullCustomCover(true, false, false, false))
    }
    @Test
    fun playlistCoverUsesFirstFourSongPositionsIncludingRepeatedAlbums() {
        assertEquals(listOf(10L, 10L, 20L, 30L), playlistArtworkIds(listOf(10L, 10L, 20L, 30L, 40L)))
        assertEquals(listOf(10L), playlistArtworkIds(listOf(10L)))
        assertEquals(emptyList<Long>(), playlistArtworkIds(emptyList()))
    }
    private fun song(id: Long, title: String, year: Int) = DeviceSong(id, title, listOf("Artist"), 100L, 1L, "Album", year = year)

    @Test fun keepsManualOrderAndSortsReleaseDatesWithoutPromotingUnknownValues() {
        val tracks = listOf(song(1, "Unknown", 0), song(2, "Older", 2016), song(3, "Newer", 2024))
        val release = PlaylistTrackOrder().select(PlaylistTrackSort.Released)
        assertEquals(listOf(1L, 2L, 3L), playlistTracksInOrder(tracks, PlaylistTrackOrder(), Locale.US).map(DeviceSong::id))
        assertEquals(listOf(3L, 2L, 1L), playlistTracksInOrder(tracks, release, Locale.US).map(DeviceSong::id))
        assertEquals(listOf(2L, 3L, 1L), playlistTracksInOrder(tracks, release.select(release.key), Locale.US).map(DeviceSong::id))
        assertEquals(release, PlaylistTrackOrder.decode(release.encode()))
    }

    @Test fun keepsEncodedNamesAndDeduplicatesAddedTracks() {
        val name = "研发 / playlist + 1"
        assertEquals(name, playlistNameForRoute(localPlaylistRoute(name)))
        assertEquals(listOf(2L, 1L, 5L), appendPlaylistTracks(decodePlaylistTracks("2,2,1,bad"), listOf(1L, 5L, 5L)))
    }

    @Test fun searchFiltersOnlyPlaylistTracksWithoutReorderingOrChangingTheSource() {
        val first = song(1, "Moon", 2024).copy(album = "Night")
        val second = song(2, "Stars", 2024).copy(artists = listOf("Guest"), album = "Night")
        val third = song(3, "Moonlight", 2024).copy(album = "Day")
        val tracks = listOf(second, first, third)
        assertEquals(tracks, playlistSearchTracks(tracks, ""))
        assertEquals(listOf(second, first), playlistSearchTracks(tracks, "night"))
        assertEquals(listOf(first), playlistSearchTracks(tracks, "Moon Night"))
        assertEquals(listOf(second), playlistSearchTracks(tracks, "guest"))
        assertEquals(emptyList<DeviceSong>(), playlistSearchTracks(tracks, "not in playlist"))
        assertEquals(listOf(second, first, third), tracks)
    }

    @Test fun recommendationsSkipSavedPlaylistTracksAndRefreshToOtherTracks() {
        val songs = (1L..10L).map { song(it, "Track $it", 2025) }
        val first = playlistSuggestions(songs, setOf(1L), 0).map(DeviceSong::id)
        val next = playlistSuggestions(songs, setOf(1L), 1).map(DeviceSong::id)
        assertEquals(listOf(2L, 3L, 4L, 5L, 6L), first)
        assertEquals(listOf(7L, 8L, 9L, 10L, 2L), next)
    }

    @Test fun skipsLibrariesWithAtMostFiveDistinctTracksAndNeverRepeatsASuggestion() {
        val small = (1L..5L).map { song(it, "Track $it", 2025) }
        assertEquals(emptyList<DeviceSong>(), playlistSuggestions(emptyList(), emptySet(), 0))
        assertEquals(emptyList<DeviceSong>(), playlistSuggestions(small + small.first(), emptySet(), 0))
        val larger = small + song(6L, "Track 6", 2025)
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), playlistSuggestions(larger, emptySet(), 0).map(DeviceSong::id))
        assertEquals(listOf(4L, 5L, 6L), playlistSuggestions(larger, setOf(1L, 2L, 3L), 0).map(DeviceSong::id))
    }
}
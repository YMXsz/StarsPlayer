package mx.starsplayer.music

import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistCoverTemplateTest {
    @Test fun entryRouteVariantsShareTheSameDesignedArtwork() {
        val route = localPlaylistRoute("Game soundtrack")
        val expected = PlaylistCoverTemplate.Game
        assertEquals(expected, playlistCoverTemplate(route))
        assertEquals(expected, playlistCoverTemplate("browseLocal:" + route))
        assertEquals(expected, playlistCoverTemplate(albumCardRoute(route, "first")))
        assertEquals(expected.palette, playlistTemplatePalette(route))
    }

    @Test fun semanticTitlesAndBrowseCategoriesChooseMatchingArt() {
        fun byTitle(title: String) = playlistCoverTemplate(localPlaylistRoute(title))
        assertEquals(PlaylistCoverTemplate.Game, byTitle("游戏世界漫游"))
        assertEquals(PlaylistCoverTemplate.Mandopop, byTitle("华语音乐精选"))
        assertEquals(PlaylistCoverTemplate.Cinema, byTitle("原声音乐精选"))
        assertEquals(PlaylistCoverTemplate.Chinese, byTitle("国风旋律"))
        assertEquals(PlaylistCoverTemplate.Cinema, playlistCoverTemplate("browseSmart:soundtrack"))
        assertEquals(PlaylistCoverTemplate.Game, playlistCoverTemplate("browseSmart:game"))
        assertEquals(PlaylistCoverTemplate.Mandopop, playlistCoverTemplate("browseSmart:mandopop-new"))
        assertEquals(PlaylistCoverTemplate.Jazz, playlistCoverTemplate("browseSmart:tag:jazz"))
        assertEquals(PlaylistCoverTemplate.Generic, byTitle("Most Popular Songs"))
        assertEquals(PlaylistCoverTemplate.Generic, byTitle("Travel Wrap"))
    }

    @Test fun titleAndSourceHavePriorityOverGenreButUnknownNamesUseRealGenres() {
        val route = localPlaylistRoute("My songs")
        assertEquals(PlaylistCoverTemplate.Electronic, playlistCoverTemplate(route, genres = listOf("Rock", "Electronic", "Electronic")))
        assertEquals(PlaylistCoverTemplate.Game, playlistCoverTemplate(route, title = "游戏", genres = listOf("Jazz")))
        assertEquals(PlaylistCoverTemplate.Cinema, playlistCoverTemplate(route, source = "browseSmart:soundtrack"))
        assertEquals(PlaylistCoverTemplate.Generic, playlistCoverTemplate(route, genres = listOf("Unknown")))
    }

    @Test fun curatedArtworkUsesItsOwnPaletteWithoutChangingRadio() {
        assertEquals(homeCuratedPalette(HomeMixStyle.Flow), homeRecommendationPagePalette("homeRecommendation:personal-mix"))
        assertEquals(homeDynamicPalette(homeDynamicStyle("artist-route")), homeRecommendationPagePalette("homeRecommendation:artist:artist-route"))
        assertEquals(10, HomeMixStyle.entries.size)
        assertTrue(PlaylistCoverTemplate.entries.all { it.palette.bottom.luminance() < .12f })
    }
}

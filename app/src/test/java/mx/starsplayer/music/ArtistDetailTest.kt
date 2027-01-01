package mx.starsplayer.music

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtistDetailTest {
    @Test fun statusFrostStartsAtTheTitlesFirstPixelInsideTheStatusBar() {
        assertFalse(artistTitleTriggersStatusMask(71, 70, false))
        assertFalse(artistTitleTriggersStatusMask(70, 70, false))
        assertTrue(artistTitleTriggersStatusMask(69, 70, false))
        assertTrue(artistTitleTriggersStatusMask(null, 70, true))
        assertFalse(artistTitleTriggersStatusMask(null, 70, false))
    }

    @Test fun aPositiveSpringGrowsTheCoverWithoutMovingItsTop() {
        val pull = artistHeroTopPull(scrollOffset = 0, viewportTop = 80, slotTop = 180)
        assertEquals(100f, pull, 0f)
        assertEquals(1.2f, artistHeroStretch(pull, 500f), .001f)
        assertEquals(0f, artistHeroFrostProgress(0, 0, 500f), 0f)
        assertEquals(0f, artistHeroFrostProgress(0, -100, 500f), 0f)
    }

    @Test fun normalScrollAndAnUnplacedSlotCannotStretchTheCover() {
        assertEquals(.07f, artistHeroFrostProgress(0, 35, 500f), .001f)
        assertEquals(0f, artistHeroTopPull(35, 0, 180), 0f)
        assertEquals(0f, artistHeroTopPull(0, 80, 70), 0f)
        assertEquals(0f, artistHeroTopPull(0, 80, Int.MIN_VALUE), 0f)
        assertEquals(0f, artistHeroTopPull(0, Int.MIN_VALUE, 80), 0f)
    }

    @Test fun portraitUsesReferenceHeaderProportionsAndNoArtworkSurface() {
        val width = 400.dp
        val top = 24.dp
        assertEquals(344f, artistPortraitHeroSlotHeight(width, top, true).value, .001f)
        assertEquals(120f, artistPortraitHeroSlotHeight(width, top, false).value, .001f)
        assertEquals(520f, artistPortraitArtworkHeight(width).value, .001f)
        assertEquals(Color(0xFF333333), ArtistNoArtworkSurface)
        // A taller safe area must never make the tighter name header overlap the toolbar.
        assertEquals(196f, artistPortraitHeroSlotHeight(width, 150.dp, false).value, .001f)
    }

    @Test fun portraitMovesUpSlowerThanTheTitleThenFrostsUnderOverlappingContent() {
        val initial = artistPortraitScrollPose(0, 0, 500f)
        assertEquals(0f, initial.translationY, 0f)
        assertEquals(1f, initial.opacity, 0f)
        assertEquals(0f, initial.frost, 0f)
        val rising = artistPortraitScrollPose(0, 175, 500f)
        assertEquals(-70f, rising.translationY, .001f)
        assertEquals(1f, rising.opacity, .001f)
        assertEquals(0f, rising.frost, .001f)
        val overlapping = artistPortraitScrollPose(0, 325, 500f)
        assertTrue(overlapping.opacity in .01f..0.99f)
        assertTrue(overlapping.frost in .01f..0.99f)
        assertEquals(0f, artistPortraitScrollPose(1, 0, 500f).opacity, 0f)
        assertEquals(initial, artistPortraitScrollPose(0, -80, 500f))
    }

    @Test fun portraitFrostFadesContinuouslyUntilTheHeaderHasPassed() {
        assertEquals(0f, artistHeroFrostProgress(0, 0, 500f), 0f)
        assertEquals(.5f, artistHeroFrostProgress(0, 250, 500f), .001f)
        assertEquals(1f, artistHeroFrostProgress(0, 500, 500f), 0f)
        assertEquals(1f, artistHeroFrostProgress(1, 0, 500f), 0f)
    }

    @Test fun partialAlbumsShowCheckOnlyInSavedTracksView() {
        assertTrue(albumDetailDisplaysAdded(savedView = true, fullTrackSetInLibrary = false))
        assertFalse(albumDetailDisplaysAdded(savedView = false, fullTrackSetInLibrary = false))
        assertTrue(albumDetailDisplaysAdded(savedView = false, fullTrackSetInLibrary = true))
    }

    @Test fun latinAlbumGenreUsesExplicitBaselineAndYearKeepsTabularDigits() {
        val row = albumHeaderMetadata("Pop", "2019年", "无损")
        assertEquals("Pop · 2019\u200a年 · 无损", row.text)
        assertTrue(row.spanStyles.any { it.start == 0 && it.end == 3 &&
            it.item.baselineShift == androidx.compose.ui.text.style.BaselineShift.None })
        assertTrue(row.spanStyles.any { it.item.fontFeatureSettings == "tnum" })
        assertTrue(albumHeaderMetadata("流行", null, null).spanStyles.isEmpty())
    }

    @Test fun songMoreOnlyShowsDistinctAvailableNavigationTargets() {
        val song = DeviceSong(11L, "Moon", listOf("Artist", "Guest"), 0, 22, "Album")
        val unknown = song.copy(id = 12, album = "", albumTitleMissing = true, artists = emptyList())
        val catalog = HubCatalog(listOf(song, unknown))
        assertEquals(song.hubAlbumRoute(), catalog.songMenuDestinations(song, "browse").album?.route)
        assertEquals(null, catalog.songMenuDestinations(song, albumCardRoute(song.hubAlbumRoute(), "test")).album)
        for (route in listOf("hubArtist:artist", "artistSongs/hubArtist:artist")) {
            assertEquals(listOf("Guest"), catalog.songMenuDestinations(song, route).artists.map(HubGroup::title))
        }
        assertEquals(emptyList<HubGroup>(), catalog.songMenuDestinations(song, "libraryArtist:artist").artists)
        assertEquals(SongMenuDestinations(), catalog.songMenuDestinations(unknown, "browse"))
    }

    @Test fun libraryAndFullArtistUseSeparatePagesAndControls() {
        val full = "hubArtist:hoyo-mix"
        val library = libraryArtistDetailRoute(full)
        assertTrue(isLibraryArtistDetail(library))
        assertFalse(isFullArtistDetail(library))
        assertTrue(isFullArtistDetail(full))
        assertEquals(full, artistContentRoute(library))
        assertEquals(full, artistSongsContentRoute(artistSongsRoute(full)))
        assertEquals(StarsToolbarActions(trailing = StarsToolbarAction.More),
            resolveToolbarScene("library", false, false, false, false, false, artistOnlyMore = true).actions)
        assertEquals(StarsToolbarActions(StarsToolbarAction.Share, StarsToolbarAction.More),
            resolveToolbarScene("search", false, false, false, false, false, fullArtist = true).actions)
    }

    @Test fun songArtistLinksUseKnownCreditsInTheirOriginalOrder() {
        val song = DeviceSong(11L, "Moon", listOf("MIREI", "<unknown>", "HOYO-MiX", "mirei"), 0, 22, "Album")
        val catalog = HubCatalog(listOf(song))
        assertEquals(listOf("hubArtist:mirei", "hubArtist:hoyo-mix"),
            catalog.creditedArtists(song).map(HubGroup::route))
        assertTrue(catalog.creditedArtists(song.copy(artists = listOf("", "<unknown>", "Not Indexed"))).isEmpty())
    }

    @Test fun albumsUseOnlyTracksInTheSuppliedCatalog() {
        val song = DeviceSong(11L, "Moon", listOf("Artist"), 0, 22, "Album")
        val single = DeviceSong(12L, "Stars", listOf("Artist"), 0, 23, "Stars - Single")
        val full = HubCatalog(listOf(song, single))
        val saved = HubCatalog(listOf(single))
        assertEquals(listOf("Stars - Single"), artistDetailAlbums(saved.artists.single(), saved).map(HubGroup::title))
        assertEquals(setOf(R.string.library_albums, R.string.artist_singles_ep),
            artistReleaseSections(artistDetailAlbums(full.artists.single(), full), "Artist").map { it.first }.toSet())
    }
}
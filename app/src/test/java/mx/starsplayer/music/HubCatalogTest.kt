package mx.starsplayer.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class HubCatalogTest {
    private fun track(id: Long, dateAdded: Long, albumId: Long, album: String, vararg artists: String) =
        DeviceSong(id, "Track $id", artists.toList(), 0L, albumId, album, dateAdded)

    @Test fun newestUsesMediaDateAndFeaturedUsesOneRepresentativePerAlbum() {
        val older = track(10, 100, 100, "First album", "One")
        val newer = track(3, 300, 100, "First album", "One")
        val middle = track(8, 200, 200, "Second album", "Two")
        val catalog = HubCatalog(listOf(older, middle, newer))
        assertEquals(listOf(3L, 8L, 10L), catalog.newest.map(DeviceSong::id))
        assertEquals(listOf(3L, 8L), catalog.featured.map(DeviceSong::id))
        assertEquals(listOf(100L, 200L), catalog.newestAlbums.map { it.cover.albumId })
    }

    @Test fun artistsGroupCollaborationsAndAlbumIdentityDoesNotDependOnTitleAlone() {
        val a = track(1, 0, 101, "Same", "One", "Two", "ONE")
        val b = track(2, 0, 202, "Same", "two")
        val c = track(3, 0, 0, "", "<unknown>")
        val catalog = HubCatalog(listOf(a, b, c))
        assertEquals(listOf("One", "Two"), catalog.artists.map(HubGroup::title))
        assertEquals(listOf(a, b), catalog.groups.getValue("hubArtist:two").tracks)
        assertEquals(3, catalog.albums.size)
        assertEquals("Unknown Album", catalog.groups.getValue(c.hubAlbumRoute()).title)
    }

    @Test fun albumCreditsComeFromAlbumArtistEvenWhenItsCoverTrackHasNoTag() {
        val a = track(1, 0, 101, "Compilation", "Song Artist One").copy(albumArtist = " <UNKNOWN> ")
        val b = track(2, 0, 101, "Compilation", "Song Artist Two").copy(albumArtist = " Various Artists ")
        val c = track(3, 0, 102, "No Credit", "Song Artist Three")
        val catalog = HubCatalog(listOf(a, b, c))
        assertEquals(a.id, catalog.albums.first().cover.id)
        assertEquals("Various Artists", catalog.albums.first().subtitle)
        assertEquals("Song Artist Three", catalog.albums.last().subtitle)
        assertEquals(setOf("Song Artist One", "Song Artist Three", "Song Artist Two"),
            catalog.artists.map(HubGroup::title).toSet())
    }

    @Test fun recentAlbumCardsUseCanonicalAlbumMetadataButOnlySavedTracks() {
        val newest = track(1, 100, 11, "Compilation", "Solo One")
        val older = track(2, 50, 11, "Compilation", "Solo Two").copy(albumArtist = "Compilation Credit")
        val missing = track(3, 40, 12, "Missing", "Solo Three").copy(albumArtist = "<unknown>")
        val withoutId = track(4, 30, 0, "Unindexed", "Solo Four").copy(albumArtist = "Unindexed Credit")
        val noAlbum = track(5, 60, 0, "", "Solo Five")
        val saved = listOf(newest, missing, withoutId, noAlbum)
        val recent = recentLibraryAlbums(saved, HubCatalog(saved), HubCatalog(listOf(older) + saved))
        assertEquals(listOf("Compilation", "Missing", "Unindexed", "Unknown Album"), recent.map { it.title })
        assertEquals(listOf("Compilation Credit", "Solo Three", "Unindexed Credit", "Unknown Artist"), recent.map { it.subtitle })
        assertEquals(listOf(newest), recent.first().tracks)
        assertEquals(older, recent.first().cover)
    }

    @Test fun songMenuNavigationDependsOnPageRatherThanWhetherTheSongIsSaved() {
        val song = track(1, 0, 101, "Album", "One", "Two")
        val catalog = HubCatalog(listOf(song))
        val albumRoute = song.hubAlbumRoute()
        val externalList = catalog.songMenuDestinations(song, "browse")
        assertEquals(albumRoute, externalList.album?.route)
        assertEquals(listOf("One", "Two"), externalList.artists.map(HubGroup::title))
        for (route in listOf("homeRecommendation:test", localPlaylistRoute("Playlist"),
            albumCardRoute(localPlaylistRoute("Playlist"), "card"), HubShelf.YearChart.route,
            LibraryCategory.Songs.route, "libraryArtist:one")) {
            val result = catalog.songMenuDestinations(song, route)
            assertEquals(albumRoute, result.album?.route)
            assertEquals(emptyList<HubGroup>(), result.artists)
        }
        for (route in listOf(albumRoute, homeLibraryAlbumRoute(albumRoute), albumCardRoute(albumRoute, "card"))) {
            assertEquals(SongMenuDestinations(), catalog.songMenuDestinations(song, route))
        }
        assertEquals(SongMenuPage.LibraryList, songMenuPage("search", libraryContext = true))
        assertEquals(SongMenuPage.ExternalList, songMenuPage("search", libraryContext = false))
        assertEquals(SongMenuPage.ExternalList, songMenuPage("artistSongs/hubArtist:one", libraryContext = true))
        assertEquals(emptyList<HubGroup>(), catalog.songMenuDestinations(song, "search", SongMenuPage.LibraryList).artists)
        assertEquals(externalList.artists, catalog.playerArtistMenuDestinations(song).artists)
        assertEquals(externalList.artists, catalog.songMenuDestinations(song, "librarySongs", SongMenuPage.ExternalList).artists)
    }

    @Test fun albumArtistLinksPreserveCreditsAndResolveIndividualPages() {
        val song = track(1, 0, 101, "Album", "Alpha", "Beta", "A & B").copy(albumArtist = "Alpha, Beta & A & B")
        val catalog = HubCatalog(listOf(song))
        val album = catalog.albums.single()
        val links = albumArtistLinks(album, catalog)
        assertEquals(listOf("Alpha", "Beta", "A & B"), links.map { album.subtitle.substring(it.start, it.end) })
        assertEquals(listOf("hubArtist:alpha", "hubArtist:beta", "hubArtist:a & b"), links.map { it.artist.route })
        assertEquals(listOf("hubArtist:a & b"), albumArtistLinks(album.copy(subtitle = "A & B"), catalog).map { it.artist.route })
        assertEquals(listOf("hubArtist:beta"), albumArtistLinks(album.copy(subtitle = "Unknown act, Beta"), catalog).map { it.artist.route })
        assertEquals(emptyList<AlbumArtistLink>(), albumArtistLinks(album.copy(subtitle = "Alphabet"), catalog))
        assertEquals(emptyList<AlbumArtistLink>(), albumArtistLinks(album.copy(subtitle = "Various Artists"), catalog))
    }

    @Test fun recentsMoveReplayedTracksToTheTopAndSkipMissingMusic() {
        val a = track(1, 0, 101, "A", "One")
        val b = track(2, 0, 202, "B", "Two")
        val ids = updateRecentTracks(decodeRecentTracks("2,missing,99,1,2"), 1L)
        assertEquals(listOf(1L, 2L, 99L), ids)
        assertEquals(listOf(a, b), HubCatalog(listOf(b, a)).recents(ids))
        assertEquals((listOf(121L) + (1L..99L)), updateRecentTracks((1L..120L).toList(), 121L))
        assertEquals((1L..100L).toList(), decodeRecentTracks((1L..120L).joinToString(",")))
        assertEquals((1L..100L).toList(), updateRecentTracks((1L..120L).toList(), 1L))
    }

    @Test fun searchRecentsResolveOnlyMediaIdsAndDoNotCarryLyricExcerpts() {
        val song = track(1, 0, 101, "A", "One")
        val catalog = HubCatalog(listOf(song))
        val hit = HubSearchHit.Song(song, "Preview lyric")
        val album = HubSearchHit.Group(catalog.albums.single(), false)
        val artist = HubSearchHit.Group(catalog.artists.single(), true)
        var ids = listOf("old text query", "song:99")
        ids = rememberSearchHit(ids, hit)
        ids = rememberSearchHit(ids, album)
        ids = rememberSearchHit(ids, artist)
        ids = rememberSearchHit(ids, hit)
        assertEquals(listOf(HubSearchHit.Song(song, null), artist, album), resolveRecentSearchHits(ids, catalog))
        assertEquals(20, rememberSearchHit((2..40).map { "song:" + it }, hit).size)
    }
    @Test fun genreCardsGroupRealTagsWithoutMakingUpGenres() {
        val a = track(1, 9, 11, "A", "One").copy(genre = "国语流行乐／流行乐；Hip-Hop/Rap")
        val b = track(2, 8, 12, "B", "Two").copy(genre = "流行乐，hip-hop / rap")
        val empty = track(3, 7, 13, "C", "Three").copy(genre = "<unknown>;  ")
        val catalog = HubCatalog(listOf(a, b, empty))
        val groups = catalog.genres.associateBy { it.route }
        assertEquals(3, groups.size)
        assertEquals(listOf(a, b), groups.getValue("hubGenre:流行乐").tracks)
        assertEquals(listOf(a, b), groups.getValue("hubGenre:hip-hop / rap").tracks)
        assertEquals(listOf(a), groups.getValue("hubGenre:国语流行乐").tracks)
        assertEquals(a, groups.getValue("hubGenre:流行乐").cover)
        assertFalse(catalog.genres.any { empty in it.tracks })
    }


    @Test fun searchSlotsUseFixedColorTemplatesAndOnlyActualGenres() {
        val tracks = (1..12).map { index ->
            track(index.toLong(), index.toLong(), 100 + index.toLong(), "Album $index", "Artist")
                .copy(genre = "Genre %02d".format(java.util.Locale.ROOT, index))
        }
        val catalog = HubCatalog(tracks + track(100, 0, 0, "", "").copy(genre = "<unknown>"))
        val slots = catalog.searchGenreSlots
        assertEquals(12, slots.size)
        assertEquals(catalog.genres.map(HubGenre::route), slots.map(SearchGenreSlot::route))
        assertEquals(catalog.genres.map { it.cover.albumId }, slots.map(SearchGenreSlot::albumId))
        assertEquals(listOf(0xFFFF2450L, 0xFFAE4CD3L, 0xFF5553CEL, 0xFFFFCC00L), slots.take(4).map { it.toneArgb })
        assertEquals(10, slots.take(10).map { it.toneArgb }.distinct().size)
        assertEquals(slots.first().toneArgb, slots[10].toneArgb)
        assertEquals(emptyList<SearchGenreSlot>(), HubCatalog(emptyList()).searchGenreSlots)
    }
}

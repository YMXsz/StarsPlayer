package mx.starsplayer.music

import org.junit.Assert.*
import org.junit.Test

class TitleGuestArtistTest {
    private fun song(id: Long, title: String, artists: List<String> = listOf("Primary"), album: String = "Album") =
        DeviceSong(id, title, artists, 1000, id, album)

    @Test fun parsesExplicitCreditStylesButNotOrdinaryVersionText() {
        assertEquals(listOf("MIREI"), titleGuestArtists("Song (feat. MIREI)"))
        assertEquals(listOf("MIREI", "Chevy"), titleGuestArtists("Song（Feat.MIREI & Chevy）"))
        assertEquals(listOf("Guest", "Other"), titleGuestArtists("Song [ft. Guest、Other] (Live)"))
        assertEquals(listOf("Guest"), titleGuestArtists("Song feat. Guest (Live)"))
        assertEquals(listOf("艺人"), titleGuestArtists("歌曲（合作艺人：艺人）"))
        assertEquals(listOf("Guest"), titleGuestArtists("Song (featuring Guest)"))
        for (title in listOf("Song (Live)", "Song (Instrumental)", "A feat of strength", "Song (原声音乐)", "Featuring the future", "Song (Acoustic Version)")) {
            assertTrue(title, titleGuestArtists(title).isEmpty())
        }
    }

    @Test fun indexesGuestInArtistCatalogWithoutChangingOriginalSongOrAlbumCredit() {
        val a = song(1, "Song (feat. guest)", album = "First")
        val b = song(2, "Next", listOf("Guest"), album = "Second")
        val catalog = HubCatalog(listOf(a, b))
        val guest = catalog.artists.single { it.route == "hubArtist:guest" }
        assertEquals("Guest", guest.title)
        assertEquals(listOf(a, b), guest.tracks)
        assertEquals(listOf("Primary"), a.artists)
        assertEquals("Primary", a.artist)
        assertEquals("Primary", catalog.albums.first { it.cover == a }.subtitle)
        assertEquals(listOf("hubArtist:primary", "hubArtist:guest"), catalog.creditedArtists(a).map(HubGroup::route))
        assertEquals(setOf("First", "Second"), artistDetailAlbums(guest, catalog).map(HubGroup::title).toSet())
        assertTrue(rankHubSearch(catalog, "Guest").hits.any { it is HubSearchHit.Group && it.entry.route == guest.route })
        assertTrue(HubCatalog(listOf(a)).artists.any { it.route == guest.route })
    }

    @Test fun duplicateCaseVariantsNeverCreateExtraArtistOrDuplicateTrackMembership() {
        val track = song(1, "Song (feat. Guest & guest)", listOf("Primary", "GUEST"))
        val catalog = HubCatalog(listOf(track))
        assertEquals(listOf("Primary", "GUEST"), track.indexedArtists)
        assertEquals(listOf(track), catalog.artists.single { it.route == "hubArtist:guest" }.tracks)
        assertEquals(2, catalog.creditedArtists(track).size)
    }

    @Test fun titleOnlyGuestWithoutAlbumArtistIsAnAppearance() {
        val a = song(1, "Song (feat. Guest)", album = "Release - Single")
        val catalog = HubCatalog(listOf(a))
        assertEquals(listOf(R.string.artist_appears_on),
            artistReleaseSections(catalog.albums, "Guest").map { it.first })
        assertEquals(listOf(R.string.artist_singles_ep),
            artistReleaseSections(catalog.albums, "Primary").map { it.first })
    }
    @Test fun playerNameMenuUsesActualArtistFieldsAndIncludesAlbum() {
        val a = song(1, "Song (feat. Guest)", listOf("Primary"))
        val b = song(2, "Duet", listOf("Primary", "Guest", "guest"))
        val catalog = HubCatalog(listOf(a, b))
        assertEquals(listOf("hubArtist:primary"), catalog.playerArtistMenuDestinations(a).artists.map(HubGroup::route))
        assertEquals(listOf("hubArtist:primary", "hubArtist:guest"), catalog.playerArtistMenuDestinations(b).artists.map(HubGroup::route))
        assertEquals(a.hubAlbumRoute(), catalog.playerArtistMenuDestinations(a).album?.route)
        assertNull(catalog.playerArtistMenuDestinations(a.copy(albumTitleMissing = true)).album)
    }
}
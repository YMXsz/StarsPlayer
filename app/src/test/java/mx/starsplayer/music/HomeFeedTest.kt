package mx.starsplayer.music

import org.junit.Assert.*
import org.junit.Test

class HomeFeedTest {
    private val now = 2_000_000_000_000L
    private val day = 86_400_000L
    private fun track(id: Long, albumId: Long, artist: String, genre: String = "", year: Int = 0, added: Long = id) =
        DeviceSong(id, "Track $id", listOf(artist), 1000, albumId, "Album $albumId", added, genre, year = year)
    private fun starts(song: DeviceSong, count: Int, age: Long = 0) =
        (0 until count).map { BrowsePlay(song.id, now - age - it * 120_000L) }
    private fun feed(songs: List<DeviceSong>, plays: List<BrowsePlay>,
        reduced: Set<Long> = emptySet()) = buildHomeFeed(HubCatalog(songs), songs, emptyList(),
        reducedSongs = reduced, plays = plays, now = now)

    @Test fun releaseOrderUsesActualYearNotDateAdded() {
        val newer = track(1, 11, "A", "Game", 2025, 10)
        val older = track(2, 22, "B", "Game", 2018, 1000)
        val missing = track(3, 33, "C", "Pop", 0, 2000)
        val releases = releasedHomeAlbums(HubCatalog(listOf(older, missing, newer)).albums)
        assertEquals(listOf(11L, 22L), releases.map { it.cover.albumId })
    }

    @Test fun recentShelfUsesAlbumIdentityAndCanonicalArtistAndKeepsPlayOrder() {
        val first = track(1, 11, "A", "Game", 2025).copy(albumArtist = "Album Artist")
        val another = track(2, 11, "Guest", "Game", 2025)
        val second = track(3, 22, "B", "Game", 2025)
        val feed = buildHomeFeed(HubCatalog(listOf(first, another, second)), listOf(second, another, first), emptyList())
        assertEquals(listOf(22L, 11L), feed.recent.map { it.cover.albumId })
        assertEquals("Album Artist", feed.recent.last().subtitle)
    }

    @Test fun recommendationsRespectReducedAlbumsAndArtistsWithoutHidingRecentHistory() {
        val first = track(1, 11, "A", "Game", 2025)
        val second = track(2, 22, "B", "Game", 2018)
        val third = track(3, 33, "C", "Game", 2019)
        val fourth = track(4, 44, "D", "Game", 2019)
        val catalog = HubCatalog(listOf(first, second, third, fourth))
        val feed = buildHomeFeed(catalog, listOf(first, second), emptyList(),
            reducedArtists = setOf("hubArtist:a"), reducedAlbums = setOf(second.hubAlbumRoute()),
            plays = starts(first, 8) + starts(second, 8), now = now)
        assertTrue(feed.featured.isEmpty())
        assertEquals(listOf(11L, 22L), feed.recent.map { it.cover.albumId })
        assertEquals(setOf(33L, 44L), feed.genres.single().albums.map { it.cover.albumId }.toSet())
    }

    @Test fun noHistoryNoRecommendationAndNoInventedPlayCountFromFavoritesOrLibrary() {
        val songs = (1L..20).map { track(it, it, "A", "Game") }
        val cold = buildHomeFeed(HubCatalog(songs), songs, songs, favorites = songs.mapTo(hashSetOf(), DeviceSong::id), now = now)
        assertTrue(cold.featured.isEmpty())
        assertTrue(feed(songs, starts(songs.first(), 20, 30 * day)).featured.isEmpty())
        assertTrue(feed(songs, starts(songs.first(), 2)).featured.isEmpty())
        val single = feed(listOf(songs.first()), starts(songs.first(), 10))
        assertTrue(single.featured.isEmpty())
    }

    @Test fun concentratedListeningYieldsOneStationNotArbitraryCollectionsOrUnrelatedArtists() {
        val a = track(1, 11, "A", "Game")
        val b = track(2, 22, "A", "Game")
        val similar = track(3, 33, "B", "Game")
        val unrelated = (4L..20L).map { track(it, it + 100, "Other $it", "Jazz") }
        val list = listOf(a,b,similar) + unrelated
        val plays = starts(a, 8) + starts(unrelated.first(), 1)
        val card = feed(list, plays).featured.single() as HomeFeaturedCard.Radio
        assertEquals("A", card.artist.title)
        assertEquals(setOf(1L,2L,3L), card.mix.tracks.map { it.id }.toSet())
        assertEquals(listOf("B"), card.mix.related.map { it.title })
    }

    @Test fun broadRecentListeningYieldsACollectionAndDeduplicatesRelatedFrequentArtists() {
        val a = (1L..5).map { track(it, it, "A", "Game") }
        val b = (6L..9).map { track(it, it, "B", "Game") }
        val outsider = track(10, 10, "C", "Jazz")
        val songs = a + b + outsider
        val plays = (a+b).flatMap { starts(it, 2) }
        val featured = feed(songs, plays).featured
        val result = featured.first() as HomeFeaturedCard.Collection
        assertEquals(1, featured.filterIsInstance<HomeFeaturedCard.Radio>().size)
        assertEquals("A", featured.filterIsInstance<HomeFeaturedCard.Radio>().single().artist.title)
        assertEquals("A", result.artist.title)
        assertEquals((a+b).mapTo(hashSetOf(), DeviceSong::id), result.tracks.mapTo(hashSetOf(), DeviceSong::id))
        assertEquals(result.style, homeRecommendationStyle(homeRecommendationEntry(result.key, "Collection", result.tracks).route))
    }

    @Test fun reducedSongsRemainEligibleButRankLowerAndDoNotChangeFactualRails() {
        val marked = track(1, 11, "A", "Instrumental", 2025, added = 1000)
        val alternatives = (2L..9).map { track(it, it + 100, "A", "Instrumental", 2025) }
        val songs = listOf(marked) + alternatives
        val plays = starts(marked, 5) + alternatives.flatMap { starts(it, 2) }
        val normal = feed(songs, plays)
        val reduced = feed(songs, plays, setOf(marked.id))
        val normalList = normal.featured.filterIsInstance<HomeFeaturedCard.Collection>().single()
        val reducedList = reduced.featured.filterIsInstance<HomeFeaturedCard.Collection>().single()
        assertEquals(marked.id, normalList.tracks.first().id)
        assertNotEquals(marked.id, reducedList.tracks.first().id)
        assertTrue(reducedList.tracks.any { it.id == marked.id })
        assertEquals(normal.recent, reduced.recent)
        assertEquals(normal.latest, reduced.latest)
        assertEquals(normal.recentlyAdded, reduced.recentlyAdded)
    }

    @Test fun unknownMetadataDoesNotCreateFakeSimilarityAndRealCollaborationDoes() {
        val a = track(1, 11, "A").copy(artists = listOf("A","B"))
        val b = track(2, 22, "A")
        val c = track(3, 33, "B")
        val d = track(4, 44, "C", year = 2026)
        val catalog = HubCatalog(listOf(a,b,c,d))
        val anchor = catalog.artists.first { it.title == "A" }
        val pool = similarArtistPool(catalog, anchor)
        assertEquals(listOf("B"), pool.artists.map(HubGroup::title))
        assertEquals(setOf(1L,2L,3L), pool.tracks.mapTo(hashSetOf(), DeviceSong::id))
        val empty = buildHomeFeed(HubCatalog(emptyList()), emptyList(), emptyList())
        assertTrue(empty.featured.isEmpty())
        val unknowns = listOf(track(1, 11, "A"), track(2, 22, "B"))
        val feed = buildHomeFeed(HubCatalog(unknowns), emptyList(), emptyList())
        assertTrue(feed.genres.isEmpty())
        assertTrue(feed.decades.isEmpty())
        assertTrue(feed.latest.isEmpty())
        assertEquals(2, feed.recentlyAdded.size)
    }

    @Test fun tenOriginalTemplatesAreStableAndAllReachable() {
        assertEquals(10, HomeMixStyle.entries.size)
        assertEquals(HomeMixStyle.entries.toSet(), (0..100).map { homeDynamicStyle("hubArtist:artist$it") }.toSet())
        assertEquals(homeDynamicStyle("hubArtist:artist"), homeDynamicStyle("hubArtist:artist"))
    }
    @Test fun generatedCollectionTitlesFormatInBothLocales() {
        val resourceRoot = listOf(java.io.File("src/main/res"), java.io.File("app/src/main/res"))
            .first { it.isDirectory }
        for (directory in listOf("values", "values-zh-rCN")) {
            val doc = javax.xml.parsers.DocumentBuilderFactory.newInstance()
                .newDocumentBuilder().parse(java.io.File(resourceRoot, "$directory/strings.xml"))
            val nodes = doc.getElementsByTagName("string")
            val value = (0 until nodes.length).map { nodes.item(it) as org.w3c.dom.Element }
                .first { it.getAttribute("name") == "home_artist_collection" }.textContent
            assertTrue(String.format(java.util.Locale.ROOT, value, "HOYO-MiX").contains("HOYO-MiX"))
        }
    }
    @Test fun collectionCombinesDistinctListeningInterestsAndStationsRemainIndependent() {
        val pop = (1L..4L).map { track(it, 100 + it, "Pop A", "Pop") }
        val jazz = (5L..8L).map { track(it, 200 + it, "Jazz B", "Jazz") }
        val other = track(9, 309, "Other", "Rock")
        val songs = pop + jazz + other
        val sparse = starts(pop.first(), 4) + starts(jazz.first(), 4)
        val sparseCards = feed(songs, sparse).featured
        assertEquals(2, sparseCards.filterIsInstance<HomeFeaturedCard.Radio>().size)
        assertTrue(sparseCards.none { it is HomeFeaturedCard.Collection })
        val broad = (pop + jazz).flatMap { starts(it, 2) }
        val complete = feed(songs, broad).featured
        val collection = complete.first() as HomeFeaturedCard.Collection
        assertEquals("personal-mix", collection.key)
        assertEquals((pop + jazz).mapTo(hashSetOf(), DeviceSong::id), collection.tracks.mapTo(hashSetOf(), DeviceSong::id))
        val stations = complete.filterIsInstance<HomeFeaturedCard.Radio>()
        assertEquals(setOf("Pop A", "Jazz B"), stations.map { it.artist.title }.toSet())
        assertEquals(sparseCards.map { it.key }.toSet(), stations.map { it.key }.toSet())
        assertTrue(complete.drop(1).all { it is HomeFeaturedCard.Radio })
    }
    @Test fun personalRadioIsAnIndependentCrossInterestStationNotAnArtistCard() {
        val pop = (1L..8L).map { track(it, it, "Pop A", "Pop") }
        val jazz = (9L..16L).map { track(it, it, "Jazz B", "Jazz") }
        val other = track(17,17,"Other","Rock")
        val songs = pop + jazz + other
        val cards = feed(songs, (pop+jazz).flatMap { starts(it, 2) }).featured
        assertTrue(cards.first() is HomeFeaturedCard.Collection)
        val personal = cards.filterIsInstance<HomeFeaturedCard.RecommendationRadio>().single()
        assertEquals(PersonalRadioRoute, personal.mix.recommendationRoute)
        assertEquals((1L..16L).toSet(), personal.mix.tracks.map { it.id }.toSet())
        assertEquals(2, cards.filterIsInstance<HomeFeaturedCard.Radio>().size)
        assertTrue(cards.filterIsInstance<HomeFeaturedCard.Radio>().all { it.mix.recommendationRoute == null })
        val queue = artistRadioQueue(PlaybackQueue(), personal.mix, "Personal Station", kotlin.random.Random(2))
        assertTrue(queue.isRadio)
        assertNull(queue.source?.radioArtistRoute)
        assertEquals(PersonalRadioRoute, queue.source?.collectionRoute)
        assertTrue(queue.autoplayUpcoming.isEmpty())
        val record = recordHomeRecent(emptyList(), queue.current!!.id, queue.source)
        val restored = resolveHomeRecent(HubCatalog(songs), decodeHomeRecent(encodeHomeRecent(record), emptyList()))
            .single() as HomeRecentCard.Radio
        assertEquals(PersonalRadioRoute, restored.mix.recommendationRoute)
        assertEquals(personal.style, homeDynamicStyle(checkNotNull(restored.mix.recommendationRoute)))
        assertEquals(personal.mix.tracks.map { it.id }.toSet(), restored.mix.tracks.map { it.id }.toSet())
    }
}
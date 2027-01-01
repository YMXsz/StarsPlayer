package mx.starsplayer.music

import io.github.zennmn.lyrickt.LyricLine
import io.github.zennmn.lyrickt.LyricSong
import io.github.zennmn.lyrickt.LyricToken
import io.github.zennmn.lyrickt.LyricVoice
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class HubSearchResultsTest {
    @Test fun mergedAlbumAliasesInSearchHistoryResolveExactlyOneLazyListRow() {
        val first = DeviceSong(1L, "Track 1", listOf("Artist"), 0, 42, "Album",
            albumRouteAliases = setOf(42L, 99L, 100L), albumArtworkTrackId = 1L)
        val second = first.copy(id = 2L, title = "Track 2")
        val catalog = HubCatalog(listOf(first, second))
        val old = "hubAlbum:album:99"
        val otherOld = "hubAlbum:album:100"
        val canonical = "hubAlbum:album:42"
        val keys = listOf(old, "song:2", canonical, "hubArtist:artist", otherOld, "song:1", "unknown:missing")
        val resolved = resolveRecentSearchHits(keys, catalog)
        assertEquals(listOf(canonical, "song:2", "hubArtist:artist", "song:1"), resolved.map(HubSearchHit::key))
        assertEquals(resolved.map(HubSearchHit::key).distinct().size, resolved.size)
        assertEquals(listOf(canonical, "song:2", "hubArtist:artist", "song:1", "unknown:missing"),
            canonicalSearchHistory(keys, mapOf(old to canonical, otherOld to canonical)))
        assertEquals(listOf(canonical, "song:2", "hubArtist:artist", "song:1", "unknown:missing"),
            rememberSearchHit(keys, resolved.first()))
        assertEquals(listOf(canonical), rankHubSearch(catalog, "Album")
            .filtered(HubSearchFilter.Albums).map(HubSearchHit::key))
        // An old ID by itself still opens the current complete album.
        assertEquals(catalog.albums.single(), (resolveRecentSearchHits(listOf(old), catalog).single() as HubSearchHit.Group).entry)
    }

    @Test fun artistAlbumAndSongAreDistinctResults() {
        val a = DeviceSong(1L, "First Light", listOf("North Light"), 0, 101, "Light Album")
        val b = DeviceSong(2L, "Elsewhere", listOf("Second"), 0, 102, "Second")
        val result = rankHubSearch(HubCatalog(listOf(a, b)), "Light")
        assertEquals(3, result.hits.size)
        assertEquals(listOf(a), result.tracks)
        assertEquals(setOf("hubArtist:north light", "hubAlbum:album:101"),
            result.hits.filterIsInstance<HubSearchHit.Group>().mapTo(mutableSetOf()) { it.key })
        assertTrue(result.suggestions.contains("First Light"))
    }

    @Test fun sharedArtistAppearsAfterTwoMatchesIncludingCollaboration() {
        val a = DeviceSong(1L, "Title", listOf("Artist", "Guest"), 0, 10, "Album")
        val b = DeviceSong(2L, "Title (Instrumental)", listOf("ARTIST"), 0, 10, "Album")
        val c = DeviceSong(3L, "Title (Live)", listOf("Artist"), 0, 10, "Album")
        val catalog = HubCatalog(listOf(a, b, c))

        val result = rankHubSearch(catalog, "Title")
        assertEquals(listOf("song:1", "song:2", "hubArtist:artist", "song:3"), result.previewHits.map { it.key })
        assertEquals(listOf(a, b, c), result.tracks)
        assertEquals(listOf("hubArtist:artist"), result.filtered(HubSearchFilter.Artists).map { it.key })
        assertEquals(1, rankHubSearch(catalog, "Artist").hits.count { it.key == "hubArtist:artist" })
    }

    @Test fun tiesKeepCatalogOrderAndSuggestionsUseUniqueNames() {
        val songs = listOf(
            DeviceSong(40L, "Light One", listOf("Artist A"), 0, 40, "Album A"),
            DeviceSong(2L, "LIGHT ONE", listOf("Artist B"), 0, 2, "Album B"),
            DeviceSong(3L, "Late Light One", listOf("Artist C"), 0, 3, "Album C"),
            DeviceSong(4L, "Light Two", listOf("Artist D"), 0, 4, "Album D"),
            DeviceSong(5L, "Blue Light", listOf("Artist E"), 0, 5, "Album E"),
        )
        val results = rankHubSearch(HubCatalog(songs), "light")
        assertEquals(listOf(40L, 2L, 4L, 3L, 5L), results.tracks.map(DeviceSong::id))
        assertEquals(listOf("Light One", "Light Two", "Late Light One"), results.suggestions)
    }

    @Test fun repeatedCreditInOneSongDoesNotAddAnArtist() {
        val a = DeviceSong(1L, "Title", listOf("Artist", "artist"), 0, 10, "Album")
        val b = DeviceSong(2L, "Different song", listOf("Artist"), 0, 10, "Album")
        val result = rankHubSearch(HubCatalog(listOf(a, b)), "Title")
        assertEquals(listOf("song:1"), result.hits.map { it.key })
    }

    @Test fun lyricOnlyMatchesAndMetadataMatchesShareOneSongRow() {
        val a = DeviceSong(1L, "Moon", listOf("Artist"), 0, 10, "Album")
        val b = DeviceSong(2L, "Sunrise", listOf("Artist"), 0, 10, "Album")
        val catalog = HubCatalog(listOf(a, b))
        assertEquals(listOf(a), rankHubSearch(catalog, "moon").tracks)
        val result = rankHubSearch(catalog, "moon", mapOf(1L to "The moon rises", 2L to "Look at the moon"))
        assertEquals(listOf(a, b), result.tracks)
        assertEquals(listOf("hubArtist:artist"), result.filtered(HubSearchFilter.Artists).map { it.key })
        assertEquals(listOf("The moon rises", "Look at the moon"),
            result.hits.filterIsInstance<HubSearchHit.Song>().map { it.excerpt })
    }

    @Test fun confirmedSearchMatchesSeparatorsAndDiacriticsWithoutChangingPreview() = runBlocking {
        val song = DeviceSong(11L, "Caf\u00e9 Midnight", listOf("HOYO-MiX"), 0, 22, "Blue - Moon")
        val catalog = HubCatalog(listOf(song))
        val strict = rankHubSearch(catalog, "cafemid")
        assertTrue(strict.hits.isEmpty())
        assertEquals(listOf(song), expandConfirmedHubSearch(catalog, "cafemid", strict).tracks)

        val artist = expandConfirmedHubSearch(catalog, "hoyomix", rankHubSearch(catalog, "hoyomix"))
        assertEquals("HOYO-MiX", (artist.filtered(HubSearchFilter.Artists).single() as HubSearchHit.Group).entry.title)
        val album = expandConfirmedHubSearch(catalog, "bluemoon", rankHubSearch(catalog, "bluemoon"))
        assertEquals("Blue - Moon", (album.filtered(HubSearchFilter.Albums).single() as HubSearchHit.Group).entry.title)
    }

    @Test fun misspelledPreviewUsesTheCatalogSpellingBeforeSearchIsSubmitted() = runBlocking {
        val song = DeviceSong(11L, "Midnight", listOf("HOYO-MiX"), 0, 22, "Blue - Moon")
        val catalog = HubCatalog(listOf(song))
        assertTrue(rankHubSearch(catalog, "mdinigth").hits.isEmpty())
        assertEquals(listOf("Midnight"), fuzzyHubKeywordSuggestions(catalog, "midngiht", emptyList()))
        assertEquals(listOf("HOYO-MiX"), fuzzyHubKeywordSuggestions(catalog, "hoyomxi", emptyList()))
        assertEquals(listOf("Blue - Moon"), fuzzyHubKeywordSuggestions(catalog, "bluemoon", emptyList()))
        assertTrue(fuzzyHubKeywordSuggestions(HubCatalog(emptyList()), "hoyomxi", emptyList()).isEmpty())
        assertTrue(fuzzyHubKeywordSuggestions(catalog, "xyz", emptyList()).isEmpty())
    }

    @Test fun fuzzyPreviewFillsOnlyUnoccupiedSuggestionSlotsWithoutDuplicates() = runBlocking {
        val one = DeviceSong(1L, "Light", listOf("Band"), 0, 21, "Album")
        val two = DeviceSong(2L, "LIGHT", listOf("Band"), 0, 21, "Album")
        val three = DeviceSong(3L, "Stage Light", listOf("Band"), 0, 21, "Album")
        val catalog = HubCatalog(listOf(one, two, three))
        assertEquals(listOf("Light", "Stage Light"), fuzzyHubKeywordSuggestions(catalog, "lihgt", emptyList()))
        assertEquals(listOf("Stage Light"), fuzzyHubKeywordSuggestions(catalog, "lihgt", listOf("LIGHT", "Lights")))
        assertTrue(fuzzyHubKeywordSuggestions(catalog, "lihgt", listOf("Light", "Lights", "Lighting")).isEmpty())
    }

    @Test fun approximateHitsFollowDirectAndLyricMatchesWithoutDuplicatingThem() = runBlocking {
        val exact = DeviceSong(1L, "Midnight", listOf("Remote"), 0, 0, "")
        val fuzzy = DeviceSong(2L, "Live Mdinigth", listOf("Other"), 0, 0, "")
        val lyric = DeviceSong(3L, "Elsewhere", listOf("Singer"), 0, 0, "")
        val catalog = HubCatalog(listOf(fuzzy, lyric, exact))
        val strict = rankHubSearch(catalog, "Midnight", mapOf(3L to "We sing at midnight"))
        assertEquals(listOf(exact, lyric), strict.tracks)

        val confirmed = expandConfirmedHubSearch(catalog, "Midnight", strict)
        assertEquals(strict.hits, confirmed.hits.take(strict.hits.size))
        assertEquals(listOf(exact, lyric, fuzzy), confirmed.tracks)
        assertEquals("We sing at midnight", (confirmed.hits[1] as HubSearchHit.Song).excerpt)
        assertEquals(strict.suggestions, confirmed.suggestions)
    }

    @Test fun shortUnrelatedQueriesDoNotGenerateTypoMatches() = runBlocking {
        val song = DeviceSong(11L, "Moon", listOf("Artist"), 0, 22, "Album")
        val catalog = HubCatalog(listOf(song))
        val strict = rankHubSearch(catalog, "non")
        assertTrue(expandConfirmedHubSearch(catalog, "non", strict).hits.isEmpty())
    }

    @Test fun lyricIndexUsesDecodedPlainAndTimedTextWithoutMetadata() = runBlocking {
        val lrc = parsePlayerLyricsDocument("[ar:Not A Match]\n[00:01.20]风吹过海湾", 4000, true)!!
        assertEquals(listOf("风吹过海湾"), searchableLyricLines(lrc))
        assertNull(findLyricExcerpt(searchableLyricLines(lrc), "Not A Match"))
        val plain = parsePlayerLyricsDocument("青山仍在\n\nRivers continue", 0, true)!!
        assertEquals("Rivers continue", findLyricExcerpt(searchableLyricLines(plain), "rivers"))
        val ttml = parsePlayerLyricsDocument(
            """<tt xmlns="http://www.w3.org/ns/ttml"><body><div><p begin="00:00:01.000" end="00:00:03.000"><span begin="00:00:01.000" end="00:00:02.000">银</span><span begin="00:00:02.000" end="00:00:03.000">河</span></p></div></body></tt>""",
            3000, false,
        )!!
        assertEquals("银河", findLyricExcerpt(searchableLyricLines(ttml), "银河"))
        val multi = LyricSong(lines = listOf(LyricLine(0L, 100L,
            main = LyricVoice(tokens = listOf(LyricToken(1, 10, "Blue", true), LyricToken(10, 90, "sky")), translation = "蓝天"),
            background = LyricVoice(text = "Echo"),
        )))
        assertEquals(listOf("Blue sky", "蓝天", "Echo"), searchableLyricLines(multi))
    }

    @Test fun playerDocumentAndSearchUseOnlyTheSelectedTranslationLanguage() = runBlocking {
        val xml = """<tt xmlns:m="http://www.w3.org/ns/ttml#metadata"><body><p begin="1" end="2">Original
          <span m:role="x-translation" xml:lang="en">English</span>
          <span m:role="x-translation" xml:lang="zh-CN">Chinese</span>
          <span m:role="x-roman">Reading</span></p></body></tt>"""
        val en = parsePlayerLyricsDocument(xml, 2000, false, "en")!!
        val zh = parsePlayerLyricsDocument(xml, 2000, false, "zh-Hans")!!
        val ja = parsePlayerLyricsDocument(xml, 2000, false, "ja")!!
        assertTrue(searchableLyricLines(en).contains("English"))
        assertFalse(searchableLyricLines(en).contains("Chinese"))
        assertTrue(searchableLyricLines(zh).contains("Chinese"))
        assertFalse(searchableLyricLines(zh).contains("English"))
        assertEquals("", ja.lines.single().main.translation)
        assertEquals("Reading", ja.lines.single().main.pronunciation)
    }
    @Test fun excerptKeepsTheMatchInLongLines() {
        val excerpt = findLyricExcerpt(listOf("夜".repeat(120) + "烟火" + "风".repeat(120)), "烟火").orEmpty()
        assertTrue(excerpt.startsWith("…"))
        assertTrue(excerpt.endsWith("…"))
        assertTrue(excerpt.contains("烟火"))
        assertTrue(excerpt.length < 100)
    }

    @Test fun refreshedLyricsDoNotChangeLiteralOrderOrKeywordSuggestions() {
        val titleMatch = DeviceSong(1, "Moonlit", listOf("Shared"), 1000, 1, "A")
        val earlierLyricOnly = DeviceSong(2, "Dream", listOf("Shared"), 1000, 2, "B")
        val laterLyricOnly = DeviceSong(3, "Ocean", listOf("Other"), 1000, 3, "C")
        val ranked = rankHubLiteralSearch(HubCatalog(listOf(earlierLyricOnly, laterLyricOnly, titleMatch)), "moon")
        val first = ranked.withLyrics(linkedMapOf(3L to "moon 3", 1L to "moon 1", 2L to "moon 2"))
        assertEquals(listOf(1L, 2L, 3L), first.tracks.map(DeviceSong::id))
        assertEquals(listOf("song:1", "song:2", "hubArtist:shared", "song:3"), first.hits.map(HubSearchHit::key))
        assertEquals(listOf("moon 1", "moon 2", "moon 3"), first.hits.filterIsInstance<HubSearchHit.Song>().map { it.excerpt })
        val second = ranked.withLyrics(mapOf(2L to "new excerpt", 99L to "not in this scope"))
        assertEquals(first.suggestions, second.suggestions)
        assertEquals(listOf(null, "new excerpt"), second.hits.filterIsInstance<HubSearchHit.Song>().map { it.excerpt })
        assertEquals(listOf(titleMatch), ranked.withoutLyrics.tracks)
        assertEquals(ranked.withoutLyrics, ranked.withLyrics(emptyMap()))
    }

    @Test fun blankSearchDoesNotPublishLyricsWithoutAMatchingQuery() {
        val song = DeviceSong(1, "Dream", listOf("Artist"), 1000, 1, "Album")
        assertTrue(rankHubLiteralSearch(HubCatalog(listOf(song)), "  ").withLyrics(mapOf(1L to "moon")).hits.isEmpty())
    }
    @Test fun searchScrollIdentityChangesOnlyWithResultCriteria() {
        val first = searchResultScrollKey("HOYO", false, true, HubSearchFilter.Best)
        assertEquals(first, searchResultScrollKey("HOYO", false, true, HubSearchFilter.Best))
        assertNotEquals(first, searchResultScrollKey("HOYO", true, true, HubSearchFilter.Best))
        assertNotEquals(first, searchResultScrollKey("HOYO", false, false, HubSearchFilter.Best))
        assertNotEquals(first, searchResultScrollKey("HOYO-MiX", false, true, HubSearchFilter.Best))
        assertNotEquals(first, searchResultScrollKey("HOYO", false, true, HubSearchFilter.entries.last()))
    }

    @Test fun inlineAndTrailingTimecodesNeverLeakIntoLyricSearch() = runBlocking {
        val lineEnd = parsePlayerLyricsDocument("[00:01.125]Blue sky[00:02.500]", 5000, true)!!
        assertEquals("Line", lineEnd.timing)
        assertEquals("Blue sky", findLyricExcerpt(searchableLyricLines(lineEnd), "sky"))
        val enhanced = parsePlayerLyricsDocument("[00:01]Blue [00:02.250]sky<00:03.122>", 5000, true)!!
        assertEquals("Word", enhanced.timing)
        assertEquals("Blue sky", findLyricExcerpt(searchableLyricLines(enhanced), "blue sky"))
        val angleOnly = parsePlayerLyricsDocument("<00:01.000>Blue <00:02.000>sky<00:03.000>", 5000, true)!!
        assertEquals("Blue sky", findLyricExcerpt(searchableLyricLines(angleOnly), "sky"))
        // Old persisted index bodies may still be queried during the rebuild.
        assertEquals("Blue sky", findLyricExcerpt(listOf("Blue [03:03.115]sky<03:04.009>"), "blue sky"))
        assertNull(findLyricExcerpt(listOf("Blue [03:03.115]sky"), "03:03"))
    }
}

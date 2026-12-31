package mx.starsplayer.music

import io.github.zennmn.lyrickt.LyricSong
import java.io.File
import java.util.Locale

internal sealed interface HubSearchHit {
    val key: String

    data class Song(val track: DeviceSong, val excerpt: String?) : HubSearchHit {
        override val key get() = "song:" + track.id
    }

    data class Group(val entry: HubGroup, val isArtist: Boolean) : HubSearchHit {
        override val key get() = entry.route
    }
}

internal fun canonicalSearchHistory(keys: List<String>, aliases: Map<String, String>): List<String> =
    keys.map { aliases[it] ?: it }.distinct().take(20)

internal fun rememberSearchHit(previous: List<String>, hit: HubSearchHit): List<String> {
    val aliases = if (hit is HubSearchHit.Group && !hit.isArtist)
        hit.entry.cover.albumRouteAliases.mapTo(hashSetOf()) { "hubAlbum:album:$it" }
    else emptySet()
    return (listOf(hit.key) + previous.filterNot { it == hit.key || it in aliases }).distinct().take(20)
}

internal fun resolveRecentSearchHits(keys: List<String>, catalog: HubCatalog): List<HubSearchHit> =
    keys.distinct().mapNotNull { key ->
        if (key.startsWith("song:")) {
            key.removePrefix("song:").toLongOrNull()?.let(catalog.byId::get)?.let { HubSearchHit.Song(it, null) }
        } else {
            catalog.groups[key]?.let { HubSearchHit.Group(it, it.route.startsWith("hubArtist:")) }
        }
    // Old and new album IDs can both point to the same canonical HubGroup.
    // Deduplicate the resolved row key, not just the stored lookup string.
    }.distinctBy(HubSearchHit::key)

internal fun searchResultScrollKey(query: String, inLibrary: Boolean, submitted: Boolean, filter: HubSearchFilter): String =
    "$inLibrary:$submitted:${filter.name}:$query"

internal enum class HubSearchFilter(val label: Int) {
    Best(R.string.hub_best_results),
    Artists(R.string.library_artists),
    Albums(R.string.library_albums),
    Songs(R.string.library_songs),
}

internal data class HubSearchResults(val hits: List<HubSearchHit>, val suggestions: List<String>) {
    val tracks = hits.mapNotNull { (it as? HubSearchHit.Song)?.track }
    val previewHits get() = hits.take(5)

    fun filtered(filter: HubSearchFilter): List<HubSearchHit> = when (filter) {
        HubSearchFilter.Best -> hits
        HubSearchFilter.Artists -> hits.filter { it is HubSearchHit.Group && it.isArtist }
        HubSearchFilter.Albums -> hits.filter { it is HubSearchHit.Group && !it.isArtist }
        HubSearchFilter.Songs -> hits.filterIsInstance<HubSearchHit.Song>()
    }
}

private val searchWhitespace = Regex("\\s+")

internal fun String.searchTerms(): List<String> = trim().takeIf { it.isNotEmpty() }?.split(searchWhitespace).orEmpty()

internal fun rankHubSearch(catalog: HubCatalog, query: String, lyricMatches: Map<Long, String> = emptyMap()): HubSearchResults =
    rankHubLiteralSearch(catalog, query).withLyrics(lyricMatches)

internal class HubLiteralRanking(
    private val catalog: HubCatalog,
    private val rankedHits: List<HubSearchHit>,
    private val suggestions: List<String>,
    private val hasQuery: Boolean = true,
) {
    val withoutLyrics = HubSearchResults(withRelatedSearchArtists(rankedHits, catalog), suggestions)

    fun withLyrics(excerpts: Map<Long, String>): HubSearchResults {
        if (!hasQuery || excerpts.isEmpty()) return withoutLyrics
        val lyricOnly = excerpts.keys.toMutableSet()
        val combined = buildList {
            for (hit in rankedHits) {
                val excerpt = (hit as? HubSearchHit.Song)?.let { excerpts[it.track.id] }
                if (hit is HubSearchHit.Song && excerpt != null) {
                    lyricOnly.remove(hit.track.id)
                    add(hit.copy(excerpt = excerpt))
                } else add(hit)
            }
            if (lyricOnly.isNotEmpty()) {
                // The old final bucket used catalog order, not the index's map iteration order.
                for (song in catalog.songs) {
                    if (song.id in lyricOnly) add(HubSearchHit.Song(song, excerpts[song.id]))
                }
            }
        }
        // Artist insertion must see the combined song order, including later lyric-only hits.
        return HubSearchResults(withRelatedSearchArtists(combined, catalog), suggestions)
    }
}

internal fun rankHubLiteralSearch(catalog: HubCatalog, query: String): HubLiteralRanking {
    val terms = query.searchTerms()
    if (terms.isEmpty()) return HubLiteralRanking(catalog, emptyList(), emptyList(), hasQuery = false)
    val whole = query.trim()
    fun rankName(name: String): Int = when {
        name.equals(whole, ignoreCase = true) -> 0
        name.startsWith(whole, ignoreCase = true) -> 1
        terms.all { name.contains(it, ignoreCase = true) } -> 2
        else -> Int.MAX_VALUE
    }
    // Scores are small and fixed. Buckets preserve catalog order for ties without
    // allocating a Pair for every hit or sorting the whole result on each keystroke.
    val ranked = arrayOfNulls<ArrayList<HubSearchHit>>(12)
    fun addHit(rank: Int, hit: HubSearchHit) {
        val bucket = ranked[rank] ?: ArrayList<HubSearchHit>().also { ranked[rank] = it }
        bucket.add(hit)
    }
    val prefixSuggestions = LinkedHashMap<String, String>(4)
    val containsSuggestions = LinkedHashMap<String, String>(4)
    fun suggest(name: String, rank: Int) {
        val bucket = when (rank) {
            1 -> prefixSuggestions
            2 -> containsSuggestions
            else -> return
        }
        // Only three unique suggestions can ever be displayed. Three per tier is
        // sufficient even if the tiers contain the same names.
        if (bucket.size < 3) bucket.putIfAbsent(name.lowercase(Locale.ROOT), name)
    }
    fun groupMatch(group: HubGroup, artist: Boolean) {
        val nameRank = rankName(group.title)
        val rank = if (nameRank == Int.MAX_VALUE && !artist && terms.all {
            group.title.contains(it, ignoreCase = true) || group.tracks.any { track -> track.artist.contains(it, ignoreCase = true) }
        }) 3 else nameRank
        if (rank != Int.MAX_VALUE) addHit(rank * 3 + if (artist) 0 else 1, HubSearchHit.Group(group, artist))
        suggest(group.title, nameRank)
    }
    for (artist in catalog.artists) groupMatch(artist, true)
    for (album in catalog.albums) groupMatch(album, false)
    for (song in catalog.songs) {
        val titleRank = rankName(song.title)
        val metadataMatch = titleRank != Int.MAX_VALUE || terms.all { term ->
            song.title.contains(term, ignoreCase = true) ||
                song.artist.contains(term, ignoreCase = true) || song.album.contains(term, ignoreCase = true)
        }
        if (!metadataMatch) continue
        val rank = if (titleRank != Int.MAX_VALUE) titleRank * 3 + 2 else 11
        addHit(rank, HubSearchHit.Song(song, excerpt = null))
        suggest(song.title, titleRank)
    }
    val hits = buildList {
        for (bucket in ranked) if (bucket != null) addAll(bucket)
    }
    val suggestions = buildList(3) {
        addAll(prefixSuggestions.values)
        for ((key, name) in containsSuggestions) {
            if (size == 3) break
            if (key !in prefixSuggestions) add(name)
        }
    }
    return HubLiteralRanking(catalog, hits, suggestions)
}

internal fun withRelatedSearchArtists(hits: List<HubSearchHit>, catalog: HubCatalog): List<HubSearchHit> {
    val included = hits.filterIsInstance<HubSearchHit.Group>().mapTo(HashSet(), HubSearchHit.Group::key)
    val firstTrackByArtist = HashMap<String, Long>()
    return buildList {
        for (hit in hits) {
            add(hit)
            if (hit !is HubSearchHit.Song) continue
            for (artist in hit.track.indexedArtists) {
                val route = "hubArtist:" + artist.lowercase(Locale.ROOT)
                if (route in included) continue
                val group = catalog.groups[route] ?: continue
                val firstTrack = firstTrackByArtist.putIfAbsent(route, hit.track.id)
                if (firstTrack != null && firstTrack != hit.track.id) {
                    // Insert after the second matching song without reordering song results.
                    add(HubSearchHit.Group(group, isArtist = true))
                    included.add(route)
                }
            }
        }
    }
}

internal fun searchableLyricLines(song: LyricSong): List<String> = buildList {
    for (line in song.lines) {
        for (voice in listOf(line.main, line.background)) {
            val sung = voice.text.ifBlank { buildString {
                voice.tokens.forEach { token ->
                    append(token.text)
                    if (token.spaceAfter) append(' ')
                }
            } }
            for (text in listOf(sung, voice.translation)) {
                text.lineSequence().map { stripPlayerLyricTimestamps(it).trim().replace(searchWhitespace, " ") }
                    .filter(String::isNotEmpty).forEach(::add)
            }
        }
    }
}.distinct()

internal fun findLyricExcerpt(lines: List<String>, query: String): String? {
    val terms = query.searchTerms()
    if (terms.isEmpty()) return null
    val phrase = query.trim().replace(searchWhitespace, " ")
    val cleanLines = lines.map(::stripPlayerLyricTimestamps)
    val line = cleanLines.firstOrNull { it.contains(phrase, ignoreCase = true) }
        ?: cleanLines.firstOrNull { text -> terms.all { text.contains(it, ignoreCase = true) } }
        ?: return null
    if (line.length <= 90) return line
    val match = line.indexOf(phrase, ignoreCase = true).takeIf { it >= 0 }
        ?: line.indexOf(terms.first(), ignoreCase = true).coerceAtLeast(0)
    var start = (match - 20).coerceAtLeast(0)
    if (start > 0 && line[start].isLowSurrogate()) start--
    var end = (start + 90).coerceAtMost(line.length)
    if (end < line.length && line[end].isLowSurrogate()) end++
    return (if (start > 0) "…" else "") + line.substring(start, end) + if (end < line.length) "…" else ""
}

/** Reuse a case-insensitive directory listing while resolving same-name sidecars in one scan. */
internal class SearchLyricNeighbors {
    private val directories = object : LinkedHashMap<File, Map<String, List<String>>>(16, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<File, Map<String, List<String>>>?) = size > 16
    }
    fun names(parent: File, exact: String): List<String> {
        val entries = directories.getOrPut(parent) { parent.list().orEmpty().groupBy { it.lowercase(Locale.ROOT) } }
        return entries[exact.lowercase(Locale.ROOT)].orEmpty()
    }
}

package mx.starsplayer.music

import java.text.Normalizer
import java.util.Locale
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Extend a confirmed search without perturbing any exact, metadata, or lyric
 * hit already shown by the strict search.
 */
internal suspend fun expandConfirmedHubSearch(
    catalog: HubCatalog,
    query: String,
    strict: HubSearchResults,
): HubSearchResults {
    val matcher = FuzzyMetadataMatcher(query)
    val context = currentCoroutineContext()
    val seen = strict.hits.mapTo(HashSet(), HubSearchHit::key)
    val extra = ArrayList<Pair<Int, HubSearchHit>>()

    fun groupMatch(group: HubGroup, isArtist: Boolean) {
        context.ensureActive()
        if (group.route in seen) return
        val rank = if (isArtist) matcher.rank(group.title)
            else minOf(matcher.rank(group.title), matcher.rank(group.subtitle).withMetadataPenalty())
        if (rank != NoFuzzyMatch) extra += rank to HubSearchHit.Group(group, isArtist)
    }
    catalog.artists.forEach { groupMatch(it, true) }
    catalog.albums.forEach { groupMatch(it, false) }
    for (song in catalog.songs) {
        context.ensureActive()
        val key = "song:" + song.id
        if (key in seen) continue
        val rank = minOf(
            matcher.rank(song.title),
            matcher.rank(song.artist).withMetadataPenalty(),
            matcher.rank(song.album).withMetadataPenalty(),
        )
        if (rank != NoFuzzyMatch) extra += rank to HubSearchHit.Song(song, null)
    }
    if (extra.isEmpty()) return strict
    val hits = strict.hits + extra.sortedBy { it.first }.map { it.second }
    return strict.copy(hits = withRelatedSearchArtists(hits, catalog))
}

/** Suggest real catalog names, not an inferred spelling or a related song's label. */
internal suspend fun fuzzyHubKeywordSuggestions(
    catalog: HubCatalog,
    query: String,
    directSuggestions: List<String>,
): List<String> {
    val input = query.trim()
    val slots = 3 - directSuggestions.size
    if (input.isEmpty() || slots <= 0) return emptyList()
    val matcher = FuzzyMetadataMatcher(input)
    val context = currentCoroutineContext()
    val direct = directSuggestions.mapTo(HashSet()) { it.lowercase(Locale.ROOT) }
    val best = ArrayList<Triple<Int, String, String>>(slots)
    fun consider(name: String) {
        context.ensureActive()
        // Ordinary literal matches belong to the existing exact preview.
        if (name.contains(input, ignoreCase = true)) return
        val rank = matcher.rank(name)
        if (rank == NoFuzzyMatch || (best.size == slots && rank >= best.last().first)) return
        val key = name.lowercase(Locale.ROOT)
        if (key in direct || best.any { it.second == key }) return
        val index = best.indexOfFirst { rank < it.first }.let { if (it < 0) best.size else it }
        best.add(index, Triple(rank, key, name))
        if (best.size > slots) best.removeAt(best.lastIndex)
    }
    catalog.artists.forEach { consider(it.title) }
    catalog.albums.forEach { consider(it.title) }
    catalog.songs.forEach { consider(it.title) }
    return best.map { it.third }
}

private const val NoFuzzyMatch = Int.MAX_VALUE

private fun Int.withMetadataPenalty(): Int = if (this == NoFuzzyMatch) this else this + 3

/** Unicode-normalized compact matching followed by a bounded OSA substring distance. */
private class FuzzyMetadataMatcher(query: String) {
    private val needle = foldSearchName(query)
    private val limit = when (needle.length) {
        in 4..7 -> 1
        in 8..14 -> 2
        in 15..64 -> 3
        else -> 0
    }
    private val columns = Array(3) { IntArray(if (limit == 0) 0 else needle.length + 1) }
    private val memo = HashMap<String, Int>()

    fun rank(name: String): Int {
        if (needle.isEmpty() || name.isBlank()) return NoFuzzyMatch
        return memo.getOrPut(name) {
            val text = foldSearchName(name)
            when {
                text == needle -> 0
                text.startsWith(needle) -> 4
                text.contains(needle) -> 8
                limit == 0 || text.length < needle.length - limit -> NoFuzzyMatch
                else -> approximateRank(text)
            }
        }
    }

    private fun approximateRank(text: String): Int {
        var older = columns[0]
        var previous = columns[1]
        var current = columns[2]
        for (i in previous.indices) previous[i] = i
        var best = limit + 1
        for (j in text.indices) {
            current[0] = 0 // Match any contiguous substring, not only the start of the title.
            val letter = text[j]
            for (i in 1..needle.length) {
                val substitution = if (needle[i - 1] == letter) 0 else 1
                var distance = minOf(previous[i] + 1, current[i - 1] + 1, previous[i - 1] + substitution)
                if (j > 0 && i > 1 && needle[i - 1] == text[j - 1] && needle[i - 2] == letter) {
                    distance = minOf(distance, older[i - 2] + 1)
                }
                current[i] = distance
            }
            best = minOf(best, current[needle.length])
            if (best == 1) break
            val reusable = older
            older = previous
            previous = current
            current = reusable
        }
        return if (best <= limit) 12 + best * 4 else NoFuzzyMatch
    }
}

private fun foldSearchName(value: String): String {
    val normalized = Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFKD)
    return buildString(normalized.length) {
        var index = 0
        while (index < normalized.length) {
            val codePoint = normalized.codePointAt(index)
            if (Character.isLetterOrDigit(codePoint)) appendCodePoint(codePoint)
            index += Character.charCount(codePoint)
        }
    }
}
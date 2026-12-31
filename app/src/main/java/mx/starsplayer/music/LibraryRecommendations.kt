package mx.starsplayer.music

import java.util.Base64
import java.text.Collator
import java.util.Locale

private const val RecommendationPrefix = "libraryRecommendation:"
internal fun isLibraryRecommendationRoute(route: String) = route.startsWith(RecommendationPrefix)
internal fun libraryRecommendationSource(route: String) = route.removePrefix(RecommendationPrefix).takeIf { isLibraryRecommendationRoute(route) }
internal fun libraryRecommendationRoute(source: String) = RecommendationPrefix + source

internal data class SavedRecommendation(
    val source: String, val title: String, val subtitle: String, val tracks: List<Long>,
    val added: Long, val updated: Long = added, val lastPlayed: Long = 0, val favorite: Boolean = false,
) {
    val route get() = libraryRecommendationRoute(source)
    fun entry(catalog: HubCatalog): DiscoveryEntry = DiscoveryEntry(route, title, subtitle = subtitle,
        kind = DiscoveryKind.SmartPlaylist, tracks = tracks.mapNotNull(catalog.byId::get),
        sourceTime = updated, created = added, updatedAt = updated, isNew = updated == added)
}

private fun encodeRec(value: String) = Base64.getUrlEncoder().withoutPadding().encodeToString(value.toByteArray(Charsets.UTF_8))
private fun decodeRec(value: String) = String(Base64.getUrlDecoder().decode(value), Charsets.UTF_8)

internal fun encodeSavedRecommendations(entries: List<SavedRecommendation>): String =
    entries.joinToString("\n") { r -> listOf(encodeRec(r.source), encodeRec(r.title), encodeRec(r.subtitle),
        r.tracks.joinToString(","), r.added, r.updated, r.lastPlayed, if (r.favorite) 1 else 0).joinToString("\t") }

internal fun decodeSavedRecommendations(raw: String?): List<SavedRecommendation> = raw.orEmpty().lineSequence().mapNotNull { line ->
    val p = line.split('\t')
    if (p.size != 8) null else runCatching {
        SavedRecommendation(decodeRec(p[0]), decodeRec(p[1]), decodeRec(p[2]),
            p[3].split(',').mapNotNull(String::toLongOrNull).distinct(),
            p[4].toLong(), p[5].toLong(), p[6].toLong(), p[7] == "1")
    }.getOrNull()
}.distinctBy(SavedRecommendation::source).toList()

/** A recommendation is not a manually created playlist. Its explicit addition captures
 * membership, while individual track IDs still use the regular library store. */
internal fun saveRecommendation(entries: List<SavedRecommendation>, source: String, title: String,
    subtitle: String, ids: List<Long>, now: Long): List<SavedRecommendation> {
    if (ids.isEmpty()) return entries
    val tracks = ids.distinct()
    val old = entries.firstOrNull { it.source == source }
    if (old != null && old.tracks == tracks && old.title == title && old.subtitle == subtitle) return entries
    val next = old?.copy(title = title, subtitle = subtitle, tracks = tracks, updated = now)
        ?: SavedRecommendation(source, title, subtitle, tracks, now)
    return listOf(next) + entries.filterNot { it.source == source }
}

internal fun orderedRecommendations(entries: List<SavedRecommendation>, filter: LibraryFilter,
    order: LibrarySortOrder, locale: Locale): List<SavedRecommendation> {
    val byTitle = compareBy<SavedRecommendation, String>(Collator.getInstance(locale), SavedRecommendation::title)
    val comparator = when (order.option) {
        LibrarySort.Title -> byTitle
        LibrarySort.Added -> compareByDescending<SavedRecommendation>(SavedRecommendation::added).then(byTitle)
        LibrarySort.Updated -> compareByDescending<SavedRecommendation>(SavedRecommendation::updated).then(byTitle)
        LibrarySort.LastPlayed -> compareByDescending<SavedRecommendation>(SavedRecommendation::lastPlayed).then(byTitle)
        else -> byTitle
    }
    return order.applyTo(entries.filter { filter == LibraryFilter.All || it.favorite }.sortedWith(comparator))
}

/** Keep a user's same-name playlist intact when saving a generated collection. */
internal fun uniqueDiscoveryPlaylistName(title: String, existing: List<String>): String {
    val base = title.trim().ifBlank { "Stars Player" }
    var candidate = base.take(80)
    var number = 2
    while (existing.any { it.equals(candidate, ignoreCase = true) }) {
        val suffix = " (${number++})"
        candidate = base.take(80 - suffix.length) + suffix
    }
    return candidate
}
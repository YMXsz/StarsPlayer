package mx.starsplayer.music

import java.text.Normalizer
import java.util.Locale

internal data class HubGenre(val route: String, val title: String, val cover: DeviceSong, val tracks: List<DeviceSong>)

// Media providers expose the embedded tag as text; common multi-genre exports
// use NUL, slash, or the same delimiters used in the local catalog here.
private val genreBreaks = Regex("[\\u0000;/／,，；、|\\r\\n]+")
private val compoundGenre = Regex("(?i)hip[ -]?hop\\s*[/／]\\s*rap|r&b\\s*[/／]\\s*soul|嘻哈\\s*[/／]\\s*说唱|嘻哈\\s*[/／]\\s*說唱")
private val spaceInGenre = Regex("\\s+")
private val missingGenre = setOf("<unknown>", "unknown", "other", "未分类", "未知", "其他", "其它")

internal fun splitHubGenreTags(raw: String): List<String> = genreBreaks
    .split(compoundGenre.replace(Normalizer.normalize(raw, Normalizer.Form.NFKC)) { it.value.replace('/', '⁄') })
    .asSequence()
    .map { it.trim().replace(spaceInGenre, " ").replace('⁄', '/') }
    .filter { it.isNotEmpty() && it.length <= 80 && it.lowercase(Locale.ROOT) !in missingGenre }
    .distinctBy { it.lowercase(Locale.ROOT) }
    .toList()

internal fun groupHubGenres(newest: List<DeviceSong>): List<HubGenre> {
    val byGenre = linkedMapOf<String, Pair<String, MutableList<DeviceSong>>>()
    for (song in newest) {
        for (tag in splitHubGenreTags(song.genre)) {
            val key = tag.replace("/", " / ").replace(spaceInGenre, " ").lowercase(Locale.ROOT)
            val tracks = byGenre.getOrPut(key) { tag to arrayListOf() }.second
            if (tracks.lastOrNull()?.id != song.id) tracks.add(song)
        }
    }
    return byGenre.map { (key, entry) ->
        val (title, tracks) = entry
        HubGenre("hubGenre:" + key, title, tracks.firstOrNull { it.albumId > 0L } ?: tracks.first(), tracks)
    }.sortedWith(compareByDescending<HubGenre> { it.tracks.size }.thenBy { it.title.lowercase(Locale.ROOT) })
}
// Fixed template slots. Only real catalog genres occupy them; the template
// has a background of its own, independent of a cover request or decode.
internal data class SearchGenreSlot(
    val route: String,
    val title: String,
    val albumId: Long,
    val toneArgb: Long,
)

private val SearchGenreSlotColors = longArrayOf(
    0xFFFF2450, 0xFFAE4CD3, 0xFF5553CE, 0xFFFFCC00,
    0xFF35C655, 0xFF2EABD9, 0xFFFF9700, 0xFF087CFA,
    0xFFFF3931, 0xFF2EACBB,
)

internal fun buildSearchGenreSlots(genres: List<HubGenre>): List<SearchGenreSlot> =
    genres.asSequence().filter { it.tracks.isNotEmpty() }.distinctBy(HubGenre::route)
        .mapIndexed { index, genre ->
            SearchGenreSlot(genre.route, genre.title, genre.cover.albumId,
                SearchGenreSlotColors[index % SearchGenreSlotColors.size])
        }.toList()

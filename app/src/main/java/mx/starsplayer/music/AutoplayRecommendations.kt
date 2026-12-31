package mx.starsplayer.music

import java.util.Locale
import kotlin.math.sqrt

internal const val AutoplayLimit = 10

// A negative preference is a finite ranking penalty, never an exclusion.
internal const val ReducedSongWeight = .30
internal fun recommendationSongWeight(id: Long, reducedSongs: Set<Long>): Double =
    if (id in reducedSongs) ReducedSongWeight else 1.0

internal fun preferUnreducedSongs(tracks: List<DeviceSong>, reducedSongs: Set<Long>): List<DeviceSong> =
    if (reducedSongs.isEmpty()) tracks else tracks.sortedBy { it.id in reducedSongs }

// Local metadata-based similarity. Prioritize style/genre and artist credits, then
// album/composer and soundtrack context. Never fetch or modify audio files.
internal fun recommendAutoplay(
    seeds: List<DeviceSong>,
    current: DeviceSong,
    history: List<DeviceSong>,
    catalog: List<DeviceSong>,
    excluded: Set<Long>,
    limit: Int,
    retained: List<DeviceSong> = emptyList(),
    reducedSongs: Set<Long> = emptySet(),
): List<DeviceSong> {
    if (limit <= 0) return emptyList()
    fun norm(value: String) = value.trim().lowercase(Locale.ROOT)
    fun tags(value: String) = value.split(';', '/', ',', '、', '，').map(::norm).filter(String::isNotBlank)
    fun style(song: DeviceSong): Set<String> {
        val text = norm(song.genre + " " + song.album + " " + song.title)
        return buildSet {
            if (listOf("原声", "soundtrack", " ost", "主题曲", "插曲", "片尾曲", "影视", "游戏", "配乐").any(text::contains)) add("soundtrack")
            if (listOf("古风", "国风", "中国风", "chinese traditional").any(text::contains)) add("traditional")
            if (listOf("纯音乐", "instrumental", "伴奏", "配乐", "纯享").any(text::contains)) add("instrumental")
        }
    }
    val weights = mutableMapOf<String, Double>()
    fun features(song: DeviceSong): Map<String, Double> = buildMap {
        tags(song.genre).forEach { put("genre:$it", 8.0) }
        song.indexedArtists.map(::norm).filter(String::isNotBlank).forEach { put("artist:$it", 5.0) }
        tags(song.albumArtist).filterNot { it in setOf("various artists", "群星", "众艺人", "眾藝人") }.forEach { put("albumArtist:$it", 3.0) }
        tags(song.composer).forEach { put("composer:$it", 2.5) }
        if (!song.albumTitleMissing && song.album.isNotBlank()) put("album:${norm(song.album)}", 4.0)
        style(song).forEach { put("style:$it", 4.0) }
    }
    val profile = (seeds.distinctBy(DeviceSong::id).takeLast(100) + current)
    profile.forEach { song -> features(song).forEach { (key, weight) ->
        weights[key] = (weights[key] ?: 0.0) + weight * (if (song.id == current.id) 2.0 else 1.0) * recommendationSongWeight(song.id, reducedSongs)
    } }
    val recent = (history.takeLast(30) + seeds.takeLast(30)).mapIndexed { index, song -> song.id to index }.toMap()
    val old = seeds.mapTo(hashSetOf(), DeviceSong::id)
    val candidates = catalog.asSequence().distinctBy(DeviceSong::id).filterNot { it.id in excluded }.map { song ->
        val similarity = features(song).entries.sumOf { (key, weight) ->
            sqrt((weights[key] ?: 0.0) * weight)
        }
        val era = if (song.year > 0 && current.year > 0) (1.0 - kotlin.math.abs(song.year - current.year) / 15.0).coerceAtLeast(0.0) else 0.0
        val lastPlayed = recent[song.id] ?: -1
        val recentPenalty = if (lastPlayed >= 0) 2.0 + 4.0 * (lastPlayed + 1) / recent.size.coerceAtLeast(1) else 0.0
        val preference = recommendationSongWeight(song.id, reducedSongs)
        song to (similarity * preference + era - recentPenalty -
            (if (song.id in old) 20.0 else 0.0) - (1.0 - preference) * 10.0)
    }.toMutableList()

    // Interleave albums and artists, rather than recommending an entire alternate
    // album or many alternate mixes of the same recording consecutively.
    val result = mutableListOf<DeviceSong>()
    val albumCounts = mutableMapOf<String, Int>()
    val titleCounts = mutableMapOf<String, Int>()
    val artistCounts = mutableMapOf<String, Int>()
    fun albumKey(song: DeviceSong) = if (song.albumTitleMissing) "" else norm(song.album)
    fun titleKey(song: DeviceSong) = norm(song.title.substringBefore('(').substringBefore('（'))
    fun record(song: DeviceSong) {
        val album = albumKey(song)
        if (album.isNotBlank()) albumCounts[album] = (albumCounts[album] ?: 0) + 1
        val title = titleKey(song)
        titleCounts[title] = (titleCounts[title] ?: 0) + 1
        song.indexedArtists.map(::norm).forEach { artistCounts[it] = (artistCounts[it] ?: 0) + 1 }
    }
    retained.forEach(::record)
    while (result.size < limit && candidates.isNotEmpty()) {
        val next = candidates.maxWithOrNull(compareBy<Pair<DeviceSong, Double>> { (song, score) ->
            val album = albumCounts[albumKey(song)] ?: 0
            val title = titleCounts[titleKey(song)] ?: 0
            val artist = song.indexedArtists.maxOfOrNull { artistCounts[norm(it)] ?: 0 } ?: 0
            score - album * 4.0 - title * 8.0 - artist * 1.5
        }.thenByDescending { it.first.id }) ?: break
        result.add(next.first)
        record(next.first)
        candidates.remove(next)
    }
    return result
}
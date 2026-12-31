package mx.starsplayer.music

internal const val RecentLibraryLimit = 100

/** Both types participate in the same recency ordering and combined cap. */
internal sealed interface LibraryRecentItem {
    val route: String
    val addedAt: Long
    val title: String

    data class Album(val group: HubGroup, override val addedAt: Long) : LibraryRecentItem {
        override val route get() = group.route
        override val title get() = group.title
    }
    data class Recommendation(val entry: DiscoveryEntry, override val addedAt: Long) : LibraryRecentItem {
        override val route get() = entry.route
        override val title get() = entry.title
    }
    data class Playlist(val entry: LocalPlaylistEntry) : LibraryRecentItem {
        override val route get() = entry.route
        override val addedAt get() = entry.added
        override val title get() = entry.name
    }
}

/** Actual library addition timestamps. Previously saved tracks had only an order;
 * keep those entries unmodified and use their media dates as a compatibility fallback. */
internal fun decodeLibraryAddedTimes(encoded: String?): Map<Long, Long> =
    encoded.orEmpty().split(',').mapNotNull { pair ->
        val index = pair.indexOf(':')
        if (index < 1) return@mapNotNull null
        val id = pair.substring(0, index).toLongOrNull() ?: return@mapNotNull null
        val time = pair.substring(index + 1).toLongOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
        id to time
    }.toMap()

internal fun encodeLibraryAddedTimes(added: Map<Long, Long>): String =
    added.toSortedMap().entries.joinToString(",") { (id, time) -> "$id:$time" }

internal fun updatedLibraryAddedTimes(
    old: Map<Long, Long>, before: SavedSongs, after: SavedSongs, now: Long,
): Map<Long, Long> {
    if (before == after) return old
    return buildMap {
        old.forEach { (id, time) -> if (id in after.ids && time > 0) put(id, time) }
        if (now > 0) after.newestFirst.forEach { id ->
            if (id !in before.ids) put(id, now)
        }
    }
}

private fun mediaDateMillis(date: Long): Long = when {
    date <= 0 -> 0L
    // MediaStore DATE_ADDED is UTC seconds, unlike the playlist creation clock.
    date < 100_000_000_000L -> date * 1000L
    else -> date
}

internal fun recentLibraryItems(
    songsNewestFirst: List<DeviceSong>, savedCatalog: HubCatalog, mediaCatalog: HubCatalog = savedCatalog,
    playlistEntries: List<LocalPlaylistEntry>, savedAddedAt: Map<Long, Long> = emptyMap(),
    recommendations: List<SavedRecommendation> = emptyList(),
): List<LibraryRecentItem> {
    // The first saved track for an album determines the album's position.
    // A legacy saved list already knows its true creation order; don't let
    // inconsistent older file timestamps reverse that order. Equal times use
    // this original stable order, e.g. an entire album imported together.
    val datesByAlbum = LinkedHashMap<String, Long>()
    var previous = Long.MAX_VALUE
    songsNewestFirst.forEach { song ->
        val timestamp = savedAddedAt[song.id]?.takeIf { it > 0 } ?: mediaDateMillis(song.dateAdded)
        val effective = timestamp.coerceAtMost(previous)
        previous = effective
        datesByAlbum.putIfAbsent(song.hubAlbumRoute(), effective)
    }
    val albums = recentLibraryAlbums(songsNewestFirst, savedCatalog, mediaCatalog)
        .map { LibraryRecentItem.Album(it, datesByAlbum[it.route] ?: 0L) }
    val playlists = playlistEntries.asSequence().filter { it.folderId == null }.distinctBy(LocalPlaylistEntry::route)
        .map { LibraryRecentItem.Playlist(it) }.toList()
    val curated = recommendations.distinctBy(SavedRecommendation::source).map { LibraryRecentItem.Recommendation(it.entry(mediaCatalog), it.added) }
    return (albums + playlists + curated).sortedByDescending(LibraryRecentItem::addedAt).take(RecentLibraryLimit)
}


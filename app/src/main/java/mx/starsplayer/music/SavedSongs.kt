package mx.starsplayer.music

/** Stored as newest first. Membership is separate from MediaStore and the playback queue. */
@ConsistentCopyVisibility
internal data class SavedSongs private constructor(val newestFirst: List<Long>) {
    val ids: Set<Long> = newestFirst.toSet()

    fun add(id: Long): SavedSongs =
        if (id in ids) this else SavedSongs(listOf(id) + newestFirst)

    fun addAlbum(tracks: List<DeviceSong>): SavedSongs = addAll(tracks.map(DeviceSong::id))

    fun addAll(tracks: Iterable<Long>): SavedSongs {
        val missing = tracks.asSequence().distinct().filterNot(ids::contains).toList()
        return if (missing.isEmpty()) this else SavedSongs(missing.asReversed() + newestFirst)
    }

    fun containsAlbum(tracks: List<DeviceSong>): Boolean =
        tracks.isNotEmpty() && tracks.all { it.id in ids }

    fun remove(id: Long): SavedSongs =
        if (id !in ids) this else SavedSongs(newestFirst.filterNot { it == id })

    fun removeAll(tracks: Set<Long>): SavedSongs =
        if (ids.none(tracks::contains)) this else SavedSongs(newestFirst.filterNot(tracks::contains))

    fun available(songs: List<DeviceSong>): List<DeviceSong> {
        if (newestFirst.isEmpty() || songs.isEmpty()) return emptyList()
        val byId = songs.associateBy { it.id }
        return newestFirst.mapNotNull(byId::get)
    }

    fun encode(): String = newestFirst.joinToString(",")

    companion object {
        fun decode(value: String?): SavedSongs = SavedSongs(
            value.orEmpty().split(',').mapNotNull { it.toLongOrNull() }.distinct(),
        )
    }
}



internal fun libraryAlbumLosesLastTrack(tracks: List<DeviceSong>, before: Set<Long>, after: Set<Long>): Boolean =
    tracks.any { it.id in before } && tracks.none { it.id in after }

internal fun DeviceSong.libraryAlbumKey(): String =
    if (!albumTitleMissing && albumId > 0) "album:$albumId" else "track:$id"

/** The first saved track encountered for each album is its most recently added track. */
internal fun recentLibraryAlbums(
    songsNewestFirst: List<DeviceSong>,
    savedCatalog: HubCatalog,
    mediaCatalog: HubCatalog = savedCatalog,
): List<HubGroup> =
    songsNewestFirst.asSequence().mapNotNull { song ->
        val route = song.hubAlbumRoute()
        val saved = savedCatalog.groups[route]?.takeIf { route.startsWith("hubAlbum:") } ?: return@mapNotNull null
        val media = mediaCatalog.groups[route]
        if (media == null) saved else saved.copy(
            title = media.title, subtitle = media.subtitle, cover = media.cover,
        )
    }.distinctBy(HubGroup::route).take(RecentLibraryLimit).toList()

private val searchTermSeparator = Regex("\\s+")

internal fun searchDeviceSongs(songs: List<DeviceSong>, query: String): List<DeviceSong> {
    if (query.isBlank()) return emptyList()
    val terms = query.trim().split(searchTermSeparator)
    return songs.filter { song ->
        terms.all { term ->
            song.title.contains(term, ignoreCase = true) ||
                song.album.contains(term, ignoreCase = true) ||
                song.artist.contains(term, ignoreCase = true)
        }
    }
}

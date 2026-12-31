package mx.starsplayer.music

import java.util.Base64

/** Display history is collection-aware. Song-level history/statistics remain independent. */
internal sealed interface HomeRecentRecord {
    val key: String
    data class Track(val id: Long, val library: Boolean = false) : HomeRecentRecord {
        override val key = "track:$id:$library"
    }
    data class Station(val title: String, val artistRoute: String?, val trackIds: List<Long>) : HomeRecentRecord {
        override val key = "station:" + (artistRoute ?: title)
    }
    data class Playlist(val title: String, val route: String?, val trackIds: List<Long>, val curated: Boolean) : HomeRecentRecord {
        override val key = "playlist:" + (route ?: title)
    }
}

internal fun recordHomeRecent(records: List<HomeRecentRecord>, trackId: Long, source: PlaybackQueueSource?): List<HomeRecentRecord> {
    val ids = source?.originalTrackIds.orEmpty().ifEmpty { listOf(trackId) }.distinct()
    val item = when (source?.kind) {
        PlaybackSourceKind.Radio -> HomeRecentRecord.Station(source.title, source.radioArtistRoute ?: source.collectionRoute, ids)
        PlaybackSourceKind.Playlist, PlaybackSourceKind.CuratedPlaylist ->
            HomeRecentRecord.Playlist(source.title, source.collectionRoute, ids, source.kind == PlaybackSourceKind.CuratedPlaylist)
        else -> HomeRecentRecord.Track(trackId, source?.libraryOrigin == true || source?.kind == PlaybackSourceKind.LibrarySong)
    }
    return (listOf(item) + records.filterNot {
        it.key == item.key ||
            (item is HomeRecentRecord.Station && it is HomeRecentRecord.Station && it.title == item.title) ||
            (item is HomeRecentRecord.Playlist && it is HomeRecentRecord.Playlist && it.title == item.title && (item.route == null || it.route == null))
    }).take(MaxPlaybackHistory)
}

private fun homeRecentEncode(value: String) = Base64.getUrlEncoder().withoutPadding().encodeToString(value.toByteArray(Charsets.UTF_8))
private fun homeRecentDecode(value: String) = String(Base64.getUrlDecoder().decode(value), Charsets.UTF_8)
internal fun encodeHomeRecent(records: List<HomeRecentRecord>): String = records.take(MaxPlaybackHistory).joinToString("\n") {
    when (it) {
        is HomeRecentRecord.Track -> listOf("t", it.id, it.library).joinToString("\t")
        is HomeRecentRecord.Station -> listOf("r", homeRecentEncode(it.title), homeRecentEncode(it.artistRoute.orEmpty()),
            it.trackIds.joinToString(",")).joinToString("\t")
        is HomeRecentRecord.Playlist -> listOf("p", homeRecentEncode(it.title), homeRecentEncode(it.route.orEmpty()),
            it.trackIds.joinToString(","), it.curated).joinToString("\t")
    }
}

internal fun decodeHomeRecent(raw: String?, legacy: List<Long>): List<HomeRecentRecord> =
    if (raw == null) legacy.distinct().take(MaxPlaybackHistory).map { HomeRecentRecord.Track(it) }
    else raw.lineSequence().mapNotNull { line ->
        val p = line.split('\t')
        when {
            p.size in 2..3 && p[0] == "t" -> p[1].toLongOrNull()?.let { HomeRecentRecord.Track(it, p.getOrNull(2) == "true") }
            p.size == 4 && p[0] == "r" -> runCatching {
                HomeRecentRecord.Station(homeRecentDecode(p[1]), homeRecentDecode(p[2]).takeIf(String::isNotBlank),
                    p[3].split(',').mapNotNull(String::toLongOrNull).distinct())
            }.getOrNull()?.takeIf { it.title.isNotBlank() && it.trackIds.isNotEmpty() }
            p.size == 5 && p[0] == "p" -> runCatching {
                HomeRecentRecord.Playlist(homeRecentDecode(p[1]), homeRecentDecode(p[2]).takeIf(String::isNotBlank),
                    p[3].split(',').mapNotNull(String::toLongOrNull).distinct(), p[4] == "true")
            }.getOrNull()?.takeIf { it.title.isNotBlank() && it.trackIds.isNotEmpty() }
            else -> null
        }
    }.distinctBy(HomeRecentRecord::key).take(MaxPlaybackHistory).toList()

internal sealed interface HomeRecentCard {
    val key: String
    data class Album(val group: HubGroup, val library: Boolean = false) : HomeRecentCard {
        override val key = group.route
        val destination get() = if (library) homeLibraryAlbumRoute(group.route) else group.route
    }
    data class Radio(val station: HomeRecentRecord.Station, val mix: HomeArtistMix) : HomeRecentCard {
        override val key = station.key
    }
    data class Playlist(val record: HomeRecentRecord.Playlist, val local: LocalPlaylistEntry?, val entry: DiscoveryEntry) : HomeRecentCard {
        override val key = record.key
    }
}

internal fun resolveHomeRecent(catalog: HubCatalog, records: List<HomeRecentRecord>,
    saved: HubCatalog = catalog, playlists: List<LocalPlaylistEntry> = emptyList(),
    recommendations: List<SavedRecommendation> = emptyList()): List<HomeRecentCard> =
    records.asSequence().mapNotNull { record ->
        when (record) {
            is HomeRecentRecord.Track -> {
                val albumRoute = catalog.byId[record.id]?.hubAlbumRoute() ?: return@mapNotNull null
                val libraryAlbum = if (record.library) saved.groups[albumRoute] else null
                (libraryAlbum ?: catalog.groups[albumRoute])?.takeUnless { it.cover.albumTitleMissing }
                    ?.let { HomeRecentCard.Album(it, libraryAlbum != null) }
            }
            is HomeRecentRecord.Station -> {
                val tracks = record.trackIds.mapNotNull(catalog.byId::get)
                if (tracks.isEmpty()) return@mapNotNull null
                val credited = tracks.flatMap { catalog.creditedArtists(it) }.distinctBy(HubGroup::route)
                val artist = record.artistRoute?.let(catalog.groups::get)
                    ?: credited.filter { record.title.startsWith(it.title, ignoreCase = true) }.maxByOrNull { it.title.length }
                    ?: credited.firstOrNull() ?: return@mapNotNull null
                val stationIds = tracks.mapTo(hashSetOf(), DeviceSong::id)
                val related = similarArtistPool(catalog, artist).artists
                    .filter { it.tracks.any { song -> song.id in stationIds } }
                    .ifEmpty { credited.filter { it.route != artist.route } }
                HomeRecentCard.Radio(record, HomeArtistMix(artist, related, tracks,
                    record.artistRoute?.takeIf { it.startsWith("homeRadio:") }))
            }
            is HomeRecentRecord.Playlist -> {
                val local = if (record.curated) null else playlists.firstOrNull { it.folderId == null &&
                    (if (record.route != null) it.route == record.route else it.name == record.title) }
                if (!record.curated && local == null) return@mapNotNull null
                val rec = recommendations.firstOrNull { it.route == record.route }
                val tracks = (rec?.tracks ?: record.trackIds).mapNotNull(catalog.byId::get)
                val route = local?.route ?: record.route ?: return@mapNotNull null
                val entry = DiscoveryEntry(route, local?.name ?: rec?.title ?: record.title,
                    subtitle = rec?.subtitle ?: "Stars Player", kind = if (local == null) DiscoveryKind.SmartPlaylist else DiscoveryKind.LocalPlaylist,
                    tracks = tracks, sourceTime = rec?.updated ?: 0L)
                HomeRecentCard.Playlist(record, local, entry)
            }
        }
    }.distinctBy(HomeRecentCard::key).toList()

package mx.starsplayer.music

import java.util.Locale
import kotlin.math.ln
import kotlin.random.Random

/** The song menu uses artist metadata, never the album artist or title sorting aliases. */
internal fun songStationArtistRoute(song: DeviceSong): String? = song.artists
    .firstNotNullOfOrNull(::knownMusicMetadata)?.let { "hubArtist:" + it.lowercase(Locale.ROOT) }

internal fun buildArtistRadioMix(
    catalog: HubCatalog, artist: HubGroup, reducedSongs: Set<Long> = emptySet(),
): HomeArtistMix? {
    val actual = catalog.groups[artist.route] ?: return null
    val affinity = similarArtistPool(catalog, actual)
    val tracks = (actual.tracks + affinity.tracks).distinctBy(DeviceSong::id)
    if (tracks.isEmpty()) return null
    return HomeArtistMix(actual, affinity.artists, preferUnreducedSongs(tracks, reducedSongs))
}

/**
 * Radio uses a single live recommendation queue. The selected artist/pool are
 * the station identity; the user's ordinary collection autoplay preference
 * does not participate in radio playback.
 */
internal fun artistRadioQueue(
    queue: PlaybackQueue, mix: HomeArtistMix, title: String,
    random: Random = Random.Default, reducedSongs: Set<Long> = emptySet(),
): PlaybackQueue {
    val pool = mix.tracks.distinctBy(DeviceSong::id)
    if (pool.isEmpty()) return queue
    val artistIds = mix.artist.tracks.mapTo(hashSetOf(), DeviceSong::id)
    val primary = if (mix.recommendationRoute != null) pool else pool.filter { it.id in artistIds }.ifEmpty { pool }
    val alternatives = primary.filterNot { it.id == queue.current?.id }.ifEmpty { primary }
    // A station starts with its seed artist; reduced songs remain possible, but
    // are less likely to be selected as the first track.
    val first = alternatives.minByOrNull {
        -ln(1.0 - random.nextDouble()) / recommendationSongWeight(it.id, reducedSongs)
    } ?: return queue
    val source = PlaybackQueueSource(PlaybackSourceKind.Radio, title,
        originalTrackIds = pool.map(DeviceSong::id),
        radioArtistRoute = mix.artist.route.takeIf { mix.recommendationRoute == null },
        collectionRoute = mix.recommendationRoute)
    return queue.copy(order = listOf(first), index = 0, source = source,
        shuffle = false, repeat = QueueRepeat.Off, removedUpcomingIds = emptySet(), historyReplay = null,
        autoplayUpcoming = emptyList(), autoplayStarted = true)
        .replenishRadio(pool, reducedSongs)
}

/**
 * Keep only a short live radio buffer and replenish from the original station
 * pool. Reusing the normal ranker gives the same local similarity, history
 * avoidance, and negative preference rules as ordinary autoplay, without an
 * additional second section of songs or an unrelated library fallback.
 */
internal fun PlaybackQueue.replenishRadio(
    library: List<DeviceSong>, reducedSongs: Set<Long> = emptySet(),
): PlaybackQueue {
    if (!isRadio) return this
    val playing = current ?: return this
    val station = source ?: return this
    val available = library.associateBy(DeviceSong::id)
    val stationIds = station.originalTrackIds.toHashSet()
    val pool = station.originalTrackIds.mapNotNull(available::get)
        .ifEmpty { listOfNotNull(available[playing.id]) }
    // Old sessions held a fixed collection plus an optional autoplay tail.
    // Convert that collection to a live radio buffer; keep explicit insertions
    // (outside the station's saved pool) and the user's current song.
    val remaining = upcoming.filter { it.id in available && (historyReplay != null || it.id != playing.id) }
        .distinctBy(DeviceSong::id)
    val retained = if (autoplayStarted) remaining else {
        var generated = 0
        remaining.filter { song -> song.id !in stationIds || generated++ < AutoplayLimit }
    }
    val seedArtist = station.radioArtistRoute
    val primary = pool.filter { song ->
        song.indexedArtists.any { "hubArtist:" + it.lowercase(Locale.ROOT) == seedArtist }
    }
    val seeds = primary.ifEmpty { pool }.take(24)
    val occupied = retained.mapTo(hashSetOf(), DeviceSong::id).apply {
        add(playing.id)
        addAll(removedUpcomingIds)
    }
    val additions = recommendAutoplay(seeds, playing, history + order.take(index),
        pool, occupied, (AutoplayLimit - retained.size).coerceAtLeast(0),
        retained = retained, reducedSongs = reducedSongs)
    // The past is useful for Previous and ranking, but a long-running station
    // must not grow its session proportionally to elapsed listening time.
    val earlier = order.take(index).takeLast(200)
    return copy(order = earlier + (order.getOrNull(index) ?: playing) + retained + additions, index = earlier.size,
        shuffle = false, repeat = QueueRepeat.Off, autoplayUpcoming = emptyList(), autoplayStarted = true)
}

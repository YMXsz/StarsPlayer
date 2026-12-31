package mx.starsplayer.music

import java.util.Locale
import kotlin.math.pow

/** An explicit recommendation, not a required slot. A card has exactly one behavior. */
internal sealed interface HomeFeaturedCard {
    val artist: HubGroup
    val style: HomeMixStyle
    val key: String
    data class Collection(override val artist: HubGroup, val tracks: List<DeviceSong>,
        override val style: HomeMixStyle) : HomeFeaturedCard {
        override val key get() = "personal-mix"
    }
    data class RecommendationRadio(val mix: HomeArtistMix, override val style: HomeMixStyle) : HomeFeaturedCard {
        override val artist get() = mix.artist
        override val key get() = checkNotNull(mix.recommendationRoute)
    }
    data class Radio(val mix: HomeArtistMix, override val style: HomeMixStyle) : HomeFeaturedCard {
        override val artist get() = mix.artist
        override val key get() = "radio:" + artist.route
    }
}

internal fun homeDynamicStyle(artistRoute: String): HomeMixStyle =
    HomeMixStyle.entries[Math.floorMod(artistRoute.hashCode(), HomeMixStyle.entries.size)]

internal data class ArtistAffinityPool(val artists: List<HubGroup>, val tracks: List<DeviceSong>)

private fun String.affinityKey() = trim().lowercase(Locale.ROOT)
private val irrelevantGenreTags = setOf("other", "unknown", "music", "misc", "其他", "未知", "音乐")
private fun DeviceSong.affinityGenres() = splitHubGenreTags(genre).map { it.affinityKey() }
    .filter { it.isNotBlank() && it !in irrelevantGenreTags }.toSet()
private fun DeviceSong.affinityComposers() = composer.split(';', ',', '/', '、', '，', '&')
    .map { it.affinityKey() }.filter { it.isNotBlank() && it !in setOf("unknown", "未知", "<unknown>") }.toSet()

private data class ArtistProfile(
    val tracks: List<DeviceSong>,
    val genres: Map<String, Double>,
    val composers: Set<String>,
    val albums: Set<String>,
    val ids: Set<Long>,
)
private fun artistProfile(group: HubGroup, eligible: Set<Long>): ArtistProfile {
    val tracks = group.tracks.filter { it.id in eligible }.distinctBy(DeviceSong::id)
    val tags = tracks.flatMap { it.affinityGenres() }.groupingBy { it }.eachCount()
    val tagged = tracks.count { it.affinityGenres().isNotEmpty() }.coerceAtLeast(1)
    return ArtistProfile(tracks,
        tags.mapValues { (_, count) -> count.toDouble() / tagged },
        tracks.flatMap { it.affinityComposers() }.toSet(),
        tracks.filterNot { it.isCompilation || it.albumTitleMissing }.map { it.hubAlbumRoute() }.toSet(),
        tracks.mapTo(hashSetOf(), DeviceSong::id))
}
private fun artistAffinity(a: ArtistProfile, b: ArtistProfile): Double {
    if (a.tracks.isEmpty() || b.tracks.isEmpty()) return 0.0
    val works = a.ids.intersect(b.ids).size
    val albums = a.albums.intersect(b.albums).size
    val composers = a.composers.intersect(b.composers).size
    val genreOverlap = a.genres.entries.sumOf { (tag, weight) -> minOf(weight, b.genres[tag] ?: 0.0) }
    // Never use a common release year, mere catalog membership, or untagged
    // songs as evidence of similarity. A real collaboration is stronger than genre.
    if (works == 0 && albums == 0 && composers == 0 && genreOverlap < .34) return 0.0
    return minOf(works, 3) * 6.0 + minOf(albums, 3) * 3.0 +
        minOf(composers, 3) * 3.0 + minOf(genreOverlap, 1.5) * 4.0
}

/** Build the same strict local pool for a recommendation and for an artist station.
 * Only genuine metadata/credits can introduce another artist. No fill-up fallback. */
internal fun similarArtistPool(
    catalog: HubCatalog, artist: HubGroup, eligibleIds: Set<Long> = catalog.byId.keys,
    reducedArtists: Set<String> = emptySet(),
): ArtistAffinityPool {
    val anchor = artistProfile(artist, eligibleIds)
    if (anchor.tracks.isEmpty()) return ArtistAffinityPool(emptyList(), emptyList())
    val related = catalog.artists.asSequence()
        .filter { it.route != artist.route && it.route !in reducedArtists }
        .map { group -> group to artistAffinity(anchor, artistProfile(group, eligibleIds)) }
        .filter { it.second > 0.0 }
        .sortedWith(compareByDescending<Pair<HubGroup, Double>> { it.second }.thenBy { it.first.route })
        .toList()
    // The weaker end of a big genre can be quite distant from an exact collaborator.
    // Keep a real affinity floor instead of taking a fixed number of artists.
    val cutoff = maxOf(1.36, (related.firstOrNull()?.second ?: 0.0) * .17)
    val artists = related.filter { it.second >= cutoff }.map { it.first }
    val tracks = (anchor.tracks + artists.flatMap { it.tracks.filter { track -> track.id in eligibleIds } })
        .distinctBy(DeviceSong::id)
    return ArtistAffinityPool(artists, tracks)
}

private const val RecommendationWindow = 28L * 24 * 60 * 60 * 1000
private const val RecommendationHalfLife = 10.0 * 24 * 60 * 60 * 1000
private data class ArtistListening(val group: HubGroup, val starts: Int, val score: Double, val latest: Long)

/** Select a small set of independently supported listening interests.
 * A finite collection and open-ended artist stations are independently supported by evidence. */
internal fun buildPersonalRecommendations(
    catalog: HubCatalog, plays: List<BrowsePlay>, eligibleIds: Set<Long>,
    reducedArtists: Set<String>, reducedSongs: Set<Long>, now: Long,
): List<HomeFeaturedCard> {
    val events = plays.filter { it.atMs in (now - RecommendationWindow)..now && it.id in eligibleIds }
    if (events.isEmpty()) return emptyList()
    val artistEvents = mutableMapOf<String, MutableList<BrowsePlay>>()
    for (event in events) {
        val song = catalog.byId[event.id] ?: continue
        // Count verified ARTIST credits, not incidental names in the song title.
        for (artist in catalog.playerArtistMenuDestinations(song).artists) {
            if (artist.route !in reducedArtists) artistEvents.getOrPut(artist.route) { mutableListOf() }.add(event)
        }
    }
    fun weight(e: BrowsePlay) = .5.pow((now - e.atMs) / RecommendationHalfLife) *
        recommendationSongWeight(e.id, reducedSongs)
    val listening = artistEvents.mapNotNull { (route, starts) ->
        val group = catalog.groups[route] ?: return@mapNotNull null
        val score = starts.sumOf(::weight)
        if (starts.size < 3 || score < 1.65) return@mapNotNull null
        ArtistListening(group, starts.size, score, starts.maxOf { it.atMs })
    }.sortedWith(compareByDescending<ArtistListening> { it.score }
        .thenByDescending { it.latest }.thenBy { it.group.route })
    val best = listening.firstOrNull()?.score ?: return emptyList()
    val supported = listening.filter { it.score >= best * .48 }
    val playedWeights = events.groupBy { it.id }.mapValues { (_, starts) -> starts.sumOf(::weight) }
    val latest = events.groupBy { it.id }.mapValues { (_, starts) -> starts.maxOf { it.atMs } }

    // A finite personalised collection represents the combined recent listening
    // profile, not a station converted into a playlist when more songs are heard.
    // Each station is evaluated separately below, with its own continuous pool.
    val interests = supported.map { entry ->
        entry to similarArtistPool(catalog, entry.group, eligibleIds, reducedArtists)
    }
    val combinedPool = interests.flatMap { it.second.tracks }.distinctBy(DeviceSong::id)
    val listened = combinedPool.filter { it.id in playedWeights }.sortedWith(
        compareByDescending<DeviceSong> { playedWeights[it.id] ?: 0.0 }
            .thenByDescending { latest[it.id] ?: 0L }.thenBy { it.id })
    val cards = mutableListOf<HomeFeaturedCard>()
    if (listened.size >= 5 && listened.sumOf { playedWeights[it.id] ?: 0.0 } >= 5.0) {
        val core = preferUnreducedSongs(listened, reducedSongs).take(12)
        val remainder = recommendAutoplay(core, core.first(), emptyList(), combinedPool,
            core.mapTo(hashSetOf(), DeviceSong::id), (18 - core.size).coerceAtLeast(0),
            retained = core, reducedSongs = reducedSongs)
        cards += HomeFeaturedCard.Collection(supported.first().group,
            (core + remainder).distinctBy(DeviceSong::id), HomeMixStyle.Flow)
    }

    val usedStationPools = mutableListOf<Set<Long>>()
    for ((entry, pool) in interests) {
        // A station needs enough genuinely related local material to continue.
        // The collection is never counted against or used in place of a station.
        if (pool.tracks.size < 2) continue
        val poolIds = pool.tracks.mapTo(hashSetOf(), DeviceSong::id)
        if (usedStationPools.any { prior ->
            val shared = prior.count { it in poolIds }
            shared.toDouble() / minOf(prior.size, poolIds.size).coerceAtLeast(1) >= .70
        }) continue
        cards += HomeFeaturedCard.Radio(HomeArtistMix(entry.group, pool.artists, pool.tracks),
            homeDynamicStyle(entry.group.route))
        usedStationPools.add(poolIds)
        // A ceiling is not a quota: only independently supported station interests are shown.
        if (usedStationPools.size >= 4) break
    }
    val largestStation = usedStationPools.maxOfOrNull { it.size } ?: 0
    if (usedStationPools.size >= 2 && combinedPool.size >= 12 &&
        combinedPool.size >= largestStation * 1.35 && listened.size >= 5) {
        val mix = HomeArtistMix(supported.first().group, supported.drop(1).map { it.group },
            preferUnreducedSongs(combinedPool, reducedSongs), PersonalRadioRoute)
        val station = HomeFeaturedCard.RecommendationRadio(mix, homeDynamicStyle(PersonalRadioRoute))
        cards.add(if (cards.firstOrNull() is HomeFeaturedCard.Collection) 1 else 0, station)
    }
    return cards
}

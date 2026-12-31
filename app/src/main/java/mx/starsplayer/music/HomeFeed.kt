package mx.starsplayer.music

import java.util.Locale

internal data class HomeAlbumRail(val key: String, val albums: List<HubGroup>, val title: String = "",
    val decade: Int? = null, val artist: HubGroup? = null, val source: HubGroup? = null)
internal const val PersonalRadioRoute = "homeRadio:personal"
internal data class HomeArtistMix(val artist: HubGroup, val related: List<HubGroup>, val tracks: List<DeviceSong>,
    val recommendationRoute: String? = null)
internal data class HomeFeed(
    val featured: List<HomeFeaturedCard>,
    val recent: List<HubGroup>,
    val genres: List<HomeAlbumRail>,
    val decades: List<HomeAlbumRail>,
    val relatedArtists: List<HomeAlbumRail>,
    val similarAlbums: List<HomeAlbumRail>,
    val latest: List<HubGroup>,
    val recentlyAdded: List<HubGroup>,
)

internal fun HubGroup.releaseYear(): Int = tracks.asSequence().map(DeviceSong::year).filter { it in 1000..9999 }.maxOrNull() ?: 0

internal fun releasedHomeAlbums(albums: List<HubGroup>): List<HubGroup> = albums.asSequence()
    .filter { !it.cover.albumTitleMissing && it.releaseYear() > 0 }
    .sortedWith(compareByDescending<HubGroup> { it.releaseYear() }
        .thenByDescending { a -> a.tracks.maxOf(DeviceSong::dateAdded) }.thenBy(HubGroup::route))
    .toList()

/** A local-only home feed. Never invent genres, release dates, or listening statistics for other users. */
internal fun buildHomeFeed(catalog: HubCatalog, recent: List<DeviceSong>, saved: List<DeviceSong>,
    reducedArtists: Set<String> = emptySet(), reducedAlbums: Set<String> = emptySet(), favorites: Set<Long> = emptySet(),
    reducedSongs: Set<Long> = emptySet(), plays: List<BrowsePlay> = emptyList(), now: Long = System.currentTimeMillis()): HomeFeed {
    fun normalized(s: String) = s.lowercase(Locale.ROOT)
    fun artistRoutes(song: DeviceSong) = song.indexedArtists.map { "hubArtist:" + normalized(it) }
    fun eligible(song: DeviceSong) = song.hubAlbumRoute() !in reducedAlbums && artistRoutes(song).none { it in reducedArtists }
    val eligibleSongs = catalog.newest.filter(::eligible)
    val eligibleIds = eligibleSongs.mapTo(HashSet(), DeviceSong::id)
    val eligibleAlbums = catalog.albums.filter { !it.cover.albumTitleMissing && it.tracks.any { song -> song.id in eligibleIds } && it.route !in reducedAlbums }
    val albumByRoute = eligibleAlbums.associateBy(HubGroup::route)
    fun groups(tracks: List<DeviceSong>, limit: Int = 12, rank: Boolean = true) =
        (if (rank) preferUnreducedSongs(tracks, reducedSongs) else tracks).asSequence().mapNotNull { albumByRoute[it.hubAlbumRoute()] }
        .distinctBy(HubGroup::route).take(limit).toList()

    val listened = recent.filter { it.id in eligibleIds }
    val savedTracks = saved.filter { it.id in eligibleIds }
    val liked = eligibleSongs.filter { it.id in favorites }
    val seeds = (preferUnreducedSongs(listened, reducedSongs).take(30) +
        preferUnreducedSongs(liked, reducedSongs).take(20) + preferUnreducedSongs(savedTracks, reducedSongs).take(15))
        .distinctBy(DeviceSong::id)

    val genreWeights = mutableMapOf<String, Double>()
    val artistWeights = mutableMapOf<String, Double>()
    fun preferredCount(tracks: List<DeviceSong>) = tracks.sumOf { recommendationSongWeight(it.id, reducedSongs) }
    seeds.forEachIndexed { index, song ->
        val w = (if (index < 8) 4.0 else 1.0) * recommendationSongWeight(song.id, reducedSongs)
        splitHubGenreTags(song.genre).map(::normalized).forEach { genreWeights[it] = (genreWeights[it] ?: 0.0) + w }
        artistRoutes(song).forEach { artistWeights[it] = (artistWeights[it] ?: 0.0) + w }
    }
    val featured = buildPersonalRecommendations(catalog, plays, eligibleIds, reducedArtists, reducedSongs, now)
    val genreRails = catalog.genres.sortedWith(compareByDescending<HubGenre> { genreWeights[normalized(it.title)] ?: 0.0 }
        .thenByDescending { preferredCount(it.tracks) }.thenBy(HubGenre::route)).mapNotNull { genre ->
        val albums = groups(genre.tracks)
        if (albums.size < 2) null else HomeAlbumRail(genre.route, albums, title = genre.title)
    }.take(6)
    val decades = eligibleAlbums.filter { it.releaseYear() > 0 }.groupBy { it.releaseYear() / 10 * 10 }
        .mapNotNull { (year, albums) ->
            if (albums.size < 2) null else HomeAlbumRail("decade:$year", albums.sortedWith(
                compareByDescending<HubGroup> { a -> a.tracks.sumOf { song -> recommendationSongWeight(song.id, reducedSongs) * artistRoutes(song).sumOf { route -> artistWeights[route] ?: 0.0 } } }
                                        .thenByDescending { preferredCount(it.tracks) / it.tracks.size.coerceAtLeast(1) }
                    .thenByDescending { it.releaseYear() }.thenBy(HubGroup::route)).take(12), decade = year)
        }.sortedByDescending { it.decade }.take(3)
    fun similarPool(profile: List<DeviceSong>): List<DeviceSong> {
        val genres = profile.flatMap { splitHubGenreTags(it.genre) }.map(::normalized).toSet()
        val artists = profile.flatMap(::artistRoutes).toSet()
        val composers = profile.map { normalized(it.composer).trim() }.filter(String::isNotBlank).toSet()
        return eligibleSongs.filter { song ->
            artistRoutes(song).any { it in artists } ||
                splitHubGenreTags(song.genre).any { normalized(it) in genres } ||
                (song.composer.isNotBlank() && normalized(song.composer).trim() in composers)
        }
    }
    val relatedArtistRails = featured.filterIsInstance<HomeFeaturedCard.Radio>().mapNotNull { card ->
        val tracks = card.mix.tracks
        val albums = groups(tracks.filterNot { t -> card.artist.route in artistRoutes(t) })
        if (albums.size < 2) null else HomeAlbumRail("artist-related:" + card.artist.route, albums, artist = card.artist)
    }
    val recentGroups = recent.asSequence().mapNotNull { catalog.groups[it.hubAlbumRoute()] }
        .filterNot { it.cover.albumTitleMissing }.distinctBy(HubGroup::route).take(12).toList()
    val similarAlbumRails = recentGroups.take(3).mapNotNull { source ->
        if (source.route !in albumByRoute) return@mapNotNull null
        val candidates = recommendAutoplay(source.tracks.take(15), source.cover, recent, similarPool(source.tracks),
            source.tracks.mapTo(HashSet(), DeviceSong::id), 30, reducedSongs = reducedSongs)
        val albums = groups(candidates).filter { it.route != source.route }
        if (albums.size < 2) null else HomeAlbumRail("similar:" + source.route, albums, source = source)
    }
    return HomeFeed(featured, recentGroups, genreRails, decades, relatedArtistRails,
        similarAlbumRails, releasedHomeAlbums(eligibleAlbums).take(12), groups(eligibleSongs, rank = false))
}
internal fun isHomeRecommendationRoute(route: String) = route.startsWith("homeRecommendation:")
internal fun homeRecommendationEntry(key: String, title: String, tracks: List<DeviceSong>): DiscoveryEntry =
    DiscoveryEntry("homeRecommendation:" + key, title, subtitle = "Stars Player",
        kind = DiscoveryKind.SmartPlaylist, tracks = tracks.distinctBy(DeviceSong::id), sourceTime = 0L)

internal fun homeRecommendationStyle(route: String): HomeMixStyle? {
    val key = route.removePrefix("homeRecommendation:")
    return when {
        key.startsWith("artist:") -> homeDynamicStyle(key.removePrefix("artist:"))
        key == "personal-mix" -> HomeMixStyle.Flow
        key == "personal-picks" -> HomeMixStyle.Prism
        key == "personal-focus" -> HomeMixStyle.Rings
        else -> null
    }
}

/** Saved and featured cards keep the same style identity and extend its color into detail. */
internal fun homeRecommendationPagePalette(route: String): PlaylistPagePalette? =
    homeRecommendationStyle(route)?.let {
        if (isCuratedHomeRecommendation(route)) homeCuratedPalette(it) else homeDynamicPalette(it)
    }

internal fun isCuratedHomeRecommendation(route: String): Boolean =
    route.removePrefix("homeRecommendation:") in setOf("personal-mix", "personal-picks", "personal-focus")
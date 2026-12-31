package mx.starsplayer.music

/** The last 100 actual playback starts, independent of the de-duplicated history UI. */
internal data class BrowsePlay(val id: Long, val atMs: Long)
private const val BrowsePlayWindowMs = 30L * 24 * 60 * 60 * 1000

internal fun decodeBrowsePlays(value: String?): List<BrowsePlay> = value.orEmpty().split(',')
    .mapNotNull { entry ->
        val id = entry.substringBefore(':').toLongOrNull()
        val at = entry.substringAfter(':', "").toLongOrNull()
        if (id == null || at == null || id <= 0L || at <= 0L) null else BrowsePlay(id, at)
    }.take(MaxPlaybackHistory)

internal fun recordBrowsePlay(previous: List<BrowsePlay>, id: Long, now: Long): List<BrowsePlay> =
    (listOf(BrowsePlay(id, now)) + previous.filter { it.atMs in (now - BrowsePlayWindowMs)..now })
        .take(MaxPlaybackHistory)

internal fun encodeBrowsePlays(plays: List<BrowsePlay>): String = plays.joinToString(",") { "${it.id}:${it.atMs}" }

internal data class BrowseChart(val shelf: HubShelf, val description: Int, val tracks: List<DeviceSong>) {
    val capacity: Int get() = browseChartLimit(shelf)
}

internal data class BrowseFeed(
    val spotlight: List<DeviceSong>,
    val spotlightLabel: Int,
    val frequentAlbums: List<HubGroup>,
    val freshSongs: List<DeviceSong>,
    val releases: List<HubGroup>,
    val addedAlbums: List<HubGroup>,
    val artists: List<HubGroup>,
    val charts: List<BrowseChart>,
)

internal fun buildBrowseFeed(catalog: HubCatalog, recent: List<DeviceSong>, plays: List<BrowsePlay>,
    now: Long = System.currentTimeMillis(), chartStats: Map<Long, ChartTrackStats> = chartStatsFromPlays(plays),
    zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): BrowseFeed {
    val live = plays.filter { it.atMs in (now - BrowsePlayWindowMs)..now && it.id in catalog.byId }
    val counts = live.groupingBy(BrowsePlay::id).eachCount()
    val newestById = live.groupBy(BrowsePlay::id).mapValues { (_, events) -> events.maxOf(BrowsePlay::atMs) }
    val ranked = counts.keys.sortedWith(compareByDescending<Long> { counts[it] ?: 0 }
        .thenByDescending { newestById[it] ?: 0L }.thenBy { it }).mapNotNull(catalog.byId::get)
    // Old versions stored a unique recency list, not counts. Never invent historical play counts.
    val listened = (ranked + recent.mapNotNull { catalog.byId[it.id] }).distinctBy(DeviceSong::id)
    val spotlight = listened.ifEmpty { catalog.newest }
    val label = when {
        ranked.isNotEmpty() -> R.string.browse_hot
        listened.isNotEmpty() -> R.string.hub_recently_played
        else -> R.string.browse_added_songs
    }
    fun albums(tracks: List<DeviceSong>) = tracks.asSequence().mapNotNull { catalog.groups[it.hubAlbumRoute()] }
        .filterNot { it.cover.albumTitleMissing }.distinctBy(HubGroup::route).toList()
    // Count all plays across tracks in the album, not merely the highest-ranked track.
    val albumPlays = live.groupBy { catalog.byId.getValue(it.id).hubAlbumRoute() }
    val frequent = albums(listened).sortedWith(compareByDescending<HubGroup> { albumPlays[it.route]?.size ?: 0 }
        .thenByDescending { albumPlays[it.route]?.maxOfOrNull(BrowsePlay::atMs) ?: 0L })
    val added = albums(catalog.newest)
    val releases = releasedHomeAlbums(catalog.albums)
    val artistCounts = live.flatMap { event -> catalog.byId[event.id]?.artists.orEmpty() }
        .groupingBy { it.lowercase(java.util.Locale.ROOT) }.eachCount()
    val artists = catalog.artists.filter { artist ->
        artist.tracks.any { song -> song.artists.any { it.equals(artist.title, ignoreCase = true) } }
    }.sortedWith(compareByDescending<HubGroup> { artistCounts[it.title.lowercase(java.util.Locale.ROOT)] ?: 0 }
        .thenByDescending { it.tracks.size }.thenBy(HubGroup::route))
    // MediaStore dateAdded, not release year or saved-library membership.
    // Limit the candidate set before ranking; zero-play candidates do not qualify.
    val freshIds = catalog.newest.take(ChartFreshCandidateLimit).mapTo(hashSetOf(), DeviceSong::id)
    // These charts use real counts, not a recency/favorite fallback. The year
    // chart is not constrained by the short 100-start recommendation history.
    fun rankedChart(shelf: HubShelf): List<DeviceSong> = chartStats.asSequence()
        .filter { it.key in catalog.byId && (shelf != HubShelf.FreshChart || it.key in freshIds) }
        .map { Triple(it.key, it.value.countFor(shelf, now, zone), it.value.lastAtMs) }
        .filter { it.second > 0 }
        .sortedWith(compareByDescending<Triple<Long, Long, Long>> { it.second }
            .thenByDescending { it.third }.thenBy { it.first })
        .take(browseChartLimit(shelf)).mapNotNull { catalog.byId[it.first] }.toList()
    val charts = listOf(
        BrowseChart(HubShelf.FreshChart, R.string.browse_fresh_rule, rankedChart(HubShelf.FreshChart)),
        BrowseChart(HubShelf.RecentHot, R.string.browse_hot_chart_rule, rankedChart(HubShelf.RecentHot)),
        BrowseChart(HubShelf.WeekChart, R.string.browse_week_rule, rankedChart(HubShelf.WeekChart)),
        BrowseChart(HubShelf.MonthChart, R.string.browse_month_rule, rankedChart(HubShelf.MonthChart)),
        BrowseChart(HubShelf.YearChart, R.string.browse_year_rule, rankedChart(HubShelf.YearChart)),
    ).filter { it.tracks.size >= ChartMinimumTracks }
    return BrowseFeed(spotlight.take(20), label, frequent, catalog.newest.take(20), releases.take(24), added.take(24), artists, charts)
}

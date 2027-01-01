package mx.starsplayer.music

import java.util.Locale

internal enum class HubShelf(val route: String, val label: Int, val symbol: String) {
    Artists("localArtists", R.string.library_artists, ArtistIconName),
    Albums("localAlbums", R.string.library_albums, "square.stack"),
    Latest("localLatest", R.string.browse_added_songs, "sparkles"),
    Recent("localRecent", R.string.hub_recently_played, "clock"),
    Saved("localSaved", R.string.hub_saved_songs, "heart.fill"),
    Released("localReleased", R.string.home_latest_release, "sparkles"),
    FrequentAlbums("browseFrequentAlbums", R.string.browse_frequent_albums, "square.stack"),
    AddedAlbums("browseAddedAlbums", R.string.browse_added_albums, "square.stack"),
    ExploreArtists("browseExploreArtists", R.string.browse_explore_artists, ArtistIconName),
    RecentHot("browseRecentHot", R.string.browse_hot_chart, "music.note.list"),
    FreshChart("browseFreshChart", R.string.browse_fresh_chart, "music.note.list"),
    WeekChart("browseWeekChart", R.string.browse_week_chart, "music.note.list"),
    MonthChart("browseMonthChart", R.string.browse_month_chart, "music.note.list"),
    YearChart("browseYearChart", R.string.browse_year_chart, "music.note.list");

    companion object {
        val byRoute = entries.associateBy(HubShelf::route)
    }
}

internal data class HubGroup(
    val route: String,
    val title: String,
    val subtitle: String,
    val cover: DeviceSong,
    val tracks: List<DeviceSong>,
)

/** Preserve the displayed credit and link only complete names that resolve to real artist pages. */
internal data class AlbumArtistLink(val start: Int, val end: Int, val artist: HubGroup)

private val albumCreditSeparators = Regex("""[,\uFF0C\u3001;\uFF1B/&\uFF06\u0000]+""")

internal fun albumArtistLinks(album: HubGroup, catalog: HubCatalog): List<AlbumArtistLink> {
    val credit = album.subtitle
    if (knownMusicMetadata(credit) == null || credit == album.cover.missingLabels.artist ||
        isCompilationAlbumArtist(credit)) return emptyList()
    // Try the longest complete credit first: a genuine band name may contain "&" or ",".
    val separators = albumCreditSeparators.findAll(credit).toList()
    return buildList {
        var first = 0
        while (first <= separators.size) {
            val rawStart = if (first == 0) 0 else separators[first - 1].range.last + 1
            val start = (rawStart until credit.length).firstOrNull { !credit[it].isWhitespace() } ?: break
            var matched = false
            for (last in separators.size downTo first) {
                val rawEnd = if (last == separators.size) credit.length else separators[last].range.first
                if (rawEnd <= start) continue
                val end = rawEnd - credit.substring(start, rawEnd).takeLastWhile(Char::isWhitespace).length
                if (end <= start) continue
                val name = credit.substring(start, end)
                val artist = catalog.groups["hubArtist:" + name.lowercase(Locale.ROOT)] ?: continue
                add(AlbumArtistLink(start, end, artist))
                first = last + 1
                matched = true
                break
            }
            if (!matched) first++
        }
    }
}

internal data class SongMenuDestinations(val album: HubGroup? = null, val artists: List<HubGroup> = emptyList())

/** The menu belongs to the row's page, not the tab through which the user reached it. */
internal enum class SongMenuPage { ExternalList, CollectionDetail, LibraryList }

internal fun songMenuPage(route: String, libraryContext: Boolean = false): SongMenuPage {
    val content = albumContentRoute(route)
    val artist = artistSongsContentRoute(content)
    return when {
        isAlbumRoute(route) || isPlaylistDetailRoute(route) || isHomeRecommendationRoute(content) ||
            isLibraryRecommendationRoute(content) || HubShelf.byRoute[content] in browseChartShelves ->
            SongMenuPage.CollectionDetail
        isFullArtistDetail(artist) -> SongMenuPage.ExternalList
        libraryContext || content.startsWith("library") || isLibraryArtistDetail(artist) -> SongMenuPage.LibraryList
        else -> SongMenuPage.ExternalList
    }
}

internal class HubCatalog(val songs: List<DeviceSong>) {
    val newest = songs.sortedWith(compareByDescending<DeviceSong> { it.dateAdded }.thenByDescending { it.id })
    val featured = newest.asSequence().distinctBy(DeviceSong::libraryAlbumKey).take(8).toList()
    val byId = songs.associateBy(DeviceSong::id)
    val genres = groupHubGenres(newest)
    val searchGenreSlots = buildSearchGenreSlots(genres)
    val genresByRoute = genres.associateBy(HubGenre::route)
    // Prefer spellings from the actual artist tags over title-only aliases, regardless of scan order.
    private val artistNames = buildMap<String, String> {
        songs.forEach { track -> track.artists.mapNotNull(::knownMusicMetadata).forEach { name ->
            putIfAbsent(name.lowercase(Locale.ROOT), name)
        } }
    }
    val artists = buildMap<String, MutableList<DeviceSong>> {
        songs.forEach { track ->
            track.indexedArtists.forEach { artist ->
                getOrPut(artist.lowercase(Locale.ROOT)) { arrayListOf() }.add(track)
            }
        }
    }.map { (key, tracks) ->
        val cover = tracks.firstOrNull { it.albumId > 0 } ?: tracks.first()
        val name = artistNames[key] ?: tracks.first().indexedArtists.first { it.lowercase(Locale.ROOT) == key }
        HubGroup("hubArtist:$key", name, "", cover, tracks)
    }.sortedBy { it.title.lowercase(Locale.ROOT) }
    val albums = songs.filterNot(DeviceSong::albumTitleMissing).groupBy(DeviceSong::hubAlbumRoute)
        .map { (route, tracks) ->
            val first = tracks.first()
            val cover = tracks.firstOrNull { it.id == first.albumArtworkTrackId } ?: first
            HubGroup(route, cover.album.takeIf(String::isNotBlank) ?: cover.missingLabels.album,
                albumDisplayArtist(tracks), cover, tracks)
        }.sortedBy { it.title.lowercase(Locale.ROOT) }
    // Lookup-only index: aliases may name the same group. Enumerate artists or
    // albums for rows, and deduplicate resolved route keys for saved references.
    val groups = buildMap {
        (artists + albums).forEach { put(it.route, it) }
        for (album in albums) for (alias in album.cover.albumRouteAliases) {
            putIfAbsent("hubAlbum:album:$alias", album)
        }
    }

    fun creditedArtists(song: DeviceSong): List<HubGroup> = song.indexedArtists.asSequence()
        .mapNotNull(::knownMusicMetadata)
        .map { "hubArtist:" + it.lowercase(Locale.ROOT) }
        .distinct()
        .mapNotNull(groups::get)
        .toList()

    fun playerArtistMenuDestinations(song: DeviceSong): SongMenuDestinations {
        val artists = song.artists.asSequence().mapNotNull(::knownMusicMetadata)
            .map { "hubArtist:" + it.lowercase(Locale.ROOT) }.distinct().mapNotNull(groups::get).toList()
        val album = song.hubAlbumRoute().takeUnless { song.albumTitleMissing }?.let(groups::get)
        return SongMenuDestinations(album, artists)
    }

    fun songMenuDestinations(
        song: DeviceSong,
        currentRoute: String,
        page: SongMenuPage = songMenuPage(currentRoute),
    ): SongMenuDestinations {
        val currentAlbum = albumContentRoute(currentRoute).let { groups[it]?.route ?: it }
        val currentArtist = artistContentRoute(artistSongsContentRoute(currentRoute))
        val album = song.hubAlbumRoute().takeUnless { song.albumTitleMissing || it == currentAlbum }?.let(groups::get)
        val artists = if (page == SongMenuPage.ExternalList) creditedArtists(song).filterNot { it.route == currentArtist }
            else emptyList()
        return SongMenuDestinations(album, artists)
    }

    val newestAlbums = newest.asSequence().mapNotNull { groups[it.hubAlbumRoute()] }
        .distinctBy(HubGroup::route).take(10).toList()

    fun recents(ids: List<Long>): List<DeviceSong> = ids.mapNotNull(byId::get)
}

internal fun DeviceSong.hubAlbumRoute(): String = "hubAlbum:" +
    when {
        albumTitleMissing -> "unknown:$id"
        albumId > 0 -> libraryAlbumKey()
        else -> album.lowercase(Locale.ROOT) + '\u001f' +
            (knownMusicMetadata(albumArtist) ?: artist).lowercase(Locale.ROOT)
    }



private const val RecentTrackLimit = MaxPlaybackHistory

internal fun updateRecentTracks(ids: List<Long>, id: Long): List<Long> =
    if (ids.firstOrNull() == id) ids.take(RecentTrackLimit) else buildList {
        add(id)
        ids.asSequence().filterNot { it == id }.take(RecentTrackLimit - 1).forEach(::add)
    }

internal fun decodeRecentTracks(value: String?): List<Long> =
    value.orEmpty().split(',').asSequence().mapNotNull(String::toLongOrNull).distinct().take(RecentTrackLimit).toList()

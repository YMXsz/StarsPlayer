package mx.starsplayer.music

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.neoruaa.glasmio.core.GlasmioTheme

internal const val HomeHeroWidthFraction = .628f
internal const val HomeHeroRatio = .75f
internal const val HomeAlbumWidthFraction = .41f

@Composable
internal fun HomeShelfHeading(title: String, margin: PaddingValues, landscape: Boolean,
    first: Boolean = false, onOpen: (() -> Unit)? = null, shadowSpace: Dp = 0.dp) {
    Row(Modifier.fillMaxWidth().padding(margin)
        .then(if (onOpen != null) Modifier.clickable(onClick = onOpen) else Modifier)
        .padding(top = (if (first) rootHomeFirstInset(landscape) else if (landscape) 15.dp else 25.dp) - shadowSpace,
            bottom = if (first) 0.dp else 8.dp).semantics { heading() },
        verticalAlignment = Alignment.CenterVertically) {
        MixedMusicText(title, color = GlasmioTheme.colors.content, fontSize = if (landscape) 16.sp else 18.sp,
            fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (onOpen != null) {
            Spacer(Modifier.width(6.dp))
            EntryChevron()
        }
    }
}

@Composable
private fun HomeSimilarHeading(source: HubGroup, margin: PaddingValues, landscape: Boolean, onOpen: (String) -> Unit) {
    val origin = rememberAlbumOrigin(source.route, 5.dp)
    Row(Modifier.fillMaxWidth().padding(margin).padding(top = if (landscape) 15.dp else 29.dp, bottom = 12.dp)
        .clickable { origin.open(onOpen) }.semantics { heading() }, verticalAlignment = Alignment.CenterVertically) {
        origin.Artwork(source.cover, Modifier.size(if (landscape) 32.dp else 36.dp), 144)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            MixedMusicText(stringResource(R.string.home_more_similar), color = GlasmioTheme.colors.secondaryContent,
                fontSize = 13.sp, maxLines = 1)
            Row(verticalAlignment = Alignment.CenterVertically) {
                MixedMusicText(source.title, Modifier.weight(1f, fill = false), color = GlasmioTheme.colors.content,
                    fontSize = if (landscape) 16.sp else 18.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 3, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.width(5.dp)); EntryChevron()
            }
        }
    }
}

@Composable
internal fun HomeAlbumRailContent(albums: List<HubGroup>, margin: PaddingValues, gap: Dp, landscape: Boolean,
    state: LazyListState = rememberLazyListState(), onOpen: (String) -> Unit) {
    BoxWithConstraints {
        val width = phoneLandscapeShelfArtwork() ?: (maxWidth * HomeAlbumWidthFraction).coerceIn(106.dp, 216.dp)
        StarsCardRail(state = state, contentPadding = margin, horizontalArrangement = Arrangement.spacedBy(gap), snapToStart = true) {
            items(albums, key = HubGroup::route) { album ->
                val origin = rememberAlbumOrigin(album.route, 6.dp)
                Column(animateTrackItem().width(width).albumPreviewAction(album) { origin.open(onOpen) }) {
                    origin.Artwork(album.cover, Modifier.fillMaxWidth().aspectRatio(1f), 448)
                    MixedMusicText(album.title, Modifier.padding(top = 5.dp), color = GlasmioTheme.colors.content,
                        fontSize = if (landscape) 12.sp else 13.sp, lineHeight = if (landscape) 15.sp else 16.sp, fontWeight = FontWeight.Medium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    MixedMusicText(album.subtitle, color = GlasmioTheme.colors.secondaryContent,
                        fontSize = if (landscape) 11.sp else 12.sp, lineHeight = if (landscape) 13.sp else 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
internal fun HomeFeaturedRail(feed: HomeFeed, landscapeLayout: PhoneLandscapeHomeLayout?,
    margin: PaddingValues, gap: Dp, active: Boolean, onRecommendation: (DiscoveryEntry) -> Unit,
    onArtistStation: (HomeArtistMix, String) -> Unit) {
    if (feed.featured.isEmpty()) return
    BoxWithConstraints {
        val width = landscapeLayout?.artworkWidth ?: ((if (isTabletContentLayout()) phoneLandscapeViewportWidth() else maxWidth) * HomeHeroWidthFraction).coerceIn(156.dp, 320.dp)
        val state = rememberLazyListState()
        val visibleKeys by remember(state) { derivedStateOf { state.layoutInfo.visibleItemsInfo.map { it.key }.toSet() } }
        val narrow = landscapeLayout != null
        val shape = RoundedCornerShape(if (narrow) 12.dp else 14.dp)
        val direction = androidx.compose.ui.platform.LocalLayoutDirection.current
        // Let the native 7dp shadow fade into the surrounding whitespace, instead of clipping at the LazyRow bounds.
        val railPadding = PaddingValues(start = margin.calculateStartPadding(direction), end = margin.calculateEndPadding(direction), top = 8.dp, bottom = 20.dp)
        StarsCardRail(state = state, contentPadding = railPadding, horizontalArrangement = Arrangement.spacedBy(gap), snapToStart = true) {
            items(feed.featured, key = HomeFeaturedCard::key) { card ->
                Box(animateTrackItem()) {
                when (card) {
                    is HomeFeaturedCard.Collection -> {
                        val title = stringResource(R.string.home_favorite_mix)
                        val names = remember(card) { card.tracks.flatMap(DeviceSong::artists).distinct().take(4).joinToString("、") }
                        val entry = remember(card, title) { homeRecommendationEntry(card.key, title, card.tracks) }
                        val origin = rememberAlbumOrigin(entry.route, if (narrow) 12.dp else 14.dp)
                        FeaturedArtworkCard(title, names, false, card.style, width, shape, narrow,
                            active = active && card.key in visibleKeys, origin = origin) {
                            origin.openRecommendation { onRecommendation(entry) }
                        }
                    }
                    is HomeFeaturedCard.Radio -> {
                        val title = stringResource(R.string.home_artist_mix, card.artist.title)
                        HomeArtistCard(card.mix, width, shape, narrow) { onArtistStation(card.mix, title) }
                    }
                    is HomeFeaturedCard.RecommendationRadio -> {
                        val title = stringResource(R.string.home_personal_radio)
                        FeaturedArtworkCard(title, "", true, card.style, width, shape, narrow,
                            active = active && card.key in visibleKeys) { onArtistStation(card.mix, title) }
                    }
                }
                }
            }
        }
    }
}

/** Personal collections and recommendation stations use the original dynamic templates. */
/** The recommendation lockup uses the app's own note-and-stars identity,
 * cropped to its mark instead of repeating the app name as plain text. */
@Composable
internal fun RecommendationBrandMark(modifier: Modifier, size: Dp, iconOnly: Boolean = false) {
    // Both the music mark and the actual wordmark contours live in a single vector.
    if (iconOnly) Image(painterResource(R.drawable.ic_recommendation_brand), "Stars Player", modifier.size(size * 1.3f))
    else Image(painterResource(R.drawable.ic_stars_brand_lockup), "Stars Player",
        modifier.size(size * 5.60705f, size))
}

@Composable
private fun FeaturedArtworkCard(title: String, artists: String, station: Boolean, style: HomeMixStyle,
    width: Dp, shape: RoundedCornerShape, narrow: Boolean, active: Boolean,
    origin: AlbumOrigin? = null, onOpen: () -> Unit) {
    val card = Modifier.width(width).aspectRatio(HomeHeroRatio)
    val anchor = if (origin == null) card else origin.recommendationAnchor(card)
    val phase = remember(origin, style) { origin?.recommendationPhase(style) }
    Box(anchor.shadow(7.dp, shape, clip = false)
        .clip(shape).background(style.ground).clickable(onClick = onOpen)) {
        HomeMixColorField(Modifier.matchParentSize(), active && origin?.recommendationInDetail != true,
            style, curated = !station, sharedPhase = phase)
        RecommendationBrandMark(Modifier.align(Alignment.TopEnd).padding(top = 10.dp, end = 12.dp), if (narrow) 11.dp else 13.dp)
        if (!station) MixedMusicText(title, Modifier.align(Alignment.Center).padding(horizontal = 15.dp),
            color = Color.White, fontSize = if (narrow) 22.sp else 28.sp,
            lineHeight = if (narrow) 26.sp else 33.sp, fontWeight = FontWeight.Bold,
            maxLines = 3, overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Column(Modifier.align(Alignment.BottomStart).padding(if (narrow) 10.dp else 15.dp)) {
            MixedMusicText(stringResource(if (station) R.string.home_radio_caption else R.string.home_personal_recommendation),
                color = Color.White, fontSize = if (narrow) 11.sp else 13.sp,
                fontWeight = FontWeight.SemiBold, maxLines = 1)
            if (station) MixedMusicText(title, color = Color.White,
                fontSize = if (narrow) 14.sp else 16.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!station && artists.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                MixedMusicText(artists, color = Color.White.copy(alpha = .84f), fontSize = if (narrow) 10.sp else 12.sp,
                    lineHeight = if (narrow) 13.sp else 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Artist radio keeps the legacy portrait collage, separate from full-bleed recommendation radio. */
@Composable
private fun HomeArtistCard(mix: HomeArtistMix, width: Dp, shape: RoundedCornerShape, narrow: Boolean,
    square: Boolean = false, onOpen: () -> Unit) {
    val route = mix.recommendationRoute
    if (route != null) {
        val style = homeDynamicStyle(route)
        Box(Modifier.width(width).aspectRatio(if (square) 1f else HomeHeroRatio)
            .clip(shape).background(style.ground).clickable(onClick = onOpen)) {
            HomeMixColorField(Modifier.matchParentSize(), false, style)
            if (width >= 100.dp) RecommendationBrandMark(Modifier.align(Alignment.TopEnd).padding(top = 5.dp, end = 6.dp), 8.dp)
        }
        return
    }
    val context = LocalContext.current
    val coverSource = LocalArtistCoverSource.current
    val portrait by rememberListArtwork(context, coverSource(mix.artist.route), if (square) 256 else 512)
    val album by rememberListArtwork(context, albumArtworkUri(mix.artist.cover.albumId), 256)
    val bitmap = portrait.bitmap ?: album.bitmap
    val tones by produceState(HomeArtistTones.Neutral, bitmap) {
        val art = bitmap ?: return@produceState
        value = withContext(Dispatchers.Default) { homeArtistTones(art) }
    }
    val collageWidth = if (square) width * .90f else width
    val related = remember(mix, coverSource) {
        val albums = mutableSetOf(mix.artist.cover.albumId)
        mix.related.distinctBy(HubGroup::route).mapNotNull { artist ->
            if (coverSource(artist.route) != null) artist
            else artist.tracks.firstOrNull { it.albumId > 0 && albums.add(it.albumId) }
                ?.let { artist.copy(cover = it) }
        }.take(2)
    }
    Box(Modifier.width(width).aspectRatio(if (square) 1f else HomeHeroRatio)
        .then(if (square) Modifier else Modifier.shadow(7.dp, shape, clip = false))
        .clip(shape).background(Brush.verticalGradient(listOf(tones.top, tones.bottom))).clickable(onClick = onOpen)) {
        Box(Modifier.offset(x = width * .075f, y = collageWidth * .05f).size(collageWidth * .59f)
            .clip(CircleShape).background(tones.disc), contentAlignment = Alignment.Center) {
            if (portrait.bitmap != null) ArtworkImage(portrait.bitmap, null, Modifier.fillMaxSize())
            else if (album.bitmap != null) ArtworkImage(album.bitmap, null,
                Modifier.fillMaxSize(.68f).clip(RoundedCornerShape(4.dp)))
            else if (portrait == ArtworkLoad.Missing && album == ArtworkLoad.Missing) {
                ArtistPlaceholder(Modifier.fillMaxSize())
            }
        }
        related.getOrNull(0)?.let { artist ->
            RadioArtistDisc(artist, Modifier.offset(x = collageWidth * .595f, y = collageWidth * .48f)
                .size(collageWidth * .33f), tones.disc, square)
        }
        related.getOrNull(1)?.let { artist ->
            RadioArtistDisc(artist, Modifier.offset(x = collageWidth * .31f, y = collageWidth * .66f)
                .size(collageWidth * .29f), tones.disc, square)
        }
        if (!square || width >= 100.dp) {
            RecommendationBrandMark(Modifier.align(Alignment.TopEnd).padding(top = if (square) 5.dp else 10.dp,
                end = if (square) 6.dp else 12.dp), if (square) 8.dp else if (narrow) 11.dp else 13.dp)
        }
        if (!square) {
            Column(Modifier.align(Alignment.BottomStart).padding(if (narrow) 10.dp else 15.dp)) {
                MixedMusicText(stringResource(R.string.home_artist_works, mix.artist.title),
                    color = Color.White.copy(alpha = .78f), fontSize = if (narrow) 11.sp else 13.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(2.dp))
                MixedMusicText(stringResource(R.string.home_artist_mix, mix.artist.title),
                    color = Color.White, fontSize = if (narrow) 14.sp else 16.sp,
                    fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun RadioArtistDisc(artist: HubGroup, modifier: Modifier, tint: Color, square: Boolean) {
    val context = LocalContext.current
    val portrait by rememberListArtwork(context, LocalArtistCoverSource.current(artist.route), if (square) 144 else 256)
    val album by rememberListArtwork(context, albumArtworkUri(artist.cover.albumId), 144)
    Box(modifier.clip(CircleShape).background(tint), contentAlignment = Alignment.Center) {
        if (portrait.bitmap != null) ArtworkImage(portrait.bitmap, null, Modifier.fillMaxSize())
        else if (album.bitmap != null) ArtworkImage(album.bitmap, null,
            Modifier.fillMaxSize(.58f).clip(RoundedCornerShape(3.dp)))
        else if (portrait == ArtworkLoad.Missing && album == ArtworkLoad.Missing)
            ArtistPlaceholder(Modifier.fillMaxSize())
    }
}
internal fun LazyListScope.homeAlbumRail(section: HomeAlbumRail, margin: PaddingValues, gap: Dp,
    landscape: Boolean, onOpen: (String) -> Unit, recentState: LazyListState? = null,
    titleRes: Int? = null, onMore: (() -> Unit)? = null) {
    if (section.albums.isEmpty()) return
    item(section.key + ":heading") {
        Box(animateTrackItem()) {
        if (section.source != null) HomeSimilarHeading(section.source, margin, landscape, onOpen)
        else {
            val title = when {
                titleRes != null -> stringResource(titleRes)
                section.decade != null -> stringResource(R.string.home_decade, section.decade)
                section.artist != null -> stringResource(R.string.home_related_artist, section.artist.title)
                else -> section.title
            }
            HomeShelfHeading(title, margin, landscape, onOpen = onMore)
        }
        }
    }
    item(section.key + ":rail") {
        if (recentState != null) {
            val first = section.albums.firstOrNull()?.route
            val previous = remember(recentState) { arrayOfNulls<String>(1) }
            SideEffect {
                val old = previous[0]
                previous[0] = first
                if (old != null && old != first && recentState.firstVisibleItemIndex == 0 &&
                    recentState.firstVisibleItemScrollOffset == 0) recentState.requestScrollToItem(0)
            }
        }
        Box(animateTrackItem()) {
            HomeAlbumRailContent(section.albums, margin, gap, landscape, recentState ?: rememberLazyListState(), onOpen)
        }
    }
}
// The station provider is intentionally absent for now. Real station artwork and
// play/navigation callbacks can reuse this shelf without adding mock streams.
internal data class HomeStationCard(val id: String, val title: String, val artwork: @Composable BoxScope.() -> Unit)

@Composable
internal fun HomeRadioShelf(stations: List<HomeStationCard>, margin: PaddingValues, gap: Dp, landscape: Boolean,
    onStation: (HomeStationCard) -> Unit) {
    if (stations.isEmpty()) return
    Column {
        HomeShelfHeading(stringResource(R.string.home_radio_for_you), margin, landscape)
        BoxWithConstraints {
            val width = phoneLandscapeShelfArtwork() ?: (maxWidth * HomeAlbumWidthFraction).coerceIn(106.dp, 216.dp)
            StarsCardRail(contentPadding = margin, horizontalArrangement = Arrangement.spacedBy(gap), snapToStart = true) {
                items(stations, key = HomeStationCard::id) { station ->
                    Column(animateTrackItem().width(width).clickable { onStation(station) }) {
                        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(6.dp)), content = station.artwork)
                        MixedMusicText(station.title, Modifier.padding(top = 5.dp), color = GlasmioTheme.colors.content,
                            fontSize = if (landscape) 12.sp else 13.sp, lineHeight = if (landscape) 15.sp else 16.sp, fontWeight = FontWeight.Medium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        MixedMusicText(stringResource(R.string.home_radio_caption), color = GlasmioTheme.colors.secondaryContent,
                            fontSize = if (landscape) 11.sp else 12.sp, lineHeight = if (landscape) 13.sp else 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
@Composable
internal fun HomeSavedRecommendationArtwork(entry: DiscoveryEntry, modifier: Modifier, active: Boolean = false, fullBleed: Boolean = false,
    sharedPhase: MutableFloatState? = null) {
    val route = libraryRecommendationSource(entry.route) ?: entry.route
    val style = homeRecommendationStyle(route)
    if (style == null) {
        DiscoveryPlaylistArtwork(entry, modifier)
        return
    }
    BoxWithConstraints(modifier.then(if (fullBleed) Modifier else Modifier.clip(RoundedCornerShape(6.dp))).background(style.ground)) {
        HomeMixColorField(Modifier.matchParentSize(), active, style, curated = isCuratedHomeRecommendation(route), sharedPhase = sharedPhase)
        if (!fullBleed) MixedMusicText(entry.title, Modifier.align(Alignment.Center).padding(horizontal = 5.dp),
            color = Color.White, fontSize = (maxWidth.value * .115f).coerceIn(10f, if (fullBleed) 43f else 30f).sp,
            fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (!fullBleed) RecommendationBrandMark(Modifier.align(Alignment.TopEnd).padding(4.dp),
            (maxWidth.value * .075f).coerceIn(6f, 12f).dp, iconOnly = maxWidth < 80.dp)
    }
}
internal fun LazyListScope.homeRecentRail(cards: List<HomeRecentCard>, margin: PaddingValues, gap: Dp,
    landscape: Boolean, state: LazyListState, onOpen: (String) -> Unit, onMore: () -> Unit,
    onArtistStation: (HomeArtistMix, String) -> Unit, onPlaylist: (HomeRecentCard.Playlist) -> Unit,
    coverFor: (String) -> android.net.Uri?, albumIdsFor: (String) -> List<Long>, featuredAbove: Boolean = false) {
    if (cards.isEmpty()) return
    item("recent:heading") {
        Box(animateTrackItem()) {
            HomeShelfHeading(stringResource(R.string.hub_recently_played), margin, landscape, onOpen = onMore,
                shadowSpace = if (featuredAbove) 15.dp else 0.dp)
        }
    }
    item("recent:rail") {
        val first = cards.firstOrNull()?.key
        val prior = remember(state) { arrayOfNulls<String>(1) }
        SideEffect {
            val old = prior[0]
            prior[0] = first
            if (old != null && first != old && state.firstVisibleItemIndex == 0 &&
                state.firstVisibleItemScrollOffset == 0) state.requestScrollToItem(0)
        }
        BoxWithConstraints(animateTrackItem()) {
            val width = phoneLandscapeShelfArtwork() ?: (maxWidth * HomeAlbumWidthFraction).coerceIn(106.dp, 216.dp)
            StarsCardRail(state = state, contentPadding = margin, horizontalArrangement = Arrangement.spacedBy(gap), snapToStart = true) {
                items(cards, key = HomeRecentCard::key) { card ->
                    when (card) {
                        is HomeRecentCard.Album -> {
                            val album = card.group
                            val origin = rememberAlbumOrigin(card.destination, 6.dp)
                            Column(animateTrackItem().width(width).albumPreviewAction(album) { origin.open(onOpen) }) {
                                origin.Artwork(album.cover, Modifier.fillMaxWidth().aspectRatio(1f), 448)
                                HomeRecentCaption(album.title, album.subtitle, landscape)
                            }
                        }
                        is HomeRecentCard.Radio -> {
                            val play = { onArtistStation(card.mix, card.station.title) }
                            Column(animateTrackItem().width(width).clickable(onClick = play)) {
                                HomeArtistCard(card.mix, width, RoundedCornerShape(6.dp), narrow = true, square = true, onOpen = play)
                                HomeRecentCaption(card.station.title, stringResource(R.string.home_radio_caption), landscape)
                            }
                        }
                        is HomeRecentCard.Playlist -> {
                            val origin = if (card.local == null && isHomeRecommendationRoute(card.entry.route))
                                rememberAlbumOrigin(card.entry.route) else null
                            Column(animateTrackItem().width(width).clickable {
                                if (origin != null) origin.openRecommendation { onPlaylist(card) } else onPlaylist(card)
                            }) {
                                val art = Modifier.fillMaxWidth().aspectRatio(1f)
                                RecentPlaylistArtwork(card, if (origin != null) origin.recommendationAnchor(art) else art, width, coverFor, albumIdsFor, origin = origin)
                                HomeRecentCaption(card.entry.title, stringResource(R.string.library_playlists), landscape)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeRecentCaption(title: String, subtitle: String, landscape: Boolean) {
    MixedMusicText(title, Modifier.padding(top = 5.dp), color = GlasmioTheme.colors.content,
        fontSize = if (landscape) 12.sp else 13.sp, lineHeight = if (landscape) 15.sp else 16.sp,
        fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    MixedMusicText(subtitle, color = GlasmioTheme.colors.secondaryContent,
        fontSize = if (landscape) 11.sp else 12.sp, lineHeight = if (landscape) 13.sp else 15.sp,
        maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
internal fun RecentHomeListRow(card: HomeRecentCard, modifier: Modifier, onOpen: (String) -> Unit,
    onStation: (HomeArtistMix, String) -> Unit, onPlaylist: (HomeRecentCard.Playlist) -> Unit,
    coverFor: (String) -> android.net.Uri?, albumIdsFor: (String) -> List<Long>, featuredAbove: Boolean = false) {
    when (card) {
        is HomeRecentCard.Album -> {
            val album = card.group
            val origin = rememberAlbumOrigin(card.destination)
            Row(modifier.fillMaxWidth().albumPreviewAction(album) { origin.open(onOpen) }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                origin.Artwork(album.cover, Modifier.size(45.dp), 144)
                Column(Modifier.weight(1f).padding(horizontal = 11.dp)) {
                    HomeRecentCaption(album.title, album.subtitle, false)
                }
                EntryChevron()
            }
        }
        is HomeRecentCard.Radio -> {
            val play = { onStation(card.mix, card.station.title) }
            Row(modifier.fillMaxWidth().clickable(onClick = play).padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                HomeArtistCard(card.mix, 45.dp, RoundedCornerShape(5.dp), narrow = true, square = true, onOpen = play)
                Column(Modifier.weight(1f).padding(horizontal = 11.dp)) {
                    HomeRecentCaption(card.station.title, stringResource(R.string.home_radio_caption), false)
                }
            }
        }
        is HomeRecentCard.Playlist -> {
            val origin = if (card.local == null && isHomeRecommendationRoute(card.entry.route))
                rememberAlbumOrigin(card.entry.route) else null
            Row(modifier.fillMaxWidth().clickable {
                if (origin != null) origin.openRecommendation { onPlaylist(card) } else onPlaylist(card)
            }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                val art = Modifier.size(45.dp)
                RecentPlaylistArtwork(card, if (origin != null) origin.recommendationAnchor(art) else art, 45.dp, coverFor, albumIdsFor, origin = origin)
                Column(Modifier.weight(1f).padding(horizontal = 11.dp)) {
                    HomeRecentCaption(card.entry.title, stringResource(R.string.library_playlists), false)
                }
                EntryChevron()
            }
        }
    }
}
@Composable
private fun RecentPlaylistArtwork(card: HomeRecentCard.Playlist, modifier: Modifier, size: Dp,
    coverFor: (String) -> android.net.Uri?, albumIdsFor: (String) -> List<Long>, featuredAbove: Boolean = false,
    origin: AlbumOrigin? = null) {
    val local = card.local
    if (local != null) {
        val origin = rememberPlaylistEntryOrigin(local, 6.dp)
        PlaylistEntryArtwork(local, coverFor, albumIdsFor, origin, modifier, size)
    } else {
        val style = homeRecommendationStyle(libraryRecommendationSource(card.entry.route) ?: card.entry.route)
        val phase = remember(origin, style) { if (style != null) origin?.recommendationPhase(style) else null }
        HomeSavedRecommendationArtwork(card.entry, modifier, sharedPhase = phase)
    }
}
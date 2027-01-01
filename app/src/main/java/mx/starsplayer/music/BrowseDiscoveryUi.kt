package mx.starsplayer.music

import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.lerp
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.scaffold.GlasmioOverscrollHost
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun DiscoveryEntry.displayTitle(): String = when (titleRes) {
    R.string.smart_genre_picks -> stringResource(R.string.smart_genre_picks, title)
    null -> title
    else -> stringResource(titleRes)
}

@Composable
internal fun DiscoveryEntry.styleName(): String = when (titleRes) {
    R.string.smart_game -> stringResource(R.string.smart_style_game)
    R.string.smart_anime -> stringResource(R.string.smart_style_anime)
    R.string.smart_screen, R.string.smart_soundtrack -> stringResource(R.string.smart_style_soundtrack)
    R.string.smart_chinese_style -> stringResource(R.string.smart_style_chinese)
    R.string.smart_instrumental -> stringResource(R.string.smart_style_instrumental)
    R.string.smart_mandopop, R.string.smart_mandopop_new -> stringResource(R.string.smart_style_mandopop)
    R.string.smart_love -> stringResource(R.string.smart_style_love)
    R.string.smart_electronic -> stringResource(R.string.smart_style_electronic)
    R.string.smart_rock -> stringResource(R.string.smart_style_rock)
    R.string.smart_jazz -> stringResource(R.string.smart_style_jazz)
    R.string.smart_classical -> stringResource(R.string.smart_style_classical)
    R.string.smart_folk -> stringResource(R.string.smart_style_folk)
    R.string.smart_hiphop -> stringResource(R.string.smart_style_hiphop)
    R.string.smart_autumn, R.string.smart_winter -> stringResource(R.string.smart_style_seasonal)
    R.string.smart_genre_picks -> title
    else -> ""
}

@Composable
private fun DiscoveryEntry.updateLabel(): String =
    stringResource(if (isNew) R.string.browse_new_album else R.string.browse_updated_album)

@Composable
internal fun BrowseUpdateRail(entries: List<DiscoveryEntry>, state: LazyListState, margin: PaddingValues,
    gap: Dp, landscape: Boolean, onOpen: (String) -> Unit) {
    BoxWithConstraints(Modifier.padding(top = rootBrowseFirstInset(landscape))) {
        val width = if (landscape) maxWidth * .382f else ((if (isTabletContentLayout()) phoneLandscapeViewportWidth() else maxWidth) * BrowseHeroWidthFraction).coerceIn(218.dp, 450.dp)
        val direction = LocalLayoutDirection.current
        val padding = PaddingValues(start = margin.calculateStartPadding(direction), end = margin.calculateEndPadding(direction), bottom = 8.dp)
        val first = entries.firstOrNull()?.route
        val previous = remember(state) { arrayOfNulls<String>(1) }
        SideEffect {
            if (previous[0] != null && previous[0] != first && state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset == 0)
                state.requestScrollToItem(0)
            previous[0] = first
        }
        StarsCardRail(state = state, contentPadding = padding, horizontalArrangement = Arrangement.spacedBy(gap), snapToStart = true) {
            items(entries, key = DiscoveryEntry::route) { entry ->
                val open = rememberCenteredCardOpen(entry.route, onOpen)
                Box(animateTrackItem()) { DiscoveryUpdateCard(entry, width, landscape, open) }
            }
        }
    }
}

@Composable
private fun DiscoveryUpdateCard(entry: DiscoveryEntry, width: Dp, landscape: Boolean, open: () -> Unit) {
    val title = entry.displayTitle()
    val subtitle = entry.subtitle
    val count = entry.tracks.size
    val summary = pluralStringResource(R.plurals.hub_song_count, count, count)
    val shape = RoundedCornerShape(if (landscape) 10.dp else 13.dp)
    Column(Modifier.width(width).clickable(onClick = open)) {
        MixedMusicText(entry.updateLabel(), color = GlasmioTheme.colors.secondaryContent,
            fontSize = if (landscape) 10.sp else 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        MixedMusicText(title, color = GlasmioTheme.colors.content, fontSize = if (landscape) 15.sp else 17.sp,
            lineHeight = if (landscape) 17.sp else 20.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        MixedMusicText(subtitle, color = GlasmioTheme.colors.secondaryContent, fontSize = if (landscape) 12.sp else 15.sp,
            lineHeight = if (landscape) 15.sp else 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(7.dp))
        Box(Modifier.fillMaxWidth().aspectRatio(BrowseHeroAspectRatio).shadow(6.dp, shape, clip = false).clip(shape)) {
            DiscoveryAlbumBanner(entry, width, landscape, summary)
        }
    }
}

@Composable
private fun BoxScope.DiscoveryAlbumBanner(entry: DiscoveryEntry, width: Dp, landscape: Boolean, summary: String) {
    val context = LocalContext.current
    val coverUri = remember(entry.tracks) { entry.tracks.firstOrNull()?.let(::songArtworkUri) }
    val coverLoader = rememberListArtwork(context, coverUri, 512)
    val cover by coverLoader
    val portraitSource = LocalArtistCoverSource.current
    val portraitUri = entry.artistRoute?.let(portraitSource)
    val photoLoader = rememberListArtwork(context, portraitUri, 704)
    val photo by photoLoader
    val artwork = cover.bitmap
    val portrait = photo.bitmap
    val tones by produceState(HomeArtistTones.Neutral, artwork) {
        val bitmap = artwork ?: return@produceState
        value = withContext(Dispatchers.Default) { homeArtistTones(bitmap) }
    }
    if (portrait != null) {
        Image(portrait.asImageBitmap(), null, Modifier.matchParentSize().then(photoLoader.fade), contentScale = ContentScale.Crop)
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent, Color.Black.copy(alpha = .72f)))))
        MixedMusicText(summary, Modifier.align(Alignment.BottomStart).padding(start = 10.dp, bottom = 10.dp, end = width * .19f),
            color = Color.White, fontSize = if (landscape) 11.sp else 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Box(Modifier.align(Alignment.BottomEnd).padding(9.dp).size(width * .16f).clip(RoundedCornerShape(4.dp))) {
            if (artwork != null) ArtworkImage(artwork, null, Modifier.matchParentSize().then(coverLoader.fade))
        }
    } else {
        Box(Modifier.matchParentSize().background(Brush.linearGradient(listOf(tones.bottom, tones.top))))
        Box(Modifier.align(Alignment.CenterEnd).padding(end = width * .067f).size(width * .47f).clip(RoundedCornerShape(4.dp))) {
            if (artwork != null) ArtworkImage(artwork, null, Modifier.matchParentSize().then(coverLoader.fade))
            else if (cover == ArtworkLoad.Missing) ArtworkImage(null, null, Modifier.matchParentSize())
        }
        Column(Modifier.align(Alignment.CenterStart).padding(start = width * .062f).width(width * .35f)) {
            MixedMusicText(entry.title, color = Color.White, fontSize = if (landscape) 15.sp else 22.sp,
                lineHeight = if (landscape) 19.sp else 27.sp, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            MixedMusicText(entry.subtitle, color = Color.White.copy(alpha = .86f),
                fontSize = if (landscape) 11.sp else 13.sp, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun DiscoveryCoverImage(song: DeviceSong, modifier: Modifier, pixels: Int) {
    val loader = rememberListArtwork(LocalContext.current, remember(song.id, song.albumId, song.artworkStamp) { songArtworkUri(song) }, pixels)
    val load by loader
    if (load.bitmap != null) ArtworkImage(load.bitmap, null, modifier.then(loader.fade))
}

@Composable
internal fun DiscoveryPlaylistArtwork(entry: DiscoveryEntry, modifier: Modifier) {
    val context = LocalContext.current
    val coverUri = remember(entry.cover) { entry.cover?.let(Uri::parse) }
    val customLoader = rememberListArtwork(context, coverUri, 448)
    val custom by customLoader
    val palette = remember(entry.route, entry.title, entry.tracks, entry.artworkTemplate) {
        (entry.artworkTemplate ?: playlistCoverTemplate(entry.route, entry.title, entry.tracks.map(DeviceSong::genre))).palette
    }
    val template = remember(palette) { generatedPlaylistArtwork(palette).asImageBitmap() }
    Box(modifier.clip(RoundedCornerShape(6.dp)).background(palette.bottom)) {
        val art = custom.bitmap
        if (art != null) {
            Image(art.asImageBitmap(), null, Modifier.matchParentSize().then(customLoader.fade), contentScale = ContentScale.Crop)
        } else {
            Image(template, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        }
    }
}

@Composable
internal fun BrowseDiscoveryDetail(entry: DiscoveryEntry, list: LazyListState, top: Dp, bottom: Dp,
    onPlay: (Boolean) -> Unit, saved: Boolean, onSave: () -> Unit, row: @Composable (DeviceSong) -> Unit) {
    val title = entry.displayTitle()
    val landscape = isPhoneLandscapeLayout()
    val sides = phoneLandscapePageSides(18.dp).contentPadding(0.dp)
    CollectionScrollChrome(title, list, top, Modifier.fillMaxSize(), ground = starsPageBackground()) { titleProgress ->
        StarsScrollableBody {
            LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(top = top +
                (if (landscape) PhoneLandscapeCollectionBodyTop else 56.dp), bottom = bottom)) {
                if (!landscape) item(LibraryBigTitleSlot) {
                    HubTitle(title, Modifier.libraryLargeTitleMotion { titleProgress.value }.padding(horizontal = 18.dp).padding(bottom = 12.dp))
                }
                item("discovery-cover") {
                    Column(Modifier.fillMaxWidth().tabletCollectionMaskRow().padding(sides), horizontalAlignment = Alignment.CenterHorizontally) {
                        DiscoveryPlaylistArtwork(entry, Modifier.size(if (landscape) 120.dp else 192.dp))
                        Spacer(Modifier.height(12.dp))
                        val n = entry.tracks.size
                        MixedMusicText(pluralStringResource(R.plurals.hub_song_count, n, n), color = GlasmioTheme.colors.secondaryContent,
                            fontSize = 13.sp)
                        Spacer(Modifier.height(16.dp))
                        if (entry.tracks.isNotEmpty()) LibraryPlaybackButtons({ onPlay(false) }, { onPlay(true) })
                        if (entry.kind == DiscoveryKind.SmartPlaylist || entry.kind == DiscoveryKind.LocalPlaylist) {
                            MixedMusicText(stringResource(if (entry.kind == DiscoveryKind.LocalPlaylist) R.string.browse_open_library_playlist else if (saved) R.string.browse_playlist_saved else R.string.browse_save_playlist),
                                Modifier.padding(top = 12.dp).clip(RoundedCornerShape(50))
                                    .clickable(enabled = entry.kind == DiscoveryKind.LocalPlaylist || !saved, onClick = onSave).padding(horizontal = 24.dp, vertical = 10.dp),
                                color = if (saved && entry.kind == DiscoveryKind.SmartPlaylist) GlasmioTheme.colors.secondaryContent else GlasmioTheme.colors.content,
                                fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        }
                        Spacer(Modifier.height(14.dp))
                    }
                }
                items(entry.tracks, key = DeviceSong::id) { track ->
                    if (LocalTabletCollectionMaskTracker.current != null) Box(Modifier.tabletCollectionMaskRow()) { row(track) }
                    else row(track)
                }
            }
        }
    }
}

package mx.starsplayer.music

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.neoruaa.glasmio.core.GlasmioTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal const val BrowseHeroWidthFraction = .845f
internal const val BrowseHeroAspectRatio = 1.5f
internal const val BrowseSongRows = 4

@Composable
internal fun BrowseSpotlights(feed: BrowseFeed, margin: PaddingValues, gap: Dp, landscape: Boolean,
    state: LazyListState, onOpen: (String) -> Unit) {
    BoxWithConstraints {
        val width = phoneLandscapeShelfArtwork() ?: (maxWidth * HomeAlbumWidthFraction).coerceIn(106.dp, 216.dp)
        StarsCardRail(state = state, contentPadding = margin, horizontalArrangement = Arrangement.spacedBy(gap), snapToStart = true) {
            items(feed.charts, key = { it.shelf.route }) { chart ->
                val title = stringResource(chart.shelf.label)
                val origin = rememberAlbumOrigin(chart.shelf.route, 6.dp)
                val open = { origin.openRecommendation { onOpen(chart.shelf.route) } }
                Column(animateTrackItem().width(width).clickable(onClick = open)) {
                    BrowseChartCover(chart, origin.recommendationAnchor(Modifier.fillMaxWidth().aspectRatio(1f)).clip(RoundedCornerShape(6.dp)))
                    MixedMusicText(title, Modifier.padding(top = 5.dp), color = GlasmioTheme.colors.content,
                        fontSize = if (landscape) 12.sp else 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                    MixedMusicText("Stars Player", color = GlasmioTheme.colors.secondaryContent,
                        fontSize = 12.sp, maxLines = 1)
                }
            }
        }
    }
}

internal fun LazyListScope.browseAlbumRail(key: String, title: Int, albums: List<HubGroup>, margin: PaddingValues,
    gap: Dp, landscape: Boolean, onMore: () -> Unit, onOpen: (String) -> Unit) {
    if (albums.isEmpty()) return
    item("$key-heading") { Box(animateTrackItem()) { HomeShelfHeading(stringResource(title), margin, landscape, onOpen = onMore) } }
    item("$key-shelf") { Box(animateTrackItem()) { HomeAlbumRailContent(albums.take(12), margin, gap, landscape, onOpen = onOpen) } }
}

@Composable
internal fun BrowseSongShelf(tracks: List<DeviceSong>, margin: PaddingValues, gap: Dp, landscape: Boolean,
    row: @Composable (DeviceSong, List<DeviceSong>, Boolean) -> Unit) {
    BoxWithConstraints {
        val width = if (landscape) maxWidth * .382f else ((if (isTabletContentLayout()) phoneLandscapeViewportWidth() else maxWidth) * BrowseHeroWidthFraction).coerceIn(218.dp, 450.dp)
        val pages = remember(tracks) { tracks.take(20).chunked(BrowseSongRows) }
        StarsCardRail(contentPadding = margin, horizontalArrangement = Arrangement.spacedBy(gap), snapToStart = true) {
            items(pages, key = { it.first().id }) { page ->
                Column(animateTrackItem().width(width)) {
                    page.forEachIndexed { i, song -> key(song.id) { row(song, tracks, i != page.lastIndex) } }
                }
            }
        }
    }
}

@Composable
internal fun BrowseArtistShelf(artists: List<HubGroup>, margin: PaddingValues, gap: Dp, landscape: Boolean,
    onOpen: (String) -> Unit) {
    BoxWithConstraints {
        val width = phoneLandscapeShelfArtwork() ?: (maxWidth * HomeAlbumWidthFraction).coerceIn(106.dp, 216.dp)
        val pages = remember(artists) { artists.take(16).chunked(if (landscape) 1 else 2) }
        StarsCardRail(contentPadding = margin, horizontalArrangement = Arrangement.spacedBy(gap), snapToStart = true) {
            items(pages, key = { it.first().route }) { page ->
                Column(animateTrackItem().width(width), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    page.forEach { artist ->
                        key(artist.route) {
                            val open = rememberCenteredCardOpen(artist.route, onOpen)
                            Column(Modifier.fillMaxWidth().clickable(onClick = open)) {
                                ArtistListCover(artist.route, Modifier.fillMaxWidth().aspectRatio(1f))
                                MixedMusicText(artist.title, Modifier.padding(top = 5.dp), color = GlasmioTheme.colors.content,
                                    fontSize = if (landscape) 12.sp else 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}

package mx.starsplayer.music

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

internal const val DetailAlbumWarmLimit = 6
internal const val DetailArtworkWarmLimit = 3

/** The leading cards of each visible shelf compete before any shelf's distant
 * cards. Resolve to the full catalog because saved views may contain only part
 * of an album, while the opening snapshot requires its complete metadata. */
internal fun detailWarmupAlbums(
    catalog: HubCatalog,
    shelves: List<List<HubGroup>>,
    limit: Int = DetailAlbumWarmLimit,
): List<HubGroup> {
    if (limit <= 0) return emptyList()
    val seen = HashSet<String>()
    val result = ArrayList<HubGroup>(limit)
    val max = shelves.maxOfOrNull { it.size } ?: 0
    for (index in 0 until max) {
        for (shelf in shelves) {
            val route = shelf.getOrNull(index)?.route ?: continue
            val full = catalog.groups[route] ?: continue
            if (!isAlbumRoute(full.route) || full.cover.albumTitleMissing || !seen.add(route)) continue
            result.add(full)
            if (result.size >= limit) return result
        }
    }
    return result
}

internal data class PlaylistWarmTarget(val albumIds: List<Long>, val cover: Uri?)
internal data class ListEntryWarmTarget(val uri: Uri, val pixels: Int)
internal data class DetailOriginalWarmTarget(val songId: Long, val pixels: Int)
internal data class GridOriginalWarmTarget(val songId: Long, val dateAdded: Long, val pixels: Int, val stamp: String = "")

private class WarmedNavigationEntries {
    val albumTags = HashSet<String>()
    val albumArt = HashSet<Long>()
    val detailOriginals = HashSet<DetailOriginalWarmTarget>()
    val gridOriginals = HashSet<GridOriginalWarmTarget>()
    val artists = HashSet<Uri>()
    val listImages = HashSet<ListEntryWarmTarget>()
    val playlists = HashSet<PlaylistWarmTarget>()
}

/** Only real shared caches, not hidden UI compositions. Start after the real
 * page has drawn, after a short quiet interval, and cancel when navigating,
 * scrolling, editing Search, expanding playback or leaving the foreground.
 * Native decoding can complete one in-flight job, never a backlog of jobs. */
@Composable
internal fun WarmNavigationEntries(
    lifecycle: Lifecycle,
    revision: Int,
    albums: List<HubGroup>,
    artistCovers: List<Uri>,
    playlists: List<PlaylistWarmTarget>,
    listImages: List<ListEntryWarmTarget>,
    detailOriginal: DetailOriginalWarmTarget?,
    gridOriginals: List<GridOriginalWarmTarget>,
    eligible: () -> Boolean,
) {
    val context: Context = LocalContext.current.applicationContext
    val latestEligible = rememberUpdatedState(eligible)
    val completed = remember(revision) { WarmedNavigationEntries() }
    LaunchedEffect(context, lifecycle, revision, albums, artistCovers, playlists, listImages,
        detailOriginal, gridOriginals) {
        if (revision <= 0) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            snapshotFlow { latestEligible.value() }.collectLatest { idle ->
                if (!idle) return@collectLatest
                // Avoid the startup loader's own fade and competing first-frame work.
                delay(350)
                // The real next entry (not a hidden composition) gets only its leading
                // visible thumbnails, before competing detail preloads. Existing LRU bounds
                // stay unchanged. Missing covers remain eligible for later retries.
                for (target in listImages) {
                    if (!latestEligible.value()) break
                    if (target !in completed.listImages) {
                        if (prepareListEntryArtwork(context, target.uri, target.pixels)) completed.listImages.add(target)
                        delay(35)
                    }
                }
                // At most two likely grid originals, no second image cache or disk encoding.
                for (target in gridOriginals.take(2)) {
                    if (!latestEligible.value()) return@collectLatest
                    if (target !in completed.gridOriginals) {
                        prepareGridEntryArtwork(context, target.songId, target.dateAdded, target.pixels, target.stamp)
                        completed.gridOriginals.add(target)
                        delay(100)
                    }
                }
                for ((index, album) in albums.withIndex()) {
                    if (!latestEligible.value()) break
                    // The first likely detail cards also get the exact 768px image
                    // and a GPU upload request, with the existing bounded cache.
                    if (index < DetailArtworkWarmLimit && album.cover.albumId > 0 &&
                        album.cover.albumId !in completed.albumArt) {
                        prepareAlbumSurfaceColor(context, album.cover, revision)
                        prepareAlbumDetailArtwork(context, album.cover)
                        completed.albumArt.add(album.cover.albumId)
                        delay(100)
                    }
                    if (album.route !in completed.albumTags) {
                        prepareAlbumDetailMetadata(context, album, revision)
                        prepareAlbumSurfaceColor(context, album.cover, revision)
                        completed.albumTags.add(album.route)
                        delay(100)
                    }
                    // Warm one native detail original after the data and fallback image
                    // needed by its transition; the large LRU remains at 20 MiB.
                    if (index == 0 && detailOriginal != null &&
                        detailOriginal !in completed.detailOriginals && latestEligible.value()) {
                        prepareLargeAlbumArtwork(context, detailOriginal.songId, detailOriginal.pixels, revision)
                        completed.detailOriginals.add(detailOriginal)
                        delay(100)
                    }
                }
                for (uri in artistCovers.take(1)) {
                    if (!latestEligible.value()) break
                    if (uri !in completed.artists) {
                        prepareFullArtistCover(context, uri)
                        completed.artists.add(uri)
                        delay(100)
                    }
                }
                for (target in playlists.take(2)) {
                    if (!latestEligible.value()) break
                    if (target !in completed.playlists) {
                        if (target.cover != null) preparePlaylistPagePalette(context, target.albumIds, target.cover)
                        completed.playlists.add(target)
                        delay(100)
                    }
                }
            }
        }
    }
}
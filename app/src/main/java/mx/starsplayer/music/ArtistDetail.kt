package mx.starsplayer.music

import android.net.Uri
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.Shader
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import io.github.neoruaa.glasmio.ui.GlasmioMixedText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onLayoutRectChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.ui.GlasmioAlertDialog
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonSpec
import io.github.neoruaa.glasmio.icons.SfIcon
import mx.starsplayer.music.ui.theme.StarsPlayerTheme

internal val LocalArtistCoverSource = staticCompositionLocalOf<(String) -> Uri?> { { null } }

internal fun isLibraryArtistDetail(route: String): Boolean = route.startsWith("libraryArtist:")
internal fun isFullArtistDetail(route: String): Boolean = route.startsWith("hubArtist:")
internal fun libraryArtistDetailRoute(route: String): String =
    if (isFullArtistDetail(route)) "libraryArtist:" + route.removePrefix("hubArtist:") else route

internal fun artistContentRoute(route: String): String =
    if (isLibraryArtistDetail(route)) "hubArtist:" + route.removePrefix("libraryArtist:") else route

internal fun artistDetailAlbums(artist: HubGroup, catalog: HubCatalog): List<HubGroup> =
    artist.tracks.asSequence().mapNotNull { catalog.groups[it.hubAlbumRoute()] }
        .distinctBy(HubGroup::route)
        .sortedWith(compareByDescending<HubGroup> { album -> album.tracks.maxOfOrNull { it.year } ?: 0 }
            .thenByDescending { album -> album.tracks.maxOfOrNull { it.dateAdded } ?: 0L }
            .thenBy(HubGroup::title))
        .toList()

internal const val ArtistHeroSlot = "artist-hero-art"
internal val ArtistDetailContentInset = 18.dp

internal val ArtistNoArtworkSurface = Color(0xFF333333)

// Artwork itself fills a full-width square; the artist title sits near its lower
// edge. Without an image, keep the name and controls close to the toolbar.
internal fun artistPortraitHeroSlotHeight(width: Dp, statusTop: Dp, hasArtwork: Boolean): Dp =
    if (hasArtwork) width * .86f else maxOf(width * .30f, statusTop + 46.dp)

internal fun artistPortraitArtworkHeight(width: Dp): Dp = width * 1.30f

internal fun artistHeroFrostProgress(firstIndex: Int, scrollOffset: Int, heroHeightPx: Float): Float =
    if (firstIndex > 0) 1f else (scrollOffset.coerceAtLeast(0) / heroHeightPx.coerceAtLeast(1f)).coerceIn(0f, 1f)

internal data class ArtistPortraitScrollPose(val translationY: Float, val opacity: Float, val frost: Float)

/** The title travels with the list; the portrait rises at a slower rate behind it.
 * Keep the picture clear until the name and buttons overlap the face, then frost
 * and fade into the solid bottom color. This is tied directly to scroll position,
 * so reverse scrolling restores the same pose without a separate animation clock. */
internal fun artistPortraitScrollPose(firstIndex: Int, scrollOffset: Int, heroHeightPx: Float): ArtistPortraitScrollPose {
    val progress = artistHeroFrostProgress(firstIndex, scrollOffset, heroHeightPx)
    fun ease(start: Float, end: Float): Float {
        val t = ((progress - start) / (end - start)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
    return ArtistPortraitScrollPose(
        translationY = -heroHeightPx.coerceAtLeast(0f) * progress * .40f,
        opacity = 1f - ease(.49f, .90f),
        frost = ease(.48f, .76f),
    )
}

private const val ArtistTitleIndex = 1 // Immediately follows the hero slot.

internal fun artistHeroTopPull(scrollOffset: Int, viewportTop: Int, slotTop: Int): Float {
    // Ignore a cached slot position while the list is still scrolling normally.
    if (scrollOffset != 0 || viewportTop == Int.MIN_VALUE || slotTop == Int.MIN_VALUE) return 0f
    return (slotTop - viewportTop).coerceAtLeast(0).toFloat()
}

internal fun artistHeroStretch(pullPx: Float, heroHeightPx: Float): Float =
    if (!pullPx.isFinite() || !heroHeightPx.isFinite() || heroHeightPx <= 0f) 1f
    else 1f + pullPx.coerceAtLeast(0f) / heroHeightPx

internal fun artistCoverSurface(art: android.graphics.Bitmap): Color {
    val side = 40
    val reduced = android.graphics.Bitmap.createScaledBitmap(art, side, side, true)
    val colors = IntArray(side * side)
    reduced.getPixels(colors, 0, side, 0, 0, side, side)
    if (reduced !== art) reduced.recycle()
    val sample = artistCoverBottomColor(colors, side)?.let(::Color) ?: return ArtistNoArtworkSurface
    // Only darken when the bottom strip is too light for white text. Preserve its hue.
    if (sample.luminance() <= .10f) return sample
    var low = 0f
    var high = 1f
    repeat(10) {
        val mid = (low + high) * .5f
        if (lerp(sample, Color.Black, mid).luminance() <= .10f) high = mid else low = mid
    }
    return lerp(sample, Color.Black, high)
}

@Composable
private fun ArtistHeroArtwork(art: android.graphics.Bitmap, shade: Color, modifier: Modifier = Modifier, leadingExtension: Dp = 0.dp) {
    Box(modifier) {
        if (leadingExtension <= 0.dp) Image(remember(art) { art.asImageBitmap() }, contentDescription = null,
            Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        else Box(Modifier.matchParentSize().drawWithCache {
            // Paint the real image into the full-window background. Its original visible
            // crop remains exactly aligned with the content lane; available original image
            // pixels continue behind the sidebar, and only the outer image edge clamps.
            val leading = leadingExtension.toPx().coerceIn(0f, (size.width - 1f).coerceAtLeast(0f))
            val visibleWidth = (size.width - leading).coerceAtLeast(1f)
            val scale = maxOf(visibleWidth / art.width, size.height / art.height)
            val shader = BitmapShader(art, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            shader.setLocalMatrix(Matrix().apply {
                setScale(scale, scale)
                postTranslate(leading + (visibleWidth - art.width * scale) * .5f, (size.height - art.height * scale) * .5f)
            })
            if (android.os.Build.VERSION.SDK_INT >= 33) shader.setFilterMode(BitmapShader.FILTER_MODE_LINEAR)
            val brush = ShaderBrush(shader)
            onDrawBehind { drawRect(brush) }
        })
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(
            0f to shade.copy(alpha = .20f), .24f to Color.Transparent,
            .62f to shade.copy(alpha = .05f), .83f to shade.copy(alpha = .40f), 1f to shade)))
    }
}

@Composable
internal fun ArtistPortraitArtwork(
    art: android.graphics.Bitmap, shade: Color, modifier: Modifier,
    fadeHeight: Dp? = null, verticalOffset: () -> Float = { 0f },
) {
    // CLAMP extends the actual bottom image pixels below the square. The fade
    // continues over that extension until it exactly matches the page surface.
    val offsetState = rememberUpdatedState(verticalOffset)
    val image = remember(art, shade, fadeHeight) {
        Modifier.drawWithCache {
            val side = size.width.coerceAtLeast(1f)
            val scale = maxOf(side / art.width, side / art.height)
            val shader = BitmapShader(art, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            shader.setLocalMatrix(Matrix().apply {
                setScale(scale, scale)
                postTranslate((side - art.width * scale) * .5f, (side - art.height * scale) * .5f)
            })
            if (android.os.Build.VERSION.SDK_INT >= 33) shader.setFilterMode(BitmapShader.FILTER_MODE_LINEAR)
            val imageBrush = ShaderBrush(shader)
            // The reference keeps the upper half of the square untouched. The
            // lower pixels blend at a steady rate into the extended bottom shade.
            val blend = Brush.verticalGradient(
                0f to Color.Transparent, 1f to shade,
                startY = side * .50f,
                endY = fadeHeight?.toPx()?.coerceAtLeast(side * .51f) ?: size.height,
            )
            onDrawBehind {
                // Use the very same shader for the lower extension. Splitting
                // it into two surfaces can create an HDR color-space seam.
                val offset = offsetState.value().coerceAtMost(0f)
                translate(top = offset) {
                    val extent = Size(size.width, size.height - offset)
                    drawRect(imageBrush, size = extent)
                    drawRect(blend, size = extent)
                }
            }
        }
    }
    Box(modifier.then(image))
}

private fun HubGroup.year(): Int? = tracks.firstNotNullOfOrNull { it.year.takeIf { year -> year > 0 } }

internal fun artistSongsRoute(route: String): String = "artistSongs/" + route
internal fun artistSongsContentRoute(route: String): String = route.removePrefix("artistSongs/")

internal fun artistReleaseSections(albums: List<HubGroup>, artist: String): List<Pair<Int, List<HubGroup>>> {
    val featuredOn = albums.filter { album ->
        album.tracks.mapNotNull { knownMusicMetadata(it.albumArtist) }.distinct()
            .let { credits ->
                if (credits.isNotEmpty()) credits.none { isCreditedAlbumArtist(it, artist) }
                else album.tracks.any { track -> track.indexedArtists.any { it.equals(artist, true) } } &&
                    album.tracks.none { track -> track.artists.any { it.equals(artist, true) } }
            }
    }
    val primary = albums - featuredOn.toSet()
    val singles = primary.filter { albumReleaseType(it.title) != AlbumReleaseType.Album }
    return listOf(
        R.string.library_albums to (primary - singles.toSet()),
        R.string.artist_singles_ep to singles,
        R.string.artist_appears_on to featuredOn,
    ).filter { it.second.isNotEmpty() }
}

@Composable
private fun ArtistReleaseRail(label: Int, releases: List<HubGroup>, coverSize: Dp, insets: PaddingValues,
    compact: Boolean, onOpen: (String) -> Unit, railGap: Dp = 10.dp) {
    Column(Modifier.padding(top = if (compact) 26.dp else 20.dp)) {
        Text(stringResource(label), Modifier.padding(insets).padding(bottom = if (compact) 12.dp else 8.dp).semantics { heading() },
            color = Color.White, fontWeight = FontWeight.Bold, fontSize = if (compact) 17.sp else 21.sp)
        StarsCardRail(contentPadding = insets, horizontalArrangement = Arrangement.spacedBy(railGap)) {
            items(releases, key = HubGroup::route) { album ->
                val origin = rememberAlbumOrigin(album.route, 8.dp)
                Column(Modifier.width(coverSize).clip(RoundedCornerShape(8.dp)).albumPreviewAction(album) { origin.open(onOpen) }) {
                    origin.Artwork(album.cover, Modifier.fillMaxWidth().aspectRatio(1f), LibraryGridArtworkSize)
                    MixedMusicText(album.title, Modifier.padding(top = 6.dp), color = Color.White,
                        fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    album.year()?.let {
                        Text(stringResource(R.string.artist_album_year, it), color = Color.White.copy(alpha = .72f), fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
internal fun ArtistDetail(
    artist: HubGroup, albums: List<HubGroup>, state: LazyListState, top: Dp, bottom: Dp,
    inLibrary: Boolean, liked: Boolean, savedIds: Set<Long>, modifier: Modifier, avatar: Uri? = null,
    libraryGrid: Boolean = true,
    onOpen: (String) -> Unit, onPlay: (List<DeviceSong>, Boolean) -> Unit,
    onFavorite: () -> Unit, onAddAlbum: (HubGroup) -> Unit, onRemoveAlbum: (HubGroup) -> Unit,
    mediaRevision: Int, alertBackdrop: io.github.neoruaa.glasmio.glass.render.Backdrop,
    row: @Composable (DeviceSong, List<DeviceSong>, Dp?, Boolean) -> Unit,
) {
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val tabletLandscape = isTabletLandscapeLayout()
    val phoneLandscape = isPhoneLandscapeLayout() || tabletLandscape
    val direction = androidx.compose.ui.platform.LocalLayoutDirection.current
    val sideInsets = PaddingValues(0.dp)
    val contentInsets = phoneLandscapePageSides(ArtistDetailContentInset).contentPadding(0.dp)

    val avatarBitmap by rememberArtwork(LocalContext.current, avatar, if (inLibrary) 256 else 768)
    if (inLibrary) {
        val tiles = phoneLandscapeAlbumTiles()
        val columns = tiles?.columns ?: 2
        val albumRows = remember(albums, columns) { albums.chunked(columns) }
        val ground = starsPageBackground()
        val ink = GlasmioTheme.colors.content
        Box(modifier.background(ground)) {
            StarsScrollableBody {
                LazyColumn(Modifier.fillMaxSize(), state, contentPadding = PaddingValues(
                    top = top + (if (phoneLandscape) PhoneLandscapeCollectionBodyTop else 63.dp), bottom = bottom + 18.dp)) {
                    if (phoneLandscape) {
                        item("artist-avatar") {
                            Row(Modifier.fillMaxWidth().padding(contentInsets).padding(bottom = 9.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                ArtistAvatarFrame(avatarBitmap, Modifier.size(53.dp))
                                Row(Modifier.weight(1f).starsButtonAction() { onOpen(artist.route) },
                                    verticalAlignment = Alignment.CenterVertically) {
                                    MixedMusicText(artist.title, Modifier.weight(1f, fill = false).semantics { heading() },
                                        color = ink, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold,
                                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    EntryChevron(Modifier.padding(start = 5.dp), GlasmioTheme.colors.secondaryContent)
                                }
                            }
                        }
                    } else {
                        item("artist-avatar") {
                            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                ArtistAvatarFrame(avatarBitmap, Modifier.size(69.dp).shadow(5.dp, CircleShape, clip = false))
                            }
                        }
                        item("artist-library-title") {
                            Row(Modifier.fillMaxWidth()
                                .padding(top = 10.dp, start = 18.dp, end = 18.dp)
                                .starsButtonAction() { onOpen(artist.route) }.padding(bottom = 13.dp, top = 4.dp),
                                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                                MixedMusicText(artist.title, Modifier.weight(1f, fill = false).semantics { heading() }, color = ink,
                                    textAlign = TextAlign.Center, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                                EntryChevron(Modifier.padding(start = 5.dp), GlasmioTheme.colors.secondaryContent)
                            }
                        }
                    }
                    item("artist-library-play") {
                        LibraryPlaybackButtons({ onPlay(artist.tracks, false) }, { onPlay(artist.tracks, true) },
                            Modifier.padding(contentInsets).padding(bottom = if (phoneLandscape) 10.dp else 22.dp))
                    }
                    if (libraryGrid) {
                        artistLibraryAlbumGrid(albumRows, columns, contentInsets, onOpen)
                    } else {
                        items(albums, key = { album -> "artist-library-album:" + album.route }) { album ->
                            val origin = rememberAlbumOrigin(album.route, 6.dp)
                            Row(Modifier.fillMaxWidth().padding(contentInsets).albumPreviewAction(album) { origin.open(onOpen) }
                                .padding(vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                origin.Artwork(album.cover, Modifier.size(49.dp), 192)
                                Column(Modifier.weight(1f).padding(horizontal = 11.dp)) {
                                    MixedMusicText(album.title, color = ink, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    album.year()?.let {
                                        Text(stringResource(R.string.artist_album_year, it),
                                            color = GlasmioTheme.colors.secondaryContent, fontSize = 12.sp)
                                    }
                                }
                                EntryChevron()
                            }
                        }
                    }
                }
            }
        }
    } else {
        val featured = albums.firstOrNull()
        val artwork = avatarBitmap
        val shade = remember(artwork) { artwork?.let(::artistCoverSurface) ?: ArtistNoArtworkSurface }
        RegisterStatusBarMaskGround(state, androidx.compose.runtime.rememberUpdatedState(shade))
        val sections = remember(albums, artist.title) { artistReleaseSections(albums, artist.title) }
        var showInfo by remember(artist.route) { mutableStateOf(false) }
        @Composable fun ArtistControls(compact: Boolean) {
            Row(
                Modifier.fillMaxWidth().padding(top = 15.dp, bottom = if (compact) 0.dp else 22.dp),
                horizontalArrangement = Arrangement.spacedBy(if (compact) 20.dp else 22.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ArtistHeroButton("info", R.string.artist_information, if (compact) 40.dp else 44.dp, onClick = { showInfo = true })
                ArtistHeroButton("play.fill", R.string.player_play, if (compact) 60.dp else 61.dp, primaryColor = shade,
                    onClick = { onPlay(artist.tracks, false) })
                ArtistHeroButton(if (liked) "star.fill" else "star",
                    if (liked) R.string.library_unlove else R.string.menu_love, if (compact) 40.dp else 44.dp, onClick = onFavorite)
            }
        }
        val pageWidth = phoneLandscapeViewportWidth()
        val heroLeading = if (tabletLandscape) LocalTabletViewportStart.current() else 0.dp
        val heroLeadingPx = with(LocalDensity.current) { heroLeading.toPx() }
        val heroPageWidth = if (tabletLandscape) phoneLandscapeFullViewportWidth() - heroLeading else pageWidth
        val featuredCoverSize = (pageWidth * .167f).coerceIn(98.dp, 150.dp)
        val overviewGap = (pageWidth * .0166f).coerceIn(10.dp, 17.dp)
        val overviewRowHeight = featuredCoverSize / 3f
        val chartGroups = remember(artist.tracks) { artist.tracks.take(12).chunked(3) }
        @Composable fun FeaturedAlbum(featured: HubGroup, inPair: Boolean = false) {
            if (inPair) {
                val context = LocalContext.current
                val locale = configuration.locales[0] ?: java.util.Locale.ROOT
                val date by produceState(cachedAlbumDetailMetadata(featured, mediaRevision)?.releaseDate, featured, mediaRevision) {
                    value = prepareAlbumDetailMetadata(context.applicationContext, featured, mediaRevision).releaseDate
                }
                val origin = rememberAlbumOrigin(featured.route, 9.dp)
                val added = featured.tracks.isNotEmpty() && featured.tracks.all { it.id in savedIds }
                Row(Modifier.fillMaxWidth().heightIn(min = featuredCoverSize),
                    horizontalArrangement = Arrangement.spacedBy(overviewGap), verticalAlignment = Alignment.CenterVertically) {
                    origin.Artwork(featured.cover, Modifier.size(featuredCoverSize).clip(RoundedCornerShape(9.dp))
                        .albumPreviewAction(featured) { origin.open(onOpen) }, 512)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        val release = date?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale))
                            ?: featured.year()?.let { stringResource(R.string.artist_album_year, it) }
                        release?.let { MixedMusicText(it, color = Color.White, fontSize = 12.sp, maxLines = 1) }
                        MixedMusicText(featured.title, Modifier.albumPreviewAction(featured) { origin.open(onOpen) },
                            color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(androidx.compose.ui.res.pluralStringResource(R.plurals.album_track_count,
                            featured.tracks.size, featured.tracks.size), color = Color.White, fontSize = 12.sp)
                        Box(Modifier.padding(top = 6.dp)) {
                            ArtistHeroButton(if (added) "checkmark" else "plus",
                                if (added) R.string.menu_remove_from_library else R.string.album_save_to_library,
                                28.dp, enabled = featured.tracks.isNotEmpty(), onClick = { if (added) onRemoveAlbum(featured) else onAddAlbum(featured) })
                        }
                    }
                }
                return
            }
            val added = featured.tracks.isNotEmpty() && featured.tracks.all { it.id in savedIds }
            val origin = rememberAlbumOrigin(featured.route, 9.dp)
            val frame = Modifier.fillMaxWidth().padding(contentInsets)
                .clip(RoundedCornerShape(20.dp)).background(Color.White.copy(alpha = .13f))
            Row(frame.albumPreviewAction(featured) { origin.open(onOpen) }.padding(11.dp), verticalAlignment = Alignment.CenterVertically) {
                origin.Artwork(featured.cover, Modifier.size(85.dp), 256)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    featured.year()?.let { Text(stringResource(R.string.artist_album_year, it), color = Color.White.copy(alpha = .74f), fontSize = 13.sp) }
                    Text(featured.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(androidx.compose.ui.res.pluralStringResource(R.plurals.album_track_count,
                        featured.tracks.size, featured.tracks.size), color = Color.White.copy(alpha = .74f), fontSize = 13.sp)
                }
                ArtistHeroButton(if (added) "checkmark" else "plus",
                    if (added) R.string.menu_remove_from_library else R.string.album_save_to_library,
                    32.dp, enabled = featured.tracks.isNotEmpty(), onClick = { if (added) onRemoveAlbum(featured) else onAddAlbum(featured) })
            }
        }
        val heroHeight = if (tabletLandscape) (phoneLandscapeViewportHeight() * .44f).coerceIn(260.dp, 480.dp)
            else if (phoneLandscape) (phoneLandscapeViewportHeight() * .74f).coerceIn(190.dp, 340.dp)
            else artistPortraitHeroSlotHeight(pageWidth, top, avatar != null || artwork != null)
        val heroEndInset = contentInsets.calculateEndPadding(direction)
        val heroPixels = with(LocalDensity.current) { heroHeight.roundToPx().toFloat() }
        val viewportTop = remember(state) { mutableIntStateOf(Int.MIN_VALUE) }
        val slotTop = remember(state) { mutableIntStateOf(Int.MIN_VALUE) }
        val titleTop = remember(state) { mutableIntStateOf(Int.MAX_VALUE) }
        val statusHeightPx = with(LocalDensity.current) { top.roundToPx() }
        val maskOwners = LocalStatusBarMaskOwners.current
        val titleReachedStatusBar = remember(state, statusHeightPx, phoneLandscape) {
            derivedStateOf {
                val y = if (titleTop.intValue != Int.MAX_VALUE && viewportTop.intValue != Int.MIN_VALUE)
                    titleTop.intValue - viewportTop.intValue else null
                artistTitleTriggersStatusMask(y, statusHeightPx, state.firstVisibleItemIndex > if (phoneLandscape) 0 else ArtistTitleIndex)
            }
        }
        DisposableEffect(maskOwners, state, titleReachedStatusBar) {
            maskOwners?.trackArtistTitle(state, titleReachedStatusBar)
            onDispose { maskOwners?.untrackArtistTitle(state, titleReachedStatusBar) }
        }
        StarsPlayerTheme(darkTheme = true, usePageGlassPalette = true) {
            Box(modifier.clipToBounds().background(shade).onLayoutRectChanged(debounceMillis = 0) {
                viewportTop.intValue = it.positionInRoot.y
            }) {
                if (phoneLandscape && artwork != null) {
                    val distance = with(LocalDensity.current) { (heroHeight * .70f).toPx() }.coerceAtLeast(1f)
                    fun frostProgress(): Float = if (state.firstVisibleItemIndex > 0) 1f
                        else (state.firstVisibleItemScrollOffset / distance).coerceIn(0f, 1f)
                    Box(Modifier.fillMaxHeight().width(heroLeading + heroPageWidth * .56f)
                        .graphicsLayer { alpha = frostProgress() }) {
                        ArtistHeroArtwork(artwork, shade, Modifier.matchParentSize().blur(42.dp), heroLeading)
                        Box(Modifier.matchParentSize().background(Brush.horizontalGradient(
                            0f to shade.copy(alpha = .40f), .58f to shade.copy(alpha = .15f), 1f to shade, startX = heroLeadingPx)))
                    }
                    // The short hero and fixed full-height frost have different
                    // gradient extents. Fade the short layer's *alpha after
                    // blur*, rather than fading to an opaque shade before blur.
                    // Its last pixels then reveal the same fixed layer as the
                    // area below, with no horizontal join during scrolling.
                    Box(Modifier.width(heroLeading + heroPageWidth * .54f).height(heroHeight)
                        .graphicsLayer {
                            alpha = 1f - frostProgress()
                            compositingStrategy = CompositingStrategy.Offscreen
                        }.drawWithCache {
                            val feather = Brush.verticalGradient(
                                0f to Color.Black,
                                .72f to Color.Black,
                                .84f to Color.Black.copy(alpha = .72f),
                                1f to Color.Transparent,
                                endY = size.height,
                            )
                            onDrawWithContent {
                                drawContent()
                                drawRect(feather, blendMode = BlendMode.DstIn)
                            }
                        }) {
                        Box(Modifier.matchParentSize().graphicsLayer {
                            val radius = 36.dp.toPx() * frostProgress()
                            renderEffect = if (radius >= 1f) BlurEffect(radius, radius, TileMode.Clamp) else null
                        }) {
                            ArtistHeroArtwork(artwork, shade, Modifier.matchParentSize(), heroLeading)
                            Box(Modifier.matchParentSize().background(Brush.horizontalGradient(
                                0f to Color.Transparent, .66f to shade.copy(alpha = .05f), 1f to shade, startX = heroLeadingPx)))
                        }
                    }
                }
                // The content travels faster than the rising portrait. It overlays
                // the image, which frosts and blends into the lower surface.
                // Pull-to-rebound still stretches the portrait from its top edge.
                if (!phoneLandscape && artwork != null) ArtistPortraitArtwork(artwork, shade,
                    Modifier.fillMaxSize().graphicsLayer {
                        val scrollOffset = state.firstVisibleItemScrollOffset
                        val pose = artistPortraitScrollPose(state.firstVisibleItemIndex, scrollOffset, heroPixels)

                        alpha = pose.opacity
                        val radius = 36.dp.toPx() * pose.frost
                        renderEffect = if (radius >= 1f && pose.opacity > 0f) BlurEffect(radius, radius, TileMode.Clamp) else null
                        val scale = if (state.firstVisibleItemIndex == 0) artistHeroStretch(
                            artistHeroTopPull(scrollOffset, viewportTop.intValue, slotTop.intValue), heroPixels,
                        ) else 1f
                        transformOrigin = TransformOrigin(.5f, 0f)
                        scaleX = scale
                        scaleY = scale
                    },
                    fadeHeight = artistPortraitArtworkHeight(pageWidth),
                    verticalOffset = { artistPortraitScrollPose(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset, heroPixels).translationY })
                StarsScrollableBody {
                    LazyColumn(Modifier.fillMaxSize(), state, contentPadding = PaddingValues(bottom = bottom + 18.dp)) {
                        item(ArtistHeroSlot) {
                            if (phoneLandscape) {
                                BoxWithConstraints(Modifier.fillMaxWidth().height(heroHeight)) {
                                    val infoWidth = if (tabletLandscape) minOf(heroPageWidth * .40f, (heroPageWidth - heroEndInset * 2) * .48f) else maxWidth * .40f
                                    Column(Modifier.align(Alignment.CenterEnd)
                                        .padding(end = heroEndInset, top = heroHeight * .24f)
                                        .width(infoWidth), horizontalAlignment = Alignment.CenterHorizontally) {
                                        MixedMusicText(artist.title, Modifier.fillMaxWidth()
                                            .onLayoutRectChanged(debounceMillis = 0) { titleTop.intValue = it.positionInRoot.y }
                                            .semantics { heading() }, color = Color.White, maxLines = 2,
                                            textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis,
                                            fontWeight = FontWeight.ExtraBold, fontSize = 30.sp)
                                        ArtistControls(true)
                                    }
                                }
                            } else {
                                Spacer(Modifier.fillMaxWidth().height(heroHeight).onLayoutRectChanged(debounceMillis = 0) {
                                    slotTop.intValue = it.positionInRoot.y
                                })
                            }
                        }
                        if (phoneLandscape) {
                            item("artist-landscape-featured") {
                                BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                                    val leading = contentInsets.calculateStartPadding(direction)
                                    val trailing = contentInsets.calculateEndPadding(direction)
                                    val columnWidth = ((maxWidth - leading - trailing) / 2f).coerceAtLeast(1.dp)
                                    Row(Modifier.fillMaxWidth().padding(start = leading), verticalAlignment = Alignment.Top) {
                                        if (featured != null) Column(Modifier.width(columnWidth).padding(end = overviewGap)) {
                                            ArtistOverviewHeading(R.string.artist_latest_release)
                                            FeaturedAlbum(featured, inPair = true)
                                        }
                                        if (chartGroups.isNotEmpty()) Column(Modifier.weight(1f)) {
                                            ArtistOverviewHeading(R.string.artist_top_songs) {
                                                onOpen(artistSongsRoute(artist.route))
                                            }
                                            StarsCardRail(
                                                contentPadding = PaddingValues(end = trailing + overviewGap),
                                                horizontalArrangement = Arrangement.spacedBy(overviewGap),
                                            ) {
                                                items(chartGroups, key = { it.first().id }) { group ->
                                                    Column(Modifier.width((columnWidth - overviewGap).coerceAtLeast(1.dp))
                                                        .height(featuredCoverSize)) {
                                                        group.forEachIndexed { i, track ->
                                                            key(track.id) { row(track, artist.tracks, overviewRowHeight, i < group.lastIndex) }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            item("artist-hero-title") {
                                DisposableEffect(titleTop) {
                                    onDispose { titleTop.intValue = Int.MAX_VALUE }
                                }
                                MixedMusicText(artist.title, Modifier.fillMaxWidth()
                                    .onLayoutRectChanged(debounceMillis = 0) { titleTop.intValue = it.positionInRoot.y }
                                    .padding(horizontal = 18.dp).semantics { heading() }, color = Color.White,
                                    textAlign = TextAlign.Center, fontWeight = FontWeight.ExtraBold, fontSize = 27.sp,
                                    maxLines = 3, overflow = TextOverflow.Ellipsis)
                            }
                            item("artist-controls") { ArtistControls(false) }
                            if (featured != null) item("artist-latest-album") { FeaturedAlbum(featured) }
                            item("artist-songs-title") {
                                Text(stringResource(R.string.library_songs), Modifier.padding(contentInsets)
                                    .padding(top = 23.dp, bottom = 8.dp).semantics { heading() },
                                    color = Color.White, fontWeight = FontWeight.Bold, fontSize = 21.sp)
                            }
                            items(artist.tracks.take(5), key = { "artist-track:" + it.id }) { track ->
                                Box(Modifier.padding(sideInsets)) { row(track, artist.tracks, null, true) }
                            }
                        }
                        sections.forEach { (label, releases) ->
                            item("artist-section:" + label) {
                                ArtistReleaseRail(label, releases, if (tabletLandscape) phoneLandscapeShelfArtwork() ?: 155.dp else if (phoneLandscape) pageWidth * .1825f else 155.dp,
                                    contentInsets, phoneLandscape, onOpen, if (phoneLandscape) overviewGap else 10.dp)
                            }
                        }
                    }
                }
            }
            GlasmioAlertDialog(
                visible = showInfo, backdrop = alertBackdrop, onDismissRequest = { showInfo = false }, title = artist.title,
                message = androidx.compose.ui.res.pluralStringResource(R.plurals.album_track_count,
                    artist.tracks.size, artist.tracks.size),
                buttons = listOf(GlasmioAlertButtonSpec(stringResource(R.string.welcome_done), { showInfo = false })),
            )
        }
    }
}

@Composable
private fun ArtistOverviewHeading(label: Int, onOpen: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth()
        .then(if (onOpen == null) Modifier else Modifier.starsButtonAction(onClick = onOpen))
        .padding(bottom = 8.dp).semantics { heading() },
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(label), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        if (onOpen != null) EntryChevron(tint = Color.White.copy(alpha = .64f))
    }
}

/** Mirror the album grid: two columns in portrait and the same adaptive
 * minimum artwork size and spacing used by the landscape album collection. */
internal fun artistLibraryGridColumns(availablePx: Int, landscapeMinPx: Int?, gapPx: Int): Int =
    if (landscapeMinPx == null) 2
    else ((availablePx.coerceAtLeast(1) + gapPx) / (landscapeMinPx.coerceAtLeast(1) + gapPx)).coerceAtLeast(1)

private fun LazyListScope.artistLibraryAlbumGrid(
    rows: List<List<HubGroup>>, columns: Int, insets: PaddingValues, onOpen: (String) -> Unit,
) {
    items(rows, key = { row -> "artist-library-album-row:" + row.first().route }) { albums ->
        Row(Modifier.fillMaxWidth().padding(insets).padding(bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(11.dp),
            verticalAlignment = Alignment.Top) {
            albums.forEach { album ->
                key(album.route) {
                    val origin = rememberAlbumOrigin(album.route, 7.dp)
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(7.dp)).albumPreviewAction(album) { origin.open(onOpen) }) {
                        origin.Artwork(album.cover, Modifier.fillMaxWidth().aspectRatio(1f), LibraryGridArtworkSize)
                        MixedMusicText(album.title, Modifier.padding(top = 5.dp), color = GlasmioTheme.colors.content,
                            fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        album.year()?.let { Text(stringResource(R.string.artist_album_year, it),
                            color = GlasmioTheme.colors.secondaryContent, fontSize = 12.sp) }
                    }
                }
            }
            // A partial last row keeps the same cover size as every full row.
            repeat(columns - albums.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun ArtistHeroButton(
    icon: String, label: Int, diameter: Dp, primaryColor: Color? = null,
    enabled: Boolean = true, onClick: () -> Unit,
) {
    StarsPillButton(Modifier.size(diameter),
        if (primaryColor == null) Color.White.copy(alpha = .15f) else Color.White, onClick, enabled) {
        SfIcon(icon, stringResource(label), size = diameter * if (primaryColor == null) .46f else .48f,
            tint = primaryColor ?: Color.White)
    }
}
package mx.starsplayer.music

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterExitState
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.material3.Icon
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.unit.em
import androidx.compose.foundation.background

import mx.starsplayer.music.scrollbar.GlasmioVerticalScrollBar
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import io.github.neoruaa.glasmio.ui.GlasmioMixedText as Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.neoruaa.glasmio.icons.SfIcon
import mx.starsplayer.music.ui.theme.StarsPlayerTheme
import io.github.neoruaa.glasmio.scaffold.GlasmioOverscrollHost
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlinx.coroutines.sync.withLock

internal val AlbumInset = 18.dp
internal val AlbumHeaderStart = TopChromeControlOffset + TopChromeControlHeight + 24.dp
internal fun albumLandscapeHeaderStart(height: Dp): Dp =
    (height * .254f).coerceIn(72.dp, 106.dp)
private val AlbumLatinLetters = Regex("[\\p{IsLatin}][\\p{IsLatin}\\p{M}]*")
private val AlbumMetadataLine = TextStyle(
    lineHeight = 14.sp,
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Bottom, LineHeightStyle.Trim.Both),
)
private val AlbumInk = Color(0xff121010)
internal val AlbumDetailFallback = Color(0xffefedf0)
private const val AlbumArtSlot = "album-detail-art"
private val AlbumDigitRuns = Regex("[0-9]+")
private val AlbumTimeDigits = SpanStyle(fontFamily = FontFamily.SansSerif, fontFeatureSettings = "tnum")

internal fun albumTimeText(value: String, addHairSpaces: Boolean = true): AnnotatedString = buildAnnotatedString {
    var next = 0
    AlbumDigitRuns.findAll(value).forEach { run ->
        val start = run.range.first
        val end = run.range.last + 1
        append(value.substring(next, start))
        // Add only a hair space at a number/letter boundary, not between digits
        // or around existing spaces and punctuation.
        if (addHairSpaces && value.getOrNull(start - 1)?.isLetter() == true) append('\u200a')
        val styledStart = length
        append(run.value)
        addStyle(AlbumTimeDigits, styledStart, length)
        if (addHairSpaces && value.getOrNull(end)?.isLetter() == true) append('\u200a')
        next = end
    }
    append(value.substring(next))
}

private const val AlbumQualityGlyph = "album-quality-glyph"

internal fun albumHeaderMetadata(
    genre: String?, year: String?, format: String?, showQualityGlyph: Boolean = false,
): AnnotatedString =
    buildAnnotatedString {
        val fields = listOfNotNull(genre, year, format)
        fields.forEachIndexed { index, field ->
            if (index > 0) append(" · ")
            if (showQualityGlyph && format != null && index == fields.lastIndex) {
                appendInlineContent(AlbumQualityGlyph, "\uFFFC")
                append(' ')
            }
            val start = length
            val styled = albumTimeText(field)
            append(styled)
            if (genre != null && index == 0) AlbumLatinLetters.findAll(styled.text).forEach { run ->
                addStyle(SpanStyle(fontFamily = FontFamily.SansSerif, baselineShift = BaselineShift.None),
                    start + run.range.first, start + run.range.last + 1)
            }
        }
    }

private fun Modifier.readAlbumTimeAs(original: String): Modifier = clearAndSetSemantics {
    text = AnnotatedString(original)
}

@Composable
private fun AlbumFootnoteText(value: String, color: Color, releaseDate: Boolean = false) {
    val label = remember(value, releaseDate) {
        val styled = albumTimeText(value, addHairSpaces = !releaseDate)
        if (releaseDate) styled.withMixedHanSpacing() else styled
    }
    Text(label, Modifier.readAlbumTimeAs(value), inlineContent = MixedHanInlineContent,
        color = color, fontSize = 12.sp, lineHeight = 17.sp)
}

private data class AlbumSurfaceKey(val albumId: Long, val revision: Int)
private val albumTintCache = android.util.LruCache<AlbumSurfaceKey, Color>(128)
private val albumSurfaceLocks = Array(16) { kotlinx.coroutines.sync.Mutex() }
internal fun cachedAlbumSurfaceColor(song: DeviceSong?, revision: Int): Color? =
    song?.let { albumTintCache.get(AlbumSurfaceKey(it.albumId, revision)) }

internal suspend fun prepareAlbumSurfaceColor(context: Context, song: DeviceSong, revision: Int): Color {
    val key = AlbumSurfaceKey(song.albumId, revision)
    albumTintCache.get(key)?.let { return it }
    val uri = albumArtworkUri(song.albumId) ?: return AlbumDetailFallback
    return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        albumSurfaceLocks[(key.hashCode() and Int.MAX_VALUE) % albumSurfaceLocks.size].withLock {
            albumTintCache.get(key)?.let { return@withLock it }
            val cover = cachedAlbumArt(uri) ?: loadArtwork(context.applicationContext, uri, 144)
                ?: return@withLock AlbumDetailFallback
            albumDetailSurface(sampleAlbumPixels(cover, size = 128, inset = 2), 124,
                albumArtworkUsesPortraitBackdrop(cover.width, cover.height)).also { albumTintCache.put(key, it) }
        }
    }
}
internal fun albumUsesDarkChrome(ground: Color): Boolean = ground.luminance() < .30f

internal fun albumDetailDisplaysAdded(savedView: Boolean, fullTrackSetInLibrary: Boolean): Boolean =
    savedView || fullTrackSetInLibrary

@Composable
internal fun rememberAlbumSurfaceColor(song: DeviceSong?, revision: Int): Color {
    val context = LocalContext.current
    val initial = remember(song?.albumId, revision) { cachedAlbumSurfaceColor(song, revision) }
    val surface by produceState(initial ?: AlbumDetailFallback, song?.albumId, revision) {
        if (song != null && initial == null) value = prepareAlbumSurfaceColor(context, song, revision)
    }
    return surface
}

/** The detail page has one solid tone; unlike playback it has no positional gradient. */
internal fun albumDetailSurface(coverPixels: IntArray, side: Int = 0, portrait: Boolean = false): Color =
    albumArtworkBackdrop(coverPixels, side, portrait)?.let(::Color) ?: AlbumDetailFallback

internal fun foregroundTint(bitmap: Bitmap?): Color {
    if (bitmap == null) return AlbumDetailFallback
    val sample = Bitmap.createScaledBitmap(bitmap, 48, 48, true)
    val pixels = IntArray(48 * 48)
    sample.getPixels(pixels, 0, 48, 0, 0, 48, 48)
    if (sample !== bitmap) sample.recycle()
    val palette = albumPalette(pixels, 48)
    val chroma = lerp(Color(palette[0]), Color(palette[1]), .5f)
    val opaque = pixels.filter { (it ushr 24) >= 128 }
    val darkCount = opaque.count {
        (.2126f * (it ushr 16 and 255) + .7152f * (it ushr 8 and 255) + .0722f * (it and 255)) < 105f
    }
    if (opaque.isNotEmpty() && darkCount >= opaque.size * .77f) {
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(chroma.toArgb(), hsl)
        if (hsl[1] > .16f) {
            hsl[1] = (hsl[1] * 1.13f).coerceIn(.33f, .76f)
            hsl[2] = hsl[2].coerceIn(.125f, .19f)
        } else {
            hsl[2] = .135f
        }
        return Color(ColorUtils.HSLToColor(hsl))
    }
    val mixed = lerp(chroma, Color(0xfffff5ee), .59f)
    val tones = FloatArray(3)
    ColorUtils.colorToHSL(mixed.toArgb(), tones)
    if (tones[1] < .12f) return mixed
    val warmCover = tones[0] <= 33f || tones[0] >= 345f
    if (warmCover) {
        tones[0] = (tones[0] + 5f) % 360f
        tones[1] = (tones[1] * 1.47f).coerceAtMost(.70f)
        tones[2] = (tones[2] + .012f).coerceAtMost(.88f)
    } else tones[1] = (tones[1] * 1.14f).coerceAtMost(.57f)
    return Color(ColorUtils.HSLToColor(tones))
}

internal fun albumHasMoreTracks(libraryOnly: Boolean, shown: List<DeviceSong>, full: List<DeviceSong>): Boolean {
    if (!libraryOnly || shown.isEmpty() || full.size <= shown.size) return false
    val listed = shown.mapTo(mutableSetOf(), DeviceSong::id)
    return full.any { it.id !in listed }
}

/** The page transform is the sole source of motion while entering or exiting. */
internal fun albumTrackMotionEnabled(libraryOnly: Boolean, cardSettled: Boolean, navigationSettled: Boolean, stableLayout: Boolean): Boolean =
    libraryOnly && cardSettled && navigationSettled && stableLayout

internal fun albumOrderedTracks(tracks: List<DeviceSong>): List<DeviceSong> =
    tracks.sortedWith(compareBy<DeviceSong> { if (it.albumTrack > 0) it.albumTrack else Int.MAX_VALUE }
        .thenBy { it.id })

/** Pure first-layout data, prepared with the existing tag snapshot on its worker.
 * Match the precise displayed track set (saved subsets may differ) and the actual
 * resource labels, since the activity can use an overridden locale. No UI state,
 * effects, layout nodes, or extra artwork are retained by this snapshot. */
internal data class AlbumTrackPresentation(
    val sourceTracks: List<DeviceSong>,
    val releaseDate: java.time.LocalDate?,
    val tracks: List<DeviceSong>,
    val year: Int?,
    val genre: String?,
    val durationMinutes: Int?,
) {
    fun matches(shown: List<DeviceSong>, date: java.time.LocalDate?, curated: Boolean): Boolean =
        !curated && date == releaseDate && (sourceTracks === shown || sourceTracks == shown)
}

internal fun buildAlbumTrackPresentation(
    source: List<DeviceSong>, releaseDate: java.time.LocalDate?, curated: Boolean,
): AlbumTrackPresentation {
    val tracks = if (curated) source else albumOrderedTracks(source)
    val year = if (curated) null else releaseDate?.year ?: tracks.firstNotNullOfOrNull { it.year.takeIf { value -> value > 0 } }
    val genre = if (curated) null else tracks.firstNotNullOfOrNull { knownMusicMetadata(it.genre) }
    val durationMs = tracks.takeIf { list -> list.all { it.durationMs > 0 } }?.sumOf(DeviceSong::durationMs)
    val durationMinutes = durationMs?.let { ((it + 30_000L) / 60_000L).toInt().coerceAtLeast(1) }
    return AlbumTrackPresentation(source, releaseDate, tracks, year, genre, durationMinutes)
}

internal data class AlbumHeaderPresentation(
    val genre: String?, val yearLabel: String?, val formatLabel: String?, val text: AnnotatedString,
    val semanticsText: String,
) {
    fun matches(genre: String?, yearLabel: String?, formatLabel: String?): Boolean =
        this.genre == genre && this.yearLabel == yearLabel && this.formatLabel == formatLabel
}

internal fun buildAlbumHeaderPresentation(genre: String?, yearLabel: String?, formatLabel: String?) =
    AlbumHeaderPresentation(genre, yearLabel, formatLabel,
        albumHeaderMetadata(genre, yearLabel, formatLabel, showQualityGlyph = true).withMixedHanSpacing(),
        listOfNotNull(genre, yearLabel, formatLabel).joinToString(" · "))

internal data class PreparedAlbumPresentation(val tracks: AlbumTrackPresentation, val header: AlbumHeaderPresentation)

internal fun shareHubAlbum(context: Context, album: HubGroup) {
    val caption = listOf(album.title, album.subtitle).filter(String::isNotBlank).joinToString("\n")
    context.startActivity(Intent.createChooser(
        Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, caption), null))
}

@Composable
internal fun AlbumDetail(
    album: HubGroup,
    fullAlbum: HubGroup,
    related: List<HubGroup>,
    state: LazyListState,
    top: Dp,
    bottom: Dp,
    onOpen: (String) -> Unit,
    libraryOnly: Boolean,
    onPlay: (List<DeviceSong>, Boolean) -> Unit,
    albumFullyAdded: Boolean,
    contentEdgePullPx: Float,
    entryMetadata: AlbumDetailMetadata,
    onAddAlbum: () -> Unit,
    onRemoveAlbum: () -> Unit,
    artistLinks: List<AlbumArtistLink>,
    onOpenArtist: (HubGroup) -> Unit,
    curatedArtwork: (@Composable () -> Unit)? = null,
    entrySurface: Color? = null,
    mediaRevision: Int = 0,
    onMotionSurfaceChanged: (Color?) -> Unit = {},
    row: @Composable (DeviceSong, List<DeviceSong>, Int) -> Unit,
) {
    val context = LocalContext.current
    val curated = curatedArtwork != null
    val artUri = remember(album.cover.albumId, curated) {
        if (curated) null else ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), album.cover.albumId)
    }
    val warmCover = remember(artUri) { artUri?.let(::cachedAlbumArt) }
    val artProgress = albumCardArtworkReady()
    val settled by remember(artProgress) { derivedStateOf { (artProgress?.value ?: 1f) >= .9995f } }
    val navTransition = LocalNavAnimatedContentScope.current.transition
    val navSettled by remember(navTransition) { derivedStateOf {
        navTransition.currentState == EnterExitState.Visible && navTransition.targetState == EnterExitState.Visible && !navTransition.isRunning
    } }
    val pageSettled = settled && navSettled
    var settledBottom by remember { mutableStateOf(bottom) }
    val canUpdateViewport = pageSettled && !state.isScrollInProgress
    SideEffect { if (canUpdateViewport) settledBottom = bottom }
    // Lazy item placement springs belong to actual changes in the saved tracks,
    // never to the first layout, a card flight, or the bottom-inset handoff.
    var rowLayoutReady by remember(album.route) { mutableStateOf(false) }
    LaunchedEffect(album.route, pageSettled, settledBottom) {
        rowLayoutReady = false
        if (pageSettled) {
            withFrameNanos { }
            withFrameNanos { }
            rowLayoutReady = true
        }
    }
    val trackMotion = albumTrackMotionEnabled(libraryOnly, settled, navSettled, rowLayoutReady)
    val sectionMotion = pageSettled && rowLayoutReady
    // Only the bitmap can sharpen after the transition; metadata is in the first layout.
    val loadedCover by rememberArtwork(context, artUri, 768)
    val detailCover = if (settled) loadedCover ?: warmCover else warmCover ?: loadedCover

    // Resolve motion before selecting the surface/theme. The full-bleed page
    // uses the lower illustration's own dark hue, not its static album card tint.
    val maxWidth = phoneLandscapeViewportWidth()
    val maxHeight = phoneLandscapeViewportHeight()
    val tabletLandscape = isTabletLandscapeLayout()
    val phoneLandscape = isPhoneLandscapeLayout() || tabletLandscape
    val wideTabletActions = tabletLandscape && maxWidth >= 900.dp
    val artWidth = albumDetailCoverSize(maxWidth, maxHeight, phoneLandscape)
    val headerPadding = top + albumDetailHeaderStart(maxHeight, phoneLandscape, tabletLandscape)
    val localCover = if (curated) null else LocalCoverIndexState.current.forAlbum(album.cover)
    val albumArtVisible by remember(state) { derivedStateOf { state.layoutInfo.visibleItemsInfo.any { it.key == AlbumArtSlot } } }
    val pageCovered = mx.starsplayer.music.ui.theme.LocalStarsGlassCovered.current
    val motionPossible = LocalDynamicArtworkEnabled.current && localCover?.video != null
    val portraitMotionHeight = maxOf(maxHeight * .59f, headerPadding + artWidth + 80.dp)
    val previewWidth = if (motionPossible && !phoneLandscape) maxOf(maxWidth, portraitMotionHeight) else artWidth
    val localVisual by rememberLocalArtworkVisual(context, localCover,
        with(androidx.compose.ui.platform.LocalDensity.current) { previewWidth.roundToPx() }.coerceAtLeast(32),
        enabled = pageSettled && albumArtVisible && !pageCovered)
    val fullBleedMovie = localVisual.movie?.takeIf { motionPossible }
    val staticSurface = entrySurface ?: rememberAlbumSurfaceColor(album.cover, mediaRevision)
    val motionSurface by produceState<Color?>(null, fullBleedMovie, localVisual.poster) {
        val poster = localVisual.poster
        value = if (fullBleedMovie != null) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            val base = poster?.let { image ->
                runCatching { albumDetailSurface(sampleAlbumPixels(image, size = 64, inset = 1), 62, portrait = true) }.getOrNull()
            } ?: staticSurface
            motionAlbumGround(base)
        } else null
    }
    val effectiveMotionSurface = if (fullBleedMovie != null) motionSurface ?: motionAlbumGround(staticSurface) else null
    val reportMotionSurface by rememberUpdatedState(onMotionSurfaceChanged)
    LaunchedEffect(effectiveMotionSurface) { reportMotionSurface(effectiveMotionSurface) }
    DisposableEffect(Unit) { onDispose { reportMotionSurface(null) } }
    val surface = effectiveMotionSurface ?: staticSurface
    val groundState = animateColorAsState(surface, tween(240), label = "album-cover-tint")
    val ground by groundState
    RegisterStatusBarMaskGround(state, groundState)
    val dark = albumUsesDarkChrome(surface)
    val ink = if (dark) Color.White else AlbumInk
    val artistInk = lerp(ink, ground, if (dark) .25f else .17f)
    val muted = lerp(ink, ground, if (dark) .44f else .24f)
    val divider = ink.copy(alpha = .14f)
    var complete by rememberSaveable(album.route) { mutableStateOf(false) }
    val savedView = libraryOnly && !complete
    val albumAdded = albumDetailDisplaysAdded(savedView, albumFullyAdded)
    val shown = if (savedView) album else fullAlbum
    val prepared = entryMetadata.preparedPresentation
    val presentation = remember(shown.tracks, curated, entryMetadata.releaseDate, prepared) {
        prepared?.tracks?.takeIf { it.matches(shown.tracks, entryMetadata.releaseDate, curated) }
            ?: buildAlbumTrackPresentation(shown.tracks, entryMetadata.releaseDate, curated)
    }
    val tracks = presentation.tracks
    val genre = presentation.genre
    val yearLabel = presentation.year?.let { stringResource(R.string.album_year, it) }
    val formatLabel = if (curated) null else entryMetadata.audioQuality?.let { audioQualityName(it) }
    val header = remember(genre, yearLabel, formatLabel, prepared) {
        prepared?.header?.takeIf { it.matches(genre, yearLabel, formatLabel) }
            ?: buildAlbumHeaderPresentation(genre, yearLabel, formatLabel)
    }
    val metadata = header.text
    val metadataInline = remember(muted) {
        MixedHanInlineContent + (AlbumQualityGlyph to InlineTextContent(
            Placeholder(1.16.em, 1.em, PlaceholderVerticalAlign.TextCenter),
        ) {
            Icon(painterResource(R.drawable.ic_playback_lossless), contentDescription = null,
                modifier = Modifier.fillMaxSize(), tint = muted)
        })
    }
    val metadataLabel = header.semanticsText
    val durationMinutes = presentation.durationMinutes
    val hasMoreTracks = remember(libraryOnly, album.tracks, fullAlbum.tracks) {
        albumHasMoreTracks(libraryOnly, album.tracks, fullAlbum.tracks)
    }
    val countText = pluralStringResource(R.plurals.album_track_count, tracks.size, tracks.size)
    val durationText = durationMinutes?.let { pluralStringResource(R.plurals.album_minutes, it, it) }
    StarsPlayerTheme(darkTheme = dark, usePageGlassPalette = true) {
    // AlbumDetail occupies the same full viewport as AlbumCard, even during
    // its draw-stage transform. No second subcomposition is needed to size it.
    Box(Modifier.fillMaxSize().background(ground)) {
        val largeDetailArtwork = rememberLargeAlbumArtwork(
            context, album.cover.albumArtworkTrackId.takeUnless { curated },
            with(androidx.compose.ui.platform.LocalDensity.current) { artWidth.roundToPx() },
            mediaRevision, loadNow = pageSettled,
        )

        val artBitmap by rememberShapePreservingArtwork(localVisual.poster ?: preferLargeArtwork(largeDetailArtwork.value, detailCover))
        val artRatio = artworkAspect(artBitmap)
        val landscapeGap = if (tabletLandscape) 32.dp else (maxWidth * .035f).coerceIn(16.dp, 34.dp)
        val sides = phoneLandscapePageSides(AlbumInset)
        val sideInsets = PaddingValues(0.dp)
        val albumContentInsets = sides.contentPadding(0.dp)
        val relatedCover = if (phoneLandscape) (maxHeight * .24f).coerceIn(64.dp, 94.dp) else 132.dp
        val titleAlignment = if (phoneLandscape) TextAlign.Start else TextAlign.Center
        val motionReveal = animateFloatAsState(
            targetValue = if (fullBleedMovie != null && pageSettled) 1f else 0f,
            animationSpec = tween(if (pageSettled) 190 else 100), label = "album-motion-full-bleed",
        )
        @Composable fun MotionIllustration() {
            val movie = fullBleedMovie ?: return
            val leading = if (tabletLandscape) LocalTabletViewportStart.current() else 0.dp
            val viewportWidth = if (phoneLandscape) (sides.start - leading + artWidth + landscapeGap * .5f).coerceAtMost(maxWidth) else maxWidth
            val viewportHeight = if (phoneLandscape) headerPadding + artWidth + 30.dp else portraitMotionHeight
            AlbumMotionIllustration(
                poster = artBitmap, movie = movie, width = viewportWidth, height = viewportHeight,
                topBleed = headerPadding, slotHeight = artWidth, landscape = phoneLandscape, leadingInset = leading,
                playMovie = pageSettled && albumArtVisible && !pageCovered,
                reveal = { motionReveal.value },
            )
        }
        @Composable fun Cover() {
            val finish = if (settled) Modifier.albumArtworkFinish(dark) else Modifier
            val nonSquare = !curated && kotlin.math.abs(artRatio - 1f) > .015f
            val slot = Modifier.width(artWidth).aspectRatio(1f).then(
                if (fullBleedMovie != null) Modifier.graphicsLayer { alpha = 1f - motionReveal.value } else Modifier,
            )
            Box(if (nonSquare) slot.albumCardArtwork() else slot.then(finish).albumCardArtwork()) {
                // Retain the usual artwork owner for card flight and static
                // fallback. A decoder only exists in the independent bleed layer.
                if (curatedArtwork != null) curatedArtwork()
                else if (nonSquare) {
                    Box(Modifier.fillMaxSize().fitArtworkCard { artRatio }.then(finish)) {
                        AlbumDetailCover(artBitmap, dark)
                    }
                } else {
                    AlbumDetailCover(artBitmap, dark)
                }
            }
        }
        @Composable fun Title() {
            MixedMusicText(album.title, Modifier.fillMaxWidth().semantics { heading() }, color = ink, fontSize = if (tabletLandscape) 22.sp else if (phoneLandscape) 18.sp else 20.sp,
                fontWeight = FontWeight.ExtraBold, textAlign = titleAlignment, lineHeight = if (tabletLandscape) 27.sp else if (phoneLandscape) 22.sp else 25.sp,
                maxLines = if (phoneLandscape) 2 else 3, overflow = TextOverflow.Ellipsis)
            if (album.subtitle.isNotBlank()) {
                val openArtist by rememberUpdatedState(onOpenArtist)
                val artistCredit = remember(album.subtitle, artistLinks, artistInk) {
                    buildAnnotatedString {
                        append(album.subtitle)
                        for (link in artistLinks) {
                            addLink(
                                LinkAnnotation.Clickable(
                                    tag = link.artist.route,
                                    styles = TextLinkStyles(
                                        style = SpanStyle(color = artistInk, textDecoration = TextDecoration.None),
                                        pressedStyle = SpanStyle(color = artistInk.copy(alpha = .55f)),
                                    ),
                                    linkInteractionListener = { openArtist(link.artist) },
                                ),
                                link.start, link.end,
                            )
                        }
                    }
                }
                Text(artistCredit, Modifier.padding(top = 3.dp), color = artistInk,
                    fontSize = 17.sp, fontWeight = FontWeight.Normal, lineHeight = 22.sp,
                    textAlign = titleAlignment, maxLines = if (phoneLandscape) 1 else 3, overflow = TextOverflow.Ellipsis)
            }
            if (metadata.isNotEmpty()) Text(metadata, Modifier.padding(top = 4.dp).readAlbumTimeAs(metadataLabel),
                color = muted, fontSize = if (tabletLandscape) 13.sp else if (phoneLandscape) 11.sp else 10.sp, fontWeight = FontWeight.Medium, textAlign = titleAlignment,
                style = AlbumMetadataLine, inlineContent = metadataInline)
        }
        @Composable fun Controls() {
            val actionSize = if (wideTabletActions) 54.dp else 40.dp
            Row(
                if (tabletLandscape) Modifier.padding(top = 18.dp)
                else if (phoneLandscape) Modifier.padding(top = 12.dp)
                else Modifier.fillMaxWidth().padding(start = 25.dp, end = 25.dp, top = 13.dp, bottom = 19.dp),
                horizontalArrangement = Arrangement.spacedBy(
                    if (wideTabletActions) 16.dp else if (phoneLandscape) 12.dp else 11.dp,
                    if (tabletLandscape) Alignment.Start else Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val shuffle = stringResource(R.string.library_shuffle_play)
                val secondaryFill = ink.copy(alpha = if (dark) .11f else .08f)
                StarsPillButton(Modifier.size(actionSize), secondaryFill, { onPlay(tracks, true) }) {
                    PlaybackShuffleGlyph(Modifier.size(20.dp), ink)
                    Box(Modifier.matchParentSize().semantics { contentDescription = shuffle })
                }
                StarsPlaybackPill(false,
                    Modifier.width(if (wideTabletActions) 180.dp else if (phoneLandscape) 132.dp else 134.dp).height(actionSize),
                    if (dark) Color.White else Color.Black, ground, 14.dp, 5.dp, 15.sp, { onPlay(tracks, false) })
                val addLabel = stringResource(if (albumAdded) R.string.menu_remove_from_library else R.string.album_save_to_library)
                StarsPillButton(Modifier.size(actionSize), secondaryFill,
                    if (albumAdded) onRemoveAlbum else onAddAlbum) {
                    Box(Modifier.matchParentSize().semantics { contentDescription = addLabel })
                    Crossfade(targetState = albumAdded, animationSpec = tween(180), label = "album-library-icon") { added ->
                        if (added) SfIcon("checkmark", null, size = 15.dp, tint = ink, weight = FontWeight.Bold)
                        else SfIcon("plus", null, size = 18.dp, tint = ink)
                    }
                }
            }
        }
        StarsScrollableBody {
            LazyColumn(Modifier.fillMaxSize(), state, userScrollEnabled = pageSettled,
                contentPadding = PaddingValues(top = headerPadding,
                    bottom = settledBottom + 14.dp)) {
                item(key = AlbumArtSlot) {
                    if (phoneLandscape) {
                        Box(Modifier.fillMaxWidth()) {
                            MotionIllustration()
                            Column {
                                Row(Modifier.fillMaxWidth().padding(albumContentInsets).padding(bottom = 30.dp),
                                    horizontalArrangement = Arrangement.spacedBy(landscapeGap),
                                    verticalAlignment = Alignment.Bottom) {
                                    Cover()
                                    Column(
                                        if (tabletLandscape) Modifier.weight(1f).align(Alignment.CenterVertically)
                                        else Modifier.weight(1f).heightIn(min = artWidth * .85f),
                                        verticalArrangement = if (tabletLandscape) Arrangement.Top else Arrangement.SpaceBetween) {
                                        Column { Title() }
                                        Controls()
                                    }
                                }
                                AlbumDetailDivider(divider)
                            }
                        }
                    } else {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                            MotionIllustration()
                            Cover()
                        }
                    }
                }
                if (!phoneLandscape) {
                    item(key = "album-detail-title") {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                            Column(Modifier.width(artWidth).padding(top = 19.dp),
                                horizontalAlignment = Alignment.CenterHorizontally) { Title() }
                        }
                    }
                    item(key = "album-actions") {
                        Controls()
                        AlbumDetailDivider(divider)
                    }
                }
                itemsIndexed(tracks, key = { _, track -> track.id }) { index, track ->
                    // A row and its divider are one lazy item and one transform.
                    // During a page transition neither receives an independent
                    // placement spring or an item-enter fade.
                    Column((if (trackMotion) animateTrackItem() else Modifier).fillMaxWidth()) {
                        Box(Modifier.padding(sideInsets)) {
                            row(track, tracks, (track.albumTrack % 1000).takeIf { it > 0 } ?: (index + 1))
                        }
                        AlbumDetailDivider(divider)
                    }
                }
                item(key = "album-footnote") {
                    Column(Modifier.fillMaxWidth().padding(albumContentInsets).padding(top = 13.dp, bottom = 19.dp)) {
                        val date = entryMetadata.releaseDate
                        val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0] ?: Locale.ROOT
                        if (date != null) AlbumFootnoteText(
                            date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale)), muted, releaseDate = true
                        )
                        AlbumFootnoteText(if (durationText == null) countText
                            else stringResource(R.string.album_duration_summary, countText, durationText), muted)
                        knownMusicMetadata(entryMetadata.copyright)?.let { AlbumFootnoteText(it, muted) }
                    }
                }
                if (!complete && hasMoreTracks) item(key = "album-show-full") {
                    Column((if (sectionMotion) animateTrackItem() else Modifier).fillMaxWidth()) {
                        AlbumDetailDivider(divider)
                        Text(stringResource(R.string.album_show_more),
                            Modifier.fillMaxWidth().clickable { complete = true }.padding(albumContentInsets).padding(vertical = AlbumInset),
                            color = ink, fontSize = 15.sp)
                    }
                }
                if (related.isNotEmpty()) item(key = "album-related") {
                    Column((if (sectionMotion) animateTrackItem() else Modifier).fillMaxWidth()) {
                        AlbumDetailDivider(divider)
                        Text(stringResource(R.string.album_more_by, album.subtitle), Modifier.padding(albumContentInsets).padding(vertical = AlbumInset),
                            color = ink, fontSize = if (phoneLandscape) 17.sp else 21.sp, fontWeight = FontWeight.SemiBold)
                        StarsCardRail(contentPadding = albumContentInsets, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(related, key = HubGroup::route) { item ->
                                val origin = rememberAlbumOrigin(item.route)
                                Column((if (sectionMotion) animateTrackItem() else Modifier).width(relatedCover).albumPreviewAction(item) { origin.open(onOpen) }) {
                                    origin.Artwork(item.cover, Modifier.fillMaxWidth().aspectRatio(1f), 410)
                                    MixedMusicText(item.title, Modifier.padding(top = 5.dp), color = ink, fontSize = 13.sp,
                                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }
        if (pageSettled) GlasmioVerticalScrollBar(state, Modifier.align(Alignment.CenterEnd),
            trackPadding = PaddingValues(top = top + 56.dp, bottom = settledBottom),
            contentEdgePullPx = contentEdgePullPx)
    }
    }
}

@Composable
private fun AlbumDetailDivider(color: Color) {
    Spacer(Modifier.fillMaxWidth().padding(phoneLandscapePageSides(AlbumInset).contentPadding(0.dp)).height(.5.dp).background(color))
}

/** Keep the lower-edge hue while establishing a dark, legible album surface. */
internal fun motionAlbumGround(base: Color): Color {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(base.toArgb(), hsl)
    hsl[2] = hsl[2].coerceIn(.105f, .205f)
    hsl[1] = hsl[1].coerceAtMost(.80f)
    return Color(ColorUtils.HSLToColor(hsl))
}

/** The layer paints outside the regular artwork slot without displacing its
 * metadata or the shared album card anchor. Because it belongs to the lazy
 * item, it scrolls and overscrolls with the album header, not the window. */
@Composable
private fun AlbumMotionIllustration(
    poster: Bitmap?, movie: CoverFile, width: Dp, height: Dp, topBleed: Dp,
    slotHeight: Dp, landscape: Boolean, leadingInset: Dp = 0.dp, playMovie: Boolean, reveal: () -> Float,
) {
    Box(Modifier.offset(x = leadingInset).layout { measurable, constraints ->
        val fullWidth = width.roundToPx().coerceAtLeast(1).coerceAtMost(constraints.maxWidth)
        val fullHeight = height.roundToPx().coerceAtLeast(1)
        val child = measurable.measure(Constraints.fixed(fullWidth, fullHeight))
        // Keep the original artwork slot's height/scroll geometry. The real
        // viewport begins behind the status/navigation bar and reaches the controls.
        layout(constraints.constrainWidth(fullWidth), constraints.constrainHeight(slotHeight.roundToPx())) {
            child.placeRelative(0, -topBleed.roundToPx())
        }
    }.graphicsLayer {
        alpha = reveal()
        compositingStrategy = CompositingStrategy.Offscreen
        clip = true
    }.drawWithCache {
        val bottomFade = Brush.verticalGradient(
            0f to Color.Black, .23f to Color.Black.copy(alpha = .92f),
            .60f to Color.Black.copy(alpha = .32f), 1f to Color.Transparent,
            startY = size.height * .70f, endY = size.height,
        )
        val sideFade = if (landscape) Brush.horizontalGradient(
            listOf(Color.Black, Color.Transparent), startX = size.width * .80f, endX = size.width,
        ) else null
        onDrawWithContent {
            drawContent()
            drawRect(bottomFade, blendMode = BlendMode.DstIn)
            sideFade?.let { drawRect(it, blendMode = BlendMode.DstIn) }
        }
    }) {
        val image = remember(poster) { poster?.asImageBitmap() }
        if (image != null) Image(image, contentDescription = null, modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop, alignment = if (landscape) Alignment.Center else Alignment.TopCenter)
        LocalMotionArtwork(movie, enabled = playMovie, modifier = Modifier.fillMaxSize(), topAligned = !landscape)
    }
}

internal fun albumDetailHeaderStart(height: Dp, landscape: Boolean, tabletLandscape: Boolean): Dp =
    if (tabletLandscape) PhoneLandscapeCollectionBodyTop else if (landscape) albumLandscapeHeaderStart(height) else AlbumHeaderStart

package mx.starsplayer.music

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animate
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue

import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import io.github.neoruaa.glasmio.glass.trackBackdropPosition
import io.github.neoruaa.glasmio.glass.render.backdrops.conditionalLayerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import io.github.neoruaa.glasmio.ui.GlasmioMixedText as Text
import mx.starsplayer.music.ui.theme.StarsTextButton as TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol

internal enum class LibraryCategory(val route: String, val title: Int, val collection: HubShelf? = null, val defaultVisible: Boolean = true, val tabletSidebarOnly: Boolean = false) {
    Playlists("libraryPlaylists", R.string.library_playlists),
    RecentlyAdded("libraryRecentlyAdded", R.string.library_recently_added, defaultVisible = false, tabletSidebarOnly = true),
    Artists("libraryArtists", R.string.library_artists, HubShelf.Artists),
    Albums("libraryAlbums", R.string.library_albums, HubShelf.Albums),
    Songs("librarySongs", R.string.library_songs),
    Recommendations("libraryRecommendations", R.string.library_recommendations, defaultVisible = false),
    MusicVideos("libraryMusicVideos", R.string.library_music_videos, defaultVisible = false),
    Genres("libraryGenres", R.string.library_genres, defaultVisible = false),
    Compilations("libraryCompilations", R.string.library_compilations, defaultVisible = false),
    Composers("libraryComposers", R.string.library_composers, defaultVisible = false);

    // These optional entries have mock empty screens but no playable catalog behind them.
    val available: Boolean get() = this != MusicVideos

    fun isEmpty(catalog: HubCatalog): Boolean = when (this) {
        Playlists -> true
        Artists -> catalog.artists.isEmpty()
        Albums -> catalog.albums.isEmpty()
        Songs -> catalog.songs.isEmpty()
        else -> true
    }

    val emptyStateGlyph: LibraryCategory
        get() = when (this) {
            Playlists, Artists, Recommendations, MusicVideos, Compilations -> this
            else -> Songs
        }

    val emptyStateDescription: Int
        get() = when (this) {
            Playlists -> R.string.library_empty_playlists
            Artists -> R.string.library_empty_artists
            Recommendations -> R.string.library_empty_recommendations
            MusicVideos -> R.string.library_empty_music_videos
            else -> R.string.library_empty_music
        }

    val hasReferenceEmptyPage: Boolean
        get() = this == Recommendations || this == MusicVideos || this == Compilations

    val hasToolbarActions: Boolean get() = (defaultVisible && this != Playlists) || hasReferenceEmptyPage

    companion object {
        val byRoute = entries.associateBy(LibraryCategory::route)
        val mobileEntries = entries.filterNot(LibraryCategory::tabletSidebarOnly)
    }
}

@Composable
internal fun LibraryCategoryGlyph(category: LibraryCategory, size: Dp, tint: Color) {
    when (category) {
        LibraryCategory.Playlists -> SfIcon(SfSymbol.MusicNoteList, null, size = size, tint = tint)
        LibraryCategory.RecentlyAdded -> Icon(painterResource(R.drawable.icon_picker_recently_added), null, Modifier.size(size), tint = tint)
        LibraryCategory.Artists -> ArtistGlyph(Modifier.size(size), tint)
        LibraryCategory.Albums -> Icon(painterResource(R.drawable.icon_ref_album),
            contentDescription = null, modifier = Modifier.size(size), tint = tint)
        LibraryCategory.Songs -> SfIcon(SfSymbol.MusicNote, null, size = size, tint = tint)
        LibraryCategory.Recommendations -> Icon(painterResource(R.drawable.icon_ref_recommendations), null, Modifier.size(size), tint = tint)
        LibraryCategory.MusicVideos -> Icon(painterResource(R.drawable.icon_ref_music_video), null, Modifier.size(size), tint = tint)
        LibraryCategory.Genres -> Icon(painterResource(R.drawable.icon_ref_genres), null, Modifier.size(size), tint = tint)
        LibraryCategory.Compilations -> Icon(painterResource(R.drawable.icon_ref_compilation), null, Modifier.size(size), tint = tint)
        LibraryCategory.Composers -> Icon(painterResource(R.drawable.icon_ref_composers), null, Modifier.size(size), tint = tint)
    }
}

@Composable
internal fun EntryChevron(modifier: Modifier = Modifier, tint: Color = GlasmioTheme.colors.secondaryContent) {
    Icon(painterResource(R.drawable.icon_entry_chevron_custom), null, modifier.size(width = 7.159.dp, height = 12.282.dp), tint)
}

@Composable
internal fun LibraryPlaybackButtons(onPlay: () -> Unit, onShuffle: () -> Unit, modifier: Modifier = Modifier) {
    val text = GlasmioTheme.colors.content
    val height = if (isPhoneLandscapeLayout()) 39.dp else 44.dp
    // A 6% white overlay becomes almost black (#0F0F0F) on a dark page.
    // The light appearance keeps its existing neutral fill; dark uses the
    // platform-matched elevated surface (#1C1C1E) and the same white ink.
    val fill = if (GlasmioTheme.colors.isDark) GlasmioTheme.colors.elevatedBackground else text.copy(alpha = .06f)
    val padding = PaddingValues(horizontal = 7.dp, vertical = 6.dp)
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        StarsPlaybackPill(false, Modifier.weight(1f).heightIn(min = height), fill, text,
            16.dp, 6.dp, 16.sp, onPlay, padding)
        StarsPlaybackPill(true, Modifier.weight(1f).heightIn(min = height), fill, text,
            16.dp, 6.dp, 16.sp, onShuffle, padding)
    }
}

internal val LibraryCollectionSideMargin = 18.dp

@Composable
internal fun libraryCollectionInsets(withinGridPadding: Boolean = false): Modifier =
    if (withinGridPadding) Modifier else Modifier.padding(phoneLandscapePageSides(LibraryCollectionSideMargin).contentPadding(0.dp))

/** The collection heading, its search slot and play/shuffle row share these gaps. */
internal fun libraryCollectionPlaybackTopGap(landscape: Boolean, reveal: Float): Dp =
    (if (landscape) 16.dp else 18.dp) - 10.dp * reveal.coerceIn(0f, 1f)

@Composable
internal fun LibraryCollectionPlaybackButtons(
    onPlay: () -> Unit, onShuffle: () -> Unit, search: LibraryListSearchState?,
    modifier: Modifier = Modifier, withinGridPadding: Boolean = false,
) {
    val top = libraryCollectionPlaybackTopGap(isPhoneLandscapeLayout(), search?.fraction ?: 0f)
    LibraryPlaybackButtons(onPlay, onShuffle, modifier.then(libraryCollectionInsets(withinGridPadding)).padding(top = top, bottom = 18.dp))
}

@Composable
internal fun LibrarySortGlyph(modifier: Modifier = Modifier, tint: Color = GlasmioTheme.colors.content) {
    Canvas(modifier.size(24.dp)) {
        for (line in 0..2) {
            val y = size.height * (.25f + line * .24f)
            drawLine(tint, Offset(size.width * (.08f + line * .10f), y),
                Offset(size.width * (.92f - line * .10f), y), strokeWidth = 1.7.dp.toPx(), cap = StrokeCap.Round)
        }
    }
}


internal const val LibraryBigTitleSlot = "library-big-title"
internal val LocalTabletCollectionTitleInToolbar = androidx.compose.runtime.compositionLocalOf { false }
// The tab-only title is route-local, so outgoing collection pages do not regain a
// standalone title during a push/pop just because the selected route changed.
internal val LocalTabletLibraryTabTitles = androidx.compose.runtime.compositionLocalOf { false }
internal val LocalTabletLibrarySidebarTitles = androidx.compose.runtime.compositionLocalOf { false }
internal val LocalTabletCollectionTitleInTab = androidx.compose.runtime.compositionLocalOf { false }

@Composable
internal fun libraryNavigationCollectionTitle(route: String, catalog: HubCatalog, folders: List<LocalPlaylistFolder>): String? {
    LibraryCategory.byRoute[route]?.let { return stringResource(it.title) }
    if (route == "allSongs") return stringResource(R.string.all_songs)
    playlistFolderId(route)?.let { id ->
        return folders.firstOrNull { it.id == id }?.name ?: stringResource(R.string.library_playlists)
    }
    if (route.startsWith("libraryComposer/")) return decodeLocalPlaylists(route.removePrefix("libraryComposer/")).firstOrNull()
        ?: stringResource(R.string.library_composers)
    if (route.startsWith("artistSongs/")) return catalog.groups[artistSongsContentRoute(route)]?.title
    catalog.genresByRoute[route]?.let { return it.title }
    return HubShelf.byRoute[route]?.let { stringResource(it.label) }
}

internal fun libraryTabLabel(root: String, collection: String?, selectedKey: String, editingSidebar: Boolean): String =
    if (!editingSidebar && selectedKey == "library") collection ?: root else root

internal fun libraryCollectionBodyInset(phoneLandscape: Boolean, titleInTab: Boolean, titleInSidebarToolbar: Boolean = false): Dp = when {
    titleInTab -> 0.dp // The incoming top inset already includes the complete tab bar and its spacing.
    phoneLandscape || titleInSidebarToolbar -> PhoneLandscapeCollectionBodyTop
    else -> 56.dp
}

@Composable
internal fun libraryCollectionBodyTop(top: Dp, phoneLandscape: Boolean = isPhoneLandscapeLayout(), sidebarToolbar: Boolean = false): Dp =
    top + libraryCollectionBodyInset(phoneLandscape, LocalTabletCollectionTitleInTab.current, sidebarToolbar)
internal val ChromeDividerHeight = 0.5.dp
internal val TopChromeControlOffset = 9.dp
internal val TopChromeControlHeight = 44.dp
internal val TopChromeMaskBottom = TopChromeControlOffset + TopChromeControlHeight + 10.dp

// Expanded portrait collection titles need a larger gap beneath the controls.
// This space belongs to the title item, not the pinned toolbar or list viewport.
internal val PortraitCollectionTitleTopGap = 8.dp

internal fun largeHeadingAlpha(progress: Float): Float = 1f - (progress * 2f).coerceIn(0f, 1f)
internal fun compactHeadingAlpha(progress: Float): Float = (progress * 2f - 1f).coerceIn(0f, 1f)
internal fun collectionDividerInset(progress: Float, travelPx: Float): Float {
    val t = progress.coerceIn(0f, 1f)
    // Lift the edge briefly during the exchange; both settled titles use the same edge.
    val lift = 4f * t * (1f - t)
    return travelPx * lift * lift
}

internal fun collectionDividerVisible(
    progress: Float, hasScrolled: Boolean, contentBehind: Boolean,
): Boolean = hasScrolled && compactHeadingAlpha(progress) > 0f && contentBehind

// The title is an item in the overscrolling list. Its edge displacement
// and spring are inherited along with the rows, not cancelled locally.
internal fun Modifier.libraryLargeTitleMotion(progress: () -> Float): Modifier = graphicsLayer {
    alpha = largeHeadingAlpha(progress())
    translationY = -(1f - alpha) * 9.dp.toPx()
}.padding(top = PortraitCollectionTitleTopGap)

@android.annotation.SuppressLint("RestrictedApi")
@Composable
internal fun CollectionScrollChrome(
    title: String,
    state: ScrollableState,
    top: Dp,
    modifier: Modifier = Modifier,
    ground: Color = starsPageBackground(),
    search: LibraryListSearchState? = null,
    content: @Composable BoxScope.(State<Float>) -> Unit,
) {
    val density = LocalDensity.current
    val gesture = Modifier.librarySearchGesture(search, state)
    LibraryListSearchLifecycle(search, state)
    val backdrop = rememberLayerBackdrop()
    val tabletTitle = LocalTabletCollectionTitleInToolbar.current
    val titleInTab = LocalTabletCollectionTitleInTab.current
    if (isPhoneLandscapeLayout() || tabletTitle || titleInTab) {
        val heading = remember { mutableStateOf(1f) }
        val maskHeight = if (titleInTab) top else if (tabletTitle) top + 8.dp + io.github.neoruaa.glasmio.ui.GlasmioTabBarDefaults.Height else top + PhoneLandscapeHomeToolbarTop + TopChromeControlHeight
        val maskBottom = with(density) { maskHeight.roundToPx() }
        val tracker = remember(state, maskBottom, tabletTitle, titleInTab) { if (tabletTitle || titleInTab) TabletCollectionMaskTracker(maskBottom) else null }
        RememberTabletCollectionMaskSamples(tracker, state)
        val showMask by remember(state, maskBottom, tracker) {
            derivedStateOf {
                val ordinary = state.canScrollBackward && state.hasContentBehindTopMask(maskBottom, LibraryBigTitleSlot)
                if (tracker == null) ordinary
                else tabletCollectionMaskPresence(tracker.overlap, tracker.sampling, ordinary)
            }
        }
        val mask = rememberTopMaskPresence(showMask)
        val visible by remember(mask) { derivedStateOf { mask.value > .005f } }
        Box(modifier.then(if (tracker != null) Modifier.onGloballyPositioned(tracker::placeRoot) else Modifier)) {
            Box(Modifier.matchParentSize().then(gesture)
                .then(if (tracker != null) Modifier.nestedScroll(tracker.connection) else Modifier)
                .conditionalLayerBackdrop(backdrop,
                captureEnabled = GlasmioTheme.appearance.usesBackdrop && (showMask || visible),
                maxCaptureHeight = maskHeight + 48.dp, reuseContent = true,
            ).trackBackdropPosition(backdrop).background(ground)) {
                CompositionLocalProvider(LocalLibrarySearchLayout provides search,
                    LocalTabletCollectionMaskTracker provides tracker) { StatusBarFadeBody(Modifier.matchParentSize()) { content(heading) } }
            }
            if (visible) {
                if (tabletTitle || titleInTab) FrostedTopMask(backdrop, maskHeight, ground,
                    modifier = Modifier.graphicsLayer { alpha = mask.value },
                    dividerOwnsStatusBar = false, touchOpacity = { mask.value })
                else LandscapeTitleDivider(backdrop, top, ground, mask)
            }
            if (!titleInTab && search?.active != true) {
                if (tabletTitle) Box(Modifier.fillMaxWidth().padding(top = top + 8.dp)
                    .height(io.github.neoruaa.glasmio.ui.GlasmioTabBarDefaults.Height)
                    .padding(phoneLandscapePageSides(24.dp).contentPadding(0.dp))
                    .padding(horizontal = 100.dp), contentAlignment = Alignment.Center) {
                    Text(title, Modifier.semantics { heading() }, fontSize = 17.sp, fontWeight = FontWeight.Bold,
                        color = GlasmioTheme.colors.content, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center)
                } else PhoneLandscapePageTitle(title, top + PhoneLandscapeHomeToolbarTop)
            }
        }
        return
    }
    val originalTopPx = with(density) { (top + 56.dp).roundToPx().toFloat() }
    val fallbackHeight = with(density) { (44.dp + PortraitCollectionTitleTopGap).toPx() }
    // A newly mounted route can still report a previous lazy layout during navigation.
    // Start expanded and only use measured scroll positions once this page has drawn.
    var ready by remember(state) { mutableStateOf(false) }
    LaunchedEffect(state) {
        withFrameNanos { }
        withFrameNanos { }
        ready = true
    }
    val geometry = remember(state, originalTopPx, fallbackHeight) { derivedStateOf {
        when {
            !ready || !state.canScrollBackward -> HeadingGeometry(originalTopPx, originalTopPx, fallbackHeight)
            else -> when (state) {
            is LazyListState -> state.layoutInfo.let { info ->
                info.visibleItemsInfo.firstOrNull { it.key == LibraryBigTitleSlot }
                    ?.let { HeadingGeometry((it.offset - info.viewportStartOffset).toFloat(), originalTopPx, it.size.toFloat()) }
                    ?: HeadingGeometry(if (state.firstVisibleItemIndex > 0) -fallbackHeight else originalTopPx,
                        originalTopPx, fallbackHeight)
            }
            is LazyGridState -> state.layoutInfo.let { info ->
                info.visibleItemsInfo.firstOrNull { it.key == LibraryBigTitleSlot }
                    ?.let { HeadingGeometry((it.offset.y - info.viewportStartOffset).toFloat(), originalTopPx, it.size.height.toFloat()) }
                    ?: HeadingGeometry(if (state.firstVisibleItemIndex > 0) -fallbackHeight else originalTopPx,
                        originalTopPx, fallbackHeight)
            }
                else -> HeadingGeometry(originalTopPx, originalTopPx, fallbackHeight)
            }
        }
    } }
    val heading = rememberHeadingSettle(state, collapseDuringDrag = true, returnOnRelease = false) { geometry.value }
    val headingProgress = heading.hide
    val maskHeight = top + TopChromeMaskBottom
    val chromeBottomPx = with(density) { maskHeight.roundToPx() }
    val dividerTravelPx = with(density) { 7.dp.toPx() }
    // Overscroll is visual only. Only a real scroll that exposes the compact
    // title and puts a row under the chrome can show the divider.
    val contentUnderChrome by remember(state, headingProgress, chromeBottomPx) {
        derivedStateOf {
            val progress = headingProgress.value
            val hasScrolled = ready && state.canScrollBackward
            collectionDividerVisible(progress, hasScrolled,
                hasScrolled && compactHeadingAlpha(progress) > 0f &&
                    state.hasContentBehindTopMask(chromeBottomPx, LibraryBigTitleSlot))
        }
    }
    val maskPresence = rememberTopMaskPresence(contentUnderChrome)
    val maskVisible by remember(maskPresence) { derivedStateOf { maskPresence.value > .005f } }
    val compactVisible by remember(headingProgress) { derivedStateOf { headingProgress.value > .5f } }
    val usesGlass = GlasmioTheme.appearance.usesBackdrop
    Box(modifier) {
        Box(Modifier.matchParentSize().then(gesture).conditionalLayerBackdrop(backdrop,
            captureEnabled = usesGlass && (contentUnderChrome || maskVisible), maxCaptureHeight = maskHeight + 48.dp, reuseContent = true)
            .trackBackdropPosition(backdrop).background(ground)) {
            CompositionLocalProvider(LocalLibrarySearchLayout provides search) { StatusBarFadeBody(Modifier.matchParentSize()) { content(headingProgress) } }
        }
        // The scrolling heading is part of the captured content above. Keep one
        // frosted plane fixed to the status band and move only its lower edge.
        if (maskVisible) {
            FrostedTopMask(backdrop, maskHeight, ground,
                modifier = Modifier.graphicsLayer { alpha = maskPresence.value },
                blendBelowStatusBar = top,
                dividerInsetPx = { collectionDividerInset(headingProgress.value, dividerTravelPx) },
                touchOpacity = { maskPresence.value })
        }
        if (compactVisible && search?.active != true) {
            Box(Modifier.fillMaxWidth().padding(top = top + TopChromeControlOffset).height(TopChromeControlHeight),
                contentAlignment = Alignment.Center) {
                Text(title, Modifier.graphicsLayer {
                    alpha = compactHeadingAlpha(headingProgress.value)
                    translationY = 10.dp.toPx() * (1f - alpha)
                }.padding(horizontal = 106.dp).semantics { heading() }, fontSize = 17.sp,
                    fontWeight = FontWeight.Bold, color = GlasmioTheme.colors.content,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
internal fun LibraryCollectionHeading(title: String, modifier: Modifier = Modifier) {
    Text(title, modifier.semantics { heading() },
        fontSize = 27.sp, lineHeight = 33.sp, fontWeight = FontWeight.Bold, color = GlasmioTheme.colors.content)
}

@Composable
internal fun LibraryCategoryTitle(title: String, modifier: Modifier = Modifier) {
    LibraryCollectionHeading(title, modifier.padding(horizontal = LibraryCollectionSideMargin))
}

@Composable
internal fun LibraryCategoryEmpty(category: LibraryCategory, top: Dp, bottom: Dp, onBrowse: () -> Unit) {
    Box(Modifier.fillMaxSize().background(starsPageBackground())) {
        if (isPhoneLandscapeLayout()) {
            PhoneLandscapePageTitle(stringResource(category.title), top + PhoneLandscapeHomeToolbarTop)
        } else LibraryCategoryTitle(stringResource(category.title), Modifier.padding(top = top + 56.dp + PortraitCollectionTitleTopGap))
        LibraryEmptyOverlay(true, category, top, bottom, onBrowse)
    }
}

@Composable
internal fun LibraryEmptyOverlay(visible: Boolean, category: LibraryCategory, top: Dp, bottom: Dp,
    onBrowse: () -> Unit, onResetFilter: (() -> Unit)? = null, descriptionOverride: Int? = null,
) {
    val landscape = isPhoneLandscapeLayout()
    AnimatedVisibility(visible, Modifier.fillMaxSize().padding(top = top + (if (landscape) 56.dp else 95.dp + PortraitCollectionTitleTopGap), bottom = bottom),
        enter = fadeIn(tween(TrackItemFadeInMillis, delayMillis = TrackItemFadeOutMillis / 2)), exit = fadeOut(tween(TrackItemFadeOutMillis))) {
        Box(Modifier.fillMaxSize().padding(pagePlaceholderPadding(24.dp)), contentAlignment = Alignment.Center) {
            if (onResetFilter != null) {
                val muted = GlasmioTheme.colors.secondaryContent
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    LibraryEmptyGlyph(category, 52.dp, muted)
                    Spacer(Modifier.height(16.dp))
                    Text(stringResource(R.string.library_empty_filtered), textAlign = TextAlign.Center,
                        color = muted, fontSize = 16.sp, lineHeight = 22.sp)
                    Spacer(Modifier.height(6.dp))
                    StarsLabelButton(onClick = onResetFilter) {
                        Text(stringResource(R.string.library_show_unfiltered, stringResource(category.title)),
                            fontSize = 16.sp, color = GlasmioTheme.colors.accent)
                    }
                }
            } else LibraryEmptyBody(category, onBrowse, descriptionOverride)
        }
    }
}

@Composable
private fun LibraryEmptyBody(category: LibraryCategory, onBrowse: () -> Unit, descriptionOverride: Int?) {
    val dark = isSystemInDarkTheme()
    val accent = Color(if (dark) 0xFF0A84FF else 0xFF0088FF)
    val muted = GlasmioTheme.colors.content.copy(alpha = if (dark) .58f else .46f)
    val appName = stringResource(R.string.app_name)
    val description = when (val resource = descriptionOverride ?: category.emptyStateDescription) {
        R.string.library_empty_music, R.string.library_empty_music_videos -> stringResource(resource, appName)
        else -> stringResource(resource)
    }
    val iconSize = when (category) {
        LibraryCategory.Recommendations -> 42.dp
        LibraryCategory.MusicVideos -> 57.dp
        else -> 52.dp
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        // Preserve the Songs slot; the wider video glyph gets enough room for its reference aspect.
        Box(Modifier.height(maxOf(52.dp, iconSize)), contentAlignment = Alignment.Center) {
            LibraryEmptyGlyph(category, iconSize, muted)
        }
        Spacer(Modifier.height(16.dp))
        Text(description, color = muted, fontSize = 16.sp, lineHeight = 22.sp, textAlign = TextAlign.Center)
        if (descriptionOverride == null) {
            Spacer(Modifier.height(3.dp))
            StarsLabelButton(onClick = onBrowse) {
                Text(stringResource(R.string.library_empty_browse, appName), color = accent, fontSize = 16.sp)
            }
        }
    }
}

@Composable
private fun LibraryEmptyGlyph(category: LibraryCategory, size: Dp, tint: Color) {
    val glyph = category.emptyStateGlyph
    if (glyph == LibraryCategory.Songs && category != LibraryCategory.Songs) {
        Icon(painterResource(R.drawable.icon_library_album_note), contentDescription = null,
            modifier = Modifier.size(size), tint = tint)
    } else LibraryCategoryGlyph(glyph, size, tint)
}

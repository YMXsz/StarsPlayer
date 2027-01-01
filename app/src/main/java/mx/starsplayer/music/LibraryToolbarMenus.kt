package mx.starsplayer.music

import mx.starsplayer.music.ui.theme.LocalStarsGlassCovered

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.animation.scaleIn
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop
import io.github.neoruaa.glasmio.glass.LocalGlassShareBackdropTone
import io.github.neoruaa.glasmio.glass.render.backdrops.layerBackdrop
import io.github.neoruaa.glasmio.glass.trackBackdropPosition
import io.github.neoruaa.glasmio.glass.rememberGlasmioMenuAnchorState
import io.github.neoruaa.glasmio.glass.GlasmioMenuAnchorState
import io.github.neoruaa.glasmio.glass.render.backdrops.LayerBackdrop

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import io.github.neoruaa.glasmio.ui.measureMixedText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource


import androidx.compose.ui.unit.dp
import io.github.neoruaa.glasmio.core.GlasmioTheme
import mx.starsplayer.music.ui.theme.ChromeControlGroup

import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.geometry.Rect
import io.github.neoruaa.glasmio.glass.GlasmioToolbarActionHost
import io.github.neoruaa.glasmio.glass.ToolbarActionTransform
import mx.starsplayer.music.ui.theme.currentChromeControlMaterial

import io.github.neoruaa.glasmio.glass.render.Backdrop

import mx.starsplayer.music.ui.theme.StarsGlass
import mx.starsplayer.music.ui.theme.StarsGlassMenu
import mx.starsplayer.music.ui.theme.StarsMenuDivider
import mx.starsplayer.music.ui.theme.starsMenuWidth
import mx.starsplayer.music.ui.theme.StarsMenuFullRows
import mx.starsplayer.music.ui.theme.StarsMenuContinuation
import io.github.neoruaa.glasmio.ui.GlasmioMenuItem
import io.github.neoruaa.glasmio.glass.glasmioMenuAnchor
import io.github.neoruaa.glasmio.icons.SfIcon

internal enum class LibraryFilter { All, Favorites }
internal enum class LibrarySort(val label: Int) {
    Title(R.string.library_menu_sort_title),
    Added(R.string.library_menu_sort_added),
    Artist(R.string.library_menu_sort_artist),
    Year(R.string.library_menu_sort_year),
    LastPlayed(R.string.library_menu_sort_last_played),
    Updated(R.string.library_menu_sort_updated),
    PlaylistType(R.string.library_menu_sort_playlist_type),
}

internal data class LibraryMenuSpec(
    val sortOptions: List<LibrarySort>,
    val defaultSort: LibrarySort,
    val hasLayout: Boolean = false,
    val defaultGrid: Boolean = true,
    val usePlainAll: Boolean = false,
)
 
private val trackSortOptions = listOf(LibrarySort.Title, LibrarySort.Added, LibrarySort.Artist)
private val albumSortOptions = trackSortOptions + LibrarySort.Year

internal fun libraryMenuSpec(category: LibraryCategory): LibraryMenuSpec = when (category) {
    LibraryCategory.Albums -> LibraryMenuSpec(albumSortOptions, LibrarySort.Title, hasLayout = true)
    LibraryCategory.Compilations -> LibraryMenuSpec(albumSortOptions, LibrarySort.Title, hasLayout = true)
    LibraryCategory.MusicVideos -> LibraryMenuSpec(trackSortOptions, LibrarySort.Title, hasLayout = true)
    LibraryCategory.Playlists -> LibraryMenuSpec(
        listOf(LibrarySort.Title, LibrarySort.Added, LibrarySort.LastPlayed, LibrarySort.Updated, LibrarySort.PlaylistType),
        LibrarySort.Title, hasLayout = true, defaultGrid = false,
    )
    LibraryCategory.Recommendations -> LibraryMenuSpec(
        listOf(LibrarySort.Title, LibrarySort.Added, LibrarySort.LastPlayed, LibrarySort.Updated, LibrarySort.PlaylistType),
        LibrarySort.PlaylistType, hasLayout = true, defaultGrid = false, usePlainAll = true,
    )
    LibraryCategory.Songs -> LibraryMenuSpec(trackSortOptions, LibrarySort.Title)
    else -> LibraryMenuSpec(emptyList(), LibrarySort.Title)
}

internal fun LibrarySort.hasLetterIndex(): Boolean = this == LibrarySort.Title || this == LibrarySort.Artist

internal data class LibrarySortOrder(val option: LibrarySort, val reversed: Boolean = false) {
    fun select(choice: LibrarySort): LibrarySortOrder =
        if (choice == option && choice != LibrarySort.PlaylistType) copy(reversed = !reversed)
        else LibrarySortOrder(choice)

    fun directionLabelRes(): Int? = when (option) {
        LibrarySort.Title, LibrarySort.Artist ->
            if (reversed) R.string.library_menu_sort_za else R.string.library_menu_sort_az
        LibrarySort.Added, LibrarySort.Updated ->
            if (reversed) R.string.library_menu_sort_newest_last else R.string.library_menu_sort_newest_first
        LibrarySort.Year, LibrarySort.LastPlayed ->
            if (reversed) R.string.library_menu_sort_oldest else R.string.library_menu_sort_newest
        LibrarySort.PlaylistType -> null
    }

    fun <T> applyTo(items: List<T>): List<T> = if (reversed) items.asReversed() else items

    fun applyToSections(sections: List<SongSection>): List<SongSection> =
        if (reversed) (sections.filterNot { it.label == "#" }.asReversed() + sections.filter { it.label == "#" })
            .map { it.copy(songs = it.songs.asReversed()) } else sections
}

private enum class LibraryToolbarMenu { Create, Filter, More }

@Composable
internal fun StarsNavigationChrome(
    tab: String,
    route: String,
    actionsEnabled: Boolean = true,
    fromRoute: String? = null,
    chromeProgress: (() -> Float)? = null,
    chromeDarkness: (() -> Float)? = null,

    rootTitleState: ScrollableState,
    rootHeadingMotion: RootHeaderMotion,
    statusTop: Dp,
    landscapeRootHeading: Boolean = false,
    tabletRootToolbarTop: Dp? = null,
    realStatusTop: Dp = statusTop,
    tabletSidebarOpen: Boolean = false,
    filterFor: (LibraryCategory) -> LibraryFilter,
    sortFor: (LibraryCategory) -> LibrarySortOrder,
    gridFor: (LibraryCategory) -> Boolean,
    onFilter: (LibraryCategory, LibraryFilter) -> Unit,
    onSort: (LibraryCategory, LibrarySort) -> Unit,
    onGrid: (LibraryCategory, Boolean) -> Unit,
    album: HubGroup? = null,
    albumActions: AlbumDetailActions? = null,
    chartActions: BrowseChartActions? = null,
    usePageGlassPalette: Boolean = false,
    artist: HubGroup? = null,
    creditsSong: DeviceSong? = null,
    creditsSongInLibrary: Boolean = false,
    editingCredits: Boolean = false,
    onEditCredits: (DeviceSong) -> Unit = {},
    onFinishCredits: () -> Unit = {},
    onCreditsSongAdd: (DeviceSong) -> Unit = {},
    onCreditsSongRemove: (DeviceSong) -> Unit = {},
    artistLiked: Boolean = false,
    artistPinned: Boolean = false,
    artistReduced: Boolean = false,
    artistDisplay: ArtistAlbumDisplay = ArtistAlbumDisplay(),
    onArtistFavorite: () -> Unit = {},
    onArtistPin: () -> Unit = {},
    onArtistReduce: () -> Unit = {},
    onArtistDisplay: (ArtistAlbumDisplay) -> Unit = {},
    onOpenFullArtist: (HubGroup) -> Unit = {},
    darkChrome: Boolean,
    onAlbumShare: (HubGroup) -> Unit = {},
    onBack: () -> Unit,
    backDestinations: List<TabBackDestination> = emptyList(),
    onBackDestination: (Int) -> Unit = {},
    editingLibraryEntries: Boolean = false,
    onFinishEntries: () -> Unit = {},
    hasPinnedItems: Boolean = false,
    onEditPinnedItems: () -> Unit = {},
    onProfile: () -> Unit = {},
    playlistAnchor: GlasmioMenuAnchorState,
    onNewPlaylist: () -> Unit = {},
    onNewPlaylistFolder: () -> Unit = {},
    playlistActions: PlaylistDetailActions? = null,
    folderActions: PlaylistFolderActions? = null,
    onEntrySettings: () -> Unit = {},
    backdrop: LayerBackdrop,
    modifier: Modifier = Modifier,

    sharedControlDarkness: (() -> Float)? = null,
    pageScroll: ScrollableState? = null,
    listSearch: LibraryListSearchState? = null,
    statusMaskRouteInMotion: (String) -> Boolean = { false },
    content: @Composable () -> Unit,
) {
    val backAnchor = rememberGlasmioMenuAnchorState()
    var backMenuExpanded by remember(tab, route) { mutableStateOf(false) }
    var pendingBackIndex by remember(tab, route) { mutableStateOf<Int?>(null) }
    val backMenuLabel = stringResource(R.string.navigation_back_history)
    val addMenuAnchor = rememberGlasmioMenuAnchorState()
    val filterAnchor = rememberGlasmioMenuAnchorState()
    val moreAnchor = rememberGlasmioMenuAnchorState()
    var menu by remember(tab, route) { mutableStateOf<LibraryToolbarMenu?>(null) }
    // Keep the original menu portal mounted through its return spring even as
    // the credits below begin editing. Only the final toolbar glyph waits.
    var creditEditMenuClosing by remember(tab, route) { mutableStateOf(false) }
    val covered = LocalStarsGlassCovered.current
    androidx.compose.runtime.LaunchedEffect(covered) {
        if (covered) {
            menu = null
            backMenuExpanded = false
        }
    }
    var pendingCreate by remember(tab, route) { mutableStateOf<RootToolbarPanel?>(null) }
    var pendingRootEdit by remember(tab, route) { mutableStateOf<Boolean?>(null) }
    val filterLabel = stringResource(R.string.library_menu_filter)
    val moreLabel = stringResource(R.string.player_more)
    val density = LocalDensity.current
    val root = route == tab
    val sidebarCategoryRoot = tabletSidebarOpen && isTabletLandscapeLayout() && tab == "library" && route in LibraryCategory.byRoute.keys
    val landscape = isPhoneLandscapeLayout()
    val controlTop = if (landscape) PhoneLandscapeToolbarButtonTop else TopChromeControlOffset
    val controlSize = if (landscape) PhoneLandscapeToolbarButtonSize else TopChromeControlHeight
    val pairGap = if (landscape) PhoneLandscapeToolbarPairGap else 0.dp
    val glyphScale = controlSize / TopChromeControlHeight
    val toolbarTop = if (tabletRootToolbarTop != null) tabletRootToolbarTop + (io.github.neoruaa.glasmio.ui.GlasmioTabBarDefaults.Height - controlSize) / 2 else statusTop + controlTop
    val railGutter = if (landscape) landscapeToolbarGutter(phoneLandscapeViewportWidth()) else 16.dp
    val toolbarEnd = if (landscape && tab == "home" && root)
        phoneLandscapeSideInsets().end + PhoneLandscapeHomeToolbarEnd else railGutter
    val toolbarStart = railGutter
    val sidebarLeading = LocalTabletViewportStart.current
    // Back belongs to the foreground content lane, not the edge-to-edge glass viewport.
    // Read the live page inset in layout so the cutout and moving sidebar are counted once.
    val tabletBackSides = if (tabletRootToolbarTop != null) phoneLandscapePageSides(LibraryCollectionSideMargin) else null
    val playlistPage = tab == "library" && isPlaylistCollectionRoute(route)
    val playlistDetail = tab == "library" && isPlaylistDetailRoute(route)
    val category = if (playlistPage) LibraryCategory.Playlists
        else if (tab == "library") LibraryCategory.byRoute[route]?.takeIf { it.hasToolbarActions }
        else null
    val tools = category != null && !playlistPage
    val categoryMore = tools && category != LibraryCategory.Artists
    val sheetOrEditor = root && tab == "library" && editingLibraryEntries
    val target = resolveToolbarScene(tab, root, sheetOrEditor, tools, categoryMore, album != null || chartActions != null,
        separateActions = category == LibraryCategory.Recommendations, artistOnlyMore = isLibraryArtistDetail(route) || creditsSong != null,
        fullArtist = isFullArtistDetail(route),
        playlistPage = playlistPage, playlistDetail = playlistDetail, hasPinnedItems = hasPinnedItems).let { scene ->
            if (creditsSong != null && creditToolbarShowsDone(editingCredits, creditEditMenuClosing)) scene.copy(actions = StarsToolbarActions(trailing = StarsToolbarAction.Done), followsTitle = false) else if (tabletRootToolbarTop != null) scene.copy(
                actions = when {
                    root && tab == "home" && tabletSidebarOpen -> StarsToolbarActions()
                    root && tab == "library" && tabletSidebarOpen && scene.actions.trailing == StarsToolbarAction.EntrySettings -> scene.actions.copy(trailing = null)
                    else -> scene.actions
                },
                followsTitle = false) else scene
    }
    val selectedFilter = (category?.let(filterFor) ?: LibraryFilter.All) != LibraryFilter.All
    var lastSelectedFilter by remember(tab) { mutableStateOf(selectedFilter) }
    SideEffect { if (tools || playlistPage) lastSelectedFilter = selectedFilter }
    val ground = starsPageBackground()
    val statusMaskOwners = remember { StatusBarMaskOwners() }
    Box(modifier.fillMaxSize()) {
        Box(Modifier.matchParentSize().layerBackdrop(backdrop, reuseContent = true)
            .trackBackdropPosition(backdrop).background(ground)) {
            CompositionLocalProvider(LocalStatusBarMaskOwners provides statusMaskOwners) { content() }
        }
        mx.starsplayer.music.ui.theme.StarsPlayerTheme(darkTheme = darkChrome, glassDarkness = chromeDarkness,
            usePageGlassPalette = usePageGlassPalette) {
        // Divider chrome belongs to collection/search headings, not cover-led detail routes.
        // Keep the same ownership in both orientations; these routes only use the status gradient.
        val controlBackdrop = if (tabletRootToolbarTop == null && !isPhoneLandscapeLayout())
            io.github.neoruaa.glasmio.glass.rememberSharedToolbarBackdrop(backdrop)
        else backdrop
        if (listSearch != null && (listSearch.active || listSearch.activation.floatValue > .001f)) {
            LibrarySearchActiveToolbar(listSearch, backdrop, controlSize, actionsEnabled && !covered && listSearch.active, listSearch.activation, toolbarTop,
                Modifier.align(Alignment.TopCenter).offset(y = toolbarTop).padding(start = toolbarStart + sidebarLeading(), end = toolbarEnd))
        } else CompositionLocalProvider(LocalGlassBackdrop provides controlBackdrop) {
            // Only the moving/settled boundary affects optical sampling. Do not
            // subscribe the whole toolbar composition to every route-clock tick.
            val controlsSettled by remember(chromeProgress, pageScroll, listSearch) {
                derivedStateOf {
                    (chromeProgress?.invoke() ?: 1f) >= .9995f && pageScroll?.isScrollInProgress != true &&
                        listSearch?.placementLocked != true
                }
            }
            ChromeControlGroup(
                backdrop = controlBackdrop, sharedDarkness = sharedControlDarkness, adaptive = sharedControlDarkness == null,
                sampleKey = tab to route,
                settled = controlsSettled,
                sampleRegion = { Modifier.align(Alignment.TopEnd).offset(y = toolbarTop)
                    .padding(end = toolbarEnd).size(width = controlSize * 2 + pairGap, height = controlSize) },
            ) {
            Box(Modifier.matchParentSize().clipToBounds()) {
                key("back-control") {
                    val backLabel = "Back"
                    val toolbarBlurEffects = rememberToolbarGlyphBlurEffects()
                    val backButton: @Composable (() -> Float) -> Unit = { blurFraction ->
                        val backColors = currentChromeControlMaterial().colors
                        val openHistory: (() -> Unit)? =
                            if (actionsEnabled && backDestinations.isNotEmpty()) ({ backMenuExpanded = true }) else null
                        // Use the same native glass renderer as the other top-bar actions,
                        // including the circular geometry transferred to the history menu.
                        val facePx = with(density) { controlSize.roundToPx().toFloat() }
                        GlasmioToolbarActionHost(
                            separationProgress = 0f,
                            presentationBounds = { Rect(0f, 0f, facePx, facePx) },
                            presentationTransform = { ToolbarActionTransform(1f, 1f, 0f, 0f) },
                        ) {
                            StarsBackButton(
                                onClick = onBack, onLongClick = openHistory, size = controlSize, grouped = true,
                                description = backLabel, ink = backColors.content, glyphHeight = 19.301.dp * glyphScale,
                                glyphModifier = Modifier.toolbarGlyphBlur(toolbarBlurEffects, blurFraction),
                                modifier = Modifier.glasmioMenuAnchor(backAnchor)
                                    .then(if (openHistory == null) Modifier else Modifier.semantics {
                                        onLongClick(backMenuLabel) { openHistory(); true }
                                    }),
                            )
                        }
                    }
                    val backPlacement = Modifier.align(Alignment.TopStart).offset {
                        IntOffset((tabletBackSides?.start ?: sidebarLeading()).roundToPx(), toolbarTop.roundToPx())
                    }.padding(start = if (tabletBackSides != null) 0.dp else toolbarStart)
                    if (chromeProgress == null) AnimatedVisibility(!root && !sidebarCategoryRoot, backPlacement,
                        enter = fadeIn(tween(PairedPageMotionMillis, easing = androidx.compose.animation.core.Easing { StarsToolbarMotion.move(it) })) + scaleIn(tween(PairedPageMotionMillis, easing = androidx.compose.animation.core.Easing { StarsToolbarMotion.move(it) }), initialScale = StarsToolbarMotion.EnterButtonScale),
                        exit = fadeOut(tween(PairedPageMotionMillis, easing = androidx.compose.animation.core.Easing { StarsToolbarMotion.move(it) })),
                    ) {
                        val blur = transition.animateFloat(
                            transitionSpec = { tween(PairedPageMotionMillis, easing = androidx.compose.animation.core.Easing { StarsToolbarMotion.move(it) }) },
                            label = "back ink blur",
                        ) { if (it == EnterExitState.Visible) 0f else 1f }
                        backButton { blur.value }
                    } else if (!sidebarCategoryRoot && (fromRoute != tab || !root)) {
                        val backPresence = { StarsToolbarMotion.presence(fromRoute != tab, !root, chromeProgress()) }
                        Box(backPlacement.graphicsLayer {
                            val t = backPresence()
                            alpha = t
                            scaleX = StarsToolbarMotion.buttonScale(fromRoute == tab && !root, t)
                            scaleY = scaleX
                            outsets = if (t > 0f && t < 1f) androidx.compose.ui.graphics.LayerOutsets(24.dp, 24.dp, 24.dp, 24.dp)
                                else androidx.compose.ui.graphics.LayerOutsets(0.dp, 0.dp, 0.dp, 0.dp)
                        }) { backButton { StarsToolbarMotion.visibilityBlur(backPresence()) } }
                    }
                }

                val pairRightInset = controlSize + StarsGlass.toolbarActionGap
                val localMorePresence = animateFloatAsState(if (playlistPage) 1f else 0f, tween(PairedPageMotionMillis, easing = androidx.compose.animation.core.Easing { StarsToolbarMotion.move(it) }), label = "playlist more")
                val morePresence = remember(chromeProgress, fromRoute, playlistPage) { derivedStateOf {
                    if (chromeProgress != null) StarsToolbarMotion.presence(fromRoute?.let(::isPlaylistCollectionRoute) == true, playlistPage, chromeProgress())
                    else localMorePresence.value
                } }
                val moreBlurEffects = rememberToolbarGlyphBlurEffects()
                val showPlaylistMore by remember(morePresence) { derivedStateOf { morePresence.value > .003f } }
                if (showPlaylistMore) {
                    // The detached More still uses its original circular lens,
                    // but must never start a private GPU probe during the route morph.
                    CompositionLocalProvider(LocalGlassShareBackdropTone provides true) {
                        StarsGlassIconButton(
                            onClick = { if (playlistPage && actionsEnabled) menu = LibraryToolbarMenu.More },
                            enabled = playlistPage && actionsEnabled,
                            size = controlSize,
                            modifier = Modifier.align(Alignment.TopEnd)
                                .offset(y = toolbarTop).padding(end = toolbarEnd)
                                .graphicsLayer {
                                    alpha = morePresence.value
                                    scaleX = StarsToolbarMotion.buttonScale(playlistPage && (chromeProgress == null || fromRoute?.let(::isPlaylistCollectionRoute) != true), alpha)
                                    scaleY = scaleX
                                }.glasmioMenuAnchor(moreAnchor),
                        ) {
                            StarsButtonGlyph(StarsButtonIcon.More, moreLabel, 25.dp * glyphScale, GlasmioTheme.colors.content, Modifier.toolbarGlyphBlur(moreBlurEffects) { StarsToolbarMotion.visibilityBlur(morePresence.value) })
                        }
                    }
                }
                StarsGlassToolbar(
                    target = target, route = route, routeProgress = chromeProgress,
                    actionsEnabled = actionsEnabled, buttonSize = controlSize, joinedGap = pairGap,
                    secondaryAnchorFor = { if (it == StarsToolbarAction.CreatePlaylist) playlistAnchor else null },
                    modifier = Modifier.align(Alignment.TopEnd).offset(y = toolbarTop).padding(end = toolbarEnd)
                        .offset { IntOffset(-(pairRightInset.toPx() * morePresence.value).toInt(), 0) },
                    titleTranslation = {
                        if (tabletRootToolbarTop != null) 0 else with(density) { with(rootHeadingMotion) {
                            val titleRest = statusTop + if (landscape) PhoneLandscapeHomeToolbarTop else TopChromeControlOffset
                            offset(titleY(rootTitleState, statusTop), statusTop).toInt() - titleRest.roundToPx()
                        } }
                    },
                    titleAlpha = {
                        if (tabletRootToolbarTop != null) 1f else with(density) { with(rootHeadingMotion) { opacity(titleY(rootTitleState, statusTop), statusTop) } }
                    },
                    titleBlur = {
                        if (tabletRootToolbarTop != null) 0f else with(density) { with(rootHeadingMotion) { blur(titleY(rootTitleState, statusTop), statusTop) } }
                    },
                    onAction = { action ->
                        when (action) {
                            StarsToolbarAction.Profile -> onProfile()
                            StarsToolbarAction.AddPlaylist -> { playlistMorphProbe("direct_plus_click"); onNewPlaylist() }
                            StarsToolbarAction.CreatePlaylist -> menu = LibraryToolbarMenu.Create
                            StarsToolbarAction.EntrySettings -> onEntrySettings()
                            StarsToolbarAction.Done -> if (editingCredits) onFinishCredits() else onFinishEntries()
                            StarsToolbarAction.Filter -> if (tools || playlistPage) menu = LibraryToolbarMenu.Filter
                            StarsToolbarAction.More -> if (!creditEditMenuClosing && (categoryMore || (root && tab == "library" && hasPinnedItems) || album != null || artist != null || playlistDetail || creditsSong != null || chartActions != null)) menu = LibraryToolbarMenu.More
                            StarsToolbarAction.Share -> if (chartActions != null) chartActions.share() else if (playlistDetail) playlistActions?.share?.invoke() else (album ?: artist)?.let(onAlbumShare)
                        }
                    },
                    anchorFor = { action ->
                        when (action) {
                            StarsToolbarAction.AddPlaylist -> playlistAnchor
                            StarsToolbarAction.CreatePlaylist -> addMenuAnchor
                            StarsToolbarAction.Filter -> filterAnchor
                            StarsToolbarAction.More -> moreAnchor
                            else -> null
                        }
                    },
                ) { action, accessible ->
                    val ink = GlasmioTheme.colors.content
                    Box(Modifier.graphicsLayer { scaleX = glyphScale; scaleY = glyphScale }, contentAlignment = Alignment.Center) {
                    when (action) {
                        StarsToolbarAction.Profile -> ProfileToolbarGlyph(accessible = accessible)
                        StarsToolbarAction.AddPlaylist -> LibraryRootActionGlyph(create = true, accessible = accessible)
                        StarsToolbarAction.CreatePlaylist -> Icon(
                            painterResource(R.drawable.icon_ref_playlist_plus),
                            stringResource(R.string.library_playlist_add_menu).takeIf { accessible },
                            Modifier.size(19.dp), tint = ink,
                        )
                        StarsToolbarAction.EntrySettings -> LibraryRootActionGlyph(create = false, accessible = accessible)
                        StarsToolbarAction.Done -> StarsButtonGlyph(StarsButtonIcon.Done,
                            stringResource(R.string.welcome_done).takeIf { accessible }, 19.dp, Color.White)
                        StarsToolbarAction.Share -> SfIcon("square.and.arrow.up",
                            stringResource(R.string.menu_share).takeIf { accessible }, size = 23.dp, tint = ink)
                        StarsToolbarAction.More -> StarsButtonGlyph(StarsButtonIcon.More, moreLabel.takeIf { accessible }, 25.dp, ink)
                        StarsToolbarAction.Filter -> {
                            val selected = if (tools || playlistPage) selectedFilter else lastSelectedFilter
                            Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                                if (selected) Box(Modifier.requiredSize(36.dp)
                                    .background(GlasmioTheme.colors.accent, CircleShape))
                                LibrarySortGlyph(tint = if (selected) Color.White else ink)
                                if (accessible) Box(Modifier.matchParentSize().semantics { contentDescription = filterLabel })
                            }
                        }
                    }
                    }
                }
            }
            }
        }
        if (backDestinations.isNotEmpty()) {
            val width = libraryMenuWidth(backDestinations.map { it.title })
            val rowHeight = libraryMenuRowHeight()
            val anchorLeft = backAnchor.bounds?.left
            val right = anchorLeft?.let { it.toInt() + with(density) { width.roundToPx() } }
            StarsGlassMenu(expanded = backMenuExpanded, onExpandedChange = { backMenuExpanded = it },
                itemCount = backDestinations.size, menuWidth = width,
                heightOverride = 20.dp + rowHeight * backDestinations.size,
                previewHeight = 20.dp + rowHeight * StarsMenuFullRows,
                backdrop = backdrop, menuAnchorState = backAnchor, targetRightInWindowPx = right,
                onClosed = {
                    val chosen = pendingBackIndex
                    pendingBackIndex = null
                    if (chosen != null) onBackDestination(chosen)
                },
            ) { panel, close ->
                backDestinations.forEachIndexed { index, destination ->
                    if (index == StarsMenuFullRows) StarsMenuContinuation()
                    GlasmioMenuItem(title = destination.title, backdrop = panel, rowHeight = rowHeight,
                        reserveIconSpace = false, checked = null, horizontalPadding = 16.dp, compactMultiline = true,
                        onClick = { pendingBackIndex = destination.index; close() })
                }
            }
        }
        if (root && tab == "library" && hasPinnedItems) {
            val pinsLabel = stringResource(R.string.library_edit_pinned_items)
            val sectionsLabel = stringResource(R.string.library_edit_sections)
            val rowHeight = libraryMenuRowHeight()
            StarsGlassMenu(expanded = menu == LibraryToolbarMenu.More,
                onExpandedChange = { menu = if (it) LibraryToolbarMenu.More else null },
                itemCount = if (tabletSidebarOpen) 1 else 2, menuWidth = libraryMenuWidth(if (tabletSidebarOpen) listOf(pinsLabel) else listOf(pinsLabel, sectionsLabel)),
                heightOverride = 20.dp + rowHeight * (if (tabletSidebarOpen) 1 else 2), backdrop = backdrop, menuAnchorState = moreAnchor,
                onClosed = {
                    val action = pendingRootEdit
                    pendingRootEdit = null
                    if (action == true) onEditPinnedItems() else if (action == false) onEntrySettings()
                }
            ) { panel, close ->
                GlasmioMenuItem(title = pinsLabel, backdrop = panel, rowHeight = rowHeight, checked = null,
                    icon = { Icon(painterResource(R.drawable.icon_menu_pin_outline), null, Modifier.size(19.dp), tint = GlasmioTheme.colors.content) },
                    onClick = { pendingRootEdit = true; close() })
                if (!tabletSidebarOpen) GlasmioMenuItem(title = sectionsLabel, backdrop = panel, rowHeight = rowHeight, checked = null,
                    icon = { Icon(painterResource(R.drawable.icon_ref_library_settings), null, Modifier.size(17.dp), tint = GlasmioTheme.colors.content) },
                    onClick = { pendingRootEdit = false; close() })
            }
        }
        if (chartActions != null) {
            val playLabel = stringResource(R.string.player_play)
            val shuffleLabel = stringResource(R.string.library_shuffle_play)
            val addLabel = stringResource(R.string.album_save_to_library)
            val rowHeight = libraryMenuRowHeight()
            StarsGlassMenu(expanded = menu == LibraryToolbarMenu.More,
                onExpandedChange = { menu = if (it) LibraryToolbarMenu.More else null },
                itemCount = 3, menuWidth = libraryMenuWidth(listOf(playLabel, shuffleLabel, addLabel)),
                heightOverride = 20.dp + rowHeight * 3, backdrop = backdrop, menuAnchorState = moreAnchor) { panel, close ->
                GlasmioMenuItem(title = playLabel, backdrop = panel, rowHeight = rowHeight, checked = null,
                    icon = { CalibratedMenuGlyph("play.fill") }, onClick = { close(); chartActions.play(false) })
                GlasmioMenuItem(title = shuffleLabel, backdrop = panel, rowHeight = rowHeight, checked = null,
                    icon = { CalibratedMenuGlyph("shuffle") }, onClick = { close(); chartActions.play(true) })
                GlasmioMenuItem(title = addLabel, backdrop = panel, rowHeight = rowHeight, checked = null,
                    enabled = chartActions.canAdd, icon = { CalibratedMenuGlyph("plus") }, onClick = { close(); chartActions.add() })
            }
        }
        if (album != null && albumActions != null) {
            AlbumDetailMoreMenu(albumActions, menu == LibraryToolbarMenu.More,
                { menu = if (it) LibraryToolbarMenu.More else null }, moreAnchor, backdrop)
        }
        if (artist != null) {
            val stationPlayback = DevicePlayback.get(androidx.compose.ui.platform.LocalContext.current.applicationContext)
            ArtistMoreMenu(
                full = isFullArtistDetail(route), expanded = menu == LibraryToolbarMenu.More,
                onExpandedChange = { menu = if (it) LibraryToolbarMenu.More else null },
                anchor = moreAnchor, backdrop = backdrop,
                liked = artistLiked, pinned = artistPinned, reduced = artistReduced, display = artistDisplay,
                onFavorite = onArtistFavorite, onShare = { onAlbumShare(artist) }, onPin = onArtistPin,
                onOpenArtist = { onOpenFullArtist(artist) }, onReduce = onArtistReduce,
                onDisplay = onArtistDisplay, onCreateStation = { stationPlayback.createArtistStation(artist) },
            )
        }
        if (creditsSong != null) {
            var creditsMenuRowsPx by remember(creditsSong.id) { mutableIntStateOf(0) }
            val creditsMenuHeight = with(density) {
                songMenuBaselineHeight(creditsMenuRowsPx, 10.dp.roundToPx(), 380.dp.toPx()).toDp()
            }
            SharedSongMenu(
                expanded = menu == LibraryToolbarMenu.More,
                onExpandedChange = { menu = if (it) LibraryToolbarMenu.More else null },
                song = creditsSong, inLibrary = creditsSongInLibrary,
                onAdd = onCreditsSongAdd, onRemove = onCreditsSongRemove,
                backdrop = backdrop, forceAboveAnchor = false,
                heightOverride = creditsMenuHeight, menuWidth = SongMenuWidth, anchor = {},
                onBaselineHeightChanged = { creditsMenuRowsPx = it },
                externalMenuAnchor = moreAnchor, showCredits = false,
                onEditCredits = { selected ->
                    creditEditMenuClosing = true
                    onEditCredits(selected)
                },
                onMenuClosed = { creditEditMenuClosing = false },
            )
        }
        if (playlistPage) {
            val createPlaylistLabel = stringResource(R.string.library_new_playlist)
            val createFolderLabel = stringResource(R.string.library_create_playlist_folder)
            val rowHeight = libraryMenuRowHeight()
            val menuWidth = libraryMenuWidth(listOf(createPlaylistLabel, createFolderLabel))
            StarsGlassMenu(
                expanded = menu == LibraryToolbarMenu.Create,
                onExpandedChange = { if (it) menu = LibraryToolbarMenu.Create else if (menu == LibraryToolbarMenu.Create) menu = null },
                itemCount = 2, menuWidth = menuWidth, heightOverride = 20.dp + rowHeight * 2,
                backdrop = backdrop, menuAnchorState = addMenuAnchor,
                targetRightInWindowPx = filterAnchor.bounds?.right?.toInt(),
                closeForHandoff = pendingCreate == RootToolbarPanel.NewPlaylist,
                onClosed = {
                    val action = pendingCreate
                    if (action == RootToolbarPanel.NewPlaylist) { playlistMorphProbe("create_menu_closed"); onNewPlaylist() }
                    if (action == RootToolbarPanel.NewPlaylistFolder) onNewPlaylistFolder()
                    // The playlist form uses the plus button as its source while it is open.
                    pendingCreate = null
                },
            ) { panel, close ->
                GlasmioMenuItem(
                    title = createPlaylistLabel, backdrop = panel, rowHeight = rowHeight,
                    checked = null, compactMultiline = true,
                    horizontalPadding = 16.dp,
                    onClick = { playlistMorphProbe("create_menu_row_click"); pendingCreate = RootToolbarPanel.NewPlaylist; close() },
                    icon = { Icon(painterResource(R.drawable.icon_song_menu_playlist), null, Modifier.size(19.dp), tint = GlasmioTheme.colors.content) },
                )
                GlasmioMenuItem(
                    title = createFolderLabel, backdrop = panel, rowHeight = rowHeight,
                    checked = null, compactMultiline = true,
                    horizontalPadding = 16.dp,
                    onClick = { pendingCreate = RootToolbarPanel.NewPlaylistFolder; close() },
                    icon = { Icon(painterResource(R.drawable.icon_ref_playlist_folder_add), null, Modifier.size(22.dp), tint = GlasmioTheme.colors.content) },
                )
            }
        }
        if (playlistDetail && playlistActions != null) {
            PlaylistDetailMoreMenu(playlistActions, menu == LibraryToolbarMenu.More,
                { menu = if (it) LibraryToolbarMenu.More else null }, moreAnchor, backdrop)
        }
        if (category != null) {
            LibraryToolbarMenus(category, filterFor(category), sortFor(category), gridFor(category),
                onFilter = { onFilter(category, it) }, onSort = { onSort(category, it) },
                onAlbumGrid = { onGrid(category, it) }, backdrop = backdrop, activeMenu = menu,
                onActiveMenu = { menu = it }, filterAnchor = filterAnchor, moreAnchor = moreAnchor, folderActions = folderActions)
        }
        }
    }
}

private fun toolbarBlend(from: Boolean, to: Boolean, progress: Float): Float =
    if (from == to) (if (to) 1f else 0f)
    else if (to) progress.coerceIn(0f, 1f) else 1f - progress.coerceIn(0f, 1f)

internal fun resolveToolbarScene(
    tab: String, root: Boolean, editing: Boolean, tools: Boolean, more: Boolean, album: Boolean,
    separateActions: Boolean = false,
    artistOnlyMore: Boolean = false,
    fullArtist: Boolean = false,
    playlistPage: Boolean = false,
    playlistDetail: Boolean = false,
    hasPinnedItems: Boolean = false,
): StarsToolbarScene {
    val actions = if (artistOnlyMore) {
        StarsToolbarActions(trailing = StarsToolbarAction.More)
    } else if (album || fullArtist || playlistDetail) {
        StarsToolbarActions(StarsToolbarAction.Share, StarsToolbarAction.More)
    } else if (playlistPage) {
        StarsToolbarActions(StarsToolbarAction.CreatePlaylist, StarsToolbarAction.Filter)
    } else if (root && tab == "library") {
        if (editing) StarsToolbarActions(trailing = StarsToolbarAction.Done)
        else StarsToolbarActions(StarsToolbarAction.AddPlaylist, if (hasPinnedItems) StarsToolbarAction.More else StarsToolbarAction.EntrySettings)
    } else if (root && tab == "home") {
        StarsToolbarActions(trailing = StarsToolbarAction.Profile)
    } else {
        StarsToolbarActions(
            leading = StarsToolbarAction.Filter.takeIf { tools },
            trailing = StarsToolbarAction.More.takeIf { more },
            separated = tools && more && separateActions,
        )
    }
    return StarsToolbarScene(tab, actions, root && !editing && actions.count > 0)
}

@Composable
private fun LibraryToolbarMenus(
    category: LibraryCategory,
    filter: LibraryFilter,
    sortOrder: LibrarySortOrder,
    albumGrid: Boolean,
    onFilter: (LibraryFilter) -> Unit,
    onSort: (LibrarySort) -> Unit,
    onAlbumGrid: (Boolean) -> Unit,
    backdrop: Backdrop,
    activeMenu: LibraryToolbarMenu?,
    onActiveMenu: (LibraryToolbarMenu?) -> Unit,
    filterAnchor: GlasmioMenuAnchorState,
    moreAnchor: GlasmioMenuAnchorState,
    folderActions: PlaylistFolderActions? = null,
) {
    val spec = remember(category) { libraryMenuSpec(category) }
    val sortOptions = spec.sortOptions
    val hasMore = sortOptions.isNotEmpty()
    val hasLayout = spec.hasLayout
    val sort = sortOrder.option.takeIf { it in sortOptions } ?: spec.defaultSort
    val sortDirectionRes = sortOrder.copy(option = sort).directionLabelRes()
    val sortDirectionLabel = sortDirectionRes?.let { stringResource(it) }
    val contentColor = GlasmioTheme.colors.content
    val allLabel = if (spec.usePlainAll) stringResource(R.string.library_menu_filter_all_plain)
        else stringResource(R.string.library_menu_filter_all, stringResource(category.title))
    val favoritesLabel = stringResource(R.string.library_menu_favorites)

    val gridLabel = stringResource(R.string.library_menu_layout_grid)
    val listLabel = stringResource(R.string.library_menu_layout_list)
    val sortLabels = sortOptions.map { stringResource(it.label) }
    val choices = LibraryFilter.entries
    val filterLabels = listOf(allLabel, favoritesLabel)
    val filterWidth = libraryMenuWidth(filterLabels)
    var pendingFolderAction by remember(folderActions != null) { mutableStateOf<(() -> Unit)?>(null) }
    val fontScale = LocalDensity.current.fontScale
    val rowHeight = libraryMenuRowHeight()
    val subtitleExtra = maxOf(12f, 13f * fontScale).dp
    val sectionSpacing = 13.dp

    fun reveal(menu: LibraryToolbarMenu, visible: Boolean) {
        if (visible) onActiveMenu(menu)
        else if (activeMenu == menu) onActiveMenu(null)
    }

    // The native shared header owns the glass; the menus use its real anchor portals.
    Box {
        StarsGlassMenu(
            expanded = activeMenu == LibraryToolbarMenu.Filter,
            onExpandedChange = { reveal(LibraryToolbarMenu.Filter, it) },
            itemCount = choices.size,
            heightOverride = 20.dp + sectionSpacing + rowHeight * choices.size,
            menuWidth = filterWidth,
            backdrop = backdrop,
            allowNativeOutsideDrag = true,
            menuAnchorState = filterAnchor,
        ) { menuBackdrop, close ->
            choices.forEach { choice ->
                val label = when (choice) {
                    LibraryFilter.All -> allLabel
                    LibraryFilter.Favorites -> favoritesLabel
                }
                val selected = filter
                GlasmioMenuItem(title = label, checked = selected == choice,
                    rowHeight = rowHeight, compactMultiline = true, horizontalPadding = 8.dp,
                    onClick = { onFilter(choice); close() }, backdrop = menuBackdrop, icon = {
                        when (choice) {
                            LibraryFilter.All -> when (category) {
                                LibraryCategory.Artists -> ArtistGlyph(Modifier.size(20.dp), contentColor)
                                LibraryCategory.Playlists, LibraryCategory.Albums, LibraryCategory.Recommendations, LibraryCategory.MusicVideos, LibraryCategory.Compilations ->
                                    LibraryCategoryGlyph(category, 20.dp, contentColor)
                                else -> SfIcon("music.note", null, size = 20.dp, tint = contentColor)
                            }
                            LibraryFilter.Favorites -> SfIcon("star", null, size = 20.dp, tint = contentColor)

                        }
                    })
                if (choice == LibraryFilter.All) LibraryMenuDivider()
            }

        }

        if (hasMore) {
            val renameLabel = stringResource(R.string.library_playlist_folder_rename)
            val moveLabel = stringResource(R.string.playlist_move)
            val deleteLabel = stringResource(R.string.playlist_delete)
            val moreLabels = sortLabels + (if (hasLayout) listOf(gridLabel, listLabel) else emptyList()) +
                (if (folderActions != null) listOf(renameLabel, moveLabel, deleteLabel) else emptyList())
            val moreWidth = libraryMenuWidth(moreLabels)
            val actionCount = sortOptions.size + (if (hasLayout) 2 else 0) + (if (folderActions != null) 3 else 0)
            val dividerCount = (if (hasLayout) 1 else 0) + (if (folderActions != null) 2 else 0)
            val folderPreview = if (folderActions != null) 20.dp + rowHeight * StarsMenuFullRows +
                sectionSpacing * 2 + (if (sortDirectionLabel != null && sort in sortOptions.take(4)) subtitleExtra else 0.dp)
                else null
            val menuHeight = 20.dp + sectionSpacing * dividerCount + rowHeight * actionCount +
                (if (sortDirectionLabel == null) 0.dp else subtitleExtra)
            StarsGlassMenu(
                expanded = activeMenu == LibraryToolbarMenu.More,
                onExpandedChange = { reveal(LibraryToolbarMenu.More, it) },
                itemCount = actionCount,
                heightOverride = menuHeight, previewHeight = folderPreview,
                menuWidth = moreWidth,
                backdrop = backdrop,
                allowNativeOutsideDrag = true,
                menuAnchorState = moreAnchor,
                onClosed = {
                    val run = pendingFolderAction
                    pendingFolderAction = null
                    run?.invoke()
                },
            ) { menuBackdrop, close ->
                fun afterClose(action: () -> Unit) { pendingFolderAction = action; close() }
                if (folderActions != null) {
                    GlasmioMenuItem(title = renameLabel, checked = false, rowHeight = rowHeight,
                        compactMultiline = true, horizontalPadding = 8.dp, backdrop = menuBackdrop,
                        icon = { CalibratedMenuGlyph("pencil") },
                        onClick = { afterClose(folderActions.rename) })
                    GlasmioMenuItem(title = moveLabel, checked = false, enabled = folderActions.canMove, rowHeight = rowHeight,
                        compactMultiline = true, horizontalPadding = 8.dp, backdrop = menuBackdrop,
                        icon = { Icon(painterResource(R.drawable.icon_ref_playlist_folder), null, Modifier.size(20.dp),
                            tint = if (folderActions.canMove) contentColor else GlasmioTheme.colors.secondaryContent) },
                        onClick = { afterClose(folderActions.move) })
                    LibraryMenuDivider()
                }
                if (hasLayout) {
                    GlasmioMenuItem(
                        title = gridLabel,
                        checked = albumGrid, icon = { LibraryLayoutGlyph(true, contentColor) }, rowHeight = rowHeight, compactMultiline = true, horizontalPadding = 8.dp,
                        onClick = { onAlbumGrid(true); close() },
                        backdrop = menuBackdrop,
                    )
                    GlasmioMenuItem(
                        title = listLabel,
                        checked = !albumGrid, icon = { LibraryLayoutGlyph(false, contentColor) }, rowHeight = rowHeight, compactMultiline = true, horizontalPadding = 8.dp,
                        onClick = { onAlbumGrid(false); close() },
                        backdrop = menuBackdrop,
                    )
                    LibraryMenuDivider()
                }
                sortOptions.forEachIndexed { index, choice ->
                    if (folderActions != null && index + 4 == StarsMenuFullRows) StarsMenuContinuation()
                    GlasmioMenuItem(
                        title = sortLabels[index],
                        subtitle = sortDirectionLabel.takeIf { sort == choice },
                        checked = sort == choice,
                        rowHeight = if (sort == choice && sortDirectionLabel != null) rowHeight + subtitleExtra else rowHeight,
                        compactMultiline = true,
                        horizontalPadding = 8.dp,
                        reserveIconSpace = false,
                        onClick = { onSort(choice); close() },
                        backdrop = menuBackdrop,
                    )
                }
                if (folderActions != null) {
                    LibraryMenuDivider()
                    GlasmioMenuItem(title = deleteLabel, checked = false, destructive = true,
                        rowHeight = rowHeight, compactMultiline = true, horizontalPadding = 8.dp, backdrop = menuBackdrop,
                        icon = { Icon(painterResource(R.drawable.icon_menu_delete_outline), null, Modifier.size(20.dp),
                            tint = GlasmioTheme.colors.destructive) },
                        onClick = { afterClose(folderActions.delete) })
                }
            }
        }
    }
}
@Composable
private fun libraryMenuWidth(labels: List<String>): androidx.compose.ui.unit.Dp {
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val labelWidth = labels.maxOfOrNull { label ->
        textMeasurer.measureMixedText(label, style = TextStyle(fontSize = 14.sp), maxLines = 1).size.width
    } ?: 0
    // Leave room for the check/icon rails while preserving the reference proportions.
    return starsMenuWidth(with(density) { labelWidth.toDp() } + 108.dp)
}

@Composable
private fun LibraryMenuDivider() {
    Spacer(Modifier.height(6.dp))
    StarsMenuDivider(inset = 11.dp)
    Spacer(Modifier.height(6.dp))
}

@Composable
private fun libraryMenuRowHeight() = maxOf(38f, 17f * LocalDensity.current.fontScale + 12f).dp

@Composable
internal fun LibraryLayoutGlyph(grid: Boolean, tint: Color) {
    Icon(painterResource(if (grid) R.drawable.icon_ref_library_layout_grid else R.drawable.icon_ref_library_layout_list),
        contentDescription = null, modifier = Modifier.size(18.dp), tint = tint)
}

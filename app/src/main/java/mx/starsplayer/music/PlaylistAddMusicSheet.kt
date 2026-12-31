@file:Suppress("INVISIBLE_REFERENCE", "INVISIBLE_MEMBER")

package mx.starsplayer.music

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import io.github.neoruaa.glasmio.ui.GlasmioMixedText as Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop
import mx.starsplayer.music.ui.theme.StarsForegroundGlassWindow
import io.github.neoruaa.glasmio.glass.render.backdrops.layerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop
import io.github.neoruaa.glasmio.glass.trackBackdropPosition
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioSegmentedControl
import io.github.neoruaa.glasmio.ui.IosAlertMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mx.starsplayer.music.ui.theme.SharedChromeSurface

/** Reuse the settings form's safe bounds, and cap this form to the size of its own task. */
internal fun tabletMusicFormPanel(
    width: Dp, height: Dp, safeLeft: Dp, safeTop: Dp, safeRight: Dp, safeBottom: Dp,
    widthCap: Dp, heightCap: Dp,
): SettingsTabletPanelBounds {
    val base = settingsTabletFloatingPanel(width, height, safeLeft, safeTop, safeRight, safeBottom)
    val panelWidth = minOf(base.width, widthCap)
    val panelHeight = minOf(base.height, heightCap)
    return SettingsTabletPanelBounds(base.left + (base.width - panelWidth) / 2,
        base.top + (base.height - panelHeight) / 2, panelWidth, panelHeight)
}

@Composable
private fun Modifier.tabletMusicFormOutsideTap(enabled: Boolean, onDismiss: () -> Unit): Modifier {
    val latest by rememberUpdatedState(onDismiss)
    if (!enabled) return this
    return pointerInput(Unit) {
        fun Offset.isInside() = x >= 0f && y >= 0f && x < size.width && y < size.height
        awaitEachGesture {
            val down = awaitFirstDown()
            if (!down.position.isInside()) return@awaitEachGesture
            down.consume()
            val up = waitForUpOrCancellation() ?: return@awaitEachGesture
            if (up.position.isInside()) { up.consume(); latest() }
        }
    }
}

/** Four real non-overlapping outside rectangles, never a clickable underneath
 * a glass control that shares sibling pointer input. */
@Composable
internal fun BoxScope.TabletMusicFormOutsideDismiss(
    panel: SettingsTabletPanelBounds, windowWidth: Dp, windowHeight: Dp,
    enabled: Boolean, onDismiss: () -> Unit,
) {
    Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(panel.top.coerceAtLeast(0.dp))
        .tabletMusicFormOutsideTap(enabled, onDismiss))
    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height((windowHeight - panel.bottom).coerceAtLeast(0.dp))
        .tabletMusicFormOutsideTap(enabled, onDismiss))
    Box(Modifier.align(AbsoluteAlignment.TopLeft).absoluteOffset(y = panel.top)
        .size(panel.left.coerceAtLeast(0.dp), panel.height).tabletMusicFormOutsideTap(enabled, onDismiss))
    Box(Modifier.align(AbsoluteAlignment.TopRight).absoluteOffset(y = panel.top)
        .size((windowWidth - panel.right).coerceAtLeast(0.dp), panel.height).tabletMusicFormOutsideTap(enabled, onDismiss))
}

private enum class AddMusicScope { Library, Artists, Albums, Group, ArtistDetail, ArtistMediaDetail, AlbumDetail, FullAlbumDetail, Playlists, Songs, RecentlyAdded, Playlist, Recommendations, Compilations, Genres, Composers, MusicVideos }
private data class PickerDestination(val scope: AddMusicScope, val source: String?)

private data class AddMusicBodyPage(
    val key: String,
    val scope: AddMusicScope,
    val search: Boolean,
    val group: HubSearchHit.Group?,
    val blank: Boolean,
    val results: List<HubSearchHit>?,
    val tracks: List<DeviceSong>,
    val list: androidx.compose.foundation.lazy.LazyListState,
    val headerHeight: Dp = 0.dp,
    val browseGroup: HubGroup? = null,
    val sourceName: String? = null,
    val browseDepth: Int = 0,
) {
    val depth: Int get() = if (search) browseDepth + if (group != null) 2 else 1 else browseDepth
}

@Composable
internal fun PlaylistAddMusicSheet(
    name: String, catalog: HubCatalog, libraryCatalog: HubCatalog, recentlyAdded: List<DeviceSong>, recentPlays: List<DeviceSong>,
    playlists: List<String>, existing: Set<Long>, tracksForPlaylist: (String) -> List<Long>,
    lyricSearch: suspend (String, Set<Long>) -> Map<Long, String>,
    searchHistory: List<String>, rememberSearchHit: (HubSearchHit) -> Unit, clearSearchHistory: () -> Unit,
    onDismiss: () -> Unit, onCloseStart: () -> Unit, queueMode: Boolean = false,
    libraryCategories: List<LibraryCategory> = LibraryCategory.mobileEntries.filter { it.defaultVisible },
    recommendations: List<SavedRecommendation> = emptyList(),
    onAdd: (List<Long>) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var searchActive by rememberSaveable { mutableStateOf(false) }
    var searchInLibrary by rememberSaveable { mutableStateOf(false) }
    var searchGroup by remember { mutableStateOf<HubSearchHit.Group?>(null) }
    var selected by remember { mutableStateOf(setOf<Long>()) }
    var scope by rememberSaveable { mutableStateOf(AddMusicScope.Library) }
    var sourceName by rememberSaveable { mutableStateOf<String?>(null) }
    var path by remember { mutableStateOf<List<PickerDestination>>(emptyList()) }
    val savedPickerLists = remember { mutableMapOf<String, androidx.compose.foundation.lazy.LazyListState>() }
    fun currentBrowseKey(): String = scope.name + ":" + sourceName.orEmpty()
    fun pushPicker(next: AddMusicScope, source: String? = null) {
        path = path + PickerDestination(scope, sourceName)
        scope = next; sourceName = source
    }
    fun popPicker() {
        val previous = path.lastOrNull() ?: PickerDestination(AddMusicScope.Library, null)
        savedPickerLists.remove(currentBrowseKey())
        path = path.dropLast(1)
        sourceName = previous.source
        scope = previous.scope
    }
    var closing by remember { mutableStateOf(false) }
    var pull by remember { mutableFloatStateOf(0f) }
    var returning by remember { mutableStateOf<Job?>(null) }
    var sheetHeight by remember { mutableFloatStateOf(1f) }
    val jobs = rememberCoroutineScope()
    val visibility = remember { Animatable(0f) }
    val tabletSheet = isTabletContentLayout()
    val tabletScale = remember { Animatable(IosAlertMotion.InitialScale) }
    val tabletDimming = remember { Animatable(0f) }
    suspend fun animateDismiss(velocity: Float = 0f) {
        if (tabletSheet) IosAlertMotion.animate(false, tabletScale, visibility, tabletDimming)
        else visibility.animateTo(0f, PlayerSheetCloseSpring, initialVelocity = -velocity.coerceAtLeast(0f) / sheetHeight)
    }

    val clean = query.trim()
    val ink = GlasmioTheme.colors.content
    val ground = starsPageBackground()
    val dark = GlasmioTheme.colors.isDark
    val title = if (queueMode) stringResource(R.string.queue_add_songs) else stringResource(R.string.playlist_add_to_named, name)
    val selectionTitle = if (selected.isEmpty() || queueMode) title else
        androidx.compose.ui.res.pluralStringResource(R.plurals.playlist_add_selection_count, selected.size, selected.size, name)
    val openingExisting = remember { existing }
    val latestDismiss by rememberUpdatedState(onDismiss)
    val latestAdd by rememberUpdatedState(onAdd)
    val searchCatalog = if (searchInLibrary) libraryCatalog else catalog
    val currentRecents = remember(searchHistory, searchCatalog) { resolveRecentSearchHits(searchHistory, searchCatalog) }
    var matches by remember(clean, searchCatalog) { mutableStateOf<List<HubSearchHit>?>(null) }
    LaunchedEffect(clean, searchCatalog, searchInLibrary) {
        if (clean.isNotBlank()) {
            delay(80)
            val literal = withContext(Dispatchers.Default) { rankHubLiteralSearch(searchCatalog, clean) }
            matches = literal.withoutLyrics.hits
            if (!searchInLibrary) {
                val excerpts = lyricSearch(clean, searchCatalog.byId.keys)
                if (excerpts.isNotEmpty()) matches = withContext(Dispatchers.Default) {
                    literal.withLyrics(excerpts).hits
                }
            }
        }
    }
    val suggestions = remember(catalog, openingExisting) { playlistSuggestions(catalog.newest, openingExisting, 0) }
    val fromHistory = remember(recentPlays, libraryCatalog, openingExisting) {
        recentPlays.filter { it.id in libraryCatalog.byId && it.id !in openingExisting }.distinctBy(DeviceSong::id).take(12)
    }
    val collections = remember(libraryCatalog, catalog, recommendations) {
        mapOf(
            AddMusicScope.Artists to libraryCatalog.artists,
            AddMusicScope.Albums to libraryCatalog.albums,
            AddMusicScope.Compilations to libraryCatalog.albums.filter { (catalog.groups[it.route] ?: it).isCompilationRelease() },
            AddMusicScope.Genres to libraryCatalog.genres.map { HubGroup(it.route, it.title, "", it.cover, it.tracks) },
            AddMusicScope.Composers to libraryCatalog.songs.groupBy { knownMusicMetadata(it.composer) }.mapNotNull { (name, tracks) ->
                if (name == null || tracks.isEmpty()) null else HubGroup(libraryComposerRoute(name), name, "", tracks.first(), tracks)
            }.sortedBy(HubGroup::title),
            AddMusicScope.Recommendations to recommendations.mapNotNull { rec ->
                val tracks = rec.tracks.mapNotNull(catalog.byId::get)
                tracks.firstOrNull()?.let { HubGroup(rec.route, rec.title, rec.subtitle, it, tracks) }
            },
        )
    }
    val allGroups = remember(collections) { collections.values.flatten().associateBy(HubGroup::route) }
    val browseGroup = remember(sourceName, scope, allGroups, catalog) {
        sourceName?.let { key -> if (scope == AddMusicScope.ArtistMediaDetail || scope == AddMusicScope.FullAlbumDetail)
            catalog.groups[key] ?: allGroups[key] else allGroups[key] ?: catalog.groups[key] }
    }
    val inScope = when (scope) {
        AddMusicScope.Songs -> libraryCatalog.newest
        AddMusicScope.RecentlyAdded -> recentlyAdded
        AddMusicScope.Group, AddMusicScope.ArtistDetail, AddMusicScope.ArtistMediaDetail -> browseGroup?.tracks.orEmpty()
        AddMusicScope.AlbumDetail, AddMusicScope.FullAlbumDetail -> albumOrderedTracks(browseGroup?.tracks.orEmpty())
        AddMusicScope.Playlist -> remember(sourceName, catalog, tracksForPlaylist) {
            sourceName?.let(tracksForPlaylist).orEmpty().mapNotNull(catalog.byId::get)
        }
        else -> emptyList()
    }

    Dialog(onDismissRequest = {
        when {
            closing -> Unit
            searchGroup != null -> searchGroup = null
            searchActive -> { searchActive = false; query = "" }
            scope != AddMusicScope.Library -> popPicker()
            else -> {
                closing = true
                onCloseStart()
                jobs.launch { animateDismiss(); latestDismiss() }
            }
        }
    }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val keyboard = LocalSoftwareKeyboardController.current
        val focusManager = LocalFocusManager.current
        val focus = remember { FocusRequester() }
        val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK) {
                result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { searchActive = true; query = it }
            }
        }
        fun dismiss(commit: Boolean, velocity: Float = 0f) {
            if (closing) return
            closing = true
            onCloseStart()
            returning?.cancel()
            keyboard?.hide()
            val chosen = if (commit) selected.toList() else emptyList()
            jobs.launch {
                visibility.snapTo((visibility.value - pull / sheetHeight).coerceIn(0f, 1f))
                pull = 0f
                if (chosen.isNotEmpty()) latestAdd(chosen)
                animateDismiss(velocity)
                latestDismiss()
            }
        }
        fun endSearch() {
            keyboard?.hide()
            focusManager.clearFocus()
            searchActive = false
            searchGroup = null
            query = ""
        }
        fun returnToSource() {
            if (searchGroup != null) searchGroup = null
            else if (searchActive) endSearch()
            else if (scope != AddMusicScope.Library) popPicker()
            else dismiss(false)
        }
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        StarsForegroundGlassWindow(window)
        DisposableEffect(window, dark) {
            window?.apply {
                setWindowAnimations(0)
                setDimAmount(0f)
                WindowCompat.getInsetsController(this, decorView).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            onDispose { }
        }
        LaunchedEffect(tabletSheet) {
            if (closing) return@LaunchedEffect
            if (!tabletSheet) visibility.animateTo(1f, tween(310))
            else if (visibility.value >= .99f) {
                tabletScale.snapTo(1f)
                tabletDimming.snapTo(1f)
                visibility.snapTo(1f)
            } else IosAlertMotion.animate(true, tabletScale, visibility, tabletDimming)
        }
        val inset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 8.dp
        val showBack = scope != AddMusicScope.Library || searchActive
        val sourceTitle = when (scope) {
            AddMusicScope.Recommendations -> stringResource(R.string.library_recommendations)
            AddMusicScope.Compilations -> stringResource(R.string.library_compilations)
            AddMusicScope.Genres -> stringResource(R.string.library_genres)
            AddMusicScope.Composers -> stringResource(R.string.library_composers)
            AddMusicScope.MusicVideos -> stringResource(R.string.library_music_videos)
            AddMusicScope.Artists -> stringResource(R.string.library_artists)
            AddMusicScope.Albums -> stringResource(R.string.library_albums)
            AddMusicScope.Group, AddMusicScope.ArtistDetail, AddMusicScope.ArtistMediaDetail -> browseGroup?.title.orEmpty()
            AddMusicScope.AlbumDetail, AddMusicScope.FullAlbumDetail -> if (path.lastOrNull()?.scope in setOf(AddMusicScope.ArtistDetail, AddMusicScope.ArtistMediaDetail))
                path.lastOrNull()?.source?.let { allGroups[it] ?: catalog.groups[it] }?.title.orEmpty() else ""
            AddMusicScope.Playlists -> stringResource(R.string.library_playlists)
            AddMusicScope.Songs -> stringResource(R.string.library_songs)
            AddMusicScope.RecentlyAdded -> stringResource(R.string.library_recently_added)
            AddMusicScope.Playlist -> sourceName.orEmpty()
            else -> selectionTitle
        }.let { if (searchActive) selectionTitle else it }
        val blue = GlasmioTheme.colors.accent
        val landscape = isPhoneLandscapeLayout()
        val childHeading = scope != AddMusicScope.Library && !searchActive
        val headerHeight = if (childHeading) { if (landscape) 66.dp else 84.dp }
            else if (landscape) { if (searchActive) 144.dp else 98.dp }
            else if (searchActive) 172.dp else 126.dp
        val backdrop = rememberLayerBackdrop()
        val libraryList = rememberLazyListState()
        val browseKey = if (searchActive) searchGroup?.key ?: "search:" + searchInLibrary else currentBrowseKey()
        val isLibraryLanding = scope == AddMusicScope.Library && !searchActive
        val listState = if (isLibraryLanding) libraryList else if (searchActive) key(browseKey) { rememberLazyListState() }
            else remember(browseKey) { savedPickerLists.getOrPut(browseKey) { androidx.compose.foundation.lazy.LazyListState() } }
        val bodyPage = AddMusicBodyPage(
            browseKey, scope, searchActive, searchGroup, clean.isBlank(),
            if (clean.isBlank()) currentRecents else matches, inScope, listState,
            browseGroup = browseGroup, sourceName = sourceName, browseDepth = path.size,
        )
        val fastVelocity = with(LocalDensity.current) { 1000.dp.toPx() }
        val onRelease by rememberUpdatedState<(Float?) -> Unit> { velocity ->
            when (playbackSheetPullRelease(pull, sheetHeight, velocity, fastVelocity)) {
                SheetPullRelease.Return -> {
                    returning?.cancel()
                    returning = jobs.launch {
                        Animatable(pull).animateTo(0f, PlayerSheetReturnSpring) { pull = value.coerceAtLeast(0f) }
                    }
                }
                SheetPullRelease.Close, SheetPullRelease.Fling -> dismiss(false, velocity ?: 0f)
            }
        }
        val drag = remember {
            PlayerSheetDrag(
                onStart = { returning?.cancel() },
                onDelta = { dy -> pull = (pull + dy).coerceAtLeast(0f) },
                onFinish = { onRelease(it) },
            )
        }
        val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
        val canStart by rememberUpdatedState {
            !tabletSheet && !closing && visibility.value > .995f && !listState.canScrollBackward &&
                !imeVisible
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            Box(Modifier.matchParentSize().starsModalBackdrop {
                if (tabletSheet) tabletDimming.value else modalBackdropProgress(visibility.value, pull / sheetHeight)
            })
            val direction = LocalLayoutDirection.current
            val density = LocalDensity.current
            val safe = WindowInsets.safeDrawing.union(WindowInsets.ime)
            val safeLeft = with(density) { safe.getLeft(this, direction).toDp() }
            val safeTop = with(density) { safe.getTop(this).toDp() }
            val safeRight = with(density) { safe.getRight(this, direction).toDp() }
            val safeBottom = with(density) { safe.getBottom(this).toDp() }
            val tabletPanel = tabletMusicFormPanel(maxWidth, maxHeight, safeLeft, safeTop, safeRight, safeBottom,
                widthCap = 760.dp, heightCap = 760.dp)
            val formShape = RoundedCornerShape(34.dp)
            if (tabletSheet) TabletMusicFormOutsideDismiss(tabletPanel, maxWidth, maxHeight,
                !closing && visibility.value >= .99f, { dismiss(false) })
            val panelModifier = if (tabletSheet) {
                Modifier.align(AbsoluteAlignment.TopLeft).absoluteOffset(tabletPanel.left, tabletPanel.top)
                    .size(tabletPanel.width, tabletPanel.height)
                    .graphicsLayer {
                        alpha = visibility.value.coerceIn(0f, 1f)
                        val scaleRoom = minOf(
                            (maxWidth - safeLeft - safeRight).value / tabletPanel.width.value,
                            (maxHeight - safeTop - safeBottom).value / tabletPanel.height.value,
                            IosAlertMotion.InitialScale,
                        ).coerceAtLeast(1f)
                        val progress = ((tabletScale.value - 1f) / (IosAlertMotion.InitialScale - 1f)).coerceIn(0f, 1f)
                        scaleX = 1f + (scaleRoom - 1f) * progress
                        scaleY = scaleX
                    }
                    .shadow(24.dp, formShape, clip = false).clip(formShape).background(ground)
                    .semantics { paneTitle = title }
            } else {
                Modifier.fillMaxSize().padding(top = inset).onSizeChanged { sheetHeight = it.height.toFloat().coerceAtLeast(1f) }
                    .graphicsLayer { translationY = size.height * (1f - visibility.value) + pull }
                    .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)).background(ground)
                    .semantics { paneTitle = title }.topEdgeDismissDrag(drag) { canStart() }
            }
            Box(panelModifier) {
                val frost = rememberTopMaskPresence(listState.canScrollBackward)
                val showFrost by remember(frost) { derivedStateOf { frost.value > .005f } }
                Box(Modifier.fillMaxSize().then(if (tabletSheet) Modifier else Modifier.imePadding().navigationBarsPadding())) {
                    val toggle: (Long) -> Unit = { id ->
                        if (id !in openingExisting && !closing) selected = if (id in selected) selected - id else selected + id
                    }
                    Box(Modifier.matchParentSize().layerBackdrop(backdrop, reuseContent = true)
                        .trackBackdropPosition(backdrop).background(ground)) {
                        AnimatedContent(
                            bodyPage.copy(headerHeight = headerHeight), modifier = Modifier.fillMaxSize(),
                            contentKey = AddMusicBodyPage::key,
                            transitionSpec = {
                                if (targetState.depth > initialState.depth) {
                                    (slideInHorizontally(tween(PairedPageMotionMillis, easing = PairedPageMotionEasing)) { it }
                                        togetherWith slideOutHorizontally(tween(PairedPageMotionMillis, easing = PairedPageMotionEasing)) { -it / 3 })
                                        .apply { targetContentZIndex = 1f }.using(null)
                                } else if (targetState.depth < initialState.depth) {
                                    (slideInHorizontally(tween(PairedPageMotionMillis, easing = PairedPageMotionEasing)) { -it / 3 }
                                        togetherWith slideOutHorizontally(tween(PairedPageMotionMillis, easing = PairedPageMotionEasing)) { it })
                                        .apply { targetContentZIndex = -1f }.using(null)
                                } else {
                                    (fadeIn(tween(PairedPageMotionMillis, easing = PairedPageMotionEasing)) togetherWith
                                        fadeOut(tween(PairedPageMotionMillis, easing = PairedPageMotionEasing), targetAlpha = .999f)).apply { targetContentZIndex = 1f }.using(null)
                                }
                            }, label = "add music source handoff",
                        ) { page ->
                        StarsScrollableBody {
                        LazyColumn(Modifier.fillMaxSize().background(ground), state = page.list,
                            userScrollEnabled = !closing && page.key == browseKey,
                            contentPadding = PaddingValues(top = page.headerHeight, bottom = 20.dp)) {
                            if (page.search) {
                                val group = page.group
                                val results = page.results
                                if (group != null) {
                                    item { PickerResultHeading(group.entry.title) }
                                    items(group.entry.tracks, key = DeviceSong::id) { song ->
                                        Box(Modifier.padding(horizontal = 16.dp)) {
                                            PickerSongRow(song, song.id in selected, song.id in openingExisting, true, toggle)
                                        }
                                    }
                                } else {
                                    if (page.blank && results.orEmpty().isNotEmpty()) item("picker-recent-searches-heading") {
                                        Row(animateTrackItem().fillMaxWidth().padding(horizontal = 16.dp).padding(top = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically) {
                                            Text(stringResource(R.string.hub_recent_searches), Modifier.weight(1f).semantics { heading() },
                                                fontSize = 15.sp, fontWeight = FontWeight.Bold, color = ink)
                                            Text(stringResource(R.string.playlist_search_clear), Modifier.clip(CircleShape)
                                                .clickable(onClick = clearSearchHistory).padding(horizontal = 5.dp, vertical = 8.dp),
                                                fontSize = 13.sp, color = Color(0xffff3b30))
                                        }
                                    }
                                    if (results != null && results.isEmpty()) item("picker-empty-search") {
                                        Box(animateTrackItem()) {
                                            PickerEmpty(if (page.blank) R.string.hub_no_search_history else R.string.hub_no_search_results)
                                        }
                                    } else if (results != null) items(results, key = HubSearchHit::key) { hit ->
                                        when (hit) {
                                            is HubSearchHit.Song -> Box(animateTrackItem().padding(horizontal = 16.dp)) {
                                                PickerSongRow(hit.track, hit.track.id in selected, hit.track.id in openingExisting, true) { id ->
                                                    if (id !in selected && id !in openingExisting) rememberSearchHit(hit)
                                                    toggle(id)
                                                }
                                            }
                                            is HubSearchHit.Group -> Box(animateTrackItem()) {
                                                PickerSearchGroup(hit) {
                                                    rememberSearchHit(hit)
                                                    searchGroup = hit
                                                    keyboard?.hide()
                                                    focusManager.clearFocus()
                                                }
                                            }
                                        }
                                    }
                                }
                            } else when (page.scope) {
                                AddMusicScope.Library -> {
                                    item { PickerHeading(R.string.tab_library) }
                                    item {
                                        libraryCategories.forEach { category ->
                                            PickerSourceRow(stringResource(category.title), category = category, divide = true) {
                                                pushPicker(when (category) {
                                                    LibraryCategory.Playlists -> AddMusicScope.Playlists
                                                    LibraryCategory.RecentlyAdded -> AddMusicScope.RecentlyAdded
                                                    LibraryCategory.Artists -> AddMusicScope.Artists
                                                    LibraryCategory.Albums -> AddMusicScope.Albums
                                                    LibraryCategory.Songs -> AddMusicScope.Songs
                                                    LibraryCategory.Recommendations -> AddMusicScope.Recommendations
                                                    LibraryCategory.Compilations -> AddMusicScope.Compilations
                                                    LibraryCategory.Genres -> AddMusicScope.Genres
                                                    LibraryCategory.Composers -> AddMusicScope.Composers
                                                    LibraryCategory.MusicVideos -> AddMusicScope.MusicVideos
                                                })
                                            }
                                        }
                                        PickerSourceRow(stringResource(R.string.library_recently_added), R.drawable.icon_picker_recently_added) {
                                            pushPicker(AddMusicScope.RecentlyAdded)
                                        }
                                    }
                                    if (suggestions.isNotEmpty()) {
                                        item("picker-suggestions-heading") { Box(animateTrackItem()) { PickerHeading(R.string.playlist_suggestions, top = 23.dp) } }
                                        item("picker-suggestions") { Box(animateTrackItem()) { PickerCarousel(suggestions, selected, openingExisting, toggle) } }
                                    }
                                    if (fromHistory.isNotEmpty()) {
                                        item("picker-history-heading") { Box(animateTrackItem()) { PickerHeading(R.string.hub_recently_played, top = 24.dp) } }
                                        item("picker-history") { Box(animateTrackItem()) { PickerCarousel(fromHistory, selected, openingExisting, toggle) } }
                                    }
                                }
                                AddMusicScope.Artists, AddMusicScope.Albums, AddMusicScope.Compilations,
                                AddMusicScope.Recommendations, AddMusicScope.Genres, AddMusicScope.Composers -> {
                                    val artists = page.scope == AddMusicScope.Artists
                                    val groups = collections[page.scope].orEmpty()
                                    if (groups.isEmpty()) item { PickerEmpty(R.string.playlist_add_empty_source) }
                                    else items(groups, key = HubGroup::route) { group ->
                                        val open = {
                                            pushPicker(when (page.scope) {
                                                AddMusicScope.Artists -> AddMusicScope.ArtistDetail
                                                AddMusicScope.Albums, AddMusicScope.Compilations -> AddMusicScope.AlbumDetail
                                                else -> AddMusicScope.Group
                                            }, group.route)
                                        }
                                        when (page.scope) {
                                            AddMusicScope.Genres -> PickerSourceRow(group.title, category = LibraryCategory.Genres, divide = true, onClick = open)
                                            AddMusicScope.Composers -> PickerSourceRow(group.title, category = LibraryCategory.Composers, divide = true, onClick = open)
                                            else -> PickerSearchGroup(HubSearchHit.Group(group, artists), libraryBrowse = true, onOpen = open)
                                        }
                                    }
                                }
                                AddMusicScope.Playlists -> {
                                    val sources = playlists.filterNot { it == name }
                                    if (sources.isEmpty()) item { PickerEmpty(R.string.library_empty_playlists) }
                                    else items(sources, key = { it }) { playlist ->
                                        PickerPlaylistSourceRow(playlist, tracksForPlaylist(playlist).mapNotNull(catalog.byId::get)) {
                                            pushPicker(AddMusicScope.Playlist, playlist)
                                        }
                                    }
                                }
                                AddMusicScope.ArtistDetail, AddMusicScope.ArtistMediaDetail -> {
                                    val artist = page.browseGroup
                                    if (artist == null) item { PickerEmpty(R.string.playlist_add_empty_source) }
                                    else {
                                        val full = page.scope == AddMusicScope.ArtistMediaDetail
                                        val source = if (full) catalog else libraryCatalog
                                        val albums = artist.tracks.mapNotNull { source.groups[it.hubAlbumRoute()] }
                                            .distinctBy(HubGroup::route).sortedBy(HubGroup::title)
                                        item(key = "artist-picker-header") {
                                            Column(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 18.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally) {
                                                ArtistListCover(artist.route, Modifier.size(66.dp))
                                                Spacer(Modifier.height(10.dp))
                                                Row(Modifier.clickable(enabled = !full) { pushPicker(AddMusicScope.ArtistMediaDetail, artist.route) },
                                                    verticalAlignment = Alignment.CenterVertically) {
                                                    Text(artist.title, fontSize = 21.sp, fontWeight = FontWeight.Bold, color = ink)
                                                    if (!full) SfIcon("chevron.right", null, Modifier.padding(start = 3.dp), size = 12.dp, tint = ink.copy(alpha = .45f))
                                                }
                                            }
                                        }
                                        if (full) {
                                            val newest = albums.maxByOrNull { it.cover.dateAdded }
                                            if (newest != null) {
                                                item { PickerHeading(R.string.artist_latest_release) }
                                                item { PickerSearchGroup(HubSearchHit.Group(newest, false), libraryBrowse = true) { pushPicker(AddMusicScope.FullAlbumDetail, newest.route) } }
                                            }
                                            if (artist.tracks.isNotEmpty()) {
                                                item { PickerHeading(R.string.artist_top_songs) }
                                                items(artist.tracks.take(12), key = { "artist-song:" + it.id }) { song ->
                                                    Box(Modifier.padding(horizontal = 16.dp)) { PickerSongRow(song, song.id in selected, song.id in openingExisting, true, toggle) }
                                                }
                                            }
                                        }
                                        if (albums.isNotEmpty()) {
                                            item { PickerHeading(R.string.library_albums, top = 6.dp) }
                                            items(albums.chunked(if (landscape) 4 else 2), key = { row -> row.first().route }) { row ->
                                                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                                    val count = if (landscape) 4 else 2
                                                    row.forEach { album ->
                                                        Column(Modifier.weight(1f).clickable { pushPicker(if (full) AddMusicScope.FullAlbumDetail else AddMusicScope.AlbumDetail, album.route) }) {
                                                            SongThumbnail(album.cover.albumId, Modifier.fillMaxWidth().aspectRatio(1f), corner = 6.dp)
                                                            Spacer(Modifier.height(5.dp))
                                                            Text(album.title, fontSize = 13.sp, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                            if (album.cover.year > 0) Text(album.cover.year.toString(), fontSize = 11.sp, color = GlasmioTheme.colors.secondaryContent)
                                                        }
                                                    }
                                                    repeat(count - row.size) { Spacer(Modifier.weight(1f)) }
                                                }
                                            }
                                        }
                                    }
                                }
                                AddMusicScope.AlbumDetail, AddMusicScope.FullAlbumDetail -> {
                                    val album = page.browseGroup
                                    if (album != null) {
                                        item(key = "compact-album-header") {
                                            PickerAlbumHeader(album, page.tracks, selected, openingExisting, onArtist = {
                                                val artist = catalog.creditedArtists(album.cover).firstOrNull()
                                                if (artist != null) pushPicker(AddMusicScope.ArtistMediaDetail, artist.route)
                                            }, onAddAll = {
                                                val ids = page.tracks.map(DeviceSong::id).filterNot(openingExisting::contains)
                                                selected = if (ids.all(selected::contains)) selected - ids.toSet() else selected + ids
                                            })
                                        }
                                        items(page.tracks, key = DeviceSong::id) { song ->
                                            PickerAlbumTrackRow(song, page.tracks.indexOf(song) + 1, song.id in selected, song.id in openingExisting, toggle)
                                        }
                                    } else item { PickerEmpty(R.string.playlist_add_empty_source) }
                                }
                                AddMusicScope.Playlist -> {
                                    if (page.tracks.isEmpty()) item { PickerEmpty(R.string.playlist_add_empty_source) }
                                    else {
                                        item(key = "playlist-picker-header") {
                                            PickerPlaylistHeader(page.sourceName.orEmpty(), page.tracks, selected, openingExisting) {
                                                val ids = page.tracks.map(DeviceSong::id).filterNot(openingExisting::contains)
                                                selected = if (ids.all(selected::contains)) selected - ids.toSet() else selected + ids
                                            }
                                        }
                                        items(page.tracks, key = DeviceSong::id) { song ->
                                            Box(Modifier.padding(horizontal = 16.dp)) { PickerSongRow(song, song.id in selected, song.id in openingExisting, true, toggle) }
                                        }
                                    }
                                }
                                else -> {
                                    if (page.tracks.isEmpty()) item { PickerEmpty(R.string.playlist_add_empty_source) }
                                    else items(page.tracks, key = DeviceSong::id) { song ->
                                        Box(Modifier.padding(horizontal = 16.dp)) {
                                            PickerSongRow(song, song.id in selected, song.id in openingExisting, true, toggle)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    }
                    }
                    if (showFrost) {
                        FrostedTopMask(backdrop, headerHeight + 8.dp, ground,
                            modifier = Modifier.align(Alignment.TopCenter).graphicsLayer { alpha = frost.value },
                            fadesAtBottom = true, fadeHeight = if (landscape) headerHeight else 54.dp, gradualGradient = landscape,
                            dividerOwnsStatusBar = false, touchOpacity = { frost.value })
                    }
                    CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
                        Column(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(headerHeight).padding(start = 16.dp, end = 16.dp, top = if (childHeading) 10.dp else if (landscape) 12.dp else 40.dp)) {
                            if (childHeading) {
                                Text(title, Modifier.fillMaxWidth(), textAlign = TextAlign.Center, fontSize = 11.sp, lineHeight = 15.sp,
                                    color = GlasmioTheme.colors.secondaryContent, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Spacer(Modifier.height(3.dp))
                            }
                            Box(Modifier.fillMaxWidth().height(40.dp)) {
                                StarsBackButton(
                                    onClick = ::returnToSource, size = 39.dp, modifier = Modifier.align(Alignment.CenterStart),
                                    description = stringResource(if (showBack) R.string.playlist_add_back else android.R.string.cancel),
                                    ink = ink, glyphHeight = 17.dp, showsClose = !showBack,
                                )
                                Text(sourceTitle, Modifier.align(Alignment.Center).padding(horizontal = 47.dp).semantics { heading() },
                                    textAlign = TextAlign.Center, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                                    color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                StarsPillButton(Modifier.align(Alignment.CenterEnd).size(39.dp), blue,
                                    { dismiss(true) }, enabled = !closing, role = null) {
                                    StarsButtonGlyph(StarsButtonIcon.Done, stringResource(R.string.welcome_done), 18.dp, Color.White)
                                }
                            }
                            if (!childHeading) {
                            Spacer(Modifier.height(7.dp))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SharedChromeSurface(null, sharePalette = false, cancelPressFeedback = true,
                                modifier = Modifier.weight(1f).height(38.dp), shape = CircleShape) {
                                Row(Modifier.fillMaxSize().padding(start = 12.dp, end = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    SearchGlyph(SearchIcon.Magnifier, ink, 17.dp)
                                    BasicTextField(query, { searchActive = true; searchGroup = null; query = it }, Modifier.weight(1f).padding(start = 8.dp).focusRequester(focus)
                                            .onFocusChanged { if (it.isFocused) searchActive = true },
                                        textStyle = TextStyle(color = ink, fontSize = 15.sp), singleLine = true,
                                        cursorBrush = SolidColor(blue), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }), decorationBox = { field ->
                                            Box {
                                                if (query.isEmpty()) Text(stringResource(R.string.hub_search_all_hint),
                                                    fontSize = 15.sp, color = ink.copy(alpha = .42f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                field()
                                            }
                                        })
                                    Box(Modifier.size(34.dp).clip(CircleShape).clickable {
                                        if (query.isNotEmpty()) { query = ""; focus.requestFocus(); keyboard?.show() }
                                        else try {
                                            voice.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                                                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM))
                                        } catch (_: ActivityNotFoundException) {
                                            focus.requestFocus(); keyboard?.show()
                                        }
                                    }, contentAlignment = Alignment.Center) {
                                        SearchGlyph(if (query.isEmpty()) SearchIcon.Mic else SearchIcon.Clear, ink, 17.dp,
                                            stringResource(if (query.isEmpty()) R.string.hub_voice_search else R.string.hub_clear_search))
                                    }
                                }
                            }
                                if (searchActive) StarsGlassGlyphButton(StarsButtonIcon.Close,
                                    stringResource(R.string.playlist_search_close), 38.dp, 18.dp, ink, ::endSearch)
                                }
                                if (searchActive) {
                                    Spacer(Modifier.height(13.dp))
                                    StarsSearchScopeTabs(searchInLibrary,
                                        { searchInLibrary = it; searchGroup = null }, 29.dp, !closing,
                                        R.string.hub_media_library, R.string.hub_search_your_library)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PickerHeading(label: Int, top: Dp = 15.dp) {
    Text(stringResource(label), Modifier.padding(start = 16.dp, end = 16.dp, top = top, bottom = 6.dp).semantics { heading() },
        fontSize = 15.sp, fontWeight = FontWeight.Bold, color = GlasmioTheme.colors.content)
}

@Composable
private fun PickerEmpty(label: Int) {
    Text(stringResource(label), Modifier.padding(20.dp), color = GlasmioTheme.colors.secondaryContent, fontSize = 14.sp)
}

@Composable
private fun PickerSourceRow(label: String, glyph: Int? = null, playlist: Boolean = false, songs: Boolean = false, divide: Boolean = false, category: LibraryCategory? = null, onClick: () -> Unit) {
    val ink = GlasmioTheme.colors.content
    Column {
        Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable(onClick = onClick)
            .padding(start = 16.dp, end = 12.dp, top = 9.dp, bottom = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(24.dp), contentAlignment = Alignment.Center) {
                if (category != null) LibraryCategoryGlyph(category, 21.dp, ink)
                else if (playlist) LibraryCategoryGlyph(LibraryCategory.Playlists, 21.dp, ink)
                else if (songs) LibraryCategoryGlyph(LibraryCategory.Songs, 21.dp, ink)
                else if (glyph != null) Icon(painterResource(glyph), null, Modifier.size(21.dp), tint = ink)
            }
            Text(label, Modifier.weight(1f).padding(start = 12.dp), fontSize = 15.sp, color = ink)
            SfIcon("chevron.right", null, size = 11.dp, tint = ink.copy(alpha = .24f))
        }
        if (divide) Spacer(Modifier.fillMaxWidth().padding(start = 52.dp).height(.65.dp).background(GlasmioTheme.colors.separator))
    }
}

@Composable
private fun PickerCarousel(songs: List<DeviceSong>, selected: Set<Long>, existing: Set<Long>, toggle: (Long) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val pageWidth = (maxWidth - 32.dp).coerceAtLeast(1.dp)
        StarsCardRail(
            contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            items(songs.chunked(4), key = { it.first().id }) { group ->
                Column(Modifier.width(pageWidth)) {
                    group.forEachIndexed { i, song ->
                        PickerSongRow(song, song.id in selected, song.id in existing, i < group.lastIndex, toggle)
                    }
                }
            }
        }
    }
}

@Composable
private fun PickerSongRow(song: DeviceSong, selected: Boolean, existing: Boolean, divide: Boolean, toggle: (Long) -> Unit) {
    val ink = GlasmioTheme.colors.content
    val secondary = GlasmioTheme.colors.secondaryContent
    val tint = when { existing -> secondary.copy(alpha = .5f); selected -> GlasmioTheme.colors.accent; else -> ink }
    Column {
        Row(Modifier.fillMaxWidth().heightIn(min = 53.dp).clickable(enabled = !existing) { toggle(song.id) }
            .semantics { this.selected = selected || existing }.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            SongThumbnail(song.albumId, Modifier.size(40.dp), corner = 4.dp,
                missingBackground = ink.copy(alpha = .08f)) {
                SfIcon("music.note", null, size = 17.dp, tint = secondary)
            }
            Column(Modifier.weight(1f).padding(start = 13.dp, end = 8.dp)) {
                Text(song.title, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = ink)
                Text(song.artist, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = secondary)
            }
            Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                val label = stringResource(if (existing) R.string.menu_in_library else if (selected) R.string.playlist_remove_track else R.string.menu_add)
                if (selected || existing) {
                    StarsButtonGlyph(StarsButtonIcon.Done, label, 15.dp, tint)
                } else Icon(painterResource(R.drawable.icon_playlist_circle_plus), label, Modifier.size(17.dp), tint = tint)
            }
        }
        if (divide) Spacer(Modifier.fillMaxWidth().padding(start = 53.dp).height(.65.dp).background(GlasmioTheme.colors.separator))
    }
}

@Composable
private fun PickerResultHeading(title: String) {
    Text(title, Modifier.padding(horizontal = 16.dp, vertical = 12.dp).semantics { heading() },
        fontSize = 15.sp, fontWeight = FontWeight.Bold, color = GlasmioTheme.colors.content)
}

@Composable
private fun PickerSearchGroup(hit: HubSearchHit.Group, libraryBrowse: Boolean = false, onOpen: () -> Unit) {
    val ink = GlasmioTheme.colors.content
    val muted = GlasmioTheme.colors.secondaryContent
    Column(Modifier.padding(horizontal = 10.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = if (libraryBrowse) 47.dp else 62.dp).clickable(onClick = onOpen).padding(vertical = if (libraryBrowse) 4.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (hit.isArtist) {
                ArtistListCover(hit.entry.route, Modifier.size(if (libraryBrowse) 40.dp else 46.dp))
            } else {
                SongThumbnail(hit.entry.cover.albumId, Modifier.size(if (libraryBrowse) 40.dp else 46.dp), corner = 5.dp,
                    missingBackground = ink.copy(alpha = .085f)) {
                    LibraryCategoryGlyph(LibraryCategory.Albums, 21.dp, muted)
                }
            }
            Column(Modifier.weight(1f).padding(start = if (libraryBrowse) 12.dp else 18.dp)) {
                Text(hit.entry.title, fontSize = 15.sp, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!libraryBrowse || !hit.isArtist) Text(if (libraryBrowse) hit.entry.subtitle else stringResource(if (hit.isArtist) R.string.library_menu_sort_artist else R.string.library_albums),
                    fontSize = 12.sp, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            SfIcon("chevron.right", null, Modifier.padding(end = 4.dp), size = 11.dp, tint = ink.copy(alpha = .25f))
        }
        Spacer(Modifier.fillMaxWidth().height(.65.dp).background(GlasmioTheme.colors.separator))
    }
}

@Composable
private fun PickerSelectAll(tracks: List<DeviceSong>, selected: Set<Long>, existing: Set<Long>, onClick: () -> Unit) {
    val ids = tracks.map(DeviceSong::id).filterNot(existing::contains)
    val checked = ids.isNotEmpty() && ids.all(selected::contains)
    val tint = if (checked) GlasmioTheme.colors.accent else GlasmioTheme.colors.content
    Box(Modifier.size(40.dp).clickable(enabled = ids.isNotEmpty(), onClick = onClick), contentAlignment = Alignment.Center) {
        if (checked || ids.isEmpty()) StarsButtonGlyph(StarsButtonIcon.Done, stringResource(R.string.welcome_done), 15.dp, tint.copy(alpha = if (ids.isEmpty()) .4f else 1f))
        else Icon(painterResource(R.drawable.icon_playlist_circle_plus), stringResource(R.string.menu_add), Modifier.size(17.dp), tint = tint)
    }
}

@Composable
private fun PickerAlbumHeader(album: HubGroup, tracks: List<DeviceSong>, selected: Set<Long>, existing: Set<Long>, onArtist: () -> Unit, onAddAll: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        SongThumbnail(album.cover.albumId, Modifier.size(86.dp), corner = 6.dp)
        Column(Modifier.weight(1f).padding(start = 13.dp, end = 5.dp)) {
            Text(album.title, color = GlasmioTheme.colors.content, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(album.subtitle, Modifier.clickable(onClick = onArtist), fontSize = 13.sp, color = GlasmioTheme.colors.accent, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(androidx.compose.ui.res.pluralStringResource(R.plurals.hub_song_count, tracks.size, tracks.size), fontSize = 11.sp, color = GlasmioTheme.colors.secondaryContent)
        }
        PickerSelectAll(tracks, selected, existing, onAddAll)
    }
    Spacer(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(.65.dp).background(GlasmioTheme.colors.separator))
}

@Composable
private fun PickerAlbumTrackRow(song: DeviceSong, number: Int, selected: Boolean, existing: Boolean, toggle: (Long) -> Unit) {
    val ink = GlasmioTheme.colors.content
    val tint = if (existing) GlasmioTheme.colors.secondaryContent.copy(alpha = .5f) else if (selected) GlasmioTheme.colors.accent else ink
    Column(Modifier.padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 45.dp).clickable(enabled = !existing) { toggle(song.id) }
            .semantics { this.selected = selected || existing }, verticalAlignment = Alignment.CenterVertically) {
            Text(((song.albumTrack % 1000).takeIf { it > 0 } ?: number).toString(), Modifier.width(22.dp), fontSize = 13.sp, color = GlasmioTheme.colors.secondaryContent)
            Text(song.title, Modifier.weight(1f).padding(start = 8.dp), fontSize = 14.sp, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                if (selected || existing) StarsButtonGlyph(StarsButtonIcon.Done, stringResource(R.string.welcome_done), 15.dp, tint)
                else Icon(painterResource(R.drawable.icon_playlist_circle_plus), stringResource(R.string.menu_add), Modifier.size(17.dp), tint = tint)
            }
        }
        Spacer(Modifier.fillMaxWidth().padding(start = 30.dp).height(.65.dp).background(GlasmioTheme.colors.separator))
    }
}

@Composable
private fun PickerPlaylistCover(name: String, tracks: List<DeviceSong>, size: Dp) {
    val context = LocalContext.current.applicationContext
    val favorite = name == stringResource(R.string.favorite_songs_playlist)
    val preferences = remember(context) { context.getSharedPreferences("stars_player_song_library", android.content.Context.MODE_PRIVATE) }
    val source = preferences.getString("playlist_discovery_source:" + encodeLocalPlaylists(listOf(name)), null)
    val entry = remember(name, favorite, tracks, source) {
        LocalPlaylistEntry(name, null, systemFavorite = favorite,
            artworkTemplate = playlistCoverTemplate(localPlaylistRoute(name), name, tracks.map(DeviceSong::genre), source))
    }
    val origin = rememberPlaylistEntryOrigin(entry, 5.dp)
    PlaylistEntryArtwork(entry,
        coverFor = { preferences.getString("cover:" + encodeLocalPlaylists(listOf(it)), null)?.let(android.net.Uri::parse) },
        albumIdsFor = { tracks.map(DeviceSong::albumId).distinct().take(4) },
        origin = origin, modifier = Modifier.size(size), size = size)
}

@Composable
private fun PickerPlaylistSourceRow(name: String, tracks: List<DeviceSong>, onOpen: () -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 47.dp).clickable(onClick = onOpen).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            PickerPlaylistCover(name, tracks, 40.dp)
            Text(name, Modifier.weight(1f).padding(start = 12.dp), fontSize = 15.sp, color = GlasmioTheme.colors.content, maxLines = 1, overflow = TextOverflow.Ellipsis)
            SfIcon("chevron.right", null, size = 11.dp, tint = GlasmioTheme.colors.secondaryContent)
        }
        Spacer(Modifier.fillMaxWidth().padding(start = 52.dp).height(.65.dp).background(GlasmioTheme.colors.separator))
    }
}

@Composable
private fun PickerPlaylistHeader(name: String, tracks: List<DeviceSong>, selected: Set<Long>, existing: Set<Long>, onAddAll: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        PickerPlaylistCover(name, tracks, 86.dp)
        Column(Modifier.weight(1f).padding(start = 13.dp)) {
            Text(name, fontSize = 14.sp, color = GlasmioTheme.colors.content, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(androidx.compose.ui.res.pluralStringResource(R.plurals.hub_song_count, tracks.size, tracks.size), fontSize = 11.sp, color = GlasmioTheme.colors.secondaryContent)
        }
        PickerSelectAll(tracks, selected, existing, onAddAll)
    }
}
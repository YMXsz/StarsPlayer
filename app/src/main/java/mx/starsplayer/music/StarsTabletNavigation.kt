package mx.starsplayer.music

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.zIndex
import androidx.compose.ui.semantics.Role
import io.github.neoruaa.glasmio.core.IosTypography
import androidx.compose.ui.MotionDurationScale
import kotlinx.coroutines.currentCoroutineContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.core.GlassColors
import io.github.neoruaa.glasmio.core.GlassAppearance
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.core.LocalGlassAppearance
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.glass.render.ProvideFixedGlassMaterial
import io.github.neoruaa.glasmio.glass.render.backdrops.LayerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCanvasBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCombinedBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberSidebarBackgroundExtensionBackdrop
import io.github.neoruaa.glasmio.glass.rememberRasterizedBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.layerBackdrop
import io.github.neoruaa.glasmio.glass.trackBackdropPosition
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.icons.SfIcon
import kotlin.math.roundToInt
import io.github.neoruaa.glasmio.ui.GlasmioSidebar
import io.github.neoruaa.glasmio.ui.GlasmioSidebarRow
import io.github.neoruaa.glasmio.ui.GlasmioSidebarSectionHeader
import io.github.neoruaa.glasmio.ui.GlasmioSidebarToolbar
import io.github.neoruaa.glasmio.ui.GlasmioSidebarToggleIcon
import io.github.neoruaa.glasmio.ui.GlasmioSidebarMorphSurface
import io.github.neoruaa.glasmio.ui.GlasmioTabSidebarMotion
import io.github.neoruaa.glasmio.ui.GlasmioTabSidebarContentPreview
import io.github.neoruaa.glasmio.ui.GlasmioTabBarPresentation
import io.github.neoruaa.glasmio.ui.LocalGlasmioTabBarPresentation
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioButtonSize
import io.github.neoruaa.glasmio.ui.GlasmioTabBar
import io.github.neoruaa.glasmio.ui.GlasmioTabBarDefaults
import io.github.neoruaa.glasmio.ui.GlasmioTabLabelTransition
import io.github.neoruaa.glasmio.ui.GlasmioToolbarDefaults
import io.github.neoruaa.glasmio.ui.GlasmioTabItem
import mx.starsplayer.music.ui.theme.StarsGlass
import mx.starsplayer.music.ui.theme.StarsPlayerTheme
import mx.starsplayer.music.ui.theme.ChromeControlGroup

internal data class TabletSidebarShortcut(val route: String, val label: String, val favorite: Boolean = false, val playlistEntry: LocalPlaylistEntry? = null)
 
/** Root playlists and folders retain hierarchy; the system Favorites shortcut is shown even when empty. */
internal fun tabletSidebarPlaylistEntries(entries: List<LocalPlaylistEntry>): List<LocalPlaylistEntry> =
    entries.filter { it.systemFavorite || it.parent == null }

/** Keep mobile categories independent; migrate only the tablet's own navigation preferences. */
internal fun tabletSidebarDefaultOrder(categories: List<LibraryCategory>): List<LibraryCategory> =
    (listOf(LibraryCategory.RecentlyAdded) + categories.filter { it.available } +
        LibraryCategory.entries.filter { it.available }).distinct()

internal fun tabletSidebarDefaultVisible(categories: List<LibraryCategory>): Set<String> =
    (categories.filter { it.available }.map { it.route } + LibraryCategory.RecentlyAdded.route).toSet()

internal fun tabletSidebarStoredOrder(stored: String?, categories: List<LibraryCategory>): List<LibraryCategory> {
    val previous = stored.orEmpty().split('|').mapNotNull(LibraryCategory.byRoute::get).filter { it.available }
    val migrated = if (LibraryCategory.RecentlyAdded in previous) previous else listOf(LibraryCategory.RecentlyAdded) + previous
    return (migrated + tabletSidebarDefaultOrder(categories)).distinct()
}

internal fun tabletSidebarStoredVisible(stored: Set<String>?, categories: List<LibraryCategory>, knowsRecent: Boolean): Set<String> =
    if (stored == null) tabletSidebarDefaultVisible(categories)
    else if (knowsRecent) stored.toSet() else stored + LibraryCategory.RecentlyAdded.route

/** One optical surface with a stable right edge and reversing bounds,
 * rather than crossfading two independently measured buttons. */
@Composable
private fun SidebarRestoreControl(
    editing: Boolean, enabled: Boolean, closeLabel: String,
    onRestore: () -> Unit, onClose: () -> Unit,
) {
    val restoreLabel = stringResource(R.string.tablet_sidebar_restore)
    val style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight(510))
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val labelWidth = with(density) { textMeasurer.measure(AnnotatedString(restoreLabel), style = style, maxLines = 1).size.width.toDp() }
    val wide = maxOf(60.dp, labelWidth + 24.dp)
    val progress = animateFloatAsState(if (editing) 1f else 0f,
        tween(180, easing = FastOutSlowInEasing), label = "Sidebar restore shape")
    val width = 44.dp + (wide - 44.dp) * progress.value
    StarsGlassIconButton(onClick = { if (editing) onRestore() else onClose() },
        enabled = enabled, size = 44.dp, modifier = Modifier.width(width).height(44.dp)
            .semantics { contentDescription = if (editing) restoreLabel else closeLabel }) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Box(Modifier.clearAndSetSemantics { }.graphicsLayer {
                alpha = (1f - progress.value * 2f).coerceIn(0f, 1f)
                scaleX = .9f + alpha * .1f; scaleY = scaleX
            }) { GlasmioSidebarToggleIcon(tint = GlasmioTheme.colors.content) }
            Box(Modifier.wrapContentSize(Alignment.Center, unbounded = true).clearAndSetSemantics { }
                .graphicsLayer { alpha = (progress.value * 2f - 1f).coerceIn(0f, 1f) }) {
                Text(restoreLabel, color = GlasmioTheme.colors.content, style = style, maxLines = 1, softWrap = false)
            }
        }
    }
}

/** Animate only the trailing clearance in measurement. The scroll surface and
 * its contents retain their existing positions and composition throughout. */
private fun Modifier.sidebarFooterClearance(base: Dp, extra: Dp, reveal: () -> Float) =
    layout { measurable, constraints ->
        val pixels = (base + extra * reveal().coerceIn(0f, 1f)).roundToPx()
            .coerceIn(constraints.minHeight, constraints.maxHeight)
        val child = measurable.measure(constraints.copy(minHeight = pixels, maxHeight = pixels))
        layout(child.width, child.height) { child.place(0, 0) }
    }

internal typealias TabletSidebarMotion = GlasmioTabSidebarMotion

internal fun tabletOverlayScrimAlpha(progress: Float): Float = .20f * progress.coerceIn(0f, 1f)

/** The mini capsule is above the portrait drawer scrim, not covered by it.
 * Sample the real page with precisely that backdrop dimming applied underneath it;
 * leave the mini's own refraction, highlights and accent active. */
@Composable
internal fun rememberTabletMiniBackdrop(source: Backdrop, overlay: Boolean, motion: TabletSidebarMotion): Backdrop {
    if (!overlay) return source
    val draw: DrawScope.() -> Unit = remember(motion) {
        { drawRect(Color.Black, alpha = tabletOverlayScrimAlpha(motion.contentInsetProgress)) }
    }
    val scrim = rememberCanvasBackdrop(draw)
    return rememberCombinedBackdrop(source, scrim)
}

private data class TabletTabDrag(val route: String, val label: String, val position: Offset, val fromTab: Boolean)

/** The pinned routes are independent from the sidebar visibility/order. A
 * cancelled drag or invalid drop must not change durable state. */
internal fun tabletPinnedRoutesAfterDrop(
    saved: List<String>, route: String, fromTab: Boolean, insideTab: Boolean,
    beforeRoute: String?, validRoutes: Set<String>,
): List<String> {
    if (route !in validRoutes) return saved
    if (!insideTab) return if (fromTab) saved.filterNot { it == route } else saved
    val without = saved.filterNot { it == route }.toMutableList()
    val index = beforeRoute?.takeUnless { it == route }?.let(without::indexOf) ?: -1
    without.add(if (index < 0) without.size else index, route)
    return without
}

/** Only tablet pages remeasure against the remaining lane when a docked drawer opens. */
@Composable
internal fun TabletPageViewport(
    tablet: Boolean, start: () -> Dp, endpointInset: Dp, moving: Boolean, fullDockInset: Dp = endpointInset,
    content: @Composable BoxScope.() -> Unit,
) {
    if (!tablet) Box(Modifier.fillMaxSize(), content = content)
    else BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
        // Keep a single actual page at window origin, exactly like the adaptive
        // scaffold. Only foreground padding is consumed, never the optical viewport.
        // Use the actual full viewport throughout; consumers use live foreground
        // space and stable grid column identities, not a discrete endpoint lane.
        val full = StarsViewport(maxWidth, maxHeight)
        Box(Modifier.fillMaxSize()) {
            val scope = this
            CompositionLocalProvider(
                LocalTabletViewportStart provides start,
                LocalTabletMeasuredStart provides 0.dp,
                LocalTabletFullViewport provides full,
            ) {
                StarsMeasuredViewport(full.width, full.height, allowPlacementAnimations = !moving) { content(scope) }
            }
        }
    }
}

/** Reference shows an outline with a single leading vertical pane separator, no hamburger lines. */
@Composable
private fun StarsTabletSidebarGlyph(ink: Color = GlasmioTheme.colors.content) {
    Canvas(Modifier.size(23.dp, 20.dp)) {
        val stroke = 1.65.dp.toPx()
        val inset = stroke / 2
        val w = size.width - stroke
        val h = size.height - stroke
        drawRoundRect(ink, Offset(inset, inset), Size(w, h), CornerRadius(2.5.dp.toPx()), style = Stroke(stroke))
        val split = inset + w * .33f
        drawLine(ink, Offset(split, inset), Offset(split, inset + h), stroke, cap = StrokeCap.Round)
    }
}

/** The original adaptive Glasmio tablet Tab bar and sidebar use the same app palette and actions. */
internal fun starsTabLabelTransition() = GlasmioTabLabelTransition(StarsGlass.actionMorphMillis,
    StarsGlass.actionTransitionBlur, StarsToolbarMotion::move, StarsToolbarMotion::blur)

@Composable
internal fun StarsTabletNavigation(
    selected: String, route: String, top: Dp, bottom: Dp,
    sidebarOpen: Boolean, sidebarWidth: Dp, docked: Boolean, contentInset: () -> Dp,
    motion: TabletSidebarMotion,
    pageChromeDarkness: (() -> Float)? = null,
    enabled: Boolean, visible: Boolean, categories: List<LibraryCategory>, backdrop: Backdrop,
    sampleKey: Any, settled: Boolean, onSidebar: (Boolean) -> Unit,
    onTab: (String) -> Unit, onCategory: (LibraryCategory) -> Unit,
    profileName: String = "", onProfile: (() -> Unit)? = null,
    extraSidebarItems: List<TabletSidebarShortcut> = emptyList(), onShortcut: (String) -> Unit = {},
    pinnedItems: List<PinnedLibraryItem> = emptyList(), onPinnedOpen: (PinnedLibraryItem) -> Unit = {},
    onPinnedRemove: (PinnedLibraryItem) -> Unit = {}, onPinnedMove: (String, Int) -> Unit = { _, _ -> },
    pinnedPlaylistCoverFor: (String) -> android.net.Uri? = { null },
    pinnedPlaylistAlbumIdsFor: (String) -> List<Long> = { emptyList() },
    sidebarPageBackdrop: LayerBackdrop? = null,
    libraryCollectionTitle: String? = null,
) {
    val home = stringResource(R.string.tab_home)
    val browse = stringResource(R.string.tab_browse)
    val library = stringResource(R.string.tab_library)
    val search = stringResource(R.string.tab_search)
    val labelTransition = remember { starsTabLabelTransition() }
    val showSidebar = stringResource(R.string.tablet_sidebar_open)
    val hideSidebar = stringResource(R.string.tablet_sidebar_close)

    BackHandler(enabled = sidebarOpen && enabled) { onSidebar(false) }
    val context = LocalContext.current
    // Sidebar visibility/order is intentionally separate from the library's
    // own section editor, and saved after real sidebar edits only.
    val preferences = remember(context) { context.getSharedPreferences("stars_tablet_sidebar", android.content.Context.MODE_PRIVATE) }
    val availableCategories = remember { LibraryCategory.entries.filter { it.available } }
    fun defaultOrder(): List<LibraryCategory> = tabletSidebarDefaultOrder(categories)
    fun defaultVisible(): Set<String> = tabletSidebarDefaultVisible(categories)
    var sidebarOrder by remember(preferences) {
        mutableStateOf(tabletSidebarStoredOrder(preferences.getString("order", null), categories))
    }
    var sidebarVisible by remember(preferences) {
        mutableStateOf(tabletSidebarStoredVisible(preferences.getStringSet("visible", null),
            categories, preferences.getBoolean("recent_added_known", false)))
    }
    var editing by remember { mutableStateOf(false) }
    var pinsExpanded by remember(preferences) { mutableStateOf(preferences.getBoolean("pins_expanded", true)) }
    fun setPinsExpanded(expanded: Boolean) { pinsExpanded = expanded; preferences.edit().putBoolean("pins_expanded", expanded).apply() }
    var libraryExpanded by remember(preferences) { mutableStateOf(preferences.getBoolean("library_expanded", true)) }
    var playlistsExpanded by remember(preferences) { mutableStateOf(preferences.getBoolean("playlists_expanded", true)) }
    fun setLibraryExpanded(expanded: Boolean) {
        libraryExpanded = expanded
        preferences.edit().putBoolean("library_expanded", expanded).apply()
    }
    fun setPlaylistsExpanded(expanded: Boolean) {
        playlistsExpanded = expanded
        preferences.edit().putBoolean("playlists_expanded", expanded).apply()
    }
    var customTopTabRoutes by remember(preferences) {
        mutableStateOf(preferences.getString("top_tabs", null)?.split('|')?.filter { it.isNotBlank() }?.distinct().orEmpty())
    }
    val allPlaylistsTitle = stringResource(R.string.tablet_sidebar_all_playlists)
    val customDestinations = availableCategories.map { TabletSidebarShortcut(it.route,
        if (it == LibraryCategory.Playlists) allPlaylistsTitle else stringResource(it.title)) } +
        extraSidebarItems.filter { it.route !in LibraryCategory.byRoute }
    val destinationByRoute = customDestinations.associateBy { it.route }
    val topPinnedItems = customTopTabRoutes.mapNotNull(destinationByRoute::get)
    val selectedKey = route.takeIf { selected == "library" && topPinnedItems.any { item -> item.route == it } } ?: selected
    val libraryLabel = libraryTabLabel(library, libraryCollectionTitle, selectedKey, sidebarOpen && editing)
    val coreItems = remember(home, browse, libraryLabel) {
        listOf(GlasmioTabItem("home", home, SfSymbol.StarsTabHome),
            GlasmioTabItem("browse", browse, SfSymbol.StarsTabBrowse),
            GlasmioTabItem("library", libraryLabel, SfSymbol.StarsTabLibrary))
    }
    val items = coreItems + topPinnedItems.map { GlasmioTabItem(it.route, it.label, SfSymbol.StarsTabLibrary) }
    fun openTab(key: String) {
        if (key in listOf("home", "browse", "library", "search")) onTab(key)
        else LibraryCategory.byRoute[key]?.let(onCategory) ?: onShortcut(key)
    }
    var tabDrag by remember { mutableStateOf<TabletTabDrag?>(null) }
    var editTabBounds by remember { mutableStateOf<Rect?>(null) }
    val editItemBounds = remember { mutableStateMapOf<String, Rect>() }
    fun persistCustomTopTabs(next: List<String>) {
        if (next == customTopTabRoutes) return
        customTopTabRoutes = next
        preferences.edit().putString("top_tabs", next.joinToString("|")).apply()
    }
    fun addPinned(route: String): Boolean {
        if (route !in destinationByRoute || route in customTopTabRoutes) return false
        persistCustomTopTabs(customTopTabRoutes + route)
        return true
    }
    fun finishDrag(cancelled: Boolean) {
        val drag = tabDrag ?: return
        tabDrag = null
        if (cancelled || !editing) return
        val insideTab = editTabBounds?.contains(drag.position) == true
        val before = topPinnedItems.firstOrNull {
            it.route != drag.route && (editItemBounds[it.route]?.center?.x ?: Float.NEGATIVE_INFINITY) > drag.position.x
        }?.route
        persistCustomTopTabs(tabletPinnedRoutesAfterDrop(customTopTabRoutes, drag.route, drag.fromTab, insideTab, before, destinationByRoute.keys))
    }
    LaunchedEffect(categories) {
        if (!editing && !preferences.contains("visible")) {
            sidebarOrder = defaultOrder()
            sidebarVisible = defaultVisible()
        }
    }
    LaunchedEffect(sidebarOpen, enabled, visible) { if (!sidebarOpen || !enabled || !visible) { editing = false; tabDrag = null } }
    fun saveSidebar() {
        preferences.edit().putString("order", sidebarOrder.joinToString("|") { it.route })
            .putStringSet("visible", sidebarVisible).putBoolean("recent_added_known", true).apply()
    }
    LaunchedEffect(preferences) {
        // Upgrade an existing customized sidebar once; preserve its order and
        // visibility except for the newly available default Recently Added.
        if (preferences.contains("visible") && !preferences.getBoolean("recent_added_known", false)) saveSidebar()
    }
    fun restoreSidebarNavigationDefaults() {
        sidebarOrder = defaultOrder()
        sidebarVisible = defaultVisible()
        // This is exclusively the tablet's optional navigation shortcut setting.
        // It does not access libraryPreferences, LibraryPinOrderKey, or any
        // actual pinned songs, albums, artists, playlists, or library data.
        customTopTabRoutes = emptyList()
        preferences.edit().remove("top_tabs").apply()
        setLibraryExpanded(true)
        setPlaylistsExpanded(true)
        setPinsExpanded(true)
        tabDrag = null
        saveSidebar()
    }
    fun toggleCategory(category: LibraryCategory) {
        sidebarVisible = if (category.route in sidebarVisible) sidebarVisible - category.route else sidebarVisible + category.route
        saveSidebar()
    }
    fun moveCategory(category: LibraryCategory, delta: Int): Boolean {
        if (category == LibraryCategory.Playlists) return false
        val movable = sidebarOrder.filterNot { it == LibraryCategory.Playlists }.toMutableList()
        val old = movable.indexOf(category)
        val next = old + delta
        if (old < 0 || next !in movable.indices) return false
        movable.add(next, movable.removeAt(old))
        val iterator = movable.iterator()
        sidebarOrder = sidebarOrder.map { if (it == LibraryCategory.Playlists) it else iterator.next() }
        saveSidebar()
        return true
    }
    // As in Glasmio's adaptive scaffold, flatten the page-owned capture once.
    // The material palette of the sidebar is independent, but its optical input
    // is the actual page and the adjacent pixels, not a synthetic solid ground.
    val pageSource = sidebarPageBackdrop ?: backdrop
    val pageCapture = if (pageSource is LayerBackdrop) rememberRasterizedBackdrop(pageSource) else pageSource
    // Resolve the material and all foreground ink from the live page palette, including the system status icons.
    // The user wants the sidebar to remain a light optical material. Its actual
    // sampled page remains live; the original tab palette is the separate morph endpoint.
    val sidebarDarkTheme = false
    // The core product owns navigation state; Glasmio owns the shared spring
    // presentation. This frame loop is independent of measured endpoint changes.
    LaunchedEffect(motion.running) {
        if (!motion.running) return@LaunchedEffect
        val scale = currentCoroutineContext()[MotionDurationScale]?.scaleFactor ?: 1f
        var previous = 0L
        while (motion.running) withFrameNanos { now ->
            val dt = if (previous == 0L) 0f else (now - previous) / 1e9f / scale.coerceAtLeast(.01f)
            previous = now
            motion.advance(dt, scale == 0f)
        }
    }
    val moving = motion.running
    val atTabs = !moving && !motion.expanded
    val atSidebar = !moving && motion.expanded
    val tabsInteractive = enabled && visible && !sidebarOpen && atTabs
    val sidebarInteractive = enabled && visible && sidebarOpen && atSidebar
    val latestTabsInteractive by rememberUpdatedState(tabsInteractive)
    val currentEditing by rememberUpdatedState(editing && sidebarOpen && atSidebar)
    val editingAlpha = animateFloatAsState(if (editing && sidebarOpen && atSidebar) 1f else 0f,
        tween(180, easing = FastOutSlowInEasing), label = "Sidebar edit tabs")
    val editChromeVisible by rememberUpdatedState(sidebarOpen && atSidebar && (editing || editingAlpha.value > .001f))
    var rootOrigin by remember { mutableStateOf(Offset.Zero) }
    var tabWindowBounds by remember { mutableStateOf<Rect?>(null) }
    var tabPreview by remember { mutableStateOf<Pair<GraphicsLayer, IntSize>?>(null) }
    var sidebarPreview by remember { mutableStateOf<Pair<GraphicsLayer, IntSize>?>(null) }
    var tabColors by remember { mutableStateOf<GlassColors?>(null) }
    var tabAppearance by remember { mutableStateOf<GlassAppearance?>(null) }
    val tabPresentation = remember(motion) { object : GlasmioTabBarPresentation {
        override val backgroundVisible: () -> Boolean = { (!motion.running && !motion.expanded) || editChromeVisible }
        override val contentAlpha: () -> Float = { if (!motion.running && !motion.expanded) 1f else if (editChromeVisible) editingAlpha.value else 0f }
        override val interactive: Boolean get() = latestTabsInteractive
        override val capturesPreview: Boolean get() = motion.running
        override val drawsContentInPlace: Boolean get() = !capturesPreview
        override fun onSurfaceBounds(windowBounds: Rect) {
            if (windowBounds.width > 0f && windowBounds.height > 0f) {
                if (editChromeVisible) { if (editTabBounds != windowBounds) editTabBounds = windowBounds }
                else if (tabWindowBounds != windowBounds) tabWindowBounds = windowBounds
            }
        }
        override fun onItemBounds(key: Any?, windowBounds: Rect) {
            if (currentEditing && key is String && editItemBounds[key] != windowBounds) editItemBounds[key] = windowBounds
        }
        override fun onPreviewLayer(layer: GraphicsLayer, size: IntSize) {
            if (size.width > 0 && size.height > 0 && tabPreview != (layer to size)) tabPreview = layer to size
        }
        override fun onMaterialEndpoint(colors: GlassColors, appearance: GlassAppearance) {
            if (tabColors != colors) tabColors = colors
            if (tabAppearance != appearance) tabAppearance = appearance
        }
    } }
    ChromeControlGroup(backdrop = backdrop, sharedDarkness = pageChromeDarkness, adaptive = pageChromeDarkness == null,
        sampleKey = sampleKey, settled = settled,
        sampleRegion = { Modifier.align(Alignment.TopCenter).padding(top = top + 8.dp)
            .width(340.dp).height(GlasmioTabBarDefaults.Height) }) {
        BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { rootOrigin = it.positionInWindow() }
            .graphicsLayer { alpha = if (visible) 1f else 0f }) {
            val density = LocalDensity.current
            // The closed tab endpoint is measured in the full viewport even
            // while the content lane is shifted due to the docked sidebar.
            val direction = LocalLayoutDirection.current
            val insets = WindowInsets.safeDrawing
            val safe = with(density) { TabletHorizontalSafeArea(maxWidth,
                insets.getLeft(density, direction).toDp(), insets.getRight(density, direction).toDp()) }
            val maximum = (safe.width - 200.dp).coerceAtLeast(280.dp).coerceAtMost(safe.width)
            val editWidth = safe.widthAfterSidebar(sidebarWidth)
            val editMaximum = (editWidth - 32.dp).coerceAtLeast(180.dp).coerceAtMost(editWidth)
            val preferred = GlasmioTabBarDefaults.preferredWidth(items, showsSidebar = true).coerceAtMost(maximum)
            val fallback = with(density) {
                Rect((maxWidth - preferred).toPx() / 2f + safe.centerOffset.toPx(), (top + 8.dp).toPx(),
                    (maxWidth + preferred).toPx() / 2f + safe.centerOffset.toPx(), (top + 8.dp + GlasmioTabBarDefaults.Height).toPx())
            }
            val sidebarFrame = with(density) { Rect(0f, 0f, sidebarWidth.toPx(), maxHeight.toPx()) }
            val tabsFrame = tabWindowBounds?.let { Rect(it.left - rootOrigin.x, it.top - rootOrigin.y,
                it.right - rootOrigin.x, it.bottom - rootOrigin.y) } ?: fallback
            LaunchedEffect(sidebarOpen, tabsFrame, sidebarFrame, density.density) {
                if (tabsFrame.width > 0f && tabsFrame.height > 0f && sidebarFrame.width > 0f && sidebarFrame.height > 0f) {
                    motion.updateGeometry(tabsFrame, sidebarFrame, density.density)
                    motion.retarget(sidebarOpen)
                }
            }
            val contentRegion = {
                Rect(rootOrigin.x + with(density) { (if (docked) contentInset() else 0.dp).toPx() }, rootOrigin.y,
                    rootOrigin.x + with(density) { maxWidth.toPx() }, rootOrigin.y + with(density) { maxHeight.toPx() })
            }
            val sidebarBackdrop = rememberSidebarBackgroundExtensionBackdrop(pageCapture,
                contentBoundsInWindow = contentRegion, consumerBoundsInWindow = { sidebarFrame.translate(rootOrigin) })
            val morphSidebarBackdrop = rememberSidebarBackgroundExtensionBackdrop(pageCapture,
                contentBoundsInWindow = contentRegion, consumerBoundsInWindow = { motion.bounds.translate(rootOrigin) })
            if (!docked && (sidebarOpen || !atTabs)) Box(Modifier.matchParentSize().graphicsLayer { alpha = tabletOverlayScrimAlpha(motion.contentInsetProgress) }
                .background(Color.Black)
                .clickable(interactionSource = null, indication = null) { if (enabled && sidebarOpen) onSidebar(false) })
            CompositionLocalProvider(LocalGlasmioTabBarPresentation provides tabPresentation) {
                GlasmioTabBar(items, selectedKey,
                    onSelected = { if (tabsInteractive) openTab(it) }, onReselect = { if (tabsInteractive) openTab(it) },
                    onSearchClick = { if (tabsInteractive) onTab("search") }, searchKey = "search",
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = top + 8.dp)
                        .absoluteOffset(x = if (editChromeVisible) safe.centerOffsetAfterSidebar(sidebarWidth) else safe.centerOffset)
                        .widthIn(max = if (editChromeVisible) editMaximum else maximum), searchLabel = search,
                    onSidebarToggle = { if (tabsInteractive) onSidebar(true) },
                    sidebarToggleLabel = showSidebar, backdrop = backdrop,
                    sidebarGlyph = { StarsTabletSidebarGlyph() }, labelTransition = labelTransition,
                )
            }
            // Both endpoint compositions are resident; only the sidebar's actual
            // destination is placed while opening, open, or closing. Avoid mounting
            // its scroll tree, footer and glass controls on the first spring frame.
            if (sidebarOpen || !atTabs) {
                Box(Modifier.align(Alignment.TopStart).width(sidebarWidth).fillMaxHeight()) {
                    // Follow the page foreground and continuous material through the system status area.
                    StarsPlayerTheme(darkTheme = sidebarDarkTheme) {
                    // Explicit environment boundary: parent adaptive tab colors must
                    // never silently restore their original light environment.
                    ProvideFixedGlassMaterial(GlasmioTheme.colors) {
                    ChromeControlGroup(backdrop = sidebarBackdrop, sharedDarkness = null, adaptive = false,
                        sampleKey = "tablet-sidebar-theme", settled = true, sampleRegion = { Modifier }) {
                    GlasmioSidebar(Modifier.matchParentSize(), backdrop = sidebarBackdrop,
                        backgroundAlpha = { if (atSidebar) 1f else 0f },
                        contentAlpha = { if (atSidebar || moving) 1f else 0f },
                        pressResetKey = moving to sidebarOpen,
                        onContentPreview = if (moving) ({ layer, size ->
                            if (size.width > 0 && size.height > 0 && sidebarPreview != (layer to size)) sidebarPreview = layer to size
                        }) else null,
                        drawContentInPlace = !moving,
                        footerHeight = if (onProfile != null) bottom + 68.5.dp else 0.dp,
                        footerReveal = { 1f - editingAlpha.value },
                        footer = if (onProfile != null) ({
                            Column(Modifier.fillMaxSize()) {
                                Row(Modifier.fillMaxWidth().height(56.dp)
                                    .then(if (!editing) Modifier.clickable(enabled = sidebarInteractive, interactionSource = null, indication = null,
                                        role = Role.Button) { onProfile() } else Modifier.clearAndSetSemantics { })
                                    .padding(horizontal = 22.dp), verticalAlignment = Alignment.CenterVertically) {
                                    SettingsAccountAvatar(profileName, size = 32.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Text(profileName.ifBlank { stringResource(R.string.home_user) },
                                        modifier = Modifier.weight(1f), maxLines = 1,
                                        fontSize = 16.sp,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                        color = GlasmioTheme.colors.content)
                                }
                                Spacer(Modifier.height(bottom + 12.dp))
                            }
                        }) else null) {
                        Column(Modifier.fillMaxSize().padding(top = top + 8.dp)) {
                            GlasmioSidebarToolbar(modifier = Modifier.padding(horizontal = 12.dp), height = GlasmioTabBarDefaults.Height, verticalPadding = 0.dp, leading = {
                                Crossfade(editing, animationSpec = tween(180), label = "Sidebar edit control") { active ->
                                    if (active) {
                                        StarsGlassIconButton(onClick = { if (editing) { saveSidebar(); tabDrag = null; editing = false } },
                                            enabled = sidebarInteractive && editing, size = 44.dp, tint = GlasmioTheme.colors.accent) {
                                            StarsButtonGlyph(StarsButtonIcon.Done, stringResource(R.string.welcome_done), 19.dp, Color.White)
                                        }
                                    } else {
                                        GlasmioButton(onClick = {
                                            if (!editing) { setLibraryExpanded(true); setPlaylistsExpanded(true); setPinsExpanded(true); editing = true }
                                        }, enabled = sidebarInteractive && !editing, size = GlasmioButtonSize.Medium, style = StarsGlass.controlStyle,
                                            modifier = Modifier.height(44.dp).widthIn(min = 60.dp)) { Text(stringResource(R.string.playlist_edit)) }
                                    }
                                }
                            }, trailing = {
                                SidebarRestoreControl(editing, sidebarInteractive, hideSidebar,
                                    onRestore = { restoreSidebarNavigationDefaults() },
                                    onClose = { onSidebar(false) })
                            })
                            Spacer(Modifier.height((GlasmioToolbarDefaults.Height - GlasmioTabBarDefaults.Height).coerceAtLeast(0.dp)))
                            Column(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 12.dp).statusBarContentFade().verticalScroll(rememberScrollState())) {
                                AnimatedVisibility(editing, enter = fadeIn(tween(140)) + expandVertically(tween(180)),
                                    exit = fadeOut(tween(120)) + shrinkVertically(tween(180))) {
                                    Text(stringResource(R.string.tablet_sidebar_edit_hint), style = IosTypography.footnote,
                                        color = GlasmioTheme.colors.secondaryContent,
                                        modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 8.dp), maxLines = 2)
                                }
                                val entries = listOf(Triple("search", search, R.drawable.tab_search),
                                    Triple("home", home, R.drawable.tab_home),
                                    Triple("browse", browse, R.drawable.tab_browse),
                                    Triple("library", library, R.drawable.tab_library))
                                entries.forEach { (key, label, icon) ->
                                    GlasmioSidebarRow(label, selected = selected == key && route == key,
                                        onClick = { if (sidebarInteractive) { onTab(key); if (!docked) onSidebar(false) } },
                                        leading = { Icon(painterResource(icon), null, Modifier.size(20.dp), GlasmioTheme.colors.accent) })
                                }
                                val libraryCategories = sidebarOrder.filter { it != LibraryCategory.Playlists }
                                AnimatedVisibility(libraryCategories.any { editing || it.route in sidebarVisible } || pinnedItems.isNotEmpty(),
                                    enter = fadeIn(tween(140)) + expandVertically(tween(180)), exit = fadeOut(tween(120)) + shrinkVertically(tween(180))) {
                                    Column {
                                    SidebarGroupHeading(library, libraryExpanded, enabled = sidebarInteractive) { setLibraryExpanded(it) }
                                    AnimatedVisibility(libraryExpanded,
                                        enter = fadeIn(tween(140)) + expandVertically(tween(180)), exit = fadeOut(tween(120)) + shrinkVertically(tween(180))) {
                                    Column {
                                    AnimatedVisibility(pinnedItems.isNotEmpty(), enter = expandVertically(tween(180)) + fadeIn(tween(140)),
                                        exit = shrinkVertically(tween(180)) + fadeOut(tween(120))) {
                                        Column {
                                            SidebarGroupHeading(stringResource(R.string.tablet_sidebar_pins), pinsExpanded, enabled = sidebarInteractive, pinned = true) { setPinsExpanded(it) }
                                            AnimatedVisibility(pinsExpanded, enter = expandVertically(tween(180)) + fadeIn(tween(140)),
                                                exit = shrinkVertically(tween(180)) + fadeOut(tween(120))) {
                                                Column {
                                                    pinnedItems.forEachIndexed { index, pin -> key(pin.key) {
                                                        val reorder: (Int) -> Boolean = { delta ->
                                                            val current = pinnedItems.indexOfFirst { it.key == pin.key }
                                                            val target = current + delta
                                                            if (sidebarInteractive && current >= 0 && target in pinnedItems.indices) {
                                                                onPinnedMove(pin.key, target); true
                                                            } else false
                                                        }
                                                        SidebarPinnedRow(pin, index, editing, selected = selected == "library" && route == pin.key,
                                                            onOpen = { if (sidebarInteractive && !editing) { onPinnedOpen(pin); if (!docked) onSidebar(false) } },
                                                            onRemove = { if (sidebarInteractive && editing) onPinnedRemove(pin) },
                                                            onMove = reorder, coverFor = pinnedPlaylistCoverFor, albumIdsFor = pinnedPlaylistAlbumIdsFor)
                                                    } }
                                                }
                                            }
                                        }
                                    }
                                    for (category in libraryCategories) key(category.route) {
                                        AnimatedVisibility(editing || category.route in sidebarVisible,
                                            enter = fadeIn(tween(140)) + expandVertically(tween(180)), exit = fadeOut(tween(120)) + shrinkVertically(tween(180))) {
                                        SidebarCategoryRow(category, selected == "library" && route == category.route,
                                            editing, category.route in sidebarVisible, index = libraryCategories.indexOf(category),
                                            onClick = { if (sidebarInteractive) {
                                                if (editing) toggleCategory(category) else { onCategory(category); if (!docked) onSidebar(false) }
                                            } }, onMove = { delta -> if (sidebarInteractive) moveCategory(category, delta) else false },
                                            modifier = if (editing) TabletShortcutDragModifier(
                                                category.route, stringResource(category.title), false,
                                                onStart = { tabDrag = it }, onMove = { d -> tabDrag = tabDrag?.let { it.copy(position = it.position + d) } },
                                                onFinish = ::finishDrag, onAccessibility = { addPinned(category.route) },
                                            ) else Modifier)
                                        }
                                    }
                                    }
                                    }
                                    }
                                }
                                AnimatedVisibility(editing || LibraryCategory.Playlists.route in sidebarVisible,
                                    enter = fadeIn(tween(140)) + expandVertically(tween(180)), exit = fadeOut(tween(120)) + shrinkVertically(tween(180))) {
                                    Column {
                                    val category = LibraryCategory.Playlists
                                    SidebarGroupHeading(stringResource(R.string.library_playlists), playlistsExpanded, enabled = sidebarInteractive) { setPlaylistsExpanded(it) }
                                    AnimatedVisibility(playlistsExpanded,
                                        enter = fadeIn(tween(140)) + expandVertically(tween(180)), exit = fadeOut(tween(120)) + shrinkVertically(tween(180))) {
                                    Column {
                                    SidebarCategoryRow(category, selected == "library" && route == category.route,
                                        editing, category.route in sidebarVisible,
                                        onClick = { if (sidebarInteractive) {
                                            if (editing) toggleCategory(category) else { onCategory(category); if (!docked) onSidebar(false) }
                                        } }, modifier = if (editing) TabletShortcutDragModifier(
                                            category.route, allPlaylistsTitle, false,
                                            onStart = { tabDrag = it }, onMove = { d -> tabDrag = tabDrag?.let { it.copy(position = it.position + d) } },
                                            onFinish = ::finishDrag, onAccessibility = { addPinned(category.route) },
                                        ) else Modifier)
                                    for (shortcut in extraSidebarItems) key(shortcut.route) {
                                        GlasmioSidebarRow(shortcut.label, selected = editing || (route == shortcut.route && selected == "library"),
                                            modifier = if (editing) TabletShortcutDragModifier(
                                                shortcut.route, shortcut.label, false,
                                                onStart = { tabDrag = it }, onMove = { d -> tabDrag = tabDrag?.let { it.copy(position = it.position + d) } },
                                                onFinish = ::finishDrag, onAccessibility = { addPinned(shortcut.route) },
                                            ).padding(vertical = 2.dp) else Modifier,
                                            onClick = { if (sidebarInteractive && !editing) { onShortcut(shortcut.route); if (!docked) onSidebar(false) } },
                                            leading = {
                                                val entry = shortcut.playlistEntry
                                                if (entry != null) {
                                                    val origin = rememberPlaylistEntryOrigin(entry, 5.dp)
                                                    PlaylistEntryArtwork(entry, pinnedPlaylistCoverFor, pinnedPlaylistAlbumIdsFor,
                                                        origin, Modifier.size(26.dp), 26.dp)
                                                } else if (shortcut.favorite) {
                                                    FavoritePlaylistCover(Modifier.size(26.dp), tile = true)
                                                } else LibraryCategoryGlyph(LibraryCategory.Playlists, 22.dp, GlasmioTheme.colors.accent)
                                            }, contentIndent = 10.dp)
                                    }
                                    }
                                    }
                                    }
                                }
                                // Last content can scroll above the floating account strip.
                                Spacer(Modifier.sidebarFooterClearance(bottom + 12.dp, if (onProfile != null) 64.5.dp else 0.dp) { 1f - editingAlpha.value })
                            }

                        }
                    }
                    }
                    }
                    }
                }
            }
            if (moving) {
                val sourceColors = tabColors ?: LocalGlassColors.current
                val sourceAppearance = tabAppearance ?: LocalGlassAppearance.current
                StarsPlayerTheme(darkTheme = sidebarDarkTheme) {
                    ProvideFixedGlassMaterial(GlasmioTheme.colors) {
                        GlasmioSidebarMorphSurface(backdrop = sidebarPageBackdrop ?: pageCapture, bounds = { motion.bounds },
                            cornerRadius = { motion.cornerRadius }, sidebarMaterialProgress = { motion.materialProgress },
                            sidebarBackdrop = morphSidebarBackdrop,
                            tabsColors = sourceColors,
                            tabsAppearance = sourceAppearance.copy(adaptiveColorScheme = false))
                    }
                }
                GlasmioTabSidebarContentPreview({ tabPreview?.first }, { tabPreview?.second ?: IntSize.Zero },
                    { motion.bounds }, { motion.cornerRadius }, { motion.tabsPreviewProgress })
                GlasmioTabSidebarContentPreview({ sidebarPreview?.first }, { sidebarPreview?.second ?: IntSize.Zero },
                    { motion.bounds }, { motion.cornerRadius }, { motion.sidebarPreviewProgress })
            }
            if (currentEditing && sidebarInteractive) {
                // The real measured custom label bounds own edit drag gestures;
                // the core Home/Browse/Library/Search entries are never removable.
                for (item in topPinnedItems) {
                    val rect = editItemBounds[item.route] ?: continue
                    if (rect.width <= 0 || rect.height <= 0) continue
                    val offset = rect.topLeft - rootOrigin
                    Box(Modifier.offset { IntOffset(offset.x.roundToInt(), offset.y.roundToInt()) }
                        .size(with(density) { rect.width.toDp() }, with(density) { rect.height.toDp() })
                        .then(TabletShortcutDragModifier(item.route, item.label, true,
                            onStart = { tabDrag = it }, onMove = { d -> tabDrag = tabDrag?.let { it.copy(position = it.position + d) } },
                            onFinish = ::finishDrag, onAccessibility = { persistCustomTopTabs(customTopTabRoutes.filterNot { it == item.route }); true }
                        )))
                }
                val drag = tabDrag
                if (drag != null) {
                    val local = drag.position - rootOrigin
                    val over = editTabBounds?.contains(drag.position) == true
                    Box(Modifier.offset {
                        IntOffset((local.x - with(density) { 58.dp.toPx() }).roundToInt(),
                            (local.y - with(density) { 24.dp.toPx() }).roundToInt())
                    }.widthIn(min = 116.dp, max = 190.dp).height(44.dp)
                        .background(starsPageBackground(), RoundedCornerShape(22.dp))
                        .padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                        Text(drag.label, maxLines = 1,
                            color = if (over) GlasmioTheme.colors.accent else GlasmioTheme.colors.content)
                    }
                }
            }
        }
    }
}

/** Long-press a sidebar item to lift it; drag a custom top label directly.
 * A cancelled drag never reaches the route persistence callback as a drop. */
@Composable
private fun TabletShortcutDragModifier(
    route: String, label: String, fromTab: Boolean,
    onStart: (TabletTabDrag) -> Unit, onMove: (Offset) -> Unit, onFinish: (Boolean) -> Unit,
    onAccessibility: () -> Boolean,
): Modifier {
    var origin by remember(route, fromTab) { mutableStateOf(Offset.Zero) }
    val start by rememberUpdatedState(onStart)
    val move by rememberUpdatedState(onMove)
    val finish by rememberUpdatedState(onFinish)
    val accessibility by rememberUpdatedState(onAccessibility)
    val description = stringResource(if (fromTab) R.string.tablet_remove_top_tab else R.string.tablet_add_top_tab)
    return Modifier.onGloballyPositioned { origin = it.positionInWindow() }
        .semantics {
            contentDescription = label
            customActions = listOf(CustomAccessibilityAction(description) { accessibility() })
        }.pointerInput(route, fromTab) {
            val begin: (Offset) -> Unit = { start(TabletTabDrag(route, label, origin + it, fromTab)) }
            if (fromTab) detectDragGestures(onDragStart = begin, onDragEnd = { finish(false) },
                onDragCancel = { finish(true) }) { change, amount -> change.consume(); move(amount) }
            else detectDragGesturesAfterLongPress(onDragStart = begin, onDragEnd = { finish(false) },
                onDragCancel = { finish(true) }) { change, amount -> change.consume(); move(amount) }
        }
}

/** The downward disclosure is exactly the existing forward asset rotated
 * 90 degrees. The group opens/closes independently; the arrow does not animate. */
@Composable
private fun SidebarGroupHeading(title: String, expanded: Boolean, enabled: Boolean, pinned: Boolean = false, onExpandedChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 54.dp)
        .clickable(enabled = enabled, interactionSource = null, indication = null, role = Role.Button) {
            onExpandedChange(!expanded)
        }.padding(start = 12.dp, end = 16.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        if (pinned) Icon(painterResource(R.drawable.icon_menu_pin_outline), null,
            Modifier.size(20.dp).padding(end = 3.dp), tint = GlasmioTheme.colors.accent)
        Text(title, style = IosTypography.subheadline, color = if (pinned) GlasmioTheme.colors.content else GlasmioTheme.colors.secondaryContent,
            modifier = Modifier.weight(1f), maxLines = 1)
        Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) {
            EntryChevron(Modifier.graphicsLayer { rotationZ = if (expanded) 90f else 0f }, tint = GlasmioTheme.colors.secondaryContent)
        }
    }
}

private data class SidebarReorderModifiers(val row: Modifier, val handle: Modifier)

@Composable
private fun sidebarReorderModifiers(
    key: String, index: Int, editing: Boolean, onMove: ((Int) -> Boolean)?,
): SidebarReorderModifiers {
    val currentMove by rememberUpdatedState(onMove)
    var dragging by remember(key) { mutableStateOf(false) }
    var dragShift by remember(key) { mutableFloatStateOf(0f) }
    val position by animateFloatAsState(index.toFloat(),
        if (dragging || !editing) snap() else spring(dampingRatio = .86f, stiffness = 440f), label = "Sidebar reorder slot")
    val shift by animateFloatAsState(dragShift,
        if (dragging) snap() else spring(dampingRatio = .84f, stiffness = 420f), label = "Sidebar drag release")
    val up = stringResource(R.string.library_entry_move_up)
    val down = stringResource(R.string.library_entry_move_down)
    val row = Modifier.zIndex(if (dragging) 2f else 0f).graphicsLayer {
        // Stable keyed rows are placed at the new index by Column; compensate
        // from their previous slots so neighboring rows make room smoothly.
        translationY = (position - index) * (if (editing) 48.dp else 44.dp).toPx() + shift
    }
    val handle = Modifier.size(32.dp, 36.dp).padding(5.dp).semantics {
        customActions = listOf(CustomAccessibilityAction(up) { currentMove?.invoke(-1) == true },
            CustomAccessibilityAction(down) { currentMove?.invoke(1) == true })
    }.pointerInput(key) {
        val rowHeight = 48.dp.toPx()
        detectDragGestures(onDragStart = { dragging = true; dragShift = 0f },
            onDragEnd = { dragging = false; dragShift = 0f }, onDragCancel = { dragging = false; dragShift = 0f }) { change, amount ->
            change.consume()
            dragShift += amount.y
            if (dragShift >= rowHeight * .65f) {
                if (currentMove?.invoke(1) == true) dragShift -= rowHeight
                else dragShift = dragShift.coerceAtMost(rowHeight * .65f)
            } else if (dragShift <= -rowHeight * .65f) {
                if (currentMove?.invoke(-1) == true) dragShift += rowHeight
                else dragShift = dragShift.coerceAtLeast(-rowHeight * .65f)
            }
        }
    }
    return SidebarReorderModifiers(row, handle)
}

@Composable
private fun SidebarPinnedRow(
    pin: PinnedLibraryItem, index: Int, editing: Boolean, selected: Boolean,
    onOpen: () -> Unit, onRemove: () -> Unit, onMove: (Int) -> Boolean,
    coverFor: (String) -> android.net.Uri?, albumIdsFor: (String) -> List<Long>,
) {
    val accent = GlasmioTheme.colors.accent
    val reorder = sidebarReorderModifiers(pin.key, index, editing, onMove)
    val removeLabel = when (pin) {
        is PinnedLibraryItem.Song -> R.string.song_unpin
        is PinnedLibraryItem.Group -> if (pin.artist) R.string.artist_unpin else R.string.album_unpin
        is PinnedLibraryItem.Playlist -> R.string.playlist_unpin
    }
    GlasmioSidebarRow(pin.title, selected = editing || selected, modifier = reorder.row.padding(vertical = if (editing) 2.dp else 0.dp), onClick = if (editing) null else onOpen,
        leading = {
            when (pin) {
                is PinnedLibraryItem.Song -> SongThumbnail(pin.song.albumId, Modifier.size(28.dp), corner = 5.dp, gridSong = pin.song)
                is PinnedLibraryItem.Group -> if (pin.artist) ArtistListCover(pin.group.route, Modifier.size(28.dp))
                    else SongThumbnail(pin.group.cover.albumId, Modifier.size(28.dp), corner = 5.dp, gridSong = pin.group.cover)
                is PinnedLibraryItem.Playlist -> {
                    val origin = rememberPlaylistEntryOrigin(pin.entry, 5.dp)
                    PlaylistEntryArtwork(pin.entry, coverFor, albumIdsFor, origin, Modifier.size(28.dp), 28.dp)
                }
            }
        },
        leadingControl = {
            AnimatedVisibility(editing, enter = fadeIn(tween(140)) + expandHorizontally(tween(180)),
                exit = fadeOut(tween(120)) + shrinkHorizontally(tween(180))) {
                Box(Modifier.size(28.dp, 36.dp).clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onRemove),
                    contentAlignment = Alignment.Center) {
                    Box(Modifier.size(20.dp).background(GlasmioTheme.colors.destructive, CircleShape), contentAlignment = Alignment.Center) { SfIcon("minus", stringResource(removeLabel), size = 12.dp, tint = Color.White) }
                }
            }
        },
        trailing = {
            AnimatedVisibility(editing, enter = fadeIn(tween(140)) + expandHorizontally(tween(180)),
                exit = fadeOut(tween(120)) + shrinkHorizontally(tween(180))) {
                Icon(painterResource(R.drawable.icon_ref_reorder), stringResource(R.string.library_entry_reorder), reorder.handle, tint = GlasmioTheme.colors.secondaryContent.copy(alpha = .65f))
            }
        })
}

/** The sidebar edits the actual available library destinations, using the same
 * existing check and reorder artwork as the library editor. */
@Composable
private fun SidebarCategoryRow(
    category: LibraryCategory, selected: Boolean, editing: Boolean, shown: Boolean, index: Int = 0,
    onClick: () -> Unit, onMove: ((Int) -> Boolean)? = null, modifier: Modifier = Modifier,
) {
    val accent = GlasmioTheme.colors.accent
    val reorder = sidebarReorderModifiers(category.route, index, editing, onMove)
    val title = stringResource(if (category == LibraryCategory.Playlists) R.string.tablet_sidebar_all_playlists else category.title)
    GlasmioSidebarRow(title, selected = if (editing) shown else selected, onClick = onClick,
        modifier = modifier.then(reorder.row).padding(vertical = if (editing) 2.dp else 0.dp),
        leading = {
            if (category == LibraryCategory.Playlists) SfIcon("square.grid.3x3", null, size = 22.dp, tint = accent)
            else LibraryCategoryGlyph(category, 22.dp, accent)
        },
        leadingControl = {
            AnimatedVisibility(editing, enter = fadeIn(tween(140)) + expandHorizontally(tween(180)),
                exit = fadeOut(tween(120)) + shrinkHorizontally(tween(180))) {
                Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) {
                    if (shown) Box(Modifier.size(17.5.dp).background(if (GlasmioTheme.colors.isDark) Color.Black else Color.White, CircleShape))
                    Icon(painterResource(if (shown) R.drawable.icon_ref_entry_checked else R.drawable.icon_ref_entry_unchecked),
                        null, Modifier.size(20.dp), if (shown) GlasmioTheme.colors.content else GlasmioTheme.colors.secondaryContent)
                }
            }
        },
        trailing = {
            AnimatedVisibility(editing && onMove != null, enter = fadeIn(tween(140)) + expandHorizontally(tween(180)),
                exit = fadeOut(tween(120)) + shrinkHorizontally(tween(180))) {
                Icon(painterResource(R.drawable.icon_ref_reorder), stringResource(R.string.library_entry_reorder), reorder.handle, tint = GlasmioTheme.colors.secondaryContent.copy(alpha = .65f))
            }
        },
    )
}

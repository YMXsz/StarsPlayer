@file:Suppress("INVISIBLE_REFERENCE", "INVISIBLE_MEMBER")

package mx.starsplayer.music

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import io.github.neoruaa.glasmio.ui.GlasmioMixedText as Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.ui.GlasmioSwitch
import io.github.neoruaa.glasmio.ui.GlasmioSlider
import io.github.neoruaa.glasmio.ui.IosAlertMotion
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop
import mx.starsplayer.music.ui.theme.StarsForegroundGlassWindow
import kotlin.math.roundToInt
import io.github.neoruaa.glasmio.glass.render.backdrops.layerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop
import io.github.neoruaa.glasmio.glass.trackBackdropPosition
import io.github.neoruaa.glasmio.icons.SfIcon
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import mx.starsplayer.music.ui.theme.StarsGlass

private val SettingsHeaderHeight = 76.dp
private val SettingsRowGap = 17.dp
private val SettingsSheetEase = CubicBezierEasing(.22f, .78f, .22f, 1f)
private enum class SettingsSubpage { Root, Transition, DynamicArtwork, FullScreenArtwork, ArtworkFolders, About }

private enum class SettingsTabletCategory(val titleRes: Int) {
    Library(R.string.tab_library),
    Audio(R.string.settings_audio),
    Display(R.string.settings_display),
    About(R.string.settings_about),
}

internal fun settingsTabletRailWidth(width: Dp): Dp = (width * .20f).coerceIn(156.dp, 360.dp)

/** Form-sheet geometry measured inside the actual safe window, not a scaled
 * phone sheet. The fractions/caps are our responsive two-column content sizes. */
internal data class SettingsTabletPanelBounds(val left: Dp, val top: Dp, val width: Dp, val height: Dp) {
    val right get() = left + width
    val bottom get() = top + height
}

internal fun settingsTabletFloatingPanel(
    width: Dp, height: Dp, safeLeft: Dp, safeTop: Dp, safeRight: Dp, safeBottom: Dp,
): SettingsTabletPanelBounds {
    val availableWidth = (width - safeLeft - safeRight).coerceAtLeast(1.dp)
    val availableHeight = (height - safeTop - safeBottom).coerceAtLeast(1.dp)
    val panelWidth = minOf((availableWidth - 48.dp).coerceAtLeast(1.dp),
        (availableWidth * .84f).coerceIn(560.dp, 1040.dp))
    val panelHeight = minOf((availableHeight - 48.dp).coerceAtLeast(1.dp),
        (availableHeight * .82f).coerceIn(520.dp, 760.dp))
    return SettingsTabletPanelBounds(
        safeLeft + (availableWidth - panelWidth) / 2,
        safeTop + (availableHeight - panelHeight) / 2,
        panelWidth, panelHeight,
    )
}

internal data class ArtworkFolderEntry(val id: String, val name: String)


internal fun settingsContentBehindTitle(scrollPx: Int, rowGapPx: Int): Boolean =
    scrollPx > rowGapPx

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun UserSettingsSheet(
    name: String,
    songOptions: LibrarySongOptions,
    syncEnabled: Boolean,
    transitionSettings: SongTransitionSettings,
    fullScreenArtworkMode: FullScreenArtworkMode,
    onFullScreenArtworkMode: (FullScreenArtworkMode) -> Unit,
    dynamicArtworkEnabled: Boolean,
    onDynamicArtworkEnabled: (Boolean) -> Unit,
    artworkFolders: List<ArtworkFolderEntry>,
    onAddArtworkFolder: () -> Unit,
    onRemoveArtworkFolder: (String) -> Unit,
    onTransitionSettings: (SongTransitionSettings) -> Unit,
    onSongOptions: (LibrarySongOptions) -> Unit,
    onEnableSync: () -> Unit,
    onDisableSync: () -> Unit,
    onDeleteLibrary: () -> Unit,
    onDismiss: () -> Unit,
    onCloseStart: () -> Unit,
    onSaveName: (String) -> Unit,
) {
    var confirmLibraryDelete by rememberSaveable { mutableStateOf(false) }
    var pendingArtworkFolderId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingArtworkFolderName by rememberSaveable { mutableStateOf("") }
    val pendingArtworkFolder = artworkFolders.firstOrNull { it.id == pendingArtworkFolderId }
    val backdrop = rememberLayerBackdrop()
    var editing by rememberSaveable { mutableStateOf(false) }
    var subpage by rememberSaveable { mutableStateOf(SettingsSubpage.Root) }
    var tabletCategory by rememberSaveable { mutableStateOf(SettingsTabletCategory.Library) }
    LaunchedEffect(subpage) {
        when (subpage) {
            SettingsSubpage.Transition -> tabletCategory = SettingsTabletCategory.Audio
            SettingsSubpage.DynamicArtwork, SettingsSubpage.FullScreenArtwork,
            SettingsSubpage.ArtworkFolders -> tabletCategory = SettingsTabletCategory.Display
            SettingsSubpage.About -> tabletCategory = SettingsTabletCategory.About
            SettingsSubpage.Root -> Unit
        }
    }
    var closing by remember { mutableStateOf(false) }
    val currentDismiss by rememberUpdatedState(onDismiss)
    val scope = rememberCoroutineScope()
    val visibility = remember { Animatable(0f) }
    val tabletModalScale = remember { Animatable(IosAlertMotion.InitialScale) }
    val tabletModalDimming = remember { Animatable(0f) }
    var pull by remember { mutableFloatStateOf(0f) }
    var bodyLift by remember { mutableFloatStateOf(0f) }
    var recovery by remember { mutableStateOf<Job?>(null) }
    val landscape = isPhoneLandscapeLayout()
    val tabletSettings = isTabletContentLayout()
    val headerHeight = if (landscape) 48.dp else SettingsHeaderHeight
    val libraryItemGap = if (landscape) 12.dp else 21.dp
    val title = stringResource(when (subpage) {
        SettingsSubpage.Root -> R.string.user_settings_title
        SettingsSubpage.Transition -> R.string.song_transition_title
        SettingsSubpage.DynamicArtwork -> R.string.dynamic_artwork_title
        SettingsSubpage.FullScreenArtwork -> R.string.full_screen_artwork_title
        SettingsSubpage.ArtworkFolders -> R.string.cover_folder_title
        SettingsSubpage.About -> R.string.settings_about
    })
    val ink = GlasmioTheme.colors.content
    val muted = GlasmioTheme.colors.secondaryContent
    val dark = GlasmioTheme.colors.isDark
    val ground = if (dark) Color(0xFF1C1C1E) else Color(0xFFEEEDF5)
    val rowGround = if (dark) Color(0xFF2C2C2E) else Color(0xFFFEFEFE)
    val density = LocalDensity.current

    fun close() {
        if (closing) return
        closing = true
        onCloseStart()
        recovery?.cancel()
        scope.launch {
            if (tabletSettings) IosAlertMotion.animate(false, tabletModalScale, visibility, tabletModalDimming)
            else visibility.animateTo(0f, PlayerSheetCloseSpring)
            currentDismiss()
        }
    }
    fun rebound() {
        if (closing || (pull == 0f && bodyLift == 0f)) return
        recovery?.cancel()
        recovery = scope.launch {
            // Same return spring and clamped resting edge as the expanded player.
            if (pull > 0f) launch {
                Animatable(pull).animateTo(0f, PlayerSheetReturnSpring) {
                    pull = value.coerceAtLeast(0f)
                }
            }
            if (bodyLift < 0f) launch {
                Animatable(bodyLift).animateTo(0f, spring(dampingRatio = .86f, stiffness = Spring.StiffnessMedium)) {
                    bodyLift = value.coerceAtMost(0f)
                }
            }
        }
    }

    Dialog(
        onDismissRequest = {
            if (pendingArtworkFolder != null) pendingArtworkFolderId = null
            else if (subpage != SettingsSubpage.Root) subpage = SettingsSubpage.Root
            else close()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = false),
    ) {
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        StarsForegroundGlassWindow(dialogWindow)
        DisposableEffect(dialogWindow, dark) {
            dialogWindow?.apply {
                setWindowAnimations(0)
                setDimAmount(0f)
                WindowCompat.getInsetsController(this, decorView).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            onDispose { }
        }
        LaunchedEffect(tabletSettings) {
            if (closing) return@LaunchedEffect
            if (!tabletSettings) visibility.animateTo(1f, tween(330, easing = SettingsSheetEase))
            else if (visibility.value >= .99f) {
                // Resizing an already presented sheet changes its layout, not its entry animation.
                tabletModalScale.snapTo(1f)
                tabletModalDimming.snapTo(1f)
                visibility.snapTo(1f)
            } else IosAlertMotion.animate(true, tabletModalScale, visibility, tabletModalDimming)
        }
        val rootScroll = rememberScrollState()
        val librarySettingsScroll = rememberScrollState()
        val audioSettingsScroll = rememberScrollState()
        val displaySettingsScroll = rememberScrollState()
        val transitionScroll = rememberScrollState()
        val artworkScroll = rememberScrollState()
        val dynamicArtworkScroll = rememberScrollState()
        val artworkFolderScroll = rememberScrollState()
        val aboutScroll = rememberScrollState()
        LaunchedEffect(artworkFolders.isEmpty()) {
            if (artworkFolders.isEmpty()) artworkFolderScroll.scrollTo(0)
        }
        fun scrollFor(page: SettingsSubpage) = when (page) {
            SettingsSubpage.Root -> if (!tabletSettings) rootScroll else when (tabletCategory) {
                SettingsTabletCategory.Library -> librarySettingsScroll
                SettingsTabletCategory.Audio -> audioSettingsScroll
                SettingsTabletCategory.Display -> displaySettingsScroll
                SettingsTabletCategory.About -> aboutScroll
            }
            SettingsSubpage.Transition -> transitionScroll
            SettingsSubpage.DynamicArtwork -> dynamicArtworkScroll
            SettingsSubpage.FullScreenArtwork -> artworkScroll
            SettingsSubpage.ArtworkFolders -> artworkFolderScroll
            SettingsSubpage.About -> aboutScroll
        }
        val scroll = scrollFor(subpage)
        val rowGapPx = with(density) { SettingsRowGap.roundToPx() }
        val liftLimitPx = with(density) { 20.dp.toPx() }
        val underHeader by remember(scroll, rowGapPx) {
            derivedStateOf { settingsContentBehindTitle(scroll.value, rowGapPx) }
        }
        val mask = rememberTopMaskPresence(underHeader)
        val showMask by remember(mask) { derivedStateOf { mask.value > .005f } }
        val latestRebound by rememberUpdatedState<() -> Unit>(::rebound)
        val nested = remember(scroll, liftLimitPx) {
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    if (source != NestedScrollSource.UserInput || closing) return Offset.Zero
                    recovery?.cancel()
                    val dy = available.y
                    val consumed = when {

                        bodyLift < 0f && dy > 0f -> minOf(dy, -bodyLift / .24f).also {
                            bodyLift = (bodyLift + it * .24f).coerceAtMost(0f)
                        }
                        else -> 0f
                    }
                    return Offset(0f, consumed)
                }

                override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                    if (source != NestedScrollSource.UserInput || closing) return Offset.Zero
                    val dy = available.y
                    return when {

                        dy < 0f && !scroll.canScrollForward -> {
                            bodyLift = (bodyLift + dy * .24f).coerceAtLeast(-liftLimitPx)
                            Offset(0f, dy)
                        }
                        else -> Offset.Zero
                    }
                }

                override suspend fun onPreFling(available: Velocity): Velocity {
                    if (bodyLift == 0f) return Velocity.Zero
                    latestRebound()
                    return Velocity(0f, available.y)
                }
            }
        }

        val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 9.dp
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val travelPx = with(density) { (maxHeight - topInset).coerceAtLeast(1.dp).toPx() }
            val direction = LocalLayoutDirection.current
            val safeInsets = WindowInsets.safeDrawing
            val safeLeft = with(density) { safeInsets.getLeft(this, direction).toDp() }
            val safeTop = with(density) { safeInsets.getTop(this).toDp() }
            val safeRight = with(density) { safeInsets.getRight(this, direction).toDp() }
            val safeBottom = with(density) { safeInsets.getBottom(this).toDp() }
            val tabletPanel = settingsTabletFloatingPanel(maxWidth, maxHeight, safeLeft, safeTop, safeRight, safeBottom)
            val tabletRailWidth = settingsTabletRailWidth(tabletPanel.width)
            val panelShape = RoundedCornerShape(34.dp)

            val canDrag = rememberUpdatedState(!tabletSettings && !closing && !editing && subpage == SettingsSubpage.Root && !confirmLibraryDelete && visibility.value >= .99f)
            val latestRelease by rememberUpdatedState<(Float?) -> Unit> { velocity ->
                if (!closing) {
                    when (playbackSheetPullRelease(pull, travelPx, velocity, with(density) { 1000.dp.toPx() })) {
                        SheetPullRelease.Return -> rebound()
                        SheetPullRelease.Close, SheetPullRelease.Fling -> close()
                    }
                }
            }
            val sheet = remember(scroll) {
                PlayerSheetDrag(
                    onStart = { recovery?.cancel() },
                    onDelta = { dy -> pull = (pull + dy).coerceAtLeast(0f) },
                    onFinish = { velocity -> latestRelease(velocity) },
                )
            }
            val gestures = remember(scroll) { QueueGestureState() }
            Box(Modifier.matchParentSize().starsModalBackdrop {
                if (tabletSettings) tabletModalDimming.value
                else modalBackdropProgress(visibility.value, pull / travelPx)
            })
            if (tabletSettings) {
                // No full-screen clickable beneath a Glasmio switch: its sibling
                // pointer sharing would let inside touches accidentally dismiss the form.
                // The four real outside rectangles never occupy the panel itself.
                val outsideEnabled = !closing && !editing && !confirmLibraryDelete &&
                    pendingArtworkFolder == null && visibility.value >= .99f
                Box(Modifier.align(Alignment.TopCenter).fillMaxWidth()
                    .height(tabletPanel.top.coerceAtLeast(0.dp)).settingsOutsideTap(outsideEnabled, ::close))
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .height((maxHeight - tabletPanel.bottom).coerceAtLeast(0.dp)).settingsOutsideTap(outsideEnabled, ::close))
                Box(Modifier.align(AbsoluteAlignment.TopLeft).absoluteOffset(y = tabletPanel.top)
                    .size(tabletPanel.left.coerceAtLeast(0.dp), tabletPanel.height).settingsOutsideTap(outsideEnabled, ::close))
                Box(Modifier.align(AbsoluteAlignment.TopRight).absoluteOffset(y = tabletPanel.top)
                    .size((maxWidth - tabletPanel.right).coerceAtLeast(0.dp), tabletPanel.height).settingsOutsideTap(outsideEnabled, ::close))
            } else {
                // The phone sheet owns its original top outside area and drag behavior.
                Box(Modifier.fillMaxWidth().height(topInset)
                    .clickable(indication = null, interactionSource = null, onClick = ::close))
            }
            val panelModifier = if (tabletSettings) {
                Modifier.align(AbsoluteAlignment.TopLeft).absoluteOffset(tabletPanel.left, tabletPanel.top)
                    .size(tabletPanel.width, tabletPanel.height)
                    .graphicsLayer {
                        alpha = visibility.value.coerceIn(0f, 1f)
                        // Reuse the project's centered modal timing and cap its start
                        // scale to the safe space that this larger form actually has.
                        val scaleRoom = minOf(
                            (maxWidth - safeLeft - safeRight).value / tabletPanel.width.value,
                            (maxHeight - safeTop - safeBottom).value / tabletPanel.height.value,
                            IosAlertMotion.InitialScale,
                        ).coerceAtLeast(1f)
                        val progress = ((tabletModalScale.value - 1f) / (IosAlertMotion.InitialScale - 1f)).coerceIn(0f, 1f)
                        scaleX = 1f + (scaleRoom - 1f) * progress
                        scaleY = scaleX
                    }
                    .shadow(24.dp, panelShape, clip = false)
                    .clip(panelShape).background(ground)
                    .semantics { paneTitle = title }
            } else {
                Modifier.fillMaxSize().padding(top = topInset)
                    .graphicsLayer { translationY = travelPx * (1f - visibility.value) + pull }
                    .clip(RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp))
                    .background(ground)
                    .semantics { paneTitle = title }
                    .queueGestures(scroll, sheet, gestures, canDrag,
                        canScrollBackward = { scroll.canScrollBackward },
                        isScrolling = { scroll.isScrollInProgress })
            }
            Box(panelModifier) {
                Box(Modifier.matchParentSize().layerBackdrop(backdrop, reuseContent = true)
                    .trackBackdropPosition(backdrop).background(ground)) {
                    val settingsBody: @Composable () -> Unit = {
                        AnimatedContent(
                            targetState = subpage,
                            modifier = Modifier.fillMaxSize(),
                            transitionSpec = {
                                if (targetState != SettingsSubpage.Root) slideInHorizontally(tween(PairedPageMotionMillis,easing=SettingsSheetEase)) { it } togetherWith
                                    slideOutHorizontally(tween(PairedPageMotionMillis,easing=SettingsSheetEase)) { -it/3 }
                                else slideInHorizontally(tween(PairedPageMotionMillis,easing=SettingsSheetEase)) { -it/3 } togetherWith
                                    slideOutHorizontally(tween(PairedPageMotionMillis,easing=SettingsSheetEase)) { it }
                            },
                            label = "settings-subpage",
                        ) { page ->
                        if (page == SettingsSubpage.ArtworkFolders && artworkFolders.isEmpty()) {
                            Box(
                                Modifier.fillMaxSize().background(ground)
                                    .padding(top = headerHeight + SettingsRowGap)
                                    .then(if (tabletSettings) Modifier else Modifier.navigationBarsPadding()).padding(bottom = 20.dp, start = 34.dp, end = 34.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(stringResource(R.string.artwork_folder_empty), color = muted,
                                    fontSize = 15.sp, lineHeight = 22.sp, textAlign = TextAlign.Center)
                            }
                        } else Column(
                            Modifier.fillMaxSize().background(ground)
                                .then(if (landscape) Modifier.nestedScroll(nested) else Modifier)
                                .statusBarContentFade().verticalScroll(scrollFor(page), enabled = !closing && page == subpage)
                                .padding(top = headerHeight + SettingsRowGap)
                                .then(if (tabletSettings) Modifier else Modifier.navigationBarsPadding()).padding(bottom = 20.dp)
                                .graphicsLayer { translationY = if (landscape) bodyLift else 0f },
                        ) {
                            if (page == SettingsSubpage.About ||
                                (page == SettingsSubpage.Root && tabletSettings && tabletCategory == SettingsTabletCategory.About)) {
                                AboutSettingsContent(!closing, ink, muted, rowGround)
                            } else if (page == SettingsSubpage.Transition) {
                                SongTransitionSettingsContent(transitionSettings, onTransitionSettings,
                                    !closing, ink, muted, rowGround, backdrop, landscape)
                            } else if (page == SettingsSubpage.DynamicArtwork) {
                                DynamicArtworkSettingsContent(dynamicArtworkEnabled, onDynamicArtworkEnabled,
                                    !closing, ink, muted, rowGround)
                            } else if (page == SettingsSubpage.ArtworkFolders) {
                                ArtworkFolderSettingsContent(artworkFolders, !closing && pendingArtworkFolder == null,
                                    ink, muted, rowGround) {
                                    pendingArtworkFolderName = it.name
                                    pendingArtworkFolderId = it.id
                                }
                            } else if (page == SettingsSubpage.FullScreenArtwork) {
                                FullScreenArtworkSettingsContent(fullScreenArtworkMode, onFullScreenArtworkMode,
                                    !closing, ink, muted, rowGround)
                            } else {
                            if (!tabletSettings) {
                            Row(
                                Modifier.settingsCard(rowGround)
                                    .starsButtonAction(enabled = !closing, onClick = { editing = true })
                                    .heightIn(min = if (landscape) 54.dp else 76.dp).padding(horizontal = 18.dp, vertical = if (landscape) 7.dp else 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                SettingsAccountAvatar(name)
                                Spacer(Modifier.width(8.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(name.ifBlank { stringResource(R.string.home_user) }, color = ink, fontSize = 16.sp,
                                        lineHeight = 21.sp, fontWeight = FontWeight.SemiBold)

                                }
                                Spacer(Modifier.width(8.dp))
                                SfIcon("chevron.right", null, size = 14.dp, tint = muted.copy(alpha = .7f))
                            }
                            Spacer(Modifier.height(if (landscape) 14.dp else 26.dp))
                            }
                            if (!tabletSettings || tabletCategory == SettingsTabletCategory.Library) {
                            if (!tabletSettings) {
                                Text(
                                    stringResource(R.string.tab_library),
                                    Modifier.padding(horizontal = 34.dp).semantics { heading() },
                                    color = muted, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                                )
                                Spacer(Modifier.height(7.dp))
                            }
                            LibrarySettingsToggle(
                                R.string.library_settings_link_playlists, R.string.library_settings_link_playlists_summary,
                                songOptions.linkPlaylists, !closing, ink, muted, rowGround, backdrop,
                            ) { onSongOptions(songOptions.copy(linkPlaylists = it)) }
                            Spacer(Modifier.height(libraryItemGap))
                            LibrarySettingsToggle(
                                R.string.library_settings_link_favorites, R.string.library_settings_link_favorites_summary,
                                songOptions.linkFavorites, !closing, ink, muted, rowGround, backdrop,
                            ) { onSongOptions(songOptions.copy(linkFavorites = it)) }
                            Spacer(Modifier.height(libraryItemGap))
                            LibrarySettingsToggle(
                                R.string.library_settings_sync, R.string.library_settings_sync_summary,
                                syncEnabled, !closing && !confirmLibraryDelete,
                                ink, muted, rowGround, backdrop,
                            ) { checked ->
                                if (checked) onEnableSync()
                                else if (syncEnabled) onDisableSync()
                            }
                            Spacer(Modifier.height(libraryItemGap))
                            LibrarySettingsItem(
                                title = stringResource(R.string.library_settings_delete),
                                summaryRes = R.string.library_settings_delete_summary,
                                ink = if (dark) Color(0xFFFF6961) else Color(0xFFD71920),
                                muted = muted,
                                rowGround = rowGround,
                                action = Modifier.starsButtonAction(
                                    enabled = !closing && !confirmLibraryDelete, feedback = false,
                                ) {
                                    rebound()
                                    confirmLibraryDelete = true
                                },
                            )
                            if (!tabletSettings) Spacer(Modifier.height(if (landscape) 14.dp else 26.dp))
                            }
                            if (!tabletSettings || tabletCategory == SettingsTabletCategory.Audio) {
                            if (!tabletSettings) {
                                SettingsGroupTitle(R.string.settings_audio, muted)
                                Spacer(Modifier.height(7.dp))
                            }
                            Row(
                                Modifier.settingsCard(rowGround)
                                    .starsButtonAction(enabled = !closing, feedback = false) {
                                        rebound()
                                        tabletCategory = SettingsTabletCategory.Audio
                                        subpage = SettingsSubpage.Transition
                                    }.heightIn(min = 48.dp).padding(horizontal = 16.dp,vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(stringResource(R.string.song_transition_title), Modifier.weight(1f),
                                    color = ink,fontSize = 15.sp,lineHeight = 20.sp)
                                Text(stringResource(if (!transitionSettings.enabled) R.string.song_transition_off
                                    else transitionSettings.style.titleRes()),color = muted,fontSize = 15.sp,lineHeight = 20.sp)
                                Spacer(Modifier.width(8.dp))
                                SfIcon("chevron.right",null,size=14.dp,tint=muted.copy(alpha=.7f))
                            }
                            if (!tabletSettings) Spacer(Modifier.height(if (landscape) 14.dp else 26.dp))
                            }
                            if (!tabletSettings || tabletCategory == SettingsTabletCategory.Display) {
                            if (!tabletSettings) {
                                SettingsGroupTitle(R.string.settings_display, muted)
                                Spacer(Modifier.height(7.dp))
                            }
                            Column(Modifier.settingsCard(rowGround)) {
                                SettingsNavigationRow(
                                    title = stringResource(R.string.dynamic_artwork_title),
                                    value = stringResource(if (dynamicArtworkEnabled) R.string.dynamic_artwork_on else R.string.dynamic_artwork_off),
                                    enabled = !closing, ink = ink, muted = muted,
                                ) { rebound(); tabletCategory = SettingsTabletCategory.Display; subpage = SettingsSubpage.DynamicArtwork }
                                SettingsRowDivider(muted)
                                SettingsNavigationRow(
                                    title = stringResource(R.string.full_screen_artwork_title),
                                    value = stringResource(fullScreenArtworkMode.titleRes),
                                    enabled = !closing, ink = ink, muted = muted,
                                ) { rebound(); tabletCategory = SettingsTabletCategory.Display; subpage = SettingsSubpage.FullScreenArtwork }
                                SettingsRowDivider(muted)
                                SettingsNavigationRow(
                                    title = stringResource(R.string.cover_folder_title), value = null,
                                    enabled = !closing, ink = ink, muted = muted,
                                ) { rebound(); tabletCategory = SettingsTabletCategory.Display; subpage = SettingsSubpage.ArtworkFolders }
                            }
                            }
                            if (!tabletSettings) {
                                Spacer(Modifier.height(if (landscape) 14.dp else 26.dp))
                                Column(Modifier.settingsCard(rowGround)) {
                                    SettingsNavigationRow(
                                        title = stringResource(R.string.settings_about), value = null,
                                        enabled = !closing, ink = ink, muted = muted,
                                    ) { rebound(); subpage = SettingsSubpage.About }
                                }
                            }
                            }
                        }
                        }
                    }
                    if (tabletSettings) {
                        Row(Modifier.fillMaxSize()) {
                            TabletSettingsSidebar(
                                modifier = Modifier.width(tabletRailWidth).fillMaxHeight()
                                    .padding(top = headerHeight + SettingsRowGap),
                                category = when (subpage) {
                                    SettingsSubpage.Transition -> SettingsTabletCategory.Audio
                                    SettingsSubpage.DynamicArtwork, SettingsSubpage.FullScreenArtwork,
                                    SettingsSubpage.ArtworkFolders -> SettingsTabletCategory.Display
                                    SettingsSubpage.About -> SettingsTabletCategory.About
                                    SettingsSubpage.Root -> tabletCategory
                                },
                                name = name, enabled = !closing, ink = ink, muted = muted,
                                rowGround = rowGround, onEditAccount = { editing = true },
                                onCategory = { selectedCategory ->
                                    rebound()
                                    tabletCategory = selectedCategory
                                    subpage = SettingsSubpage.Root
                                },
                            )
                            Box(Modifier.weight(1f).fillMaxHeight().clipToBounds()) {
                                StarsScrollableBody(Modifier.fillMaxSize()) { settingsBody() }
                            }
                        }
                    } else if (landscape) {
                        CompositionLocalProvider(LocalOverscrollFactory provides null) { settingsBody() }
                    } else {
                        // Match ordinary lists, including short subpages without a scroll range.
                        // The parent sheet gesture still owns downward dismissal at the root top.
                        StarsScrollableBody(Modifier.fillMaxSize()) { settingsBody() }
                    }
                }
                if (showMask) {
                    FrostedTopMask(backdrop, headerHeight, ground,
                        modifier = Modifier.graphicsLayer { alpha = mask.value }, fadesAtBottom = landscape,
                        gradualGradient = landscape, dividerOwnsStatusBar = false, touchOpacity = { mask.value })
                }
                if (tabletSettings) {
                    Row(Modifier.fillMaxWidth().height(headerHeight), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.width(tabletRailWidth).padding(start = 24.dp, end = 8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Icon(painterResource(R.drawable.icon_ref_music_settings), null, Modifier.size(23.dp),
                                tint = GlasmioTheme.colors.accent)
                            Spacer(Modifier.width(10.dp))
                            Text(stringResource(R.string.user_settings_title), Modifier.weight(1f).semantics { heading() },
                                color = ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Box(Modifier.weight(1f).fillMaxHeight().padding(horizontal = 17.dp),
                            contentAlignment = Alignment.Center) {
                            Text(if (subpage == SettingsSubpage.Root) stringResource(tabletCategory.titleRes) else title,
                                Modifier.padding(horizontal = 48.dp).semantics { heading() }, color = ink, fontSize = 17.sp,
                                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (subpage == SettingsSubpage.Root) {
                                GlassSurface(onClick = ::close, enabled = !closing, backdrop = backdrop,
                                    modifier = Modifier.align(Alignment.CenterEnd).size(40.dp),
                                    style = StarsGlass.controlStyle, shape = CircleShape) {
                                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        StarsButtonGlyph(StarsButtonIcon.Close, stringResource(R.string.user_settings_close), 18.dp, ink)
                                    }
                                }
                            } else {
                                CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
                                    StarsBackButton(onClick = { subpage = SettingsSubpage.Root }, size = 40.dp,
                                        description = stringResource(R.string.song_transition_back), ink = ink,
                                        modifier = Modifier.align(Alignment.CenterStart))
                                }
                                if (subpage == SettingsSubpage.ArtworkFolders) {
                                    GlassSurface(onClick = onAddArtworkFolder,
                                        enabled = !closing && pendingArtworkFolder == null, backdrop = backdrop,
                                        modifier = Modifier.align(Alignment.CenterEnd).size(40.dp),
                                        style = StarsGlass.controlStyle, shape = CircleShape) {
                                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                            SfIcon("plus", stringResource(R.string.artwork_folder_add),
                                                size = 18.dp, tint = ink, weight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else if (subpage != SettingsSubpage.Root) {
                    Box(Modifier.fillMaxWidth().height(headerHeight).padding(horizontal=17.dp),
                        contentAlignment=Alignment.Center) {
                        Text(title,Modifier.semantics { heading() },color=ink,fontSize=17.sp,
                            fontWeight=FontWeight.SemiBold,maxLines=1,overflow=TextOverflow.Ellipsis)
                        CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
                            StarsBackButton(onClick={ subpage = SettingsSubpage.Root },size=40.dp,
                                description=stringResource(R.string.song_transition_back),ink=ink,
                                modifier=Modifier.align(Alignment.CenterStart))
                        }
                        if (subpage == SettingsSubpage.ArtworkFolders) {
                            GlassSurface(
                                onClick = onAddArtworkFolder, enabled = !closing && pendingArtworkFolder == null,
                                backdrop = backdrop, modifier = Modifier.align(Alignment.CenterEnd).size(40.dp),
                                style = StarsGlass.controlStyle, shape = CircleShape,
                            ) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    SfIcon("plus", stringResource(R.string.artwork_folder_add),
                                        size = 18.dp, tint = ink, weight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                } else Row(
                    Modifier.fillMaxWidth().height(headerHeight)

                        .padding(start = 24.dp, end = 17.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(painterResource(R.drawable.icon_ref_music_settings), null, Modifier.size(23.dp),
                        tint = GlasmioTheme.colors.accent)
                    Spacer(Modifier.width(10.dp))
                    Text(title, Modifier.weight(1f).semantics { heading() }, color = ink,
                        fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    GlassSurface(
                        onClick = ::close, enabled = !closing, backdrop = backdrop,
                        modifier = Modifier.size(40.dp), style = StarsGlass.controlStyle, shape = CircleShape,
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            StarsButtonGlyph(StarsButtonIcon.Close, stringResource(R.string.user_settings_close), 18.dp, ink)
                        }
                    }
                }
            }
        }
    }
    HistoryStyleConfirmDialog(
        visible = confirmLibraryDelete && !closing,
        backdrop = backdrop,
        prompt = stringResource(R.string.library_settings_delete_confirm),
        neutralLabel = stringResource(android.R.string.cancel),
        destructiveLabel = stringResource(R.string.library_settings_delete),
        onNeutral = { confirmLibraryDelete = false },
        onDestructive = {
            if (confirmLibraryDelete) {
                confirmLibraryDelete = false
                onDeleteLibrary()
            }
        },
        onBack = { confirmLibraryDelete = false },
    )
    HistoryStyleConfirmDialog(
        visible = pendingArtworkFolder != null && !closing,
        backdrop = backdrop,
        prompt = stringResource(R.string.artwork_folder_remove_confirm, pendingArtworkFolderName),
        neutralLabel = stringResource(android.R.string.cancel),
        destructiveLabel = stringResource(R.string.artwork_folder_remove),
        onNeutral = { pendingArtworkFolderId = null },
        onDestructive = {
            val folder = pendingArtworkFolder
            pendingArtworkFolderId = null
            if (folder != null) onRemoveArtworkFolder(folder.id)
        },
        onBack = { pendingArtworkFolderId = null },
    )
    ProfileEditDialog(name, visible = editing && !closing, backdrop = backdrop, onDismiss = { editing = false }) {
        onSaveName(it)
        editing = false
    }
}

/** Even when Compose expands a small touch region, never accept an inside
 * tap at coordinates beyond the real rectangle of an outside strip. */
@Composable
private fun Modifier.settingsOutsideTap(enabled: Boolean, onTap: () -> Unit): Modifier {
    val latest by rememberUpdatedState(onTap)
    if (!enabled) return this
    return pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown()
            if (down.position.x < 0f || down.position.y < 0f ||
                down.position.x >= size.width || down.position.y >= size.height) return@awaitEachGesture
            down.consume()
            val up = waitForUpOrCancellation() ?: return@awaitEachGesture
            if (up.position.x >= 0f && up.position.y >= 0f &&
                up.position.x < size.width && up.position.y < size.height) {
                up.consume()
                latest()
            }
        }
    }
}

@Composable
private fun TabletSettingsSidebar(
    modifier: Modifier, category: SettingsTabletCategory, name: String, enabled: Boolean,
    ink: Color, muted: Color, rowGround: Color,
    onEditAccount: () -> Unit, onCategory: (SettingsTabletCategory) -> Unit,
) {
    val accent = GlasmioTheme.colors.accent
    Column(
        modifier.padding(start = 12.dp, end = 6.dp, bottom = 20.dp)
            .clip(RoundedCornerShape(24.dp)).background(rowGround)
            .verticalScroll(rememberScrollState(), enabled = enabled)
            .padding(horizontal = 8.dp, vertical = 10.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                .starsButtonAction(enabled = enabled, feedback = false, onClick = onEditAccount)
                .heightIn(min = 68.dp).padding(horizontal = 6.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SettingsAccountAvatar(name)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(name.ifBlank { stringResource(R.string.home_user) }, color = ink, fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)

            }
        }
        Spacer(Modifier.height(12.dp))
        SettingsTabletCategory.entries.forEach { item ->
            val chosen = category == item
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(17.dp))
                    .background(if (chosen) accent.copy(alpha = .12f) else Color.Transparent)
                    .semantics { selected = chosen }
                    .starsButtonAction(enabled = enabled, feedback = false, onClick = { onCategory(item) })
                    .heightIn(min = 46.dp).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(item.titleRes), color = if (chosen) accent else ink,
                    fontSize = 15.sp, fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(3.dp))
        }
    }
}

private fun Modifier.settingsCard(color: Color) = fillMaxWidth().padding(horizontal = 18.dp)
    .clip(RoundedCornerShape(24.dp)).background(color)

@Composable
private fun LibrarySettingsToggle(
    titleRes: Int, summaryRes: Int, checked: Boolean, enabled: Boolean,
    ink: Color, muted: Color, rowGround: Color, backdrop: Backdrop,
    onChange: (Boolean) -> Unit,
) {
    val title = stringResource(titleRes)
    LibrarySettingsItem(title, summaryRes, ink, muted, rowGround) {
        GlasmioSwitch(
            checked = checked, onCheckedChange = onChange,
            modifier = Modifier.semantics { contentDescription = title },
            enabled = enabled, backdrop = backdrop, localCardFill = rowGround,
        )
    }
}

@Composable
private fun LibrarySettingsItem(
    title: String, summaryRes: Int, ink: Color, muted: Color, rowGround: Color,
    action: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        Modifier.settingsCard(rowGround).then(action)
            .heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, Modifier.weight(1f), color = ink, fontSize = 15.sp, lineHeight = 20.sp)
        if (trailing != null) {
            Spacer(Modifier.width(10.dp))
            trailing()
        }
    }
    Text(
        stringResource(summaryRes), Modifier.padding(start = 34.dp, end = 34.dp, top = 7.dp),
        color = muted, fontSize = 12.sp, lineHeight = 17.sp,
    )
}

@Composable
internal fun SettingsAccountAvatar(name: String, size: Dp = 49.dp) {
    val scale = size / 49.dp
    val initials = remember(name) {
        name.trim().split(Regex("\\s+")).filter(String::isNotEmpty).take(2)
            .joinToString("") { String(Character.toChars(it.codePointAt(0))) }.uppercase()
    }
    Box(
        Modifier.size(size).background(
            Brush.verticalGradient(listOf(Color(0xFFABC6DE), Color(0xFF707FB3))), CircleShape,
        ),
        contentAlignment = Alignment.Center,
    ) {
        if (initials.isBlank()) {
            Icon(painterResource(R.drawable.icon_ref_home_profile), contentDescription = null,
                modifier = Modifier.size(23.dp * scale), tint = Color.White)
        } else {
            Text(initials, color = Color.White, fontSize = 21.sp * scale, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

private fun SongTransitionStyle.titleRes(): Int =
    if (this == SongTransitionStyle.Automatic) R.string.song_transition_automatic else R.string.song_transition_crossfade

@Composable
private fun SettingsGroupTitle(titleRes:Int,muted:Color) {
    Text(stringResource(titleRes),Modifier.padding(horizontal=34.dp).semantics { heading() },
        color=muted,fontSize=15.sp,fontWeight=FontWeight.SemiBold)
}

@Composable
private fun SettingsRowDivider(muted: Color) {
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp)
        .height(.8.dp).background(muted.copy(alpha = .18f)))
}

@Composable
private fun SettingsNavigationRow(
    title: String, value: String?, enabled: Boolean, ink: Color, muted: Color,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().starsButtonAction(enabled = enabled, feedback = false, onClick = onClick)
            .heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, Modifier.weight(1f), color = ink, fontSize = 15.sp, lineHeight = 20.sp)
        if (value != null) {
            Text(value, color = muted, fontSize = 15.sp, lineHeight = 20.sp)
            Spacer(Modifier.width(8.dp))
        }
        SfIcon("chevron.right", null, size = 14.dp, tint = muted.copy(alpha = .7f))
    }
}

@Composable
private fun AboutSettingsContent(
    enabled: Boolean, ink: Color, muted: Color, rowGround: Color,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val version = remember(context) {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
            .getOrNull().orEmpty()
    }
    fun openProject(url: String) {
        runCatching { uriHandler.openUri(url) }.onFailure {
            android.widget.Toast.makeText(context, R.string.settings_about_link_failed,
                android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    Column(
        Modifier.fillMaxWidth().padding(horizontal = 34.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Use the real adaptive icon layers, including the variant-specific colors.
        // Crop the 108dp source to its 72dp safe viewport, just like the README icon.
        Box(Modifier.size(88.dp).clip(RoundedCornerShape(20.dp))) {
            Image(painterResource(R.drawable.ic_launcher_background), null,
                Modifier.matchParentSize().graphicsLayer { scaleX = 1.5f; scaleY = 1.5f })
            Image(painterResource(R.drawable.ic_launcher_foreground), null,
                Modifier.matchParentSize().graphicsLayer { scaleX = 1.5f; scaleY = 1.5f })
        }
        Spacer(Modifier.height(14.dp))
        Text(stringResource(R.string.app_name), color = ink, fontSize = 24.sp,
            fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        if (version.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.settings_about_version, version), color = muted,
                fontSize = 14.sp, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(10.dp))
        Text(stringResource(R.string.settings_about_tagline), color = muted,
            fontSize = 15.sp, lineHeight = 21.sp, textAlign = TextAlign.Center)
    }
    Spacer(Modifier.height(19.dp))
    Column(Modifier.settingsCard(rowGround)) {
        SettingsNavigationRow(stringResource(R.string.settings_about_project), "GitHub",
            enabled, ink, muted) { openProject("https://github.com/YMXsz/StarsPlayer") }
    }
    Spacer(Modifier.height(26.dp))
    SettingsGroupTitle(R.string.settings_about_acknowledgments, muted)
    Spacer(Modifier.height(7.dp))
    Column(Modifier.settingsCard(rowGround)) {
        val projects = listOf(
            "LyricKt" to "https://github.com/Zennmn/LyricKt",
            "AMLL" to "https://github.com/amll-dev/applemusic-like-lyrics",
            "MelismaKit" to "https://github.com/kmgcc/melismakit",
            "AndroidX Media3" to "https://github.com/androidx/media",
        )
        projects.forEachIndexed { index, (name, url) ->
            if (index > 0) SettingsRowDivider(muted)
            SettingsNavigationRow(name, null, enabled, ink, muted) { openProject(url) }
        }
    }
    Spacer(Modifier.height(9.dp))
    Text(stringResource(R.string.settings_about_credit_note),
        Modifier.padding(horizontal = 34.dp), color = muted, fontSize = 13.sp, lineHeight = 18.sp)
}

@Composable
private fun DynamicArtworkSettingsContent(
    dynamicEnabled: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean,
    ink: Color, muted: Color, rowGround: Color,
) {
    Column(Modifier.settingsCard(rowGround)) {
        listOf(true, false).forEachIndexed { index, choice ->
            if (index > 0) SettingsRowDivider(muted)
            SettingsCheckRow(
                title = stringResource(if (choice) R.string.dynamic_artwork_on else R.string.dynamic_artwork_off),
                checked = dynamicEnabled == choice,
                enabled = enabled, ink = ink,
            ) { onChange(choice) }
        }
    }
}

@Composable
private fun SettingsCheckRow(title: String, checked: Boolean, enabled: Boolean, ink: Color, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().semantics { selected = checked }
            .starsButtonAction(enabled = enabled, feedback = false, onClick = onClick)
            .heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, Modifier.weight(1f), color = ink, fontSize = 15.sp, lineHeight = 20.sp)
        Box(Modifier.width(30.dp), contentAlignment = Alignment.CenterEnd) {
            if (checked) SfIcon("checkmark", null, size = 19.dp,
                tint = GlasmioTheme.colors.accent, weight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun ArtworkFolderSettingsContent(
    folders: List<ArtworkFolderEntry>, enabled: Boolean, ink: Color, muted: Color,
    rowGround: Color, onRemove: (ArtworkFolderEntry) -> Unit,
) {
    val removeLabel = stringResource(R.string.artwork_folder_remove)
    Column(Modifier.settingsCard(rowGround)) {
        folders.forEachIndexed { index, folder ->
            key(folder.id) {
                if (index > 0) SettingsRowDivider(muted)
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.icon_ref_playlist_folder), null,
                        Modifier.size(23.dp), tint = muted)
                    Spacer(Modifier.width(11.dp))
                    Text(folder.name, Modifier.weight(1f), color = ink, fontSize = 15.sp,
                        lineHeight = 20.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Box(Modifier.size(40.dp)
                        .starsButtonAction(enabled = enabled, feedback = false) { onRemove(folder) },
                        contentAlignment = Alignment.Center) {
                        Icon(painterResource(R.drawable.icon_menu_delete_outline), removeLabel,
                            Modifier.size(19.dp), tint = Color(0xFFFF3B30))
                    }
                }
            }
        }
    }
}

@Composable
private fun FullScreenArtworkSettingsContent(
    mode: FullScreenArtworkMode,
    onChange: (FullScreenArtworkMode) -> Unit,
    enabled: Boolean,
    ink: Color,
    muted: Color,
    rowGround: Color,
) {
    Column(Modifier.settingsCard(rowGround)) {
        FullScreenArtworkMode.entries.forEachIndexed { index, choice ->
            if (index > 0) SettingsRowDivider(muted)
            SettingsCheckRow(stringResource(choice.titleRes), mode == choice, enabled, ink) { onChange(choice) }
        }
    }
}

@Composable
private fun SongTransitionSettingsContent(
    settings: SongTransitionSettings, onChange:(SongTransitionSettings)->Unit, enabled:Boolean,
    ink:Color, muted:Color,rowGround:Color,backdrop:Backdrop,landscape:Boolean,
) {
    LibrarySettingsToggle(R.string.song_transition_title,R.string.song_transition_summary,
        settings.enabled,enabled,ink,muted,rowGround,backdrop) { onChange(settings.copy(enabled=it)) }
    AnimatedVisibility(
        visible = settings.enabled,
        modifier = Modifier.fillMaxWidth(),
        enter = expandVertically(tween(280), expandFrom = Alignment.Top) + fadeIn(tween(280)),
        exit = shrinkVertically(tween(280), shrinkTowards = Alignment.Top) + fadeOut(tween(280)),
    ) {
        Column {
            val gap = if(landscape) 12.dp else 21.dp
            Spacer(Modifier.height(gap))
            SettingsGroupTitle(R.string.song_transition_style,muted)
            Spacer(Modifier.height(7.dp))
            Column(Modifier.settingsCard(rowGround)) {
                SongTransitionStyle.entries.forEachIndexed { index,style ->
                    if(index>0) Box(Modifier.fillMaxWidth().padding(start=56.dp,end=16.dp)
                        .height(.8.dp).background(muted.copy(alpha=.18f)))
                    val selectedMode = settings.style==style
                    Row(Modifier.fillMaxWidth()
                        .semantics { selected=selectedMode }
                        .starsButtonAction(enabled=enabled,feedback=false) { onChange(settings.copy(style=style)) }
                        .heightIn(min=72.dp).padding(horizontal=14.dp,vertical=12.dp),
                        verticalAlignment=Alignment.CenterVertically) {
                        Box(Modifier.size(30.dp).clip(RoundedCornerShape(7.dp)).background(Color(0xFF626264)),
                            contentAlignment=Alignment.Center) {
                            SongTransitionGlyph(style,Modifier.size(23.dp,13.5.dp),Color.White)
                        }
                        Spacer(Modifier.width(11.dp))
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(style.titleRes()),color=ink,fontSize=15.sp,lineHeight=20.sp)
                            Spacer(Modifier.height(2.dp))
                            Text(stringResource(if(style==SongTransitionStyle.Automatic) R.string.song_transition_automatic_summary
                                else R.string.song_transition_crossfade_summary),color=muted,fontSize=13.sp,lineHeight=18.sp)
                        }
                        Box(Modifier.width(30.dp),contentAlignment=Alignment.CenterEnd) {
                            if(selectedMode) SfIcon("checkmark",null,size=19.dp,tint=GlasmioTheme.colors.accent,
                                weight=FontWeight.SemiBold)
                        }
                    }
                }
            }
            AnimatedVisibility(
                visible = settings.style == SongTransitionStyle.Crossfade,
                modifier = Modifier.fillMaxWidth(),
                enter = expandVertically(tween(280), expandFrom = Alignment.Top) + fadeIn(tween(280)),
                exit = shrinkVertically(tween(280), shrinkTowards = Alignment.Top) + fadeOut(tween(280)),
            ) {
                Column {
                    Spacer(Modifier.height(gap))
                    SettingsGroupTitle(R.string.song_transition_duration,muted)
                    Spacer(Modifier.height(7.dp))
                    TransitionDurationCard(settings,enabled,muted,rowGround,backdrop,onChange)
                }
            }
        }
    }
}

@Composable
private fun TransitionDurationCard(
    settings:SongTransitionSettings,enabled:Boolean,muted:Color,rowGround:Color,
    backdrop:Backdrop,onChange:(SongTransitionSettings)->Unit,
) {
    var draft by remember(settings.crossfadeSeconds) { mutableIntStateOf(settings.crossfadeSeconds) }
    Column(Modifier.settingsCard(rowGround).padding(horizontal=16.dp,vertical=10.dp)) {
        Text(stringResource(R.string.song_transition_seconds,draft),color=muted,fontSize=15.sp,lineHeight=20.sp)
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Text(stringResource(R.string.song_transition_short_seconds,1),color=muted,fontSize=14.sp)
            Spacer(Modifier.width(8.dp))
            Box(Modifier.weight(1f).height(40.dp)) {
                // The duration card is a solid surface. Capture its local sibling
                // rather than the ancestor sheet that also records this thumb.
                // Referencing that ancestor from inside the slider forms a RenderNode cycle.
                val sliderCardBackdrop=rememberLayerBackdrop()
                Box(Modifier.matchParentSize().layerBackdrop(sliderCardBackdrop,reuseContent=true)
                    .trackBackdropPosition(sliderCardBackdrop).background(rowGround))
                Canvas(Modifier.matchParentSize().padding(horizontal=18.5.dp)) {
                    for(i in 1..10) drawCircle(muted.copy(alpha=.38f),radius=1.3.dp.toPx(),
                        center=Offset(size.width*i/11f,center.y+8.dp.toPx()))
                }
                GlasmioSlider(value=draft.toFloat(),onValueChange={ draft=it.roundToInt().coerceIn(CrossfadeSecondsRange) },
                    valueRange=1f..12f,enabled=enabled,backdrop=sliderCardBackdrop,
                    onValueChangeFinished={ onChange(settings.copy(crossfadeSeconds=draft)) })
            }
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.song_transition_short_seconds,12),color=muted,fontSize=14.sp)
        }
    }
}
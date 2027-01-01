package mx.starsplayer.music

import android.os.Bundle
import androidx.media3.common.Player
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.zennmn.lyrickt.NativeLyricsView
import android.media.AudioManager
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.ensureActive
import androidx.compose.ui.platform.LocalConfiguration
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import io.github.neoruaa.glasmio.glass.render.configureGlassDynamicRange
import io.github.neoruaa.glasmio.glass.render.readGlassDynamicRange
import io.github.neoruaa.glasmio.glass.render.observeGlassDynamicRange
import io.github.neoruaa.glasmio.glass.render.GlassDynamicRangeObservation
import android.provider.MediaStore
import android.content.ContentUris
import android.net.Uri
import androidx.compose.foundation.basicMarquee
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.activity.compose.BackHandler
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.ViewCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.LocalIndication
import androidx.compose.animation.core.animateFloatAsState

import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onPlaced
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import com.kyant.capsule.ContinuousRoundedRectangle
import io.github.neoruaa.glasmio.ui.GlasmioMixedText as Text
import androidx.compose.material3.Icon
import io.github.neoruaa.glasmio.glass.GlasmioMenuAnchorState
import io.github.neoruaa.glasmio.glass.glasmioMenuAnchor
import androidx.compose.ui.semantics.hideFromAccessibility
import mx.starsplayer.music.ui.theme.StarsGlassMenu
import mx.starsplayer.music.ui.theme.StarsOverlappingMenu
import mx.starsplayer.music.ui.theme.starsOverlappingMenuWidth
import mx.starsplayer.music.ui.theme.StarsMenuDivider
import io.github.neoruaa.glasmio.ui.GlasmioMenuHost
import mx.starsplayer.music.ui.theme.starsMenuContentScroll
import mx.starsplayer.music.ui.theme.LocalStarsMenuOwnsScroll
import io.github.neoruaa.glasmio.ui.GlasmioMenuItem
import io.github.neoruaa.glasmio.ui.GlasmioMenuCompactAction
import io.github.neoruaa.glasmio.ui.glasmioCompactMenuHeight
import androidx.compose.ui.draw.blur
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.verticalScroll
import mx.starsplayer.music.ui.theme.StarsTextButton as TextButton
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.*
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntOffset
import android.view.HapticFeedbackConstants
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import kotlinx.coroutines.launch
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlin.math.roundToInt
import mx.starsplayer.music.ui.theme.PlayerGlassMenuTheme
import io.github.neoruaa.glasmio.core.GlasmioTheme
import mx.starsplayer.music.ui.theme.StarsSceneBackdropHost
import mx.starsplayer.music.ui.theme.StarsCoveredGlass
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop

import mx.starsplayer.music.ui.theme.currentChromeControlMaterial
import io.github.neoruaa.glasmio.core.LocalGlassColors
import androidx.compose.material3.LocalContentColor
import io.github.neoruaa.glasmio.glass.render.GlassMaterialContext
import mx.starsplayer.music.ui.theme.ChromeControlGroup
import io.github.neoruaa.glasmio.glass.LocalBlurBackdrop

import mx.starsplayer.music.ui.theme.StarsGlass
import mx.starsplayer.music.ui.theme.SharedChromeSurface
import io.github.neoruaa.glasmio.glass.LocalGlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.render.backdrops.LayerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.conditionalLayerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.layerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop
import io.github.neoruaa.glasmio.glass.rememberGlasmioMenuAnchorState
import io.github.neoruaa.glasmio.glass.trackBackdropPosition
import io.github.neoruaa.glasmio.ui.HorizontalNavigationBarSurfaceHeight
import io.github.neoruaa.glasmio.ui.NavigationBarSurfaceHeight
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioIconButton
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.scaffold.GlasmioOverscrollHost
import mx.starsplayer.music.scrollbar.GlasmioVerticalScrollBar

import io.github.neoruaa.glasmio.scaffold.glasmioNavigationScrollHint
import io.github.neoruaa.glasmio.scaffold.navigation.GlasmioNavHeaderMotion
import androidx.navigation3.runtime.NavEntry
import mx.starsplayer.music.ui.theme.StarsPlayerTheme

private class HeldPlayerLyrics(
    val song: DeviceSong,
    val lyrics: NativeLyricsView.PreparedSong,
    var positionMs: Long,
    var seekRevision: Long,
)

// Keep remembered list identities separate but pass them through one stable holder.
// Capturing them as individual parameters made the root Compose lambda reach
// 256 register words; D8 encodes invoke-range argument counts in eight bits.
@androidx.compose.runtime.Stable
private class RootScrollStates(
    val browseListState: LazyListState,
    val browseChartRailState: LazyListState,
    val browseUpdateRailState: LazyListState,
    val homeListState: LazyListState,
    val allSongsListState: LazyListState,
    val searchSongsListState: LazyListState,
    val librarySongsListState: LazyListState,
    val libraryScrollState: LazyGridState,
    val libraryAlbumsState: LazyGridState,
    val libraryAlbumListState: LazyListState,
    val libraryArtistsState: LazyListState,
    val libraryCompilationsGridState: LazyGridState,
    val libraryCompilationsListState: LazyListState,
    val searchListState: LazyListState,
    val searchHitsListState: LazyListState,
    val searchRecentListState: LazyListState,
)

@Composable
private fun rememberRootScrollStates(): RootScrollStates {
    val browseListState = rememberLazyListState()
    val browseChartRailState = rememberLazyListState()
    val browseUpdateRailState = rememberLazyListState()
    val homeListState = rememberLazyListState()
    val allSongsListState = rememberLazyListState()
    val searchSongsListState = rememberLazyListState()
    val librarySongsListState = rememberLazyListState()
    val libraryScrollState = rememberLazyGridState()
    val libraryAlbumsState = rememberLazyGridState()
    val libraryAlbumListState = rememberLazyListState()
    val libraryArtistsState = rememberLazyListState()
    val libraryCompilationsGridState = rememberLazyGridState()
    val libraryCompilationsListState = rememberLazyListState()
    val searchListState = rememberLazyListState()
    val searchHitsListState = rememberLazyListState()
    val searchRecentListState = rememberLazyListState()
    return remember(
        browseListState,
        browseChartRailState,
        browseUpdateRailState,
        homeListState,
        allSongsListState,
        searchSongsListState,
        librarySongsListState,
        libraryScrollState,
        libraryAlbumsState,
        libraryAlbumListState,
        libraryArtistsState,
        libraryCompilationsGridState,
        libraryCompilationsListState,
        searchListState,
        searchHitsListState,
        searchRecentListState,
    ) { RootScrollStates(
        browseListState,
        browseChartRailState,
        browseUpdateRailState,
        homeListState,
        allSongsListState,
        searchSongsListState,
        librarySongsListState,
        libraryScrollState,
        libraryAlbumsState,
        libraryAlbumListState,
        libraryArtistsState,
        libraryCompilationsGridState,
        libraryCompilationsListState,
        searchListState,
        searchHitsListState,
        searchRecentListState,
    ) }
}

class MainActivity : ComponentActivity() {

    private var mediaOpenRequest by mutableIntStateOf(0)
    private lateinit var landscapeLockRestore: PhoneLandscapeLockRestore
    private var glassHdrObservation: GlassDynamicRangeObservation? = null
    private val glassHdrProbe = Runnable { probeGlassHdrWindow("ratio-settled") }
    private var glassHdrResumeProbe: Runnable? = null
    private var glassHdrForegroundPending = true
    private var glassHdrForegroundGeneration = 0L
    private var glassHdrProbeLibraryRoot = false

    // The Activity owns the desired icon contrast even before Compose or the
    // platform grants the window control of system bars.
    private var desiredSystemBars = StarsSystemBarAppearance(lightStatus = true, lightNavigation = true)

    private fun applyDesiredSystemBars() {
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        bars.isAppearanceLightStatusBars = desiredSystemBars.lightStatus
        bars.isAppearanceLightNavigationBars = desiredSystemBars.lightNavigation
    }

    private fun setDesiredSystemBars(appearance: StarsSystemBarAppearance) {
        desiredSystemBars = appearance
        applyDesiredSystemBars()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (::landscapeLockRestore.isInitialized) landscapeLockRestore.focusChanged(hasFocus)
        if (hasFocus) {
            // OEMs can apply their initial defaults after setContent. Reassert the
            // actual route's last requested appearance when the window gains focus.
            applyDesiredSystemBars()
            window.decorView.postOnAnimation {
                if (window.decorView.hasWindowFocus() && !isDestroyed) applyDesiredSystemBars()
            }
            glassHdrObservation?.refresh()
            window.decorView.post { refreshGlassAfterForeground() }
        } else window.decorView.removeCallbacks(glassHdrProbe)
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::landscapeLockRestore.isInitialized) landscapeLockRestore.configurationChanged()
        glassHdrObservation?.refresh(rebindOutput = true)
    }

    override fun onResume() {
        super.onResume()
        glassHdrForegroundPending = true
        glassHdrObservation?.setHostActive(true)
        // Activity lifecycle reaches RESUMED only after onResume returns.
        window.decorView.post { refreshGlassAfterForeground() }
    }

    override fun onPause() {
        glassHdrForegroundPending = true
        glassHdrObservation?.setHostActive(false)
        cancelGlassForegroundWork()
        super.onPause()
    }

    override fun onStop() {
        DevicePlayback.get(applicationContext).checkpoint()
        super.onStop()
    }

    override fun onDestroy() {
        glassHdrObservation?.close()
        glassHdrObservation = null
        cancelGlassForegroundWork()
        if (::landscapeLockRestore.isInitialized) landscapeLockRestore.unregister()
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == PlaybackMediaService.OPEN_PLAYER) mediaOpenRequest++
    }

    private fun cancelGlassForegroundWork() {
        glassHdrForegroundGeneration++
        window.decorView.removeCallbacks(glassHdrProbe)
        glassHdrResumeProbe?.let(window.decorView::removeCallbacks)
        glassHdrResumeProbe = null
    }

    private fun glassWindowForeground(): Boolean = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
        window.decorView.isAttachedToWindow && window.decorView.isShown && window.decorView.hasWindowFocus()

    /**
     * The window observer waits for usable negotiated headroom before replacing
     * retained optics. These two debug probes only compare results on resume.
     */
    private fun refreshGlassAfterForeground() {
        val observation = glassHdrObservation ?: return
        if (!glassHdrForegroundPending || !glassWindowForeground()) return
        glassHdrForegroundPending = false
        cancelGlassForegroundWork()
        observation.refresh(rebindOutput = true)
        if ((applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) == 0) return
        val generation = glassHdrForegroundGeneration
        val view = window.decorView
        // PixelCopy and scanning a large FP16 bitmap compete with the first
        // screen-wake frame on this device. Keep the settled diagnostic, not
        // the immediate readback, specifically for a genuine screen wake.
        if (observation.consumeScreenWakeResume()) {
            android.util.Log.i("StarsGlassHDR", "Screen-wake resume: defer diagnostic readback")
        } else view.postOnAnimation {
            if (generation == glassHdrForegroundGeneration) probeGlassHdrWindow("resume")
        }
        val settled = Runnable {
            if (generation == glassHdrForegroundGeneration && glassWindowForeground()) {
                probeGlassHdrWindow("resume+1.2s")
            }
        }
        glassHdrResumeProbe = settled
        view.postDelayed(settled, 1200L)
    }
    private fun probeGlassHdrWindow(reason: String) {
        if (Build.VERSION.SDK_INT < 34 || !glassWindowForeground() || !glassHdrProbeLibraryRoot) return
        val view = window.decorView
        if (view.width < 100 || view.height < 100 || !view.viewTreeObserver.isAlive) return
        // ofWindow validates the actual backing surface before we allocate an FP16 bitmap.
        val builder = try { android.view.PixelCopy.Request.Builder.ofWindow(view) }
            catch (_: IllegalArgumentException) { return }
        val display = view.display
        val highest = if (Build.VERSION.SDK_INT >= 36) display?.highestHdrSdrRatio else null
        android.util.Log.i("StarsGlassHDR", "probe[$reason,library-toolbar]: ${readGlassDynamicRange(window)}, highest=$highest")
        val rect = android.graphics.Rect((view.width * .70f).toInt(), (view.height * .05f).toInt(),
            (view.width * .98f).toInt(), (view.height * .14f).toInt())
        val bitmap = android.graphics.Bitmap.createBitmap(rect.width(), rect.height(),
            android.graphics.Bitmap.Config.RGBA_F16, true,
            android.graphics.ColorSpace.get(android.graphics.ColorSpace.Named.EXTENDED_SRGB))
        try {
            val request = builder.setSourceRect(rect).setDestinationBitmap(bitmap).build()
            android.view.PixelCopy.request(request, mainExecutor) { result ->
                try {
                    if (!glassWindowForeground() || !glassHdrProbeLibraryRoot) return@request
                    if (result.status == android.view.PixelCopy.SUCCESS) {
                        var peak = 0f
                        var aboveSdr = 0
                        for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) {
                            val c = bitmap.getColor(x, y)
                            val white = minOf(c.red(), c.green(), c.blue())
                            if (white > peak) peak = white
                            if (white > 1.005f) aboveSdr++
                        }
                        android.util.Log.i("StarsGlassHDR", "FP16 PixelCopy[$reason,library-toolbar]: neutral peak=$peak aboveSDR=$aboveSdr")
                    } else android.util.Log.i("StarsGlassHDR", "FP16 PixelCopy[$reason] result=${result.status}")
                } finally { bitmap.recycle() }
            }
        } catch (error: RuntimeException) {
            bitmap.recycle()
            android.util.Log.i("StarsGlassHDR", "FP16 PixelCopy unavailable", error)
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // App-owned dark mode; exclude artwork and glyph masks from automatic recoloring.
        window.decorView.isForceDarkAllowed = false
        val initialDark = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        setDesiredSystemBars(StarsSystemBarAppearance(lightStatus = !initialDark, lightNavigation = !initialDark))
        // Let Android negotiate HDR headroom. Observe actual output and rebind
        // cached glass effects after a ratio or foreground-window transition.
        val glassHdr = configureGlassDynamicRange(window, hdrEnabled = Build.VERSION.SDK_INT >= 35, desiredHeadroom = 0f)
        if (glassHdr.hdrRequested) {
            val debug = (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
            glassHdrObservation = observeGlassDynamicRange(window) { state ->
                if (debug) {
                    android.util.Log.i("StarsGlassHDR", "output changed: $state")
                    // Diagnostic readback only after the newest meaningful transition
                    // has settled; release builds never perform PixelCopy probes.
                    window.decorView.removeCallbacks(glassHdrProbe)
                    if (glassWindowForeground()) window.decorView.postDelayed(glassHdrProbe, 1200L)
                }
            }
        }
        landscapeLockRestore = PhoneLandscapeLockRestore(this)
        landscapeLockRestore.register()
        if (intent.action == PlaybackMediaService.OPEN_PLAYER) mediaOpenRequest++
        setContent {
            StarsPlayerTheme {
                // This is the Activity's edge-to-edge root, not a constrained child.
                // Read the window dimensions before layout so the full UI tree is
                // composed normally rather than subcomposed by BoxWithConstraints.
                val windowSize = LocalWindowInfo.current.containerSize
                val windowDensity = LocalDensity.current
                val windowConfiguration = LocalConfiguration.current
                val maxWidth = with(windowDensity) {
                    if (windowSize.width > 0) windowSize.width.toDp() else windowConfiguration.screenWidthDp.dp
                }
                val maxHeight = with(windowDensity) {
                    if (windowSize.height > 0) windowSize.height.toDp() else windowConfiguration.screenHeightDp.dp
                }
                Box(Modifier.fillMaxSize()) {
                StarsMeasuredViewport(maxWidth, maxHeight) {
                val audioAccess = rememberAudioAccess(this@MainActivity)
                val libraryPreferences = remember {
                    applicationContext.getSharedPreferences("stars_player_song_library", Context.MODE_PRIVATE)
                }
                var welcomeLeaving by remember { mutableStateOf(false) }
                val welcomeExit = remember { Animatable(0f) }
                LaunchedEffect(welcomeLeaving) {
                    if (welcomeLeaving) {
                        // Let Home lay out under the onboarding layer before revealing it.
                        withFrameNanos { }
                        welcomeExit.animateTo(1f, tween(340, easing =
                            androidx.compose.animation.core.FastOutLinearInEasing))
                        if (audioAccess.showWelcome) audioAccess.finishOnboarding()
                        welcomeLeaving = false
                    }
                }
                if (welcomeLeaving || audioAccess.showWelcome) {
                    DisposableEffect(Unit) {
                        setDesiredSystemBars(StarsSystemBarAppearance.forWelcome())
                        onDispose { }
                    }
                    val backdrop = rememberLayerBackdrop()
                    val welcomeScroll = rememberScrollState()
                    val currentSync = remember(libraryPreferences) { libraryPreferences.getBoolean("library_sync_enabled", false) }
                    Box(Modifier.fillMaxSize().zIndex(100f).graphicsLayer { translationY = size.height * welcomeExit.value }) {
                        FirstLaunchScreen(
                            backdrop = backdrop,
                            initialSyncEnabled = currentSync,
                            permissionGranted = audioAccess.granted,
                            onRequestPermission = audioAccess.request,
                            onFinish = { enableSync ->
                                if (audioAccess.granted && !welcomeLeaving) {
                                    if (audioAccess.showWelcome) {
                                        // Only Start Using applies the draft; the first media scan then
                                        // runs the same sync engine as Settings without a deletion prompt.
                                        libraryPreferences.edit { putBoolean("library_sync_enabled", enableSync) }
                                    }
                                    welcomeLeaving = true
                                }
                            },
                            onClose = ::finish,
                            isRequesting = audioAccess.isRequesting,
                            leaving = welcomeLeaving,
                            needsSettings = audioAccess.needsSettings,
                            wasDenied = audioAccess.wasDenied,
                            scrollState = welcomeScroll,
                        )
                    }
                    if (!welcomeLeaving) {
                        androidx.activity.compose.ReportDrawn()
                        return@StarsMeasuredViewport
                    }
                }
                val playback = remember { DevicePlayback.get(applicationContext) }
                val hasAudioPermission = audioAccess.granted
                run {
                    val isDarkTheme = isSystemInDarkTheme()
                    var selectedTab by remember { mutableStateOf("home") }
                    val tabPageState = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
                    // Keep the nav owner resident when changing route-specific chrome composition.
                    // Otherwise an anchored detail can remount the host and discard its exit clock.
                    val residentNavigationBody = remember {
                        movableContentOf<@Composable () -> Unit> { body -> body() }
                    }
                    var bottomControlsReady by remember { mutableStateOf(false) }
                    LaunchedEffect(Unit) {
                        repeat(12) {
                            if (ViewCompat.getRootWindowInsets(window.decorView) != null) return@repeat
                            withFrameNanos { }
                        }
                        withFrameNanos { }
                        withFrameNanos { }
                        bottomControlsReady = true
                    }
                    val browseBackStack = remember { mutableStateListOf("browse") }
                    val browseMotion = remember { GlasmioNavHeaderMotion("browse") }
                    val libraryBackStack = remember { mutableStateListOf("library") }
                    var libraryMotion by remember { mutableStateOf(GlasmioNavHeaderMotion("library")) }
                    val homeBackStack = remember { mutableStateListOf("home") }
                    val homeMotion = remember { GlasmioNavHeaderMotion("home") }
                    val searchBackStack = remember { mutableStateListOf("search") }
                    val searchMotion = remember { GlasmioNavHeaderMotion("search") }
                    fun backStackForTab(tab: String) = when (tab) {
                        "browse" -> browseBackStack
                        "library" -> libraryBackStack
                        "search" -> searchBackStack
                        else -> homeBackStack
                    }
                    val activeBackStack = backStackForTab(selectedTab)
                    val activeRoute = activeBackStack.last()
                    val creditRosterEditor = remember { SongCreditRosterEditor(this@MainActivity.applicationContext) }
                    val editingCredits = creditRosterEditor.editingSongId != null && creditRosterEditor.editingSongId == songCreditsId(activeRoute)
                    LaunchedEffect(activeRoute, selectedTab) { creditRosterEditor.leaveUnless(songCreditsId(activeRoute)) }
                    val libraryListSearchStates = remember { mutableStateMapOf<String, LibraryListSearchState>() }
                    val activeListSearch = if (selectedTab == "library") libraryListSearchStates[activeRoute] else null
                    val albumMotion = remember { AlbumCardMotion() }
                    // A selected-tab return dismisses the album page itself, not its launch cover.
                    val tabAlbumPageReturns = remember { mutableStateMapOf<String, String>() }

                    val rootScrollStates = rememberRootScrollStates()
                    var librarySongFilter by rememberSaveable { mutableStateOf(LibraryFilter.All) }
                    var libraryAlbumFilter by rememberSaveable { mutableStateOf(LibraryFilter.All) }
                    var libraryArtistFilter by rememberSaveable { mutableStateOf(LibraryFilter.All) }
                    var librarySongSort by rememberSaveable { mutableStateOf(libraryMenuSpec(LibraryCategory.Songs).defaultSort) }
                    var libraryAlbumSort by rememberSaveable { mutableStateOf(libraryMenuSpec(LibraryCategory.Albums).defaultSort) }
                    var librarySongReversed by rememberSaveable { mutableStateOf(false) }
                    var libraryAlbumReversed by rememberSaveable { mutableStateOf(false) }
                    val librarySongSortOrder = LibrarySortOrder(librarySongSort, librarySongReversed)
                    val libraryAlbumSortOrder = LibrarySortOrder(libraryAlbumSort, libraryAlbumReversed)
                    var libraryAlbumGrid by rememberSaveable { mutableStateOf(true) }
                    val extraLibraryGrids = remember { mutableStateMapOf<LibraryCategory, Boolean>() }
                    val nonScrollingRouteState = rememberScrollState()
                    val hubDetailScrolls = remember { mutableStateMapOf<Pair<String, String>, LazyListState>() }
                    var songSearch by rememberSaveable { mutableStateOf("") }
                    var searchActive by rememberSaveable { mutableStateOf(false) }
                    var searchFocusIntent by remember { mutableStateOf(SearchKeyboardIntent()) }
                    var searchReselectFrom by remember { mutableStateOf<String?>(null) }
                    var searchSubmitted by rememberSaveable { mutableStateOf(false) }
                    val searchFilterState = rememberSaveable { mutableStateOf(HubSearchFilter.Best) }
                    val searchAppliedScrollKey = rememberSaveable { mutableStateOf<String?>(null) }
                    var searchInLibrary by rememberSaveable { mutableStateOf(false) }
                    var searchReturnToResults by rememberSaveable { mutableStateOf(false) }
                    val openSearch: () -> Unit = {
                        if (searchBackStack.size > 1) searchBackStack.removeRange(1, searchBackStack.size)
                        searchReturnToResults = false
                        searchSubmitted = false
                        if (!searchActive) {
                            songSearch = ""
                            searchFilterState.value = HubSearchFilter.Best
                            searchAppliedScrollKey.value = null
                        }
                        searchFocusIntent = searchFocusIntent.request()
                        searchActive = true
                    }
                    val tabScrollResetKeys = remember { mutableStateMapOf<Pair<String, String>, Int>() }
                    fun resetTabProgress(tab: String, route: String, recreate: Boolean = false) {
                        when (route) {
                            "home" -> rootScrollStates.homeListState.requestScrollToItem(0)
                            "browse" -> rootScrollStates.browseListState.requestScrollToItem(0)
                            "library" -> rootScrollStates.libraryScrollState.requestScrollToItem(0)
                            "search" -> {
                                rootScrollStates.searchListState.requestScrollToItem(0)
                                rootScrollStates.searchHitsListState.requestScrollToItem(0)
                                rootScrollStates.searchRecentListState.requestScrollToItem(0)
                            }
                            "allSongs" -> (if (tab == "search") rootScrollStates.searchSongsListState else rootScrollStates.allSongsListState).requestScrollToItem(0)
                            "librarySongs" -> rootScrollStates.librarySongsListState.requestScrollToItem(0)
                            "libraryAlbums" -> {
                                rootScrollStates.libraryAlbumsState.requestScrollToItem(0)
                                rootScrollStates.libraryAlbumListState.requestScrollToItem(0)
                            }
                            "libraryArtists" -> rootScrollStates.libraryArtistsState.requestScrollToItem(0)
                            "libraryCompilations" -> {
                                rootScrollStates.libraryCompilationsGridState.requestScrollToItem(0)
                                rootScrollStates.libraryCompilationsListState.requestScrollToItem(0)
                            }
                            else -> hubDetailScrolls[tab to route]?.requestScrollToItem(0)
                        }
                        // Only a fresh child destination needs its saved layout reset.
                        // A root return-to-top must retain the existing composition and inner shelves.
                        if (recreate && route != tab) {
                            val key = tab to route
                            tabScrollResetKeys[key] = (tabScrollResetKeys[key] ?: 0) + 1
                        }
                    }
                    fun returnWithinTab(tab: String, stack: MutableList<String>, index: Int, jump: Boolean = false) {
                        if (index !in 0 until stack.lastIndex) return
                        if (jump || index < stack.lastIndex - 1) {
                            // The skipped screen is not the destination; don't fly an album to its old cover.
                            stack.subList(index + 1, stack.size).forEach { exiting ->
                                // The current album keeps its composed cover while the whole page
                                // animates. Its anchor is released when that scene is disposed.
                                if (tabAlbumPageReturns[exiting] == null) albumMotion.discardOrigin(exiting)
                            }
                        }
                        // Returning reveals an already-open ancestor; its scroll and inner rails
                        // belong to that screen. Reset only on a fresh child push, never the destination.
                        stack.popToTabAncestor(index)
                    }
                    val popTabRoute: (String, MutableList<String>) -> Unit = { tab, stack ->
                        returnWithinTab(tab, stack, stack.lastIndex - 1)
                    }
                    val activePageScrollState: ScrollableState = when (activeRoute) {
                        "allSongs" -> if (selectedTab == "search") rootScrollStates.searchSongsListState else rootScrollStates.allSongsListState
                        "librarySongs" -> rootScrollStates.librarySongsListState
                        "libraryAlbums" -> if (libraryAlbumGrid) rootScrollStates.libraryAlbumsState else rootScrollStates.libraryAlbumListState
                        "libraryArtists" -> rootScrollStates.libraryArtistsState
                        "libraryCompilations" -> if (extraLibraryGrids[LibraryCategory.Compilations] != false)
                            rootScrollStates.libraryCompilationsGridState else rootScrollStates.libraryCompilationsListState
                        "library" -> rootScrollStates.libraryScrollState
                        "search" -> when {
                            !searchActive -> rootScrollStates.searchListState
                            songSearch.isBlank() -> rootScrollStates.searchRecentListState
                            else -> rootScrollStates.searchHitsListState
                        }
                        "browse" -> rootScrollStates.browseListState
                        "home" -> rootScrollStates.homeListState
                        else -> hubDetailScrolls[selectedTab to activeRoute] ?: nonScrollingRouteState
                    }
                    // Navigation retains older entry lambdas. Read the current list through a
                    // stable state holder so an artist gesture never sees the previous root list.
                    val latestTabPageState = rememberUpdatedState(activePageScrollState)
                    val activePageScrollableRange: () -> Float = { latestTabPageState.value.scrollableRangePx() }

                    val phoneLandscape = isPhoneLandscapeLayout()
                    val tabletPlayerWindow = isTabletLandscapeLayout()
                    val tabletContent = isTabletContentLayout()
                    val tabletNavigation = tabletContent
                    val currentTabletNavigation by rememberUpdatedState(tabletContent)
                    val currentPhoneLandscapeState = rememberUpdatedState(phoneLandscape)
                    val collapsedControlSize = 44.dp
                    val bottomControlsContainerHeight = if (tabletNavigation) 64.dp else if (phoneLandscape) HorizontalNavigationBarSurfaceHeight else 64.dp
                    val baseBottomControlsBottomPadding = if (tabletNavigation) { if (tabletPlayerWindow) 0.dp else 10.dp } else if (phoneLandscape) 8.dp else 0.dp
                    val expandedPlayerOffset = if (tabletNavigation) 0.dp else if (tabletContent) (-66).dp else if (phoneLandscape) (-54).dp else (-56).dp
                    // The trailing-item scaffold keeps the standard tab center while the
                    // horizontal rail paints at its shorter intrinsic height.
                    val collapsedPlayerOffset = if (tabletNavigation) 0.dp else if (phoneLandscape)
                        (HorizontalNavigationBarSurfaceHeight - NavigationBarSurfaceHeight) / 2
                    else 3.dp
                    val contentBreathingRoom = 8.dp
                    var compactTarget by remember { mutableStateOf(false) }
                    LaunchedEffect(tabletContent) { if (tabletContent) compactTarget = false }
                    // The spring at the end of a list needs a stable scroll range during a pull.
                    var deferBottomInset by remember { mutableStateOf(false) }
                    val listBottomProgress = remember { Animatable(0f) }
                    val compactProgressState = animateFloatAsState(
                        targetValue = if (compactTarget) 1f else 0f,
                        animationSpec = spring(dampingRatio = 0.86f, stiffness = 420f),
                        label = "navigationCompactProgress",
                    )

                    val density = LocalDensity.current
                    val rootReturnDecay = androidx.compose.animation.rememberSplineBasedDecay<Float>()
                    val rootReturnFling = androidx.compose.foundation.gestures.ScrollableDefaults.flingBehavior()
                    val compactDistancePx = with(density) { NavigationCompactDistance.toPx() }
                    val minimumScrollableRangePx = with(density) { 96.dp.toPx() }
                    val topFlingVelocityPx = with(density) { 400.dp.toPx() }
                    var listEdgePullPx by remember { mutableFloatStateOf(0f) }
                    var edgeCollapseHint by remember { mutableFloatStateOf(0f) }
                    var draggedToTop by remember { mutableStateOf(false) }
                    var gestureToggleLatched by remember { mutableStateOf(false) }
                    var touchGeneration by remember { mutableIntStateOf(0) }
                    var fingerDown by remember { mutableStateOf(false) }
                    var collapseStartHint by remember { mutableFloatStateOf(0f) }
                    LaunchedEffect(selectedTab, activeRoute) {
                        touchGeneration++
                        gestureToggleLatched = false
                        draggedToTop = false
                        fingerDown = false
                        listEdgePullPx = 0f
                        edgeCollapseHint = 0f
                        deferBottomInset = false
                    }
                    val animatedEdgeCollapseHint = animateFloatAsState(
                        targetValue = edgeCollapseHint,
                        animationSpec = spring(dampingRatio = 0.8f, stiffness = 3948f),
                        label = "edgeCollapseHint",
                    )
                    val sharedNavigationHint = remember(animatedEdgeCollapseHint) {
                        derivedStateOf {
                            if (compactTarget) collapseStartHint * (1f - compactProgressState.value.coerceIn(0f, 1f))
                            else animatedEdgeCollapseHint.value
                        }
                    }
                    fun setCompactFromGesture(collapsed: Boolean, reason: String): Boolean {
                        if (currentTabletNavigation || gestureToggleLatched || compactTarget == collapsed) return false
                        if (collapsed) collapseStartHint = maxOf(animatedEdgeCollapseHint.value, edgeCollapseHint)
                        if ((this@MainActivity.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) { android.util.Log.d("StarsNavEdge", "route=$activeRoute target=$collapsed reason=$reason top="+latestTabPageState.value.navigationAtPageTop()+" start="+latestTabPageState.value.canScrollBackward+" end="+latestTabPageState.value.canScrollForward+" list="+(latestTabPageState.value as? LazyListState)?.firstVisibleItemIndex+":"+(latestTabPageState.value as? LazyListState)?.firstVisibleItemScrollOffset) }
                        val scroll = latestTabPageState.value
                        deferBottomInset = scroll.canScrollBackward && !scroll.canScrollForward
                        compactTarget = collapsed
                        gestureToggleLatched = true
                        edgeCollapseHint = 0f
                        return true
                    }
                    fun expandAtTop(eligible: Boolean): Boolean =
                        eligible && latestTabPageState.value.navigationAtPageTop() &&
                            activePageScrollableRange() >= minimumScrollableRangePx && setCompactFromGesture(false, "top")

                    val appNavigationScrollConnection = remember(compactDistancePx, minimumScrollableRangePx, topFlingVelocityPx) {
                        object : NestedScrollConnection {
                            private var gestureActive = false
                            private var accumulatedScrollPx = 0f
                            private var activeGeneration = -1
                            private var flingGeneration = -1
                            private var preDeltaY = 0f
                            private var preAtTop = false
                            private var preAtBottom = false
                            private var flingTowardsTop = false

                            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                                // Native edge springs may consume the remainder before post-scroll.
                                // Retain the direction and actual edge at the start of this dispatch.
                                preDeltaY = available.y
                                preAtTop = latestTabPageState.value.navigationAtPageTop()
                                preAtBottom = !latestTabPageState.value.canScrollForward
                                return Offset.Zero
                            }

                            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                                val atTop = latestTabPageState.value.navigationAtPageTop()
                                val atEnd = !latestTabPageState.value.canScrollForward
                                val inputY = preDeltaY
                                preDeltaY = 0f
                                // A returning overscroll can report a negative remainder while
                                // the user is actually scrolling toward the top. Never toggle
                                // the bottom endpoint in that direction.
                                val bottomPull = if (atEnd && inputY <= 0f && consumed.y <= 0f) maxOf(-available.y,
                                    if (preAtBottom) -inputY else 0f, 0f) else 0f
                                val crossedTop = atTop && (consumed.y > 0f || (!preAtTop && inputY > 0f))
                                if (source == NestedScrollSource.UserInput) {
                                    if (available.y > 0f && !latestTabPageState.value.canScrollBackward) {
                                        listEdgePullPx = (listEdgePullPx + available.y).coerceAtLeast(0f)
                                    } else if (bottomPull > 0f) {
                                        listEdgePullPx = (listEdgePullPx - bottomPull).coerceAtMost(0f)
                                    }
                                }
                                if (activePageScrollableRange() < minimumScrollableRangePx) {
                                    return Offset.Zero
                                }

                                if (source != NestedScrollSource.UserInput) {
                                    if (expandAtTop(gestureActive && !fingerDown && activeGeneration == touchGeneration && crossedTop)) {
                                        accumulatedScrollPx = 0f
                                    }
                                    return Offset.Zero
                                }

                                if (!gestureActive || activeGeneration != touchGeneration) {
                                    gestureActive = true
                                    activeGeneration = touchGeneration
                                    gestureToggleLatched = false
                                    accumulatedScrollPx = 0f
                                    draggedToTop = false
                                }

                                if (crossedTop) {
                                    draggedToTop = true
                                    // Reaching the top during a slow drag is enough too; no
                                    // expansion happens while reversing in the middle of a page.
                                    if (expandAtTop(true)) accumulatedScrollPx = 0f
                                } else if (consumed.y < 0f) draggedToTop = false

                                if (bottomPull > 0f && compactTarget && setCompactFromGesture(false, "bottom")) {
                                    accumulatedScrollPx = 0f
                                } else if (!gestureToggleLatched && !compactTarget) {
                                    val scrollDelta = if (bottomPull > 0f) -consumed.y.coerceAtMost(0f) + bottomPull else -consumed.y
                                    accumulatedScrollPx = (accumulatedScrollPx + scrollDelta).coerceAtLeast(0f)
                                    edgeCollapseHint = (accumulatedScrollPx / compactDistancePx).coerceIn(0f, 1f)
                                    if (accumulatedScrollPx >= compactDistancePx && setCompactFromGesture(true, "scroll")) accumulatedScrollPx = 0f
                                } else if (!atEnd && compactTarget) {
                                    accumulatedScrollPx = 0f
                                }
                                return Offset.Zero
                            }

                            override suspend fun onPreFling(available: Velocity): Velocity {
                                flingGeneration = activeGeneration
                                flingTowardsTop = available.y > 0f
                                if (expandAtTop(gestureActive && draggedToTop && available.y >= topFlingVelocityPx)) {
                                    accumulatedScrollPx = 0f
                                }
                                return Velocity.Zero
                            }

                            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                                if (fingerDown || flingGeneration != touchGeneration) return Velocity.Zero
                                // A fast fling can cross the edge after the last post-scroll callback.
                                if (gestureActive && flingTowardsTop) expandAtTop(true)
                                flingTowardsTop = false
                                gestureActive = false
                                gestureToggleLatched = false
                                accumulatedScrollPx = 0f
                                draggedToTop = false
                                listEdgePullPx = 0f
                                edgeCollapseHint = 0f
                                return Velocity.Zero
                            }
                        }
                    }
                    val topFlingGesture = Modifier.pointerInput(latestTabPageState) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                            touchGeneration++
                            val thisTouch = touchGeneration
                            fingerDown = true
                            gestureToggleLatched = false
                            draggedToTop = false
                            val startedAtTop = latestTabPageState.value.navigationAtPageTop()

                            val velocity = VelocityTracker()
                            velocity.addPosition(down.uptimeMillis, down.position)
                            try {
                                while (true) {
                                    val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    velocity.addPosition(change.uptimeMillis, change.position)
                                    if (!change.pressed) {
                                        val displacement = change.position - down.position
                                        val vertical = kotlin.math.abs(displacement.y) > kotlin.math.abs(displacement.x)
                                        expandAtTop((draggedToTop || startedAtTop) && vertical &&
                                            displacement.y > viewConfiguration.touchSlop && velocity.calculateVelocity().y >= topFlingVelocityPx)
                                        break
                                    }
                                }
                            } finally {
                                if (touchGeneration == thisTouch) fingerDown = false
                            }
                        }
                    }
                    // Match the All Songs page: reverse an edge pull immediately if the
                    // finger changes direction, even before the native spring yields a delta.
                    val reverseEdgeGesture = Modifier.pointerInput(latestTabPageState) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                                val change = event.changes.firstOrNull { it.pressed } ?: continue
                                val delta = change.position.y - change.previousPosition.y
                                val pull = listEdgePullPx
                                val atPulledEdge = (pull > 0f && !latestTabPageState.value.canScrollBackward) ||
                                    (pull < 0f && !latestTabPageState.value.canScrollForward)
                                if (atPulledEdge && pull * delta < 0f) {
                                    val remaining = pull + delta
                                    listEdgePullPx = if (pull * remaining <= 0f) 0f else remaining
                                }
                            }
                        }
                    }
                    val navigationCollapseGesture = topFlingGesture.then(reverseEdgeGesture)
                        .nestedScroll(appNavigationScrollConnection)
                    var songs by remember { mutableStateOf<List<DeviceSong>>(emptyList()) }
                    var mediaLibraryRevision by remember { mutableIntStateOf(0) }
                    var mediaSnapshotRevision by remember { mutableIntStateOf(0) }
                    val queue by playback.queueState
                    val currentSong by remember { derivedStateOf { playback.queue.current } }
                    val playbackAudioQuality by rememberPlaybackAudioQuality(currentSong, mediaSnapshotRevision)
                    var playbackAudioDetails by remember(currentSong?.id) { mutableStateOf<SourceAudioFormat?>(null) }
                    var playerPane by remember { mutableStateOf(PlayerPaneState()) }
                    val queueOpen by remember { derivedStateOf { playerPane.open == PlayerPane.Queue } }
                    var lyricsResult by remember {
                        mutableStateOf<Pair<Long, NativeLyricsView.PreparedSong?>?>(null)
                    }
                    val lyricsRequested by remember { derivedStateOf { playerPane.open == PlayerPane.Lyrics } }
                    // The selected mode survives tracks without lyrics; the visible pane
                    // can close while the user's selection stays on.
                    val lyricsOpen by remember { derivedStateOf {
                        playerPane.showsLyrics(currentSong != null, lyricsResult?.second != null)
                    } }
                    val panelDisplaysLyrics by remember { derivedStateOf { playerPane.displayed == PlayerPane.Lyrics } }
                    fun closePlayerPane() { playerPane = playerPane.close() }
                    fun togglePlayerPane(pane: PlayerPane) { playerPane = playerPane.toggle(pane) }
                    var lyricsControlsCollapsed by remember(lyricsOpen, currentSong?.id) { mutableStateOf(false) }
                    var lyricsBrowsing by remember(lyricsOpen, currentSong?.id) { mutableStateOf(false) }
                    var lyricsControlTouch by remember { mutableLongStateOf(0L) }
                    var playerMenuOpen by remember { mutableStateOf(false) }
                    var lyricControlHolds by remember { mutableStateOf(LyricControlHolds()) }
                    val lyricPointerHold = remember { Any() }
                    val reportLyricControlInteraction: (Any, Boolean) -> Unit = remember {
                        { token, active -> lyricControlHolds = lyricControlHolds.set(token, active) }
                    }
                    var lyricScrubPosition by remember(currentSong?.id, lyricsOpen) { mutableStateOf<Long?>(null) }

                    var queueDragging by remember { mutableStateOf(false) }
                    val isPlaying = playback.isPlaying
                    var miniNextClicks by remember { mutableIntStateOf(0) }
                    var previousClicks by remember { mutableIntStateOf(0) }
                    val miniNextPhase = remember { Animatable(1f) }
                    val previousPhase = remember { Animatable(1f) }
                    val miniPlayScale = remember { Animatable(1f) }
                    var miniPlayAnimationReady by remember { mutableStateOf(false) }
                    LaunchedEffect(isPlaying) {
                        if (miniPlayAnimationReady) {
                            miniPlayScale.animateTo(0.3f, tween(60, easing = androidx.compose.animation.core.EaseOutQuad))
                            miniPlayScale.animateTo(1f, tween(220, easing = androidx.compose.animation.core.EaseOutQuad))
                        } else miniPlayAnimationReady = true
                    }
                    LaunchedEffect(miniNextClicks) {
                        if (miniNextClicks > 0) {
                            miniNextPhase.snapTo(0f)
                            miniNextPhase.animateTo(1f, tween(520, easing = androidx.compose.animation.core.LinearEasing))
                        }
                    }
                    LaunchedEffect(previousClicks) {
                        if (previousClicks > 0) {
                            previousPhase.snapTo(0f)
                            previousPhase.animateTo(1f, tween(520, easing = androidx.compose.animation.core.LinearEasing))
                        }
                    }
                    val playerPrepared = playback.prepared
                    // A seek can briefly buffer, but must not reopen folded controls.
                    val lyricsPlaying = isPlaying
                    var isPlayerExpanded by remember { mutableStateOf(false) }
                    val miniHorizontalProgress = remember { Animatable(if (compactTarget) 1f else 0f) }
                    val miniVerticalProgress = remember { Animatable(if (compactTarget) 1f else 0f) }
                    LaunchedEffect(compactTarget) {
                        val target = if (compactTarget) 1f else 0f
                            fun accessorySpring(damping: Float, response: Float) = spring<Float>(
                                dampingRatio = damping,
                                stiffness = (2.0 * Math.PI / response).let { (it * it).toFloat() },
                            )
                            val intermediate = if (compactTarget) accessorySpring(0.72f, 0.36f) else accessorySpring(0.72f, 0.30f)
                            val final = if (compactTarget) accessorySpring(0.76f, 0.42f) else accessorySpring(0.72f, 0.36f)
                            coroutineScope {
                                if (compactTarget) launch { miniHorizontalProgress.animateTo(target, intermediate) }
                                else launch { miniVerticalProgress.animateTo(target, intermediate) }
                                delay(50)
                                launch { miniHorizontalProgress.animateTo(target, final) }
                                launch { miniVerticalProgress.animateTo(target, final) }
                            }
                    }
                    val pausedArtworkFraction by animateFloatAsState(
                        targetValue = if (isPlaying) 0f else 1f,
                        animationSpec = when {
                            !isPlayerExpanded -> androidx.compose.animation.core.snap()
                            isPlaying -> spring(dampingRatio = 0.65f, stiffness = 150f, visibilityThreshold = 0.001f)
                            else -> tween(480, easing = androidx.compose.animation.core.CubicBezierEasing(0.25f, 1f, 0.5f, 1f))
                        },
                        label = "playbackArtworkFraction",
                    )
                    val playbackArtworkScale = 1f - 0.25f * pausedArtworkFraction
                    val playerExpansion = remember { Animatable(0f) }
                    val playerHasExtent by remember(playerExpansion) { derivedStateOf { playerExpansion.value > 0f } }
                    val playerChromeCollapsed by remember(playerExpansion) { derivedStateOf { playerExpansion.value < .5f } }
                    val playerAtRest by remember(playerExpansion) { derivedStateOf { playerExpansion.value == 0f } }
                    var playerDragOffsetPx by remember { mutableFloatStateOf(0f) }
                    var playerDragging by remember { mutableStateOf(false) }
                    var isPlayerClosing by remember { mutableStateOf(false) }
                    val lyricsVisible = isPlayerExpanded && lyricsOpen
                    DisposableEffect(phoneLandscape) {
                        val controller = WindowCompat.getInsetsController(window, window.decorView)
                        // Phone landscape is full bleed in both navigation and playback.
                        if (phoneLandscape) controller.hide(WindowInsetsCompat.Type.statusBars())
                        onDispose {
                            if (phoneLandscape) controller.show(WindowInsetsCompat.Type.statusBars())
                        }
                    }
                    val keepLyricScreenOn = lyricsVisible && !isPlayerClosing
                    val lyricScreen = LocalView.current
                    PreferLyricPlaybackFrameRate(window, lyricScreen,
                        keepLyricScreenOn && lyricsResult?.second?.isTimed == true &&
                            (lyricsPlaying || playback.player?.playWhenReady == true))
                    DisposableEffect(keepLyricScreenOn, lyricScreen) {
                        val previous = lyricScreen.keepScreenOn
                        if (keepLyricScreenOn) lyricScreen.keepScreenOn = true
                        onDispose { if (keepLyricScreenOn) lyricScreen.keepScreenOn = previous }
                    }
                    var closingHasRebound by remember { mutableStateOf(false) }
                    var closingStartProgress by remember { mutableFloatStateOf(1f) }
                    val playerClosingTop = remember { Animatable(1f) }
                    val playerRebound = remember { Animatable(0f) }

                    val playerScope = rememberCoroutineScope()
                    val playerOpenSpring = PlayerSheetReturnSpring
                    var playerReturnJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
                    fun returnPlayerToTop() {
                        playerReturnJob?.cancel()
                        playerReturnJob = playerScope.launch {
                            Animatable(playerDragOffsetPx).animateTo(0f, playerOpenSpring) {
                                playerDragOffsetPx = value.coerceAtLeast(0f)
                            }
                        }
                    }
                    fun openPlayer() {
                        if (isPlayerExpanded || isPlayerClosing) return
                        searchFocusIntent = searchFocusIntent.cancel()
                        searchReselectFrom = null
                        isPlayerExpanded = true
                        playerScope.launch { playerExpansion.animateTo(1f, playerOpenSpring) }
                    }
                    LaunchedEffect(mediaOpenRequest, currentSong?.id, isPlayerClosing) {
                        if (mediaOpenRequest > 0 && currentSong != null && !isPlayerClosing) {
                            mediaOpenRequest = 0
                            openPlayer()
                        }
                    }
                    fun closePlayer(fastDown: Boolean = false, afterClose: () -> Unit = {}) {
                        if (!isPlayerExpanded || isPlayerClosing) return
                        playbackAudioDetails = null
                        closingStartProgress = playerExpansion.value.coerceIn(0f, 1f)
                        closingHasRebound = fastDown
                        isPlayerClosing = true
                        playerScope.launch {
                            playerClosingTop.snapTo(1f)
                            playerRebound.snapTo(0f)
                            if (!fastDown && playerDragOffsetPx > 0f) {
                                // A committed slow pull already disables interaction. Apply
                                // the new shell state at an effectively identical pose and
                                // let that frame commit before the springs start moving.
                                if (playerExpansion.value >= 1f) playerExpansion.snapTo(.9999f)
                                withFrameNanos { }
                            }
                            coroutineScope {
                                launch {
                                    playerExpansion.animateTo(0f, spring(dampingRatio = 1f, stiffness = 300f, visibilityThreshold = 0.005f))
                                }
                                launch {
                                    playerClosingTop.animateTo(0f, PlayerSheetCloseSpring)
                                }
                                if (fastDown) launch {
                                    fun closingFraction() = if (closingStartProgress > 0f)
                                        1f - playerExpansion.value / closingStartProgress else 1f
                                    snapshotFlow { closingFraction() }.first { it >= 0.6f }
                                    val descent = launch {
                                        playerRebound.animateTo(0.2f, spring(dampingRatio = 0.8f, stiffness = 300f))
                                    }
                                    snapshotFlow { closingFraction() }.first { it >= 0.9f }
                                    descent.cancel()
                                    playerRebound.animateTo(0f, spring(dampingRatio = 0.8f, stiffness = 300f, visibilityThreshold = 0.005f))
                                }
                            }
                            // Collapse the player, not the selected panel. The same song's
                            // lyrics are restored with its current playback position on reopen.
                            isPlayerExpanded = false
                            lyricsBrowsing = false
                            lyricScrubPosition = null
                            if (queue.order.isEmpty() && queueOpen) closePlayerPane()
                            isPlayerClosing = false
                            closingHasRebound = false
                            playerClosingTop.snapTo(1f)
                            playerDragOffsetPx = 0f
                            afterClose()
                        }
                    }
                    BackHandler(enabled = playerOwnsSystemBack(isPlayerExpanded, isPlayerClosing)) {
                        when {
                            isPlayerClosing -> Unit
                            queueOpen || lyricsOpen -> closePlayerPane()
                            else -> closePlayer()
                        }
                    }
                    val mediaPlayer = playback.playerState
                    val uiLifecycle = LocalLifecycleOwner.current.lifecycle
                    var playbackPositionMs by remember { mutableLongStateOf(0L) }
                    LaunchedEffect(uiLifecycle, mediaPlayer.value, playerPrepared, isPlaying,
                        isPlayerExpanded, playback.externalSeekRevision) {
                        uiLifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                            playbackPositionMs = playback.positionMs
                            if (isPlayerExpanded && playerPrepared && isPlaying) {
                                // Mini-player and paused/background playback don't need a UI ticker.
                                while (true) {
                                    delay(PlaybackSampleMillis.toLong())
                                    playbackPositionMs = playback.positionMs
                                }
                            }
                        }
                    }
                    val context = LocalContext.current
                    val preferredLyricsLanguage = stringResource(R.string.lyric_translation_language_tag)
                    val artworkDisplay = rememberArtworkDisplaySettings(context, libraryPreferences, uiLifecycle, songs, mediaSnapshotRevision)
                    val fullScreenArtworkMode = artworkDisplay.fullScreenMode
                    val dynamicArtworkEnabled = artworkDisplay.dynamicEnabled
                    val localCoverIndex = artworkDisplay.index
                    val artistCoverSource: (String) -> android.net.Uri? = remember(localCoverIndex) {
                        { route -> localCoverIndex.artistUri(route) }
                    }
                    var likedArtistRoutes by remember(libraryPreferences) {
                        mutableStateOf(libraryPreferences.getStringSet("liked_artist_routes", emptySet()).orEmpty().toSet())
                    }
                    var pinnedArtistRoutes by remember(libraryPreferences) {
                        mutableStateOf(libraryPreferences.getStringSet("pinned_artist_routes", emptySet()).orEmpty().toSet())
                    }
                    var reducedArtistRoutes by remember(libraryPreferences) {
                        mutableStateOf(libraryPreferences.getStringSet("reduced_artist_routes", emptySet()).orEmpty().toSet())
                    }
                    var likedAlbumRoutes by remember(libraryPreferences) {
                        mutableStateOf(libraryPreferences.getStringSet("liked_album_routes", emptySet()).orEmpty().toSet())
                    }
                    var pinnedAlbumRoutes by remember(libraryPreferences) {
                        mutableStateOf(libraryPreferences.getStringSet("pinned_album_routes", emptySet()).orEmpty().toSet())
                    }
                    var reducedAlbumRoutes by remember(libraryPreferences) {
                        mutableStateOf(libraryPreferences.getStringSet("reduced_album_routes", emptySet()).orEmpty().toSet())
                    }
                    val artistAlbumDisplays = remember { mutableStateMapOf<String, ArtistAlbumDisplay>() }
                    fun artistAlbumDisplay(route: String): ArtistAlbumDisplay = artistAlbumDisplays[route]
                        ?: ArtistAlbumDisplay.decode(libraryPreferences.getString("artist_albums:" + route, null))
                    fun toggleArtistFavorite(route: String) {
                        likedArtistRoutes = if (route in likedArtistRoutes) likedArtistRoutes - route else likedArtistRoutes + route
                        libraryPreferences.edit { putStringSet("liked_artist_routes", likedArtistRoutes) }
                    }
                    var savedSongs by remember(libraryPreferences) {
                        mutableStateOf(SavedSongs.decode(libraryPreferences.getString("song_ids", null)))
                    }
                    var libraryAddedTimes by remember(libraryPreferences) {
                        mutableStateOf(decodeLibraryAddedTimes(libraryPreferences.getString("library_added_times", null)))
                    }
                    var librarySongOptions by remember(libraryPreferences) {
                        val defaults = LibrarySongOptions()
                        mutableStateOf(LibrarySongOptions(
                            linkPlaylists = libraryPreferences.getBoolean("library_link_playlist_songs", defaults.linkPlaylists),
                            linkFavorites = libraryPreferences.getBoolean("library_link_favorite_songs", defaults.linkFavorites),
                        ))
                    }
                    var librarySync by remember(libraryPreferences) {
                        fun ids(key: String) = libraryPreferences.getStringSet(key, emptySet()).orEmpty()
                            .mapNotNull(String::toLongOrNull).toSet()
                        val sync = libraryPreferences.getBoolean("library_sync_enabled", false)
                        mutableStateOf(if (sync) LibrarySync(true, ids("library_sync_seen")) else LibrarySync())
                    }
                    fun applyLibraryUpdate(update: LibrarySyncUpdate) {
                        val syncChanged = update.sync != librarySync
                        val songsChanged = update.saved != savedSongs
                        if (!syncChanged && !songsChanged) return
                        libraryPreferences.edit {
                            if (songsChanged) {
                                val updatedTimes = updatedLibraryAddedTimes(libraryAddedTimes, savedSongs, update.saved, System.currentTimeMillis())
                                putString("song_ids", update.saved.encode())
                                putString("library_added_times", encodeLibraryAddedTimes(updatedTimes))
                                libraryAddedTimes = updatedTimes
                            }
                            if (syncChanged) {
                                putBoolean("library_sync_enabled", update.sync.enabled)
                                remove("library_sync_imported") // Retire the legacy deletion ownership list.
                                if (update.sync.enabled)
                                    putStringSet("library_sync_seen", update.sync.seen.mapTo(hashSetOf(), Long::toString))
                                else remove("library_sync_seen")
                            }
                        }
                        savedSongs = update.saved
                        librarySync = update.sync
                    }
                    fun addExplicitLibrarySongs(ids: List<Long>) {
                        applyLibraryUpdate(LibrarySyncUpdate(librarySync, savedSongs.addAll(ids)))
                    }
                    fun mediaIds(snapshot: List<DeviceSong>): List<Long> =
                        snapshot.sortedBy(DeviceSong::dateAdded).map(DeviceSong::id)
                    DisposableEffect(playback) {
                        val addFavorite: (Long) -> Unit = { id ->
                            if (librarySongOptions.linkFavorites) addExplicitLibrarySongs(listOf(id))
                        }
                        playback.onSongFavorited = addFavorite
                        onDispose { if (playback.onSongFavorited === addFavorite) playback.onSongFavorited = null }
                    }
                    var localProfileName by remember(libraryPreferences) {
                        mutableStateOf(libraryPreferences.getString("profile_display_name", "").orEmpty())
                    }
                    val libraryRootEditor = remember(libraryPreferences) {
                        val saved = libraryPreferences.getStringSet("hidden_category_routes", emptySet()).orEmpty()
                        val initial = if (libraryPreferences.getBoolean("extra_library_entries_configured", false)) {
                            saved.toSet()
                        } else saved + LibraryCategory.mobileEntries.filterNot(LibraryCategory::defaultVisible).map(LibraryCategory::route)
                        LibraryRootEditorState(initial, readLibraryEntryOrder(libraryPreferences.getString("library_entry_order", null)))
                    }
                    androidx.activity.compose.BackHandler(selectedTab == "library" && activeRoute == "library" && libraryRootEditor.editing) {
                        libraryRootEditor.cancelEditing()
                    }
                    LaunchedEffect(selectedTab, activeRoute) {
                        if (selectedTab != "library" || activeRoute != "library") libraryRootEditor.cancelEditing()
                    }
                    var savedRecommendations by remember(libraryPreferences) {
                        mutableStateOf(decodeSavedRecommendations(libraryPreferences.getString("saved_recommendations", null)))
                    }
                    fun updateRecommendations(next: List<SavedRecommendation>) {
                        if (next == savedRecommendations) return
                        savedRecommendations = next
                        libraryPreferences.edit { putString("saved_recommendations", encodeSavedRecommendations(next)) }
                    }
                    var localPlaylists by remember(libraryPreferences) {
                        mutableStateOf(decodeLocalPlaylists(libraryPreferences.getString("local_playlists", null)))
                    }
                    var localPlaylistFolders by remember(libraryPreferences) {
                        mutableStateOf(decodePlaylistFolders(libraryPreferences.getString("local_playlist_folders", null)))
                    }
                    var localPlaylistFavorites by remember(libraryPreferences) {
                        mutableStateOf(libraryPreferences.getStringSet("local_playlist_favorites", emptySet()).orEmpty().toSet())
                    }
                    var playlistRevision by remember { mutableIntStateOf(0) }
                    var firstPlaylistArtworkName by remember { mutableStateOf<String?>(null) }
                    var playlistDetailPanel by remember { mutableStateOf<String?>(null) }
                    var songPlaylistTarget by remember { mutableStateOf<DeviceSong?>(null) }
                    var songLyricsTarget by remember { mutableStateOf<DeviceSong?>(null) }
                    var playlistSuggestionPage by remember(activeRoute) { mutableIntStateOf(0) }
                    val playlistEditAnchor = rememberGlasmioMenuAnchorState()
                    LaunchedEffect(selectedTab, activeRoute) {
                        if (selectedTab != "library" || playlistNameForRoute(activeRoute) != firstPlaylistArtworkName) firstPlaylistArtworkName = null
                        playlistDetailPanel = null
                    }
                    fun playlistKey(name: String) = encodeLocalPlaylists(listOf(name))
                    fun playlistTrackIds(name: String) =
                        decodePlaylistTracks(libraryPreferences.getString("playlist_tracks:" + playlistKey(name), null))
                    fun changePlaylistTracks(name: String, ids: List<Long>) {
                        val previous = playlistTrackIds(name)
                        if (ids == previous) return
                        val key = playlistKey(name)
                        if (previous.isEmpty() && ids.isNotEmpty() && playlistNameForRoute(activeRoute) == name &&
                            libraryPreferences.getString("cover:" + key, null) == null) {
                            firstPlaylistArtworkName = name
                        }
                        libraryPreferences.edit {
                            putString("playlist_tracks:" + key, ids.joinToString(","))
                            putLong("playlist_updated:" + key, System.currentTimeMillis())
                        }
                        playlistRevision++
                        if (librarySongOptions.linkPlaylists) {
                            val added = ids - previous.toSet()
                            if (added.isNotEmpty()) addExplicitLibrarySongs(added)
                        }
                    }
                    fun discoveryPlaylistName(source: String): String? = localPlaylists.firstOrNull {
                        libraryPreferences.getString("playlist_discovery_source:" + playlistKey(it), null) == source
                    }
                    fun saveDiscoveryPlaylist(source: String, title: String, ids: List<Long>, legacy: SavedRecommendation? = null) {
                        if (ids.isEmpty()) return
                        val existing = discoveryPlaylistName(source)
                        val name = existing ?: uniqueDiscoveryPlaylistName(title, localPlaylists)
                        val key = playlistKey(name)
                        val now = System.currentTimeMillis()
                        if (existing == null) {
                            val names = listOf(name) + localPlaylists
                            val favorites = if (legacy?.favorite == true) localPlaylistFavorites + name else localPlaylistFavorites
                            libraryPreferences.edit {
                                putString("local_playlists", encodeLocalPlaylists(names))
                                putStringSet("local_playlist_favorites", favorites)
                                putString("playlist_discovery_source:" + key, source)
                                putString("playlist_tracks:" + key, ids.distinct().joinToString(","))
                                putLong("playlist_created:" + key, legacy?.added ?: now)
                                putLong("playlist_updated:" + key, legacy?.updated ?: now)
                                putLong("playlist_played:" + key, legacy?.lastPlayed ?: 0)
                            }
                            localPlaylists = names
                            localPlaylistFavorites = favorites
                            playlistRevision++
                        } else {
                            // An updated recommendation can add new songs, but never remove a user's edits.
                            changePlaylistTracks(name, appendPlaylistTracks(playlistTrackIds(name), ids))
                        }
                        addExplicitLibrarySongs(ids)
                    }
                    LaunchedEffect(libraryPreferences) {
                        // Preserve any collections saved by the preceding version as ordinary playlists.
                        val oldBrowse = savedRecommendations.filterNot { isHomeRecommendationRoute(it.source) }
                        if (oldBrowse.isNotEmpty()) {
                            oldBrowse.asReversed().forEach { record ->
                                saveDiscoveryPlaylist(record.source, record.title, record.tracks, record)
                            }
                            updateRecommendations(savedRecommendations.filter { isHomeRecommendationRoute(it.source) })
                        }
                    }
                    fun playlistTrackOrder(name: String) = PlaylistTrackOrder.decode(
                        libraryPreferences.getString("playlist_track_order:" + playlistKey(name), null))
                    var favoritePlaylistLiked by remember(libraryPreferences) {
                        mutableStateOf(libraryPreferences.getBoolean("favorite_playlist_liked", false))
                    }
                    var favoritePlaylistPinned by remember(libraryPreferences) {
                        mutableStateOf(libraryPreferences.getBoolean("favorite_playlist_pinned", false))
                    }
                    var favoritePlaylistParent by remember(libraryPreferences) {
                        mutableStateOf(libraryPreferences.getString("favorite_playlist_parent", null)
                            ?.takeIf { id -> localPlaylistFolders.any { it.id == id } })
                    }
                    val favoritePlaylistTitle = stringResource(R.string.favorite_songs_playlist)
                    val favoritePlaylistCreated = playback.favoritePlaylistCreatedAt
                    val favoritePlaylistUpdated by rememberUpdatedState(playback.favoritePlaylistUpdatedAt)
                    var favoritePlaylistOrder by remember(libraryPreferences) {
                        mutableStateOf(PlaylistTrackOrder.decode(libraryPreferences.getString("favorite_playlist_order", null)))
                    }
                    val playlistTemplateSongs = remember(songs) { songs.associateBy(DeviceSong::id) }
                    val playlistEntries = remember(libraryPreferences, localPlaylists, localPlaylistFolders, localPlaylistFavorites, playlistRevision, playlistTemplateSongs,
                        favoritePlaylistTitle, favoritePlaylistCreated, favoritePlaylistUpdated, favoritePlaylistLiked, favoritePlaylistPinned, favoritePlaylistParent) {
                        listOfNotNull(favoritePlaylistCreated.takeIf { it > 0L }?.let {
                            LocalPlaylistEntry(favoritePlaylistTitle, favoritePlaylistParent, added = it, updated = favoritePlaylistUpdated,
                                favorite = favoritePlaylistLiked, pinned = favoritePlaylistPinned, systemFavorite = true)
                        }) +
                        localPlaylistFolders.map { folder ->
                            LocalPlaylistEntry(folder.name, folder.parent, folder.id, added = folder.created)
                        } + localPlaylists.map { name ->
                            val key = encodeLocalPlaylists(listOf(name))
                            val created = libraryPreferences.getLong("playlist_created:" + key, 0L)
                            LocalPlaylistEntry(
                                name, parent = libraryPreferences.getString("playlist_parent:" + key, null),
                                added = created, updated = libraryPreferences.getLong("playlist_updated:" + key, created),
                                lastPlayed = libraryPreferences.getLong("playlist_played:" + key, 0L),
                                favorite = name in localPlaylistFavorites,
                                pinned = libraryPreferences.getBoolean("playlist_pinned:" + key, false),
                                artworkTemplate = playlistCoverTemplate(localPlaylistRoute(name), name,
                                    playlistTrackIds(name).mapNotNull { playlistTemplateSongs[it]?.genre },
                                    libraryPreferences.getString("playlist_discovery_source:" + key, null)),
                            )
                        }
                    }
                    val playlistEntriesState by rememberUpdatedState(playlistEntries)
                    var toolbarPanel by rememberSaveable { mutableStateOf<RootToolbarPanel?>(null) }
                    val playlistSheetAnchor = rememberGlasmioMenuAnchorState()
                    val extraLibraryFilters = remember { mutableStateMapOf<LibraryCategory, LibraryFilter>() }
                    val extraLibrarySorts = remember { mutableStateMapOf<LibraryCategory, LibrarySortOrder>() }
                    val playlistFolderViews = remember { mutableStateMapOf<String, PlaylistFolderView>() }
                    val libraryRootEntries by rememberUpdatedState(libraryRootEditor.order.filterNot { it.route in libraryRootEditor.hidden })
                    val libraryNewestFirst = remember(savedSongs, songs) { savedSongs.available(songs) }
                    val libraryLocale = java.util.Locale.forLanguageTag(androidx.compose.ui.text.intl.Locale.current.toLanguageTag())
                    val favoriteTrackIds = playback.favoriteTrackIds
                    val favoritePlaylistTracks by rememberUpdatedState(remember(favoriteTrackIds, songs, favoritePlaylistOrder, libraryLocale) {
                        val byId = songs.associateBy(DeviceSong::id)
                        playlistTracksInOrder(favoriteTrackIds.mapNotNull(byId::get), favoritePlaylistOrder, libraryLocale)
                    })
                    val songSections = remember(libraryNewestFirst, libraryLocale) {
                        librarySongSections(libraryNewestFirst, libraryLocale)
                    }
                    val libraryPlaybackOrder = remember(songSections) { songSections.flatMap { it.songs } }

                    // Reselecting Search from a descendant is a normal pop first.
                    // Wait for the real navigation transition to settle before
                    // morphing the field or asking the keyboard to appear.
                    LaunchedEffect(searchReselectFrom, selectedTab, activeRoute, isPlayerExpanded, isPlayerClosing) {
                        if (searchReselectFrom == null) return@LaunchedEffect
                        if (selectedTab != "search" || activeRoute != "search" || isPlayerExpanded || isPlayerClosing) {
                            searchReselectFrom = null
                            return@LaunchedEffect
                        }
                        snapshotFlow { searchMotion.frame.value }.first { frame ->
                            frame.toEntryKey == "search" &&
                                frame.phase == io.github.neoruaa.glasmio.scaffold.GlasmioNavigationPhase.Idle
                        }
                        if (selectedTab == "search" && activeRoute == "search" && !isPlayerExpanded && !isPlayerClosing) {
                            searchReselectFrom = null
                            openSearch()
                        }
                    }
                    // The player covers Search; it is not a Search navigation event.
                    val searchOnScreen = selectedTab == "search" && searchActive
                    val searchFieldMotion = rememberSearchFieldProgress(searchActive, selectedTab == "search")
                    val searchMotionVisible by remember(searchFieldMotion) { derivedStateOf { searchFieldMotion.value > .002f } }
                    // Only an explicit close triggers the field morph. A push keeps the
                    // whole search entry (including its glass) mounted as the outgoing page.
                    val searchPresent = searchOnScreen || (searchMotionVisible && selectedTab == "search")
                    val currentSearchPresent by rememberUpdatedState(searchPresent)
                    val searchDataRetained = searchActive || searchReturnToResults || searchPresent
                    val currentSearchInteractive by rememberUpdatedState(
                        searchOnScreen && searchBackStack.lastOrNull() == "search" && searchReselectFrom == null &&
                            !isPlayerExpanded && !isPlayerClosing,
                    )
                    val libraryRootVisible = selectedTab == "library" && activeRoute == "library" &&
                        !isPlayerExpanded && !isPlayerClosing
                    val searchPreferences = remember(context.applicationContext) {
                        context.applicationContext.getSharedPreferences("stars_player_search", Context.MODE_PRIVATE)
                    }
                    var searchHistory by remember(searchPreferences) {
                        mutableStateOf(runCatching {
                            val values = org.json.JSONArray(searchPreferences.getString("recent_items", "[]") ?: "[]")
                            List(minOf(values.length(), 20)) { values.optString(it) }.filter { it.isNotBlank() }.distinct()
                        }.getOrDefault(emptyList()))
                    }
                    val recordSearch: (HubSearchHit) -> Unit = { hit ->
                        val next = rememberSearchHit(searchHistory, hit)
                        if (next != searchHistory) {
                            searchHistory = next
                            searchPreferences.edit { remove("recent_terms"); putString("recent_items", org.json.JSONArray(next).toString()) }
                        }
                    }
                    val emptyHub = remember { HubCatalog(emptyList()) }
                    val indexedHub by produceState(emptyHub, songs, hasAudioPermission) {
                        value = if (hasAudioPermission && songs.isNotEmpty()) {
                            withContext(Dispatchers.Default) { HubCatalog(songs) }
                        } else emptyHub
                    }
                    val hubCatalog = if (hasAudioPermission) indexedHub else emptyHub
                    var initialNavigationContentReady by remember { mutableStateOf(false) }
                    // Android's full-display metric measures the actual completed first
                    // content handoff, not the launch Activity's initial placeholder frame.
                    androidx.activity.compose.ReportDrawnWhen {
                        initialNavigationContentReady && bottomControlsReady && !playback.isRestoringSession
                    }
                    val preparedSearchGenreArt by produceState<PreparedSearchGenreArt?>(null, hubCatalog.searchGenreSlots, hasAudioPermission) {
                        val slots = hubCatalog.searchGenreSlots
                        if (!hasAudioPermission) {
                            value = null
                            return@produceState
                        }
                        if (slots.isEmpty()) {
                            value = prepareSearchGenreArt(context, slots)
                            return@produceState
                        }
                        // Speculative Search thumbnails must not compete with the first
                        // visible page or continuous scrolling. Actual Search entry still
                        // starts immediately; only an idle, hidden Search gets the delay.
                        uiLifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                            snapshotFlow {
                                when {
                                    isPlayerExpanded || isPlayerClosing -> 0
                                    selectedTab == "search" -> 2
                                    initialNavigationContentReady && !latestTabPageState.value.isScrollInProgress -> 1
                                    else -> 0
                                }
                            }.collectLatest { priority ->
                                if (priority == 0 || value?.slots == slots) return@collectLatest
                                if (priority == 1) delay(350)
                                value = prepareSearchGenreArt(context, slots)
                            }
                        }
                    }
                    val currentPreparedGenreArt by rememberUpdatedState(preparedSearchGenreArt?.takeIf { it.slots == hubCatalog.searchGenreSlots })
                    val currentSearchGenreReady by rememberUpdatedState(hubCatalog.searchGenreSlots.isEmpty() || preparedSearchGenreArt?.slots == hubCatalog.searchGenreSlots)
                    val songMenuOrigin = songMenuPage(activeRoute,
                        libraryContext = selectedTab == "library" || (selectedTab == "search" && searchInLibrary))
                    val resolveSongMenu = remember(hubCatalog, activeRoute, songMenuOrigin) {
                        { song: DeviceSong -> hubCatalog.songMenuDestinations(song, activeRoute, songMenuOrigin) }
                    }
                    // Mini-player/queue menus are not menus of the underlying list.
                    val resolveBackgroundPlayerMenu = remember(hubCatalog, activeRoute) {
                        { song: DeviceSong -> hubCatalog.songMenuDestinations(song, activeRoute, SongMenuPage.ExternalList) }
                    }
                    val resolvePlaybackMenu = remember(hubCatalog) {
                        { song: DeviceSong -> hubCatalog.playerArtistMenuDestinations(song) }
                    }
                    val albumEntryTags = remember { android.util.LruCache<Pair<String, String>, AlbumDetailMetadata>(128) }
                    val albumEntrySurfaces = remember { android.util.LruCache<Pair<String, String>, Color>(128) }
                    val albumMotionSurfaces = remember { mutableStateMapOf<Pair<String, String>, Color>() }
                    var pendingAlbumPush by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
                    val albumScope = rememberCoroutineScope()
                    LaunchedEffect(selectedTab, activeRoute) {
                        // If the user leaves while an uncached album is being prepared, don't open it later.
                        pendingAlbumPush?.cancel()
                        pendingAlbumPush = null
                    }
                    fun pushHubRoute(
                        tab: String,
                        stack: MutableList<String>,
                        route: String,
                        beforePush: () -> Unit = {},
                    ) {
                        val centered = albumMotion.consumeCenteredRequest(route)
                        val source = stack.lastOrNull() ?: return
                        if (selectedTab != tab || source == route || LibraryCategory.byRoute[route]?.available == false) return
                        if ((isHomeRecommendationRoute(route) || isLibraryRecommendationRoute(route) || HubShelf.byRoute[route] in browseChartShelves) && !albumMotion.canPlayEntrance(route)) albumMotion.discardOrigin(route)
                        pendingAlbumPush?.cancel()
                        pendingAlbumPush = null
                        val album = if (isAlbumRoute(route)) hubCatalog.groups[albumContentRoute(route)] else null
                        if (album == null) {
                            val avatar = if (isFullArtistDetail(route)) {
                                artistCoverSource(route)
                            } else null
                            val commit = { albumMotion.setCentered(tab, route, centered); resetTabProgress(tab, route, recreate = true); beforePush(); stack.add(route); Unit }
                            if (avatar == null || hasFullArtistCoverInCache(avatar)) commit()
                            else pendingAlbumPush = albumScope.launch {
                                prepareFullArtistCover(context, avatar)
                                if (selectedTab == tab && stack.lastOrNull() == source) commit()
                            }
                            return
                        }
                        val revision = mediaSnapshotRevision
                        val commit: (AlbumDetailMetadata, Color) -> Unit = { tags, surface ->
                            albumEntryTags.put(tab to route, tags)
                            albumEntrySurfaces.put(tab to route, surface)
                            albumMotion.setCentered(tab, route, centered)
                            resetTabProgress(tab, route, recreate = true)
                            beforePush()
                            stack.add(route)
                        }
                        val cached = cachedAlbumDetailMetadata(album, revision)
                        val cachedSurface = cachedAlbumSurfaceColor(album.cover, revision)
                        if (cached != null && cachedSurface != null) {
                            commit(cached, cachedSurface)
                        } else {
                            pendingAlbumPush = albumScope.launch {
                                val tags = cached ?: prepareAlbumDetailMetadata(context.applicationContext, album, revision)
                                val surface = cachedSurface ?: prepareAlbumSurfaceColor(context.applicationContext, album.cover, revision)
                                if (selectedTab == tab && stack.lastOrNull() == source) commit(tags, surface)
                            }
                        }
                    }
                    fun openSongAlbum(song: DeviceSong, fromPlayer: Boolean) {
                        val tab = selectedTab
                        val stack = activeBackStack
                        val source = stack.last()
                        val destination = (if (fromPlayer) hubCatalog.playerArtistMenuDestinations(song) else hubCatalog.songMenuDestinations(song, source)).album ?: return
                        val navigate: () -> Unit = {
                            if (stack.lastOrNull() == source && albumContentRoute(source) != destination.route) {
                                pushHubRoute(tab, stack, destination.route)
                            }
                        }
                        // The player can close while the metadata is being read, without changing either animation.
                        if (fromPlayer) {
                            val revision = mediaSnapshotRevision
                            albumScope.launch { prepareAlbumDetailMetadata(context.applicationContext, destination, revision) }
                            closePlayer(afterClose = navigate)
                        } else navigate()
                    }
                    fun openSongArtist(artist: HubGroup, fromPlayer: Boolean) {
                        val tab = selectedTab
                        val stack = activeBackStack
                        if (artistContentRoute(artistSongsContentRoute(stack.last())) == artist.route) {
                            if (fromPlayer) closePlayer()
                            return
                        }
                        val navigate: () -> Unit = {
                            val existing = stack.indexOfLast { it == artist.route }
                            if (existing < 0) pushHubRoute(tab, stack, artist.route)
                            else if (existing < stack.lastIndex) returnWithinTab(tab, stack, existing)
                        }
                        if (fromPlayer) closePlayer(afterClose = navigate) else navigate()
                    }
                    fun openSongCredits(song: DeviceSong, fromPlayer: Boolean) {
                        val tab = selectedTab
                        val stack = activeBackStack
                        val source = stack.last()
                        val route = songCreditsRoute(song.id)
                        if (source == route) return
                        val navigate: () -> Unit = {
                            if (stack.lastOrNull() == source) pushHubRoute(tab, stack, route)
                        }
                        if (fromPlayer) closePlayer(afterClose = navigate) else navigate()
                    }
                    fun openSongPlaylist(song: DeviceSong) {
                        searchFocusIntent = searchFocusIntent.cancel()
                        songPlaylistTarget = song
                    }
                    var previousTop by remember(selectedTab) {
                        mutableStateOf(if (isAlbumRoute(activeRoute)) {
                            activeBackStack.getOrNull(activeBackStack.lastIndex - 1) ?: selectedTab
                        } else activeRoute)
                    }
                    var retainedChromeSource by remember(selectedTab) { mutableStateOf(previousTop) }
                    val chromeFrom = if (previousTop != activeRoute) previousTop else retainedChromeSource
                    SideEffect {
                        if (previousTop != activeRoute) {
                            retainedChromeSource = previousTop
                            previousTop = activeRoute
                        }
                    }
                    val chromeAlbum = hubCatalog.groups[albumContentRoute(activeRoute)]?.takeIf { isAlbumRoute(activeRoute) }
                    val fromAlbum = hubCatalog.groups[albumContentRoute(chromeFrom)]?.takeIf { isAlbumRoute(chromeFrom) }
                    val homeRecommendationEntries = remember { mutableStateMapOf<String, DiscoveryEntry>() }
                    val chromeHasAlbumSurface = chromeAlbum != null
                    val fromHasAlbumSurface = fromAlbum != null
                    val chromeSurface = albumMotionSurfaces[selectedTab to activeRoute].takeIf { dynamicArtworkEnabled }
                        ?: albumEntrySurfaces.get(selectedTab to activeRoute) ?: rememberAlbumSurfaceColor(chromeAlbum?.cover, mediaSnapshotRevision)
                    val fromSurface = albumMotionSurfaces[selectedTab to chromeFrom].takeIf { dynamicArtworkEnabled }
                        ?: albumEntrySurfaces.get(selectedTab to chromeFrom) ?: rememberAlbumSurfaceColor(fromAlbum?.cover, mediaSnapshotRevision)
                    // Shared metadata lookup: keep it outside each playlist page and reuse
                    // the same first four songs (in addition order) used by palette sampling.
                    val allPlaylistSongs = remember(songs) { songs.associateBy(DeviceSong::id) }
                    val playlistArtworkAlbums = remember(playlistEntries, playlistRevision, allPlaylistSongs) {
                        playlistEntries.filter { it.folderId == null && !it.systemFavorite }.associate { entry ->
                            entry.name to playlistTrackIds(entry.name).take(4)
                                .mapNotNull { allPlaylistSongs[it]?.albumId }
                        }
                    }
                    @Composable fun PlaylistPalette(route: String): PlaylistPagePalette? {
                        val name = playlistNameForRoute(route.removePrefix("browseLocal:"))
                        val discoveryEntry = homeRecommendationEntries[route]
                        val legacy = savedRecommendations.firstOrNull { it.route == route }
                        browseChartPaletteForRoute(route)?.let { return it }
                        homeRecommendationPagePalette(legacy?.source ?: route)?.let { return it }
                        val ids = discoveryEntry?.tracks?.take(4)?.map(DeviceSong::albumId)
                            ?: legacy?.tracks?.take(4)?.mapNotNull { allPlaylistSongs[it]?.albumId }
                            ?: playlistArtworkAlbums[name].orEmpty()
                        val cover = remember(name, playlistRevision, discoveryEntry?.cover) {
                            discoveryEntry?.cover?.let(Uri::parse)
                                ?: name?.let { libraryPreferences.getString("cover:" + playlistKey(it), null)?.let(Uri::parse) }
                        }
                        if (cover == null) {
                            if (ids.isEmpty()) return null
                            val template = discoveryEntry?.artworkTemplate ?: playlistEntries.firstOrNull { it.name == name }?.artworkTemplate
                                ?: playlistCoverTemplate(route, discoveryEntry?.title.orEmpty(), discoveryEntry?.tracks.orEmpty().map(DeviceSong::genre))
                            return template.palette
                        }
                        return rememberPlaylistPagePalette(context, ids, cover, allowFallback = name != firstPlaylistArtworkName)
                    }
                    val preparedChromePlaylistPalette = PlaylistPalette(activeRoute)
                    val previewingFirstPlaylistArtwork = firstPlaylistArtworkName != null &&
                        playlistNameForRoute(activeRoute) == firstPlaylistArtworkName
                    val chromePlaylistPalette = preparedChromePlaylistPalette.takeUnless { previewingFirstPlaylistArtwork }
                    val fromPlaylistPalette = PlaylistPalette(chromeFrom).takeUnless {
                        firstPlaylistArtworkName != null && playlistNameForRoute(chromeFrom) == firstPlaylistArtworkName
                    }
                    // Navigation entries may retain old content lambdas. Publish the palette by
                    // route, rather than letting a stale activeRoute select another page's color.
                    val currentPlaylistPagePalettes by rememberUpdatedState(remember(activeRoute, chromeFrom,
                        chromePlaylistPalette, fromPlaylistPalette) {
                        mapOf(chromeFrom to fromPlaylistPalette, activeRoute to chromePlaylistPalette)
                    })
                    LaunchedEffect(firstPlaylistArtworkName, preparedChromePlaylistPalette, playlistDetailPanel) {
                        if (previewingFirstPlaylistArtwork && preparedChromePlaylistPalette != null && playlistDetailPanel == null) {
                            withFrameNanos { }
                            delay(420)
                            firstPlaylistArtworkName = null
                        }
                    }
                    val destinationDark = chromePlaylistPalette != null || isFullArtistDetail(activeRoute) || (if (!chromeHasAlbumSurface) isDarkTheme else albumUsesDarkChrome(chromeSurface))
                    val fromDark = fromPlaylistPalette != null || isFullArtistDetail(chromeFrom) || (if (!fromHasAlbumSurface) isDarkTheme else albumUsesDarkChrome(fromSurface))
                    val linkedRouteChrome = chromeFrom != activeRoute
                    // A playlist's navigation type is not determined by the presence of
                    // a sampled palette. Empty and populated playlists share their card clock.
                    val openingAlbum = (chromeHasAlbumSurface || isPlaylistDetailRoute(activeRoute) || chromePlaylistPalette != null) && chromeFrom in activeBackStack
                    val closingAlbum = (fromHasAlbumSurface || isPlaylistDetailRoute(chromeFrom) || fromPlaylistPalette != null) && chromeFrom !in activeBackStack
                    // A child page pushed from an album is not an album dismissal.
                    val linkedAlbumTransition = linkedRouteChrome && (openingAlbum || closingAlbum)
                    val clockRoute = if (openingAlbum) activeRoute else chromeFrom
                    val routeMotion = when (selectedTab) {
                        "browse" -> browseMotion
                        "library" -> libraryMotion
                        "search" -> searchMotion
                        else -> homeMotion
                    }
                    val rawChromeProgress = remember(linkedRouteChrome, linkedAlbumTransition, openingAlbum,
                        clockRoute, chromeFrom, activeRoute, albumMotion, routeMotion) {
                        derivedStateOf {
                            when {
                                !linkedRouteChrome -> 1f
                                linkedAlbumTransition && albumMotion.source(clockRoute) != null &&
                                    tabAlbumPageReturns[clockRoute] != activeRoute ->
                                    albumChromeProgress(albumMotion.chromeProgress(clockRoute, 0f), openingAlbum)
                                else -> StarsToolbarMotion.routeProgress(routeMotion.frame.value, chromeFrom, activeRoute)
                            }
                        }
                    }
                    // The page renderer can briefly reset playTime while it transfers
                    // ownership of the final frame. An already committed color fade
                    // must not reverse for that one frame.
                    val chromeProgress = remember(selectedTab, chromeFrom, activeRoute) {
                        mutableFloatStateOf(if (linkedRouteChrome) 0f else 1f)
                    }
                    LaunchedEffect(rawChromeProgress, chromeProgress) {
                        snapshotFlow { rawChromeProgress.value }.collect { next ->
                            if (next > chromeProgress.floatValue) chromeProgress.floatValue = next
                        }
                    }
                    val chromeDark by remember(chromeProgress, fromDark, destinationDark) {
                        derivedStateOf { if (chromeProgress.floatValue < .5f) fromDark else destinationDark }
                    }
                    val chromeDarkness = remember(chromeProgress, fromDark, destinationDark) {
                        if (fromDark == destinationDark) null else {
                            val blend: () -> Float = {
                                if (destinationDark) chromeProgress.floatValue else 1f - chromeProgress.floatValue
                            }
                            blend
                        }
                    }
                    // The animation's settled bit belongs to its chrome/draw consumers.
                    // Do not invalidate this entire Activity composition to schedule a
                    // palette handoff or update the retained Library root.
                    val chromeInMotionState = remember(chromeProgress) {
                        derivedStateOf { chromeProgress.floatValue < .9995f }
                    }
                    val chromeInMotion by chromeInMotionState
                    val fromUniformCover = fromPlaylistPalette != null || fromHasAlbumSurface || isFullArtistDetail(chromeFrom)
                    val toUniformCover = chromePlaylistPalette != null || chromeHasAlbumSurface || isFullArtistDetail(activeRoute)
                    val pageGlassPaletteState = remember(chromeInMotionState, fromUniformCover, toUniformCover) {
                        derivedStateOf { toUniformCover || (chromeInMotionState.value && fromUniformCover) }
                    }
                    val pageGlassPalette by pageGlassPaletteState

                    val leavingUniformCover = fromUniformCover && !toUniformCover
                    val coverHandoffState = remember(selectedTab, chromeFrom, activeRoute) {
                        mutableStateOf(!leavingUniformCover)
                    }
                    LaunchedEffect(leavingUniformCover, chromeInMotionState, coverHandoffState) {
                        if (leavingUniformCover) {
                            snapshotFlow { !chromeInMotionState.value }.first { it }
                            // The captured live page can be a few frames behind the navigation
                            // clock. Keep the already-correct destination color through that handoff.
                            delay(155)
                            coverHandoffState.value = true
                        }
                    }
                    // An empty, uncustomized playlist is a neutral theme-colored
                    // surface, including its placeholder and suggestion-card tint.
                    // Repeated GPU luminance readbacks cannot change its contrast
                    // recipe but can block RenderThread during the next drag.
                    // Continue sampling the actual backdrop for optical refraction.
                    val neutralEmptyPlaylist = remember(activeRoute, playlistRevision, playlistArtworkAlbums, playback.favoriteIds) {
                        if (isFavoriteSongsPlaylistRoute(activeRoute)) playback.favoriteIds.isEmpty()
                        else playlistNameForRoute(activeRoute)?.let { name ->
                            playlistArtworkAlbums[name]?.isEmpty() == true &&
                                libraryPreferences.getString("cover:" + playlistKey(name), null) == null
                        } == true
                    }
                    val coverPaletteInUse by remember(pageGlassPaletteState, neutralEmptyPlaylist, leavingUniformCover, coverHandoffState) {
                        derivedStateOf { pageGlassPaletteState.value || neutralEmptyPlaylist ||
                            (leavingUniformCover && !coverHandoffState.value) }
                    }
                    // Share contrast without replacing the live artwork and scrolling content.
                    // Never read the animation's float in the activity composition.
                    // Only the two glass control groups need the interpolated palette.
                    val sharedChromeDarkness = remember(chromeDarkness, fromDark, destinationDark) {
                        chromeDarkness ?: { if (destinationDark) 1f else 0f }
                    }
                    PlayerSystemBarUpdate(
                        appearance = {
                            StarsSystemBarAppearance.forPageTheme(
                                darkTheme = chromeDark,
                                playerCollapsed = playerChromeCollapsed,
                                welcomeVisible = welcomeLeaving || audioAccess.showWelcome,
                            )
                        },
                        update = ::setDesiredSystemBars,
                    )
                    val savedCatalog = remember(libraryPlaybackOrder, hasAudioPermission) {
                        if (hasAudioPermission && libraryPlaybackOrder.isNotEmpty()) HubCatalog(libraryPlaybackOrder) else emptyHub
                    }
                    val libraryRecentAlbums = remember(libraryNewestFirst, savedCatalog, hubCatalog, playlistEntries, libraryAddedTimes, savedRecommendations) {
                        recentLibraryItems(libraryNewestFirst, savedCatalog, hubCatalog, playlistEntries, libraryAddedTimes, savedRecommendations)
                    }
                    var shownLibraryRecents by remember { mutableStateOf<List<LibraryRecentItem>?>(null) }
                    val renderedLibraryRecents by rememberUpdatedState(if (activeRoute == LibraryCategory.RecentlyAdded.route) libraryRecentAlbums else shownLibraryRecents ?: libraryRecentAlbums)
                    LaunchedEffect(libraryRootVisible, chromeInMotionState, libraryRecentAlbums) {
                        // Gate changes on the actual return transition, not a delay on every visit.
                        if (libraryRootVisible) {
                            snapshotFlow { !chromeInMotionState.value }.first { it }
                            shownLibraryRecents = libraryRecentAlbums
                        }
                    }
                    WarmLibraryArtwork(libraryRecentAlbums.mapNotNull { (it as? LibraryRecentItem.Album)?.group }, hasAudioPermission && libraryRootVisible)
                    val searchCatalog = if ((searchActive || searchReturnToResults) && searchInLibrary && hasAudioPermission) {
                        savedCatalog
                    } else hubCatalog
                    val recentSearchHits = remember(searchCatalog, searchHistory, searchDataRetained, hasAudioPermission) {
                        if (searchDataRetained && hasAudioPermission) resolveRecentSearchHits(searchHistory, searchCatalog) else emptyList()
                    }
                    val lyricSearch = searchDataRetained && !searchInLibrary &&
                        hasAudioPermission && songSearch.isNotBlank() && songs.isNotEmpty()
                    val catalogWorkGate = remember { CatalogBackgroundWorkGate() }
                    val indexedCatalogAvailable = hasAudioPermission && mediaSnapshotRevision > 0 &&
                        (songs.isEmpty() || hubCatalog.songs === songs)
                    var catalogQuietFallbackReady by remember { mutableStateOf(false) }
                    LaunchedEffect(indexedCatalogAvailable, audioAccess.showWelcome, welcomeLeaving) {
                        catalogQuietFallbackReady = false
                        if (indexedCatalogAvailable && !audioAccess.showWelcome && !welcomeLeaving) {
                            // A player-covering page or an already expanded Search
                            // may never register the ordinary first-artwork commit.
                            // The normal handoff wins; this bounded fallback prevents
                            // indefinitely starving actual verified media data.
                            delay(2500)
                            catalogQuietFallbackReady = true
                        }
                    }
                    val currentCatalogWorkObservation by rememberUpdatedState {
                        val quiet = indexedCatalogAvailable &&
                            (initialNavigationContentReady || catalogQuietFallbackReady) && bottomControlsReady &&
                            !audioAccess.showWelcome && !welcomeLeaving && !playback.isRestoringSession &&
                            !chromeInMotionState.value && !fingerDown && !latestTabPageState.value.isScrollInProgress &&
                            pendingAlbumPush == null &&
                            routeMotion.frame.value.phase == io.github.neoruaa.glasmio.scaffold.GlasmioNavigationPhase.Idle &&
                            !playerExpansion.isRunning && !isPlayerClosing && !playerDragging &&
                            !queueDragging && lyricScrubPosition == null
                        // Even a direct Tab change may have no intermediate motion
                        // frame; start a new quiet interval for the actual entry.
                        quiet to listOf(selectedTab, activeRoute, isPlayerExpanded, playerPane.open, mediaSnapshotRevision)
                    }
                    val currentLyricsIndexDemand by rememberUpdatedState(lyricSearch && currentSearchInteractive)
                    LaunchedEffect(catalogWorkGate, uiLifecycle) {
                        uiLifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                            try {
                                launch {
                                    snapshotFlow { currentLyricsIndexDemand }.collect(catalogWorkGate::setLyricsRequested)
                                }
                                snapshotFlow { currentCatalogWorkObservation() }.collectLatest { (quiet, _) ->
                                    catalogWorkGate.setQuiet(false)
                                    if (quiet) {
                                        delay(350)
                                        catalogWorkGate.setQuiet(true)
                                    }
                                }
                            } finally {
                                catalogWorkGate.reset()
                            }
                        }
                    }
                    val lyricIndex = remember(context.applicationContext) { LocalLyricsIndex.get(context.applicationContext) }
                    LaunchedEffect(lyricIndex, uiLifecycle, hasAudioPermission, mediaSnapshotRevision, preferredLyricsLanguage) {
                        if (hasAudioPermission && mediaSnapshotRevision > 0) {
                            val snapshot = songs
                            uiLifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { lyricIndex.refresh(snapshot, catalogWorkGate, preferredLyricsLanguage) }
                        }
                    }
                    val lyricStatus = if (lyricSearch) lyricIndex.status.collectAsState().value else LyricIndexStatus()
                    val scanningLyrics = lyricSearch && lyricStatus.refreshing
                    val searchableSongIds = remember(songs) { songs.mapTo(HashSet(songs.size), DeviceSong::id) }
                    var lyricMatches by remember(songSearch, lyricSearch) { mutableStateOf<Map<Long, String>>(emptyMap()) }
                    LaunchedEffect(songSearch, lyricSearch, lyricStatus.revision, searchableSongIds) {
                        if (lyricSearch) {
                            delay(80)
                            lyricMatches = lyricIndex.search(songSearch, searchableSongIds)
                        }
                    }
                    val literalRanking = remember(searchCatalog, songSearch, searchDataRetained, hasAudioPermission) {
                        if (searchDataRetained && hasAudioPermission) rankHubLiteralSearch(searchCatalog, songSearch) else null
                    }
                    val strictSearchResults = remember(literalRanking, lyricMatches) {
                        literalRanking?.withLyrics(lyricMatches) ?: HubSearchResults(emptyList(), emptyList())
                    }
                    val literalKeywords = if (searchInLibrary) emptyList() else strictSearchResults.suggestions
                    val wantsKeywordPreview = searchDataRetained && !searchSubmitted && hasAudioPermission &&
                        songSearch.isNotBlank() && searchCatalog.songs.isNotEmpty() && literalKeywords.size < 3
                    val correctedKeywords = remember(searchCatalog, songSearch, searchInLibrary, literalKeywords, wantsKeywordPreview) {
                        mutableStateOf<List<String>?>(null)
                    }
                    LaunchedEffect(correctedKeywords) {
                        if (wantsKeywordPreview) {
                            // Keep literal previews immediate. Typing again cancels the trailing
                            // fuzzy pass; no old query or scope can write into the current preview.
                            delay(120)
                            val catalog = searchCatalog
                            val query = songSearch
                            correctedKeywords.value = withContext(Dispatchers.Default) {
                                fuzzyHubKeywordSuggestions(catalog, query, literalKeywords)
                            }
                        }
                    }
                    val searchResults = if (searchSubmitted && searchDataRetained && hasAudioPermission && songSearch.isNotBlank()) {
                        // A new query gets its own state; it never paints the previous query's
                        // asynchronous results while the confirmed expansion is being computed.
                        key(searchCatalog, songSearch, strictSearchResults) {
                            produceState(strictSearchResults) {
                                value = withContext(Dispatchers.Default) {
                                    expandConfirmedHubSearch(searchCatalog, songSearch, strictSearchResults)
                                }
                            }.value
                        }
                    } else strictSearchResults
                    val recentTrackIds = playback.recentTrackIds
                    val recentHomeRecords = playback.recentHomeRecords
                    val currentHomeRecentCards by rememberUpdatedState(remember(hubCatalog, recentHomeRecords, savedCatalog, playlistEntries, savedRecommendations) {
                        resolveHomeRecent(hubCatalog, recentHomeRecords, savedCatalog, playlistEntries, savedRecommendations)
                    })
                    // Recent playback can change while the selected album is still
                    // flying back to its original Home thumbnail. Keep root and the
                    // recent shelf independent so both can restore their own anchor.
                    val homeRootOnScreen = selectedTab == "home" && activeRoute == "home"
                    val homeRecentShelfOnScreen = selectedTab == "home" && activeRoute == HubShelf.Recent.route
                    val presentedHomeRecents by rememberHomeListPresentation(currentHomeRecentCards,
                        homeRootOnScreen, pendingAlbumPush != null, "home", homeMotion)
                    val presentedRecentShelf by rememberHomeListPresentation(currentHomeRecentCards,
                        homeRecentShelfOnScreen, pendingAlbumPush != null, HubShelf.Recent.route, homeMotion,
                        absent = HubShelf.Recent.route !in homeBackStack)
                    val browsePlays = playback.browsePlays
                    val favoriteIds = playback.favoriteIds
                    val chartStats = playback.browseChartStats
                    val chartClock by produceState(System.currentTimeMillis(), uiLifecycle, chartStats) {
                        uiLifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                            while (true) {
                                val now = System.currentTimeMillis()
                                value = now
                                val boundary = nextChartBoundary(now, chartStats)
                                delay((boundary - now).coerceAtLeast(1L))
                            }
                        }
                    }
                    val chartNow = remember(chartClock, chartStats) { System.currentTimeMillis() }
                    val hubData = remember(hubCatalog, recentTrackIds, libraryNewestFirst, browsePlays, chartStats, chartNow) {
                        HubPagesData(hubCatalog, hubCatalog.recents(recentTrackIds), libraryNewestFirst, browsePlays, chartStats, chartNow)
                    }
                    // Navigation keeps root entries alive. Read these values inside the
                    // destination so a cold-start entry sees the asynchronously loaded media.
                    val currentHubData by rememberUpdatedState(hubData)
                    val currentHomeFavorites by rememberUpdatedState(favoriteIds)
                    val reducedSongIds = playback.reducedSongIds
                    // The root list temporarily leaves composition during a detail transition.
                    // Keep its complete feed outside that destination so the LazyList never
                    // measures a title-only placeholder and clamps its remembered index to zero.
                    var homeFeedCatalog by remember { mutableStateOf<HubCatalog?>(null) }
                    var browseFeedCatalog by remember { mutableStateOf<HubCatalog?>(null) }
                    val preparedHomeFeed = produceState<HomeFeed?>(null, hubData.catalog, hubData.recent,
                        hubData.saved, reducedArtistRoutes, reducedAlbumRoutes, favoriteIds, reducedSongIds, hubData.browsePlays) {
                        value = withContext(Dispatchers.Default) {
                            buildHomeFeed(hubData.catalog, hubData.recent, hubData.saved, reducedArtistRoutes, reducedAlbumRoutes, favoriteIds, reducedSongIds, plays = hubData.browsePlays)
                        }
                        homeFeedCatalog = hubData.catalog
                    }
                    val preparedBrowseFeed = produceState<BrowseFeed?>(null, hubData.catalog, hubData.recent, hubData.browsePlays, hubData.chartStats, hubData.chartNow) {
                        value = withContext(Dispatchers.Default) { hubData.browse }
                        browseFeedCatalog = hubData.catalog
                    }
                    val presentedHomeFeed = rememberHomeListPresentation(preparedHomeFeed.value,
                        homeRootOnScreen, pendingAlbumPush != null, "home", homeMotion)
                    val currentHomeFeedReady by rememberUpdatedState(homeFeedCatalog?.songs?.isNotEmpty() == true && presentedHomeFeed.value != null)
                    val currentBrowseFeedReady by rememberUpdatedState(browseFeedCatalog?.songs?.isNotEmpty() == true)
                    val filteredLibrarySongs = remember(libraryNewestFirst, librarySongFilter, favoriteIds) {
                        if (librarySongFilter == LibraryFilter.Favorites) libraryNewestFirst.filter { it.id in favoriteIds }
                        else libraryNewestFirst // The library catalog contains only on-device music.
                    }
                    val visibleLibrarySections = remember(filteredLibrarySongs, librarySongSortOrder, libraryLocale, songSections) {
                        val ascending = when (librarySongSortOrder.option) {
                            LibrarySort.Added -> listOf(SongSection("", filteredLibrarySongs)).filter { it.songs.isNotEmpty() }
                            LibrarySort.Title -> librarySongSections(filteredLibrarySongs, libraryLocale, byTitle = true)
                            else -> if (filteredLibrarySongs === libraryNewestFirst) songSections
                                else librarySongSections(filteredLibrarySongs, libraryLocale)
                        }
                        librarySongSortOrder.applyToSections(ascending)
                    }
                    val currentLibrarySections by rememberUpdatedState(visibleLibrarySections)
                    val currentLibraryOrder by rememberUpdatedState(remember(visibleLibrarySections) {
                        visibleLibrarySections.flatMap(SongSection::songs)
                    })
                    val recentAlbumOrder = remember(libraryNewestFirst) {
                        libraryNewestFirst.mapIndexed { index, track -> track.id to index }.toMap()
                    }
                    val visibleLibraryAlbums by rememberUpdatedState(remember(savedCatalog, favoriteIds, libraryAlbumFilter, libraryAlbumSortOrder, recentAlbumOrder, libraryLocale, likedAlbumRoutes, pinnedAlbumRoutes) {
                        val groups = if (libraryAlbumFilter == LibraryFilter.Favorites) {
                            savedCatalog.albums.filter { album -> album.route in likedAlbumRoutes || album.tracks.any { it.id in favoriteIds } }
                        } else savedCatalog.albums
                        if (groups.isEmpty()) return@remember emptyList<HubGroup>()
                        val collator = libraryIndexCollator(libraryLocale)
                        val byName = Comparator<HubGroup> { a, b -> collator.compare(a.title, b.title) }
                        val sorted = when (libraryAlbumSortOrder.option) {
                            LibrarySort.Title -> groups.sortedWith(byName)
                            LibrarySort.Added -> {
                                // sortedBy invokes its selector on every comparison. Track the
                                // latest member once per album so the comparator is constant time.
                                val order = groups.associate { album ->
                                    album.route to album.tracks.minOf { recentAlbumOrder[it.id] ?: Int.MAX_VALUE }
                                }
                                groups.sortedBy { order.getValue(it.route) }
                            }
                            LibrarySort.Artist -> groups.sortedWith(Comparator<HubGroup> { a, b ->
                                collator.compare(a.subtitle, b.subtitle)
                            }.then(byName))
                            LibrarySort.Year -> groups.sortedWith(compareByDescending<HubGroup> { group ->
                                group.tracks.firstOrNull { it.year > 0 }?.year ?: 0
                            }.then(byName))
                            LibrarySort.LastPlayed, LibrarySort.Updated, LibrarySort.PlaylistType -> groups.sortedWith(byName)
                        }
                        libraryAlbumSortOrder.applyTo(sorted).sortedBy { it.route !in pinnedAlbumRoutes }
                    })
                    val visibleLibraryArtists by rememberUpdatedState(remember(savedCatalog, favoriteIds, libraryArtistFilter, pinnedArtistRoutes, likedArtistRoutes, libraryLocale) {
                        val groups = if (libraryArtistFilter == LibraryFilter.Favorites) {
                            savedCatalog.artists.filter { artist -> artist.route in likedArtistRoutes || artist.tracks.any { it.id in favoriteIds } }
                        } else savedCatalog.artists
                        if (groups.isEmpty()) return@remember emptyList<HubGroup>()
                        val names = libraryIndexCollator(libraryLocale)
                        groups.sortedWith(compareBy<HubGroup> { it.route !in pinnedArtistRoutes }
                            .then(Comparator { a, b -> names.compare(a.title, b.title) }))
                    })
                    val currentDeviceSongs by rememberUpdatedState(songs)
                    val currentSearchDetailsCatalog by rememberUpdatedState(searchCatalog)
                    val currentLibraryData by rememberUpdatedState(remember(savedCatalog, libraryNewestFirst) {
                        HubPagesData(savedCatalog, emptyList(), libraryNewestFirst)
                    })
                    // Retained navigation entries observe the latest pin list, not a captured snapshot.
                    val rootPinnedItems by rememberUpdatedState(rememberPinnedLibraryItems(libraryPreferences, currentLibraryData.catalog, playlistEntriesState))
                    val browseFromLibrary: () -> Unit = {
                        if (browseBackStack.size > 1) returnWithinTab("browse", browseBackStack, 0, jump = true)
                        else resetTabProgress("browse", "browse")
                        selectedTab = "browse"
                    }
                    val currentHubPermission by rememberUpdatedState(hasAudioPermission)
                    val currentMediaCatalogLoading by rememberUpdatedState(showMediaCatalogLoading(
                        hasPermission = hasAudioPermission,
                        catalogReady = mediaSnapshotRevision > 0 && (songs.isEmpty() || hubCatalog.songs === songs),
                        hasVisibleCatalog = hubCatalog.songs.isNotEmpty(),
                    ))
                    val discoveryReady = hasAudioPermission && mediaSnapshotRevision > 0 && (songs.isEmpty() || hubCatalog.songs === songs)
                    var discoveryCatalog by remember { mutableStateOf<HubCatalog?>(null) }
                    val discovery by produceState(BrowseDiscovery.Empty, hubCatalog, libraryAddedTimes, discoveryReady) {
                        if (!discoveryReady) return@produceState
                        val raw = libraryPreferences.getString("browse_discovery_ledger", null)
                        val next = withContext(Dispatchers.Default) {
                            buildBrowseDiscovery(hubCatalog, libraryAddedTimes,
                                decodeDiscoveryLedger(raw), System.currentTimeMillis())
                        }
                        val encoded = withContext(Dispatchers.Default) { encodeDiscoveryLedger(next.ledger) }
                        if (encoded != raw) libraryPreferences.edit { putString("browse_discovery_ledger", encoded) }
                        value = next
                        discoveryCatalog = hubCatalog
                    }
                    val currentDiscoveryReady by rememberUpdatedState(discoveryCatalog?.songs?.isNotEmpty() == true)
                    val currentDiscovery by rememberUpdatedState(discovery)
                    // Prioritize the cards actually shown near the top of the selected tab.
                    // This replaces the former unconditional 12-album scan at 500ms.
                    val warmAlbums = remember(hubCatalog, selectedTab, currentHomeRecentCards, preparedHomeFeed.value,
                        preparedBrowseFeed.value, libraryRecentAlbums, visibleLibraryAlbums) {
                        val recent = currentHomeRecentCards.filterIsInstance<HomeRecentCard.Album>().map { it.group }
                        val home = preparedHomeFeed.value
                        val browse = preparedBrowseFeed.value
                        val library = libraryRecentAlbums.mapNotNull { (it as? LibraryRecentItem.Album)?.group }
                        val shelves = when (selectedTab) {
                            "library" -> listOf(library, visibleLibraryAlbums, recent, hubCatalog.newestAlbums)
                            "browse" -> listOf(browse?.frequentAlbums.orEmpty(), browse?.addedAlbums.orEmpty(),
                                browse?.releases.orEmpty(), recent, hubCatalog.newestAlbums)
                            "search" -> listOf(recent, visibleLibraryAlbums, hubCatalog.newestAlbums)
                            else -> listOf(recent, home?.genres?.firstOrNull()?.albums.orEmpty(),
                                home?.decades?.firstOrNull()?.albums.orEmpty(), library, hubCatalog.newestAlbums)
                        }
                        detailWarmupAlbums(hubCatalog, shelves)
                    }
                    val warmArtists = remember(selectedTab, visibleLibraryArtists, preparedBrowseFeed.value, artistCoverSource, hubCatalog) {
                        val groups = when (selectedTab) {
                            "library" -> visibleLibraryArtists
                            "browse" -> preparedBrowseFeed.value?.artists.orEmpty()
                            else -> hubCatalog.artists
                        }
                        groups.asSequence().take(6).mapNotNull { artistCoverSource(it.route) }.distinct().take(1).toList()
                    }
                    val warmPlaylists = remember(playlistArtworkAlbums, playlistRevision) {
                        playlistArtworkAlbums.asSequence().filter { it.value.isNotEmpty() }.take(2).map { (name, ids) ->
                            PlaylistWarmTarget(ids, libraryPreferences.getString("cover:" + playlistKey(name), null)?.let(Uri::parse))
                        }.toList()
                    }
                    val warmListImages = remember(selectedTab, discovery, visibleLibrarySections, artistCoverSource,
                        visibleLibraryAlbums, libraryAlbumGrid) {
                        if (selectedTab == "library") {
                            val songs = visibleLibrarySections.asSequence().flatMap { it.songs.asSequence() }.take(12)
                                .mapNotNull(::songArtworkUri).distinct()
                                .map { ListEntryWarmTarget(it, SharedListThumbnailSize) }.toList()
                            // Preserve provider previews, but warm from an idle root instead
                            // of racing the first actual grid draw after the Albums tap.
                            val albums = if (libraryAlbumGrid) visibleLibraryAlbums.asSequence().take(4)
                                .mapNotNull { songArtworkUri(it.cover) }.distinct()
                                .map { ListEntryWarmTarget(it, LibraryGridArtworkSize) }.toList()
                            else emptyList()
                            (songs + albums).distinct()
                        } else {
                            // Browse uses its discovery ledger, not listening history. Warm
                            // precisely the two banners that can appear in the initial viewport.
                            discovery.latest.take(2).flatMap { entry ->
                                listOfNotNull(
                                    entry.tracks.firstOrNull()?.let(::songArtworkUri)?.let { ListEntryWarmTarget(it, BrowseEntryArtworkSize) },
                                    entry.artistRoute?.let(artistCoverSource)?.let { ListEntryWarmTarget(it, 704) },
                                )
                            }.distinct()
                        }
                    }
                    fun playFromSource(song: DeviceSong, tracks: List<DeviceSong>, source: PlaybackQueueSource? = null) {
                        playback.requestNewPlayback(playback.queue.select(song, tracks, source), playbackListSourceKey(selectedTab, activeRoute))
                    }
                    fun playCollection(tracks: List<DeviceSong>, shuffle: Boolean, source: PlaybackQueueSource? = null) {
                        if (tracks.isNotEmpty()) {
                            val first = if (shuffle) tracks.random() else tracks.first()
                            playback.requestNewPlayback(playback.queue.copy(shuffle = shuffle).select(first, tracks, source), playbackListSourceKey(selectedTab, activeRoute))
                        }
                    }
                    val playHubTrack: (DeviceSong, List<DeviceSong>) -> Unit = { song, tracks ->
                        val inLibrary = (selectedTab == "library" && !isFullArtistDetail(activeRoute)) || (selectedTab == "search" && searchInLibrary)
                        playFromSource(song, tracks, if (inLibrary) librarySongSource() else null)
                    }
                    val playLibraryTracks: (List<DeviceSong>, Boolean) -> Unit = { tracks, shuffle ->
                        playCollection(tracks, shuffle, librarySongSource())
                    }
                    fun openRecentPlaylist(card: HomeRecentCard.Playlist) {
                        val route = card.entry.route
                        if (card.local != null || isLibraryRecommendationRoute(route)) {
                            selectedTab = "library"
                            val stack = libraryBackStack
                            if (stack.lastOrNull() != route) {
                                val existing = stack.indexOfLast { it == route }
                                if (existing >= 0) returnWithinTab("library", stack, existing)
                                else pushHubRoute("library", stack, route)
                            }
                        } else {
                            homeRecommendationEntries[route] = card.entry
                            selectedTab = "home"
                            pushHubRoute("home", homeBackStack, route)
                        }
                    }
                    var libraryNotice by remember { mutableStateOf<LibraryNotice?>(null) }
                    var noticeSequence by remember { mutableIntStateOf(0) }
                    fun notifyLibraryAction(label: Int) { libraryNotice = LibraryNotice(label, ++noticeSequence) }
                    LaunchedEffect(libraryNotice) {
                        if (libraryNotice != null) {
                            delay(1800)
                            libraryNotice = null
                        }
                    }
                    val addToLibrary: (DeviceSong) -> Unit = { song ->
                        val wasSaved = song.id in savedSongs.ids
                        addExplicitLibrarySongs(listOf(song.id))
                        if (!wasSaved) notifyLibraryAction(R.string.library_added)
                    }
                    val addAlbumToLibrary: (HubGroup) -> Unit = { group ->
                        val wasSaved = savedSongs.containsAlbum(group.tracks)
                        addExplicitLibrarySongs(group.tracks.map(DeviceSong::id))
                        if (!wasSaved && group.tracks.isNotEmpty())
                            notifyLibraryAction(R.string.library_added)
                    }
                    fun removeLibrarySongs(ids: Set<Long>) {
                        val removed = ids intersect savedSongs.ids
                        if (removed.isEmpty()) return
                        val next = savedSongs.removeAll(removed)
                        val tab = selectedTab
                        val stack = backStackForTab(tab)
                        val route = stack.last()
                        val parent = stack.getOrNull(stack.lastIndex - 1)
                        val libraryAlbum = parent != null && isAlbumRoute(route) &&
                            !isFullArtistDetail(parent) &&
                            (tab == "library" || (tab == "search" && searchReturnToResults && searchInLibrary))
                        val albumTracks = if (libraryAlbum) hubCatalog.groups[albumContentRoute(route)]?.tracks.orEmpty()
                            else emptyList()
                        if (parent != null && libraryAlbumLosesLastTrack(albumTracks, savedSongs.ids, next.ids)) {
                            // Its source tile may be removed in this same update. Dismiss the
                            // outgoing page as a whole instead of flying back to a missing tile.
                            tabAlbumPageReturns[route] = parent
                            returnWithinTab(tab, stack, stack.lastIndex - 1)
                        }
                        applyLibraryUpdate(LibrarySyncUpdate(librarySync, next))
                        if (librarySongOptions.linkPlaylists) for (name in localPlaylists) {
                            val previous = playlistTrackIds(name)
                            changePlaylistTracks(name, previous - removed)
                        }
                        if (librarySongOptions.linkFavorites) removed.forEach { playback.setFavorite(it, false) }
                        notifyLibraryAction(R.string.library_removed)
                    }
                    val removeFromLibrary: (DeviceSong) -> Unit = { removeLibrarySongs(setOf(it.id)) }
                    val removeAlbumFromLibrary: (HubGroup) -> Unit = { group ->
                        removeLibrarySongs(group.tracks.map(DeviceSong::id).toSet())
                        val route = group.route
                        pinnedAlbumRoutes = pinnedAlbumRoutes - route
                        libraryPreferences.edit { putStringSet("pinned_album_routes", pinnedAlbumRoutes) }
                        recordLibraryPin(libraryPreferences, route, false)
                    }
                    val currentLyrics = lyricsResult?.takeIf { playerLyricsBelongToSong(currentSong?.id, it.first) }?.second
                    val timedLyrics = currentLyrics?.isTimed == true
                    var heldPlayerLyrics by remember { mutableStateOf<HeldPlayerLyrics?>(null) }
                    // Keep the old controls pose while the next track is still loading lyrics.
                    // Only a confirmed plain/absent lyric or a user pause should unfold it.
                    val lyricsPending = currentSong != null && lyricsResult?.first != currentSong?.id
                    // The result belongs to the last completed load. Do not treat the
                    // pending interval as a track with no annotations (the next result
                    // alone may change visibility, selected state and glass sampling).
                    val annotationAvailability = playerLyricAnnotationAvailability(
                        currentSong?.id, lyricsResult?.let { (id, prepared) ->
                            id to PlayerLyricAnnotationAvailability(
                                prepared?.hasTranslation == true, prepared?.hasPronunciation == true,
                            )
                        },
                    )
                    val annotationBackdropNeeded = lyricsOpen && annotationAvailability.visible
                    var annotationBackdropRetained by remember { mutableStateOf(false) }
                    LaunchedEffect(annotationBackdropNeeded) {
                        if (annotationBackdropNeeded) annotationBackdropRetained = true
                        else {
                            // Keep the real material behind the outgoing opacity animation.
                            delay(LyricAnnotationVisibilityMs.toLong())
                            annotationBackdropRetained = false
                        }
                    }
                    val annotationBackdropCapture = annotationBackdropNeeded || annotationBackdropRetained
                    val timedLyricsForControls = timedLyrics ||
                        (lyricsOpen && lyricsPending && heldPlayerLyrics?.lyrics?.isTimed == true)
                    fun closeLyricsPane() { if (lyricsOpen) closePlayerPane() }
                    SideEffect {
                        val song = currentSong
                        if (lyricsOpen && song != null && currentLyrics != null) {
                            val held = heldPlayerLyrics
                            if (held?.song?.id == song.id && held.lyrics === currentLyrics) {
                                held.positionMs = playbackPositionMs
                                held.seekRevision = playback.externalSeekRevision
                            } else {
                                heldPlayerLyrics = HeldPlayerLyrics(
                                    song, currentLyrics, playbackPositionMs, playback.externalSeekRevision,
                                )
                            }
                        }
                    }
                    LaunchedEffect(lyricsOpen, currentSong?.id, currentLyrics) {
                        if (lyricsOpen && currentLyrics != null) {
                            val id = currentSong?.id
                            snapshotFlow { playbackPositionMs }.collect { position ->
                                heldPlayerLyrics?.takeIf { it.song.id == id && it.lyrics === currentLyrics }
                                    ?.positionMs = position
                            }
                        }
                    }

                    LaunchedEffect(lyricsOpen, lyricsPlaying, timedLyricsForControls, playback.smartMixActive, tabletPlayerWindow) {
                        if (!lyricsOpen || !lyricsPlaying || !timedLyricsForControls || playback.smartMixActive || tabletPlayerWindow) {
                            lyricsControlsCollapsed = false
                            if(playback.smartMixActive)lyricsControlTouch++
                        }
                    }
                    val lyricControlWindow = LocalWindowInfo.current
                    fun lyricControlIdleState() = Triple(
                        lyricsControlTouch, lyricControlHolds.revision,
                        lyricControlsMayAutoCollapse(
                            lyricsControlsCollapsed, lyricControlHolds, lyricScrubPosition != null,
                            lyricsBrowsing, playerMenuOpen || playbackAudioDetails != null,
                            lyricControlWindow.isWindowFocused,
                        ),
                    )
                    LaunchedEffect(keepLyricScreenOn, lyricsPlaying, currentSong?.id, timedLyrics, playback.smartMixActive, tabletPlayerWindow) {
                        if (keepLyricScreenOn && lyricsPlaying && timedLyrics && !playback.smartMixActive && !tabletPlayerWindow) {
                            // Observe idle holds only in the timer, not the player's composition.
                            // Every release or modal close starts the same full timeout again.
                            snapshotFlow { lyricControlIdleState() }.collectLatest { idleState ->
                                if (idleState.third) {
                                    delay(LyricsControlsTimeoutMs)
                                    // A down/close at the exact deadline can precede the flow emission.
                                    if (lyricControlIdleState() == idleState) lyricsControlsCollapsed = true
                                }
                            }
                        }
                    }
                    LaunchedEffect(context, currentSong?.id, isPlayerExpanded, hasAudioPermission,
                        tabletContent, if (tabletContent) mediaSnapshotRevision else 0, uiLifecycle, preferredLyricsLanguage) {
                        val selected = currentSong
                        if (selected == null || !hasAudioPermission) {
                            lyricsResult = null
                        } else if (playerLyricsLoadNeeded(selected.id, hasAudioPermission, isPlayerExpanded, tabletContent)) {
                            // The tablet mini-player exposes lyrics even while the full
                            // player is closed. Resolve just the currently selected
                            // song with the same asynchronous parser used by the page.
                            suspend fun refreshCurrentLyrics() {
                                val preparedLyrics = findPlayerLyrics(context, selected)
                                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                                if (!playerLyricsBelongToSong(playback.queue.current?.id, selected.id)) return
                                val previous = lyricsResult?.takeIf { it.first == selected.id }?.second
                                val stableLyrics = previous?.takeIf { preparedLyrics != null && it.hasSameContentAs(preparedLyrics) }
                                    ?: preparedLyrics
                                lyricsResult = selected.id to stableLyrics
                            }
                            // Resolve again on foreground return, including changes to
                            // an existing same-folder lyric file. Phones retain their
                            // existing open-player-only loading policy.
                            if (tabletContent) uiLifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                                refreshCurrentLyrics()
                            } else refreshCurrentLyrics()
                        }
                    }

                    val audioManager = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
                    val playerMediaVolume = rememberPlayerMediaVolume(context, audioManager)

                    val playQueue = playback::playQueue
                    val startPlayback: (DeviceSong) -> Unit = { song ->
                        playback.requestNewPlayback(playback.queue.select(song, songs), playbackListSourceKey(selectedTab, activeRoute))
                    }
                    fun skipForward() {
                        if (playback.queue.current == null) return
                        miniNextClicks++
                        playback.next()
                    }
                    fun switchTrackFromMetadata(target: PlaybackQueue): Boolean {
                        val id = target.current?.id ?: return false
                        if (id == playback.queue.current?.id) return false
                        playback.playQueue(target, playback.player?.playWhenReady ?: playback.isPlaying)
                        return playback.queue.current?.id == id
                    }
                    fun togglePlayback() = playback.toggle()
                    DisposableEffect(context, hasAudioPermission, uiLifecycle) {
                        val handler = android.os.Handler(android.os.Looper.getMainLooper())
                        var refreshQueued = false
                        var observerActive = hasAudioPermission
                        val publishRevision = Runnable {
                            refreshQueued = false
                            if (observerActive) mediaLibraryRevision++
                        }
                        fun enqueueRefresh() {
                            if (!observerActive || refreshQueued) return
                            refreshQueued = true
                            // Coalesce a provider's burst without postponing a sustained import indefinitely.
                            handler.postDelayed(publishRevision, 120L)
                        }
                        val observer = object : android.database.ContentObserver(handler) {
                            override fun onChange(selfChange: Boolean) = enqueueRefresh()
                        }
                        // A tagging app may edit the file without notifying MediaStore. Refresh
                        // after returning from it, even when its indexed generation is unchanged.
                        var stopped = false
                        val foregroundObserver = LifecycleEventObserver { _, event ->
                            if (event == Lifecycle.Event.ON_STOP) stopped = true
                            if (event == Lifecycle.Event.ON_START && stopped) {
                                stopped = false
                                enqueueRefresh()
                            }
                        }
                        if (hasAudioPermission) {
                            context.contentResolver.registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, observer)
                            uiLifecycle.addObserver(foregroundObserver)
                        }
                        onDispose {
                            observerActive = false
                            handler.removeCallbacks(publishRevision)
                            if (hasAudioPermission) {
                                context.contentResolver.unregisterContentObserver(observer)
                                uiLifecycle.removeObserver(foregroundObserver)
                            }
                        }
                    }
                    val unknownSongLabel = stringResource(R.string.metadata_unknown_song)
                    val unknownArtistLabel = stringResource(R.string.metadata_unknown_artist)
                    val unknownAlbumLabel = stringResource(R.string.metadata_unknown_album)
                    val metadataLabels = remember(unknownSongLabel, unknownArtistLabel, unknownAlbumLabel) {
                        MissingMusicLabels(unknownSongLabel, unknownArtistLabel, unknownAlbumLabel)
                    }
                    LaunchedEffect(hasAudioPermission, metadataLabels) {
                        var validationJob: kotlinx.coroutines.Job? = null
                        if (hasAudioPermission) snapshotFlow { mediaLibraryRevision }.collect { revision ->
                            // Retire stale enrichment before the next provider read.
                            validationJob?.cancel()
                            validationJob?.join()
                            // Finish the active provider read; only the latest pending revision needs a follow-up pass.
                            val snapshot = withContext(Dispatchers.IO) {
                                val result = mutableListOf<DeviceSong>()
                                val tagCache = CatalogMetadataTagCache(context)
                                val albumReconciler = CatalogAlbumReconciler(context)
                                val pending = mutableListOf<PendingCatalogVerification>()
                                val projection = arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.ALBUM_ID, MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.DATE_ADDED, MediaStore.Audio.AudioColumns.TRACK, MediaStore.MediaColumns.DISPLAY_NAME)
                                fun providerQuery(columns: Array<String>) = context.contentResolver.query(
                                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, columns,
                                    "${MediaStore.Audio.Media.IS_MUSIC} != 0", null,
                                    "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC",
                                )
                                val fingerprintColumns = arrayOf(MediaStore.MediaColumns.DATE_MODIFIED, MediaStore.MediaColumns.SIZE,
                                    MediaStore.MediaColumns.GENERATION_MODIFIED)
                                @Suppress("DEPRECATION")
                                fun query(columns: Array<String>) = try {
                                    providerQuery(columns + fingerprintColumns + MediaStore.MediaColumns.DATA)
                                } catch (_: IllegalArgumentException) {
                                    try {
                                        providerQuery(columns + fingerprintColumns)
                                    } catch (_: IllegalArgumentException) {
                                        providerQuery(columns)
                                    }
                                }
                                val compilationTags = CompilationTagCache(context)
                                val albumArtistColumn = MediaStore.MediaColumns.ALBUM_ARTIST
                                val genreColumn = MediaStore.Audio.Media.GENRE
                                val yearColumn = MediaStore.Audio.AudioColumns.YEAR
                                val composerColumn = "composer"
                                val compilationColumn = "compilation"
                                // Probe optional fields together, then independently so one
                                // unsupported provider column cannot hide the other metadata.
                                val music = sequenceOf(
                                    arrayOf(albumArtistColumn, genreColumn, yearColumn, composerColumn, compilationColumn),
                                    arrayOf(albumArtistColumn, genreColumn, yearColumn, composerColumn),
                                    arrayOf(albumArtistColumn, genreColumn, yearColumn, compilationColumn),
                                    arrayOf(albumArtistColumn, genreColumn, compilationColumn),
                                    arrayOf(albumArtistColumn, yearColumn, compilationColumn),
                                    arrayOf(albumArtistColumn, compilationColumn),
                                    arrayOf(albumArtistColumn, genreColumn, yearColumn),
                                    arrayOf(albumArtistColumn, genreColumn),
                                    arrayOf(albumArtistColumn, yearColumn),
                                    arrayOf(albumArtistColumn),
                                    arrayOf(genreColumn),
                                    arrayOf(compilationColumn),
                                ).firstNotNullOfOrNull { optional ->
                                    try {
                                        query(projection + optional)
                                    } catch (_: IllegalArgumentException) {
                                        null
                                    }
                                } ?: query(projection)
                                music?.use { cursor ->
                                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                                    val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                                    val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                                    val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                                    val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                                    val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                                    val dateAddedCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
                                    val genreCol = cursor.getColumnIndex(genreColumn)
                                    val albumArtistCol = cursor.getColumnIndex(albumArtistColumn)
                                    val yearCol = cursor.getColumnIndex(yearColumn)
                                    val composerCol = cursor.getColumnIndex(composerColumn)
                                    val compilationCol = cursor.getColumnIndex(compilationColumn)
                                    val albumTrackCol = cursor.getColumnIndex(MediaStore.Audio.AudioColumns.TRACK)
                                    val filenameCol = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                                    val modifiedCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                                    val sizeCol = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
                                    val generationCol = cursor.getColumnIndex(MediaStore.MediaColumns.GENERATION_MODIFIED)
                                    @Suppress("DEPRECATION")
                                    val pathCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                                    while (cursor.moveToNext()) {
                                        ensureActive()
                                        val id = cursor.getLong(idCol)
                                        val indexedTitle = cursor.getString(titleCol)?.trim()
                                        val indexedAlbum = cursor.getString(albumCol)?.trim()
                                        val filename = if (filenameCol >= 0) cursor.getString(filenameCol) else null
                                        // The index can substitute a filename or its unknown marker for a missing tag.
                                        // Resolve ambiguous fields from the actual tags before choosing any display label.
                                        val checkTitle = isPossibleFilenameTitle(indexedTitle, filename) ||
                                            knownMusicMetadata(indexedTitle) == null
                                        val checkAlbum = knownMusicMetadata(indexedAlbum) == null
                                        val fileStamp = CatalogMetadataStamp.read(
                                            if (pathCol >= 0) cursor.getString(pathCol) else null,
                                            if (modifiedCol >= 0) cursor.getLong(modifiedCol) else 0L,
                                            if (sizeCol >= 0) cursor.getLong(sizeCol) else 0L,
                                            if (generationCol >= 0) cursor.getLong(generationCol) else 0L,
                                        )
                                        albumReconciler.register(id, fileStamp)
                                        val indexedAlbumArtist = if (albumArtistCol >= 0) cursor.getString(albumArtistCol).orEmpty() else ""
                                        val compilation = (compilationCol >= 0 && isCompilationFlag(cursor.getString(compilationCol))) ||
                                            isCompilationAlbumArtist(indexedAlbumArtist)
                                        val compilationRequest = CatalogCompilationRequest(id,
                                            fileStamp.providerModified, fileStamp.providerSize, fileStamp.generation)
                                        val indexedArtist = cursor.getString(artistCol).orEmpty()
                                        val indexed = DeviceSong(
                                            id, knownMusicMetadata(indexedTitle).orEmpty(), splitArtists(indexedArtist),
                                            cursor.getLong(durationCol), cursor.getLong(albumIdCol), knownMusicMetadata(indexedAlbum).orEmpty(),
                                            cursor.getLong(dateAddedCol),
                                            genre = if (genreCol >= 0) cursor.getString(genreCol).orEmpty() else "",
                                            albumArtist = indexedAlbumArtist,
                                            year = if (yearCol >= 0) cursor.getInt(yearCol) else 0,
                                            composer = if (composerCol >= 0) cursor.getString(composerCol).orEmpty() else "",
                                            isCompilation = compilation,
                                            albumTrack = if (albumTrackCol >= 0) cursor.getInt(albumTrackCol) else 0,
                                            artworkStamp = listOf(fileStamp.providerModified, fileStamp.providerSize,
                                                fileStamp.generation, fileStamp.fileModified, fileStamp.fileSize).joinToString("_"),
                                        )
                                        val indexedRow = PendingCatalogMetadata(indexed, filename, fileStamp, checkTitle,
                                            checkAlbum || isPossibleFolderAlbum(indexedAlbum, fileStamp.path),
                                            corruptedArtist = hasCorruptedArtistMetadata(indexedArtist))
                                        val cached = tagCache.cached(indexedRow)
                                        val tags = cached ?: if (indexedRow.needsImmediateRead) tagCache.read(indexedRow) else null
                                        val resolved = indexedRow.display(tags, metadataLabels)
                                        // Provider/album-artist evidence and warm explicit tags
                                        // are immediately authoritative. On a fresh install do
                                        // not open every otherwise reliable track just to prove
                                        // the absence of an embedded compilation flag.
                                        val embeddedCompilation = if (resolved.isCompilation) true else
                                            compilationTags.cached(compilationRequest) ?: if (indexedRow.needsImmediateRead)
                                                compilationTags.read(compilationRequest) else null
                                        val displayed = if (embeddedCompilation == true && !resolved.isCompilation)
                                            resolved.copy(isCompilation = true) else resolved
                                        // Carry known embedded evidence into any later text correction.
                                        val row = if (embeddedCompilation == true && !indexed.isCompilation)
                                            indexedRow.copy(indexed = indexed.copy(isCompilation = true)) else indexedRow
                                        val verifyTags = cached == null && !row.needsImmediateRead
                                        val verifyCompilation = compilationRequest.takeIf { embeddedCompilation == null }
                                        if (verifyTags || verifyCompilation != null)
                                            pending += PendingCatalogVerification(row, verifyTags, verifyCompilation)
                                        result += displayed
                                    }
                                    val ids = result.mapTo(HashSet(), DeviceSong::id)
                                    compilationTags.finish(ids)
                                    tagCache.finish(ids)
                                    CatalogMetadataSnapshot(result.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER, DeviceSong::title)),
                                        pending, tagCache, albumReconciler, compilationTags)
                                }
                            }
                            if (snapshot != null) {
                                fun publish(snapshotSongs: List<DeviceSong>) {
                                    val aliases = catalogAlbumRouteAliases(snapshotSongs)
                                    if (aliases.isNotEmpty()) {
                                        val canonicalSearches = canonicalSearchHistory(searchHistory, aliases)
                                        if (canonicalSearches != searchHistory) {
                                            searchHistory = canonicalSearches
                                            searchPreferences.edit {
                                                putString("recent_items", org.json.JSONArray(canonicalSearches).toString())
                                            }
                                        }
                                        fun canonical(routes: Set<String>) = routes.mapTo(linkedSetOf()) { aliases[it] ?: it }
                                        val pinned = canonical(pinnedAlbumRoutes)
                                        val liked = canonical(likedAlbumRoutes)
                                        val reduced = canonical(reducedAlbumRoutes)
                                        if (pinned != pinnedAlbumRoutes || liked != likedAlbumRoutes || reduced != reducedAlbumRoutes) {
                                            libraryPreferences.edit {
                                                putStringSet("pinned_album_routes", pinned)
                                                putStringSet("liked_album_routes", liked)
                                                putStringSet("reduced_album_routes", reduced)
                                            }
                                            pinnedAlbumRoutes = pinned
                                            likedAlbumRoutes = liked
                                            reducedAlbumRoutes = reduced
                                            reconcileAlbumPinOrder(libraryPreferences, aliases)
                                        }
                                    }
                                    songs = snapshotSongs
                                    if (librarySync.enabled)
                                        applyLibraryUpdate(librarySync.scan(savedSongs, mediaIds(snapshotSongs)))
                                    mediaSnapshotRevision = nextMediaSnapshotRevision()
                                    playback.onMediaSnapshot(snapshotSongs)
                                }
                                val initialAlbums = withContext(Dispatchers.IO) { snapshot.albums.reconcile(snapshot.songs) }
                                publish(initialAlbums)
                                // Existing installations can have an unvalidated large catalog.
                                // Don't block the first visible snapshot on that one-time file-tag
                                // validation. The file-stamp mismatches above are already corrected.
                                if (snapshot.pending.isNotEmpty()) {
                                    validationJob = launch {
                                        val corrected = withContext(Dispatchers.IO) {
                                            val updates = HashMap<Long, DeviceSong>()
                                            val byId = snapshot.songs.associateBy(DeviceSong::id)
                                            val ids = byId.keys
                                            for ((index, verification) in snapshot.pending.sortedByDescending { it.row.indexed.dateAdded }.withIndex()) {
                                                ensureActive()
                                                val initial = byId.getValue(verification.row.indexed.id)
                                                catalogWorkGate.step(CatalogBackgroundWork.Metadata) {
                                                    val tags = if (verification.displayTags) snapshot.tags.read(verification.row) else null
                                                    val corrected = verification.apply(initial, tags, null, metadataLabels)
                                                    val embedded = if (corrected.isCompilation) true else
                                                        verification.compilation?.let(snapshot.compilations::read)
                                                    val displayed = verification.apply(initial, tags, embedded, metadataLabels)
                                                    if (initial != displayed) updates[displayed.id] = displayed
                                                    if (index % 24 == 23) {
                                                        snapshot.tags.finish(ids)
                                                        snapshot.compilations.finish(ids)
                                                    }
                                                }
                                                catalogWorkGate.pace(CatalogBackgroundWork.Metadata)
                                            }
                                            catalogWorkGate.step(CatalogBackgroundWork.Metadata) {
                                                snapshot.tags.finish(ids)
                                                snapshot.compilations.finish(ids)
                                                if (updates.isEmpty()) null else snapshot.albums.reconcile(snapshot.songs.map {
                                                    updates[it.id] ?: it
                                                }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER, DeviceSong::title)))
                                            }
                                        }
                                        // The validation is optional, not the authoritative first
                                        // snapshot. Never replace a newer provider revision or
                                        // publish its delayed correction inside a UI transition.
                                        if (corrected != null && revision == mediaLibraryRevision) {
                                            catalogWorkGate.await(CatalogBackgroundWork.Metadata)
                                            if (revision == mediaLibraryRevision) publish(corrected)
                                        }
                                    }
                                }
                            } else playback.finishRestoreWait()
                        }
                    }
                    val landscapeSafeSides = if (phoneLandscape || tabletContent)
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal) else WindowInsets(0, 0, 0, 0)
                    val stableNavBars = stableNavigationBarInsets()
                    val navBarInset = with(density) {
                        val reported = stableNavBars.getBottom(density).toDp()
                        if (!tabletContent) reported else {
                            // Some OEM large-screen modes draw the gesture bar even when Compose reports zero.
                            // Read the actual platform gesture region before falling back to the active mode.
                            val rootInsets = androidx.core.view.ViewCompat.getRootWindowInsets(LocalView.current)
                            val bottom = maxOf(WindowInsets.mandatorySystemGestures.getBottom(density),
                                rootInsets?.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars() or
                                    androidx.core.view.WindowInsetsCompat.Type.mandatorySystemGestures())?.bottom ?: 0)
                            maxOf(rememberTabletBottomNavigationInset(reported, bottom.toDp()), WindowInsets.safeDrawing.getBottom(density).toDp())
                        }
                    }
                    val baseStatusBarInset = starsNavigationStatusInset()
                    val statusBarInset = if (tabletContent) maxOf(baseStatusBarInset, with(density) { WindowInsets.safeDrawing.getTop(density).toDp() })
                        else baseStatusBarInset
                    val pageStatusBarInset = statusBarInset + if (tabletNavigation) io.github.neoruaa.glasmio.ui.GlasmioTabBarDefaults.Height + 18.dp else 0.dp
                    val currentTabStatusBarInsetState = rememberUpdatedState(pageStatusBarInset)
                    val homeHeading = rememberRootHeaderMotion(rootScrollStates.homeListState, pageStatusBarInset, density)
                    val browseHeading = rememberRootHeaderMotion(rootScrollStates.browseListState, pageStatusBarInset, density)
                    val libraryHeading = rememberRootHeaderMotion(rootScrollStates.libraryScrollState, pageStatusBarInset, density)
                    val searchHeading = rememberRootHeaderMotion(rootScrollStates.searchListState, pageStatusBarInset, density)
                    val rootSidebarBodies = rememberRootSidebarBodySources()
                    val searchLandingBackdrop = rememberLayerBackdrop()
                    val searchSidebarOpticalBackdrop = rememberLayerBackdrop()
                    val searchLandingMotion = remember(searchSidebarOpticalBackdrop) { SearchLandingMotion(searchSidebarOpticalBackdrop) }
                    LaunchedEffect(compactTarget, deferBottomInset, selectedTab, activeRoute) {
                        if (compactTarget && deferBottomInset) {
                            // Don't shorten a range that the outward gesture is still using.
                            // Once the finger lifts, let the shorter end settle with the spring.
                            snapshotFlow { !fingerDown && !latestTabPageState.value.isScrollInProgress }.first { it }
                        } else if (compactTarget) {
                            delay(50)
                        }
                        // Open the new range while the finger can still use it. This changes
                        // only the boundary; the animation never scrolls the rows into it.
                        listBottomProgress.animateTo(
                            targetValue = if (compactTarget) 1f else 0f,
                            animationSpec = tween(
                                durationMillis = if (deferBottomInset && !compactTarget) 180 else 270,
                                easing = androidx.compose.animation.core.FastOutSlowInEasing,
                            ),
                        )
                    }
                    val miniPlayerVerticalOffset = remember(miniVerticalProgress, expandedPlayerOffset, collapsedPlayerOffset) {
                        derivedStateOf {
                            lerp(expandedPlayerOffset, collapsedPlayerOffset, miniVerticalProgress.value.coerceIn(0f, 1f))
                        }
                    }
                    val bottomControlsBottomPadding = baseBottomControlsBottomPadding
                    val bottomChromeCenterInset = navBarInset + bottomControlsBottomPadding + bottomControlsContainerHeight / 2
                    val latestChromeCenterInset = rememberUpdatedState(bottomChromeCenterInset)
                    val contentBottomInsetState = remember(listBottomProgress, expandedPlayerOffset, collapsedPlayerOffset, bottomControlsContainerHeight, tabletContent) {
                        derivedStateOf {
                            navigationContentBottomInset(
                                latestChromeCenterInset.value, if (tabletContent) 64.dp else collapsedControlSize,
                                lerp(expandedPlayerOffset, collapsedPlayerOffset, listBottomProgress.value),
                                contentBreathingRoom,
                            )
                        }
                    }
                    // Preserve the state owner across retained navigation lambdas,
                    // without reading its animated Dp in the root composition.
                    val currentContentBottomInsetOwner = rememberUpdatedState(contentBottomInsetState)
                    // Keep the outer composable capture safely below DEX's 255 argument-register limit.
                    val menuHostWindow = remember(phoneLandscape, tabletNavigation, tabletPlayerWindow, tabletContent,
                        navBarInset, statusBarInset, pageStatusBarInset, bottomControlsBottomPadding,
                        bottomChromeCenterInset, landscapeSafeSides, stableNavBars, currentPhoneLandscapeState,
                        currentTabStatusBarInsetState, currentContentBottomInsetOwner, homeHeading, browseHeading,
                        libraryHeading, searchHeading) {
                        MenuHostWindowInputs(phoneLandscape, tabletNavigation, tabletPlayerWindow, tabletContent, navBarInset,
                            statusBarInset, pageStatusBarInset, bottomControlsBottomPadding, bottomChromeCenterInset,
                            landscapeSafeSides, stableNavBars, currentPhoneLandscapeState, currentTabStatusBarInsetState,
                            currentContentBottomInsetOwner, homeHeading, browseHeading, libraryHeading, searchHeading)
                    }
                    GlasmioMenuHost {
                    val phoneLandscape = menuHostWindow.phoneLandscape
                    val tabletNavigation = menuHostWindow.tabletNavigation
                    val tabletPlayerWindow = menuHostWindow.tabletPlayerWindow
                    val tabletContent = menuHostWindow.tabletContent
                    val navBarInset = menuHostWindow.navBarInset
                    val statusBarInset = menuHostWindow.statusBarInset
                    val retainedPageStatusBarInset = menuHostWindow.pageStatusBarInset
                    val bottomControlsBottomPadding = menuHostWindow.bottomPadding
                    val bottomChromeCenterInset = menuHostWindow.bottomCenter
                    val landscapeSafeSides = menuHostWindow.safeSides
                    val stableNavBars = menuHostWindow.navigationBars
                    val currentPhoneLandscape by menuHostWindow.phoneLandscapeState
                    val retainedTabStatusBarInset by menuHostWindow.pageTopState
                    val currentContentBottomInset by menuHostWindow.bottomStateOwner
                    val homeHeading = menuHostWindow.homeHeading
                    val browseHeading = menuHostWindow.browseHeading
                    val libraryHeading = menuHostWindow.libraryHeading
                    val searchHeading = menuHostWindow.searchHeading
                    var tabletSidebarOpen by rememberSaveable { mutableStateOf(false) }
                    var sidebarCategoryEpoch by rememberSaveable { mutableIntStateOf(0) }
                    val sidebarCollectionChrome = tabletNavigation && tabletSidebarOpen && selectedTab == "library" && libraryNavigationCollectionTitle(activeRoute, currentLibraryData.catalog, localPlaylistFolders) != null
                    val sidebarLaneHeader = sidebarCollectionChrome
                    val pageStatusBarInset = if (sidebarLaneHeader) statusBarInset else retainedPageStatusBarInset
                    val currentTabStatusBarInset by rememberUpdatedState(if (sidebarLaneHeader) statusBarInset else retainedTabStatusBarInset)
                    val currentRealStatusBarInset by rememberUpdatedState(statusBarInset)
                    val tabletWindowWidth = phoneLandscapeViewportWidth()
                    val tabletSidebarWidth = (tabletWindowWidth * if (!tabletPlayerWindow) .33f else .24f).coerceIn(240.dp, 420.dp)
                    val tabletSidebarDocked = tabletNavigation && tabletPlayerWindow && tabletWindowWidth >= 840.dp
                    val tabletSidebarMotion = remember { TabletSidebarMotion(initialExpanded = false) }
                    val tabletSidebarInset = { if (tabletSidebarDocked) tabletSidebarWidth * tabletSidebarMotion.contentInsetProgress else 0.dp }
                    // Match destination geometry at settled endpoints, never an animation's intermediate size.
                    val warmDockInset = if (tabletSidebarDocked && tabletSidebarOpen) tabletSidebarWidth else 0.dp
                    val warmViewportWidth = (tabletWindowWidth - warmDockInset).coerceAtLeast(1.dp)
                    val warmViewportHeight = phoneLandscapeViewportHeight()
                    val detailPixels = largeArtworkDecodeSize(with(density) {
                        albumDetailCoverSize(warmViewportWidth, warmViewportHeight, phoneLandscape || tabletPlayerWindow).roundToPx()
                    })
                    val detailOriginal = warmAlbums.firstOrNull()?.cover
                        ?.takeIf { detailPixels <= 1536 && localCoverIndex.forAlbum(it)?.image == null }
                        ?.let { DetailOriginalWarmTarget(it.albumArtworkTrackId, detailPixels) }
                    val warmGridWidth = if (tabletContent) {
                        val safe = WindowInsets.safeDrawing.asPaddingValues()
                        val dir = androidx.compose.ui.platform.LocalLayoutDirection.current
                        val start = safe.calculateStartPadding(dir)
                        val end = safe.calculateEndPadding(dir)
                        tabletForegroundGridTiles(tabletWindowWidth, warmViewportWidth, start,
                            (start - warmDockInset).coerceAtLeast(0.dp), end, end).artwork
                    } else phoneLandscapeAlbumTiles()?.artwork ?: ((warmViewportWidth - 36.dp - 11.dp) / 2f)
                    val warmGridPixels = gridArtworkDecodeSize(with(density) { warmGridWidth.roundToPx() })
                    val gridOriginals = if (selectedTab == "library" && libraryAlbumGrid && warmGridPixels in 1..1024)
                        visibleLibraryAlbums.take(2).map { it.cover }
                            .filter { localCoverIndex.forAlbum(it)?.image == null }
                            .map { GridOriginalWarmTarget(it.id, it.dateAdded, warmGridPixels, it.artworkStamp) }
                    else emptyList()
                    WarmNavigationEntries(uiLifecycle, mediaSnapshotRevision, warmAlbums, warmArtists, warmPlaylists,
                        warmListImages, detailOriginal, gridOriginals) {
                        hasAudioPermission && initialNavigationContentReady &&
                            !audioAccess.showWelcome && !welcomeLeaving &&
                            activeRoute == selectedTab && !searchPresent &&
                            !chromeInMotion && !isPlayerExpanded && !isPlayerClosing &&
                            !tabletSidebarMotion.running && tabletSidebarMotion.expanded == tabletSidebarOpen &&
                            pendingAlbumPush == null && !latestTabPageState.value.isScrollInProgress &&
                            routeMotion.frame.value.phase == io.github.neoruaa.glasmio.scaffold.GlasmioNavigationPhase.Idle
                    }
                    LaunchedEffect(tabletNavigation) {
                        if (!tabletNavigation) {
                            tabletSidebarOpen = false
                            tabletSidebarMotion.snapTo(false)
                        }
                    }
                    val listMenuBackdrop = rememberLayerBackdrop()
                    QueueReplacementPrompt(playback, listMenuBackdrop)
                    fun unpinLibraryItem(pin: PinnedLibraryItem) {
                        when (pin) {
                        is PinnedLibraryItem.Song -> setPinnedSong(libraryPreferences, pin.song.id, false)
                        is PinnedLibraryItem.Group -> if (pin.artist) {
                            pinnedArtistRoutes = pinnedArtistRoutes - pin.key
                            libraryPreferences.edit { putStringSet("pinned_artist_routes", pinnedArtistRoutes) }
                            recordLibraryPin(libraryPreferences, pin.key, false)
                        } else {
                            pinnedAlbumRoutes = pinnedAlbumRoutes - pin.key
                            libraryPreferences.edit { putStringSet("pinned_album_routes", pinnedAlbumRoutes) }
                            recordLibraryPin(libraryPreferences, pin.key, false)
                        }
                        is PinnedLibraryItem.Playlist -> {
                            if (pin.entry.systemFavorite) {
                                favoritePlaylistPinned = false
                                libraryPreferences.edit { putBoolean("favorite_playlist_pinned", false) }
                            } else {
                                libraryPreferences.edit { putBoolean("playlist_pinned:" + playlistKey(pin.entry.name), false) }
                                playlistRevision++
                            }
                            recordLibraryPin(libraryPreferences, pin.key, false)
                        }
                    }
                    }
                    fun albumMenuActions(album: HubGroup): AlbumDetailActions {
                        val route = album.route
                                    val ids = albumOrderedTracks(album.tracks).map(DeviceSong::id)
                                    val hasSavedTracks = ids.any { it in savedSongs.ids }
                                    return AlbumDetailActions(
                                        play = { shuffle -> playCollection(albumOrderedTracks(album.tracks), shuffle, PlaybackQueueSource(PlaybackSourceKind.Album, album.title, collectionRoute = route, libraryOrigin = selectedTab == "library")) },
                                          pinned = route in pinnedAlbumRoutes,
                                        reduced = route in reducedAlbumRoutes,
                                        hasSavedTracks = hasSavedTracks,
                                        share = { shareHubAlbum(context, album) },
                                        pin = {
                                            pinnedAlbumRoutes = toggleAlbumRoute(pinnedAlbumRoutes, route)
                                            libraryPreferences.edit { putStringSet("pinned_album_routes", pinnedAlbumRoutes) }
                                            recordLibraryPin(libraryPreferences, route, route in pinnedAlbumRoutes)
                                        },
                                        insertNext = {
                                            val before = playback.queue
                                            val next = before.insertNext(albumOrderedTracks(album.tracks))
                                            if (next != before) {
                                                if (before.current == null) playback.playQueue(next.copy(source = PlaybackQueueSource(PlaybackSourceKind.Album, album.title, next.order.map(DeviceSong::id), collectionRoute = album.route, libraryOrigin = selectedTab == "library")), true)
                                                else playback.updateQueue(next)
                                                notifyLibraryAction(R.string.queue_notice_next)
                                            }
                                        },
                                        playLater = if (playback.queue.canPlayLater) ({
                                            val before = playback.queue
                                            val next = before.playLater(albumOrderedTracks(album.tracks))
                                            if (next != before) {
                                                playback.updateQueue(next)
                                                notifyLibraryAction(if (before.hasManualQueue) R.string.queue_notice_added else R.string.queue_notice_later)
                                            }
                                        }) else null,
                                        playLaterSource = playback.queue.source?.takeUnless { playback.queue.hasManualQueue || it.kind == PlaybackSourceKind.LibrarySong }?.displayQueueTitle(),
                                        hasManualQueue = playback.queue.hasManualQueue,
                                        reduce = {
                                            reducedAlbumRoutes = toggleAlbumRoute(reducedAlbumRoutes, route)
                                            libraryPreferences.edit { putStringSet("reduced_album_routes", reducedAlbumRoutes) }
                                        },
                                        remove = { removeAlbumFromLibrary(album) },
                                    )
                    }
                    val albumContextMenus = remember { AlbumContextMenuState() }
                    val rowMenus = remember { SongRowMenuHostState() }
                    val songSwipes = remember { SongSwipeRowsState() }
                    LaunchedEffect(selectedTab, activeRoute, isPlayerExpanded) {
                        rowMenus.dismissForNavigation()
                        albumContextMenus.dismiss()
                        songSwipes.closeAll()
                    }
                    val activeSearchContent: @Composable (Boolean) -> Unit = { interactive ->
                        HubActiveSearch(
                            query = songSearch, onQuery = { songSearch = it; searchSubmitted = false },
                            inLibrary = searchInLibrary, onScope = { searchInLibrary = it },
                            recent = recentSearchHits, onRemember = recordSearch,
                            onClearRecent = {
                                searchHistory = emptyList()
                                searchPreferences.edit { remove("recent_items"); remove("recent_terms") }
                            },
                            results = searchResults, scanningLyrics = scanningLyrics,
                            keywordSuggestions = literalKeywords + correctedKeywords.value.orEmpty(),
                            awaitingKeywordSuggestions = wantsKeywordPreview && correctedKeywords.value == null,
                            onOpenGroup = { route ->
                                pushHubRoute("search", searchBackStack,
                                    if (searchInLibrary) libraryArtistDetailRoute(route) else route,
                                ) { searchReturnToResults = true }
                            },
                            hasPermission = currentHubPermission, onPermission = audioAccess.request,
                            onClose = { searchFocusIntent = searchFocusIntent.cancel(); searchActive = false; searchReturnToResults = false },
                            open = interactive, progress = searchFieldMotion,
                            focusRequest = searchFocusIntent.pending,
                            onFocusConsumed = { token -> searchFocusIntent = searchFocusIntent.consume(token) },
                            landingFieldShiftPx = {
                                searchLandingMotion.top(density, pageStatusBarInset, phoneLandscape, tabletNavigation && !tabletSidebarOpen) -
                                    with(density) { (pageStatusBarInset + SearchLandingPinnedInset).toPx() }
                            },
                            landingBackdrop = searchLandingBackdrop, landingMaterial = searchLandingMotion::material,
                            sidebarOpticalBackdrop = searchLandingMotion.sidebarOpticalBackdrop,
                            submitted = searchSubmitted, onSubmitted = { searchSubmitted = it },
                            bottomControlsInset = (currentContentBottomInset.value - navBarInset).coerceAtLeast(0.dp),
                            pageTopInset = pageStatusBarInset.takeIf { tabletNavigation }, tabletNavInset = navBarInset.takeIf { tabletContent },
                            list = rootScrollStates.searchHitsListState, recentList = rootScrollStates.searchRecentListState,
                            filterState = searchFilterState, appliedScrollKey = searchAppliedScrollKey,
                            modifier = Modifier.fillMaxSize(),
                        ) { hit, commitSearch, dismissSearchKeyboard ->
                            val song = hit.track
                            val kind = stringResource(R.string.hub_result_song)
                            val caption = if (song.artist.isBlank()) kind
                                else stringResource(R.string.hub_result_kind_and_artist, kind, song.artist)
                            DeviceSongRow(song, listMenuBackdrop,
                                onPlay = {
                                    commitSearch()
                                    val tracks = if (songSearch.isBlank()) recentSearchHits.mapNotNull { (it as? HubSearchHit.Song)?.track }
                                        else searchResults.tracks
                                    playHubTrack(song, tracks.ifEmpty { listOf(song) })
                                },
                                onAdd = addToLibrary, onRemove = removeFromLibrary,
                                searchCaption = caption, lyricExcerpt = hit.excerpt,
                                onMoreMenuOpening = dismissSearchKeyboard)
                        }
                    }
                    val currentActiveSearch by rememberUpdatedState(activeSearchContent)
                    var sheetClosing by remember(toolbarPanel, playlistDetailPanel, songPlaylistTarget?.id, songLyricsTarget?.id) { mutableStateOf(false) }
                    songPlaylistTarget?.let { song ->
                        SongPlaylistPicker(
                            entries = playlistEntriesState.filterNot(LocalPlaylistEntry::systemFavorite),
                            coverFor = { name -> libraryPreferences.getString("cover:" + playlistKey(name), null)?.let(Uri::parse) },
                            albumIdsFor = { name -> playlistArtworkAlbums[name].orEmpty() },
                            onDismiss = { songPlaylistTarget = null },
                            onCloseStart = { sheetClosing = true },
                            onAdd = { names ->
                                names.distinct().filter { it in localPlaylists }.forEach { name ->
                                    changePlaylistTracks(name, appendPlaylistTracks(playlistTrackIds(name), listOf(song.id)))
                                }
                            },
                            onCreateFolder = { parent, name ->
                                if (localPlaylistFolders.none { it.parent == parent && it.name == name }) {
                                    localPlaylistFolders = localPlaylistFolders + LocalPlaylistFolder(
                                        java.util.UUID.randomUUID().toString(), name, parent, System.currentTimeMillis())
                                    libraryPreferences.edit {
                                        putString("local_playlist_folders", encodePlaylistFolders(localPlaylistFolders))
                                    }
                                }
                            },
                            onCreatePlaylist = { parent, name, cover ->
                                if (name !in localPlaylists) {
                                    localPlaylists = listOf(name) + localPlaylists
                                    val key = playlistKey(name)
                                    libraryPreferences.edit {
                                        putString("local_playlists", encodeLocalPlaylists(localPlaylists))
                                        putLong("playlist_created:" + key, System.currentTimeMillis())
                                        if (parent != null) putString("playlist_parent:" + key, parent)
                                        if (cover != null) putString("cover:" + key, cover.toString())
                                    }
                                }
                            },
                        )
                    }
                    songLyricsTarget?.let { song ->
                        SongLyricsSheet(song, onDismiss = { songLyricsTarget = null },
                            onCloseStart = { sheetClosing = true })
                    }
                    if (toolbarPanel == RootToolbarPanel.Profile) {
                        UserSettingsSheet(
                            name = localProfileName,
                            songOptions = librarySongOptions,
                            syncEnabled = librarySync.enabled,
                            transitionSettings = playback.transitionSettings,
                            fullScreenArtworkMode = fullScreenArtworkMode,
                            onFullScreenArtworkMode = artworkDisplay.onModeChange,
                            dynamicArtworkEnabled = dynamicArtworkEnabled,
                            onDynamicArtworkEnabled = artworkDisplay.onDynamicChange,
                            artworkFolders = artworkDisplay.folders,
                            onAddArtworkFolder = artworkDisplay.onAddFolder,
                            onRemoveArtworkFolder = artworkDisplay.onRemoveFolder,
                            onTransitionSettings = playback::updateTransitionSettings,
                            onSongOptions = { options ->
                                librarySongOptions = options
                                libraryPreferences.edit {
                                    putBoolean("library_link_playlist_songs", options.linkPlaylists)
                                    putBoolean("library_link_favorite_songs", options.linkFavorites)
                                }
                            },
                            onEnableSync = { applyLibraryUpdate(librarySync.start(savedSongs, mediaIds(songs))) },
                            onDisableSync = { applyLibraryUpdate(librarySync.stop(savedSongs)) },
                            onDeleteLibrary = {
                                val clearedSync = librarySync.afterLibraryClear(songs.map(DeviceSong::id))
                                libraryPreferences.edit {
                                    removeLibraryContents(localPlaylists.map(::playlistKey), clearedSync)
                                    remove("saved_recommendations")
                                    remove(LibraryPinOrderKey); remove(LibraryPinnedSongIdsKey)
                                    remove("pinned_album_routes"); remove("pinned_artist_routes")
                                    remove("favorite_playlist_order")
                                    remove("favorite_playlist_liked"); remove("favorite_playlist_pinned"); remove("favorite_playlist_parent")
                                }
                                pinnedAlbumRoutes = emptySet(); pinnedArtistRoutes = emptySet()
                                savedSongs = SavedSongs.decode(null)
                                libraryAddedTimes = emptyMap()
                                librarySync = clearedSync
                                localPlaylists = emptyList()
                                localPlaylistFolders = emptyList()
                                localPlaylistFavorites = emptySet()
                                savedRecommendations = emptyList()
                                playlistFolderViews.clear()
                                playlistRevision++
                                favoritePlaylistOrder = PlaylistTrackOrder()
                                favoritePlaylistLiked = false; favoritePlaylistPinned = false; favoritePlaylistParent = null
                                playback.clearFavoriteTracks()
                            },
                            onDismiss = { toolbarPanel = null },
                            onCloseStart = { sheetClosing = true },
                        ) { name ->
                            localProfileName = name
                            libraryPreferences.edit { putString("profile_display_name", name) }
                        }
                    }
                    if (toolbarPanel == RootToolbarPanel.NewPlaylist) {
                        PlaylistCreateSheet(localPlaylists, playlistSheetAnchor, listMenuBackdrop, onDismiss = { toolbarPanel = null }, onCloseStart = { sheetClosing = true }) { name, cover ->
                            if (name !in localPlaylists) {
                                localPlaylists = listOf(name) + localPlaylists
                                val key = encodeLocalPlaylists(listOf(name))
                                val parent = playlistFolderId(activeRoute).takeIf { selectedTab == "library" }
                                libraryPreferences.edit {
                                    putString("local_playlists", encodeLocalPlaylists(localPlaylists))
                                    putLong("playlist_created:" + key, System.currentTimeMillis())
                                    if (parent != null) putString("playlist_parent:" + key, parent)
                                    if (cover != null) putString("cover:" + key, cover.toString())
                                }
                                if (libraryBackStack.lastOrNull()?.let(::isPlaylistCollectionRoute) != true) {
                                    libraryBackStack.add(LibraryCategory.Playlists.route)
                                }
                                val newRoute = localPlaylistRoute(name)
                                selectedTab = "library"
                                val collection = libraryBackStack.last()
                                // Show the inserted collection row before the normal page push.
                                albumScope.launch {
                                    withFrameNanos { }
                                    withFrameNanos { }
                                    delay(120)
                                    if (selectedTab == "library" && libraryBackStack.lastOrNull() == collection)
                                        pushHubRoute("library", libraryBackStack, newRoute)
                                }
                            }
                            toolbarPanel = null
                        }
                    }
                    if (playlistDetailPanel == "queue_music") PlaylistAddMusicSheet(
                        "", currentHubData.catalog, savedCatalog, libraryNewestFirst, currentHubData.recent,
                        localPlaylists + listOfNotNull(favoritePlaylistTitle.takeIf { playback.favoritePlaylistCreatedAt > 0L }), (queue.upcoming.map(DeviceSong::id) + listOfNotNull(queue.current?.id)).toSet(),
                        { name -> if (name == favoritePlaylistTitle && playback.favoritePlaylistCreatedAt > 0L) playback.favoriteTrackIds.toList() else playlistTrackIds(name) }, lyricIndex::search, searchHistory, recordSearch,
                        { searchHistory = emptyList(); searchPreferences.edit { remove("recent_items"); remove("recent_terms") } },
                        { playlistDetailPanel = null }, onCloseStart = { sheetClosing = true }, queueMode = true,
                        libraryCategories = libraryRootEntries, recommendations = savedRecommendations,
                    ) { added ->
                        val before = playback.queue
                        val tracks = added.mapNotNull(hubCatalog.byId::get)
                        val next = if (before.canPlayLater) before.playLater(tracks) else before.insertNext(tracks)
                        if (next != before) {
                            if (before.current == null) playback.playQueue(next, true) else playback.updateQueue(next)
                        }
                    }
                    val detailName = playlistNameForRoute(activeRoute).takeIf { selectedTab == "library" }
                    val detailActions = detailName?.takeIf { it in localPlaylists }?.let { name ->
                        val key = playlistKey(name)
                        val ids = remember(name, playlistRevision) { playlistTrackIds(name) }
                        val order = remember(name, playlistRevision) { playlistTrackOrder(name) }
                        val byId = remember(songs) { songs.associateBy(DeviceSong::id) }
                        val pinned = libraryPreferences.getBoolean("playlist_pinned:" + key, false)
                        val reduced = libraryPreferences.getBoolean("playlist_reduced:" + key, false)
                        val closePanel = { playlistDetailPanel = null }
                        val share = {
                            shareLocalPlaylist(context, name, playlistTracksInOrder(ids.mapNotNull(byId::get), order, libraryLocale))
                        }
                        when (playlistDetailPanel) {
                            "music" -> PlaylistAddMusicSheet(
                                name, currentHubData.catalog, savedCatalog, libraryNewestFirst, currentHubData.recent,
                                localPlaylists + listOfNotNull(favoritePlaylistTitle.takeIf { playback.favoritePlaylistCreatedAt > 0L }), ids.toSet(),
                                { source -> if (source == favoritePlaylistTitle && playback.favoritePlaylistCreatedAt > 0L) playback.favoriteTrackIds.toList() else playlistTrackIds(source) }, lyricIndex::search,
                                searchHistory, recordSearch, {
                                    searchHistory = emptyList()
                                    searchPreferences.edit { remove("recent_items"); remove("recent_terms") }
                                }, closePanel, onCloseStart = { sheetClosing = true },
                                libraryCategories = libraryRootEntries, recommendations = savedRecommendations,
                            ) { added -> changePlaylistTracks(name, appendPlaylistTracks(ids, added)) }
                            "copy" -> PlaylistDestinationPicker(stringResource(R.string.menu_add_playlist),
                                localPlaylists.filterNot { it == name }.map { it to it }, listMenuBackdrop, closePanel) { target ->
                                target?.let { changePlaylistTracks(it, appendPlaylistTracks(playlistTrackIds(it), ids)) }
                            }
                            "move" -> {
                                val parent = libraryPreferences.getString("playlist_parent:" + key, null)
                                val rootLabel = stringResource(R.string.library_playlists)
                                val options = listOf(null to rootLabel) + localPlaylistFolders.map { it.id to it.name }
                                PlaylistDestinationPicker(stringResource(R.string.playlist_move),
                                    options.filter { it.first != parent }, listMenuBackdrop, closePanel) { folder ->
                                    libraryBackStack.getOrNull(libraryBackStack.lastIndex - 1)?.let { origin ->
                                        tabAlbumPageReturns[activeRoute] = origin
                                    }
                                    libraryPreferences.edit {
                                        if (folder == null) remove("playlist_parent:" + key)
                                        else putString("playlist_parent:" + key, folder)
                                    }
                                    playlistRevision++
                                }
                            }
                            "edit" -> {
                                val cover = libraryPreferences.getString("cover:" + key, null)?.let(Uri::parse)
                                PlaylistCreateSheet(localPlaylists, playlistEditAnchor, listMenuBackdrop, closePanel, name, cover, onCloseStart = { sheetClosing = true }) { renamed, image ->
                                    val next = playlistKey(renamed)
                                    val titles = localPlaylists.map { if (it == name) renamed else it }
                                    val favorites = if (name in localPlaylistFavorites) localPlaylistFavorites - name + renamed else localPlaylistFavorites
                                    val oldFields = mapOf(
                                        "playlist_tracks:" to libraryPreferences.getString("playlist_tracks:" + key, null),
                                        "playlist_parent:" to libraryPreferences.getString("playlist_parent:" + key, null),
                                        "playlist_track_order:" to libraryPreferences.getString("playlist_track_order:" + key, null),
                                        "playlist_discovery_source:" to libraryPreferences.getString("playlist_discovery_source:" + key, null))
                                    val created = libraryPreferences.getLong("playlist_created:" + key, 0)
                                    val played = libraryPreferences.getLong("playlist_played:" + key, 0)
                                    libraryPreferences.edit {
                                        putString("local_playlists", encodeLocalPlaylists(titles))
                                        putStringSet("local_playlist_favorites", favorites)
                                        if (name != renamed) {
                                            for ((prefix, value) in oldFields) {
                                                if (value != null) putString(prefix + next, value)
                                                remove(prefix + key)
                                            }
                                            putLong("playlist_created:" + next, created)
                                            putLong("playlist_played:" + next, played)
                                            putBoolean("playlist_pinned:" + next, pinned)
                                            putBoolean("playlist_reduced:" + next, reduced)
                                            for (prefix in listOf("cover:", "playlist_created:", "playlist_played:",
                                                "playlist_updated:", "playlist_pinned:", "playlist_reduced:")) remove(prefix + key)
                                        }
                                        (image ?: cover)?.let { putString("cover:" + next, it.toString()) }
                                        putLong("playlist_updated:" + next, System.currentTimeMillis())
                                    }
                                    localPlaylists = titles
                                    localPlaylistFavorites = favorites
                                    playlistRevision++
                                    if (name != renamed && libraryBackStack.lastOrNull() == activeRoute) {
                                        libraryBackStack[libraryBackStack.lastIndex] = localPlaylistRoute(renamed)
                                    }
                                    closePanel()
                                }
                            }
                        }
                        PlaylistDetailActions(
                            liked = name in localPlaylistFavorites, pinned = pinned, reduced = reduced,
                            canCopy = ids.isNotEmpty() && localPlaylists.any { it != name }, sort = order,
                            favorite = {
                                localPlaylistFavorites = if (name in localPlaylistFavorites) localPlaylistFavorites - name
                                    else localPlaylistFavorites + name
                                libraryPreferences.edit { putStringSet("local_playlist_favorites", localPlaylistFavorites) }
                            },
                            share = share, pin = {
                                libraryPreferences.edit { putBoolean("playlist_pinned:" + key, !pinned) }
                                recordLibraryPin(libraryPreferences, localPlaylistRoute(name), !pinned)
                                playlistRevision++
                            },
                            copy = { playlistDetailPanel = "copy" }, edit = { playlistDetailPanel = "edit" },
                            move = { playlistDetailPanel = "move" }, delete = {
                                val titles = localPlaylists - name
                                val favorites = localPlaylistFavorites - name
                                libraryPreferences.edit {
                                    putString("local_playlists", encodeLocalPlaylists(titles))
                                    putStringSet("local_playlist_favorites", favorites)
                                    removePlaylistMetadata(key)
                                }
                                localPlaylists = titles
                                localPlaylistFavorites = favorites
                                playlistRevision++
                                closePanel()
                                if (libraryBackStack.lastOrNull() == activeRoute) {
                                    libraryBackStack.getOrNull(libraryBackStack.lastIndex - 1)?.let { origin ->
                                        tabAlbumPageReturns[activeRoute] = origin
                                    }
                                    popTabRoute("library", libraryBackStack)
                                }
                            },
                            reduce = {
                                libraryPreferences.edit { putBoolean("playlist_reduced:" + key, !reduced) }
                                playlistRevision++
                            },
                            changeSort = { choice ->
                                libraryPreferences.edit { putString("playlist_track_order:" + key, order.select(choice).encode()) }
                                playlistRevision++
                            },
                        )
                    } ?: if (selectedTab == "library" && isFavoriteSongsPlaylistRoute(activeRoute)) {
                        val closePanel = { playlistDetailPanel = null }
                        when (playlistDetailPanel) {
                            "copy" -> PlaylistDestinationPicker(stringResource(R.string.menu_add_playlist),
                                localPlaylists.map { it to it }, listMenuBackdrop, closePanel) { target ->
                                target?.let { changePlaylistTracks(it, appendPlaylistTracks(playlistTrackIds(it), favoritePlaylistTracks.map(DeviceSong::id))) }
                            }
                            "move" -> {
                                val options = listOf(null to stringResource(R.string.library_playlists)) + localPlaylistFolders.map { it.id to it.name }
                                PlaylistDestinationPicker(stringResource(R.string.playlist_move),
                                    options.filter { it.first != favoritePlaylistParent }, listMenuBackdrop, closePanel) { folder ->
                                    favoritePlaylistParent = folder
                                    libraryPreferences.edit {
                                        if (folder == null) remove("favorite_playlist_parent") else putString("favorite_playlist_parent", folder)
                                    }
                                }
                            }
                        }
                        PlaylistDetailActions(liked = favoritePlaylistLiked, pinned = favoritePlaylistPinned, reduced = false, canCopy = localPlaylists.isNotEmpty(),
                            sort = favoritePlaylistOrder, favorite = {
                                favoritePlaylistLiked = !favoritePlaylistLiked
                                libraryPreferences.edit { putBoolean("favorite_playlist_liked", favoritePlaylistLiked) }
                            },
                            share = { shareLocalPlaylist(context, favoritePlaylistTitle, favoritePlaylistTracks) },
                            pin = {
                                favoritePlaylistPinned = !favoritePlaylistPinned
                                libraryPreferences.edit { putBoolean("favorite_playlist_pinned", favoritePlaylistPinned) }
                                recordLibraryPin(libraryPreferences, FavoriteSongsPlaylistRoute, favoritePlaylistPinned)
                            }, copy = { playlistDetailPanel = "copy" }, edit = {}, move = { playlistDetailPanel = "move" }, reduce = {}, delete = {},
                            changeSort = { choice ->
                                favoritePlaylistOrder = favoritePlaylistOrder.select(choice)
                                libraryPreferences.edit { putString("favorite_playlist_order", favoritePlaylistOrder.encode()) }
                            }, systemFavorite = true)
                    } else null
                    val activeFolderId = if (selectedTab == "library") playlistFolderId(activeRoute) else null
                    val activeFolder = localPlaylistFolders.firstOrNull { it.id == activeFolderId }
                    val activeFolderView = activeFolderId?.let { playlistFolderViews[it] ?: PlaylistFolderView() }
                    var folderPanel by remember(activeFolderId) { mutableStateOf<String?>(null) }
                    val folderActions = activeFolder?.let { folder ->
                        val destinations = remember(folder, localPlaylistFolders) { playlistFolderDestinations(folder, localPlaylistFolders) }
                        val dismissFolderPanel = { folderPanel = null }
                        fun leaveFolder() {
                            dismissFolderPanel()
                            if (libraryBackStack.lastOrNull() == playlistFolderRoute(folder.id)) popTabRoute("library", libraryBackStack)
                        }
                        when (folderPanel) {
                            "rename" -> PlaylistFolderDialog(
                                visible = true, initialName = folder.name,
                                existing = localPlaylistFolders.filter { it.id != folder.id && it.parent == folder.parent }.map { it.name },
                                backdrop = listMenuBackdrop, onDismiss = dismissFolderPanel,
                            ) { newName ->
                                localPlaylistFolders = localPlaylistFolders.map { if (it.id == folder.id) it.copy(name = newName) else it }
                                libraryPreferences.edit { putString("local_playlist_folders", encodePlaylistFolders(localPlaylistFolders)) }
                                dismissFolderPanel()
                            }
                            "move" -> PlaylistDestinationPicker(
                                stringResource(R.string.playlist_move),
                                destinations.map { id -> id to (localPlaylistFolders.firstOrNull { it.id == id }?.name
                                    ?: stringResource(R.string.library_playlists)) },
                                listMenuBackdrop, dismissFolderPanel,
                            ) { target ->
                                if (target in playlistFolderDestinations(folder, localPlaylistFolders)) {
                                    localPlaylistFolders = localPlaylistFolders.map { if (it.id == folder.id) it.copy(parent = target) else it }
                                    libraryPreferences.edit { putString("local_playlist_folders", encodePlaylistFolders(localPlaylistFolders)) }
                                    leaveFolder()
                                }
                            }
                            "delete" -> HistoryStyleConfirmDialog(
                                visible = true, backdrop = listMenuBackdrop,
                                prompt = stringResource(R.string.library_playlist_folder_delete_confirmation, folder.name),
                                neutralLabel = stringResource(android.R.string.cancel),
                                destructiveLabel = stringResource(R.string.playlist_delete),
                                onNeutral = dismissFolderPanel, onBack = dismissFolderPanel,
                                onDestructive = {
                                    val subtree = playlistFolderSubtree(folder.id, localPlaylistFolders)
                                    val removedPlaylists = localPlaylists.filter { name ->
                                        libraryPreferences.getString("playlist_parent:" + playlistKey(name), null) in subtree
                                    }.toSet()
                                    val keptFolders = localPlaylistFolders.filterNot { it.id in subtree }
                                    val keptPlaylists = localPlaylists.filterNot { it in removedPlaylists }
                                    val keptFavorites = localPlaylistFavorites - removedPlaylists
                                    // Update the complete subtree atomically. These are library records, not media files.
                                    libraryPreferences.edit {
                                        putString("local_playlist_folders", encodePlaylistFolders(keptFolders))
                                        putString("local_playlists", encodeLocalPlaylists(keptPlaylists))
                                        putStringSet("local_playlist_favorites", keptFavorites)
                                        removedPlaylists.forEach { removePlaylistMetadata(playlistKey(it)) }
                                    }
                                    leaveFolder()
                                    if (favoritePlaylistParent in subtree) {
                                        favoritePlaylistParent = null
                                        libraryPreferences.edit { remove("favorite_playlist_parent") }
                                    }
                                    localPlaylistFolders = keptFolders
                                    localPlaylists = keptPlaylists
                                    localPlaylistFavorites = keptFavorites
                                    subtree.forEach { playlistFolderViews.remove(it) }
                                    playlistRevision++
                                },
                            )
                        }
                        PlaylistFolderActions(rename = { folderPanel = "rename" }, move = { folderPanel = "move" },
                            delete = { folderPanel = "delete" }, canMove = destinations.isNotEmpty())
                    }
                    val creatingFolderParent = activeFolderId
                    PlaylistFolderDialog(
                        visible = toolbarPanel == RootToolbarPanel.NewPlaylistFolder,
                        existing = localPlaylistFolders.filter { it.parent == creatingFolderParent }.map { it.name },
                        backdrop = listMenuBackdrop,
                        onDismiss = { toolbarPanel = null },
                    ) { name ->
                        localPlaylistFolders = localPlaylistFolders + LocalPlaylistFolder(
                            java.util.UUID.randomUUID().toString(), name, creatingFolderParent, System.currentTimeMillis(),
                        )
                        libraryPreferences.edit { putString("local_playlist_folders", encodePlaylistFolders(localPlaylistFolders)) }
                        toolbarPanel = null
                    }
                    val playerSceneCapture = isPlayerExpanded || isPlayerClosing || playerHasExtent
                    val playerNavigationOccluded by remember { derivedStateOf {
                        playerFullyOccludesNavigation(isPlayerExpanded, isPlayerClosing, playerDragging,
                            playerExpansion.value, playerDragOffsetPx, bottomControlsReady && !playback.isRestoringSession)
                    } }
                    val sheetCoversPage = toolbarPanel == RootToolbarPanel.Profile || toolbarPanel == RootToolbarPanel.NewPlaylist || playlistDetailPanel == "edit" || playlistDetailPanel == "music" || playlistDetailPanel == "queue_music" ||
                        songPlaylistTarget != null || songLyricsTarget != null
                    val backgroundCovered = playerSceneCapture || sheetCoversPage
                    val sheetLightingCovered = mx.starsplayer.music.ui.theme.overlaySuppressesGlassLighting(sheetCoversPage, sheetClosing)
                    val backgroundLightingCovered = mx.starsplayer.music.ui.theme.overlaySuppressesGlassLighting(playerSceneCapture, isPlayerClosing) || sheetLightingCovered
                    SideEffect {
                        glassHdrProbeLibraryRoot = selectedTab == "library" && activeRoute == "library" && !backgroundCovered
                    }


                    StarsSceneBackdropHost(
                        modifier = Modifier.fillMaxSize(),
                        pageBackdrop = listMenuBackdrop,
                        // Sample the already-recorded live page. The player and its
                        // menus own their own backdrop; avoid a duplicate full-screen recording.
                        needsCompositedBackdrop = false,
                        pageFullyOccluded = playerNavigationOccluded,
                        backgroundCovered = backgroundCovered,
                        lightingCovered = backgroundLightingCovered,
                        sampledContent = {
                            CompositionLocalProvider(
                                LocalTabletShowsRootTitle provides (tabletSidebarOpen || tabletSidebarMotion.running),
                                LocalTabletRootTitleVisibility provides { tabletSidebarMotion.sidebarPreviewProgress },
                                LocalTabletLibrarySidebarTitles provides (tabletNavigation && tabletSidebarOpen),
                                LocalTabletLibraryTabTitles provides (tabletNavigation && !tabletSidebarOpen),
                                LocalTabletTopNavigation provides tabletNavigation,
                                LocalSongRowMenus provides rowMenus,
                                LocalSongSwipeRows provides songSwipes,
                                LocalSongSwipeLibraryMembership provides { song -> song.id in savedSongs.ids },
                                LocalAlbumContextMenu provides AlbumContextMenuHooks(
                                    open = { album, preview, locals ->
                                        albumContextMenus.open(AlbumContextSession(preview, albumMenuActions(album), listMenuBackdrop, locals))
                                    },
                                    play = { album, shuffle -> albumMenuActions(album).play?.invoke(shuffle) },
                                ),
                                LocalHomeArtworkMotionAllowed provides (!isPlayerExpanded && dynamicArtworkEnabled),
                                LocalDynamicArtworkEnabled provides dynamicArtworkEnabled,
                                LocalArtistCoverSource provides artistCoverSource,
                                LocalCoverIndexState provides localCoverIndex,
                                LocalOpenSongAlbum provides { song -> openSongAlbum(song, fromPlayer = false) },
                                LocalOpenSongPlaylist provides { song -> openSongPlaylist(song) },
                                LocalOpenSongCredits provides { song -> openSongCredits(song, fromPlayer = false) },
                                LocalSongMenuDestinations provides resolveSongMenu,
                                LocalQueueActionNotice provides ::notifyLibraryAction,
                                LocalOpenSongArtist provides { artist -> openSongArtist(artist, fromPlayer = false) },
                            ) {
                            // Keep the viewport and its glass sampling edge to edge. Only
                            // controls/scroll content carry the landscape safe insets.
                            TabletPageViewport(tabletNavigation, tabletSidebarInset,
                                if (tabletSidebarDocked && tabletSidebarOpen) tabletSidebarWidth else 0.dp,
                                tabletSidebarMotion.running || tabletSidebarMotion.expanded != tabletSidebarOpen,
                                fullDockInset = if (tabletSidebarDocked) tabletSidebarWidth else 0.dp) {
                            SongRowMenuHost(rowMenus) { song -> song.id in savedSongs.ids }
                            AlbumContextMenuHost(albumContextMenus)
                            StarsNavigationChrome(
                                tab = selectedTab,
                                route = activeRoute,
                                fromRoute = chromeFrom.takeIf { linkedRouteChrome },
                                chromeProgress = if (linkedRouteChrome) ({ chromeProgress.floatValue }) else null,
                                actionsEnabled = !chromeInMotion && !playerSceneCapture,
                                chromeDarkness = chromeDarkness,

                                sharedControlDarkness = sharedChromeDarkness.takeIf { coverPaletteInUse },
                                rootTitleState = when (selectedTab) {
                                    "browse" -> rootScrollStates.browseListState
                                    "library" -> rootScrollStates.libraryScrollState
                                    "search" -> rootScrollStates.searchListState
                                    else -> rootScrollStates.homeListState
                                },
                                rootHeadingMotion = when (selectedTab) {
                                    "browse" -> browseHeading
                                    "library" -> libraryHeading
                                    "search" -> searchHeading
                                    else -> homeHeading
                                },
                                statusTop = pageStatusBarInset, realStatusTop = statusBarInset, tabletSidebarOpen = tabletSidebarOpen, tabletRootToolbarTop = (statusBarInset + 8.dp).takeIf { tabletNavigation },
                                landscapeRootHeading = phoneLandscape && activeRoute == selectedTab && selectedTab != "search",
                                pageScroll = activePageScrollState,
                                listSearch = activeListSearch,
                                statusMaskRouteInMotion = { maskRoute ->
                                    val frame = when (selectedTab) {
                                        "browse" -> browseMotion
                                        "library" -> libraryMotion
                                        "search" -> searchMotion
                                        else -> homeMotion
                                    }.frame.value
                                    frame.phase != io.github.neoruaa.glasmio.scaffold.GlasmioNavigationPhase.Idle &&
                                        (frame.fromEntryKey == maskRoute || frame.toEntryKey == maskRoute)
                                },

                                filterFor = { category -> when (category) {
                                    LibraryCategory.Songs -> librarySongFilter
                                    LibraryCategory.Albums -> libraryAlbumFilter
                                    LibraryCategory.Artists -> libraryArtistFilter
                                    LibraryCategory.Playlists -> activeFolderView?.filter ?: extraLibraryFilters[category] ?: LibraryFilter.All
                                    else -> extraLibraryFilters[category] ?: LibraryFilter.All
                                } },
                                sortFor = { category -> when (category) {
                                    LibraryCategory.Albums -> libraryAlbumSortOrder
                                    LibraryCategory.Songs -> librarySongSortOrder
                                    LibraryCategory.Playlists -> activeFolderView?.order ?: extraLibrarySorts[category] ?: LibrarySortOrder(LibrarySort.Title)
                                    else -> extraLibrarySorts[category] ?: LibrarySortOrder(libraryMenuSpec(category).defaultSort)
                                } },
                                gridFor = { category -> if (category == LibraryCategory.Albums) libraryAlbumGrid
                                    else if (category == LibraryCategory.Playlists && activeFolderView != null) activeFolderView.grid else extraLibraryGrids[category] ?: libraryMenuSpec(category).defaultGrid },
                                onFilter = { category, filter -> when (category) {
                                    LibraryCategory.Songs -> librarySongFilter = filter
                                    LibraryCategory.Albums -> libraryAlbumFilter = filter
                                    LibraryCategory.Artists -> libraryArtistFilter = filter
                                    LibraryCategory.Playlists -> if (activeFolderId != null && activeFolderView != null) {
                                        playlistFolderViews[activeFolderId] = activeFolderView.copy(filter = filter)
                                    } else extraLibraryFilters[category] = filter
                                    else -> extraLibraryFilters[category] = filter
                                } },
                                onSort = { category, sort ->
                                    if (category == LibraryCategory.Albums) {
                                        val next = libraryAlbumSortOrder.select(sort)
                                        libraryAlbumSort = next.option
                                        libraryAlbumReversed = next.reversed
                                        if (libraryAlbumGrid) rootScrollStates.libraryAlbumsState.requestScrollToItem(0)
                                        else rootScrollStates.libraryAlbumListState.requestScrollToItem(0)
                                    } else if (category == LibraryCategory.Songs) {
                                        val next = librarySongSortOrder.select(sort)
                                        librarySongSort = next.option
                                        librarySongReversed = next.reversed
                                        rootScrollStates.librarySongsListState.requestScrollToItem(0)
                                    } else if (category == LibraryCategory.Playlists && activeFolderId != null && activeFolderView != null) {
                                        playlistFolderViews[activeFolderId] = activeFolderView.copy(order = activeFolderView.order.select(sort))
                                    } else {
                                        extraLibrarySorts[category] = (extraLibrarySorts[category]
                                            ?: LibrarySortOrder(libraryMenuSpec(category).defaultSort)).select(sort)
                                        if (category == LibraryCategory.Compilations) {
                                            if (extraLibraryGrids[category] != false) rootScrollStates.libraryCompilationsGridState.requestScrollToItem(0)
                                            else rootScrollStates.libraryCompilationsListState.requestScrollToItem(0)
                                        }
                                    }
                                },
                                onGrid = { category, grid ->
                                    if (category == LibraryCategory.Albums) libraryAlbumGrid = grid
                                    else if (category == LibraryCategory.Playlists && activeFolderId != null && activeFolderView != null) {
                                        playlistFolderViews[activeFolderId] = activeFolderView.copy(grid = grid)
                                    } else extraLibraryGrids[category] = grid
                                },
                                album = chromeAlbum,
                                albumActions = chromeAlbum?.let(::albumMenuActions),
                                  usePageGlassPalette = pageGlassPalette,
                                artist = when {
                                    isLibraryArtistDetail(activeRoute) -> savedCatalog.groups[artistContentRoute(activeRoute)]
                                    isFullArtistDetail(activeRoute) -> hubCatalog.groups[activeRoute]
                                    else -> null
                                },
                                creditsSong = songCreditsId(activeRoute)?.let(allPlaylistSongs::get),
                                creditsSongInLibrary = songCreditsId(activeRoute)?.let { it in savedSongs.ids } == true,
                                editingCredits = editingCredits, onEditCredits = { creditRosterEditor.begin(it.id) },
                                onFinishCredits = creditRosterEditor::finish,
                                onCreditsSongAdd = addToLibrary, onCreditsSongRemove = removeFromLibrary,
                                artistLiked = artistContentRoute(activeRoute) in likedArtistRoutes,
                                artistPinned = artistContentRoute(activeRoute) in pinnedArtistRoutes,
                                artistReduced = artistContentRoute(activeRoute) in reducedArtistRoutes,
                                artistDisplay = artistAlbumDisplay(artistContentRoute(activeRoute)),
                                onArtistFavorite = { toggleArtistFavorite(artistContentRoute(activeRoute)) },
                                onArtistPin = {
                                    val route = artistContentRoute(activeRoute)
                                    pinnedArtistRoutes = if (route in pinnedArtistRoutes) pinnedArtistRoutes - route else pinnedArtistRoutes + route
                                    libraryPreferences.edit { putStringSet("pinned_artist_routes", pinnedArtistRoutes) }
                                    recordLibraryPin(libraryPreferences, route, route in pinnedArtistRoutes)
                                },
                                onArtistReduce = {
                                    val route = artistContentRoute(activeRoute)
                                    reducedArtistRoutes = if (route in reducedArtistRoutes) reducedArtistRoutes - route else reducedArtistRoutes + route
                                    libraryPreferences.edit { putStringSet("reduced_artist_routes", reducedArtistRoutes) }
                                },
                                onArtistDisplay = { display ->
                                    val route = artistContentRoute(activeRoute)
                                    artistAlbumDisplays[route] = display
                                    libraryPreferences.edit { putString("artist_albums:" + route, display.encode()) }
                                },
                                onOpenFullArtist = { artist -> pushHubRoute(selectedTab, activeBackStack, artist.route) },
                                darkChrome = chromeDark,
                                onAlbumShare = { shareHubAlbum(context, it) },
                                chartActions = preparedBrowseFeed.value?.charts?.firstOrNull { selectedTab == "browse" && it.shelf.route == activeRoute && it.tracks.isNotEmpty() }?.let { chart ->
                                    val chartTitle = stringResource(chart.shelf.label)
                                    BrowseChartActions(
                                        share = { shareLocalPlaylist(context, chartTitle, chart.tracks) },
                                        play = { shuffle -> playCollection(chart.tracks, shuffle) },
                                        canAdd = !savedSongs.containsAlbum(chart.tracks),
                                        add = { addExplicitLibrarySongs(chart.tracks.map(DeviceSong::id)); notifyLibraryAction(R.string.library_added) })
                                },

                                onBack = { if (editingCredits) creditRosterEditor.finish() else popTabRoute(selectedTab, activeBackStack) },
                                backDestinations = tabBackIndices(activeBackStack.size).map { index ->
                                    val ancestor = activeBackStack[index]
                                    val content = artistContentRoute(artistSongsContentRoute(albumContentRoute(ancestor)))
                                    val label = when (ancestor) {
                                        "home" -> R.string.tab_home
                                        "browse" -> R.string.tab_browse
                                        "library" -> R.string.tab_library
                                        "search" -> R.string.tab_search
                                        "allSongs" -> R.string.all_songs
                                        else -> LibraryCategory.byRoute[ancestor]?.title ?: HubShelf.byRoute[ancestor]?.label
                                    }
                                    val title = if (label != null) stringResource(label) else {
                                        savedRecommendations.firstOrNull { it.route == ancestor }?.title
                                            ?: favoritePlaylistTitle.takeIf { isFavoriteSongsPlaylistRoute(ancestor) }
                                                ?: playlistNameForRoute(ancestor)
                                            ?: playlistFolderId(ancestor)?.let { id -> localPlaylistFolders.firstOrNull { it.id == id }?.name }
                                            ?: songCreditsId(ancestor)?.let(allPlaylistSongs::get)?.title
                                            ?: hubCatalog.genresByRoute[content]?.title
                                            ?: hubCatalog.groups[content]?.title
                                            ?: stringResource(R.string.hub_media_library)
                                    }
                                    TabBackDestination(index, title)
                                },
                                onBackDestination = { index -> returnWithinTab(selectedTab, activeBackStack, index) },
                                onProfile = { toolbarPanel = RootToolbarPanel.Profile },
                                playlistAnchor = playlistSheetAnchor,
                                onNewPlaylist = { toolbarPanel = RootToolbarPanel.NewPlaylist; playlistMorphProbe("root_new_playlist_state") },
                                onNewPlaylistFolder = { toolbarPanel = RootToolbarPanel.NewPlaylistFolder },
                                playlistActions = detailActions,
                                folderActions = folderActions,
                                onEntrySettings = {
                                    libraryRootEditor.draft = LibraryEntryDraft(libraryRootEditor.order, libraryRootEditor.hidden)
                                    rootScrollStates.libraryScrollState.requestScrollToItem(0)
                                },
                                editingLibraryEntries = selectedTab == "library" && activeRoute == "library" && libraryRootEditor.editing,
                                hasPinnedItems = rootPinnedItems.isNotEmpty(),
                                onEditPinnedItems = {
                                    libraryRootEditor.editingPins = true
                                    rootScrollStates.libraryScrollState.requestScrollToItem(0)
                                },
                                onFinishEntries = {
                                    libraryRootEditor.editingPins = false
                                    libraryRootEditor.draft?.let { draft ->
                                        libraryRootEditor.hidden = draft.hidden
                                        libraryRootEditor.order = draft.order
                                        libraryPreferences.edit {
                                            putStringSet("hidden_category_routes", draft.hidden)
                                            putString("library_entry_order", draft.order.joinToString(",") { it.route })
                                            putBoolean("extra_library_entries_configured", true)
                                        }
                                    }
                                    libraryRootEditor.draft = null
                                },
                                backdrop = listMenuBackdrop,
                                modifier = Modifier.graphicsLayer {
                                    alpha = if (bottomControlsReady) 1f else 0f
                                },
                            ) {
                            // Root tabs replace the viewport in one composition. Never fade
                            // the card-bearing page against the window or retain a second
                            // drawable page. The tab bar has its own independent animation.
                            residentNavigationBody {
                            key(selectedTab, if (selectedTab == "library") sidebarCategoryEpoch else 0) {
                            val tab = selectedTab
                            tabPageState.SaveableStateProvider(tab) {
                                Box(Modifier.fillMaxSize()) {
                                    val tabBackStack = when (tab) {
                                        "browse" -> browseBackStack
                                        "library" -> libraryBackStack
                                        "search" -> searchBackStack
                                        else -> homeBackStack
                                    }
                                    val openHubRoute: (String) -> Unit = { route ->
                                        pushHubRoute(tab, tabBackStack, route)
                                    }
                                    val hubRow: @Composable (DeviceSong, List<DeviceSong>) -> Unit = { song, tracks ->
                                        DeviceSongRow(song, listMenuBackdrop,
                                            onPlay = { playHubTrack(song, tracks) }, onAdd = addToLibrary, onRemove = removeFromLibrary)
                                    }
                                    val normalPageGround = starsPageBackground()
                                    val hubPageModifier = Modifier.fillMaxSize().background(normalPageGround)
                                    SongPageNavDisplay(
                                        backStack = tabBackStack,
                                        swipeBackEnabled = tab == selectedTab && !playerOwnsSystemBack(isPlayerExpanded, isPlayerClosing),
                                        motion = when (tab) {
                                            "browse" -> browseMotion
                                            "library" -> libraryMotion
                                            "search" -> searchMotion
                                            else -> homeMotion
                                        },
                                        modifier = Modifier.fillMaxSize(),
                                        albumCardMotion = albumMotion,
                                        retainedRoot = "search".takeIf { tab == "search" },
                                        navigationTab = tab,

                                        dismissAlbumPage = { from, to -> tabAlbumPageReturns[from] == to },
                                        onBack = {
                                            when {
                                                tab != selectedTab || isPlayerClosing -> Unit
                                                isPlayerExpanded && (queueOpen || lyricsOpen) -> closePlayerPane()
                                                isPlayerExpanded -> closePlayer()
                                                tab == "library" && activeListSearch?.active == true -> activeListSearch.close()
                                                creditRosterEditor.editingSongId == songCreditsId(tabBackStack.last()) && creditRosterEditor.editingSongId != null -> creditRosterEditor.finish()
                                                tabBackStack.size > 1 -> popTabRoute(tab, tabBackStack)
                                            }
                                        },
                                        entryProvider = { route ->
                                            NavEntry(route, contentKey = route,
                                                metadata = when {
                                                    albumMotion.source(route) != null -> albumCardNavigationMotion {
                                                        tabAlbumPageReturns[route] != null
                                                    }
                                                    albumMotion.isCentered(tab, route) -> centeredCardNavigationMotion()

                                                    else -> emptyMap()
                                                }) {
                                                // NavEntry reuses its initial lambda after rotation; use live viewport insets.
                                                val libraryCollectionTitle = if (tab == "library") libraryNavigationCollectionTitle(route, currentLibraryData.catalog, localPlaylistFolders) else null
                                                val collectionTitleInSidebar = LocalTabletLibrarySidebarTitles.current && libraryCollectionTitle != null
                                                val collectionTitleInTab = LocalTabletLibraryTabTitles.current && libraryCollectionTitle != null
                                                val statusBarInset = if (collectionTitleInSidebar) currentRealStatusBarInset else retainedTabStatusBarInset
                                                val contentBottomInset by currentContentBottomInset
                                                val rootBackdropOwner = remember(route) { Any() }
                                                val isRoot = route == tab && rootSidebarBodies.isRoot(route)
                                                DisposableEffect(route, rootBackdropOwner) {
                                                    if (isRoot) rootSidebarBodies.attach(route, rootBackdropOwner)
                                                    onDispose {
                                                        if (isRoot) rootSidebarBodies.detach(route, rootBackdropOwner)
                                                        if (tabAlbumPageReturns.remove(route) != null) albumMotion.discardOrigin(route)
                                                    }
                                                }
                                                val scrollKey = tab to route
                                                CompositionLocalProvider(LocalPlayingRowSource provides playbackListSourceKey(tab, route),
                                                    LocalTabletCollectionTitleInTab provides collectionTitleInTab,
                                                    LocalTabletCollectionTitleInToolbar provides collectionTitleInSidebar) {
                                                key(tabScrollResetKeys[scrollKey] ?: 0) {
                                                val routeList = rememberLazyListState()
                                                val listSearch = if (tab == "library") librarySearchCategory(route)?.let { category ->
                                                    rememberSaveable(tab, route, saver = LibraryListSearchState.Saver) { LibraryListSearchState(category) }
                                                } else null
                                                DisposableEffect(route, listSearch) {
                                                    if (listSearch != null) libraryListSearchStates[route] = listSearch
                                                    onDispose {
                                                        if (libraryListSearchStates[route] === listSearch) libraryListSearchStates.remove(route)
                                                    }
                                                }
                                                DisposableEffect(scrollKey, routeList) {
                                                    hubDetailScrolls[scrollKey] = routeList
                                                    onDispose {
                                                        if (hubDetailScrolls[scrollKey] === routeList) hubDetailScrolls.remove(scrollKey)
                                                    }
                                                }
                                                AlbumArtworkScene(
                                                    statusMaskRoute = route,
                                                    // Only the foreground route participates. Retained pages and
                                                    // the outgoing side of a transition must not drive the tab bar.
                                                    modifier = if (route == activeRoute) navigationCollapseGesture else Modifier,
                                                ) {
                                                MediaCatalogHandoff(
                                                    loading = showPageContentLoading(
                                                        catalogLoading = currentMediaCatalogLoading,
                                                        hasPermission = currentHubPermission,
                                                        hasCatalogSongs = currentHubData.catalog.songs.isNotEmpty(),
                                                        route = route,
                                                        homeFeedReady = currentHomeFeedReady,
                                                        browseFeedReady = currentBrowseFeedReady,
                                                        browseDiscoveryReady = currentDiscoveryReady,
                                                        searchLandingReady = currentSearchGenreReady || currentSearchPresent,
                                                    ),
                                                    ground = normalPageGround,
                                                    watchInitialArtwork = tab == selectedTab && route == tabBackStack.lastOrNull() &&
                                                        albumMotion.source(route) == null && !albumMotion.isCentered(tab, route) &&
                                                        !(route == "search" && currentSearchPresent),
                                                    onFirstContentReady = {
                                                        if (tab == selectedTab && route == tabBackStack.lastOrNull()) {
                                                            initialNavigationContentReady = true
                                                            if (isRoot) rootSidebarBodies.markReady(route, rootBackdropOwner)
                                                        }
                                                    },
                                                    loader = {
                                                    // The loader and prepared content overlap until the
                                                    // artwork handoff completes. Never let them compete
                                                    // for a single raw backdrop, or sample a stale body.
                                                    DisposableEffect(route, rootBackdropOwner) {
                                                        if (isRoot) rootSidebarBodies.showLoader(route, rootBackdropOwner)
                                                        onDispose {
                                                            if (isRoot) rootSidebarBodies.hideLoader(route, rootBackdropOwner)
                                                        }
                                                    }
                                                    val root = when (route) {
                                                        "home" -> R.string.tab_home to homeHeading
                                                        "browse" -> R.string.tab_browse to browseHeading
                                                        "library" -> R.string.tab_library to libraryHeading
                                                        "search" -> R.string.tab_search to searchHeading
                                                        else -> null
                                                    }
                                                    if (root != null) {
                                                        val (title, heading) = root
                                                        val scroll = rememberLazyListState()
                                                        RootTabPage(
                                                            stringResource(title), scroll, currentTabStatusBarInset,
                                                            pull = { listEdgePullPx }, modifier = hubPageModifier,
                                                            bottom = contentBottomInset, headingMotion = heading,
                                                            compactLandscapeHeading = currentPhoneLandscape && route != "search",
                                                        ) {
                                                            RootTabLoadingContent(scroll, currentTabStatusBarInset, contentBottomInset)
                                                        }
                                                    } else {
                                                        GlobalLoadingPage(hubPageModifier.padding(
                                                            top = currentTabStatusBarInset, bottom = contentBottomInset,
                                                        ))
                                                    }
                                                    },
                                                ) {
                                                if (route == "home") {
                                                    RootTabPage(stringResource(R.string.tab_home), rootScrollStates.homeListState, currentTabStatusBarInset,
                                                        pull = { listEdgePullPx }, modifier = hubPageModifier, bottom = contentBottomInset,
                                                        headingMotion = homeHeading, compactLandscapeHeading = currentPhoneLandscape,
                                                        tabletSidebarBackdrop = rootSidebarBodies.body("home"),
                                                        tabletSidebarCaptureEnabled = tab == selectedTab && route == tabBackStack.lastOrNull()) {
                                                        HubHome(currentHubData, rootScrollStates.homeListState, Modifier.fillMaxSize(), currentTabStatusBarInset,
                                                            contentBottomInset, currentHubPermission, audioAccess.request, openHubRoute,
                                                            reducedArtists = reducedArtistRoutes, reducedAlbums = reducedAlbumRoutes,
                                                            phoneLandscape = currentPhoneLandscape, favorites = currentHomeFavorites, reducedSongs = playback.reducedSongIds,
                                                            preparedFeed = presentedHomeFeed,
                                                            recentHomeCards = presentedHomeRecents,
                                                            onRecentPlaylist = ::openRecentPlaylist,
                                                            recentPlaylistCoverFor = { name -> libraryPreferences.getString("cover:" + playlistKey(name), null)?.let(Uri::parse) },
                                                            recentPlaylistAlbumIdsFor = { name -> playlistArtworkAlbums[name].orEmpty() },
                                                            onRecommendation = { entry ->
                                                                homeRecommendationEntries[entry.route] = entry
                                                                openHubRoute(entry.route)
                                                            },
                                                            onArtistStation = { mix, title ->
                                                                if (mix.tracks.isNotEmpty()) {
                                                                    playback.requestNewPlayback(artistRadioQueue(playback.queue, mix, title, reducedSongs = playback.reducedSongIds))
                                                                }
                                                            })
                                                    }
                                                } else if (route == "browse") {
                                                    RootTabPage(stringResource(R.string.tab_browse), rootScrollStates.browseListState, currentTabStatusBarInset,
                                                        pull = { listEdgePullPx }, modifier = hubPageModifier, bottom = contentBottomInset, headingMotion = browseHeading, compactLandscapeHeading = currentPhoneLandscape,
                                                        ground = normalPageGround,
                                                        tabletSidebarBackdrop = rootSidebarBodies.body("browse"),
                                                        tabletSidebarCaptureEnabled = tab == selectedTab && route == tabBackStack.lastOrNull()) {
                                                        HubBrowse(currentHubData, currentDiscovery, rootScrollStates.browseListState, rootScrollStates.browseUpdateRailState, rootScrollStates.browseChartRailState, Modifier.fillMaxSize(), currentTabStatusBarInset,
                                                            contentBottomInset, currentHubPermission, audioAccess.request, openHubRoute, playHubTrack, currentMediaCatalogLoading,
                                                            preparedFeed = preparedBrowseFeed, row = { song, tracks, divider ->
                                                                DeviceSongRow(song, listMenuBackdrop, onPlay = { playHubTrack(song, tracks) },
                                                                    onAdd = addToLibrary, onRemove = removeFromLibrary, browseShelfRow = true, browseShelfDivider = divider)
                                                            })
                                                    }
                                                } else if (tab == "browse" && HubShelf.byRoute[route] in browseChartShelves) {
                                                    val shelf = HubShelf.byRoute.getValue(route)
                                                    val loadedFeed = preparedBrowseFeed.value
                                                    val visibleChart = loadedFeed?.charts?.firstOrNull { it.shelf == shelf }
                                                    var lastValidChart by remember(shelf) { mutableStateOf(visibleChart) }
                                                    if (visibleChart != null) SideEffect { lastValidChart = visibleChart }
                                                    LaunchedEffect(loadedFeed, visibleChart, route, activeRoute, selectedTab) {
                                                        if (loadedFeed != null && visibleChart == null && route == activeRoute && selectedTab == tab) {
                                                            popTabRoute(tab, activeBackStack)
                                                        }
                                                    }
                                                    // Keep the last valid pose during the exit transition, never crash on an expired chart.
                                                    val tracks = (visibleChart ?: lastValidChart)?.tracks.orEmpty()
                                                    val title = stringResource(shelf.label)
                                                    val ranked = remember(tracks) { tracks.mapIndexed { index, song -> song.id to index + 1 }.toMap() }
                                                    val ids = remember(tracks) { tracks.map(DeviceSong::id) }
                                                    AlbumCard(route, albumMotion, statusBarInset,
                                                        navigation = browseMotion,
                                                        active = tab == selectedTab && route == activeRoute && !isPlayerExpanded && !isPlayerClosing && !chromeInMotion,
                                                        canPull = { !routeList.canScrollBackward },
                                                        closingAsPage = { tabAlbumPageReturns[route] != null },
                                                        retainedInStack = { route in tabBackStack },
                                                        detailListState = routeList,
                                                        fullBleedRecommendation = true,
                                                    ) {
                                                    LocalPlaylistDetail(title, null, 0L, routeList, statusBarInset, currentContentBottomInset,
                                                        tracks, emptyList(), incomingPalette = browseChartPalette(shelf),
                                                        onAddMusic = {}, onAddSuggestion = {}, onRefresh = {}, onPreview = {},
                                                        onPlayCollection = { shuffle -> playCollection(tracks, shuffle) },
                                                        allAdded = savedSongs.containsAlbum(tracks), onAddAll = {
                                                            addExplicitLibrarySongs(ids)
                                                            notifyLibraryAction(R.string.library_added)
                                                        },
                                                        onRemoveAll = { removeLibrarySongs(ids.toSet()) },
                                                        row = { song -> DeviceSongRow(song, listMenuBackdrop,
                                                            onPlay = { playHubTrack(song, tracks) },
                                                            onAdd = addToLibrary, onRemove = removeFromLibrary, playlistDetailRow = true,
                                                            browseChartRank = ranked[song.id]) },
                                                        editable = false, publisher = "Stars Player", chartDescription = browseChartDescription(shelf, currentHubData.chartDay),
                                                        heroArtwork = { art ->
                                                            val atTop by remember(routeList) { derivedStateOf { routeList.firstVisibleItemIndex == 0 && routeList.firstVisibleItemScrollOffset < 300 } }
                                                            BrowseChartField(shelf, art, active = route == activeRoute && tab == selectedTab && !isPlayerExpanded && !isPlayerClosing && !chromeInMotion && atTop)
                                                        })
                                                    }
                                                } else if ((tab == "home" && (isHomeRecommendationRoute(route) || homeRecommendationEntries[route] != null)) || (tab == "library" && isLibraryRecommendationRoute(route))) {
                                                    val libraryRecord = savedRecommendations.firstOrNull { it.route == route }
                                                    val entry = when (tab) {
                                                        "library" -> libraryRecord?.entry(currentHubData.catalog)
                                                        "home" -> homeRecommendationEntries[route]
                                                        else -> null
                                                    }
                                                    if (entry != null && entry.tracks.isNotEmpty()) {
                                                        val title = entry.displayTitle()
                                                        val publisher = if (libraryRecord != null) libraryRecord.subtitle
                                                            else if (tab == "home") "Stars Player"
                                                            else listOf("Stars Player", entry.styleName()).filter { it.isNotBlank() }.joinToString(" ")
                                                        val sourceRoute = libraryRecord?.source ?: entry.route
                                                        val trackIds = entry.tracks.map(DeviceSong::id)
                                                        val savedPlaylist = discoveryPlaylistName(sourceRoute)
                                                        val personal = isHomeRecommendationRoute(sourceRoute)
                                                        val personalRecord = savedRecommendations.firstOrNull { it.source == sourceRoute }
                                                        val collectionSaved = if (personal) personalRecord?.tracks == trackIds else savedPlaylist != null && playlistTrackIds(savedPlaylist).containsAll(trackIds)
                                                        val fullyAdded = collectionSaved && savedSongs.containsAlbum(entry.tracks)
                                                        val source = PlaybackQueueSource(PlaybackSourceKind.CuratedPlaylist, title, collectionRoute = libraryRecord?.route ?: entry.route)
                                                        fun markPlayed() {
                                                            if (personal) updateRecommendations(savedRecommendations.map { if (it.source == sourceRoute) it.copy(lastPlayed = System.currentTimeMillis()) else it })
                                                            else discoveryPlaylistName(sourceRoute)?.let { name ->
                                                                libraryPreferences.edit { putLong("playlist_played:" + playlistKey(name), System.currentTimeMillis()) }
                                                                playlistRevision++
                                                            }
                                                        }
                                                        AlbumCard(route, albumMotion, statusBarInset,
                                                            navigation = if (tab == "library") libraryMotion else if (tab == "browse") browseMotion else homeMotion,
                                                            active = tab == selectedTab && route == activeRoute && !isPlayerExpanded && !isPlayerClosing && !chromeInMotion,
                                                            canPull = { !routeList.canScrollBackward },
                                                            closingAsPage = { tabAlbumPageReturns[route] != null },
                                                            retainedInStack = { route in tabBackStack },
                                                            fullBleedRecommendation = personal,
                                                        ) {
                                                        LocalPlaylistDetail(title, null, entry.updatedAt, routeList, statusBarInset, currentContentBottomInset,
                                                            entry.tracks, emptyList(),
                                                            incomingPalette = currentPlaylistPagePalettes[route],
                                                            onAddMusic = {}, onAddSuggestion = {}, onRefresh = {}, onPreview = {},
                                                            onPlayCollection = { shuffle -> playCollection(entry.tracks, shuffle, source); markPlayed() },
                                                            allAdded = fullyAdded,
                                                            onAddAll = {
                                                                if (personal) {
                                                                    updateRecommendations(saveRecommendation(savedRecommendations, sourceRoute, title, publisher, trackIds, System.currentTimeMillis()))
                                                                    if (LibraryCategory.Recommendations.route in libraryRootEditor.hidden) {
                                                                        libraryRootEditor.hidden = libraryRootEditor.hidden - LibraryCategory.Recommendations.route
                                                                        libraryPreferences.edit { putStringSet("hidden_category_routes", libraryRootEditor.hidden); putBoolean("extra_library_entries_configured", true) }
                                                                    }
                                                                    addExplicitLibrarySongs(trackIds)
                                                                } else saveDiscoveryPlaylist(sourceRoute, title, trackIds)
                                                                notifyLibraryAction(R.string.library_added)
                                                            },
                                                            onRemoveAll = { removeLibrarySongs(trackIds.toSet()) },
                                                            row = { song -> DeviceSongRow(song, listMenuBackdrop,
                                                                onPlay = { playFromSource(song, entry.tracks, source); markPlayed() },
                                                                onAdd = addToLibrary, onRemove = removeFromLibrary, playlistDetailRow = true) },
                                                            editable = false, publisher = publisher,
                                                            heroArtwork = if (personal && homeRecommendationStyle(sourceRoute) != null) { art ->
                                                                HomeSavedRecommendationArtwork(entry, art, active = route == activeRoute && tab == selectedTab, fullBleed = true,
                                                                    sharedPhase = albumMotion.artwork(route)?.recommendationPhase)
                                                            } else null)
                                                        }
                                                    } else if (entry != null) {
                                                        BrowseDiscoveryDetail(entry, routeList, statusBarInset, contentBottomInset,
                                                            onPlay = {}, saved = true, onSave = {}, row = {})
                                                    }
                                                } else if (route == "search") {
                                                    val searchLanding: @Composable () -> Unit = {
                                                        HubSearch(currentHubData, rootScrollStates.searchListState, hubPageModifier, currentTabStatusBarInset,
                                                            contentBottomInset, currentHubPermission, audioAccess.request, openSearch, openHubRoute,
                                                            inLibrary = searchInLibrary, onScope = { searchInLibrary = it }, hideSearchBar = currentSearchPresent,
                                                            backdrop = searchLandingBackdrop, motion = searchLandingMotion, headingMotion = searchHeading, pull = { listEdgePullPx }, preparedGenreArt = currentPreparedGenreArt)
                                                    }
                                                    // The search field samples its explicit landing/results layers.
                                                    // No second full-screen capture of this nested navigation entry.
                                                    Box(Modifier.fillMaxSize().stationaryRetainedAlbumSource(searchMotion)) {
                                                        Box(Modifier.fillMaxSize().drawWithContent {
                                                            if (searchFieldMotion.value < .999f) drawContent()
                                                        }) { searchLanding() }
                                                        if (currentSearchPresent) currentActiveSearch(currentSearchInteractive)
                                                    }
                                                } else if (route == "library") {
                                                    val draft = libraryRootEditor.draft
                                                    val editAmount = animateFloatAsState(
                                                        if (draft != null) 1f else 0f, tween(280), label = "Library entry controls",
                                                    )
                                                    val showLibraryRecents by remember(editAmount) {
                                                        derivedStateOf { editAmount.value < 1f / 1.26f }
                                                    }
                                                    var drag by remember { mutableStateOf<LibraryEntryDrag?>(null) }
                                                    val held = drag
                                                    val ordered = draft?.order ?: libraryRootEntries
                                                    val preview = held?.takeUnless { it.released }
                                                    val dropTarget = preview?.target
                                                    val visible = remember(ordered, preview, dropTarget) {
                                                        if (preview == null || dropTarget == null || dropTarget == preview.from) ordered
                                                        else ordered.indices.map { ordered[previewIndex(it, preview.from, dropTarget)] }
                                                    }
                                                    val currentOrder by rememberUpdatedState(ordered)
                                                    val entryBackdrop = rememberLayerBackdrop()
                                                    val entryGround = normalPageGround
                                                    val dragView = LocalView.current
                                                    val tabletColumns = if (isTabletContentLayout()) phoneLandscapeAlbumTiles()?.columns else null
                                                    val entrySides = if (tabletColumns != null && !isTabletLandscapeLayout()) PhoneLandscapeSideInsets(0.dp, 0.dp) else phoneLandscapePageSides(0.dp)
                                                    // Keep the row/drag surface full width, aligning only its visible contents with the tablet grid.
                                                    val entryContentInset = if (tabletColumns != null && !isTabletLandscapeLayout()) phoneLandscapePageSides(0.dp).start else LibraryEntrySideInset
                                                    val entryLandscape = currentPhoneLandscape || isTabletLandscapeLayout()
                                                    val entryColumns = if (entryLandscape) 2 else 1
                                                    val tabletEntrySides = entrySides.takeIf { entryLandscape && tabletColumns != null }
                                                    val entryDirection = androidx.compose.ui.platform.LocalLayoutDirection.current
                                                    LaunchedEffect(draft == null, entryColumns) { drag = null }
                                                    LaunchedEffect(held, held?.released) {
                                                        if (held == null) return@LaunchedEffect
                                                        if (held.released) {
                                                            try { held.settle(rootScrollStates.libraryScrollState,
                                                                currentOrder.indexOf(held.entry).coerceAtLeast(0)) }
                                                            finally { if (drag === held) drag = null }
                                                        } else held.follow(rootScrollStates.libraryScrollState)
                                                    }
                                                    RootTabPage(stringResource(R.string.tab_library), rootScrollStates.libraryScrollState, currentTabStatusBarInset,
                                                        pull = { listEdgePullPx }, modifier = hubPageModifier, bottom = contentBottomInset, headingMotion = libraryHeading, compactLandscapeHeading = currentPhoneLandscape,
                                                        ground = normalPageGround,
                                                        tabletSidebarBackdrop = rootSidebarBodies.body("library"),
                                                        tabletSidebarCaptureEnabled = tab == selectedTab && route == tabBackStack.lastOrNull()) {
                                                        Box(Modifier.fillMaxSize().clipToBounds()
                                                            .libraryEntryHandles(rootScrollStates.libraryScrollState, ordered,
                                                                enabled = draft != null,
                                                                columns = entryColumns, gutter = if (tabletEntrySides != null) 0.dp else entrySides.start, direction = entryDirection, rowContentInset = entryContentInset,
                                                                tabletLaneSides = tabletEntrySides,
                                                                onStart = {
                                                                    if (drag == null) {
                                                                        drag = it
                                                                        dragView.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                                                    }
                                                                },
                                                                onEnd = { item, dropped ->
                                                                    if (drag === item) {
                                                                        item.release()
                                                                        if (dropped && item.from != item.target) {
                                                                            val current = libraryRootEditor.draft
                                                                            if (current?.order == ordered) libraryRootEditor.draft =
                                                                                current.move(item.entry, item.target - item.from)
                                                                        }
                                                                    }
                                                                },
                                                            )) {
                                                        val capture = if (held == null || held.released) Modifier else Modifier
                                                            .layerBackdrop(entryBackdrop, reuseContent = true)
                                                            .trackBackdropPosition(entryBackdrop).background(entryGround)
                                                        LazyVerticalGrid(
                                                            columns = tabletEntrySides?.let(::LibraryEntryGridCells) ?: GridCells.Fixed(2), modifier = Modifier.fillMaxSize().then(capture),
                                                            state = rootScrollStates.libraryScrollState, horizontalArrangement = Arrangement.spacedBy(13.dp),
                                                            userScrollEnabled = held == null,
                                                            contentPadding = PaddingValues(
                                                                top = currentTabStatusBarInset, bottom = contentBottomInset),
                                                        ) {
                                                            item(key = RootTabTitleSlot, span = { GridItemSpan(maxLineSpan) }) {
                                                                Spacer(LocalTabletRootTitleSlotMarker.current.height(if (tabletNavigation) 12.dp else rootLibraryTitleSpace(currentPhoneLandscape)))
                                                            }
                                                            if (draft == null) item(key = "library-pinned", span = { GridItemSpan(maxLineSpan) }) {
                                                                LibraryPinnedSection(libraryPreferences, rootPinnedItems,
                                                                    currentPhoneLandscape,
                                                                    coverFor = { name -> libraryPreferences.getString("cover:" + playlistKey(name), null)?.let(Uri::parse) },
                                                                    albumIdsFor = { name -> playlistArtworkAlbums[name].orEmpty() },
                                                                    onOpen = openHubRoute, onPlay = { song -> playHubTrack(song, listOf(song)) },
                                                                    onGoSong = { song ->
                                                                        libraryRootEditor.targetSongId = song.id
                                                                        librarySongFilter = LibraryFilter.All
                                                                        libraryListSearchStates["librarySongs"]?.close()
                                                                        openHubRoute("librarySongs")
                                                                    },
                                                                    backdrop = listMenuBackdrop,
                                                                    editing = libraryRootEditor.editingPins,
                                                                    onUnpin = ::unpinLibraryItem)
                                                            }
                                                            items(
                                                                count = visible.size, key = { libraryEntryKey(visible[it]) },
                                                                span = { GridItemSpan(if (entryLandscape) 1 else maxLineSpan) },
                                                            ) { index ->
                                                                val category = visible[index]
                                                                val active = held?.entry == category
                                                                LibraryEntryRow(
                                                                    entry = category,
                                                                    draft = draft,
                                                                    editing = draft != null,
                                                                    editAmount = editAmount,
                                                                    modifier = (if (active) Modifier.clearAndSetSemantics { }
                                                                        .drawWithContent { } else animateTrackItem())
                                                                        .then(if (tabletEntrySides != null) Modifier.padding(
                                                                            libraryEntryCellPadding(tabletEntrySides, index % 2))
                                                                        else Modifier.padding(
                                                                            start = if (index % 2 == 0) entrySides.start else 0.dp,
                                                                            end = if (index % 2 == 1) entrySides.end else 0.dp,
                                                                        )),
                                                                                                                                        capsule = entryLandscape, contentInset = entryContentInset,
                                                                    onOpen = { openHubRoute(category.route) },
                                                                    onToggle = { libraryRootEditor.draft = libraryRootEditor.draft?.toggle(category) },
                                                                    onMove = { direction ->
                                                                        val current = libraryRootEditor.draft
                                                                        val next = current?.move(category, direction)
                                                                        if (next != null && next != current) {
                                                                            libraryRootEditor.draft = next
                                                                            true
                                                                        } else false
                                                                    },
                                                                )
                                                            }
                                                            if (showLibraryRecents) recentLibraryItemsSection(
                                                                renderedLibraryRecents,
                                                                coverFor = { name -> libraryPreferences.getString("cover:" + playlistKey(name), null)?.let(Uri::parse) },
                                                                albumIdsFor = { name -> playlistArtworkAlbums[name].orEmpty() },
                                                                onOpen = openHubRoute,
                                                                editAmount = editAmount,
                                                                editing = draft != null,
                                                                phoneLandscape = currentPhoneLandscape,
                                                                tabletColumns = tabletColumns,
                                                            )
                                                        }
                                                        if (held != null) {
                                                            val faceWidth = with(density) { held.faceWidth.toDp() }
                                                            val placement = Modifier.offset { IntOffset(held.left.roundToInt(), held.top.roundToInt()) }
                                                                .then(if (entryLandscape) Modifier.width(faceWidth) else Modifier.fillMaxWidth())
                                                            Box(placement) {
                                                                val capsuleShape = androidx.compose.foundation.shape.CircleShape
                                                                val liftShape = if (entryLandscape) Modifier.fillMaxWidth().height(43.dp).clip(capsuleShape)
                                                                    else Modifier.matchParentSize()
                                                                val entryInk = GlasmioTheme.colors.content
                                                                if (entryLandscape) {
                                                                    Box(Modifier.fillMaxWidth().height(43.dp).graphicsLayer { alpha = held.lift }
                                                                        .shadow(7.dp, capsuleShape, clip = false).clip(capsuleShape).background(entryGround))
                                                                }
                                                                // A released card lands on a stable face, never on a stale texture
                                                                // recorded before the grid updated its item order.
                                                                if (held.released) {
                                                                    Box(liftShape.background(entryGround)
                                                                        .background(entryInk.copy(alpha = if (entryLandscape) .053f else 0f)))
                                                                } else {
                                                                    Box(liftShape.then(if (entryLandscape) Modifier else Modifier.liftedQueueShadow())
                                                                        .background(entryGround).queueReorderGlass(entryBackdrop) {
                                                                            drawRect(entryGround.copy(alpha = .42f))
                                                                            if (entryLandscape) drawRect(entryInk.copy(alpha = .053f))
                                                                        })
                                                                }
                                                                LibraryEntryRow(
                                                                    entry = held.entry, draft = draft, editing = true,
                                                                    editAmount = editAmount, lifted = true,
                                                                    modifier = Modifier.fillMaxWidth().clearAndSetSemantics { },
                                                                    capsule = entryLandscape, contentInset = entryContentInset,
                                                                    onOpen = {}, onToggle = {}, onMove = { false },
                                                                )
                                                            }
                                                        }
                                                        }
                                                    }

                                                } else if (tab == "library" && route == LibraryCategory.RecentlyAdded.route) {
                                                    LibraryRecentItemsPage(renderedLibraryRecents, routeList, statusBarInset, contentBottomInset,
                                                        coverFor = { name -> libraryPreferences.getString("cover:" + playlistKey(name), null)?.let(Uri::parse) },
                                                        albumIdsFor = { name -> playlistArtworkAlbums[name].orEmpty() },
                                                        onOpen = openHubRoute, onBrowse = browseFromLibrary)
                                                } else if (tab == "library" && isPlaylistCollectionRoute(route)) {
                                                    val parent = playlistFolderId(route)
                                                    val selected = LibraryCategory.Playlists
                                                    val folderView = parent?.let { playlistFolderViews[it] ?: PlaylistFolderView() }
                                                    val filter = folderView?.filter ?: extraLibraryFilters[selected] ?: LibraryFilter.All
                                                    val order = folderView?.order ?: extraLibrarySorts[selected] ?: LibrarySortOrder(libraryMenuSpec(selected).defaultSort)
                                                    val grid = folderView?.grid ?: extraLibraryGrids[selected] ?: libraryMenuSpec(selected).defaultGrid
                                                    val data = playlistEntriesState
                                                    val visible = remember(data, parent, filter, order, libraryLocale) {
                                                        localPlaylistEntriesIn(data, parent, filter, order, libraryLocale)
                                                    }
                                                    val title = data.firstOrNull { parent != null && it.folderId == parent }?.name
                                                        ?: stringResource(R.string.library_playlists)
                                                    val folderPlaylistCounts = remember(data) { playlistFolderPlaylistCounts(data) }
                                                    PlaylistCollectionPage(title, visible, routeList, statusBarInset, contentBottomInset, grid,
                                                        folderPlaylistCounts = folderPlaylistCounts,
                                                        coverFor = { name -> libraryPreferences.getString("cover:" + encodeLocalPlaylists(listOf(name)), null)?.let(Uri::parse) },
                                                        albumIdsFor = { name -> playlistArtworkAlbums[name].orEmpty() },
                                                        onBrowse = browseFromLibrary,
                                                        onResetFilter = if (filter == LibraryFilter.All) null else ({
                                                            if (parent != null && folderView != null) {
                                                                playlistFolderViews[parent] = folderView.copy(filter = LibraryFilter.All)
                                                            } else extraLibraryFilters[selected] = LibraryFilter.All
                                                        }),
                                                        insideFolder = parent != null, search = listSearch,
                                                        onOpen = openHubRoute)
                                                } else if (tab == "library" && isFavoriteSongsPlaylistRoute(route)) {
                                                    val tracks = favoritePlaylistTracks
                                                    val source = PlaybackQueueSource(PlaybackSourceKind.Playlist, favoritePlaylistTitle, collectionRoute = FavoriteSongsPlaylistRoute)
                                                    LocalPlaylistDetail(favoritePlaylistTitle, null, favoritePlaylistUpdated,
                                                        routeList, statusBarInset, currentContentBottomInset, tracks, emptyList(), incomingPalette = null,
                                                        search = listSearch, onAddMusic = {}, onAddSuggestion = {}, onRefresh = {}, onPreview = {},
                                                        onPlayCollection = { shuffle -> playCollection(tracks, shuffle, source) },
                                                        allAdded = savedSongs.containsAlbum(tracks), onAddAll = {
                                                            addExplicitLibrarySongs(tracks.map(DeviceSong::id))
                                                            notifyLibraryAction(R.string.library_added)
                                                        },
                                                        onRemoveAll = { removeLibrarySongs(tracks.map(DeviceSong::id).toSet()) },
                                                        row = { song -> DeviceSongRow(song, listMenuBackdrop,
                                                            onPlay = { playFromSource(song, tracks, source) },
                                                            onAdd = addToLibrary, onRemove = removeFromLibrary,
                                                            playlistDetailRow = true, favoriteIndicator = true,
                                                            onRemovePlaylist = { playback.setFavorite(it.id, false) }) },
                                                        editable = false, favoriteCollection = true)
                                                } else if (tab == "library" && isPlaylistDetailRoute(route)) {
                                                    val name = playlistNameForRoute(route).orEmpty()
                                                    val key = playlistKey(name)
                                                    val entry = remember(playlistEntriesState, name) {
                                                        playlistEntriesState.firstOrNull { it.folderId == null && it.name == name }
                                                    }
                                                    val ids = remember(name, playlistRevision) { playlistTrackIds(name) }
                                                    val trackOrder = remember(name, playlistRevision) { playlistTrackOrder(name) }
                                                    val tracks = remember(allPlaylistSongs, ids, trackOrder, libraryLocale) {
                                                        playlistTracksInOrder(ids.mapNotNull(allPlaylistSongs::get), trackOrder, libraryLocale)
                                                    }
                                                    val allAdded = remember(savedSongs, tracks) { savedSongs.containsAlbum(tracks) }
                                                    val cover = remember(name, playlistRevision) {
                                                        libraryPreferences.getString("cover:" + key, null)?.let(Uri::parse)
                                                    }
                                                    val hidden = remember(name, playlistRevision) {
                                                        libraryPreferences.getBoolean("playlist_reduced:" + key, false)
                                                    }
                                                    val suggested = remember(currentHubData.catalog, ids, playlistSuggestionPage, hidden) {
                                                        if (hidden) emptyList()
                                                        else playlistSuggestions(currentHubData.catalog.newest, ids.toSet(), playlistSuggestionPage)
                                                    }
                                                    AlbumCard(route, albumMotion, statusBarInset, libraryMotion,
                                                        active = tab == selectedTab && route == activeRoute &&
                                                            !isPlayerExpanded && !isPlayerClosing && !chromeInMotion,
                                                        // The first top pull belongs to the common search field.
                                                        // A subsequent pull after it has fully settled may close the playlist.
                                                        canPull = { !routeList.canScrollBackward && (listSearch == null ||
                                                            (listSearch.revealed && !listSearch.active && listSearch.fraction >= .999f &&
                                                                !listSearch.placementLocked)) },
                                                        closingAsPage = { tabAlbumPageReturns[route] != null },
                                                        retainedInStack = { route in tabBackStack },
                                                    ) {
                                                    LocalPlaylistDetail(name,
                                                        cover, entry?.updated ?: 0L,
                                                        routeList, statusBarInset, currentContentBottomInset, tracks, suggested,
                                                        incomingPalette = currentPlaylistPagePalettes[route],
                                                        firstAddPreview = firstPlaylistArtworkName == name,
                                                        firstArtworkAlbum = ids.firstOrNull()?.let { allPlaylistSongs[it]?.albumId },
                                                        search = listSearch,
                                                        onAddMusic = { playlistDetailPanel = "music" },
                                                        onAddSuggestion = { song -> changePlaylistTracks(name, appendPlaylistTracks(ids, listOf(song.id))) },
                                                        onRefresh = { playlistSuggestionPage++ },
                                                        onPreview = { song -> playHubTrack(song, listOf(song)) },
                                                        onPlayCollection = { shuffle ->
                                                            playCollection(tracks, shuffle, PlaybackQueueSource(PlaybackSourceKind.Playlist, name, collectionRoute = localPlaylistRoute(name)))
                                                            libraryPreferences.edit { putLong("playlist_played:" + key, System.currentTimeMillis()) }
                                                            playlistRevision++
                                                        },
                                                        allAdded = allAdded,
                                                        onAddAll = {
                                                            addExplicitLibrarySongs(tracks.map(DeviceSong::id))
                                                            notifyLibraryAction(R.string.library_added)
                                                        },
                                                        onRemoveAll = { removeLibrarySongs(tracks.map(DeviceSong::id).toSet()) },
                                                        row = { song ->
                                                            DeviceSongRow(song, listMenuBackdrop,
                                                                onPlay = {
                                                                    playFromSource(song, tracks, PlaybackQueueSource(PlaybackSourceKind.Playlist, name, collectionRoute = localPlaylistRoute(name)))
                                                                    libraryPreferences.edit { putLong("playlist_played:" + key, System.currentTimeMillis()) }
                                                                    playlistRevision++
                                                                },
                                                                onAdd = addToLibrary, onRemove = removeFromLibrary,
                                                                playlistDetailRow = true,
                                                                onRemovePlaylist = { removed -> changePlaylistTracks(name, playlistTrackIds(name) - removed.id) })
                                                        },
                                                    )
                                                    }
                                                } else if (tab == "library" && route.startsWith("libraryComposer/")) {
                                                    val name = decodeLocalPlaylists(route.removePrefix("libraryComposer/")).firstOrNull()
                                                    LibraryAdditionalCollection(LibraryCategory.Composers, currentLibraryData.catalog, statusBarInset,
                                                        contentBottomInset, onOpen = openHubRoute, row = hubRow,
                                                        onBrowse = browseFromLibrary, composer = name, list = routeList, search = listSearch)
                                                } else if (tab == "library" && route == LibraryCategory.Compilations.route) {
                                                    val selected = LibraryCategory.Compilations
                                                    val filter = extraLibraryFilters[selected] ?: LibraryFilter.All
                                                    val sort = extraLibrarySorts[selected] ?: LibrarySortOrder(libraryMenuSpec(selected).defaultSort)
                                                    val grid = extraLibraryGrids[selected] ?: libraryMenuSpec(selected).defaultGrid
                                                    val catalog = currentLibraryData.catalog
                                                    val allDisplayed = remember(catalog, currentHubData.catalog, favoriteIds, filter, sort, recentAlbumOrder, libraryLocale) {
                                                        libraryCompilationAlbums(catalog, favoriteIds, filter, sort, recentAlbumOrder, libraryLocale, currentHubData.catalog)
                                                    }
                                                    val query = listSearch?.query.orEmpty()
                                                    val displayed = remember(allDisplayed, query) { allDisplayed.filter { libraryListMatches(query, it.title, it.subtitle) } }
                                                    val tracks = remember(displayed) { displayed.flatMap(HubGroup::tracks).distinctBy(DeviceSong::id) }
                                                    val title = stringResource(selected.title)
                                                    val scroll = if (grid) rootScrollStates.libraryCompilationsGridState else rootScrollStates.libraryCompilationsListState
                                                    CollectionScrollChrome(title, scroll, statusBarInset,
                                                        hubPageModifier, search = listSearch) { progress ->
                                                        StarsScrollableBody {
                                                            if (grid) LibraryAlbums(displayed, rootScrollStates.libraryCompilationsGridState, statusBarInset, contentBottomInset,
                                                                onPlay = { playLibraryTracks(tracks, false) },
                                                                onShuffle = { playLibraryTracks(tracks, true) }, titleProgress = { progress.value },
                                                                title = title, search = listSearch, onOpen = openHubRoute)
                                                            else LibraryAlbumList(displayed, rootScrollStates.libraryCompilationsListState, statusBarInset, contentBottomInset,
                                                                onPlay = { playLibraryTracks(tracks, false) },
                                                                onShuffle = { playLibraryTracks(tracks, true) }, titleProgress = { progress.value },
                                                                title = title, search = listSearch, onOpen = openHubRoute)
                                                            LibraryEmptyOverlay(displayed.isEmpty() && query.isBlank(), selected, statusBarInset, contentBottomInset,
                                                            browseFromLibrary, onResetFilter = if (filter == LibraryFilter.Favorites) {
                                                                { extraLibraryFilters[selected] = LibraryFilter.All }
                                                            } else null)
                                                        }
                                                        if (grid) GlasmioVerticalScrollBar(scroll, Modifier.align(Alignment.CenterEnd),
                                                            trackPadding = PaddingValues(top = statusBarInset + 56.dp, bottom = contentBottomInset),
                                                            contentEdgePullPx = listEdgePullPx)
                                                        else {
                                                            val anchors = remember(displayed, sort, currentPhoneLandscape, libraryLocale) {
                                                                if (!sort.option.hasLetterIndex() || !showLibraryLetterIndex(displayed.size)) emptyList()
                                                                else libraryNameAnchors(displayed, libraryLocale,
                                                                    (if (currentPhoneLandscape) 1 else 2) + 1,
                                                                    if (sort.option == LibrarySort.Artist) HubGroup::subtitle else HubGroup::title)
                                                            }
                                                            LibraryIndexOrScrollBar(rootScrollStates.libraryCompilationsListState, anchors, statusBarInset,
                                                                contentBottomInset, listEdgePullPx)
                                                        }
                                                    }
                                                } else if (tab == "library" && route == LibraryCategory.Recommendations.route) {
                                                    val selected = LibraryCategory.Recommendations
                                                    val filter = extraLibraryFilters[selected] ?: LibraryFilter.All
                                                    LibraryRecommendationPage(savedRecommendations, currentHubData.catalog, routeList,
                                                        statusBarInset, contentBottomInset, extraLibraryGrids[selected] ?: libraryMenuSpec(selected).defaultGrid,
                                                        filter, extraLibrarySorts[selected] ?: LibrarySortOrder(libraryMenuSpec(selected).defaultSort),
                                                        libraryLocale, listSearch, listMenuBackdrop, openHubRoute, browseFromLibrary,
                                                        onResetFilter = if (filter == LibraryFilter.Favorites) ({ extraLibraryFilters[selected] = LibraryFilter.All }) else null,
                                                        onFavorite = { id -> updateRecommendations(savedRecommendations.map { if (it.source == id) it.copy(favorite = !it.favorite) else it }) },
                                                        onRemove = { id -> updateRecommendations(savedRecommendations.filterNot { it.source == id }) })
                                                } else if (tab == "library" && LibraryCategory.byRoute[route]?.defaultVisible == false) {
                                                    val category = LibraryCategory.byRoute.getValue(route)
                                                    LibraryAdditionalCollection(category, currentLibraryData.catalog, statusBarInset,
                                                        contentBottomInset, onOpen = openHubRoute, row = hubRow, onBrowse = browseFromLibrary, list = routeList, search = listSearch,
                                                        onResetFilter = if (extraLibraryFilters[category] == LibraryFilter.Favorites) {
                                                            { extraLibraryFilters[category] = LibraryFilter.All }
                                                        } else null)
                                                } else if (tab == "library" && route == LibraryCategory.Artists.route) {
                                                    val query = listSearch?.query.orEmpty()
                                                    val groups = remember(visibleLibraryArtists, query) { visibleLibraryArtists.filter { libraryListMatches(query, it.title, it.subtitle) } }
                                                    CollectionScrollChrome(stringResource(R.string.library_artists), rootScrollStates.libraryArtistsState, statusBarInset,
                                                        hubPageModifier, search = listSearch) { titleProgress ->
                                                        StarsScrollableBody {
                                                            LibraryArtists(groups, rootScrollStates.libraryArtistsState, statusBarInset, contentBottomInset,
                                                                titleProgress = { titleProgress.value }, search = listSearch, onOpen = { openHubRoute(libraryArtistDetailRoute(it)) })
                                                            LibraryEmptyOverlay(groups.isEmpty() && query.isBlank(), LibraryCategory.Artists, statusBarInset,
                                                            contentBottomInset, browseFromLibrary, onResetFilter = if (libraryArtistFilter == LibraryFilter.Favorites) ({ libraryArtistFilter = LibraryFilter.All }) else null)
                                                        }
                                                        GlasmioVerticalScrollBar(rootScrollStates.libraryArtistsState, Modifier.align(Alignment.CenterEnd),
                                                            trackPadding = PaddingValues(top = statusBarInset + 56.dp, bottom = contentBottomInset),
                                                            contentEdgePullPx = listEdgePullPx)
                                                    }
                                                } else if (tab == "library" && route == LibraryCategory.Albums.route) {
                                                    val query = listSearch?.query.orEmpty()
                                                    val displayGroups = remember(visibleLibraryAlbums, query) { visibleLibraryAlbums.filter { libraryListMatches(query, it.title, it.subtitle) } }
                                                    val tracks = remember(displayGroups) {
                                                        displayGroups.flatMap(HubGroup::tracks).distinctBy(DeviceSong::id)
                                                    }
                                                    val albumScroll = if (libraryAlbumGrid) rootScrollStates.libraryAlbumsState else rootScrollStates.libraryAlbumListState
                                                    CollectionScrollChrome(stringResource(R.string.library_albums), albumScroll, statusBarInset,
                                                        hubPageModifier, search = listSearch) { titleProgress ->
                                                        StarsScrollableBody {
                                                            if (libraryAlbumGrid) {
                                                                LibraryAlbums(displayGroups, rootScrollStates.libraryAlbumsState, statusBarInset, contentBottomInset,
                                                                    onPlay = { playLibraryTracks(tracks, false) },
                                                                    onShuffle = { playLibraryTracks(tracks, true) }, titleProgress = { titleProgress.value }, search = listSearch, onOpen = openHubRoute)
                                                            } else {
                                                                LibraryAlbumList(displayGroups, rootScrollStates.libraryAlbumListState, statusBarInset, contentBottomInset,
                                                                    onPlay = { playLibraryTracks(tracks, false) },
                                                                    onShuffle = { playLibraryTracks(tracks, true) }, titleProgress = { titleProgress.value }, search = listSearch, onOpen = openHubRoute)
                                                            }
                                                            LibraryEmptyOverlay(displayGroups.isEmpty() && query.isBlank(), LibraryCategory.Albums, statusBarInset,
                                                            contentBottomInset, browseFromLibrary, onResetFilter = if (libraryAlbumFilter == LibraryFilter.Favorites) ({ libraryAlbumFilter = LibraryFilter.All }) else null)
                                                        }
                                                        if (libraryAlbumGrid) GlasmioVerticalScrollBar(rootScrollStates.libraryAlbumsState,
                                                            Modifier.align(Alignment.CenterEnd),
                                                            trackPadding = PaddingValues(top = statusBarInset + 56.dp, bottom = contentBottomInset),
                                                            contentEdgePullPx = listEdgePullPx)
                                                        else {
                                                            val albumAnchors = remember(displayGroups, libraryAlbumSort, currentPhoneLandscape, libraryLocale, pinnedAlbumRoutes) {
                                                                val indexed = displayGroups.dropWhile { it.route in pinnedAlbumRoutes }.ifEmpty { displayGroups }
                                                                if (!libraryAlbumSort.hasLetterIndex() || !showLibraryLetterIndex(displayGroups.size)) emptyList()
                                                                else libraryNameAnchors(indexed, libraryLocale,
                                                                    (if (currentPhoneLandscape) 1 else 2) + 1 + displayGroups.size - indexed.size,
                                                                    if (libraryAlbumSort == LibrarySort.Artist) HubGroup::subtitle else HubGroup::title)
                                                            }
                                                            LibraryIndexOrScrollBar(rootScrollStates.libraryAlbumListState, albumAnchors, statusBarInset,
                                                                contentBottomInset, listEdgePullPx)
                                                        }
                                                    }
                                                } else if (route == "librarySongs" || route == "allSongs") {
                                                    val inLibrary = route == "librarySongs"
                                                    val listState = when {
                                                        inLibrary -> rootScrollStates.librarySongsListState
                                                        tab == "search" -> rootScrollStates.searchSongsListState
                                                        else -> rootScrollStates.allSongsListState
                                                    }
                                                    var landscapeSongQuery by rememberSaveable(route) { mutableStateOf("") }
                                                    val songQuery = if (inLibrary) listSearch?.query.orEmpty().trim() else if (currentPhoneLandscape) landscapeSongQuery.trim() else ""
                                                    val matches: (DeviceSong) -> Boolean = { song ->
                                                        if (inLibrary) libraryListMatches(songQuery, song.title, song.artist, song.album) else songQuery.isEmpty() || song.title.contains(songQuery, true) ||
                                                            song.artist.contains(songQuery, true) || song.album.contains(songQuery, true)
                                                    }
                                                    val displayedSections = if (songQuery.isEmpty()) currentLibrarySections
                                                        else currentLibrarySections.mapNotNull { section ->
                                                            section.songs.filter(matches).takeIf { it.isNotEmpty() }?.let { section.copy(songs = it) }
                                                        }
                                                    val displayedSongs = if (songQuery.isEmpty()) currentDeviceSongs else currentDeviceSongs.filter(matches)
                                                    val libraryPlaybackQueue = if (songQuery.isEmpty()) currentLibraryOrder else currentLibraryOrder.filter(matches)
                                                    val emptyLibrarySongs = inLibrary && currentHubPermission && currentLibrarySections.isEmpty() && songQuery.isEmpty()
                                                    val showSongSections = inLibrary && librarySongSort.hasLetterIndex() && showLibraryLetterIndex(displayedSections.sumOf { it.songs.size })
                                                    val songPadding = phoneLandscapePageSides(18.dp).contentPadding(0.dp)
                                                    val filterVisible = !inLibrary && currentPhoneLandscape && currentHubPermission &&
                                                        (if (inLibrary) currentLibrarySections.isNotEmpty() else currentDeviceSongs.isNotEmpty())

                                                    CollectionScrollChrome(
                                                        if (inLibrary) stringResource(R.string.library_songs) else stringResource(R.string.all_songs),
                                                        listState, statusBarInset, ground = normalPageGround,
                                                        modifier = hubPageModifier, search = listSearch) { titleProgress ->
                                                    StarsScrollableBody {
                                                    LazyColumn(
                                                        modifier = Modifier.fillMaxSize(),
                                                        contentPadding = PaddingValues(top = libraryCollectionBodyTop(statusBarInset, currentPhoneLandscape)),
                                                        state = listState,
                                                    ) {
                                                        if (!currentPhoneLandscape) item(key = LibraryBigTitleSlot) {
                                                            if (inLibrary) LibraryListHeading(stringResource(R.string.library_songs), listSearch, { titleProgress.value })
                                                            else if (LocalTabletCollectionTitleInTab.current) Spacer(Modifier.height(1.dp)) else Text(stringResource(R.string.all_songs), style = GlasmioTheme.typography.headlineMedium.copy(fontSize = 26.sp, fontWeight = FontWeight.SemiBold),
                                                                textAlign = TextAlign.Start, modifier = Modifier.libraryLargeTitleMotion { titleProgress.value }
                                                                    .fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 8.dp))
                                                        }
                                                        if (listSearch != null) item(LibrarySearchSlot) {
                                                            LibrarySearchHeader(listSearch)
                                                        }
                                                        if (filterVisible) item("landscape-song-filter") {
                                                            LandscapeSongFilter(landscapeSongQuery, { landscapeSongQuery = it },
                                                                Modifier.padding(songPadding))
                                                        }
                                                        if (inLibrary && displayedSections.isNotEmpty()) item("library-playback-actions") {
                                                            LibraryCollectionPlaybackButtons(
                                                                { playLibraryTracks(libraryPlaybackQueue, false) },
                                                                { playLibraryTracks(libraryPlaybackQueue, true) },
                                                                listSearch, animateTrackItem(),
                                                            )
                                                        }
                                                        when {
                                                            !currentHubPermission -> item {
                                                                Column(Modifier.padding(horizontal = 24.dp)) {
                                                                    Text(stringResource(R.string.audio_permission_required))
                                                                    StarsAudioAccessButton(audioAccess.request)
                                                                }
                                                            }

                                                            songQuery.isNotEmpty() && (if (inLibrary) displayedSections.isEmpty() else displayedSongs.isEmpty()) ->
                                                                item("no-song-filter-results") {
                                                                    if (inLibrary) LibraryListNoResults() else Text(stringResource(R.string.no_songs_found), Modifier.padding(songPadding).padding(top = 14.dp))
                                                                }
                                                            inLibrary -> displayedSections.forEach { section ->
                                                                if (showSongSections) item(key = "section-${section.label}") {
                                                                    Text(section.label, animateTrackItem().fillMaxWidth().padding(songPadding).padding(top = 12.dp, bottom = 4.dp),
                                                                        style = GlasmioTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
                                                                }
                                                                items(section.songs, key = { it.id }) { song ->
                                                                    DeviceSongRow(song, listMenuBackdrop,
                                                                        onPlay = { playback.requestNewPlayback(playback.queue.select(song, libraryPlaybackQueue, librarySongSource()), playbackListSourceKey(tab, route)) },
                                                                        onAdd = addToLibrary, onRemove = removeFromLibrary,
                                                                        modifier = animateTrackItem(), compactLibraryRow = true)
                                                                }
                                                            }
                                                            displayedSongs.isEmpty() -> item("no-device-songs") {
                                                                Text(stringResource(R.string.no_songs_found), animateTrackItem().padding(horizontal = 24.dp))
                                                            }
                                                            else -> items(displayedSongs, key = { it.id }) { song ->
                                                                DeviceSongRow(song, listMenuBackdrop,
                                                                    onPlay = { if (songQuery.isEmpty()) startPlayback(song) else playHubTrack(song, displayedSongs) },
                                                                    onAdd = addToLibrary, onRemove = removeFromLibrary, modifier = animateTrackItem())
                                                            }
                                                        }
                                                        item(key = "dynamicBottomInset") {
                                                            Spacer(Modifier.fillMaxWidth().height(contentBottomInset))
                                                        }
                                                    }
                                                        LibraryEmptyOverlay(emptyLibrarySongs, LibraryCategory.Songs, statusBarInset,
                                                        contentBottomInset, browseFromLibrary, onResetFilter = if (librarySongFilter == LibraryFilter.Favorites) ({ librarySongFilter = LibraryFilter.All }) else null)
                                                    }
                                                    val leadingSongRows = (if (!currentPhoneLandscape) 1 else 0) +
                                                        (if (filterVisible || listSearch != null) 1 else 0) +
                                                        (if (inLibrary && displayedSections.isNotEmpty()) 1 else 0)
                                                    LaunchedEffect(libraryRootEditor.targetSongId, displayedSections, songQuery, showSongSections) {
                                                        val target = libraryRootEditor.targetSongId?.takeIf { inLibrary && songQuery.isEmpty() } ?: return@LaunchedEffect
                                                        val index = libraryPinnedSongIndex(displayedSections, target, leadingSongRows, showSongSections)
                                                        if (index != null) {
                                                            listState.requestScrollToItem(index)
                                                            libraryRootEditor.targetSongId = null
                                                        }
                                                    }
                                                    val songAnchors = remember(displayedSections, leadingSongRows, showSongSections) {
                                                        if (showSongSections) librarySectionAnchors(displayedSections, leadingSongRows)
                                                        else emptyList()
                                                    }
                                                    LibraryIndexOrScrollBar(listState, songAnchors, statusBarInset, contentBottomInset, listEdgePullPx)
                                                    }
                                                } else {
                                                    val listState = routeList
                                                    val pageModifier = if (isAlbumRoute(route)) Modifier.fillMaxSize() else hubPageModifier
                                                    // Only the expanding card paints the new background.
                                                    // Keep the underlying page visible around it.
                                                    Box(pageModifier) {
                                                        val detailData = when {
                                                            tab == "library" -> currentLibraryData
                                                            tab == "search" && searchReturnToResults && searchInLibrary ->
                                                                currentHubData.copy(catalog = currentSearchDetailsCatalog)
                                                            else -> currentHubData
                                                        }
                                                        val libraryCategory = if (tab == "library") LibraryCategory.byRoute[route] else null
                                                        val collectionRoute = libraryCategory?.collection?.route ?: artistSongsContentRoute(albumContentRoute(route))
                                                        val openingFromArtist = tabBackStack.indexOfLast { it == route }.let { position ->
                                                            position > 0 && isFullArtistDetail(tabBackStack[position - 1])
                                                        }
                                                        val libraryArtistDetail = isLibraryArtistDetail(route)
                                                        val artistCatalog = if (libraryArtistDetail) currentLibraryData.catalog else currentHubData.catalog
                                                        val artistDetail = if (libraryArtistDetail || isFullArtistDetail(route))
                                                            artistCatalog.groups[artistContentRoute(route)] else null
                                                        val artistAvatar = artistDetail?.route?.let(artistCoverSource)
                                                        val fullAlbum = currentHubData.catalog.groups[collectionRoute]?.takeIf { collectionRoute.startsWith("hubAlbum:") }
                                                        val savedAlbum = (if (isHomeLibraryAlbumRoute(route)) currentLibraryData.catalog else detailData.catalog).groups[collectionRoute]?.takeIf { fullAlbum != null }
                                                        val librarySource = !openingFromArtist &&
                                                            (isHomeLibraryAlbumRoute(route) || tab == "library" || (tab == "search" && searchReturnToResults && searchInLibrary))
                                                        val savedViewAlbum = savedAlbum.takeIf { librarySource }
                                                        var lastSavedAlbum by remember(tab, route) { mutableStateOf(savedViewAlbum) }
                                                        if (route in tabBackStack && lastSavedAlbum !== savedViewAlbum) {
                                                            SideEffect { lastSavedAlbum = savedViewAlbum }
                                                        }
                                                        val exitingAsPage = route !in tabBackStack && tabAlbumPageReturns[route] != null
                                                        val visibleSavedAlbum = if (exitingAsPage) lastSavedAlbum else savedViewAlbum
                                                        val libraryOnly = visibleSavedAlbum != null
                                                        val album = visibleSavedAlbum ?: fullAlbum
                                                        Box(Modifier.fillMaxSize().then(
                                                            if (libraryCategory != null) Modifier.background(starsPageBackground()) else Modifier
                                                        )) {
                                                            val creditsSong = songCreditsId(route)?.let(allPlaylistSongs::get)
                                                            if (creditsSong != null) {
                                                                SongCreditsBody(creditsSong, listState, statusBarInset, contentBottomInset,
                                                                    modifier = Modifier.fillMaxSize(),
                                                                    onPlay = { playHubTrack(creditsSong, listOf(creditsSong)) },
                                                                    onLyrics = { songLyricsTarget = creditsSong }, editor = creditRosterEditor,
                                                                    mediaRevision = mediaSnapshotRevision)
                                                            } else if (artistDetail != null) {
                                                                val rawArtistAlbums = remember(artistDetail, artistCatalog) {
                                                                    artistDetailAlbums(artistDetail, artistCatalog)
                                                                }
                                                                val display = if (libraryArtistDetail) artistAlbumDisplay(artistDetail.route) else ArtistAlbumDisplay()
                                                                val artistAlbums = remember(rawArtistAlbums, libraryArtistDetail, display, recentAlbumOrder, libraryLocale) {
                                                                    if (libraryArtistDetail) artistAlbumsInLibrary(rawArtistAlbums, display, recentAlbumOrder, libraryLocale)
                                                                    else rawArtistAlbums
                                                                }
                                                                ArtistDetail(artistDetail, artistAlbums, listState, statusBarInset, contentBottomInset,
                                                                    inLibrary = libraryArtistDetail, liked = artistDetail.route in likedArtistRoutes,
                                                                    savedIds = savedSongs.ids, modifier = Modifier.fillMaxSize(), avatar = artistAvatar,
                                                                    libraryGrid = display.grid, onOpen = openHubRoute, onPlay = playLibraryTracks,
                                                                    onFavorite = { toggleArtistFavorite(artistDetail.route) },
                                                                    onAddAlbum = addAlbumToLibrary, onRemoveAlbum = removeAlbumFromLibrary, mediaRevision = mediaSnapshotRevision, alertBackdrop = listMenuBackdrop,
                                                                           row = { song, tracks, chartHeight, chartDivider ->
                                                                        DeviceSongRow(song, listMenuBackdrop,

                                                                                   onPlay = { playHubTrack(song, tracks) }, onAdd = addToLibrary,
                                                                                   onRemove = removeFromLibrary, artistChartHeight = chartHeight, artistChartDivider = chartDivider, artistDetailRow = true)
                                                                           })
                                                            } else if (album != null && fullAlbum != null) {
                                                                val related = remember(fullAlbum, currentHubData.catalog) {
                                                                    if (fullAlbum.subtitle.isBlank() || fullAlbum.subtitle == fullAlbum.cover.missingLabels.artist) emptyList() else
                                                                        currentHubData.catalog.newestAlbums.filter {
                                                                            it.route != album.route && it.subtitle.equals(fullAlbum.subtitle, ignoreCase = true)
                                                                        }.take(8)
                                                                }
                                                                val detail: @Composable () -> Unit = {
                                                                    AlbumDetail(album, fullAlbum, related, listState, statusBarInset, contentBottomInset,
                                                                        onOpen = openHubRoute, libraryOnly = libraryOnly,
                                                                        onPlay = { tracks, shuffle -> playCollection(tracks, shuffle, PlaybackQueueSource(PlaybackSourceKind.Album, album.title, collectionRoute = album.route, libraryOrigin = libraryOnly)) },
                                                                    albumFullyAdded = savedSongs.containsAlbum(fullAlbum.tracks),
                                                                        contentEdgePullPx = listEdgePullPx,
                                                                    entryMetadata = remember(tab, route) {
                                                                            albumEntryTags.get(tab to route)
                                                                                ?: cachedAlbumDetailMetadata(fullAlbum, mediaSnapshotRevision)
                                                                                ?: AlbumDetailMetadata()
                                                                        },
                                                                    entrySurface = remember(tab, route) { albumEntrySurfaces.get(tab to route) },
                                                                    onMotionSurfaceChanged = { color ->
                                                                        val routeKey = tab to route
                                                                        if (color == null) albumMotionSurfaces.remove(routeKey)
                                                                        else albumMotionSurfaces[routeKey] = color
                                                                    },
                                                                    mediaRevision = mediaSnapshotRevision,
                                                                    onAddAlbum = { addAlbumToLibrary(fullAlbum) }, onRemoveAlbum = { removeAlbumFromLibrary(fullAlbum) },
                                                                    artistLinks = remember(album, currentHubData.catalog) { albumArtistLinks(album, currentHubData.catalog) },
                                                                    onOpenArtist = { openSongArtist(it, fromPlayer = false) },
                                                                    row = { song, tracks, position ->
                                                                        DeviceSongRow(song, listMenuBackdrop,
                                                                            onPlay = { playFromSource(song, tracks, PlaybackQueueSource(PlaybackSourceKind.Album, album.title, collectionRoute = album.route, libraryOrigin = libraryOnly)) }, onAdd = addToLibrary,
                                                                            onRemove = removeFromLibrary, albumTrackNumber = position)
                                                                    })
                                                                }
                                                                AlbumCard(
                                                                    route, albumMotion, statusBarInset,
                                                                    navigation = when (tab) {
                                                                        "browse" -> browseMotion
                                                                        "library" -> libraryMotion
                                                                        "search" -> searchMotion
                                                                        else -> homeMotion
                                                                    },
                                                                    active = tab == selectedTab && route == activeRoute &&
                                                                        !isPlayerExpanded && !isPlayerClosing && !chromeInMotion,
                                                                    canPull = { !listState.canScrollBackward },
                                                                    closingAsPage = { tabAlbumPageReturns[route] != null },
                                                                    retainedInStack = { route in tabBackStack },
                                                                    detailListState = listState,
                                                                    content = detail,
                                                                )
                                                            } else HubCollection(collectionRoute, detailData, listState, Modifier.fillMaxSize(), statusBarInset,
                                                                contentBottomInset, currentHubPermission, audioAccess.request, openHubRoute,
                                                                showEmptyMessage = libraryCategory == null,
                                                                ground = normalPageGround,
                                                                recentHomeCards = presentedRecentShelf.takeIf { tab == "home" },
                                                                onRecentPlaylist = ::openRecentPlaylist,
                                                                recentPlaylistCoverFor = { name -> libraryPreferences.getString("cover:" + playlistKey(name), null)?.let(Uri::parse) },
                                                                recentPlaylistAlbumIdsFor = { name -> playlistArtworkAlbums[name].orEmpty() },
                                                                onRecentStation = { mix, title -> if (mix.tracks.isNotEmpty()) playback.requestNewPlayback(artistRadioQueue(playback.queue, mix, title, reducedSongs = playback.reducedSongIds)) },
                                                                row = hubRow, rankedRow = { song, tracks, rank ->
                                                                    DeviceSongRow(song, listMenuBackdrop, onPlay = { playHubTrack(song, tracks) },
                                                                        onAdd = addToLibrary, onRemove = removeFromLibrary, browseChartRank = rank)
                                                                })
                                                            if (album == null) GlasmioVerticalScrollBar(listState, Modifier.align(Alignment.CenterEnd),
                                                                trackPadding = PaddingValues(top = statusBarInset + 56.dp, bottom = contentBottomInset),
                                                                contentEdgePullPx = listEdgePullPx)
                                                        }
                                                    }
                                                }
                                                }
                                                }
                                                }
                                                }
                                            }
                                        },
                                    )
                                }
                            }
                            }
                            }
                            }
                            }
                            }
                        },
                        overlayContent = {
                            // Uniform pages share a palette, not a synthetic optical backdrop.
                            val coverControls = coverPaletteInUse
                            val miniAtRest = !isPlayerExpanded && !isPlayerClosing && playerAtRest
                            StarsPlayerTheme(
                                darkTheme = isDarkTheme,
                                glassDarkness = null,
                            ) {
                            val source = LocalGlassBackdrop.current
                            val phoneSharedChrome = if (!tabletNavigation && !tabletContent && source is LayerBackdrop)
                                io.github.neoruaa.glasmio.glass.rememberSharedGlassBackdrop(source, source, renderScale = 1f)
                            else source
                            val miniSource = rememberTabletMiniBackdrop(if (miniAtRest) phoneSharedChrome else source, tabletNavigation && !tabletSidebarDocked, tabletSidebarMotion)
                            CompositionLocalProvider(
                                LocalGlassSurfaceStyle provides StarsGlass.controlStyle,
                                LocalGlassBackdrop provides source,
                                LocalBlurBackdrop provides source,
                            ) {
                            ChromeControlGroup(
                                backdrop = miniSource, sharedDarkness = sharedChromeDarkness.takeIf { coverControls },
                                adaptive = !coverControls,
                                retainDynamicTone = true,
                                sampleKey = selectedTab to activeRoute,
                                settled = miniAtRest && !chromeInMotion && !activePageScrollState.isScrollInProgress && (!tabletNavigation || !tabletSidebarMotion.running),
                                sampleRegion = { Modifier.align(Alignment.BottomCenter)
                                    .then(if (tabletNavigation) Modifier.padding(start = tabletSidebarWidth * tabletSidebarMotion.contentInsetProgress) else Modifier)
                                    .fillMaxWidth(if (phoneLandscape) .67f else .78f)
                                    .then(if (tabletContent) Modifier.padding(bottom = navBarInset + bottomControlsBottomPadding) else Modifier.windowInsetsPadding(stableNavBars)).height(
                                        if (tabletNavigation || compactTarget) 48.dp else if (tabletContent) 128.dp else if (phoneLandscape) 103.dp else 108.dp,
                                    ) },
                            ) {
                                StarsAppBottomChrome(
                                    playerModal = playerSceneCapture,
                                    backdropProgress = {
                                        val travelPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
                                        modalBackdropProgress(playerExpansion.value, playerDragOffsetPx / travelPx)
                                    },
                                ) {
                                    LibraryActionNotice(
                                        notice = libraryNotice,
                                        modifier = Modifier.align(Alignment.BottomCenter).starsAppTransientLayer()
                                            .then(if (tabletContent) Modifier.padding(bottom = navBarInset) else Modifier.windowInsetsPadding(stableNavBars)).padding(bottom = if (tabletNavigation) 62.dp + bottomControlsBottomPadding else if (phoneLandscape) 102.dp else 131.dp),
                                    )
                                    val playerBackdrop = rememberLayerBackdrop()
                                val contextualSongAnchor = rememberGlasmioMenuAnchorState()
                                val miniContextSource = remember(currentSong?.id) { ContextPreviewSource() }
                                val contextualPlayerLocals = androidx.compose.runtime.currentCompositionLocalContext
                                fun openPlayerContext(song: DeviceSong, preview: ContextMenuPreview, move: Boolean) {
                                    val live = playback.queue
                                    val first = if (live.autoplayUpcoming.any { it.id == song.id }) live.autoplayUpcoming.firstOrNull()
                                        else live.upcoming.firstOrNull()
                                    val topAction: (() -> Unit)? = if (move && first != null && first.id != song.id) ({
                                        val latest = playback.queue
                                        val head = if (latest.autoplayUpcoming.any { it.id == song.id }) latest.autoplayUpcoming.firstOrNull()
                                            else latest.upcoming.firstOrNull()
                                        if (head != null && head.id != song.id) playback.updateQueue(latest.move(song.id, head.id))
                                    }) else null
                                    rowMenus.open(SongRowMenuRequest(song, SongRowMenuAnchor(contextualSongAnchor), contextualPlayerLocals,
                                        if (preview.player) playerBackdrop else listMenuBackdrop, addToLibrary, removeFromLibrary,
                                        preview = preview.copy(open = { openSongAlbum(song, fromPlayer = preview.player) }),
                                        openAlbum = { openSongAlbum(it, fromPlayer = preview.player) },
                                        openPlaylist = { openSongPlaylist(it) },
                                        openCredits = { openSongCredits(it, fromPlayer = preview.player) },
                                        openArtist = { openSongArtist(it, fromPlayer = preview.player) },
                                        destinations = if (preview.player) resolvePlaybackMenu else resolveBackgroundPlayerMenu, moveToTop = topAction))
                                }
        val playerFluidBackdrop = rememberLayerBackdrop()
                                    var menuBaselineRowsPx by remember(currentSong?.id) { mutableIntStateOf(0) }
                                    val fullWidth = maxWidth
                                    val fullHeight = maxHeight
                                    val playerLayoutDirection = androidx.compose.ui.platform.LocalLayoutDirection.current
                                    val sideLeft = with(density) { landscapeSafeSides.getLeft(density, playerLayoutDirection).toDp() }
                                    val sideRight = with(density) { landscapeSafeSides.getRight(density, playerLayoutDirection).toDp() }
                                    val tablet = if (isTabletPlayerWindow(fullWidth, fullHeight))
                                        TabletSongLayout(fullWidth, fullHeight, sideLeft, sideRight, statusBarInset, navBarInset) else null
                                    val landscape = if (tablet == null && (phoneLandscape || fullWidth > fullHeight && fullHeight < 600.dp))
                                        PhoneLandscapePlayerLayout(fullWidth, fullHeight, sideLeft, sideRight, navBarInset) else null
                                    val tabletPortrait = if (fullHeight >= fullWidth && fullWidth >= 600.dp)
                                        TabletPortraitLayout(fullWidth, fullHeight, statusBarInset, navBarInset, sideLeft, sideRight) else null
                                    val tabletSafeArea = if (tabletContent) TabletHorizontalSafeArea(fullWidth, sideLeft, sideRight) else null
                                    val safeSide = maxOf(sideLeft, sideRight)
                                    val landscapeChromeWidth = phoneLandscapeChromeWidth(fullWidth, safeSide)
                                    val tabletChrome = if (!phoneLandscape && fullWidth >= 600.dp) tabletChromeWidth(tabletSafeArea?.width ?: fullWidth) else null
                                    val miniAvailableWidth = tabletChrome?.let { tabletMiniWidth(tabletSafeArea?.width ?: fullWidth) } ?: if (phoneLandscape) landscapeChromeWidth else fullWidth - 48.dp - safeSide * 2
                                    val compactMiniReserve = if (phoneLandscape) 110.dp else 104.dp
                                    val wideMini = if (tabletContent) remember(miniAvailableWidth, fullWidth, tabletSidebarWidth, sideLeft, sideRight, tabletSidebarMotion) {
                                        TabletMiniGeometry(miniAvailableWidth, tabletMiniWidth(tabletSafeArea?.widthAfterSidebar(tabletSidebarWidth) ?: (fullWidth - tabletSidebarWidth))) {
                                            tabletSidebarMotion.contentInsetProgress
                                        }
                                    } else null
                                    fun miniWidth() = wideMini?.width ?: lerp(miniAvailableWidth,
                                        (miniAvailableWidth - compactMiniReserve).coerceAtLeast(140.dp), miniHorizontalProgress.value)
                                    val miniHeight = if (wideMini != null) 64.dp else collapsedControlSize
                                    fun sheetProgress() = playerExpansion.value.coerceIn(0f, 1f)
                                    val sheetAtFullSize by remember(playerExpansion) { derivedStateOf { sheetProgress() >= 1f } }
                                    val sheetTransportReady by remember(playerExpansion) { derivedStateOf { sheetProgress() >= .95f } }
                                    val sheetArtworkReady by remember(playerExpansion) { derivedStateOf { sheetProgress() >= .98f } }
                                    // The trailing Search button's inset is asymmetric in
                                    // the existing scaffold. Match the gap at each end.
                                    fun miniHorizontalOffset() = if (tabletSafeArea != null) lerp(tabletSafeArea.centerOffset,
                                        tabletSafeArea.centerOffsetAfterSidebar(tabletSidebarWidth),
                                        if (tabletNavigation) tabletSidebarMotion.contentInsetProgress else 0f) * (1f - sheetProgress()) else if (phoneLandscape)
                                        (-4).dp * miniHorizontalProgress.value * (1f - sheetProgress()) else 0.dp
                                    fun dragOffset() = with(density) { playerDragOffsetPx.toDp() }
                                    val undraggedPlayer by remember { derivedStateOf { playerDragOffsetPx <= 0f } }
                                    val playerControlsEnabled = isPlayerExpanded && !isPlayerClosing && !playerDragging && undraggedPlayer
                                    val panelLiftSpring = remember { spring<Float>(dampingRatio = .85f, stiffness = 250f) }
                                    val queueFraction = animateFloatAsState(
                                        if (queueOpen || lyricsOpen) 1f else 0f,
                                        if (isPlayerExpanded) panelLiftSpring else androidx.compose.animation.core.snap(),
                                        label = "queueExpansion",
                                    )
                                    fun queueProgress(): Float = if (isPlayerExpanded) queueFraction.value.coerceIn(0f, 1f) else 0f
                                    val panelHasExtent by remember(queueFraction, isPlayerExpanded) {
                                        derivedStateOf { queueProgress() > 0f }
                                    }
                                    val coverActionsVisible by remember(queueFraction, isPlayerExpanded) {
                                        derivedStateOf { queueProgress() < 1f }
                                    }
                                    val lyricsControlsHidden = tablet == null && lyricsVisible && lyricsPlaying && timedLyricsForControls && lyricsControlsCollapsed && !playback.smartMixActive
                                    val transportPastEnterThreshold by remember(queueFraction, isPlayerExpanded) {
                                        derivedStateOf { playerTransportEnterAlpha(queueProgress()) > .05f }
                                    }
                                    val transportControlsEnabled = playerControlsEnabled && !lyricsControlsHidden &&
                                        (tablet != null || if (!queueOpen && !lyricsOpen) transportPastEnterThreshold else landscape == null)
                                    // The trigger differs, but both panels uncover the same playback controls.
                                    // Keep one animation alive through a panel handoff or a reversed gesture.
                                    val panelControlsFold = animateFloatAsState(
                                        if (tablet == null && !playback.smartMixActive && ((queueOpen && queueDragging) || lyricsControlsHidden)) 1f else 0f,
                                        spring(dampingRatio = .99f, stiffness = 210f, visibilityThreshold = .001f),
                                        label = "playerPanelControlsFold",
                                    )
                                    val playerShape = if (sheetAtFullSize && !isPlayerClosing && undraggedPlayer)
                                        androidx.compose.ui.graphics.RectangleShape else ContinuousRoundedRectangle(miniHeight / 2)
                                    fun compactProgress() = compactProgressState.value.coerceIn(0f, 1f)
                                    fun miniCenterY() = fullHeight - bottomChromeCenterInset + miniPlayerVerticalOffset.value
                                    fun miniTop() = miniCenterY() - miniHeight / 2
                                    fun smoothStage(value: Float): Float {
                                        val t = value.coerceIn(0f, 1f)
                                        return t * t * (3f - 2f * t)
                                    }
                                    fun rebound() = if (isPlayerClosing && closingHasRebound) {
                                        collapsedControlSize * playerRebound.value
                                    } else 0.dp
                                    fun currentWidth() = lerp(miniWidth(), fullWidth, sheetProgress())
                                    fun playerBackgroundAlpha(): Float {
                                        val progress = sheetProgress()
                                        return if (isPlayerClosing) (progress / 0.99f).coerceIn(0f, 1f).let { it * it * it } else progress
                                    }
                                    fun miniContentAlpha(): Float {
                                        val progress = sheetProgress()
                                        return if (isPlayerClosing) {
                                            val fadeProgress = (1f - progress / 0.8f).coerceIn(0f, 1f)
                                            fadeProgress * fadeProgress * fadeProgress
                                        } else 1f - smoothStage(progress / 0.7f)
                                    }

                                    fun currentHeight() = lerp(miniHeight, fullHeight, sheetProgress())
                                    fun topProgress() = if (isPlayerClosing) closingStartProgress * playerClosingTop.value else sheetProgress()
                                    fun currentTop() = lerp(miniTop(), dragOffset(), topProgress()) + rebound()
                                    val artworkUri = currentSong?.let(::songArtworkUri)
                                    val sidecarCover = localCoverIndex.forSong(currentSong)
                                    val playerArtwork by rememberPlayerArtwork(context, sidecarCover?.image?.uri ?: artworkUri,
                                        fallbackUri = artworkUri)
                                    val sidecarVisual by rememberLocalArtworkVisual(context, sidecarCover,
                                        with(density) { minOf(fullWidth, fullHeight).roundToPx() }.coerceAtLeast(32),
                                        enabled = isPlayerExpanded || isPlayerClosing, dynamicEnabled = dynamicArtworkEnabled)
                                    val miniArtwork = playerArtwork.bitmap
                                    // Keep palette/AMLBg and mini-player on their existing image path.
                                    // Only the expanded hero consumes the screen-sized original.
                                    val largePlayerArtwork = rememberLargeAlbumArtwork(
                                        context, currentSong?.id, with(density) { minOf(fullWidth, fullHeight).roundToPx() },
                                        mediaSnapshotRevision, loadNow = isPlayerExpanded || isPlayerClosing,
                                        preload = initialNavigationContentReady && !chromeInMotion &&
                                            !searchPresent && !tabletSidebarMotion.running &&
                                            !latestTabPageState.value.isScrollInProgress &&
                                            uiLifecycle.currentStateFlow.collectAsState().value == Lifecycle.State.RESUMED,
                                    )
                                    val fullArtwork = sidecarVisual.poster ?: preferLargeArtwork(largePlayerArtwork.value, miniArtwork)
                                    val shapedArtwork by rememberShapePreservingArtwork(fullArtwork)
                                    val fullArtworkAspect = sidecarVisual.movieAspect ?: artworkAspect(shapedArtwork)
                                    // A tap chooses the presentation for this playback session, independent
                                    // of the track or its artwork shape. Changing settings resets the choice.
                                    var tappedFullScreenArtwork by remember(fullScreenArtworkMode) { mutableStateOf(false) }
                                    val hasFullArtwork = currentSong != null && shapedArtwork != null
                                    val editorialAspect = fullArtworkAspect.takeIf { it.isFinite() && it > 0f } ?: 1f
                                    // Keep the requested pose during asynchronous cover loading on track changes.
                                    // A missing bitmap still uses the original placeholder via hasFullArtwork.
                                    val dynamicEditorial = sidecarVisual.movie != null
                                    val editorialTarget = fullScreenArtworkMode.displaysPlayerArtwork(tappedFullScreenArtwork, currentSong != null, dynamicEditorial)
                                    val editorialAtRest = hasFullArtwork && (editorialTarget || fullScreenArtworkMode == FullScreenArtworkMode.Tap) &&
                                        isPlayerExpanded && sheetAtFullSize && !isPlayerClosing && !playerDragging &&
                                        (tablet != null || !queueOpen && !lyricsOpen && !panelHasExtent)
                                    val editorialReady = animateFloatAsState(
                                        if (editorialTarget) 1f else 0f,
                                        tween(260), label = "editorialCoverReady")
                                    val editorialFading by remember(editorialReady) {
                                        derivedStateOf { editorialReady.value > .001f }
                                    }
                                    val editorialPresent = hasFullArtwork && (editorialAtRest || editorialTarget || editorialFading)
                                    fun editorialOpacity(): Float = when {
                                        editorialAtRest -> 1f
                                        hasFullArtwork -> editorialArtworkOpacity(sheetProgress(), if (tablet != null) 0f else queueProgress(), editorialReady.value)
                                        else -> 0f
                                    }
                                    val idle = currentSong == null
                                    val idleLayout = remember(idle, fullWidth, fullHeight, statusBarInset, navBarInset) {
                                        if (idle) IdlePlayerLayout(fullWidth, fullHeight, statusBarInset, navBarInset) else null
                                    }
                                    fun miniCoverStart() = wideMini?.coverStart ?: 16.dp
                                    val miniCoverSize = wideMini?.cover ?: if (idle) 28.dp else 32.dp
                                fun reselectTab(tab: String) {
                                    // The retained chrome can still hold a callback composed for a different tab.
                                    // Resolve the stack from the clicked key, not the captured active stack.
                                    val tabStack = backStackForTab(tab)
                                    if (tab != selectedTab) return
                                    pendingAlbumPush?.cancel()
                                    compactTarget = false
                                    if (tab == "search") {
                                        if (searchReselectFrom != null) return
                                        if (tabStack.size == 1) {
                                            openSearch()
                                        } else {
                                            val exiting = tabStack.last()
                                            searchReselectFrom = exiting
                                            searchFocusIntent = searchFocusIntent.cancel()
                                            // Preserve the original Search page / cover anchor.
                                            // A direct child uses the same pop as its back button.
                                            // For deeper stacks use the existing whole-page close
                                            // (its launch cover is on a skipped intermediate page).
                                            val skipAncestors = tabStack.size > 2
                                            if (skipAncestors && (isAlbumRoute(exiting) || isPlaylistDetailRoute(exiting))) {
                                                tabAlbumPageReturns[exiting] = tab
                                            }
                                            returnWithinTab(tab, tabStack, 0, jump = skipAncestors)
                                        }
                                        return
                                    }
                                    if (tabStack.size > 1) {
                                        val exiting = tabStack.last()
                                        val recommendation = isHomeRecommendationRoute(exiting) || isLibraryRecommendationRoute(exiting)
                                        val directRecommendation = recommendation && tabStack.size == 2 && albumMotion.source(exiting) != null
                                        if (isAlbumRoute(exiting) || isPlaylistDetailRoute(exiting) || (recommendation && !directRecommendation && albumMotion.source(exiting) != null)) tabAlbumPageReturns[exiting] = tab
                                        returnWithinTab(tab, tabStack, 0, jump = !directRecommendation)
                                    } else {
                                        // Reselecting a root scrolls only its vertical list. Do not
                                        // recreate the page or reset any horizontal shelf positions.
                                        playerScope.launch {
                                            when (tab) {
                                                "home" -> rootScrollStates.homeListState.returnRootNaturally(rootReturnFling, rootReturnDecay)
                                                "browse" -> rootScrollStates.browseListState.returnRootNaturally(rootReturnFling, rootReturnDecay)
                                                "library" -> rootScrollStates.libraryScrollState.returnRootNaturally(rootReturnFling, rootReturnDecay)
                                            }
                                        }
                                    }
                                }

                                fun selectTabFromRail(tab: String) {
                                    if (tab == selectedTab) reselectTab(tab) else {
                                        if (selectedTab == "search") {
                                            searchFocusIntent = searchFocusIntent.cancel()
                                            searchReselectFrom = null
                                        }
                                        albumMotion.consumeEntrance(activeBackStack.last())
                                        backStackForTab(tab).lastOrNull()?.let(albumMotion::consumeEntrance)
                                        selectedTab = tab
                                    }
                                }
                                fun openLibrarySidebarRoute(route: String, parent: String? = null) {
                                    val fromRoot = selectedTab == "library" && libraryBackStack.size == 1 && libraryBackStack.lastOrNull() == "library"
                                    if (selectedTab != "library") selectTabFromRail("library")
                                    val expectedSize = if (parent != null && parent != route) 3 else 2
                                    if (libraryBackStack.lastOrNull() == route && libraryBackStack.size == expectedSize) return
                                    if (fromRoot) {
                                        // A real child of the selected Library root is the same push as
                                        // touching its visible entry. Preserve the content-only navigation
                                        // clock, including its ordinary back animation.
                                        pushHubRoute("library", libraryBackStack, route) {
                                            if (parent != null && parent != route) libraryBackStack.add(parent)
                                        }
                                    } else {
                                        // Sibling sidebar destinations (and selecting across primary tabs)
                                        // replace the content lane directly, never synthesize a push/pop.
                                        pendingAlbumPush?.cancel(); pendingAlbumPush = null
                                        libraryBackStack.drop(1).forEach(albumMotion::discardOrigin)
                                        libraryBackStack.clear()
                                        libraryBackStack.add("library")
                                        if (parent != null && parent != route) libraryBackStack.add(parent)
                                        resetTabProgress("library", route, recreate = true)
                                        libraryBackStack.add(route)
                                        libraryMotion = GlasmioNavHeaderMotion(route)
                                        sidebarCategoryEpoch++
                                    }
                                }
                                StarsCoveredGlass(backgroundCovered, backgroundLightingCovered) {
                                    if (tabletNavigation) {
                                        val rootSidebarRouteSettled by remember(routeMotion, activeRoute) {
                                            derivedStateOf {
                                                val frame = routeMotion.frame.value
                                                frame.phase == io.github.neoruaa.glasmio.scaffold.GlasmioNavigationPhase.Idle &&
                                                    frame.toEntryKey == activeRoute
                                            }
                                        }
                                        StarsTabletNavigation(
                                            selected = selectedTab, route = activeRoute, top = statusBarInset,
                                            libraryCollectionTitle = if (selectedTab == "library") libraryNavigationCollectionTitle(activeRoute, currentLibraryData.catalog, localPlaylistFolders) else null,
                                            bottom = navBarInset, sidebarOpen = tabletSidebarOpen,
                                            sidebarWidth = tabletSidebarWidth, docked = tabletSidebarDocked, motion = tabletSidebarMotion, pageChromeDarkness = sharedChromeDarkness.takeIf { coverControls },
                                            contentInset = tabletSidebarInset, enabled = !backgroundCovered && bottomControlsReady,
                                            visible = bottomControlsReady && !playerNavigationOccluded,
                                            categories = libraryRootEntries.filter { it.available },
                                            backdrop = source, sampleKey = selectedTab to activeRoute,
                                            sidebarPageBackdrop = if (selectedTab == activeRoute &&
                                                tabletSidebarDocked && (tabletSidebarOpen || tabletSidebarMotion.running) &&
                                                rootSidebarBodies.mountedWithoutLoader(activeRoute) &&
                                                rootSidebarRouteSettled &&
                                                !showPageContentLoading(
                                                    catalogLoading = currentMediaCatalogLoading,
                                                    hasPermission = currentHubPermission,
                                                    hasCatalogSongs = currentHubData.catalog.songs.isNotEmpty(),
                                                    route = activeRoute,
                                                    homeFeedReady = currentHomeFeedReady,
                                                    browseFeedReady = currentBrowseFeedReady,
                                                    browseDiscoveryReady = currentDiscoveryReady,
                                                    searchLandingReady = currentSearchGenreReady || currentSearchPresent,
                                                )) {
                                                // A body-only source is valid at the actual root, after its
                                                // loader and route reveal. Fall back to the original page
                                                // on detail navigation and during the search field handoff.
                                                if (activeRoute == "search") when {
                                                    !searchActive && searchFieldMotion.value <= .001f &&
                                                        rootSidebarBodies.isReady(activeRoute) -> searchLandingBackdrop
                                                    searchActive && searchFieldMotion.value >= .999f -> searchLandingMotion.sidebarOpticalBackdrop
                                                    else -> null
                                                } else rootSidebarBodies.readyBody(activeRoute)
                                            } else null,
                                            settled = miniAtRest && !chromeInMotion && !activePageScrollState.isScrollInProgress,
                                            profileName = localProfileName, onProfile = { toolbarPanel = RootToolbarPanel.Profile },
                                            pinnedItems = rootPinnedItems,
                                            pinnedPlaylistCoverFor = { name -> libraryPreferences.getString("cover:" + playlistKey(name), null)?.let(Uri::parse) },
                                            pinnedPlaylistAlbumIdsFor = { name -> playlistArtworkAlbums[name].orEmpty() },
                                            onPinnedOpen = { pin ->
                                                fun openPinnedRoute(route: String, parent: String? = null) {
                                                    openLibrarySidebarRoute(route, parent)
                                                    if (!tabletSidebarDocked) tabletSidebarOpen = false
                                                }
                                                when (pin) {
                                                    is PinnedLibraryItem.Song -> if (libraryPreferences.getBoolean(libraryPinTapActionKey(pin.song.id), false)) {
                                                        playHubTrack(pin.song, listOf(pin.song))
                                                    } else {
                                                        libraryRootEditor.targetSongId = pin.song.id
                                                        librarySongFilter = LibraryFilter.All
                                                        libraryListSearchStates["librarySongs"]?.close()
                                                        openPinnedRoute("librarySongs")
                                                    }
                                                    is PinnedLibraryItem.Group -> if (pin.artist) {
                                                        openPinnedRoute(libraryArtistDetailRoute(pin.key), LibraryCategory.Artists.route)
                                                    } else when (pinnedAlbumTapAction(libraryPreferences.getString(pinnedAlbumTapActionKey(pin.key), null))) {
                                                        PinnedAlbumTapAction.Go -> openPinnedRoute(pin.key, LibraryCategory.Albums.route)
                                                        PinnedAlbumTapAction.Play -> albumMenuActions(pin.group).play?.invoke(false)
                                                        PinnedAlbumTapAction.Shuffle -> albumMenuActions(pin.group).play?.invoke(true)
                                                    }
                                                    is PinnedLibraryItem.Playlist -> openPinnedRoute(pin.key, LibraryCategory.Playlists.route)
                                                }
                                            },
                                            onPinnedRemove = ::unpinLibraryItem,
                                            onPinnedMove = { key, destination ->
                                                val order = rootPinnedItems.map(PinnedLibraryItem::key)
                                                val next = moveLibraryPinnedItem(order, key, destination)
                                                if (next != order) libraryPreferences.edit().putString(LibraryPinOrderKey, org.json.JSONArray(next).toString()).apply()
                                            },
                                            extraSidebarItems = tabletSidebarPlaylistEntries(playlistEntriesState)
                                                .map { TabletSidebarShortcut(it.route, it.name, it.systemFavorite, it) },
                                            onShortcut = { route ->
                                                if (playlistEntriesState.any { it.route == route })
                                                    openLibrarySidebarRoute(route, LibraryCategory.Playlists.route)
                                            },
                                            onSidebar = { tabletSidebarOpen = it },
                                            onTab = ::selectTabFromRail,
                                            onCategory = { category ->
                                                openLibrarySidebarRoute(category.route)
                                                if (!tabletSidebarDocked) tabletSidebarOpen = false
                                            },
                                        )
                                    } else {
                                        CompositionLocalProvider(LocalGlassBackdrop provides miniSource, LocalBlurBackdrop provides miniSource) {
                                        StarsBottomTabs(
                                            modifier = Modifier.align(Alignment.BottomCenter).starsAppTabLayer(blocked = playerSceneCapture)
                                                .drawWithContent { if (!playerNavigationOccluded) drawContent() }
                                                .graphicsLayer { alpha = if (bottomControlsReady) 1f else 0f }
                                                .then(if (phoneLandscape) Modifier.width(landscapeChromeWidth)
                                                    else if (tabletContent) Modifier.width(tabletChrome ?: 720.dp).absoluteOffset(x = tabletSafeArea?.centerOffset ?: 0.dp) else Modifier.chromeHorizontalPadding { lerp(24.dp, 16.dp, compactProgress()) }.padding(horizontal = safeSide))
                                                .glasmioNavigationScrollHint(sharedNavigationHint)
                                                .then(if (tabletContent) Modifier.padding(bottom = navBarInset) else Modifier.windowInsetsPadding(stableNavBars)).padding(bottom = bottomControlsBottomPadding),
                                            landscape = phoneLandscape, selected = selectedTab,
                                            onReselect = ::reselectTab, onSelected = ::selectTabFromRail,
                                            onExpand = { compactTarget = false },
                                            compactProgress = compactProgressState, compactSize = collapsedControlSize,
                                        )
                                        }
                                    }
                                }
                                    val sheetDrag = remember(fullHeight, density) {
                                        PlayerSheetDrag(
                                            onStart = {
                                                playerReturnJob?.cancel()
                                                playerDragging = true
                                            },
                                            onDelta = { amount ->
                                                if (amount > 0f) playerMenuOpen = false
                                                playerDragOffsetPx = (playerDragOffsetPx + amount).coerceAtLeast(0f)
                                            },
                                            onFinish = { velocity ->
                                                playerDragging = false
                                                if (playerDragOffsetPx > 0f) {
                                                    when (with(density) {
                                                        playbackSheetPullRelease(
                                                            playerDragOffsetPx, fullHeight.toPx(), velocity, 1000.dp.toPx(),
                                                        )
                                                    }) {
                                                        SheetPullRelease.Fling -> closePlayer(fastDown = true)
                                                        SheetPullRelease.Close -> closePlayer()
                                                        SheetPullRelease.Return -> returnPlayerToTop()
                                                    }
                                                }
                                            },
                                        )
                                    }
                                    val playerLyricViewport = remember { PlayerSheetLyricViewport() }
                                    fun sheetDragModifier(lyricViewport: PlayerSheetLyricViewport? = null) =
                                        Modifier.then(if (lyricViewport != null) Modifier.onPlaced { lyricViewport.sheet = it } else Modifier)
                                            .pointerInput(isPlayerExpanded, sheetDrag, lyricViewport) {
                                        var initialDirectionChecked = false
                                        detectPlayerVerticalDragGestures(
                                            lyricViewport = lyricViewport,
                                            onDragStart = {
                                                initialDirectionChecked = false
                                                if (isPlayerExpanded) sheetDrag.start()
                                            },
                                            onVerticalDrag = { change, amount ->
                                                if (isPlayerExpanded) {
                                                    change.consume()
                                                    sheetDrag.move(change.uptimeMillis, amount)
                                                } else if (!initialDirectionChecked && amount != 0f) {
                                                    initialDirectionChecked = true
                                                    if (amount < 0f) {
                                                        change.consume()
                                                        openPlayer()
                                                    }
                                                }
                                            },
                                            onDragEnd = { if (isPlayerExpanded) sheetDrag.finish() },
                                            onDragCancel = { if (isPlayerExpanded) sheetDrag.finish(cancelled = true) },
                                        )
                                    }
                                    val playerDragModifier = sheetDragModifier()
                                    // Don’t expose the idle placeholder during the MediaStore lookup
                                    // for a saved session; the mini-player appears with its real song.
                                    StarsCoveredGlass(sheetCoversPage, sheetLightingCovered) {
                                    val miniMaterial = currentChromeControlMaterial()
                                    if (!hasAudioPermission || !playback.isRestoringSession) SharedChromeSurface(
                                        onClick = if (isPlayerExpanded) null else ({ openPlayer() }),
                                        // Keep one native-view parent through sheet expansion and collapse.
                                        sharePalette = true,
                                        preserveNativeContentHost = true,
                                        backdropOverride = miniSource,
                                        materialOverride = miniMaterial.takeIf { !sheetAtFullSize || isPlayerClosing },
                                        sampleBackdrop = !playerNavigationOccluded,
                                        // Only the resting mini-player follows dynamic page tone.
                                        // Keep the already-specialized full-player morph pipeline.
                                        retainAppearanceTopology = !playerSceneCapture,
                                        cancelPressFeedback = isPlayerExpanded,
                                        modifier = Modifier.align(Alignment.TopCenter).starsAppPlayerLayer().graphicsLayer {
                                                alpha = if (bottomControlsReady) 1f - miniContextSource.lifted.coerceIn(0f, 1f) else 0f
                                                translationY = -4.dp.toPx() * miniContextSource.rise
                                            }
                                            .chromePlacement { IntOffset(miniHorizontalOffset().roundToPx(), currentTop().roundToPx()) }
                                            .chromeWidth { currentWidth() }.chromeHeight { currentHeight() }
                                            .contextPreviewSource(miniContextSource, hideSource = false)
                                            .then(if (playerAtRest && !isPlayerClosing) Modifier.then(if (tabletNavigation) Modifier else Modifier.glasmioNavigationScrollHint(sharedNavigationHint)) else Modifier)
                                            .then(if (lyricsVisible) Modifier.pointerInput(Unit) {
                                                awaitEachGesture {
                                                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                                    reportLyricControlInteraction(lyricPointerHold, true)
                                                    try {
                                                        // Passive observer: consumed drag/button events and secondary
                                                        // pointers still count as held, without taking their gestures.
                                                        do {
                                                            val event = awaitPointerEvent(PointerEventPass.Initial)
                                                        } while (event.changes.any { it.pressed })
                                                    } finally {
                                                        reportLyricControlInteraction(lyricPointerHold, false)
                                                    }
                                                }
                                            }.then(if (tablet != null || tabletPortrait != null) sheetDragModifier(playerLyricViewport) else Modifier)
                                            else playerDragModifier),
                                        shape = playerShape,
                                    ) {
                                        // The mini glass uses the shared live page, not this inner
                                        // source. Switch the latter on before the player starts opening.
                                        Box(Modifier.fillMaxSize()

                                            .conditionalLayerBackdrop(playerBackdrop, captureEnabled =
                                                playerBackdropCaptureNeeded(isPlayerExpanded, isPlayerClosing, sheetTransportReady, queueOpen, lyricsOpen, playerMenuOpen), reuseContent = true)
                                            .trackBackdropPosition(playerBackdrop)) {
                                        val playerBackground = rememberPlayerBackground(
                                            playerArtwork.colors, idle, isPlayerExpanded,
                                            with(density) { fullWidth.toPx() }, with(density) { fullHeight.toPx() },
                                            artworkAvailable = miniArtwork != null,
                                            motionActive = false,
                                        )
                                        val lyricFlowVisible = lyricsVisible && !isPlayerClosing && !idle
                                        // One native renderer for the player session, with a standing
                                        // frame while collapsed or moving. Reopening the same track
                                        // must neither restart the fluid phase nor allocate a GL context.
                                        val nativeAmlbgAllowed = !idle
                                        var amlbgMounted by remember { mutableStateOf(false) }
                                        var amlbgOpaque by remember { mutableStateOf(false) }
                                        val amlbgAnimating = isPlayerExpanded && sheetAtFullSize && !playerExpansion.isRunning && !isPlayerClosing &&
                                            (!editorialTarget || queueOpen || lyricsOpen || panelHasExtent)
                                        val amlbgMayWarm = nativeAmlbgAllowed && playerArtwork.bitmap != null && (!isPlayerExpanded || amlbgAnimating)
                                        LaunchedEffect(amlbgMayWarm) {
                                            if (amlbgMayWarm && !amlbgMounted) {
                                                if (!isPlayerExpanded) delay(450L)
                                                withFrameNanos { }
                                                amlbgMounted = true
                                            }
                                        }
                                        val nativeAmlbg = nativeAmlbgAllowed && amlbgMounted
                                        val nativeAmlbgVisible = nativeAmlbg && playerArtwork.bitmap != null
                                        val lyricBreath = rememberLyricBreathTrack(context, currentSong,
                                            eligible = !nativeAmlbgVisible && !playback.smartMixActive && lyricFlowVisible && sheetAtFullSize)
                                        val observeLyricOutput = (lyricFlowVisible || (nativeAmlbgVisible && amlbgAnimating)) && isPlaying && playerPrepared
                                        val lyricOutput by rememberLyricAudioOutput(audioManager, mediaPlayer.value, observeLyricOutput)
                                        val lyricFluid = rememberLyricsFluid(
                                            show = lyricFlowVisible,
                                            motionActive = isPlayerExpanded && sheetAtFullSize && !isPlayerClosing && !idle && !nativeAmlbgVisible,
                                            audioOutputActive = observeLyricOutput && lyricOutput,
                                            breathTrack = lyricBreath,
                                            positionMs = { playback.positionMs },
                                            coverTexture = playerArtwork.lyricTexture,
                                            portraitTexture = if (android.os.Build.VERSION.SDK_INT >= 33)
                                                playerArtwork.pearFluidTexture ?: playerArtwork.portraitLyricTexture
                                            else playerArtwork.portraitLyricTexture,
                                            coverBaseColor = playerArtwork.colors.first(),
                                            rawArtwork = playerArtwork.bitmap,
                                            drawEnabled = { !nativeAmlbgVisible || !amlbgOpaque },
                                        )
                                        // The native renderer uses a fixed full-resolution viewport. Once its
                                        // opaque frame is ready, fade that stable layer instead of rasterizing
                                        // a new shell-sized offscreen surface on each spring frame. Keep the
                                        // original grouped composition while fallback or a fluid capture is needed.
                                        val nativeOwnsBackgroundAlpha = useFixedNativePlayerBackgroundAlpha(nativeAmlbgVisible, amlbgOpaque, queueOpen, annotationBackdropCapture)
                                        Box(Modifier.fillMaxSize()
                                            // The shared chrome shell already clips this opaque
                                            // native surface. Preserve the inner clip for fallback
                                            // or an independently sampled fluid backdrop only.
                                            .then(if (nativeOwnsBackgroundAlpha) Modifier else Modifier.clip(playerShape))
                                            .graphicsLayer {
                                            alpha = if (nativeOwnsBackgroundAlpha) 1f else playerBackgroundAlpha()
                                        }
                                            .conditionalLayerBackdrop(playerFluidBackdrop, captureEnabled = queueOpen || annotationBackdropCapture, reuseContent = true)
                                            .trackBackdropPosition(playerFluidBackdrop)
                                            .drawBehind { if (!nativeOwnsBackgroundAlpha) playerBackground.draw(this) }.then(lyricFluid)) {
                                            if (nativeAmlbg) AmlbgBackground(
                                                artwork = playerArtwork.bitmap,
                                                seed = currentSong?.id?.toString().orEmpty(),
                                                landscape = fullWidth > fullHeight,
                                                viewportWidth = with(density) { fullWidth.roundToPx() },
                                                viewportHeight = with(density) { fullHeight.roundToPx() },
                                                lyrics = lyricsOpen && currentLyrics != null,
                                                audioActive = observeLyricOutput && lyricOutput,
                                                animating = amlbgAnimating,
                                                liveOutputBands = playback::currentAmlbgBands,
                                                onOpaqueFrame = { amlbgOpaque = it },
                                                modifier = Modifier.amlbgFixedViewport(with(density) { fullWidth.roundToPx() }, with(density) { fullHeight.roundToPx() })
                                                    .graphicsLayer {
                                                        alpha = if (!nativeAmlbgVisible) 0f
                                                            else if (nativeOwnsBackgroundAlpha) playerBackgroundAlpha() else 1f
                                                    },
                                            )
                                        }
                                        Box(
                                            Modifier.align(Alignment.TopCenter)
                                                .zIndex(if (editorialPresent) 1f else 0f)
                                                .then(if (tablet != null) Modifier.absoluteOffset {
                                                    IntOffset(tablet.sheetHandleCenterOffset.roundToPx(),
                                                        tablet.sheetHandleTop.roundToPx())
                                                } else Modifier.absoluteOffset(x = tabletPortrait?.safeArea?.centerOffset ?: 0.dp, y = if (landscape != null) 10.dp else tabletPortrait?.sheetHandleTop ?: idleLayout?.handleTop ?: (statusBarInset + 10.dp)))
                                                .width(54.dp).height(4.dp)
                                                .graphicsLayer { alpha = playerBackgroundAlpha() }
                                                .clip(RoundedCornerShape(50))
                                                .background(Color.White.copy(alpha = if (idle) 0.48f else 0.35f)),
                                        )
                                        // Measure the expanded foreground against its final viewport.
                                        // Shell bounds still drive the live glass, clip and hit region.
                                        // Keep the palette, lyrics and queue live inside this fixed host.
                                        CompositionLocalProvider(io.github.neoruaa.glasmio.icons.LocalUseLicensedGlyphs provides true) {
                                        Box(Modifier.playerSheetViewport(fullWidth, fullHeight, center = landscape == null)) {
                                        if (lyricsVisible) Box(Modifier.align(Alignment.TopCenter)
                                            .then(if (tablet != null) Modifier.absoluteOffset {
                                                IntOffset(tablet.sheetHandleCenterOffset.roundToPx(),
                                                    tablet.sheetHandleTouchTop.roundToPx())
                                            } else Modifier.absoluteOffset(x = tabletPortrait?.safeArea?.centerOffset ?: 0.dp, y = statusBarInset))
                                            .size(width = 120.dp, height = 32.dp).then(playerDragModifier))
                                        // Leave the bottom row reachable on shorter screens.
                                        val artworkLimit = (fullHeight - statusBarInset - navBarInset - 408.dp).coerceAtLeast(32.dp)
                                        val portraitOrdinary = tabletPortrait?.ordinaryArtworkLane?.takeIf { !idle &&
                                            fullScreenArtworkMode != FullScreenArtworkMode.Always &&
                                            tabletPortraitUsesOrdinaryArtworkMotion(fullArtworkAspect, dynamicEditorial) }
                                        val expandedArtworkSize = tablet?.coverSize ?: portraitOrdinary?.playingSize ?: tabletPortrait?.coverSize ?: landscape?.coverSize ?: idleLayout?.coverSize ?: minOf((fullWidth - 40.dp).coerceAtLeast(32.dp), fullHeight * 0.42f, artworkLimit)
                                        // Keep the existing vertical and paused-cover geometry. The playing
                                        // artwork and the three horizontal control rows share a single edge.
                                        val portraitViewportWidth = tabletPortrait?.safeArea?.width ?: fullWidth
                                        val portraitViewportLeft = tabletPortrait?.safeArea?.left ?: 0.dp
                                        val portraitViewportCenterOffset = tabletPortrait?.safeArea?.centerOffset ?: 0.dp
                                        val portraitArtwork = portraitPlayerArtwork(portraitViewportWidth, expandedArtworkSize)
                                        val portraitPaneInset = tablet?.detailInset ?: tabletPortrait?.let { (it.safeArea.width - it.laneWidth) / 2 } ?: if (landscape == null && !idle) portraitArtwork.inset else PlayerPanelSideInset
                                        val portraitContentInset = portraitOrdinary?.let {
                                            lerp((portraitViewportWidth - it.width) / 2, portraitPaneInset, queueProgress())
                                        } ?: portraitPaneInset
                                        val previousArtworkSize = tabletPortrait?.coverSize ?: minOf((fullWidth - 50.dp).coerceAtLeast(32.dp), fullHeight * 0.38f, artworkLimit)
                                        val expandedArtworkTop = tablet?.coverTop ?: portraitOrdinary?.playingTop ?: tabletPortrait?.coverTop ?: landscape?.coverTop ?: idleLayout?.coverTop ?: statusBarInset + 76.dp - (expandedArtworkSize - previousArtworkSize) / 2
                                        val playerInfoTop = tablet?.titleTop ?: portraitOrdinary?.let { lerp(it.titleTop, tabletPortrait!!.titleTop, queueProgress()) } ?: tabletPortrait?.titleTop ?: landscape?.titleTop ?: idleLayout?.titleTop ?: expandedArtworkTop + expandedArtworkSize + 20.dp
                                        val tabletPortraitFixedArtwork = tabletPortrait != null &&
                                            !tabletPortraitUsesOrdinaryArtworkMotion(fullArtworkAspect, dynamicEditorial)
                                        val tabletOrdinaryScale = tablet?.takeIf { !idle && fullScreenArtworkMode != FullScreenArtworkMode.Always &&
                                            tabletPortraitUsesOrdinaryArtworkMotion(fullArtworkAspect, dynamicEditorial) }?.ordinaryArtworkScale(pausedArtworkFraction)
                                        val fixedArtworkPose = idle || landscape != null || tablet != null || tabletPortraitFixedArtwork
                                        val coverScale = tabletOrdinaryScale ?: portraitOrdinary?.let { it.size(pausedArtworkFraction) / it.playingSize }
                                            ?: if (fixedArtworkPose) 1f else playbackArtworkScale
                                        val coverSize = if (tabletOrdinaryScale != null) expandedArtworkSize * tabletOrdinaryScale
                                            else if (fixedArtworkPose) expandedArtworkSize
                                            else portraitOrdinary?.size(pausedArtworkFraction) ?: portraitArtwork.coverSize(pausedArtworkFraction)
                                        val coverLeft = tablet?.artworkLeft(0f, coverSize) ?: landscape?.coverLeft ?: (portraitViewportLeft + (portraitViewportWidth - coverSize) / 2)
                                        val coverTop = portraitOrdinary?.top(pausedArtworkFraction) ?: (expandedArtworkTop + (expandedArtworkSize - coverSize) / 2)
                                        val coverSwipe = remember { TrackSwipeInteraction() }
                                        val coverSwipeEnabled = !idle && playerControlsEnabled && sheetArtworkReady &&
                                            (tablet != null || landscape != null || (!queueOpen && !lyricsOpen && !panelHasExtent))
                                        val coverTapEnabled = !dynamicEditorial && fullScreenArtworkMode == FullScreenArtworkMode.Tap && hasFullArtwork &&
                                            coverSwipeEnabled && sheetAtFullSize && (tablet != null || !queueOpen && !lyricsOpen && !panelHasExtent)
                                        @Composable fun RenderEditorialArtwork() {
                                            if (editorialPresent && (isPlayerExpanded || isPlayerClosing)) {
                                                val tabletFrame = tablet?.editorialFrame(editorialAspect, staticManual = !dynamicEditorial)
                                                val pane = queueProgress()
                                                val frameWidth = tabletFrame?.widthAt(pane) ?: fullWidth
                                                val frameTop = tabletFrame?.top ?: 0.dp
                                                val frameLeft = tabletFrame?.left(pane) ?: 0.dp
                                                if (tabletFrame != null && (editorialTarget || editorialFading)) TabletEditorialAmbient(
                                                    poster = shapedArtwork, frame = tabletFrame,
                                                    viewportWidth = fullWidth, viewportHeight = fullHeight,
                                                    pane = { queueProgress() }, opacity = { editorialOpacity() * editorialReady.value },
                                                    background = Color(playerArtwork.colors.first()),
                                                    modifier = Modifier.fillMaxSize(),
                                                )
                                                val actualCardLeft = tablet?.artworkLeft(queueProgress(), coverSize) ?: coverLeft
                                                val editorialFrame = if (tablet != null)
                                                    Modifier.absoluteOffset(frameLeft, frameTop).requiredWidth(frameWidth)
                                                        .requiredHeight(fullHeight - frameTop).then(
                                                            if (tabletFrame?.staticFullBleed == true) Modifier
                                                            else Modifier.tabletEditorialFeather { editorialReady.value })
                                                    else Modifier.fillMaxSize()
                                                EditorialArtworkSurface(
                                                    poster = shapedArtwork,
                                                    movie = sidecarVisual.movie,
                                                    playMovie = isPlayerExpanded && sheetAtFullSize && !isPlayerClosing &&
                                                        !playerExpansion.isRunning && !playerDragging &&
                                                        (tablet != null || !queueOpen && !lyricsOpen && !panelHasExtent),
                                                    aspect = editorialAspect,
                                                    controlStart = landscape?.rightLeft ?: (playerInfoTop - frameTop),
                                                    width = frameWidth,
                                                    height = fullHeight - frameTop,
                                                    landscape = landscape != null,
                                                    background = Color(playerArtwork.colors.first()),
                                                    cardLeft = actualCardLeft - frameLeft,
                                                    cardTop = coverTop - frameTop,
                                                    cardSize = coverSize,
                                                    cardCorner = 12.dp * coverScale,
                                                    progress = { editorialReady.value },
                                                    tabletGeometry = tabletFrame?.geometry(pane),
                                                    tabletPortrait = tabletPortrait != null,
                                                    tabletStaticLeadingMargin = if (tabletFrame?.staticFullBleed == true)
                                                        (frameLeft / (frameWidth * .10f)).coerceIn(0f, 1f) else null,
                                                    modifier = editorialFrame.graphicsLayer { alpha = editorialOpacity() },
                                                    artworkInteraction = Modifier.trackSwipeGesture(coverSwipe, queue,
                                                        coverSwipeEnabled && (editorialAtRest || editorialTarget), ::switchTrackFromMetadata)
                                                        .then(if (coverTapEnabled && (editorialAtRest || editorialTarget))
                                                            Modifier.clickable(indication = null, interactionSource = null,
                                                                onClick = { tappedFullScreenArtwork = !tappedFullScreenArtwork })
                                                            else Modifier),
                                                )
                                            }
                                        }
                                        RenderEditorialArtwork()
                                        val panelSwipe: (PlaybackQueue) -> Boolean = ::switchTrackFromMetadata
                                                                                val queueTop = tablet?.detailTop ?: landscape?.panelTop ?: idleLayout?.queueTop ?: statusBarInset + 32.dp
                                                                                fun nowPlayingRowTop(panel: Float): Dp = if (tablet != null) playerInfoTop else lerp(playerInfoTop, queueTop, panel)
                                        // Keep the landscape lyrics/cover title on the common spring. Queue
                                        // history is different: its current track must be a real list item.
                                        val sharedLandscapePanelHeader = landscape != null
                                        // The artwork uses the same spring in both secondary panels.
                                        fun coverPanelProgress(): Float = queueProgress()
                                        val showQueueArtwork by remember(queueFraction, isPlayerExpanded, isPlayerClosing, panelDisplaysLyrics, tablet != null) {
                                            derivedStateOf { tablet == null && coverPanelProgress() >= 1f && !isPlayerClosing }
                                        }
                                        val auxiliaryPanelOpen = isPlayerExpanded && (queueOpen || lyricsOpen)
                                        val panelMix = remember { Animatable(if (panelDisplaysLyrics) 1f else 0f) }
                                        var hadAuxiliaryPanel by remember { mutableStateOf(false) }
                                        LaunchedEffect(auxiliaryPanelOpen, panelDisplaysLyrics) {
                                            val shouldDissolve = hadAuxiliaryPanel && auxiliaryPanelOpen
                                            hadAuxiliaryPanel = auxiliaryPanelOpen
                                            if (auxiliaryPanelOpen) {
                                                val target = if (panelDisplaysLyrics) 1f else 0f
                                                if (shouldDissolve) {
                                                    panelMix.animateTo(target, tween(280, easing = androidx.compose.animation.core.LinearEasing))
                                                } else {
                                                    panelMix.snapTo(target)
                                                }
                                            }
                                        }
                                        val mixTarget = if (panelDisplaysLyrics) 1f else 0f
                                        val dissolving by remember(auxiliaryPanelOpen, mixTarget, panelMix) {
                                            derivedStateOf { auxiliaryPanelOpen && hadAuxiliaryPanel && panelMix.value != mixTarget }
                                        }
                                        val queueList = if (panelHasExtent && (!panelDisplaysLyrics || dissolving)) {
                                            rememberLazyListState(queue.nowIndex)
                                        } else null
                                        if (tablet != null && queueList != null) LaunchedEffect(queueOpen, queueList) {
                                            if (queueOpen) queueList.requestScrollToItem(queue.nowIndex)
                                        }
                                        fun panelSwapContentAlpha(lyrics: Boolean): Float {
                                            val mix = if (lyrics) panelMix.value else 1f - panelMix.value
                                            return if (!dissolving) 1f else smoothStage((mix - .28f) / .72f)
                                        }
                                        fun landscapeQueueHeaderOpacity(panel: Float): Float =
                                            if (sharedLandscapePanelHeader && queueList != null && queue.current != null)
                                                playerAuxiliaryPaneAlpha(panel) * panelSwapContentAlpha(lyrics = false)
                                            else 0f
                                        val landscapeQueueHeaderInteractive by remember(
                                            sharedLandscapePanelHeader, queueList, queue.current?.id, dissolving, queueFraction,
                                        ) {
                                            derivedStateOf { landscapeQueueHeaderOpacity(queueProgress()) >= .5f }
                                        }
                                        val resolvePlayerArtistMenu = remember(hubCatalog) {
                                            { song: DeviceSong -> hubCatalog.playerArtistMenuDestinations(song) }
                                        }
                                        fun playerArtistMenu(inPanel: Boolean): PlayerArtistMenuSpec {
                                            val activeAnchor = if (tablet != null) !inPanel else if (sharedLandscapePanelHeader) inPanel == landscapeQueueHeaderInteractive
                                                else (queueOpen || lyricsOpen) == inPanel
                                            return PlayerArtistMenuSpec(playerBackdrop,
                                                playerControlsEnabled && activeAnchor && !queueDragging && sheetTransportReady && isPlayerExpanded && !isPlayerClosing,
                                                above = !inPanel,
                                                below = tablet == null && landscape == null && inPanel,
                                                destinations = resolvePlayerArtistMenu,
                                                onAlbum = { openSongAlbum(it, fromPlayer = true) },
                                                onArtist = { openSongArtist(it, fromPlayer = true) },
                                                onControlInteraction = reportLyricControlInteraction)
                                        }
                                        var infoHeightPx by remember { mutableIntStateOf(0) }
                                        val trackActions: @Composable (Boolean) -> Unit = { inQueue ->
                                            val portraitMetrics = LocalTabletPortraitPlayerMetrics.current
                                            val activeAnchor = if (tablet != null) !inQueue else if (sharedLandscapePanelHeader) inQueue == landscapeQueueHeaderInteractive
                                                else (queueOpen || lyricsOpen) == inQueue
                                            val canOpenMenu = currentSong != null && playerControlsEnabled &&
                                                sheetTransportReady && activeAnchor && !queueDragging
                                            val liked = currentSong?.id in playback.favoriteIds
                                            val favoriteInteraction = remember(currentSong?.id, inQueue) { MutableInteractionSource() }

                                            Box(Modifier.size(portraitMetrics?.actionTouch ?: 34.dp).clickable(enabled = canOpenMenu, indication = null,
                                                interactionSource = favoriteInteraction, onClick = { currentSong?.id?.let(playback::toggleFavorite) }),
                                                contentAlignment = Alignment.Center) {
                                                AnimatedFavoriteStar(currentSong?.id, liked, stringResource(R.string.player_favorite), Color.White.copy(alpha = 0.8f), portraitMetrics?.favoriteSize ?: 24.dp)
                                            }
                                            Spacer(Modifier.width(portraitMetrics?.actionGap ?: 12.dp))
                                            PlayerGlassMenuTheme {
                                                val menuContentHeight = with(density) {
                                                    songMenuBaselineHeight(menuBaselineRowsPx, 10.dp.roundToPx(),
                                                        408.dp.toPx() * maxOf(1f, fontScale)).toDp()
                                                }
                                                val menuWidth = if (tablet != null || landscape != null) SongMenuWidth else (fullWidth - 28.dp - ((fullWidth - expandedArtworkSize) / 2 + expandedArtworkSize * 0.3f)).coerceIn(120.dp, SongMenuWidth)
                                                SharedSongMenu(expanded = playerMenuOpen && activeAnchor && isPlayerExpanded && !isPlayerClosing,
                                                     onExpandedChange = { playerMenuOpen = it }, song = currentSong,
                                                     inLibrary = (currentSong?.id?.let { it in savedSongs.ids } == true), onAdd = addToLibrary, onRemove = removeFromLibrary,
                                                    onBaselineHeightChanged = { menuBaselineRowsPx = it },
                                                    onOpenAlbum = { openSongAlbum(it, fromPlayer = true) },
                                                    onOpenPlaylist = { openSongPlaylist(it) },
                                                    onOpenCredits = { openSongCredits(it, fromPlayer = true) },
                                                    menuDestinations = resolvePlayerArtistMenu,
                                                    showArtistSubtitle = true,
                                                    onOpenArtist = { openSongArtist(it, fromPlayer = true) }, forceAboveAnchor = tablet == null && landscape == null && !inQueue, heightOverride = menuContentHeight, menuWidth = menuWidth,
                                                    backdrop = playerBackdrop,
                                                    hideMenuSurface = isPlayerClosing || !isPlayerExpanded,
                                                    anchorEnabled = canOpenMenu,
                                                    allowNativeOutsideDrag = lyricsOpen && inQueue,

                                                    anchor = { open ->
                                                        StarsMoreButton(open, Modifier.size(portraitMetrics?.actionTouch ?: 34.dp), portraitMetrics?.moreSize ?: 36.dp, Color.White.copy(alpha = .8f),
                                                            enabled = canOpenMenu, contentAlignment = Alignment.CenterEnd, amll = true)
                                                    },
                                                )
                                            }
                                        }
                                        val titleGap = if (landscape != null) (fullHeight * .06f).coerceIn(8.dp, 20.dp) else idleLayout?.titleGap ?: 24.dp
                                        val measuredMetadata = with(density) { infoHeightPx.toDp() }
                                        val seekGap = if (landscape != null)
                                            landscapeMetadataSeekGap(titleGap, measuredMetadata) else titleGap
                                        val seekTop = tablet?.seekTop ?: portraitOrdinary?.let { lerp(it.seekTop, tabletPortrait!!.seekTop, queueProgress()) } ?: tabletPortrait?.seekTop ?: if (landscape != null) playerInfoTop + measuredMetadata + seekGap
                                            else idleLayout?.seekTop ?: (playerInfoTop + measuredMetadata + seekGap)
                                        val skipTint = Color.White.copy(alpha = if (idle) 0.38f else 1f)
                                        val transportSize = if (landscape != null) 36.dp else if (idle) 34.dp else tabletPortrait?.metrics?.skipSize ?: 44.dp
                                        val availableBelowSeek = (fullHeight - seekTop).coerceAtLeast(0.dp)
                                        fun controlFold() = panelControlsFold.value.coerceIn(0f, 1f)
                                        fun panelContentBottom(fold: Float = controlFold()): Dp = tablet?.detailBottom ?: landscape?.auxiliaryPanelBottom(fold)
                                            ?: (seekTop + availableBelowSeek * fold)
                                        val lyricPaneTop = tablet?.lyricTop ?: queueTop
                                        fun lyricPaneBottom(fold: Float = controlFold()): Dp = tablet?.lyricBottom ?: panelContentBottom(fold)
                                        val transportTop = tablet?.transportTop ?: tabletPortrait?.transportTop ?: landscape?.transportTop ?: idleLayout?.playCenter?.minus(32.dp) ?: (playerInfoTop + 134.dp)
                                        val volumeTop = tablet?.volumeTop ?: tabletPortrait?.volumeTop ?: landscape?.volumeTop ?: idleLayout?.volumeCenter?.minus(20.dp) ?: (playerInfoTop + 223.dp)
                                        val extraControlsTop = tablet?.toolsTop ?: tabletPortrait?.toolsTop ?: landscape?.togglesTop ?: idleLayout?.bottomCenter?.minus(24.dp) ?:
                                            portraitBottomToolsTop(fullHeight, navBarInset, 48.dp, volumeTop, 40.dp, playerInfoTop + 264.dp)
                                        // Controls can fold away and let text use a taller area.
                                        // Scroll indicators retain the visible tools' original top boundary.
                                        // The landscape queue draws its indicator outside the content fade.
                                        val panelScrollbarBottom = tablet?.scrollbarBottom ?: (extraControlsTop +
                                            ((tabletPortrait?.metrics?.toolTouch ?: if (landscape == null) 48.dp else PhoneLandscapeShortcutTouchSize) -
                                                (tabletPortrait?.metrics?.toolFace ?: if (idle) 32.dp else PlayerPanelShortcutFace)) / 2)
                                        // The content's lower edge follows the seek row. The other rows
                                        // travel proportionally with it, and all use the same fade.
                                        val transportGroupCenter = (seekTop + volumeTop + 40.dp) / 2
                                        // Resolve the shared hit order once, not in each inlined row modifier.
                                        // Visible controls must stay above transient auxiliary pane hit bounds.
                                        val panelTransportZOrder = if (panelHasExtent && (panelDisplaysLyrics ||
                                            (transportControlsEnabled && !queueDragging))) 2f else 0f
                                        fun Modifier.foldPanelControls(travel: Float, transportRowTop: Dp? = null, foldDistance: Dp? = null) =
                                            zIndex(panelTransportZOrder).graphicsLayer {
                                            val fold = controlFold()
                                            // The portrait strip already has its own area. Keep it in
                                            // place on close instead of dimming and remounting it visually.
                                            val groupMotion = transportRowTop != null && landscape != null
                                            val remaining = if (groupMotion) queueProgress() else 0f
                                            val phaseAlpha = if (groupMotion) playerTransportEnterAlpha(remaining) else 1f
                                            val foldTravel = foldDistance?.toPx() ?: if (landscape != null) 64.dp.toPx() else availableBelowSeek.toPx()
                                            val scale = if (groupMotion) playerTransportEnterScale(remaining) else 1f
                                            val rowShift = if (groupMotion && transportRowTop != null)
                                                (transportRowTop.toPx() + size.height / 2 - transportGroupCenter.toPx()) * (scale - 1f)
                                                else 0f
                                            translationY = foldTravel * travel * fold + rowShift
                                            scaleX = scale
                                            scaleY = scale
                                            alpha = playerBackgroundAlpha() * (1f - smoothStage(fold / .86f)) * phaseAlpha
                                        }
                                        fun Modifier.rightPlayerColumn(top: Dp, portraitInset: Dp = 0.dp) =
                                            if (tablet != null) align(Alignment.TopStart).placeTabletSongColumn(tablet, top, ::queueProgress)
                                            else if (landscape == null) align(Alignment.TopCenter).absoluteOffset(x = portraitViewportCenterOffset, y = top)
                                                .requiredWidth(portraitViewportWidth).padding(horizontal = portraitInset)
                                            else align(Alignment.TopStart).absoluteOffset(x = landscape.rightLeft, y = top)
                                                .requiredWidth(landscape.rightWidth)
                                        val controlWidth = tablet?.songWidth ?: landscape?.rightWidth ?: if (tabletPortrait != null) portraitViewportWidth - portraitContentInset * 2 else fullWidth
                                        val transportHeight = tablet?.transportHeight ?: tabletPortrait?.metrics?.transportHeight ?: landscape?.transportHeight ?: 64.dp
                                        val duration = (currentSong?.durationMs ?: 0L).coerceAtLeast(0L)
                                        val progressControl: @Composable (Modifier) -> Unit = { placement ->
                                            PlayerProgressControl(
                                                modifier = placement.foldPanelControls(1f, seekTop),
                                                positionMs = playbackPositionMs, durationMs = duration,
                                                readPlaybackPosition = { playback.positionMs },
                                                playing = isPlaying && playerPrepared, idle = idle,
                                                quality = playbackAudioQuality.displayed?.quality,
                                                smartMixActive = playback.smartMixActive,
                                                transitionStyle = playback.transitionSettings.style,
                                                trackKey = currentSong?.id,
                                                onQualityClick = playbackAudioQuality.detailFor(currentSong?.id)
                                                    ?.takeIf { isPlayerExpanded && !isPlayerClosing && sheetTransportReady && transportControlsEnabled && !queueDragging }
                                                    ?.let { format -> { playbackAudioDetails = format } },
                                                enabled = !queueDragging && canSeekDisplayedTrack(duration, playerPrepared, isPlaying) && transportControlsEnabled && (tablet != null || landscape == null || (!queueOpen && !lyricsOpen)),
                                                onScrub = { position ->
                                                    if (lyricsOpen) {
                                                        lyricScrubPosition = position
                                                        if (position == null) lyricsControlTouch++
                                                    }
                                                },
                                                onSeek = { position ->
                                                    playback.seek(position)
                                                    playbackPositionMs = position
                                                },
                                            )
                                        }
                                        @Composable fun RenderMetadataAndTransport() {
                                            Column(
                                                Modifier.rightPlayerColumn(playerInfoTop, portraitContentInset),
                                            ) {
                                                Row((if (tablet == null && landscape == null) Modifier.offset(x = (-13).dp)
                                                    .wrapContentWidth(Alignment.Start, unbounded = true).requiredWidth(portraitViewportWidth - portraitContentInset * 2 + 13.dp)
                                                    else Modifier.fillMaxWidth().heightIn(min = 40.dp))
                                                    .then(if (idleLayout != null && landscape == null && tablet == null && tabletPortrait == null) Modifier.height(idleLayout.titleHeight) else Modifier.onSizeChanged { infoHeightPx = it.height })
                                                    .graphicsLayer {
                                                                                                            val panel = queueProgress()
                                                        val morph = smoothStage(panel)
                                                        val labelAlpha = if (tablet != null) 1f else if (sharedLandscapePanelHeader) 1f - landscapeQueueHeaderOpacity(panel)
                                                            else playerCoverTitleAlpha(panel)
                                                        alpha = playerBackgroundAlpha() * labelAlpha
                                                        val centerAdjustment = if (idle || landscape != null || tablet != null) 0f else (queueCoverSize.toPx() - infoHeightPx) * .5f * morph
                                                        translationY = (nowPlayingRowTop(panel) - playerInfoTop).toPx() + centerAdjustment
                                                    }, verticalAlignment = Alignment.CenterVertically) {
                                                    val nowPlayingTextPosition = Modifier.weight(1f).graphicsLayer {
                                                        val morph = smoothStage(queueProgress())
                                                        if (!idle && landscape == null && tablet == null) {
                                                            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, .5f)
                                                            translationX = (queueCoverSize + 10.dp).toPx() * morph
                                                            scaleX = 1f - .125f * morph
                                                            scaleY = scaleX
                                                        }
                                                    }
                                                    if (currentSong == null) {
                                                        Text(stringResource(R.string.player_not_playing), color = Color.White,
                                                            fontSize = tabletPortrait?.metrics?.titleFont ?: 16.sp, fontWeight = FontWeight(750), maxLines = 1,
                                                            modifier = nowPlayingTextPosition.padding(start = if (landscape != null || tablet != null) 0.dp else 13.dp))
                                                    } else {
                                                        SwipeTrackMetadata(
                                                            song = currentSong!!, queue = queue,
                                                            enabled = coverSwipeEnabled && !landscapeQueueHeaderInteractive, onSwitch = ::switchTrackFromMetadata,
                                                            leadingInset = if (landscape != null || tablet != null) 0.dp else 13.dp, modifier = nowPlayingTextPosition,
                                                            nowPlaying = true, marqueeAtRest = coverSwipeEnabled && !landscapeQueueHeaderInteractive, interaction = coverSwipe,
                                                            artistMenu = playerArtistMenu(false),
                                                        )
                                                    }
                                                    if (!idle) {
                                                        if (tablet != null || sharedLandscapePanelHeader || coverActionsVisible) trackActions(false)
                                                        else Spacer(Modifier.width(tabletPortrait?.metrics?.let { it.actionTouch * 2 + it.actionGap } ?: 80.dp).height(tabletPortrait?.metrics?.actionTouch ?: 34.dp))
                                                    }
                                                }
                                            }
                                            // A sibling of the lyrics viewport, not a child of the metadata
                                            // column: zIndex on a child cannot escape the column's hit order.
                                            progressControl(Modifier.rightPlayerColumn(seekTop, portraitContentInset))
                                            Row(
                                                Modifier.rightPlayerColumn(transportTop, if (tabletPortrait != null) portraitContentInset else 0.dp).height(transportHeight)
                                                    .foldPanelControls(.88f, transportTop),
                                                horizontalArrangement = tabletPortrait?.metrics?.let { Arrangement.spacedBy(it.transportGap, Alignment.CenterHorizontally) } ?: Arrangement.Start,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                val transportEnabled = !queueDragging && transportControlsEnabled && sheetTransportReady &&
                                                    (tablet != null || landscape == null || (!queueOpen && !lyricsOpen))
                                                if (tablet != null) StarsTabletTransportMode(PlaybackShuffleSymbol, R.string.queue_shuffle, queue.shuffle, !idle && transportEnabled && !queue.isRadio, tablet.songWidth, transportHeight, leading = true) { playback.updateQueue(playback.queue.toggleShuffle(songs)) }
                                                else if (tabletPortrait != null) StarsWideMode(PlaybackShuffleSymbol, R.string.queue_shuffle, queue.shuffle, !idle && transportEnabled && !queue.isRadio, Color.White, (tabletPortrait?.metrics?.let { Modifier.width(it.modeSlot) } ?: Modifier.weight(1f)).height(transportHeight)) { playback.updateQueue(playback.queue.toggleShuffle(songs)) }
                                                else Spacer(Modifier.weight(portraitTransportOuterWeight(idle)))
                                                StarsSkipButton(previousPhase.asState(), transportSize, skipTint,
                                                    (tabletPortrait?.metrics?.let { Modifier.width(it.skipSlot) } ?: Modifier.weight(1f)).height(transportHeight), enabled = !idle && transportEnabled,
                                                    mirrored = true, onClick = {
                                                        if (currentSong != null) {
                                                            previousClicks++
                                                            playback.previous()
                                                        }
                                                    })
                                                StarsPlayPauseButton(isPlaying, miniPlayScale.asState(), mini = false,
                                                    modifier = (tabletPortrait?.metrics?.let { Modifier.width(it.playSlot) } ?: Modifier.weight(1f)).height(transportHeight), enabled = transportEnabled,
                                                    onClick = ::togglePlayback, expandedSize = if (idle) transportSize else tabletPortrait?.metrics?.playSize ?: transportSize)
                                                StarsSkipButton(miniNextPhase.asState(), transportSize, skipTint,
                                                    (tabletPortrait?.metrics?.let { Modifier.width(it.skipSlot) } ?: Modifier.weight(1f)).height(transportHeight), enabled = !idle && transportEnabled,
                                                    onClick = ::skipForward)
                                                if (tablet != null) StarsTabletTransportMode(if (queue.repeat == QueueRepeat.One) "repeat.1" else "repeat", if (queue.repeat == QueueRepeat.One) R.string.queue_repeat_one else R.string.queue_repeat, queue.repeat != QueueRepeat.Off, !idle && transportEnabled && !queue.isRadio, tablet.songWidth, transportHeight, leading = false) { playback.updateQueue(playback.queue.cycleRepeat()) }
                                                else if (tabletPortrait != null) StarsWideMode(if (queue.repeat == QueueRepeat.One) "repeat.1" else "repeat", if (queue.repeat == QueueRepeat.One) R.string.queue_repeat_one else R.string.queue_repeat, queue.repeat != QueueRepeat.Off, !idle && transportEnabled && !queue.isRadio, Color.White, (tabletPortrait?.metrics?.let { Modifier.width(it.modeSlot) } ?: Modifier.weight(1f)).height(transportHeight)) { playback.updateQueue(playback.queue.cycleRepeat()) }
                                                else Spacer(Modifier.weight(portraitTransportOuterWeight(idle)))
                                            }
                                            Row(Modifier.rightPlayerColumn(volumeTop, portraitContentInset)
                                                .foldPanelControls(.8f, volumeTop),
                                                verticalAlignment = Alignment.CenterVertically) {
                                                PlayerVolumeControl(
                                                    readFraction = { playerMediaVolume.fraction }, idle = idle,
                                                    enabled = !queueDragging && transportControlsEnabled && (tablet != null || landscape == null || (!queueOpen && !lyricsOpen)),
                                                    onSeek = playerMediaVolume::seek,
                                                )
                                            }
                                            Box(
                                                (if (tablet != null) Modifier.align(Alignment.TopStart)
                                                    .absoluteOffset(tablet.toolLeft, extraControlsTop).requiredWidth(tablet.toolWidth)
                                                else Modifier.rightPlayerColumn(extraControlsTop, if (tabletPortrait != null) portraitContentInset else 0.dp))
                                                    .height(tabletPortrait?.metrics?.toolTouch ?: if (landscape == null) 48.dp else PhoneLandscapeShortcutTouchSize)
                                                    .foldPanelControls(.36f),
                                            ) {
                                                val outerButtonCenter = 20.dp // Unchanged handset landscape edge.
                                                val toggleSize = tabletPortrait?.metrics?.toolTouch ?: if (landscape == null) 48.dp else PhoneLandscapeShortcutTouchSize
                                                fun portraitToolOffset(index: Int): Dp =
                                                    portraitTransportToolCenter(controlWidth, index, idle, tabletPortrait?.metrics)
                                                PlayerPanelToggle(
                                                    open = lyricsRequested, idle = idle, unavailable = currentLyrics == null,
                                                    enabled = (currentLyrics != null || lyricsRequested) && playerControlsEnabled && !queueDragging && !lyricsControlsHidden,
                                                    symbol = if (lyricsRequested) "quote.bubble.fill" else "quote.bubble", description = stringResource(R.string.player_lyrics),
                                                    modifier = if (tablet != null) Modifier.align(Alignment.CenterEnd).offset(x = -56.dp).size(toggleSize)
                                                        else if (landscape == null) Modifier.offset { IntOffset((portraitToolOffset(0) - toggleSize / 2).roundToPx(), 0) }.size(toggleSize)
                                                        else Modifier.offset(x = outerButtonCenter - toggleSize / 2).size(toggleSize),
                                                ) {
                                                    playerMenuOpen = false
                                                    togglePlayerPane(PlayerPane.Lyrics)
                                                }
                                                MediaOutputButton(
                                                    audioManager = audioManager, active = isPlayerExpanded && !isPlayerClosing,
                                                    enabled = playerControlsEnabled && !queueDragging && !lyricsControlsHidden,
                                                    idle = idle, showName = landscape == null && tablet == null, touchSize = toggleSize,
                                                    visualStartAligned = tablet != null,
                                                    modifier = Modifier.align(if (tablet != null) Alignment.CenterStart else Alignment.Center),
                                                )
                                                QueueToggle(
                                                    queue = queue, open = queueOpen, idle = idle,
                                                    enabled = playerControlsEnabled && !queueDragging && !lyricsControlsHidden,
                                                    modifier = if (tablet != null) Modifier.align(Alignment.CenterEnd).size(toggleSize)
                                                        else if (landscape == null) Modifier.offset { IntOffset((portraitToolOffset(2) - toggleSize / 2).roundToPx(), 0) }.size(toggleSize)
                                                        else Modifier.offset(x = controlWidth - outerButtonCenter - toggleSize / 2).size(toggleSize),
                                                ) {
                                                    playerMenuOpen = false
                                                    togglePlayerPane(PlayerPane.Queue)
                                                }
                                            }
                                        }
                                        CompositionLocalProvider(LocalTabletPortraitPlayerMetrics provides tabletPortrait?.metrics) {
                                            RenderMetadataAndTransport()
                                        }
                                        val sharePanelHeader = tablet == null && landscape == null && dissolving && showQueueArtwork && currentSong != null && queue.current?.id == currentSong?.id

                                        // Measure the compact song and artist labels at their final
                                        // position. The moving opaque artwork reveals them naturally;
                                        // translating the compact lane made both labels slide in
                                        // from the right independently of the page transition.
                                        val compactTitleAppearance = Modifier.clipToBounds()

                                        fun auxiliaryPaneOpacity(panel: Float): Float =
                                            if (tablet != null || landscape != null || (!queueOpen && !lyricsOpen)) playerAuxiliaryPaneAlpha(panel) else panel

                                        val liftedHeader = Modifier.graphicsLayer {
                                            val panel = queueProgress()
                                            val parentAlpha = auxiliaryPaneOpacity(panel)
                                            // The pane already fades; do not apply its fade twice to the title.
                                            alpha = if (parentAlpha <= 0f) 0f else
                                                (playerCompactTitleAlpha(panel) / parentAlpha).coerceIn(0f, 1f)
                                        }
                                        fun auxiliaryPaneScale(lyrics: Boolean): Float {
                                            val mix = if (lyrics) panelMix.value else 1f - panelMix.value
                                            return if (dissolving) .92f + .08f * smoothStage(mix) else 1f
                                        }
                                        fun panelModifier(bottom: () -> Dp, lyrics: Boolean) = (if (tablet != null)
                                            Modifier.align(Alignment.TopStart).placeTabletDetailColumn(tablet, if (lyrics) lyricPaneTop else queueTop)
                                            else if (landscape == null)
                                            Modifier.align(Alignment.TopCenter).absoluteOffset(x = portraitViewportCenterOffset, y = queueTop).requiredWidth(portraitViewportWidth)
                                            else Modifier.align(Alignment.TopStart).absoluteOffset(
                                                x = landscape.rightLeft - PlayerPanelSideInset, y = queueTop)
                                                .requiredWidth(landscape.rightWidth + PlayerPanelSideInset * 2))
                                            .zIndex(if (lyrics == panelDisplaysLyrics) 1f else 0f)
                                            .then(if (lyrics) Modifier.requiredHeight((bottom() - lyricPaneTop).coerceAtLeast(1.dp))
                                            else Modifier.layout { measurable, constraints ->
                                                // The queue really gets taller as controls fold. Read the
                                                // spring at measure time so the surrounding player stays put.
                                                val height = (bottom() - queueTop).coerceAtLeast(1.dp).roundToPx()
                                                val child = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
                                                layout(child.width, child.height) { child.placeRelative(0, 0) }
                                            })
                                            .clipToBounds()
                                            // The parent transport edge does not move with the animated pane.
                                            // Clip outside its moving graphics layer so neither a tall row nor
                                            // a deferred native viewport update can paint over the controls.
                                            .then(if (lyrics) Modifier.drawWithContent {
                                                val edge = (lyricPaneBottom() - lyricPaneTop).toPx().coerceIn(0f, size.height)
                                                if (edge > 0f) clipRect(bottom = edge) { this@drawWithContent.drawContent() }
                                            } else Modifier)
                                            .graphicsLayer {
                                                val contentAlpha = panelSwapContentAlpha(lyrics)
                                                val panel = queueProgress()
                                                // Cover, lyrics and queue share the same expansion and
                                                // collapse; only a direct queue/lyric swap has its own scale.
                                                val paneAlpha = auxiliaryPaneOpacity(panel)
                                                alpha = contentAlpha * playerBackgroundAlpha() * paneAlpha
                                                if (dissolving) {
                                                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(.5f, .37f)
                                                    val scale = auxiliaryPaneScale(lyrics)
                                                    scaleX = scale
                                                    scaleY = scale
                                                }
                                                // Keep the pane's leading edge attached to the song row.
                                                // The fixed outer bounds reveal the contents from below.
                                                translationY = if (tablet != null) 0f else (nowPlayingRowTop(panel) - queueTop).toPx()
                                                if (tablet != null) translationX = size.width * .12f * (1f - panel)
                                            }
                                        @Composable fun RenderQueuePane() {
                                            if (queueList != null) {
                                                PlayerQueue(
                                                    modifier = panelModifier({ panelContentBottom() }, lyrics = false),
                                                    sideInset = portraitPaneInset, queue = queue, list = queueList, artwork = miniArtwork, showArtwork = showQueueArtwork, showHeader = tablet == null && !sharePanelHeader,
                                                    artistMenu = playerArtistMenu(true),
                                                    headerAppearance = if (sharedLandscapePanelHeader) Modifier else liftedHeader,
                                                    titleAppearance = compactTitleAppearance,
                                                    sheetDrag = sheetDrag, fluidBackdrop = playerFluidBackdrop,
                                                    restingHeight = (tablet?.detailBottom ?: landscape?.panelBottom ?: seekTop) - queueTop, playerBackdrop = playerBackdrop,
                                                    allowGestures = isPlayerExpanded && queueOpen && !isPlayerClosing,
                                                    enabled = playerControlsEnabled && queueOpen,
                                                    onShuffle = { playback.updateQueue(playback.queue.toggleShuffle(songs)) },
                                                    smartMixEnabled = playback.smartMixEnabled,
                                                    transitionStyle = playback.transitionSettings.style,
                                                    onSmartMixToggle = playback::toggleSmartMix,
                                                    onChange = playback::updateQueue,
                                                    onClearHistory = playback::clearRecentTracks,
                                                    onAddSongs = { playlistDetailPanel = "queue_music" },
                                                    onPick = { playQueue(queue.skipTo(it), true) },
                                                    onHistoryPick = {
                                                        playback.replayHistory(it)
                                                        queueList.requestScrollToItem(playback.queue.nowIndex)
                                                    },
                                                    onMove = { from, to -> playback.updateQueue(playback.queue.move(from, to)) },
                                                    onRemove = { id ->
                                                        val live = playback.queue
                                                        val updated = live.removeUpcoming(id)
                                                        if (updated !== live) playback.updateQueue(updated)
                                                    },
                                                    onDragging = { queueDragging = it }, onContextMenu = ::openPlayerContext,
                                                    onShowCover = { closePlayerPane() },
                                                    onTrackSwipe = panelSwipe,
                                                    phoneLandscape = landscape != null,
                                                    tabletPane = tablet != null,
                                                    portraitTransportModes = tabletPortrait != null,
                                                    scrollbarViewportHeight = (panelScrollbarBottom - queueTop).coerceAtLeast(0.dp),
                                                    scrollbarEndSpace = tablet?.detailRightInset ?: 0.dp,
                                                    actions = { trackActions(true) },
                                                )
                                            }
                                        }
                                        RenderQueuePane()
                                        // Interpolate visible bounds in sheet coordinates. The sheet already applies drag and rebound.
                                        // Keep the artwork measured once on lyrics entry. Scaling and
                                        // placement update on the render layer, not the whole player layout.
                                        val layerArtworkPose = tablet == null && landscape == null && panelDisplaysLyrics && sheetAtFullSize && !isPlayerClosing
                                        val measuredPanelPose = if (tablet != null || layerArtworkPose || landscape != null) 0f else coverPanelProgress()
                                        val targetArtworkSize = lerp(coverSize, queueCoverSize, measuredPanelPose)
                                        fun artworkSize() = lerp(miniCoverSize, targetArtworkSize, sheetProgress())
                                        val targetLeft = lerp(coverLeft, portraitViewportLeft + portraitPaneInset, measuredPanelPose)
                                        fun artworkLeft() = lerp(miniCoverStart(), tablet?.artworkLeft(queueProgress(), coverSize) ?: targetLeft, sheetProgress())
                                        // On exit, pick up the scrolled thumbnail rather than its initial position.
                                        val currentQueueThumbnailOffset by remember(queueList) {
                                            derivedStateOf {
                                                queueList?.layoutInfo?.visibleItemsInfo?.firstOrNull { it.key == "now" }?.offset
                                            }
                                        }
                                        val leavingQueue = queueList != null && ((!queueOpen && !lyricsOpen) || isPlayerClosing)
                                        val thumbnailOffset = if (leavingQueue) currentQueueThumbnailOffset else null
                                        val thumbnailTop = queueTop + with(density) { (thumbnailOffset ?: 0).toDp() }
                                        val targetTop = lerp(coverTop, thumbnailTop, measuredPanelPose)
                                        fun artworkTop() = lerp((miniHeight - miniCoverSize) / 2, targetTop, sheetProgress())
                                        val targetRadius = lerp(if (idle) 8.dp else 12.dp * coverScale, 8.dp, measuredPanelPose)
                                        fun artworkRadius() = lerp(if (idle) 5.dp else 7.dp, targetRadius, sheetProgress())
                                        // Keep the last real lyric surface mounted until the usual close spring ends.
                                        // A newly selected song may not have a lyric result yet, or may have no lyrics.
                                        val frozenLyric = heldPlayerLyrics.takeIf {
                                            currentLyrics == null && panelHasExtent && panelDisplaysLyrics
                                        }
                                        val lyricsSong = frozenLyric?.song ?: currentSong
                                        val lyricsWidthPx = with(density) {
                                            (tablet?.detailWidth ?: landscape?.let { it.rightWidth + PlayerPanelSideInset * 2 } ?: portraitViewportWidth).roundToPx()
                                        }
                                        val lyricAnnotations = playback.lyricAnnotationPreferences
                                        val lyricsWarmup = remember(isPlayerExpanded) { PlayerLyricsWarmup() }
                                        @Composable fun RenderLyricsContent() {
                                            StagePlayerLyrics(
                                                lyricsWarmup, currentLyrics, lyricsWidthPx, sideInset = portraitPaneInset,
                                                showTranslation = lyricAnnotations.translationOn,
                                                showPronunciation = lyricAnnotations.pronunciationOn,
                                                eligible = isPlayerExpanded && !isPlayerClosing && sheetAtFullSize &&
                                                    !lyricsOpen && !queueOpen && !panelHasExtent,
                                                position = { playback.positionMs },
                                            )
                                            val annotationsResident = panelHasExtent && (panelDisplaysLyrics || dissolving)
                                            if (annotationsResident) {
                                                val translationAvailable = annotationAvailability.translation
                                                val pronunciationAvailable = annotationAvailability.pronunciation
                                                val annotationsUnfolded by remember(panelControlsFold) {
                                                    derivedStateOf { panelControlsFold.value < .15f }
                                                }
                                                val annotationLeft = tablet?.annotationLeft ?: if (landscape == null) portraitViewportLeft + portraitPaneInset
                                                    else landscape.rightLeft - PlayerPanelSideInset + portraitPaneInset
                                                val annotationTop = tablet?.annotationTop ?: (panelContentBottom(0f) - (if (landscape == null) 26.dp else 8.dp) - 33.dp)
                                                PlayerLyricsAnnotationControl(
                                                    backdrop = playerFluidBackdrop,
                                                    translationAvailable = translationAvailable,
                                                    pronunciationAvailable = pronunciationAvailable,
                                                    translationOn = lyricAnnotations.translationOn,
                                                    pronunciationOn = lyricAnnotations.pronunciationOn,
                                                    onTranslation = lyricAnnotations::toggleTranslation,
                                                    onPronunciation = lyricAnnotations::togglePronunciation,
                                                    onControlInteraction = reportLyricControlInteraction,
                                                    enabled = playerControlsEnabled && lyricsOpen && annotationsUnfolded && !lyricsControlsHidden,
                                                    tabletPane = tablet != null,
                                                    modifier = Modifier.align(Alignment.TopStart)
                                                        .absoluteOffset(x = annotationLeft, y = annotationTop)
                                                        .foldPanelControls(1f, foldDistance = panelContentBottom(1f) - panelContentBottom(0f))
                                                        .graphicsLayer {
                                                            // Reveal in place; only the transport fold moves it.
                                                            alpha = auxiliaryPaneOpacity(queueProgress()) * panelSwapContentAlpha(lyrics = true)
                                                        },
                                                )
                                            }
                                            if ((panelDisplaysLyrics || dissolving) && panelHasExtent && lyricsSong != null) {
                                                val lyricControlsEnabled = playerControlsEnabled && lyricsOpen
                                                val lyricGesturesEnabled = frozenLyric == null && isPlayerExpanded && lyricsOpen && !isPlayerClosing
                                                val lyricSeekEnabled = frozenLyric == null && lyricControlsEnabled && mediaPlayer.value != null
                                                PlayerLyricsPane(
                                                    song = lyricsSong,
                                                    artistMenu = playerArtistMenu(true),
                                                    lyrics = frozenLyric?.lyrics ?: currentLyrics,
                                                    warmup = lyricsWarmup,
                                                    expectedWidthPx = lyricsWidthPx,
                                                    sideInset = portraitPaneInset,
                                                    artwork = miniArtwork,
                                                    showArtwork = showQueueArtwork,
                                                    showHeader = tablet == null && !sharePanelHeader && !sharedLandscapePanelHeader,
                                                    headerAppearance = liftedHeader,
                                                    titleAppearance = compactTitleAppearance,
                                                    enabled = lyricControlsEnabled,
                                                    allowGestures = lyricGesturesEnabled,
                                                    canSeek = lyricSeekEnabled,
                                                    headerDragModifier = playerDragModifier,
                                                    sheetDrag = sheetDrag,
                                                    sheetLyricViewport = playerLyricViewport.takeIf { tablet != null || tabletPortrait != null },
                                                    scrubPositionMs = lyricScrubPosition.takeIf { frozenLyric == null },
                                                    onControlInteraction = reportLyricControlInteraction,
                                                    collapsedControlsTop = if (lyricsControlsHidden) (landscape?.togglesTop ?: seekTop) - queueTop else null,
                                                    controlsFoldProgress = { controlFold() },
                                                    onBrowseStateChanged = { lyricsBrowsing = it },
                                                    onSwipeControls = { collapse ->
                                                        if (tablet == null && lyricsPlaying && lyricsOpen && timedLyrics && !playback.smartMixActive) lyricsControlsCollapsed = collapse
                                                    },
                                                    onRevealControls = {
                                                        lyricsControlsCollapsed = false
                                                        lyricsControlTouch++
                                                    },
                                                    positionSample = { frozenLyric?.positionMs ?: playbackPositionMs },
                                                    playing = frozenLyric == null && isPlaying && playerPrepared,
                                                    playbackIntent = frozenLyric == null && isPlaying,
                                                    seekRevision = frozenLyric?.seekRevision ?: playback.externalSeekRevision,
                                                    readPosition = { frozenLyric?.positionMs ?: mediaPlayer.value?.let { playback.positionMs } },
                                                    onSeek = { target ->
                                                        mediaPlayer.value?.takeIf { player ->
                                                            player.currentMediaItem != null &&
                                                                player.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
                                                        }?.let { player ->
                                                            seekToLyricAndPlay(target, lyricsSong.durationMs, playback::seek, { playback.requestPlaying(true) })
                                                            val landed = playback.positionMs
                                                            playbackPositionMs = landed
                                                            LyricTapPlayback(landed, playback.player?.isPlaying == true, playback.player?.playWhenReady == true)
                                                        }
                                                    },
                                                    onShowCover = { closeLyricsPane() },
                                                    trackQueue = queue, onTrackSwipe = panelSwipe,
                                                    phoneLandscape = landscape != null,
                                                    tabletPane = tablet != null,
                                                    showTranslation = lyricAnnotations.translationOn,
                                                    showPronunciation = lyricAnnotations.pronunciationOn,
                                                    stablePanelHeight = (lyricPaneBottom(1f) - lyricPaneTop).coerceAtLeast(1.dp),
                                                    scrollbarViewportHeight = (panelScrollbarBottom - lyricPaneTop).coerceAtLeast(0.dp),
                                                    scrollbarEndSpace = tablet?.detailRightInset ?: 0.dp,
                                                    visiblePanelHeight = {
                                                        playerLyricVisiblePanelHeight(
                                                            (lyricPaneBottom(1f) - lyricPaneTop).coerceAtLeast(1.dp).value,
                                                            (lyricPaneBottom() - lyricPaneTop).value,
                                                            if (tablet != null) 0f else (nowPlayingRowTop(queueProgress()) - queueTop).value,
                                                            auxiliaryPaneScale(lyrics = true),
                                                        ).dp
                                                    },
                                                    modifier = panelModifier({ lyricPaneBottom(1f) }, lyrics = true),
                                                    timedFocusCenter = tablet?.lyricCenter ?: landscape?.lyricFocusCenter,
                                                    actions = { trackActions(true) },
                                                )
                                            }
                                            if (sharePanelHeader && lyricsSong != null) {
                                                // Both modes use the same header at rest; it does not dissolve with the rows.
                                                val headerListState = queueList
                                                val queueHeaderAlpha by remember(headerListState, density) {
                                                    derivedStateOf {
                                                        val offset = headerListState?.layoutInfo?.visibleItemsInfo
                                                            ?.firstOrNull { it.key == "now" }?.offset
                                                        val height = with(density) { queueCoverSize.toPx() }
                                                        if (offset == null) 0f else (1f - kotlin.math.abs(offset) / height).coerceIn(0f, 1f)
                                                    }
                                                }
                                                QueueNowPlayingHeader(
                                                    lyricsSong, miniArtwork, true, playerControlsEnabled,
                                                    sideInset = portraitPaneInset,
                                                    artistMenu = playerArtistMenu(true),
                                                    onShowCover = { closePlayerPane() },
                                                    trackQueue = queue, onTrackSwipe = panelSwipe,
                                                    phoneLandscape = landscape != null,
                                                    modifier = Modifier.align(Alignment.TopCenter).absoluteOffset(x = portraitViewportCenterOffset, y = queueTop)
                                                        .then(if (tabletPortrait != null) Modifier.requiredWidth(portraitViewportWidth) else Modifier).zIndex(2f)
                                                        .graphicsLayer { alpha = queueHeaderAlpha + (1f - queueHeaderAlpha) * smoothStage(panelMix.value) }
                                                        .then(playerDragModifier),
                                                    actions = { trackActions(true) },
                                                )
                                            }
                                        }
                                        RenderLyricsContent()
                                        @Composable fun RenderOrdinaryArtwork() {
                                            val viewportShadow = tablet != null
                                            if (viewportShadow && !idle && playerHasExtent) Box(
                                                Modifier.fillMaxSize().zIndex(-1f).viewportPlayerArtworkShadow(
                                                    renderedEdge = { artworkSize() }, corner = { artworkRadius() },
                                                    artworkAspect = { 1f + (fullArtworkAspect - 1f) * sheetProgress() },
                                                    left = { artworkLeft() + (fullWidth - currentWidth()) / 2 },
                                                    top = { artworkTop() },
                                                    visibility = { sheetProgress() * (1f - editorialOpacity() * editorialReady.value) },
                                                )
                                            )
                                            if (tablet != null || landscape != null || !showQueueArtwork) PlayerSheetArtworkLayer(
                                                modifier = Modifier.align(Alignment.TopStart)
                                                    // The moving opaque cover must occlude the lyric layer
                                                    // where their bounds cross, not the other way around.
                                                    .zIndex(if (panelHasExtent && isPlayerExpanded && !isPlayerClosing) 1.5f else 0f)
                                                    .chromePlacement {
                                                        // Cover coordinates are local to the moving shell,
                                                        // unlike the centered portrait controls.
                                                        val inset = if (landscape == null)
                                                            (fullWidth.roundToPx() - currentWidth().roundToPx()) / 2 else 0
                                                        IntOffset(artworkLeft().roundToPx() + inset, artworkTop().roundToPx())
                                                    }
                                                    .chromeWidth { artworkSize() }.chromeHeight { artworkSize() }
                                                    .trackSwipeGesture(coverSwipe, queue, coverSwipeEnabled && !editorialAtRest && !editorialTarget, ::switchTrackFromMetadata)
                                                    .then(if (coverTapEnabled && !editorialAtRest && !editorialTarget)
                                                        Modifier.clickable(indication = null, interactionSource = null,
                                                            onClick = { tappedFullScreenArtwork = true })
                                                        else Modifier)
                                                    .graphicsLayer {
                                                        if (layerArtworkPose) {
                                                            val pose = coverPanelProgress()
                                                            val scale = lerp(coverSize, queueCoverSize, pose) / coverSize
                                                            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
                                                            scaleX = scale
                                                            scaleY = scale
                                                            translationX = (portraitViewportLeft + portraitPaneInset - coverLeft).toPx() * pose
                                                            translationY = (thumbnailTop - coverTop).toPx() * pose
                                                        }
                                                        val cardOpacity = if (tablet == null && landscape == null && !idle && leavingQueue && thumbnailOffset == null)
                                                            smoothStage((1f - sheetProgress() * queueProgress()) * 3f) else 1f
                                                        alpha = cardOpacity * (1f - editorialOpacity())
                                                    },
                                                artworkWidth = targetArtworkSize,
                                                displayedWidth = { artworkSize() },
                                                outerCorner = { artworkRadius() },
                                                imageCorner = {
                                                    if (layerArtworkPose) {
                                                        val pose = coverPanelProgress()
                                                        val scale = (lerp(coverSize, queueCoverSize, pose) / coverSize).coerceAtLeast(.01f)
                                                        lerp(artworkRadius(), 8.dp, pose) / scale
                                                    } else artworkRadius()
                                                },
                                                shadow = if (idle || !playerHasExtent || viewportShadow) null else ({
                                                    val pose = if (tablet != null) 0f else coverPanelProgress()
                                                    
                                                    val shadowScale = if (layerArtworkPose)
                                                        (lerp(coverSize, queueCoverSize, pose) / coverSize).coerceAtLeast(.01f) else 1f
                                                    applyPlayerArtworkShadow(if (layerArtworkPose) coverSize * shadowScale else artworkSize(), shadowScale, sheetProgress())
                                                }),
                                                idle = idle,
                                                artworkAspect = if (idle) 1f else fullArtworkAspect,
                                                artworkAspectReveal = { sheetProgress() * (if (tablet != null) 1f else 1f - coverPanelProgress()) },
                                            ) {
                                                if (idle) {
                                                    SheetIdleArtwork(
                                                        { sheetProgress() }, darkMini = miniMaterial.isDark,
                                                        miniInk = miniMaterial.colors.content,
                                                    )
                                                } else {
                                                    ArtworkImage(if (isPlayerExpanded || isPlayerClosing) shapedArtwork else miniArtwork,
                                                        null, Modifier.fillMaxSize())

                                                }
                                            }
                                        }
                                        RenderOrdinaryArtwork()
                                        } // fixed full-player viewport; mini controls stay in shell coordinates
                                        } // preserve approved player glyph fallback set
                                        CompositionLocalProvider(
                                            io.github.neoruaa.glasmio.icons.LocalUseLicensedGlyphs provides true,
                                            LocalGlassColors provides miniMaterial.colors,
                                            LocalContentColor provides miniMaterial.colors.content,
                                        ) {
                                            val miniContentModifier = Modifier.align(Alignment.Center)
                                                    .chromePlacement {
                                                        val y = miniCenterY() - currentTop() - currentHeight() / 2 + rebound() -
                                                            if (isPlayerClosing) 0.dp else 12.dp * sheetProgress()
                                                        IntOffset(0, y.roundToPx())
                                                    }
                                                    .chromeWidth { miniWidth() }
                                                    .then(if (isPlayerExpanded || isPlayerClosing)
                                                        Modifier.clearAndSetSemantics { hideFromAccessibility() } else Modifier)
                                            if (wideMini != null) {
                                                val miniEnabled = !isPlayerExpanded && !isPlayerClosing
                                                StarsTabletMiniPlayerContent(miniContentModifier, wideMini,
                                                    currentSong, queue, isPlaying, miniEnabled, currentLyrics != null,
                                                    miniHeight, miniPlayScale.asState(), previousPhase.asState(), miniNextPhase.asState(),
                                                    ::miniContentAlpha, TabletMiniActions(
                                                        { openPlayer() }, ::togglePlayback,
                                                        { if (currentSong != null) { previousClicks++; playback.previous() } },
                                                        ::skipForward, { playback.updateQueue(playback.queue.toggleShuffle(songs)) },
                                                        { playback.updateQueue(playback.queue.cycleRepeat()) },
                                                        { if (!lyricsRequested) togglePlayerPane(PlayerPane.Lyrics); openPlayer() },
                                                        { if (!queueOpen) togglePlayerPane(PlayerPane.Queue); openPlayer() },
                                                        ::switchTrackFromMetadata,
                                                        { song, preview -> openPlayerContext(song, preview, false) }
                                                    ), miniContextSource) { target ->
                                                        var miniMoreOpen by remember(currentSong?.id) { mutableStateOf(false) }
                                                        LaunchedEffect(miniEnabled) { if (!miniEnabled) miniMoreOpen = false }
                                                        if (!miniEnabled) Spacer(Modifier.width(target).height(miniHeight))
                                                        else SharedSongMenu(expanded = miniMoreOpen && miniEnabled,
                                                            onExpandedChange = { miniMoreOpen = it }, song = currentSong,
                                                            inLibrary = currentSong?.id?.let { it in savedSongs.ids } == true,
                                                            onAdd = addToLibrary, onRemove = removeFromLibrary,
                                                            backdrop = listMenuBackdrop, forceAboveAnchor = true,
                                                            heightOverride = 408.dp, menuWidth = SongMenuWidth,
                                                            anchorEnabled = miniEnabled && currentSong != null,
                                                            anchor = { click -> StarsMoreButton(click, Modifier.width(target).height(miniHeight),
                                                                22.dp, miniMaterial.colors.content, miniEnabled && currentSong != null, amll = true) },
                                                            menuDestinations = resolveBackgroundPlayerMenu,
                                                            onOpenAlbum = { openSongAlbum(it, fromPlayer = false) },
                                                            onOpenPlaylist = { openSongPlaylist(it) },
                                                            onOpenCredits = { openSongCredits(it, fromPlayer = false) },
                                                            onOpenArtist = { openSongArtist(it, fromPlayer = false) },
                                                            showArtistSubtitle = true)
                                                    }
                                            } else StarsMiniPlayerContent(
                                                modifier = miniContentModifier,
                                                song = currentSong, queue = queue, playing = isPlaying,
                                                enabled = !isPlayerExpanded && !isPlayerClosing,
                                                nextEnabled = !idle && !isPlayerExpanded && !isPlayerClosing && !compactTarget,
                                                height = collapsedControlSize, coverSize = miniCoverSize, coverStart = miniCoverStart(),
                                                playScale = miniPlayScale.asState(), skipProgress = miniNextPhase.asState(),
                                                compactProgress = compactProgressState, opacity = ::miniContentAlpha,
                                                onOpen = { openPlayer() }, onTogglePlayback = ::togglePlayback,
                                                onSkipForward = ::skipForward, onSwitch = ::switchTrackFromMetadata, onContextMenu = { song, preview -> openPlayerContext(song, preview, false) }, previewSource = miniContextSource,
                                            )
                                        }
                                        }
                                    }

                                    }
                                    PlaybackAudioDetails(
                                        format = playbackAudioDetails.takeIf { isPlayerExpanded && !isPlayerClosing },
                                        backdrop = playerBackdrop,
                                        modifier = Modifier.starsAppTransientLayer(),
                                        onDismiss = { playbackAudioDetails = null },
                                    )
                                }
                            }
                            }
                            }
                        },
                    )
                }
                }
            }
        }
    }
}
}
}

/** Each root owns one live body recording. The separate opaque loading
 * fixture and outgoing/retained entries never become that recording's owner. */
private class RootSidebarBodySources(
    private val bodies: Map<String, LayerBackdrop>,
) {
    private val owners = mutableStateMapOf<String, Any>()
    private val loaders = mutableStateMapOf<String, Any>()
    private val ready = mutableStateMapOf<String, Any>()

    fun isRoot(route: String) = route == "search" || route in bodies
    fun body(route: String): LayerBackdrop? = bodies[route]
    fun attach(route: String, owner: Any) {
        owners[route] = owner
        loaders.remove(route)
        ready.remove(route)
    }
    fun detach(route: String, owner: Any) {
        if (owners[route] !== owner) return
        owners.remove(route)
        loaders.remove(route)
        ready.remove(route)
    }
    fun showLoader(route: String, owner: Any) {
        if (owners[route] !== owner) return
        loaders[route] = owner
        ready.remove(route)
    }
    fun hideLoader(route: String, owner: Any) {
        if (loaders[route] === owner) loaders.remove(route)
    }
    fun markReady(route: String, owner: Any) {
        if (owners[route] === owner) ready[route] = owner
    }
    fun mountedWithoutLoader(route: String): Boolean =
        owners[route] != null && loaders[route] == null
    fun isReady(route: String): Boolean =
        mountedWithoutLoader(route) && ready[route] === owners[route]
    fun readyBody(route: String): LayerBackdrop? = body(route).takeIf { isReady(route) }
}

@Composable
private fun rememberRootSidebarBodySources(): RootSidebarBodySources {
    val home = rememberLayerBackdrop()
    val browse = rememberLayerBackdrop()
    val library = rememberLayerBackdrop()
    return remember(home, browse, library) {
        RootSidebarBodySources(mapOf("home" to home, "browse" to browse, "library" to library))
    }
}

/** Same width/offset/padding constraints as the chrome's static modifiers,
 * but the spring is read only by the phase that actually consumes it. */
private class MenuHostWindowInputs(
    val phoneLandscape: Boolean, val tabletNavigation: Boolean, val tabletPlayerWindow: Boolean, val tabletContent: Boolean,
    val navBarInset: Dp, val statusBarInset: Dp, val pageStatusBarInset: Dp,
    val bottomPadding: Dp, val bottomCenter: Dp, val safeSides: WindowInsets, val navigationBars: WindowInsets,
    val phoneLandscapeState: State<Boolean>, val pageTopState: State<Dp>, val bottomStateOwner: State<State<Dp>>,
    val homeHeading: RootHeaderMotion, val browseHeading: RootHeaderMotion,
    val libraryHeading: RootHeaderMotion, val searchHeading: RootHeaderMotion,
)

internal fun Modifier.chromeWidth(target: () -> Dp) = layout { measurable, constraints ->
    val width = constraints.constrainWidth(target().roundToPx().coerceAtLeast(0))
    val child = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
    layout(child.width, child.height) { child.placeRelative(0, 0) }
}

private fun Modifier.chromeHeight(target: () -> Dp) = layout { measurable, constraints ->
    val height = target().roundToPx().coerceAtLeast(0)
    // Like requiredHeight, this deliberately uses the requested shell height.
    val child = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
    layout(child.width, child.height) { child.placeRelative(0, 0) }
}

private fun Modifier.playerSheetViewport(width: Dp, height: Dp, center: Boolean, absolute: Boolean = false) =
    layout { measurable, constraints ->
        val fullWidth = width.roundToPx().coerceAtLeast(1)
        val fullHeight = height.roundToPx().coerceAtLeast(1)
        val child = measurable.measure(Constraints.fixed(fullWidth, fullHeight))
        val visibleWidth = constraints.constrainWidth(fullWidth)
        val visibleHeight = constraints.constrainHeight(fullHeight)
        layout(visibleWidth, visibleHeight) {
            if (absolute) child.place(0, 0) else child.placeRelative(if (center) (visibleWidth - fullWidth) / 2 else 0, 0)
        }
    }

@Composable
private fun PlayerSheetArtworkLayer(
    modifier: Modifier,
    artworkWidth: Dp,
    displayedWidth: () -> Dp,
    outerCorner: () -> Dp,
    imageCorner: () -> Dp,
    shadow: (androidx.compose.ui.draw.DropShadowScope.() -> Unit)?,
    idle: Boolean,
    artworkAspect: Float = 1f,
    artworkAspectReveal: () -> Float = { 1f },
    content: @Composable BoxScope.() -> Unit,
) {
    val coverGround = remember {
        Brush.linearGradient(listOf(Color(0xFF5477C5), Color(0xFF1D326D), Color(0xFF111C40)))
    }
    // The shadow keeps the exact moving outline and is measured separately
    // from the large, shared bitmap which keeps one stable display size.
    val shadowModifier = if (shadow == null) Modifier else Modifier.dropShadow(RoundedCornerShape(outerCorner()), shadow)
    val shaped = kotlin.math.abs(artworkAspect - 1f) > .015f
    Box(modifier.then(if (shaped) Modifier else shadowModifier)) {
        Box(Modifier.playerSheetViewport(artworkWidth, artworkWidth, center = false, absolute = true)) {
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    val scale = (displayedWidth().roundToPx().toFloat() / artworkWidth.roundToPx().coerceAtLeast(1)).coerceAtLeast(.01f)
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
                    scaleX = scale
                    scaleY = scale
                    shape = RoundedCornerShape(imageCorner() / scale)
                    clip = !shaped
                }.then(if (idle || shaped) Modifier else Modifier.background(coverGround)),
                contentAlignment = Alignment.Center,
            ) {
                if (!shaped) content()
                else Box(Modifier.fillMaxSize().fitArtworkCard {
                    1f + (artworkAspect - 1f) * artworkAspectReveal().coerceIn(0f, 1f)
                }.then(shadowModifier).graphicsLayer {
                    val scale = (displayedWidth().roundToPx().toFloat() / artworkWidth.roundToPx().coerceAtLeast(1)).coerceAtLeast(.01f)
                    shape = RoundedCornerShape(imageCorner() / scale)
                    clip = true
                }.background(coverGround), content = content)
            }
        }
    }
}

@Composable
private fun SheetIdleArtwork(progress: () -> Float, darkMini: Boolean, miniInk: Color) =
    IdleArtwork(progress(), darkMini = darkMini, miniInk = miniInk)

private fun Modifier.chromePlacement(offset: androidx.compose.ui.unit.Density.() -> IntOffset) =
    layout { measurable, constraints ->
        val child = measurable.measure(constraints)
        val density = this
        layout(child.width, child.height) {
            val shift = offset(density)
            child.placeRelative(shift.x, shift.y)
        }
    }

private fun Modifier.chromeHorizontalPadding(target: () -> Dp) = layout { measurable, constraints ->
    val pad = target().roundToPx().coerceAtLeast(0)
    val horizontal = pad * 2
    val child = measurable.measure(constraints.offset(horizontal = -horizontal))
    layout(constraints.constrainWidth(child.width + horizontal), constraints.constrainHeight(child.height)) {
        child.placeRelative(pad, 0)
    }
}

internal fun navigationContentBottomInset(
    chromeCenterInset: Dp,
    miniPlayerHeight: Dp,
    miniPlayerVerticalOffset: Dp,
    breathingRoom: Dp,
): Dp = chromeCenterInset - miniPlayerVerticalOffset + miniPlayerHeight / 2 + breathingRoom

private fun ScrollableState.navigationAtPageTop(): Boolean = when (this) {
    is LazyListState -> firstVisibleItemIndex == 0 && firstVisibleItemScrollOffset == 0 && !canScrollBackward
    is LazyGridState -> firstVisibleItemIndex == 0 && firstVisibleItemScrollOffset == 0 && !canScrollBackward
    is ScrollState -> value == 0 && !canScrollBackward
    else -> !canScrollBackward
}

private fun ScrollableState.scrollableRangePx(): Float {
    if (this is ScrollState) return maxValue.toFloat()
    if (!canScrollForward && !canScrollBackward) return 0f
    scrollIndicatorState?.let {
        if (it.contentSize > 0 && it.contentSize < Int.MAX_VALUE && it.viewportSize > 0) {
            return (it.contentSize - it.viewportSize).coerceAtLeast(0).toFloat()
        }
    }
    return when (this) {
        is LazyListState -> {
            val layout = layoutInfo
            val visible = layout.visibleItemsInfo
            val mean = if (visible.isEmpty()) 0f else visible.sumOf { it.size }.toFloat() / visible.size
            (mean * layout.totalItemsCount + layout.beforeContentPadding + layout.afterContentPadding -
                layout.viewportSize.height).coerceAtLeast(0f)
        }
        is LazyGridState -> {
            val layout = layoutInfo
            val visible = layout.visibleItemsInfo.filter { it.row >= 0 }
            val rows = visible.groupBy { it.row }.values
            val height = rows.sumOf { row -> row.maxOf { it.size.height } }
            val meanPerItem = if (visible.isEmpty()) 0f else height.toFloat() / visible.size
            (meanPerItem * layout.totalItemsCount + layout.beforeContentPadding + layout.afterContentPadding -
                layout.viewportSize.height).coerceAtLeast(0f)
        }
        else -> 0f
    }
}

private val artistSeparators = Regex("、|,\\s+|\\s+&\\s*|;\\s+|/")

internal fun splitArtists(metadata: String): List<String> =
    cleanArtistNames(metadata.split('\u0000').flatMap { it.split(artistSeparators) })

@Composable
private fun DeviceSongRow(
    song: DeviceSong, menuBackdrop: io.github.neoruaa.glasmio.glass.render.Backdrop,
    onPlay: () -> Unit, onAdd: (DeviceSong) -> Unit, onRemove: (DeviceSong) -> Unit,
    modifier: Modifier = Modifier,
    searchCaption: String? = null,
    lyricExcerpt: String? = null,
    compactLibraryRow: Boolean = false,
    albumTrackNumber: Int? = null,
    artistChartHeight: Dp? = null,
    artistChartDivider: Boolean = true,
    playlistDetailRow: Boolean = false,
    artistDetailRow: Boolean = false,
    onRemovePlaylist: ((DeviceSong) -> Unit)? = null,
    browseShelfRow: Boolean = false,
    browseShelfDivider: Boolean = true,
    browseChartRank: Int? = null,
    albumPlaylistTrack: Boolean = false,
    favoriteIndicator: Boolean = false,
    onMoreMenuOpening: (() -> Unit)? = null,
) {
    val horizontalInset = if (artistDetailRow) ArtistDetailContentInset else if (playlistDetailRow) 16.dp else if (albumTrackNumber != null || albumPlaylistTrack || compactLibraryRow || searchCaption != null) 18.dp else 24.dp
    val landscape = isPhoneLandscapeLayout()
    val rowHeight = artistChartHeight ?: if (browseShelfRow) (if (landscape) 44.dp else 46.dp) else if (landscape) {
        if (lyricExcerpt != null) 56.dp else 46.dp
    } else if (playlistDetailRow) 46.dp else if (albumTrackNumber != null || albumPlaylistTrack) 49.dp else if (compactLibraryRow) 51.dp else if (searchCaption != null) 66.dp else 54.dp
    val artSize = if (browseShelfRow) (if (landscape) 36.dp else 40.dp) else if (artistChartHeight != null) artistChartHeight * .85f else if (landscape) 36.dp else if (compactLibraryRow) 44.dp else if (searchCaption != null) 49.dp else 40.dp
    val rowMenus = LocalSongRowMenus.current
    val rowMenuAnchor = key(song.id) {
        val source = rememberGlasmioMenuAnchorState()
        remember(source) { SongRowMenuAnchor(source) }
    }
    val menuContext = androidx.compose.runtime.currentCompositionLocalContext
    val rowDestinationResolver = LocalSongMenuDestinations.current
    val collectionMenuDestinations = remember(rowDestinationResolver, playlistDetailRow, albumTrackNumber) {
        if (playlistDetailRow || albumTrackNumber != null) {
            { track: DeviceSong -> rowDestinationResolver(track).copy(artists = emptyList()) }
        } else null
    }
    val contextSource = remember(song.id) { ContextPreviewSource() }
    val openAlbumPreview = LocalOpenSongAlbum.current
    val openContextMenu: () -> Unit = {
        contextSource.songPreview(song, open = { openAlbumPreview(song) }, sourceArtSize = artSize,
            sourceInset = horizontalInset, trackNumber = albumTrackNumber)?.let { preview ->
            rowMenus?.open(SongRowMenuRequest(song, rowMenuAnchor, menuContext, menuBackdrop,
                onAdd, onRemove, onRemovePlaylist, preview = preview, destinations = collectionMenuDestinations))
        }
    }
    val collectionSearch = LocalLibrarySearchLayout.current
    val openMenu: () -> Unit = {
        if (rowMenus != null && rowMenuAnchor.bounds() != null) {
            // Opening a menu does not submit a search or replace its result list.
            onMoreMenuOpening?.invoke()
            collectionSearch?.takeIf { it.active }?.dismissEditing()
            rowMenus.open(SongRowMenuRequest(song, rowMenuAnchor, menuContext, menuBackdrop, onAdd, onRemove, onRemovePlaylist, destinations = collectionMenuDestinations))
        }
    }
    val sides = if (browseShelfRow) PhoneLandscapeSideInsets(0.dp, 0.dp) else if (artistChartHeight != null) PhoneLandscapeSideInsets(0.dp, 0.dp)
        else if (searchCaption != null) PhoneLandscapeSideInsets(horizontalInset, horizontalInset)
        else phoneLandscapePageSides(horizontalInset)
    val landscapeColumns = !browseShelfRow && landscape && albumTrackNumber == null && searchCaption == null && artistChartHeight == null
    val duration = song.durationMs.coerceAtLeast(0L) / 1000
    val rowDivider = Modifier.fillMaxWidth().padding(start = sides.start + artSize + 10.dp,
        end = sides.end)
        .height(1.dp).background(if (favoriteIndicator) favoritePlaylistDividerColor(GlasmioTheme.colors.isDark) else GlasmioTheme.colors.separator)
    Column(modifier) {
        if (searchCaption != null) Spacer(rowDivider)
        SongSwipeRow(song, menuBackdrop, onRemove, onRemovePlaylist,
            enabled = !browseShelfRow, modifier = Modifier.fillMaxWidth(), divider = { swipeDivider ->
                if (!albumPlaylistTrack && searchCaption == null && albumTrackNumber == null && (artistChartHeight == null || artistChartDivider) && (!browseShelfRow || browseShelfDivider)) Spacer(swipeDivider.then(rowDivider))
            }) { swipeMotion, closeSwipe ->
        val rowMenuClick = { if (!closeSwipe()) openMenu() }
        SideEffect {
            contextSource.directOpener = {
                if (rowMenus == null || rowMenus.selected != null || closeSwipe()) false
                else {
                    openContextMenu()
                    rowMenus.selected?.request?.preview?.source === contextSource
                }
            }
        }
        Box(swipeMotion.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().contextPreviewSource(contextSource).padding(sides.contentPadding(0.dp))
                .height(if (artistChartHeight != null && artistChartDivider) rowHeight - 1.dp else rowHeight),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.weight(1f).fillMaxHeight().combinedClickable(
                    interactionSource = null, indication = LocalIndication.current,
                    onClick = { if (!closeSwipe()) onPlay() }, onLongClick = { if (!closeSwipe()) openContextMenu() },
                ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val playingSource = rememberIsPlayingSourceRow(song)
                if (albumTrackNumber == null) PlayingSourceThumbnail(song, artSize, playingSource)
                else if (playingSource) PlayingSourceBars(Modifier.width(22.dp).height(17.dp))
                else Text(albumTrackNumber.toString(), Modifier.widthIn(min = 16.dp, max = 32.dp),
                    color = GlasmioTheme.colors.secondaryContent, fontSize = 13.sp)
                if (browseChartRank != null) Text(browseChartRank.toString(), Modifier.width(26.dp).padding(start = 4.dp),
                    fontSize = 14.sp, fontWeight = FontWeight.Medium, color = GlasmioTheme.colors.content,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                if (landscapeColumns) {
                    MixedMusicText(song.title, Modifier.weight(1.15f).padding(start = 10.dp, end = 12.dp),
                        style = GlasmioTheme.typography.bodyMedium.copy(fontSize = 15.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    MixedMusicText(song.artist, Modifier.weight(1f), color = GlasmioTheme.colors.secondaryContent,
                        style = GlasmioTheme.typography.bodyMedium.copy(fontSize = 14.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                } else Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    val titleStyle = GlasmioTheme.typography.bodyMedium.copy(fontSize = if (artistChartHeight != null || browseShelfRow) 14.sp else 15.sp)
                    MixedMusicText(song.title, style = titleStyle,
                        color = if (playlistDetailRow || albumPlaylistTrack || albumTrackNumber != null || artistChartHeight != null) GlasmioTheme.colors.content else androidx.compose.ui.graphics.Color.Unspecified,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val detailStyle = GlasmioTheme.typography.bodySmall.copy(fontSize = if (browseShelfRow) 12.sp else 13.sp)
                    val chartCaption = if (artistChartHeight == null || song.albumTitleMissing) null else
                        listOfNotNull(song.album, song.year.takeIf { it > 0 }?.let {
                            stringResource(R.string.artist_album_year, it)
                        }).joinToString(" · ")
                    MixedMusicText(chartCaption ?: searchCaption ?: song.artist, style = detailStyle,
                        color = GlasmioTheme.colors.secondaryContent, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (lyricExcerpt != null) Text(stringResource(R.string.hub_lyric_excerpt, lyricExcerpt),
                        style = detailStyle,
                        color = GlasmioTheme.colors.secondaryContent, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (landscape && (landscapeColumns || albumTrackNumber != null) && duration > 0) {
                Text(String.format(LocalConfiguration.current.locales[0] ?: java.util.Locale.ROOT, "%d:%02d", duration / 60, duration % 60),
                    Modifier.padding(start = 8.dp, end = 3.dp), color = GlasmioTheme.colors.secondaryContent, fontSize = 14.sp)
            }
            StarsMoreButton(rowMenuClick,
                Modifier.width(40.dp).height(if (browseShelfRow) rowHeight else 54.dp)
                    .onGloballyPositioned { rowMenuAnchor.coordinates = it }
                    .glasmioMenuAnchor(rowMenuAnchor.source, onOpenMenu = rowMenuClick),
                26.dp, if (browseShelfRow) GlasmioTheme.colors.secondaryContent else GlasmioTheme.colors.content)
        }
        if (favoriteIndicator) {
            Box(Modifier.align(Alignment.CenterStart).padding(start = (sides.start - 12.dp).coerceAtLeast(0.dp))) {
                SfIcon("star.fill", null, size = 9.dp, tint = GlasmioTheme.colors.secondaryContent)
            }
        }
        }
        }

    }
}


internal fun Modifier.marqueeRightFade(): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val edge = 12.dp.toPx().coerceAtMost(size.width)
            if (edge > 0f) drawRect(
                Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = size.width - edge, endX = size.width),
                blendMode = BlendMode.DstIn,
            )
        }

internal fun Modifier.marqueeEdgeFade(): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val edge = 12.dp.toPx().coerceAtMost(size.width / 2f)
            if (edge > 0f) {
                drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), startX = 0f, endX = edge), blendMode = BlendMode.DstIn)
                drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = size.width - edge, endX = size.width), blendMode = BlendMode.DstIn)
            }
        }



internal data class DeviceSong(
    val id: Long,
    val title: String,
    val artists: List<String>,
    val durationMs: Long,
    val albumId: Long,
    val album: String,
    val dateAdded: Long = 0L,
    val genre: String = "",
    val albumArtist: String = "",
    val year: Int = 0,
    val albumTrack: Int = 0,
    val missingLabels: MissingMusicLabels = MissingMusicLabels(),
    val albumTitleMissing: Boolean = album.isBlank(),
    val composer: String = "",
    val isCompilation: Boolean = false,
    // Logical album ID remains stable under provider splits. The original
    // provider route IDs still resolve to this exact same album.
    val albumRouteAliases: Set<Long> = emptySet(),
    val albumArtworkTrackId: Long = id,
    val artworkStamp: String = "",
) {
    val indexedArtists: List<String> = indexedSongArtists(artists, title)
    val artist: String = when (artists.size) {
        0 -> missingLabels.artist
        1 -> artists[0]
        else -> artists.dropLast(1).joinToString(", ") + " & " + artists.last()
    }
}

/** The 50% system-bar contrast handoff must not invalidate the resident page. */
@Composable
private fun PlayerSystemBarUpdate(
    appearance: () -> StarsSystemBarAppearance,
    update: (StarsSystemBarAppearance) -> Unit,
) {
    val desired = appearance()
    DisposableEffect(desired) {
        update(desired)
        onDispose { }
    }
}
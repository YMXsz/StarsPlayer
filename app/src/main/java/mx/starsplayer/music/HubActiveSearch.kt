package mx.starsplayer.music

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ContextWrapper
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.layout.onSizeChanged


import io.github.neoruaa.glasmio.glass.trackBackdropPosition
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCombinedBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.layerBackdrop
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.animation.core.spring
import androidx.compose.foundation.LocalOverscrollFactory
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import io.github.neoruaa.glasmio.ui.GlasmioMixedText as Text
import mx.starsplayer.music.ui.theme.StarsTextButton as TextButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.draw.drawWithCache
import io.github.neoruaa.glasmio.glass.render.backdrops.conditionalLayerBackdrop
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.drawText
import io.github.neoruaa.glasmio.ui.measureMixedText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.glass.GlassSurface
import mx.starsplayer.music.ui.theme.StarsGlass
import io.github.neoruaa.glasmio.glass.NativeControlLensStyle
import io.github.neoruaa.glasmio.scaffold.GlasmioOverscrollHost
import io.github.neoruaa.glasmio.ui.GlasmioSegmentedControl
import mx.starsplayer.music.scrollbar.GlasmioVerticalScrollBar

@Composable
internal fun hubActiveSearchBackground(): Color =
    if (isSystemInDarkTheme()) Color(0xFF111114) else LightAppPageBackground

@android.annotation.SuppressLint("RestrictedApi")
@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun HubActiveSearch(
    query: String,
    onQuery: (String) -> Unit,
    inLibrary: Boolean,
    onScope: (Boolean) -> Unit,
    recent: List<HubSearchHit>,
    onRemember: (HubSearchHit) -> Unit,
    onClearRecent: () -> Unit,
    results: HubSearchResults,
    scanningLyrics: Boolean,
    keywordSuggestions: List<String>,
    awaitingKeywordSuggestions: Boolean,
    onOpenGroup: (String) -> Unit,
    hasPermission: Boolean,
    onPermission: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    open: Boolean = true,
    progress: State<Float>? = null,
    submitted: Boolean = false,
    onSubmitted: (Boolean) -> Unit = {},
    bottomControlsInset: androidx.compose.ui.unit.Dp = 0.dp,
    pageTopInset: androidx.compose.ui.unit.Dp? = null,
    tabletNavInset: androidx.compose.ui.unit.Dp? = null,
    list: LazyListState,
    recentList: LazyListState,
    filterState: androidx.compose.runtime.MutableState<HubSearchFilter> = rememberSaveable { mutableStateOf(HubSearchFilter.Best) },
    appliedScrollKey: androidx.compose.runtime.MutableState<String?> = rememberSaveable { mutableStateOf(null) },
    focusRequest: Int? = null,
    onFocusConsumed: (Int) -> Unit = {},
    landingFieldShiftPx: (() -> Float)? = null,
    landingBackdrop: io.github.neoruaa.glasmio.glass.render.Backdrop,
    landingMaterial: () -> Float,
    sidebarOpticalBackdrop: io.github.neoruaa.glasmio.glass.render.backdrops.LayerBackdrop? = null,
    row: @Composable (HubSearchHit.Song, () -> Unit, () -> Unit) -> Unit,
) {
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val requester = remember { FocusRequester() }
    val hostView = LocalView.current
    val windowInfo = LocalWindowInfo.current
    val insetsController = remember(hostView) {
        val activity = generateSequence(hostView.context) { context ->
            (context as? ContextWrapper)?.baseContext?.takeUnless { it === context }
        }.filterIsInstance<Activity>().firstOrNull()
        activity?.window?.let { WindowCompat.getInsetsController(it, hostView) }
    }
    var keyboardRequest by remember { mutableIntStateOf(0) }
    // Resume page interaction without treating it as a fresh request for the IME.
    var keyboardAllowed by remember { mutableStateOf(false) }
    fun requestKeyboard() {
        if (!open) return
        keyboardAllowed = true
        keyboardRequest++
    }
    val textColor = GlasmioTheme.colors.content
    val muted = GlasmioTheme.colors.secondaryContent
    val panel = hubActiveSearchBackground()
    val accent = GlasmioTheme.colors.accent
    var filter by filterState

    val insetDensity = LocalDensity.current
    val stableNavBars = stableNavigationBarInsets()
    val imeOpen = WindowInsets.isImeVisible || WindowInsets.ime.getBottom(insetDensity) > 0
    val landscape = isPhoneLandscapeLayout()
    val pageSides = phoneLandscapePageSides(18.dp)
    val wideContent = landscape || isTabletContentLayout()
    val searchSides = if (wideContent) remember(pageSides) {
        PhoneLandscapeSideInsets(0.dp, 0.dp, { (pageSides.start - 18.dp) to (pageSides.end - 18.dp) })
    } else PhoneLandscapeSideInsets(0.dp, 0.dp)
    val controlsPadding = phoneLandscapePageSides(17.dp).contentPadding(0.dp)
    val resultSafePadding = if (wideContent) pageSides.contentPadding(0.dp) else searchSides.contentPadding(0.dp)
    val fieldHeight = if (landscape) SearchLandscapeFieldHeight else 44.dp
    val closeGap = if (landscape) 8.dp else 9.dp
    val scopeHeight = if (landscape) 29.dp else 35.dp
    val listBottom = bottomControlsInset
    var fieldFocused by remember { mutableStateOf(false) }
    var imeWasVisible by remember { mutableStateOf(false) }
    val showingFullResults = submitted && query.isNotBlank()
    val scrollKey = searchResultScrollKey(query, inLibrary, showingFullResults, filter)
    LaunchedEffect(scrollKey) {
        // Only new query/scope/results mode/filter resets the result list.
        if (appliedScrollKey.value != scrollKey) {
            list.scrollToItem(0)
            appliedScrollKey.value = scrollKey
        }
    }
    fun dismissKeyboard() {
        keyboardAllowed = false
        focus.clearFocus(force = true)
        keyboard?.hide()
    }
    // A hardware Back or the IME's own hide button may be consumed by the
    // keyboard before the app's BackHandler. Observe its actual visibility.
    LaunchedEffect(open, imeOpen, fieldFocused) {
        if (!open) {
            imeWasVisible = false
            return@LaunchedEffect
        }
        if (imeOpen && fieldFocused) imeWasVisible = true
        else if (!imeOpen && imeWasVisible) {
            imeWasVisible = false
            dismissKeyboard()
        }
    }
    // The owner consumes this explicit opening request once. A retained or
    // remounted search page cannot create a new request on its own.
    LaunchedEffect(open, focusRequest) {
        val token = focusRequest ?: return@LaunchedEffect
        if (!open) return@LaunchedEffect
        requestKeyboard()
        onFocusConsumed(token)
    }
    val onListDrag = {
        if (open && (imeOpen || fieldFocused || keyboardAllowed)) dismissKeyboard()
    }

    fun submit(term: String) {
        if (term.isBlank()) return
        filter = HubSearchFilter.Best
        onSubmitted(true)
        dismissKeyboard()
    }
    val close: () -> Unit = { dismissKeyboard(); onClose() }
    BackHandler(enabled = open) {
        // Some IMEs start hiding before Back reaches the activity. Focus still tells
        // us the first Back belongs to editing, even if the insets have dropped to zero.
        if (imeOpen || fieldFocused) dismissKeyboard() else close()
    }
    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) {
            it.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let(onQuery)
        }
    }
    fun morph() = (progress?.value ?: 1f).coerceIn(0f, 1f)
    LaunchedEffect(open, progress, keyboardRequest, keyboardAllowed) {
        if (!open) {
            if (fieldFocused || keyboardAllowed) dismissKeyboard() else keyboardAllowed = false
            return@LaunchedEffect
        }
        if (!keyboardAllowed) return@LaunchedEffect
        snapshotFlow { morph() }.first { it >= .82f }
        // A resumed/just-unlocked activity may have a text input session but no
        // window focus yet. Wait until it can actually receive the keyboard.
        snapshotFlow { windowInfo.isWindowFocused }.first { it }
        withFrameNanos { }
        requester.requestFocus()
        withFrameNanos { }
        keyboard?.show()
        repeat(2) {
            delay(130)
            if (!fieldFocused || !windowInfo.isWindowFocused ||
                ViewCompat.getRootWindowInsets(hostView)?.isVisible(WindowInsetsCompat.Type.ime()) == true
            ) return@LaunchedEffect
            insetsController?.show(WindowInsetsCompat.Type.ime())
        }
    }

    val density = LocalDensity.current
    val actualStatusTop = starsNavigationStatusInset()
    val baseStatusTop = pageTopInset ?: actualStatusTop
    val dockedTablet = pageTopInset != null && isTabletLandscapeLayout() && phoneLandscapeFullViewportWidth() >= 840.dp
    val sidebarProgress = LocalTabletRootTitleVisibility.current
    // Active search shares the docked toolbar lane; landing follows its title.
    val statusTop = if (dockedTablet) activeSearchToolbarTop(baseStatusTop, actualStatusTop, sidebarProgress()) - SearchLandingPinnedInset
        else baseStatusTop
    var headerHeight by remember { mutableIntStateOf(0) }
    val firstHeaderContentHeight = when {
        landscape -> 83.dp
        wideContent -> fieldHeight + 12.dp + if (showingFullResults) 48.dp else 0.dp
        else -> 100.dp
    }
    val headerInset = if (headerHeight > 0) with(density) { headerHeight.toDp() } else statusTop + firstHeaderContentHeight
    val resultsBackdrop = rememberLayerBackdrop()
    // The controls sit visually above the frosted plane. Capture only that
    // small header, then composite it over the raw results before refraction.
    val frostedHeaderBackdrop = rememberLayerBackdrop()
    val frostedResultsBackdrop = rememberCombinedBackdrop(resultsBackdrop, frostedHeaderBackdrop)
    // Sample the results only where the search controls can actually see them.
    val handoffBackdrop = io.github.neoruaa.glasmio.glass.render.backdrops.rememberCombinedBackdrop(landingBackdrop, resultsBackdrop)
    val rebound = remember(list, query, filter) { SearchReboundTracker() }
    val resultPull = remember(list) { mutableFloatStateOf(0f) }
    var renderedOverlap by remember(list, showingFullResults, query, filter) { mutableStateOf(false) }
    val headerBottomPx = with(density) { headerInset.roundToPx() }
    val hasConfirmedRows = remember(results, filter) { results.filtered(filter).isNotEmpty() }
    LaunchedEffect(list, rebound, showingFullResults, hasConfirmedRows, headerBottomPx, query, filter) {
        if (!showingFullResults || !hasConfirmedRows) return@LaunchedEffect
        var edgeTailUntil = 0L
        val edgeThresholdPx = with(density) { 5.dp.toPx() }
        snapshotFlow { resultPull.floatValue to list.isScrollInProgress }.collectLatest { (pullPx, _) ->
            // Short results start directly below the filter row, so upward-only
            // edge motion crosses that row even when native stretch reports no scroll offset.
            val pullsShortResultsBehindHeader = pullPx < -edgeThresholdPx &&
                list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset <= 1
            var still = 0
            var firstFrame = 0L
            var time = 0L
            do {
                withFrameNanos { frame ->
                    time = frame
                    if (firstFrame == 0L) firstFrame = frame
                    if (pullsShortResultsBehindHeader) edgeTailUntil = frame + 160_000_000L
                    val edgeTail = frame < edgeTailUntil
                    renderedOverlap = edgeTail || rebound.hasRenderedRowBehind(list, headerBottomPx)
                    still = nextSearchReboundStillFrames(still, edgeTail || rebound.isMoving(list))
                }
            } while (still < SearchReboundStillFrames && (pullsShortResultsBehindHeader || time - firstFrame < 800_000_000L))
        }
    }
    val resultMaskWanted by remember(list, showingFullResults, hasConfirmedRows, headerBottomPx, query, filter) {
        derivedStateOf {
            confirmedSearchMaskVisible(showingFullResults, hasConfirmedRows, renderedOverlap ||
                list.canScrollBackward && list.hasContentBehindTopMask(headerBottomPx, "empty-results"),
                list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
        }
    }
    val resultMaskPresence = rememberTopMaskPresence(resultMaskWanted)
    val resultHeaderVisible by remember(resultMaskPresence) { derivedStateOf { resultMaskPresence.value > .002f } }
    val flatHeader = showingFullResults && !GlasmioTheme.appearance.usesBackdrop
    val glassBackdrop = if (showingFullResults) {
        if (resultHeaderVisible) frostedResultsBackdrop else resultsBackdrop
    } else handoffBackdrop

    fun fieldGlassAlpha(): Float {
        val start = hubSearchGlassReveal(landingMaterial())
        return start + (1f - start) * hubSearchGlassReveal(morph())
    }

    Box(
        modifier.pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
            .then(if (tabletNavInset != null) Modifier.padding(bottom = tabletNavInset) else Modifier.windowInsetsPadding(stableNavBars)),
    ) {
        // The docked sidebar reflects the actual scrolling underlay, not the
        // search controls that themselves sample it. Keep this live source separate
        // from the full chrome capture to avoid repeatedly traversing nested lenses.
        val sidebarCapture = sidebarOpticalBackdrop != null && dockedTablet && LocalTabletShowsRootTitle.current
        val sidebarCaptureModifier = if (sidebarOpticalBackdrop != null && sidebarCapture)
            Modifier.conditionalLayerBackdrop(sidebarOpticalBackdrop, captureEnabled = GlasmioTheme.appearance.usesBackdrop, reuseContent = true)
                .trackBackdropPosition(sidebarOpticalBackdrop) else Modifier
        Box(Modifier.matchParentSize().then(sidebarCaptureModifier).graphicsLayer {
                val reveal = ((morph() - .30f) / .70f).coerceIn(0f, 1f)
                alpha = reveal
                translationY = 8.dp.toPx() * (1f - reveal)
            }.conditionalLayerBackdrop(resultsBackdrop,
                captureEnabled = GlasmioTheme.appearance.usesBackdrop,
                reuseContent = !dockedTablet,
                maxCaptureHeight = maxOf(headerInset + 48.dp, statusTop + 115.dp))
            .trackBackdropPosition(resultsBackdrop).drawBehind { drawRect(panel) }) {
        when {
            !hasPermission -> Column(Modifier.padding(top = headerInset).padding(searchSides.contentPadding(18.dp)).padding(vertical = 18.dp)) {
                Text(stringResource(R.string.audio_permission_required), color = muted)
                StarsAudioAccessButton(onPermission)
            }
            query.isBlank() && recent.isEmpty() -> {
                SearchEmptyState(
                    stringResource(R.string.hub_no_search_history),
                    stringResource(R.string.hub_search_history_hint),
                    Modifier.fillMaxSize().padding(top = headerInset).padding(resultSafePadding),
                    compact = landscape,
                    bottom = with(insetDensity) {
                        // Only the empty-history message follows the visible keyboard boundary.
                        // Normal result rows and their scroll range stay in window coordinates.
                        val keyboardOverlap = (WindowInsets.ime.getBottom(this) -
                            stableNavBars.getBottom(this)).coerceAtLeast(0).toDp()
                        maxOf(bottomControlsInset, keyboardOverlap)
                    },
                )
            }
            query.isBlank() -> SearchScrollableList(recentList, top = headerInset, bottom = listBottom,
                safeSides = searchSides, onDrag = onListDrag) {
                item("recent-title") {
                    Column(animateTrackItem().fillMaxWidth().padding(start = 18.dp, top = 8.dp)) {
                        Row(Modifier.fillMaxWidth().padding(end = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.hub_recent_searches), Modifier.weight(1f), color = textColor,
                                fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                            StarsLabelButton(onClick = onClearRecent) {
                                Text(stringResource(R.string.queue_clear), color = Color(0xFFFF3B30))
                            }
                        }
                        Box(Modifier.fillMaxWidth().height(1.dp).background(GlasmioTheme.colors.separator))
                    }
                }
                items(recent, key = HubSearchHit::key) { hit ->
                    when (hit) {
                        is HubSearchHit.Group -> HubSearchGroupRow(hit, animateTrackItem()) { destination ->
                            onRemember(hit); dismissKeyboard(); onOpenGroup(destination)
                        }
                        is HubSearchHit.Song -> Box(animateTrackItem()) {
                            row(hit.copy(excerpt = null), { onRemember(hit); dismissKeyboard() }, ::dismissKeyboard)
                        }
                    }
                }
            }

            else -> {
                val hits = remember(results, showingFullResults, filter) {
                    if (showingFullResults) results.filtered(filter) else results.previewHits
                }
                SearchScrollableList(list, top = headerInset, bottom = listBottom, safeSides = searchSides,
                    rebound = rebound.takeIf { showingFullResults }, measuredPull = resultPull, onDrag = onListDrag) {
                if (hits.isEmpty() && (showingFullResults ||
                        (!scanningLyrics && !awaitingKeywordSuggestions && keywordSuggestions.isEmpty()))
                ) item("empty-results") {
                    SearchEmptyState(stringResource(R.string.hub_no_matches_query, query.trim()),
                        stringResource(R.string.hub_no_matches_hint),
                        animateTrackItem().fillParentMaxSize(), bottom = 0.dp)
                }
                if (!showingFullResults) items(keywordSuggestions, key = { "suggestion:$it" }) { suggestion ->
                    Column(animateTrackItem().fillMaxWidth().clickable {
                        onQuery(suggestion)
                        submit(suggestion)
                    }) {
                        Row(Modifier.fillMaxWidth().heightIn(min = if (landscape) 38.dp else 47.dp).padding(horizontal = 18.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            SearchGlyph(SearchIcon.Magnifier, textColor, 16.dp)
                            Text(suggestion, Modifier.padding(start = 9.dp), color = textColor,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Box(Modifier.fillMaxWidth().padding(start = 40.dp).height(1.dp).background(GlasmioTheme.colors.separator))
                    }
                }
                items(hits, key = HubSearchHit::key) { hit ->
                    val trackedRow = if (showingFullResults) rebound.itemModifier(hit.key) else Modifier
                    when (hit) {
                        is HubSearchHit.Group -> HubSearchGroupRow(hit, animateTrackItem().then(trackedRow)) { destination ->
                            onRemember(hit)
                            dismissKeyboard()
                            onOpenGroup(destination)
                        }
                        is HubSearchHit.Song -> Box(animateTrackItem().then(trackedRow)) {
                            row(if (showingFullResults) hit.copy(excerpt = null) else hit, {
                                onRemember(hit)
                                dismissKeyboard()
                            }, ::dismissKeyboard)
                        }
                    }
                }
                if (!showingFullResults && (results.hits.size > 5 || (!inLibrary && results.hits.isNotEmpty()))) item("all-results") {
                    StarsLabelButton(onClick = { submit(query) }, modifier = animateTrackItem().padding(horizontal = 9.dp)) {
                        Text(stringResource(R.string.hub_show_all_results))
                    }
                }
                if (scanningLyrics && !showingFullResults) item("lyric-progress") {
                    Text(stringResource(R.string.hub_searching_lyrics), animateTrackItem().padding(18.dp), color = muted)
                }
                }
            }
        }
        }

        if (resultHeaderVisible) {
            // Keep the header separate from the search controls' own glass.
            FrostedTopMask(resultsBackdrop, headerInset, panel, blendBelowStatusBar = statusTop,
                modifier = Modifier.conditionalLayerBackdrop(frostedHeaderBackdrop,
                    captureEnabled = GlasmioTheme.appearance.usesBackdrop, reuseContent = true)
                    .trackBackdropPosition(frostedHeaderBackdrop)
                    .graphicsLayer { alpha = resultMaskPresence.value }, touchOpacity = { resultMaskPresence.value })
        }

        Column(Modifier.fillMaxWidth().onSizeChanged { headerHeight = it.height }
            .padding(top = statusTop + 12.dp)) {
        Row(Modifier.fillMaxWidth().padding(controlsPadding).height(fieldHeight)
            .graphicsLayer {
                translationY = ((landingFieldShiftPx?.invoke() ?: 44.dp.toPx()) +
                    (baseStatusTop - statusTop).toPx()) * (1f - morph())
            },
            horizontalArrangement = Arrangement.spacedBy(if (wideContent) 19.dp else 0.dp)) {
        SharedActiveSearchField(
            modifier = Modifier.weight(.69f).fillMaxHeight(), query = query, onQuery = onQuery,
            hint = stringResource(if (inLibrary) R.string.hub_search_your_library else R.string.hub_search_all_hint),
            backdrop = glassBackdrop, panel = panel, fieldHeight = fieldHeight, closeGap = closeGap,
            progress = progress, fieldGlassAlpha = ::fieldGlassAlpha, flatHeader = flatHeader, open = open,
            requester = requester, keyboardAllowed = keyboardAllowed, imeOpen = imeOpen, focusKey = focusRequest,
            focusChanged = { focused ->
                if (fieldFocused && !focused) keyboardAllowed = false
                fieldFocused = focused
                if (focused && submitted) onSubmitted(false)
            },
            onKeyboard = ::requestKeyboard, onSubmit = { submit(query) }, close = close,
            onVoice = {
                try {
                    speech.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM))
                } catch (_: ActivityNotFoundException) { requestKeyboard() }
            },
        )
        if (wideContent) SearchScopeRail(inLibrary, onScope, if (showingFullResults) glassBackdrop else resultsBackdrop, fieldHeight,
            enabled = open, modifier = Modifier.weight(.31f),
            handoffGround = panel, opticalProgress = { hubSearchGlassReveal(morph()) })
        }
        Column(Modifier.fillMaxWidth().graphicsLayer {
            val reveal = ((morph() - .30f) / .70f).coerceIn(0f, 1f)
            alpha = reveal
            translationY = 8.dp.toPx() * (1f - reveal)
        }) {
        if (showingFullResults) {
            Row(Modifier.fillMaxWidth().padding(controlsPadding).padding(vertical = if (landscape) 4.dp else 8.dp).selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically) {
                HubSearchFilter.entries.forEach { category ->
                    val selected = filter == category
                    Box(Modifier.clip(CircleShape).background(if (selected) accent else Color.Transparent)
                        .selectable(selected = selected, role = Role.Tab, onClick = { filter = category })
                        .heightIn(min = if (landscape) 28.dp else 32.dp).padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center) {
                        // The default font line box is centered, but the visible ink sits
                        // about 2dp below its center (especially CJK). Shift the label only;
                        // keep the selectable capsule, dimensions, and row spacing unchanged.
                        val inkOffset = with(LocalDensity.current) { 13.sp.toDp() * (-2f / 13f) }
                        Text(stringResource(category.label), Modifier.offset(y = inkOffset),
                            color = if (selected) Color.White else textColor,
                            fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
            }
        } else if (!wideContent) {
            SearchScopeRail(inLibrary, onScope, resultsBackdrop, scopeHeight, enabled = open,
                modifier = Modifier.fillMaxWidth().padding(controlsPadding).padding(top = 9.dp),
                handoffGround = panel, opticalProgress = { hubSearchGlassReveal(morph()) })
        }
        }
        }
    }
}

/** Resting field used by the Search tab and every Library collection. */
@Composable
internal fun SharedIdleSearchField(
    hint: String, onActivate: () -> Unit, modifier: Modifier = Modifier,
    backdrop: io.github.neoruaa.glasmio.glass.render.Backdrop? = null,
    glassProgress: () -> Float = { 0f }, sampleGlass: Boolean = false,
    onVoice: (() -> Unit)? = null,
    placeholderAlpha: () -> Float = { 1f },
    placeholderHeight: Dp? = null,
) {
    val color = GlasmioTheme.colors.content
    val landscape = isPhoneLandscapeLayout()
    Box(modifier.clipToBounds(), contentAlignment = Alignment.Center) {
        Box(Modifier.matchParentSize().graphicsLayer {
            alpha = 1f - glassProgress()
        }.clip(CircleShape).background(idleHubSearchFill(color, GlasmioTheme.colors.elevatedBackground, GlasmioTheme.colors.isDark)))
        if (sampleGlass && backdrop != null) {
            GlassSurface(backdrop = backdrop, modifier = Modifier.matchParentSize().graphicsLayer {
                alpha = glassProgress()
            }, style = StarsGlass.controlStyle, shape = CircleShape) {}
        }
        val contentSize = if (placeholderHeight == null) Modifier.fillMaxSize()
            else Modifier.fillMaxWidth().wrapContentHeight(Alignment.CenterVertically, unbounded = true).height(placeholderHeight)
        Row(contentSize.graphicsLayer { alpha = placeholderAlpha().coerceIn(0f, 1f) }.clip(CircleShape)
            .clickable(indication = null, interactionSource = null, onClick = onActivate)
            .padding(horizontal = 13.dp), verticalAlignment = Alignment.CenterVertically) {
            SearchGlyph(SearchIcon.Magnifier, color, 18.dp)
            Spacer(Modifier.width(8.dp))
            Text(hint, Modifier.weight(1f), color = GlasmioTheme.colors.secondaryContent,
                maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = if (landscape) 14.sp else 15.sp)
            Spacer(Modifier.width(8.dp))
            if (onVoice == null) SearchGlyph(SearchIcon.Mic, color, 19.dp)
            else Box(Modifier.clickable(indication = null, interactionSource = null, onClick = onVoice)) {
                SearchGlyph(SearchIcon.Mic, color, 19.dp, stringResource(R.string.hub_voice_search))
            }
        }
    }
}

/** One active search field for the Search tab and scoped collection searches. */
@Composable
internal fun SharedActiveSearchField(
    modifier: Modifier,
    query: String, onQuery: (String) -> Unit, hint: String,
    backdrop: io.github.neoruaa.glasmio.glass.render.Backdrop,
    panel: Color, fieldHeight: Dp, closeGap: Dp,
    progress: State<Float>?, fieldGlassAlpha: () -> Float,
    flatHeader: Boolean = false, open: Boolean = true,
    requester: FocusRequester, keyboardAllowed: Boolean, imeOpen: Boolean, focusKey: Any?,
    focusChanged: (Boolean) -> Unit, onKeyboard: () -> Unit, onSubmit: () -> Unit,
    onVoice: () -> Unit, close: () -> Unit,
) {
    val textColor = GlasmioTheme.colors.content
    val muted = GlasmioTheme.colors.secondaryContent
    val accent = GlasmioTheme.colors.accent
    val landscape = isPhoneLandscapeLayout()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val idleColor = idleHubSearchFill(textColor, GlasmioTheme.colors.elevatedBackground, GlasmioTheme.colors.isDark)
    fun morph() = (progress?.value ?: 1f).coerceIn(0f, 1f)
    val glassBackdrop = backdrop
    BoxWithConstraints(modifier) {
            val fieldWidth = (maxWidth - fieldHeight - closeGap).coerceAtLeast(1.dp)
            val horizontalStretch = (maxWidth - 2.dp) / fieldWidth
            fun Modifier.fieldMotion(): Modifier = graphicsLayer {
                val remaining = 1f - morph()
                transformOrigin = TransformOrigin(if (rtl) 1f else 0f, .5f)
                scaleX = 1f + (horizontalStretch - 1f) * remaining
                translationX = (if (rtl) -1 else 1) * 1.dp.toPx() * remaining
            }
            // Draw the glass at its final size, then move/scale that layer. The native
            // renderer never has to allocate a different-sized surface each frame.
            Box(Modifier.width(fieldWidth).fillMaxHeight().fieldMotion()
                .graphicsLayer { alpha = 1f - fieldGlassAlpha() }
                .clip(CircleShape).background(idleColor))
            val fieldGlass = Modifier.width(fieldWidth).fillMaxHeight().fieldMotion()
                .graphicsLayer { alpha = fieldGlassAlpha() }
            if (flatHeader) Box(fieldGlass.staticSearchGlass(panel, textColor, GlasmioTheme.colors.isDark))
            else GlassSurface(
                backdrop = glassBackdrop, modifier = fieldGlass,
                style = StarsGlass.controlStyle, shape = CircleShape,
            ) {}
            if (query.isEmpty()) {
                AnimatedSearchHint(
                    text = hint,
                    tint = muted,
                    expandedWidth = (fieldWidth - 82.dp).coerceAtLeast(1.dp),
                    restingWidth = (maxWidth - 54.dp).coerceAtLeast(1.dp),
                    progress = progress,
                    height = fieldHeight,
                    fontSize = if (landscape) 14.sp else 15.sp,
                    modifier = Modifier.align(Alignment.CenterStart).offset(x = 39.dp)
                        .graphicsLayer { translationX = (if (rtl) -1 else 1) * 1.dp.toPx() * (1f - morph()) },
                )
            }
            BasicTextField(
                value = query, onValueChange = onQuery, singleLine = true,
                modifier = Modifier.width(fieldWidth).fillMaxHeight()
                    .graphicsLayer { translationX = (if (rtl) -1 else 1) * 1.dp.toPx() * (1f - morph()) }
                    .focusRequester(requester)
                    .focusProperties { canFocus = open && keyboardAllowed }
                    .onFocusChanged { focusChanged(it.isFocused) }
                    .testTag("active-search-input"),
                textStyle = GlasmioTheme.typography.bodyLarge.copy(color = textColor, fontSize = if (landscape) 14.sp else 16.sp),
                cursorBrush = SolidColor(accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    onSubmit()
                }),
                decorationBox = { field ->
                    Row(Modifier.fillMaxSize().padding(start = 13.dp, end = 7.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(width = 26.dp, height = fieldHeight)
                            .clickable(enabled = open && !imeOpen, indication = null, interactionSource = null,
                                onClick = onKeyboard), contentAlignment = Alignment.CenterStart) {
                            SearchGlyph(SearchIcon.Magnifier, textColor, 18.dp)
                        }
                        Box(
                            Modifier.weight(1f).fillMaxHeight().pointerInput(open, imeOpen, focusKey) {
                                if (!open || imeOpen) return@pointerInput
                                awaitEachGesture {
                                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                    if (waitForUpOrCancellation(pass = PointerEventPass.Initial) != null) {
                                        // A system Back can hide the IME without clearing text focus.
                                        // Request it explicitly; leave the tap available for cursor placement.
                                        onKeyboard()
                                    }
                                }
                            },
                            contentAlignment = Alignment.CenterStart,
                        ) { field() }
                        if (query.isNotEmpty()) Box(Modifier.size(36.dp).clip(CircleShape).clickable {
                            onQuery("")
                        }, contentAlignment = Alignment.Center) {
                            SearchGlyph(SearchIcon.Clear, textColor, 17.dp, stringResource(R.string.hub_clear_search))
                        } else Box(Modifier.size(36.dp)
                            .graphicsLayer {
                                // Keep the landing microphone visible throughout the handoff.
                                val remaining = 1f - morph()
                                translationX = (if (rtl) -1 else 1) * (fieldHeight + closeGap).toPx() * remaining
                            }
                            .clip(CircleShape).clickable {
                            onVoice()
                        }, contentAlignment = Alignment.Center) {
                            SearchGlyph(SearchIcon.Mic, textColor, 19.dp, stringResource(R.string.hub_voice_search))
                        }
                    }
                },
            )
            val closeGlass = Modifier.align(Alignment.CenterEnd).size(fieldHeight).graphicsLayer {
                    val reveal = ((morph() - .32f) / .68f).coerceIn(0f, 1f)
                    alpha = reveal
                    scaleX = StarsToolbarMotion.buttonScale(open, reveal)
                    scaleY = scaleX
                    translationX = (if (rtl) -1 else 1) * 10.dp.toPx() * (1f - reveal)
                }.testTag("active-search-close")
            val closeBlurEffects = rememberToolbarGlyphBlurEffects()
            val closeGlyph: @Composable () -> Unit = {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Box(Modifier.toolbarGlyphBlur(closeBlurEffects) { StarsToolbarMotion.visibilityBlur(((morph() - .32f) / .68f).coerceIn(0f, 1f)) }) { SearchGlyph(SearchIcon.Close, textColor, 23.dp, stringResource(R.string.hub_close_search)) }
                }
            }
            if (flatHeader) Box(closeGlass.staticSearchGlass(panel, textColor, GlasmioTheme.colors.isDark)
                .clickable(enabled = open, indication = null, interactionSource = null, onClick = close)) { closeGlyph() }
            else GlassSurface(onClick = close, enabled = open, backdrop = glassBackdrop,
                modifier = closeGlass, style = StarsGlass.controlStyle, shape = CircleShape) { closeGlyph() }
        }
}

@Composable
internal fun LandscapeSongFilter(query: String, onQuery: (String) -> Unit, modifier: Modifier = Modifier) {
    val ink = GlasmioTheme.colors.content
    val hint = stringResource(R.string.library_search_songs)
    val keyboard = LocalSoftwareKeyboardController.current
    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let(onQuery)
    }
    BasicTextField(query, onQuery, modifier.fillMaxWidth().height(SearchLandscapeFieldHeight)
        .clip(CircleShape).background(idleHubSearchFill(ink, GlasmioTheme.colors.elevatedBackground, GlasmioTheme.colors.isDark)).semantics { contentDescription = hint },
        singleLine = true, textStyle = GlasmioTheme.typography.bodyLarge.copy(color = ink, fontSize = 14.sp),
        cursorBrush = SolidColor(ink), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
        decorationBox = { field ->
            Row(Modifier.fillMaxSize().padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                SearchGlyph(SearchIcon.Magnifier, ink, 17.dp)
                Box(Modifier.weight(1f).padding(horizontal = 9.dp)) {
                    if (query.isEmpty()) Text(hint, color = GlasmioTheme.colors.secondaryContent, fontSize = 14.sp)
                    field()
                }
                val label = stringResource(if (query.isEmpty()) R.string.hub_voice_search else R.string.hub_clear_search)
                Box(Modifier.width(32.dp).fillMaxHeight().clip(CircleShape).clickable {
                    if (query.isNotEmpty()) onQuery("")
                    else try {
                        speech.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM))
                    } catch (_: ActivityNotFoundException) {
                        keyboard?.show()
                    }
                }, contentAlignment = Alignment.Center) {
                    SearchGlyph(if (query.isEmpty()) SearchIcon.Mic else SearchIcon.Clear, ink, 18.dp, label)
                }
            }
        })
}

@Composable
internal fun SearchScopeRail(
    inLibrary: Boolean,
    onScope: (Boolean) -> Unit,
    backdrop: io.github.neoruaa.glasmio.glass.render.Backdrop,
    height: Dp,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    handoffGround: Color = Color.Unspecified,
    opticalProgress: (() -> Float)? = null,
) {
    // The indicator samples the live page and its sibling rail, never itself.
    val railBackdrop = rememberLayerBackdrop()
    val indicatorBackdrop = rememberCombinedBackdrop(backdrop, railBackdrop)
    Box(modifier.height(height)) {
        Box(Modifier.matchParentSize().then(
            if (GlasmioTheme.appearance.usesRefraction)
                Modifier.layerBackdrop(railBackdrop, reuseContent = true)
            else Modifier,
        )) {
            if (opticalProgress != null) Box(Modifier.matchParentSize().graphicsLayer {
                alpha = 1f - opticalProgress()
            }.staticSearchGlass(handoffGround, GlasmioTheme.colors.content, GlasmioTheme.colors.isDark))
            val optics = if (opticalProgress == null) Modifier else Modifier.graphicsLayer { alpha = opticalProgress() }
            GlassSurface(backdrop = backdrop, modifier = Modifier.matchParentSize().then(optics),
                style = StarsGlass.controlStyle, shape = CircleShape) {}
        }
        StarsSearchScopeTabs(inLibrary, onScope, height, enabled,
            R.string.app_name, R.string.tab_library, indicatorBackdrop)
    }
}

@Composable
private fun SearchScrollableList(
    listState: LazyListState,
    bottom: Dp,
    top: Dp = 0.dp,
    rebound: SearchReboundTracker? = null,
    measuredPull: MutableFloatState? = null,
    safeSides: PhoneLandscapeSideInsets = PhoneLandscapeSideInsets(0.dp, 0.dp),
    onDrag: () -> Unit,
    content: LazyListScope.() -> Unit,
) {
    val onCurrentDrag by rememberUpdatedState(onDrag)
    LaunchedEffect(listState) {
        // Listen to actual finger drags, not the scroll-to-top when a query changes.
        listState.interactionSource.interactions.collect { interaction ->
            if (interaction is DragInteraction.Start) onCurrentDrag()
        }
    }
    // The containing search surface has already applied status/navigation/IME insets;
    // measure the track here so it never crosses the header or keyboard.
    val pull = measuredPull ?: remember(listState) { mutableFloatStateOf(0f) }
    val body = Modifier.fillMaxSize().observeRootEdgePull(listState, pull)
    Box(if (rebound == null) body else rebound.bodyModifier(body)) {
        StarsScrollableBody(Modifier.fillMaxSize(), singlePassStatusFade = isTabletLandscapeLayout()) {
            val nativeFactory = LocalOverscrollFactory.current
            val trackedFactory = remember(nativeFactory, rebound) { nativeFactory?.let { rebound?.track(it) ?: it } }
            CompositionLocalProvider(LocalOverscrollFactory provides trackedFactory) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    state = listState,
                    contentPadding = remember(safeSides, top, bottom) {
                        object : PaddingValues {
                            override fun calculateLeftPadding(layoutDirection: LayoutDirection) =
                                if (layoutDirection == LayoutDirection.Ltr) safeSides.start else safeSides.end
                            override fun calculateRightPadding(layoutDirection: LayoutDirection) =
                                if (layoutDirection == LayoutDirection.Ltr) safeSides.end else safeSides.start
                            override fun calculateTopPadding() = top
                            override fun calculateBottomPadding() = bottom
                        }
                    },
                    content = content,
                )
            }
        }
        GlasmioVerticalScrollBar(
            state = listState,
            modifier = Modifier.align(Alignment.CenterEnd).padding(remember(safeSides) {
                PhoneLandscapeSideInsets(0.dp, 0.dp, { 0.dp to safeSides.end }).contentPadding(0.dp)
            }),
            trackPadding = PaddingValues(top = top, bottom = bottom),
            contentEdgePullPx = pull.floatValue,
        )
    }
}

@Composable
private fun AnimatedSearchHint(
    text: String,
    tint: Color,
    expandedWidth: Dp,
    restingWidth: Dp,
    progress: State<Float>?,
    height: Dp,
    fontSize: androidx.compose.ui.unit.TextUnit,
    modifier: Modifier = Modifier,
) {
    val style = LocalTextStyle.current.copy(fontSize = fontSize)
    val measurer = rememberTextMeasurer()
    Box(Modifier.then(modifier).width(restingWidth).height(height)
        .semantics { this.contentDescription = text }
        .drawWithCache {
            val narrowPx = expandedWidth.roundToPx().coerceAtLeast(1)
            val widePx = restingWidth.roundToPx().coerceAtLeast(narrowPx)
            val narrow = measurer.measureMixedText(text, style, overflow = TextOverflow.Ellipsis,
                softWrap = false, maxLines = 1, constraints = Constraints(maxWidth = narrowPx))
            val wide = measurer.measureMixedText(text, style, overflow = TextOverflow.Ellipsis,
                softWrap = false, maxLines = 1, constraints = Constraints(maxWidth = widePx))
            val rtl = layoutDirection == LayoutDirection.Rtl
            val sharedEnd = narrow.getLineEnd(0, visibleEnd = true)
            val sharedBoundary = if (sharedEnd in 1 until narrow.layoutInput.text.length) {
                val edge = wide.getHorizontalPosition(sharedEnd, usePrimaryDirection = true)
                if (rtl) wide.size.width - edge else edge
            } else narrowPx - 30.dp.toPx()
            val constantPrefix = sharedBoundary.coerceIn(0f, narrowPx.toFloat())
            onDrawBehind {
                fun paint(paragraph: androidx.compose.ui.text.TextLayoutResult, start: Float, end: Float, opacity: Float) {
                    if (end <= start || opacity <= 0f) return
                    val x = if (rtl) size.width - paragraph.size.width else 0f
                    clipRect(left = if (rtl) size.width - end else start,
                        right = if (rtl) size.width - start else end) {
                        drawText(paragraph, color = tint, topLeft = Offset(x, (size.height - paragraph.size.height) / 2f),
                            alpha = opacity)
                    }
                }
                val motion = (progress?.value ?: 1f).coerceIn(0f, 1f)
                when {
                    !narrow.isLineEllipsized(0) -> paint(narrow, 0f, narrowPx.toFloat(), 1f)
                    motion <= 0f -> paint(wide, 0f, widePx.toFloat(), 1f)
                    motion >= 1f -> paint(narrow, 0f, narrowPx.toFloat(), 1f)
                    else -> {
                        // Keep the shared prefix still; only the text at the moving edge
                        // changes. Both endpoints are shaped once, not on each frame.
                        val tailFade = ((motion - .20f) / .56f).coerceIn(0f, 1f)
                        val ellipsisFade = ((motion - .42f) / .43f).coerceIn(0f, 1f)
                        paint(wide, 0f, constantPrefix, 1f)
                        // Don't clip the old letters behind a sliding edge. Fade the whole
                        // disappearing suffix before the microphone reaches its final slot.
                        paint(wide, constantPrefix, widePx.toFloat(), 1f - tailFade)
                        paint(narrow, constantPrefix, narrowPx.toFloat(), ellipsisFade)
                    }
                }
            }
        })
}

@Composable
private fun SearchEmptyState(title: String, hint: String, modifier: Modifier, bottom: Dp, compact: Boolean = false) {
    val muted = GlasmioTheme.colors.secondaryContent
    Box(modifier.padding(bottom = bottom), contentAlignment = Alignment.Center) {
        Column(Modifier.padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(if (compact) 36.dp else 44.dp), contentAlignment = Alignment.Center) {
                androidx.compose.material3.Icon(androidx.compose.ui.res.painterResource(R.drawable.tab_search),
                    contentDescription = null, modifier = Modifier.requiredSize(if (compact) 44.dp else 54.dp), tint = muted)
            }
            Spacer(Modifier.height(if (compact) 8.dp else 18.dp))
            Text(title, textAlign = TextAlign.Center, color = GlasmioTheme.colors.content,
                fontSize = if (compact) 17.sp else 20.sp, lineHeight = if (compact) 21.sp else 25.sp,
                fontWeight = FontWeight.Bold)
            Text(hint, Modifier.padding(top = 4.dp).widthIn(max = 260.dp),
                color = muted, fontSize = if (compact) 13.sp else 14.sp, lineHeight = if (compact) 16.sp else 19.sp,
                textAlign = TextAlign.Center)
        }
    }
}

internal enum class SearchIcon { Magnifier, Close, Clear, Mic }

@Composable
internal fun SearchGlyph(icon: SearchIcon, tint: Color, displaySize: Dp, description: String? = null) {
    val contrast = if (tint.luminance() > .4f) Color.Black else Color.White
    val semantics = if (description == null) Modifier else Modifier.semantics { contentDescription = description }
    Canvas(Modifier.size(displaySize).then(semantics)) {
        val w = size.width
        fun pt(x: Float, y: Float) = Offset(w * x, w * y)
        fun line(a: Offset, b: Offset, width: Float = .085f, color: Color = tint) =
            drawLine(color, a, b, strokeWidth = w * width, cap = StrokeCap.Round)
        fun cross(inset: Float, weight: Float, color: Color) {
            line(pt(inset, inset), pt(1f - inset, 1f - inset), weight, color)
            line(pt(1f - inset, inset), pt(inset, 1f - inset), weight, color)
        }
        when (icon) {
            SearchIcon.Magnifier -> {
                drawCircle(tint, w * .34f, pt(.40f, .40f), style = Stroke(w * .085f))
                line(pt(.65f, .65f), pt(.93f, .93f), .10f)
            }
            SearchIcon.Clear -> { drawCircle(tint, w * .48f, pt(.50f, .50f)); cross(.33f, .087f, contrast) }
            SearchIcon.Close -> cross(.17f, .086f, tint)
            SearchIcon.Mic -> {
                drawRoundRect(tint, pt(.38f, .08f), Size(.24f * w, .49f * w),
                    CornerRadius(w * .12f), style = Stroke(w * .075f))
                val cradle = Path().apply {
                    moveTo(w * .22f, w * .40f)
                    lineTo(w * .22f, w * .49f)
                    cubicTo(w * .22f, w * .84f, w * .78f, w * .84f, w * .78f, w * .49f)
                    lineTo(w * .78f, w * .40f)
                }
                drawPath(cradle, tint, style = Stroke(w * .074f, cap = StrokeCap.Round))
                line(pt(.50f, .76f), pt(.50f, .93f), .075f)
                line(pt(.31f, .93f), pt(.69f, .93f), .075f)
            }
        }
    }
}


private fun Modifier.staticSearchGlass(panel: Color, ink: Color, isDark: Boolean): Modifier =
    clip(CircleShape).background(flatHubSearchFill(panel, isDark)).border(0.5.dp, ink.copy(alpha = .14f), CircleShape)

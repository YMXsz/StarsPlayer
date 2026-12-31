package mx.starsplayer.music

import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import io.github.neoruaa.glasmio.ui.GlasmioMixedText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.glass.render.Backdrop
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first

internal const val LibrarySearchSlot = "library-list-search"

internal fun librarySearchCategory(route: String): LibraryCategory? = when {
    isPlaylistDetailRoute(route) -> LibraryCategory.Songs
    isPlaylistCollectionRoute(route) -> LibraryCategory.Playlists
    route.startsWith("libraryComposer/") -> LibraryCategory.Composers
    else -> LibraryCategory.byRoute[route]
}

internal fun libraryListMatches(query: String, vararg labels: String): Boolean {
    val tokens = query.trim().split(Regex("\\s+")).filter(String::isNotEmpty)
    return tokens.all { token -> labels.any { it.contains(token, ignoreCase = true) } }
}

/** Any real top-edge pull reveals the field, even below its full height. */
internal fun librarySearchSettle(fraction: Float, wasRevealed: Boolean, canScroll: Boolean, velocity: Float,
    topBounce: Boolean = false, upwardFromRevealed: Boolean = false): Float =
    if (wasRevealed && canScroll && upwardFromRevealed) 0f
    else if (topBounce || wasRevealed && !canScroll) 1f
    else if (velocity > 350f) 1f
    else if (velocity < -350f) 0f
    else if (fraction >= .45f) 1f else 0f

/** Inertia belongs to a list only if the user actually dragged it after collapsing the field. */
internal fun librarySearchPassFling(target: Float, canCollapse: Boolean, listDragPx: Float): Boolean =
    target == 0f && canCollapse && listDragPx > 1f

/**
 * Consume the crossing event while the zero-height layout is being applied.
 * The following events belong to the actual list or its edge spring.
 */
internal fun librarySearchDragConsumption(delta: Float, before: Float, after: Float,
    heightPx: Float): Float =
    if (delta < 0f && before > 0f && after <= 0f) delta
    else (after - before) * heightPx

internal fun librarySearchHandoffToEdge(delta: Float, fraction: Float,
    dragging: Boolean, canCollapse: Boolean): Boolean =
    dragging && !canCollapse && delta < 0f && fraction <= 0f

/** A short list can bounce upward even before its search field has first been revealed. */
internal fun librarySearchUpwardBounce(delta: Float, fraction: Float, canBackward: Boolean, canForward: Boolean): Boolean =
    delta < 0f && fraction <= .001f && !canBackward && !canForward

internal val LocalLibrarySearchLayout = staticCompositionLocalOf<LibraryListSearchState?> { null }

/** Height of the intact rounded capsule, not a clipped full-height drawing. */
internal fun librarySearchCompressedHeight(fullHeight: Dp, fraction: Float): Dp =
    fullHeight * fraction.coerceIn(0f, 1f)

/** Glyphs fade early during the same compression motion, while the capsule remains. */
internal fun librarySearchPlaceholderAlpha(fraction: Float): Float =
    ((fraction - .72f) / .28f).coerceIn(0f, 1f)

internal fun librarySearchTitleGap(landscape: Boolean): Dp = if (landscape) 0.dp else 6.dp

/** All list dimensions and the floating field share this same activation fraction. */
internal fun librarySearchRemaining(activation: Float) = 1f - activation.coerceIn(0f, 1f)

@Stable
internal class LibraryListSearchState(val category: LibraryCategory) {
    var fraction by mutableFloatStateOf(0f)
    val activation = mutableFloatStateOf(0f)
    var activationMoving by mutableStateOf(false)
    var revealMoving by mutableStateOf(false)
    val placementLocked: Boolean get() = activationMoving || revealMoving
    var restFieldTopPx by mutableFloatStateOf(Float.NaN)
    var revealed by mutableStateOf(false)
    var active by mutableStateOf(false)
        private set
    var query by mutableStateOf("")
    var requestFocus by mutableStateOf(false)
    var requestVoice by mutableStateOf(false)
    var editing by mutableStateOf(false)
    var dismissInput by mutableIntStateOf(0)
    private var appliedQuery: String? = null

    fun consumeScrollReset(): Boolean {
        if (!active || appliedQuery == query) return false
        appliedQuery = query
        return true
    }

    companion object {
        val Saver = androidx.compose.runtime.saveable.listSaver<LibraryListSearchState, Any>(
            save = { listOf(it.category.name, it.fraction, it.revealed, it.active, it.query,
                it.appliedQuery != null, it.appliedQuery.orEmpty()) },
            restore = { values -> LibraryListSearchState(LibraryCategory.valueOf(values[0] as String)).apply {
                fraction = values[1] as Float
                revealed = values[2] as Boolean
                active = values[3] as Boolean
                query = values[4] as String
                appliedQuery = (values[6] as String).takeIf { values[5] as Boolean }
                activation.floatValue = if (active) 1f else 0f
                // Do not restore keyboard focus or an in-flight gesture.
            } },
        )
    }
    fun dismissEditing() { if (editing) { editing = false; dismissInput++ } }
    fun open(voice: Boolean = false) {
        revealed = true
        fraction = 1f
        activationMoving = true
        dismissInput = 0
        active = true
        requestFocus = !voice
        requestVoice = voice
    }
    fun close() {
        requestFocus = false
        requestVoice = false
        query = ""
        appliedQuery = null
        activationMoving = true
        active = false
        revealed = true
        fraction = 1f
    }
    @Composable fun hint(): String = stringResource(R.string.library_list_search_hint, stringResource(category.title))
}

private fun ScrollableState.canScrollWithoutSearch(extraPx: Float): Boolean {
    if (canScrollBackward) return true
    if (!canScrollForward) return false
    return when (this) {
        is LazyListState -> layoutInfo.let { info ->
            val last = info.visibleItemsInfo.lastOrNull()
            last == null || last.index < info.totalItemsCount - 1 ||
                last.offset + last.size + info.afterContentPadding - info.viewportEndOffset > extraPx + 1f
        }
        is LazyGridState -> layoutInfo.let { info ->
            val last = info.visibleItemsInfo.lastOrNull()
            last == null || last.index < info.totalItemsCount - 1 ||
                last.offset.y + last.size.height + info.afterContentPadding - info.viewportEndOffset > extraPx + 1f
        }
        else -> true
    }
}

private fun librarySearchFieldHeight(landscape: Boolean) = if (landscape) SearchLandscapeFieldHeight else SearchLandingFieldHeight
private fun librarySearchSlotHeight(landscape: Boolean) =
    librarySearchTitleGap(landscape) + librarySearchFieldHeight(landscape) + 8.dp

@Composable
internal fun Modifier.librarySearchGesture(search: LibraryListSearchState?, scroll: ScrollableState): Modifier {
    if (search == null) return this
    val scope = rememberCoroutineScope()
    val landscape = isPhoneLandscapeLayout()
    val height = with(LocalDensity.current) { librarySearchSlotHeight(landscape).toPx() }
    val connection = remember(search, scroll, height) {
        object : NestedScrollConnection {
            var settling: Job? = null
            var dragging = false
            var topBounce = false
            var shortUpwardBounce = false
            var travel = 0f
            var lastDirection = 0f
            var flingArmed = false
            var wasRevealed = false
            var canCollapse = false
            var listDragAfterCollapsePx = 0f
            var edgeHandoff = false
            var restoreAfterEdge = false
            var baseCount = -1
            var baseScrollable = false
            fun count() = when (scroll) {
                is LazyListState -> scroll.layoutInfo.totalItemsCount
                is LazyGridState -> scroll.layoutInfo.totalItemsCount
                else -> -1
            }
            private fun headerNearTop(): Boolean = when (scroll) {
                is LazyListState -> scroll.firstVisibleItemIndex <= 1
                is LazyGridState -> scroll.firstVisibleItemIndex <= 1
                else -> !scroll.canScrollBackward
            }
            private fun take(y: Float): Float {
                if (search.active) { if (y != 0f) search.dismissEditing(); return 0f }
                if (y == 0f) return 0f
                // Once the search slot is entirely gone, the remaining drag
                // uses the original edge physics (including reversing the pull).
                if (edgeHandoff || librarySearchHandoffToEdge(y, search.fraction, dragging, canCollapse)) {
                    edgeHandoff = true
                    search.revealMoving = false
                    return 0f
                }

                // A changing first-item height can briefly make canScrollBackward
                // true. Finish the same upward header drag before giving deltas
                // to the list below it.
                if (scroll.canScrollBackward && !(y < 0f && search.fraction > 0f && (dragging || headerNearTop()))) return 0f
                if (y > 0f && search.fraction >= 1f || y < 0f && search.fraction <= 0f) return 0f
                if (!dragging) {
                    settling?.cancel()
                    dragging = true
                    search.revealMoving = true
                    topBounce = false
                    travel = 0f; lastDirection = 0f
                    listDragAfterCollapsePx = 0f
                    wasRevealed = search.revealed
                    if (search.fraction <= .001f) {
                        baseCount = count(); baseScrollable = scroll.canScrollForward
                    }
                    canCollapse = if (baseCount == count() && !baseScrollable) false
                        else scroll.canScrollWithoutSearch(search.fraction * height)
                }
                if (y > 0f) topBounce = true
                travel += y
                if (kotlin.math.abs(y) > .5f) lastDirection = y
                val old = search.fraction
                search.fraction = (old + y / height).coerceIn(0f, 1f)
                return librarySearchDragConsumption(y, old, search.fraction, height)
            }
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                // With no scroll range the overscroll host still owns the upward
                // bounce. Observe it without consuming its pixels, then reveal
                // the search field during its return, even if initially hidden.
                if (!dragging && !search.active &&
                    librarySearchUpwardBounce(available.y, search.fraction, scroll.canScrollBackward, scroll.canScrollForward)) {
                    shortUpwardBounce = true
                }
                return Offset(0f, take(available.y))
            }
            private fun settleTo(target: Float) {
                search.revealed = target == 1f
                settling?.cancel()
                search.revealMoving = true
                settling = scope.launch {
                    animate(search.fraction, target, animationSpec = spring(dampingRatio = .82f, stiffness = 380f)) { value, _ ->
                        if (!search.active) search.fraction = value.coerceIn(0f, 1f)
                    }
                    search.fraction = if (search.active) 1f else target
                    withFrameNanos { }
                    withFrameNanos { }
                    search.revealMoving = false
                }
            }
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (dragging && source == NestedScrollSource.UserInput && search.fraction <= .001f && consumed.y < 0f) {
                    listDragAfterCollapsePx -= consumed.y
                }
                if (available.y <= 0f || search.active || scroll.canScrollBackward) return Offset.Zero
                if (source == NestedScrollSource.UserInput) return Offset(0f, take(available.y))
                if (flingArmed && search.fraction < 1f) {
                    // A downward fling can hit the top after the finger has lifted.
                    // Let the existing overscroll spring run and reveal the list item.
                    flingArmed = false
                    settleTo(1f)
                }
                return Offset.Zero
            }
            override suspend fun onPreFling(available: Velocity): Velocity {
                flingArmed = available.y > 0f
                val revealFromShortBounce = shortUpwardBounce
                shortUpwardBounce = false
                if (!dragging) {
                    if (revealFromShortBounce && !search.active && !scroll.canScrollBackward && !scroll.canScrollForward) {
                        settleTo(1f)
                    }
                    return Velocity.Zero
                }
                dragging = false
                if (search.active) { edgeHandoff = false; search.revealMoving = false; return Velocity.Zero }
                if (edgeHandoff) {
                    edgeHandoff = false
                    // Let the existing page spring return before re-opening the
                    // short-list field; do not consume its release velocity.
                    restoreAfterEdge = true
                    flingArmed = false
                    return Velocity.Zero
                }
                val target = librarySearchSettle(search.fraction, wasRevealed, canCollapse, available.y, topBounce,
                    upwardFromRevealed = travel < 0f && lastDirection < 0f)
                settleTo(target)
                if (target == 1f) flingArmed = false
                // A header-only gesture has no list inertia. The spring settles
                // the field at zero, and the title remains at the exact list origin.
                // Continuous drags still hand off directly to the list, including
                // their fling, once the user has really scrolled past the field.
                val handoff = librarySearchPassFling(target, canCollapse, listDragAfterCollapsePx)
                return if (handoff) Velocity.Zero else Velocity(0f, available.y)
            }
            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (restoreAfterEdge) {
                    restoreAfterEdge = false
                    if (!search.active) settleTo(1f)
                } else if (flingArmed && available.y > 0f && !scroll.canScrollBackward && !search.active && search.fraction < 1f) settleTo(1f)
                flingArmed = false
                return Velocity.Zero
            }
        }
    }
    return nestedScroll(connection)
}

/** The same field-to-toolbar transition and scroll reset for collection and detail lists. */
@Composable
internal fun LibraryListSearchLifecycle(search: LibraryListSearchState?, state: ScrollableState) {
    LaunchedEffect(search, search?.active) {
        if (search == null) return@LaunchedEffect
        val target = if (search.active) 1f else 0f
        if (search.activation.floatValue == target && !search.activationMoving) return@LaunchedEffect
        search.activationMoving = true
        animate(search.activation.floatValue, target, animationSpec = tween(240)) { value, _ ->
            search.activation.floatValue = value.coerceIn(0f, 1f)
        }
        search.activation.floatValue = target
        withFrameNanos { }; withFrameNanos { }
        search.activationMoving = false
    }
    LaunchedEffect(search?.query, search?.active) { if (search?.consumeScrollReset() == true) when (state) {
        is LazyListState -> state.requestScrollToItem(0)
        is LazyGridState -> state.requestScrollToItem(0)
    } }
}

/** Shared list heading: grids already apply the same side insets on their viewport. */
@Composable
internal fun LibraryListHeading(title: String, search: LibraryListSearchState?, titleProgress: () -> Float, withinGridPadding: Boolean = false) {
    if (LocalTabletCollectionTitleInToolbar.current || LocalTabletCollectionTitleInTab.current) { Spacer(Modifier.height(1.dp)); return }
    LibrarySearchTitle(search) { LibraryCollectionHeading(title,
        Modifier.libraryLargeTitleMotion(titleProgress).then(libraryCollectionInsets(withinGridPadding))) }
}

@Composable
internal fun LibraryListNoResults(withinGridPadding: Boolean = false) {
    Text(stringResource(R.string.library_list_no_results), libraryCollectionInsets(withinGridPadding).padding(top = 16.dp))
}

@Composable
internal fun LibrarySearchTitle(search: LibraryListSearchState?, content: @Composable () -> Unit) {
    if (search == null) content()
    else Box(Modifier.clipToBounds().layout { measurable, constraints ->
        val placeable = measurable.measure(constraints.copy(minHeight = 0))
        val height = (placeable.height * librarySearchRemaining(search.activation.floatValue)).roundToInt()
        layout(placeable.width, height) { placeable.placeRelative(0, 0) }
    }) {
        Box(Modifier.graphicsLayer { alpha = librarySearchRemaining(search.activation.floatValue) }) { content() }
    }
}

@Composable
internal fun LibrarySearchHeader(search: LibraryListSearchState, withinGridPadding: Boolean = false) {
    val modifier = libraryCollectionInsets(withinGridPadding)
    val landscape = isPhoneLandscapeLayout()
    val gap = librarySearchTitleGap(landscape)
    val slotHeight = librarySearchSlotHeight(landscape)
    val fullHeight = librarySearchFieldHeight(landscape)
    // The visibility boundary is structural; the continuously changing fraction
    // is a measurement input only. In particular a playlist's large cover and
    // suggestion rows must not recompose whenever the search slot moves.
    val showField by remember(search) { derivedStateOf {
        search.fraction > 0f && !search.active && search.activation.floatValue <= .001f
    } }
    Layout(
        modifier = modifier.fillMaxWidth().clipToBounds().tabletCollectionMaskRow(),
        content = {
            if (showField) SharedIdleSearchField(
                hint = search.hint(), onActivate = { search.open() },
                modifier = Modifier.fillMaxWidth().onGloballyPositioned {
                    if (search.fraction >= .999f) search.restFieldTopPx = it.localToRoot(Offset.Zero).y
                },
                placeholderAlpha = { librarySearchPlaceholderAlpha(search.fraction) },
                placeholderHeight = fullHeight,
                onVoice = { search.open(voice = true) },
            )
        },
    ) { children, constraints ->
        val fraction = search.fraction.coerceIn(0f, 1f)
        val remaining = librarySearchRemaining(search.activation.floatValue)
        val height = constraints.constrainHeight((slotHeight * fraction * remaining).roundToPx())
        val top = (gap * fraction).roundToPx().coerceAtMost(height)
        val childHeight = librarySearchCompressedHeight(fullHeight, fraction).roundToPx()
            .coerceIn(0, (height - top).coerceAtLeast(0))
        val width = constraints.maxWidth
        val field = children.firstOrNull()?.measure(Constraints.fixed(width, childHeight))
        layout(width, height) { field?.placeRelative(0, top) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LibrarySearchActiveToolbar(search: LibraryListSearchState, backdrop: Backdrop, size: Dp,
    enabled: Boolean, progress: State<Float>, toolbarTop: Dp, modifier: Modifier = Modifier) {
    val ink = GlasmioTheme.colors.content
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val requester = remember { FocusRequester() }
    val hint = search.hint()
    val density = LocalDensity.current
    val ime = WindowInsets.isImeVisible || WindowInsets.ime.getBottom(density) > 0
    var allowFocus by remember { mutableStateOf(search.requestFocus) }
    var wasIme by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    fun hide() { keyboard?.hide(); focus.clearFocus(force = true); allowFocus = false; search.editing = false }
    fun close() { hide(); search.close() }
    fun type() { allowFocus = true; search.requestFocus = true }
    LaunchedEffect(search.requestFocus, enabled) {
        if (search.requestFocus && enabled) {
            allowFocus = true
            snapshotFlow { progress.value }.first { it >= .82f }
            withFrameNanos { }
            requester.requestFocus()
            keyboard?.show()
            delay(90)
            if (focused) keyboard?.show()
            search.requestFocus = false
        }
    }
    LaunchedEffect(ime, enabled) {
        if (wasIme && !ime) hide()
        if (!enabled) { hide(); search.requestFocus = false; search.requestVoice = false }
        wasIme = ime
    }
    LaunchedEffect(search.dismissInput) { if (search.dismissInput != 0 && !search.editing) hide() }
    BackHandler(enabled && !ime && search.active) { close() }
    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { search.query = it }
    }
    LaunchedEffect(search.requestVoice, enabled) {
        if (search.requestVoice && enabled) {
            search.requestVoice = false
            try { speech.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)) }
            catch (_: ActivityNotFoundException) { type() }
        }
    }
    val landscape = isPhoneLandscapeLayout()
    SharedActiveSearchField(
        modifier = modifier.fillMaxWidth().height(size).graphicsLayer {
            val restOffset = if (search.restFieldTopPx.isFinite())
                (search.restFieldTopPx - toolbarTop.toPx()).coerceAtLeast(0f)
                else (if (landscape) 48.dp else 100.dp).toPx()
            translationY = restOffset * librarySearchRemaining(progress.value)
        },
        query = search.query, onQuery = { search.query = it }, hint = hint,
        backdrop = backdrop, panel = starsPageBackground(), fieldHeight = size, closeGap = if (landscape) 8.dp else 9.dp,
        progress = progress, fieldGlassAlpha = { hubSearchGlassReveal(progress.value) }, open = enabled && search.active,
        requester = requester, keyboardAllowed = allowFocus, imeOpen = ime, focusKey = search.requestFocus,
        focusChanged = { now ->
            if (focused && !now) allowFocus = false
            focused = now
            search.editing = now
        },
        onKeyboard = ::type, onSubmit = ::hide, close = ::close,
        onVoice = {
            try { speech.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)) }
            catch (_: ActivityNotFoundException) { type() }
        },
    )
}
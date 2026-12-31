package mx.starsplayer.music

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.scene.SinglePaneSceneStrategy
import androidx.navigation3.scene.rememberSceneState
import androidx.navigation3.scene.rememberNavigationEventState
import androidx.navigationevent.compose.NavigationBackHandler
import io.github.neoruaa.glasmio.scaffold.GlasmioNavigationPhase
import io.github.neoruaa.glasmio.scaffold.GlasmioNavigationOperation
import io.github.neoruaa.glasmio.scaffold.navigation.GlasmioNavDisplay
import io.github.neoruaa.glasmio.scaffold.navigation.GlasmioNavHeaderMotion
import io.github.neoruaa.glasmio.scaffold.navigation.IosNavigationTransitionEffects
import io.github.neoruaa.glasmio.scaffold.navigation.iosPopTransitionSpec

internal data class TabBackDestination(val index: Int, val title: String)

internal fun tabBackIndices(stackSize: Int): IntProgression = (stackSize - 2) downTo 0

internal fun MutableList<String>.popToTabAncestor(index: Int): Boolean {
    if (index !in 0 until lastIndex) return false
    subList(index + 1, size).clear()
    return true
}

internal fun anchoredAlbumNavigationEdge(
    operation: GlasmioNavigationOperation, fromAnchored: Boolean, toAnchored: Boolean,
): Boolean = when (operation) {
    GlasmioNavigationOperation.Push -> toAnchored
    GlasmioNavigationOperation.Pop -> fromAnchored
    else -> false
}

/** Both the player and its closing animation own system back ahead of the tab stack. */
internal fun playerOwnsSystemBack(expanded: Boolean, closing: Boolean): Boolean = expanded || closing

internal fun tabPredictiveBackEnabled(pageAllowed: Boolean, hasPreviousEntries: Boolean): Boolean =
    pageAllowed && hasPreviousEntries

@Composable
internal fun SongPageNavDisplay(
    backStack: List<String>,
    motion: GlasmioNavHeaderMotion,
    swipeBackEnabled: Boolean,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    albumCardMotion: AlbumCardMotion = remember { AlbumCardMotion() },
    retainedRoot: String? = null,
    centeredPushRoute: String? = null,
    navigationTab: String = "",
    dismissAlbumPage: (String, String) -> Boolean = { _, _ -> false },
    entryProvider: (String) -> NavEntry<String>,
) {
    // The stock paired transforms move both pages and share the clock used when
    // a predictive back gesture interrupts or reverses an in-flight push.
    // AlbumCardMotion owns fresh tap tokens, not the composition lifetime of this host.
    val rootKeys = remember(retainedRoot) { if (retainedRoot == null) emptySet() else setOf<Any>(retainedRoot) }
    val albumSceneInMotion by remember(motion, albumCardMotion) { derivedStateOf {
        val frame = motion.frame.value
        frame.phase != GlasmioNavigationPhase.Idle && anchoredAlbumNavigationEdge(frame.operation,
            (frame.fromEntryKey as? String)?.let { albumCardMotion.source(it) != null } == true,
            (frame.toEntryKey as? String)?.let { albumCardMotion.source(it) != null } == true)
    } }
    // Ordinary album routes have exactly the same interactive exit as other pushed pages.
    // Observe changes in the effect recipe, rather than every navigation clock tick.
    val topRoute = backStack.last()
    val customAlbumEdge by remember(motion, albumCardMotion, topRoute) {
        derivedStateOf {
            if (motion.frame.value.phase == GlasmioNavigationPhase.Idle)
                albumCardMotion.source(topRoute) != null else albumSceneInMotion
        }
    }
    val centeredEffect by remember(motion, centeredPushRoute, topRoute, albumCardMotion, navigationTab) {
        derivedStateOf {
            val frame = motion.frame.value
            if (frame.phase == GlasmioNavigationPhase.Idle)
                albumCardMotion.isCentered(navigationTab, topRoute) || centeredPushRoute == topRoute
            else anchoredAlbumNavigationEdge(frame.operation,
                (frame.fromEntryKey as? String)?.let { albumCardMotion.isCentered(navigationTab, it) } == true,
                (frame.toEntryKey as? String)?.let { albumCardMotion.isCentered(navigationTab, it) } == true)
        }
    }
    val regularPop = iosPopTransitionSpec<String>(LocalLayoutDirection.current, LocalDensity.current.density)
    // GlasmioNavDisplay(backStack, ...) installs NavigationBackHandler unconditionally;
    // swipeBackEnabled gates its own drag recognizer, not Android's predictive back.
    // Keep its existing decorated entries, scene state and animation clock, but own
    // the handler gate here so a covering player cannot animate the obscured tab.
    val entries = rememberDecoratedNavEntries(
        backStack = backStack,
        entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator()),
        entryProvider = entryProvider,
    )
    val sceneState = rememberSceneState(
        entries, listOf(SinglePaneSceneStrategy()), emptyList(), null, onBack,
    )
    val navigationEventState = rememberNavigationEventState(sceneState)
    NavigationBackHandler(
        state = navigationEventState,
        isBackEnabled = tabPredictiveBackEnabled(
            swipeBackEnabled, sceneState.currentScene.previousEntries.isNotEmpty(),
        ),
        onBackCompleted = {
            // Same completion contract as the stock SceneState handler.
            repeat((sceneState.entries.size - sceneState.currentScene.previousEntries.size).coerceAtLeast(0)) {
                onBack()
            }
        },
    )
    Box(modifier.onGloballyPositioned { albumCardMotion.locate(it.positionInWindow()) }) {
        CompositionLocalProvider(
            LocalAlbumCardMotion provides albumCardMotion,
        ) {
            GlasmioNavDisplay(
                sceneState = sceneState,
                motion = motion,
                navigationEventState = navigationEventState,
                swipeBackEnabled = swipeBackEnabled,
                onBack = onBack,
                retainedTabKeys = rootKeys,
                popTransitionSpec = {
                    val from = initialState.entries.lastOrNull()?.contentKey as? String
                    val to = targetState.entries.lastOrNull()?.contentKey as? String
                    if (from != null && albumCardMotion.isCentered(navigationTab, from)) centeredCardPopTransition()
                    else if (from != null && to != null && dismissAlbumPage(from, to)) albumTabPagePopTransition()
                    else regularPop(this)
                },
                transitionEffects = if (customAlbumEdge || centeredEffect) IosNavigationTransitionEffects.copy(
                    enableCornerClip = false, dimAmount = 0f,
                ) else IosNavigationTransitionEffects,
            )
            AlbumCoverFlights(albumCardMotion, Modifier.matchParentSize())
        }
    }
}

private class RetainedSourcePosition {
    var coordinates: LayoutCoordinates? = null
    var recordedSize = androidx.compose.ui.geometry.Size.Zero
    var recordedArtworkEpoch = -1
}

@Composable
internal fun Modifier.stationaryRetainedAlbumSource(motion: GlasmioNavHeaderMotion): Modifier {
    val position = remember { RetainedSourcePosition() }
    val albums = LocalAlbumCardMotion.current
    val cachedContent = rememberGraphicsLayer()
    return onGloballyPositioned { position.coordinates = it }
        .drawWithContent {
            val frame = motion.frame.value
            val isAlbumTransition = frame.phase != GlasmioNavigationPhase.Idle &&
                anchoredAlbumNavigationEdge(frame.operation,
                    (frame.fromEntryKey as? String)?.let { albums?.source(it) != null || albums?.isCentered("search", it) == true } == true,
                    (frame.toEntryKey as? String)?.let { albums?.source(it) != null || albums?.isCentered("search", it) == true } == true)
            // The retained search scene normally gets the stock navigation parallax.
            // An anchored album uses the cover motion instead; cancel the retained
            // source's translation in the draw pass, without re-laying out its list.
            val x = if (isAlbumTransition) position.coordinates?.takeIf { it.isAttached }
                ?.localToRoot(Offset.Zero)?.x?.takeIf(Float::isFinite) ?: 0f else 0f
            val artworkEpoch = albums?.artworkEpoch ?: 0
            // Freeze a Search genre landing during its paired slide as well as
            // the existing matched-cover flight. Other destinations retain their
            // previous redraw policy; a covered genre cannot change the landing.
            val genreTarget = (frame.toEntryKey as? String)?.startsWith("hubGenre:") == true
            val genreLeaving = frame.phase != GlasmioNavigationPhase.Idle &&
                (frame.fromEntryKey as? String)?.startsWith("hubGenre:") == true
            val freeze = isAlbumTransition || genreTarget || genreLeaving
            if (!freeze || position.recordedSize != size || position.recordedArtworkEpoch != artworkEpoch) {
                cachedContent.record { this@drawWithContent.drawContent() }
                position.recordedSize = size
                position.recordedArtworkEpoch = artworkEpoch
            }
            // The rows and search controls don't move during the matched-cover
            // animation. Replay their last drawn layer instead of recording on each tick.
            if (x == 0f) drawLayer(cachedContent) else translate(left = -x) { drawLayer(cachedContent) }
        }
}

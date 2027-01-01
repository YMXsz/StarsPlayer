package mx.starsplayer.music

import androidx.compose.animation.EnterExitState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.shadow.ShadowContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.collectLatest
import io.github.neoruaa.glasmio.glass.NavigationDropShadowRenderer
import io.github.neoruaa.glasmio.glass.NavigationGlassMaterial
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import androidx.navigation3.ui.NavDisplay
import io.github.neoruaa.glasmio.scaffold.GlasmioNavigationOperation
import io.github.neoruaa.glasmio.scaffold.GlasmioNavigationPhase
import io.github.neoruaa.glasmio.scaffold.navigation.GlasmioNavHeaderMotion

internal val SearchResultCoverRadius = 6.dp
internal val AlbumDetailCoverRadius = 8.dp
private val AlbumDetailArtShape = RoundedCornerShape(AlbumDetailCoverRadius)


/** The flying cover and the settled slot use exactly the same finish. */
internal fun Modifier.albumArtworkFinish(
    dark: Boolean,
    strength: () -> Float = { 1f },
    outline: () -> Color = { artworkOutlineColor(dark) },
    corner: Density.(Float) -> Float = { AlbumDetailCoverRadius.toPx() },
): Modifier = drawWithCache {
    // Alpha is not geometric shadow data. The stock dropShadow block includes
    // alpha in the renderer key, allocating a new blurred Alpha8 mask on each
    // flight frame. Reuse the exact same Compose painter and its one fixed mask;
    // apply the original opacity at draw time instead, without an extra layer.
    val shadowPainter = ShadowContext().createDropShadowPainter(
        AlbumDetailArtShape,
        Shadow(
            radius = 12.dp.toPx().toDp(),
            color = Color.Black,
            spread = 0.dp.toPx().toDp(),
            offset = DpOffset(0.dp, 4.dp.toPx().toDp()),
            alpha = 1f,
            blendMode = androidx.compose.ui.graphics.BlendMode.SrcOver,
        ),
    )
    onDrawWithContent {
        val opacity = ((if (dark) .36f else .27f) * strength()).coerceIn(0f, 1f)
        with(shadowPainter) { draw(size, alpha = opacity) }
        drawContent()
        val line = ArtworkOutlineWidth.toPx()
        if (size.width <= line || size.height <= line) return@onDrawWithContent
        drawRoundRect(color = outline(),
            topLeft = Offset(line / 2f, line / 2f), size = Size(size.width - line, size.height - line),
            cornerRadius = CornerRadius((corner(size.width) - line / 2f).coerceAtLeast(0f)),
            style = Stroke(line))
    }
}

internal fun albumCoverCornerDp(start: Dp, end: Dp, progress: Float): Dp =
    start + (end - start) * progress.coerceIn(0f, 1f)

// Cover and centered-card push/pop use the same visual clock as the paired slide.
internal const val AlbumCardOpenMillis = PairedPageMotionMillis
internal const val AlbumCardCloseMillis = PairedPageMotionMillis
internal const val AlbumCardEnterHostMillis = AlbumCardOpenMillis + 70
private const val CenteredCardOpenMillis = PairedPageMotionMillis
private val SearchCardCurve = CubicBezierEasing(.36f, .04f, .20f, 1f)
private val AlbumReleaseCurve = CubicBezierEasing(.20f, .72f, .26f, 1f)

// Normalize the remaining navigation clock, not a second, faster 280ms animation.
internal fun albumCommittedReleaseProgress(remaining: Float, pull: Float): Float =
    SearchCardCurve.transform(((1f - remaining - pull) / (1f - pull).coerceAtLeast(.001f)).coerceIn(0f, 1f))

// Easing the decreasing clock directly reverses ease-out into acceleration.
// Ease elapsed time first, so return velocity approaches zero at landing.
internal fun albumReturnProgress(remaining: Float): Float =
    1f - SearchCardCurve.transform(1f - remaining.coerceIn(0f, 1f))

/** Resolve the cover from the actual first lazy item, not the unscrolled header.
 * A header that has left the viewport must never be recreated by the flight. */
internal fun albumScrolledReturnCover(
    resting: Rect, headerOffset: Int?, viewportStart: Int, viewportHeight: Float,
    coverOffsetInHeader: Float = 0f,
): Rect? {
    val offset = headerOffset ?: return null
    val y = offset - viewportStart + coverOffsetInHeader
    val bounds = resting.translate(Offset(0f, y - resting.top))
    return bounds.takeIf { it.bottom > 0f && it.top < viewportHeight }
}

internal fun albumCoverFlightBounds(
    anchor: Rect, detail: Rect, progress: Float, returning: Boolean = false,
): Rect {
    val t = progress.coerceIn(0f, 1f)
    if (returning) {
        // One clock for all four edges prevents an edge or the center from
        // reversing as the card disappears, even if an edge moves only a pixel.
        return Rect(
            anchor.left + (detail.left - anchor.left) * t,
            anchor.top + (detail.top - anchor.top) * t,
            anchor.right + (detail.right - anchor.right) * t,
            anchor.bottom + (detail.bottom - anchor.bottom) * t,
        )
    }
    // Keep the familiar scale curve but smooth its dead zone near the thumbnail.
    val grow = if (t < .20f) t * t / .36f else (t - .10f) / .90f
    val left = anchor.left + (detail.left - anchor.left) * t
    val top = anchor.top + (detail.top - anchor.top) * t
    val width = anchor.width + (detail.width - anchor.width) * grow
    val height = anchor.height + (detail.height - anchor.height) * grow
    return Rect(left, top, left + width, top + height)
}

@Stable
internal class AlbumCardMotion {
    private data class Origin(val bounds: Rect, val corner: Dp, val artwork: AlbumArtworkLink)
    private val origins = mutableStateMapOf<String, Origin>()
    private val usedEntrances = mutableSetOf<String>()
    private var centeredRequest: String? = null
    private val centeredRoutes = mutableStateMapOf<Pair<String, String>, Boolean>()

    fun requestCentered(route: String) { centeredRequest = route }
    fun consumeCenteredRequest(route: String): Boolean {
        val requested = centeredRequest == route
        centeredRequest = null
        return requested
    }
    fun setCentered(tab: String, route: String, centered: Boolean) {
        val key = tab to route
        if (centered) {
            if (centeredRoutes.size >= 128) centeredRoutes.keys.firstOrNull()?.let { centeredRoutes.remove(it) }
            centeredRoutes[key] = true
        } else centeredRoutes.remove(key)
    }
    fun isCentered(tab: String, route: String): Boolean = centeredRoutes[tab to route] == true
    private val chromeClocks = mutableStateMapOf<String, State<Float>>()

    fun mount(route: String, clock: State<Float>) { chromeClocks[route] = clock }
    fun unmount(route: String, clock: State<Float>) {
        if (chromeClocks[route] === clock) chromeClocks.remove(route)
    }
    fun chromeProgress(route: String, fallback: Float): Float = chromeClocks[route]?.value ?: fallback
    private val order = ArrayDeque<String>()
    private val flights = mutableStateMapOf<String, AlbumCoverFlight>()
    private var windowOrigin by mutableStateOf(Offset.Zero)

    fun mountFlight(route: String, flight: AlbumCoverFlight) { flights[route] = flight }
    fun unmountFlight(route: String, flight: AlbumCoverFlight) {
        if (flights[route] === flight) flights.remove(route)
    }

    internal fun artworkFlights() = flights.values.toList()

    var artworkEpoch by androidx.compose.runtime.mutableIntStateOf(0)
        private set

    fun artwork(route: String): AlbumArtworkLink? = origins[route]?.artwork
    fun artworkForSlot(slot: String): AlbumArtworkLink? =
        origins.values.firstOrNull { it.artwork.slot == slot }?.artwork

    fun claimArtwork(route: String) {
        if (artwork(route)?.claim(route) == true) artworkEpoch++
    }
    fun releaseArtwork(route: String, link: AlbumArtworkLink?) {
        if (link?.release(route) == true) artworkEpoch++
    }

    fun arm(route: String, source: Rect, corner: Dp, artwork: AlbumArtworkLink) {
        if (source.width < 2f || source.height < 2f || !source.left.isFinite() || !source.top.isFinite()) return
        origins[route] = Origin(source, corner, artwork)
        order.addLast(route)
        if (order.size > 128) {
            val old = order.removeFirst()
            origins.remove(old)
            usedEntrances.remove(old)
        }
    }

    /** A newly armed route is a unique tap, even if the navigation host was
     * remounted by a synchronous push. Consumed routes never replay. */
    fun canPlayEntrance(route: String): Boolean =
        route in origins && route !in usedEntrances

    fun consumeEntrance(route: String): Boolean =
        route in origins && usedEntrances.add(route)
    fun discardOrigin(route: String) {
        val link = origins.remove(route)?.artwork ?: return
        releaseArtwork(route, link)
        usedEntrances.remove(route)
        order.remove(route)
    }

    fun locate(position: Offset) { windowOrigin = position }
    fun source(route: String): Rect? = origins[route]?.bounds
    fun sourceCorner(route: String): Dp = origins[route]?.corner ?: SearchResultCoverRadius
    fun localSource(route: String): Rect? = source(route)?.translate(-windowOrigin)

}

internal val LocalAlbumCardMotion = compositionLocalOf<AlbumCardMotion?> { null }
internal data class AlbumCoverFlight(
    val route: String,
    val progress: State<Float>,
    val source: Rect,
    val sourceCorner: Dp,
    val returnAnchor: Rect?,
    val size: Dp,
    val coverCenterX: Float,
    val coverTop: Float,
    val artwork: AlbumArtworkLink,
    val dragPose: State<AlbumDragPose>,
)

private data class AlbumCardFrame(
    val progress: State<Float>, val sourceCorner: Dp, val startScale: Float,
    val artwork: AlbumArtworkLink?, val ownerRoute: String,
)
private val LocalAlbumCardProgress = compositionLocalOf<AlbumCardFrame?> { null }

internal data class AlbumPageTransform(val scale: Float, val offset: Offset) {
    fun map(position: Offset): Offset = position * scale + offset
}

/** The cover and every body element share this transform, in final page coordinates. */
internal fun albumPageTransform(source: Rect, cover: Rect, progress: Float): AlbumPageTransform {
    val t = progress.coerceIn(0f, 1f)
    if (cover.width <= 0f || source.width <= 0f) return AlbumPageTransform(1f, Offset.Zero)
    val startScale = source.width / cover.width
    val scale = startScale + (1f - startScale) * t
    val start = source.topLeft - cover.topLeft * startScale
    return AlbumPageTransform(scale, start * (1f - t))
}

/** Native round-rect outline instead of rebuilding a generic clipping path.
 * The coordinates are in the layer's local pixels; no rounding to dp. */
internal data class AlbumPageClipShape(val viewport: Rect, val radiusPx: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(RoundRect(viewport, CornerRadius(radiusPx)))
}

private fun albumPageClip(source: Rect, pageWidth: Float, pageHeight: Float, progress: Float): Rect {
    val rest = 1f - progress
    return Rect(source.left * rest, source.top * rest,
        source.right * rest + pageWidth * progress, source.bottom * rest + pageHeight * progress)
}

internal fun albumTabPagePopTransition() =
    fadeIn(tween(PairedPageMotionMillis, easing = SearchCardCurve), initialAlpha = .96f) togetherWith
        (scaleOut(tween(PairedPageMotionMillis, easing = SearchCardCurve), targetScale = .86f) +
            fadeOut(tween(PairedPageMotionMillis, easing = SearchCardCurve)))

/** Card destinations without a matching cover enlarge from screen center; the previous scene stays stationary. */
internal const val CenteredCardInitialScale = .38f
internal fun centeredCardPopTransition() =
    fadeIn(tween(AlbumCardCloseMillis), initialAlpha = .999f) togetherWith
        (scaleOut(tween(AlbumCardCloseMillis, easing = SearchCardCurve), targetScale = CenteredCardInitialScale) +
            fadeOut(tween(AlbumCardCloseMillis, easing = SearchCardCurve)))

internal fun centeredCardNavigationMotion() = NavDisplay.transitionSpec {
    (scaleIn(tween(CenteredCardOpenMillis - CenteredCardOpenMillis / 4, delayMillis = CenteredCardOpenMillis / 4, easing = SearchCardCurve), initialScale = CenteredCardInitialScale) +
        fadeIn(tween(CenteredCardOpenMillis * 220 / 320, easing = LinearEasing))) togetherWith
        fadeOut(tween(CenteredCardOpenMillis), targetAlpha = .999f)
} + NavDisplay.popTransitionSpec { centeredCardPopTransition() } +
    NavDisplay.predictivePopTransitionSpec { centeredCardPopTransition() }

@Composable
internal fun rememberCenteredCardOpen(route: String, onOpen: (String) -> Unit): () -> Unit {
    val motion = LocalAlbumCardMotion.current
    return { motion?.requestCentered(route); onOpen(route) }
}

internal fun albumCardNavigationMotion(closingAsPage: () -> Boolean = { false }) = NavDisplay.transitionSpec {
    fadeIn(tween(AlbumCardEnterHostMillis), initialAlpha = .999f) togetherWith fadeOut(tween(AlbumCardEnterHostMillis), targetAlpha = .999f)
} + NavDisplay.popTransitionSpec {
    if (closingAsPage()) albumTabPagePopTransition()
    else fadeIn(tween(AlbumCardCloseMillis), initialAlpha = .999f) togetherWith
        fadeOut(tween(AlbumCardCloseMillis), targetAlpha = .999f)
} + albumPredictiveNavigationMotion()

private fun albumPredictiveNavigationMotion() = NavDisplay.predictivePopTransitionSpec {
    fadeIn(tween(AlbumCardCloseMillis), initialAlpha = .999f) togetherWith
        fadeOut(tween(AlbumCardCloseMillis), targetAlpha = .999f)
}

/** A scene can enter PostExit when another detail is pushed over it. Only a
 * real pop of this route may send its artwork back to the thumbnail. */
internal fun albumReturnsToOrigin(retainedInStack: Boolean, poppingThisRoute: Boolean): Boolean =
    !retainedInStack || poppingThisRoute

@Composable
internal fun AlbumCard(
    route: String, motion: AlbumCardMotion, top: Dp, navigation: GlasmioNavHeaderMotion,
    active: Boolean, canPull: () -> Boolean,
    closingAsPage: () -> Boolean = { false },
    retainedInStack: () -> Boolean = { true },
    detailListState: LazyListState? = null,
    fullBleedRecommendation: Boolean = false,
    content: @Composable () -> Unit,
) {
    // A cover-origin route supplies its own physical drag and predictive progress. An
    // ordinary album push must leave both axes and the exit animation to the nav host.
    val source = motion.source(route)
    if (source == null) {
        content()
        return
    }
    val visual = LocalNavAnimatedContentScope.current.transition
    val exitClock = visual.animateFloat(
        transitionSpec = { tween(AlbumCardCloseMillis, easing = LinearEasing) },
        label = "search-album-card-back",
    ) { if (it == EnterExitState.PostExit) 0f else 1f }
    val entrance = remember(route, motion) {
        Animatable(if (motion.canPlayEntrance(route)) 0f else 1f)
    }
    LaunchedEffect(route, motion) {
        // A tab change can dispose the scene while the first animation is suspended.
        // Consume the intent at presentation, not after its cancellable animation.
        val firstPresentation = motion.consumeEntrance(route)
        if (entrance.value >= 1f) return@LaunchedEffect
        if (!firstPresentation) {
            entrance.snapTo(1f)
            return@LaunchedEffect
        }
        // Give the first real frame to the tapped thumbnail, not to album layout,
        // palette calculation or the parent transition's already-advanced clock.
        withFrameNanos { }
        withFrameNanos { }
        entrance.animateTo(1f, tween(AlbumCardOpenMillis, easing = SearchCardCurve))
    }
    var verticalPull by remember(route) { mutableStateOf(false) }
    var directContact by remember(route) { mutableStateOf<AlbumDragContact?>(null) }
    var releasePivot by remember(route) { mutableFloatStateOf(0f) }
    val release = remember(route) { Animatable(0f) }
    LaunchedEffect(route, navigation, exitClock) {
        snapshotFlow {
            val f = navigation.frame.value
            if (f.fromEntryKey == route && f.operation == GlasmioNavigationOperation.Pop) {
                val tracked = if (f.phase == GlasmioNavigationPhase.Tracking)
                    directContact?.pull ?: (1f - exitClock.value).coerceIn(0f, 1f) else null
                f.phase to tracked
            } else GlasmioNavigationPhase.Idle to null
        }.collectLatest { (phase, tracked) ->
            when (phase) {
                GlasmioNavigationPhase.Tracking -> {
                    releasePivot = tracked ?: 0f
                    release.snapTo(0f)
                }
                GlasmioNavigationPhase.Canceling -> {
                    if ((directContact?.pull ?: releasePivot) > 0f) release.animateTo(1f, tween(170, easing = AlbumReleaseCurve))
                }
                GlasmioNavigationPhase.Settling -> Unit
                GlasmioNavigationPhase.Idle -> {
                    releasePivot = 0f
                    verticalPull = false
                    directContact = null
                    release.snapTo(0f)
                }
            }
        }
    }
    val dragFrame = remember(route, navigation, exitClock, release) {
        derivedStateOf {
            val f = navigation.frame.value
            if (f.fromEntryKey != route || f.operation != GlasmioNavigationOperation.Pop) null
            else when (f.phase) {
                GlasmioNavigationPhase.Tracking ->
                    AlbumDragStage(directContact?.pull ?: (1f - exitClock.value).coerceIn(0f, 1f), 0f, verticalPull, directContact)
                GlasmioNavigationPhase.Canceling ->
                    AlbumDragStage((directContact?.pull ?: releasePivot) * (1f - release.value), 0f, verticalPull, directContact?.scaled(1f - release.value))
                GlasmioNavigationPhase.Settling -> (directContact?.pull ?: releasePivot).takeIf { it > 0f }?.let { pivot ->
                    AlbumDragStage(pivot, albumCommittedReleaseProgress(exitClock.value, pivot), verticalPull, directContact)
                }
                GlasmioNavigationPhase.Idle -> null
            }
        }
    }
    val wholePageExit = androidx.compose.runtime.rememberUpdatedState(closingAsPage)
    val routeRetained = rememberUpdatedState(retainedInStack)
    val progress = remember(entrance, exitClock, dragFrame, navigation, route) {
        derivedStateOf {
            // Leave the bitmap in its detail slot; the navigation scene scales and fades all
            // its content together instead of detaching the image into a cover flight.
            if (wholePageExit.value()) return@derivedStateOf 1f
            val nav = navigation.frame.value
            val returningToOrigin = albumReturnsToOrigin(routeRetained.value(),
                nav.fromEntryKey == route && nav.operation == GlasmioNavigationOperation.Pop &&
                    nav.phase != GlasmioNavigationPhase.Idle)
            // During child pushes and returning from a child page, leave the
            // cover in its detail slot. The ordinary page navigation owns it.
            if (!returningToOrigin) return@derivedStateOf entrance.value
            val drag = dragFrame.value
            val t = if (drag == null) albumReturnProgress(exitClock.value)
                else albumAnchoredFlightProgress(drag.finish, albumDragPose(drag, 0f, 0f, 1f, true).scale)
            minOf(entrance.value, t)
        }
    }
    DisposableEffect(route, motion, progress) {
        motion.mount(route, progress)
        onDispose { motion.unmount(route, progress) }
    }
    val artwork = motion.artwork(route)
    DisposableEffect(route, motion, artwork) {
        motion.claimArtwork(route)
        onDispose { motion.releaseArtwork(route, artwork) }
    }
    val returning by remember(exitClock, progress, navigation, route, detailListState, routeRetained, wholePageExit) {
        derivedStateOf {
            if (detailListState == null) exitClock.value < .9995f && progress.value < .9995f
            else {
                val nav = navigation.frame.value
                !wholePageExit.value() && albumReturnsToOrigin(routeRetained.value(),
                    nav.fromEntryKey == route && nav.operation == GlasmioNavigationOperation.Pop &&
                        nav.phase != GlasmioNavigationPhase.Idle)
            }
        }
    }
    // Resolve in resting page coordinates once. A source relayout when the
    // underlying page becomes visible must not change direction mid-flight.
    val returnAnchor = remember(route, returning) {
        if (returning) artwork?.slotBounds ?: motion.localSource(route) ?: source
        else null
    }
    val sourceCorner = motion.sourceCorner(route)
    val density = LocalDensity.current
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1f else -1f
    // The AlbumCard is a full-window navigation entry, not a constrained child.
    // Read the measured Activity viewport before layout to avoid a nested
    // subcomposition on the first entry's critical frame.
    val maxWidth = phoneLandscapeViewportWidth()
    val fullViewportWidth = phoneLandscapeFullViewportWidth()
    val maxHeight = phoneLandscapeViewportHeight()
    Box(Modifier.fillMaxSize()) {
        val w = with(density) { fullViewportWidth.toPx() }
        val h = with(density) { maxHeight.toPx() }
        // A gesture only needs the settled boundary, not the entrance's
        // continuously changing scale. Do not recompose the page every frame.
        val entranceSettled by remember(entrance) { derivedStateOf { entrance.value >= .9995f } }
        val pullGesture = rememberAlbumPullDismiss(active && entranceSettled, w, h,
            with(density) { 56.dp.toPx() }, with(density) { 1000.dp.toPx() },
            canStart = { navigation.frame.value.phase == GlasmioNavigationPhase.Idle },
            canPull = canPull,
            onContact = { vertical, contact -> verticalPull = vertical; directContact = contact },
        )
        val dragPose = remember(dragFrame, w, h, direction, source) {
            derivedStateOf { albumDragPose(dragFrame.value, w, h, direction, true) }
        }
        val tabletLandscape = isTabletLandscapeLayout()
        val landscape = isPhoneLandscapeLayout() || tabletLandscape
        val playlist = isPlaylistDetailRoute(route)
        val sizeDp = if (playlist) playlistDetailCoverSize(maxWidth, maxHeight, landscape)
            else albumDetailCoverSize(maxWidth, maxHeight, landscape)
        val headerStart = if (playlist) playlistDetailCoverTop(landscape)
            else albumDetailHeaderStart(maxHeight, landscape, tabletLandscape)
        val topPx = with(density) { (top + headerStart).toPx() }
        val coverPx = with(density) { sizeDp.toPx() }
        val sides = phoneLandscapePageSides(AlbumInset)
        val coverStart = with(density) { sides.start.toPx() }
        val coverLeft = when {
            !landscape -> (w - coverPx) * .5f
            direction > 0f -> coverStart
            else -> w - coverStart - coverPx
        }
        val finalCover = if (fullBleedRecommendation) Rect(0f, 0f, w, if (landscape) h else w)
            else Rect(coverLeft, topPx, coverLeft + coverPx, topPx + coverPx)
        // Snapshot once when a pop begins (including a tracked gesture), before the
        // scene changes its viewport. No layoutInfo observation on ordinary scroll.
        // Canceling a drag keeps this pose until the page is settled again.
        val transitionCover = remember(route, returning, finalCover, detailListState) {
            if (fullBleedRecommendation || !returning || detailListState == null) finalCover
            else {
                val info = detailListState.layoutInfo
                val header = info.visibleItemsInfo.firstOrNull { it.index == 0 }
                // The landscape header row bottom-aligns artwork and metadata.
                val innerOffset = if (landscape && header != null)
                    (header.size - coverPx - (with(density) { 30.dp.roundToPx() + .5.dp.roundToPx() })).coerceAtLeast(0f)
                else 0f
                if (info.totalItemsCount == 0) finalCover
                else albumScrolledReturnCover(finalCover, header?.offset, info.viewportStartOffset, h, innerOffset)
            }
        }
        // If the detail header is entirely offscreen, the source never needs
        // a flying image. Return it before the underlying page is uncovered.
        // For visible artwork, hand it over on the last subpixel flight frame.
        val landed by remember(progress, returning, transitionCover) {
            derivedStateOf { returning && (transitionCover == null || progress.value <= .002f) }
        }
        if (detailListState != null && artwork != null) SideEffect {
            if (landed) motion.releaseArtwork(route, artwork)
            else if (!returning) motion.claimArtwork(route)
        }
        val frame = remember(source, finalCover, progress, sourceCorner, artwork, route) {
            AlbumCardFrame(progress, sourceCorner, albumPageTransform(source, finalCover, 0f).scale, artwork, route)
        }
        // The dim overlay helps the flying page separate from its source, but is
        // not part of the live page color the bottom controls should refract.
        val albumTransitionDim = remember(h, density) {
            with(density) {
                val end = (h - 124.dp.toPx()).coerceAtLeast(1f)
                val start = (end - 48.dp.toPx()).coerceAtLeast(0f)
                Brush.verticalGradient(listOf(Color.Black, Color.Transparent), startY = start, endY = end)
            }
        }
        Box(Modifier.matchParentSize().drawBehind {
            val t = progress.value
            val drag = dragFrame.value
            val opacity = if (drag != null) .17f * (drag.pull * 10f).coerceIn(0f, 1f) * (1f - drag.finish)
                else .12f * (t * 8f).coerceIn(0f, 1f) * ((1f - t) * 8f).coerceIn(0f, 1f)
            // A single gradient needs no full-screen intermediate buffer for alpha.
            if (opacity > 0f) drawRect(albumTransitionDim, alpha = opacity)
        })
        val menuShadow = remember {
            val material = NavigationGlassMaterial.RegularMedium
            NavigationDropShadowRenderer(renderScale = .5f, cacheBlurResult = true,
                shadowRadius = material.shadowRadius, shadowOffsetY = material.shadowOffsetY,
                shadowAlpha = material.lightShadowAlpha, useNativeProfile = true, nativeMaterial = material)
        }
        DisposableEffect(menuShadow) { onDispose { menuShadow.release() } }
        Box(Modifier.matchParentSize().then(pullGesture).drawWithContent {
            val pose = dragPose.value
            if (pose.shadow > 0f) {
                val t = progress.value.coerceIn(0f, 1f)
                val anchor = returnAnchor ?: motion.localSource(route) ?: source
                val contracted = anchor != null && t < .9995f
                val bounds = if (contracted && anchor != null) albumPageClip(anchor, w, h, t)
                    else Rect(0f, 0f, w, h)
                val radius = if (contracted) maxOf((25.dp * pose.corner * t).toPx(),
                    sourceCorner.toPx() * (1f - t) + 22.dp.toPx() * (4f * t * (1f - t)))
                    else (25.dp * pose.corner).toPx()
                val faceAlpha = if (contracted) ((t - .015f) / .55f).coerceIn(0f, 1f) else pose.alpha
                val topLeft = bounds.topLeft * pose.scale + pose.offset
                val bottomRight = bounds.bottomRight * pose.scale + pose.offset
                menuShadow.draw(this, RoundedCornerShape((radius * pose.scale).toDp()),
                    Rect(topLeft, bottomRight), pose.shadow * faceAlpha)
            }
            drawContent()
        }.graphicsLayer {
            val pose = dragPose.value
            transformOrigin = TransformOrigin(0f, 0f)
            translationX = pose.offset.x
            translationY = pose.offset.y
            scaleX = pose.scale
            scaleY = pose.scale
            shape = RoundedCornerShape(25.dp * pose.corner)
            clip = pose.corner > 0f
            alpha = pose.alpha
        }) {
        Box(Modifier.matchParentSize().graphicsLayer {
            val t = progress.value.coerceIn(0f, 1f)
            if (t < .9995f) {
                val viewport = albumPageClip(returnAnchor ?: motion.localSource(route) ?: source, w, h, t)
                val radius = sourceCorner.toPx() * (1f - t) + 22.dp.toPx() * (4f * t * (1f - t))
                shape = AlbumPageClipShape(viewport, radius)
                clip = true
                alpha = ((t - .015f) / .55f).coerceIn(0f, 1f)
            }
        }) {
            Box(Modifier.matchParentSize().graphicsLayer {
                val t = progress.value.coerceIn(0f, 1f)
                if (t < .9995f) {
                    val anchor = returnAnchor ?: motion.localSource(route) ?: source
                    transformOrigin = TransformOrigin(0f, 0f)
                    if (fullBleedRecommendation) {
                        // Map the full-bleed hero to the real card rectangle.
                        scaleX = anchor.width / finalCover.width + (1f - anchor.width / finalCover.width) * t
                        scaleY = anchor.height / finalCover.height + (1f - anchor.height / finalCover.height) * t
                        translationX = anchor.left * (1f - t)
                        translationY = anchor.top * (1f - t)
                    } else {
                        val transform = albumPageTransform(anchor, transitionCover ?: finalCover, t)
                        scaleX = transform.scale
                        scaleY = transform.scale
                        translationX = transform.offset.x
                        translationY = transform.offset.y
                    }
                }
            }) {
                CompositionLocalProvider(LocalAlbumCardProgress provides frame) { content() }
            }
        }
        }
        if (!fullBleedRecommendation && artwork != null && transitionCover != null) {
            val targetCenter = transitionCover.center.x
            val targetTop = transitionCover.top
            val flight = remember(route, progress, source, sourceCorner, returnAnchor, sizeDp, targetCenter, targetTop, artwork, dragPose) {
                AlbumCoverFlight(route, progress, source, sourceCorner, returnAnchor, sizeDp, targetCenter, targetTop, artwork, dragPose)
            }
            DisposableEffect(flight) {
                motion.mountFlight(route, flight)
                onDispose { motion.unmountFlight(route, flight) }
            }
        }
    }
}

/** Render above both navigation scenes so their exit visibility, clipping and
 * retained layers cannot fade or discard the flying image before it lands. */
@Composable
internal fun AlbumCoverFlights(motion: AlbumCardMotion, modifier: Modifier = Modifier) {
    Box(modifier) {
        motion.artworkFlights().forEach { flight ->
            androidx.compose.runtime.key(flight.route) {
                val flying by remember(flight.progress) {
                    derivedStateOf { flight.progress.value < .9995f }
                }
                if (flying && flight.artwork.belongsTo(flight.route)) {
                    fun bounds(width: Float, height: Float): Rect {
                        val origin = motion.localSource(flight.route) ?: flight.source
                        val anchor = flight.returnAnchor ?: origin
                        val left = flight.coverCenterX - width * .5f
                        val target = Rect(left, flight.coverTop, left + width, flight.coverTop + height)
                        return albumCoverFlightBounds(anchor, target, flight.progress.value, returning = flight.returnAnchor != null)
                    }
                    fun corner(width: Float): Dp {
                        val scale = bounds(width, width).width / width.coerceAtLeast(1f) * flight.dragPose.value.scale
                        return albumCoverCornerDp(flight.sourceCorner, AlbumDetailCoverRadius, flight.progress.value) /
                            scale.coerceAtLeast(.001f)
                    }
                    val finish = Modifier.albumArtworkFinish(
                        dark = flight.artwork.detailDark,
                        strength = { flight.progress.value.coerceIn(0f, 1f) },
                        outline = { lerp(artworkOutlineColor(flight.artwork.sourceDark),
                            artworkOutlineColor(flight.artwork.detailDark), flight.progress.value.coerceIn(0f, 1f)) },
                        corner = { width -> corner(width).toPx() },
                    )
                    // Transform the decoration with the single travelling image. Only the
                    // image is clipped, not the shadow around it.
                    Box(Modifier.align(Alignment.TopStart).width(flight.size).aspectRatio(1f)
                        .graphicsLayer {
                            val pose = bounds(size.width, size.height)
                            val gesturePose = flight.dragPose.value
                            transformOrigin = TransformOrigin(0f, 0f)
                            scaleX = pose.width / size.width.coerceAtLeast(1f) * gesturePose.scale
                            scaleY = pose.height / size.height.coerceAtLeast(1f) * gesturePose.scale
                            if (flight.artwork.generatedPlaylist) {
                                // The generated image becomes the full-bleed title/gradient,
                                // rather than landing as a second, square artwork.
                                alpha = (1f - flight.progress.value / .78f).coerceIn(0f, 1f)
                            }
                            translationX = pose.left * gesturePose.scale + gesturePose.offset.x
                            translationY = pose.top * gesturePose.scale + gesturePose.offset.y
                        }.then(finish)) {
                        flight.artwork.content(Modifier.matchParentSize().graphicsLayer {
                            shape = RoundedCornerShape(corner(size.width))
                            clip = true
                        }, null)
                    }
                }
            }
        }
    }
}

@Composable
internal fun albumCardArtworkReady(): State<Float>? = LocalAlbumCardProgress.current?.progress

@Composable
internal fun Modifier.albumCardArtwork(): Modifier {
    val frame = LocalAlbumCardProgress.current
    return graphicsLayer {
        val t = frame?.progress?.value?.coerceIn(0f, 1f) ?: 1f
        val start = frame?.startScale ?: 1f
        val pageScale = (start + (1f - start) * t).coerceAtLeast(.001f)
        val radius = albumCoverCornerDp(frame?.sourceCorner ?: AlbumDetailCoverRadius, AlbumDetailCoverRadius, t)
        shape = RoundedCornerShape(radius / pageScale)
        clip = true
    }
}

/** The same page clock drives chrome on push, pop, and an interrupted gesture. */
internal fun albumChromeProgress(clock: Float, opening: Boolean): Float =
    clock.coerceIn(0f, 1f).let { if (opening) it else 1f - it }

@Composable
internal fun AlbumDetailCover(bitmap: Bitmap?, dark: Boolean, fallback: (@Composable (Modifier) -> Unit)? = null) {
    val frame = LocalAlbumCardProgress.current
    val artwork = frame?.artwork
    if (frame != null && artwork != null) {
        SideEffect {
            if (bitmap != null) artwork.detailBitmap = bitmap
            artwork.detailDark = dark
        }
        val settled by remember(frame.progress) { derivedStateOf { frame.progress.value >= .9995f } }
        if (settled && artwork.belongsTo(frame.ownerRoute)) artwork.content(Modifier.fillMaxSize(), null)
    } else {
        val image = remember(bitmap) { bitmap?.asImageBitmap() }
        if (image != null) Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else if (fallback != null) fallback(Modifier.fillMaxSize())
        else Image(painterResource(R.drawable.artwork_placeholder), null, Modifier.fillMaxSize())
    }
}
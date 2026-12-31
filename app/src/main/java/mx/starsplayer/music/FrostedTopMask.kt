package mx.starsplayer.music

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.MutableFloatState
import kotlinx.coroutines.delay
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.glass.render.drawPlainBackdrop
import io.github.neoruaa.glasmio.glass.render.effects.blur

import mx.starsplayer.music.ui.theme.StarsGlass

internal fun itemOverlapsTopMask(itemTop: Int, itemHeight: Int, maskBottom: Int): Boolean =
    itemHeight > 0 && itemTop + itemHeight > 0 && maskBottom - itemTop > 1

internal fun ScrollableState.hasContentBehindTopMask(
    maskBottom: Int, excludedKey: Any, renderedShiftPx: Int = 0,
): Boolean = when (this) {
    is LazyListState -> layoutInfo.let { info ->
        info.visibleItemsInfo.any {
            it.key != excludedKey && itemOverlapsTopMask(it.offset - info.viewportStartOffset + renderedShiftPx, it.size, maskBottom)
        }
    }
    is LazyGridState -> layoutInfo.let { info ->
        info.visibleItemsInfo.any {
            it.key != excludedKey && itemOverlapsTopMask(it.offset.y - info.viewportStartOffset + renderedShiftPx, it.size.height, maskBottom)
        }
    }
    else -> false
}

internal fun statusBarMaskTail(statusBarHeight: Dp): Dp =
    if (statusBarHeight > 0.dp) (statusBarHeight * .32f).coerceIn(7.dp, 14.dp) else 0.dp

internal fun statusBarMaskFadeDistance(statusBarHeight: Dp): Dp =
    statusBarHeight * .22f + statusBarMaskTail(statusBarHeight)

@Composable
internal fun rememberTopMaskPresence(visible: Boolean): androidx.compose.runtime.State<Float> =
    animateFloatAsState(if (visible) 1f else 0f,
        tween(if (visible) 155 else 165), label = "Top glass presence")

@Composable
internal fun LandscapeTitleDivider(backdrop: Backdrop, top: Dp, ground: Color, opacity: androidx.compose.runtime.State<Float>) {
    FrostedTopMask(
        backdrop, top + PhoneLandscapeHomeToolbarTop + TopChromeControlHeight, ground,
        modifier = Modifier.graphicsLayer { alpha = opacity.value },
        dividerOwnsStatusBar = false, touchOpacity = { opacity.value },
    )
}

internal fun confirmedSearchMaskVisible(
    confirmed: Boolean, hasResults: Boolean, physicalOverlap: Boolean, index: Int, offsetPx: Int,
): Boolean = confirmed && hasResults && (physicalOverlap || index > 0 || offsetPx > 1)

internal fun pageGradientMotionActive(scrolled: Boolean, pullPx: Float, minimumPullPx: Float): Boolean =
    scrolled || (pullPx.isFinite() && pullPx < -minimumPullPx)

internal class PageGradientMotion(val pull: MutableFloatState, val presence: State<Float>)

/** Show on displaced content or upward edge pull, not merely on entering a route. */
@Composable
internal fun rememberPageGradientMotion(
    state: ScrollableState,
    scene: Any,
    showOverride: Boolean? = null,
): PageGradientMotion {
    val pull = remember(state, scene) { mutableFloatStateOf(0f) }
    val minimumPull = with(LocalDensity.current) { 5.dp.toPx() }
    val pulling by remember(pull, minimumPull) {
        derivedStateOf { pageGradientMotionActive(false, pull.floatValue, minimumPull) }
    }
    var edgeReleasing by remember(pull) { mutableStateOf(false) }
    LaunchedEffect(pull, pulling) {
        if (pulling) edgeReleasing = true
        else if (edgeReleasing) {
            // Respect the visible tail of the edge spring after gesture release.
            delay(260)
            edgeReleasing = false
        }
    }
    val showing = showOverride ?: (state.canScrollBackward || pulling || edgeReleasing)
    val presence = remember(pull) { Animatable(0f) }
    LaunchedEffect(presence, showing) {
        presence.animateTo(if (showing) 1f else 0f, tween(if (showing) 165 else 175))
    }
    val opacity = presence.asState()
    return remember(pull, opacity) { PageGradientMotion(pull, opacity) }

}

internal fun artistTitleTriggersStatusMask(titleTopPx: Int?, statusHeightPx: Int, titleHasPassed: Boolean): Boolean =
    statusHeightPx > 0 && (titleHasPassed || (titleTopPx != null && titleTopPx < statusHeightPx))

/** Track status mask inputs by visible scene, not by retained route name alone. */
internal class StatusBarMaskOwners {
    private val dividers = mutableStateMapOf<Any, String>()
    private val artistTitles = mutableStateMapOf<ScrollableState, State<Boolean>>()
    private val paintedGrounds = mutableStateMapOf<ScrollableState, State<Color>>()

    fun trackPaintedGround(page: ScrollableState, ground: State<Color>) { paintedGrounds[page] = ground }
    fun untrackPaintedGround(page: ScrollableState, ground: State<Color>) {
        if (paintedGrounds[page] === ground) paintedGrounds.remove(page)
    }
    fun paintedGroundState(page: ScrollableState): State<Color>? = paintedGrounds[page]
    fun paintedGround(page: ScrollableState): Color? = paintedGroundState(page)?.value

    fun trackArtistTitle(page: ScrollableState, reached: State<Boolean>) { artistTitles[page] = reached }
    fun untrackArtistTitle(page: ScrollableState, reached: State<Boolean>) {
        if (artistTitles[page] === reached) artistTitles.remove(page)
    }
    fun artistTitleReached(page: ScrollableState): Boolean = artistTitles[page]?.value == true

    fun add(token: Any, route: String) { dividers[token] = route }
    fun remove(token: Any) { dividers.remove(token) }
    fun hasVisibleDivider(route: String, inMotion: (String) -> Boolean = { false }): Boolean =
        dividers.values.any { it == route || inMotion(it) }
}

internal val LocalStatusBarMaskOwners = compositionLocalOf<StatusBarMaskOwners?> { null }
internal val LocalStatusBarMaskRoute = compositionLocalOf<String?> { null }

/** Read the palette from the renderer that actually paints the active page. */
@Composable
internal fun RegisterStatusBarMaskGround(page: ScrollableState, ground: State<Color>) {
    val owners = LocalStatusBarMaskOwners.current
    DisposableEffect(owners, page, ground) {
        owners?.trackPaintedGround(page, ground)
        onDispose { owners?.untrackPaintedGround(page, ground) }
    }
}

/** Classic full-width frosted backdrop; no lens, button highlight or shadow. */
@Composable
internal fun FrostedTopMask(
    backdrop: Backdrop,
    height: Dp,
    ground: Color,
    modifier: Modifier = Modifier,
    fadesAtBottom: Boolean = false,
    fadeHeight: Dp = height,
    statusProtectionHeight: Dp = 0.dp,
    blendBelowStatusBar: Dp = 0.dp,
    dividerInsetPx: (() -> Float)? = null,
    dividerOpacity: () -> Float = { 1f },
    dividerOwnsStatusBar: Boolean = !fadesAtBottom,
    protectionTone: Color? = null,
    gradualGradient: Boolean = false,
    paintedGround: State<Color>? = null,
    protectionToneState: State<Color>? = null,
    transparentFrost: Boolean = false,
    frostRadiusOverride: Dp? = null,
    touchOpacity: () -> Float = { 1f },
) {
    val ownsStatusBar = dividerOwnsStatusBar && !fadesAtBottom && blendBelowStatusBar > 0.dp
    val owners = LocalStatusBarMaskOwners.current
    val route = LocalStatusBarMaskRoute.current
    if (ownsStatusBar && owners != null && route != null) {
        DisposableEffect(owners, route) {
            val token = Any()
            owners.add(token, route)
            onDispose { owners.remove(token) }
        }
    }
    // A divider is a complete status-bar surface. The fade-in cutout only belongs
    // to non-divider masks that coexist with the app-level gradient.
    // A classic divider uses one continuous, sufficiently tinted frosted plane
    // from the physical top edge. An extra status-band render effect would
    // split the material and add an unnecessary offscreen pass.
    val protectionHeight = if (ownsStatusBar || transparentFrost) 0.dp else statusProtectionHeight
    // A visible title/header frost covers the existing content fade, including the status band.
    val blendHeight = 0.dp
    val usesBackdrop = GlasmioTheme.appearance.usesBackdrop
    val darkStatus = GlasmioTheme.colors.isDark
    val separator = (if (darkStatus) Color.White else Color.Black).copy(alpha = StarsGlass.headerDividerOpacity)
    val density = LocalDensity.current
    val protectionStartPx = with(density) { (protectionHeight * .78f).toPx() }
    val protectionEndPx = with(density) { (protectionHeight + statusBarMaskTail(protectionHeight)).toPx() }
    val liveGround = rememberUpdatedState(ground)
    val liveTone = rememberUpdatedState(protectionTone)
    val readGround = remember(paintedGround) { { paintedGround?.value ?: liveGround.value } }
    val readTone = remember(protectionToneState, darkStatus) {
        { protectionToneState?.value ?: liveTone.value ?: if (darkStatus) Color.Black else Color.White }
    }
    val protection = if (protectionHeight > 0.dp && usesBackdrop) {
        rememberStatusBarContrastEffectProvider(protectionStartPx, protectionEndPx, darkStatus, readTone)
    } else null
    val contrast = when {
        protectionHeight <= 0.dp -> Modifier
        protection != null -> Modifier.graphicsLayer { renderEffect = protection() }
        else -> Modifier.drawWithCache {
            val tone = readTone()
            val band = Brush.verticalGradient(
                colors = listOf(tone.copy(alpha = .52f), Color.Transparent),
                startY = protectionStartPx, endY = protectionEndPx.coerceAtLeast(protectionStartPx + 1f),
            )
            onDrawWithContent {
                drawContent()
                drawRect(band)
            }
        }
    }
    val frost = remember(backdrop, usesBackdrop, fadesAtBottom, readGround, transparentFrost, frostRadiusOverride) {
        val radius = frostRadiusOverride ?: if (fadesAtBottom) StarsGlass.gradientFrost else StarsGlass.headerFrost
        val tint = if (fadesAtBottom) StarsGlass.gradientTint else StarsGlass.headerTint
        if (usesBackdrop) Modifier.drawPlainBackdrop(
            backdrop = backdrop,
            shape = { RectangleShape },
            samplingScale = { _, _ -> StarsGlass.headerFrostSampling },
            effects = {
                // A status-only mask starts at the physical screen edge. Clamp the
                // captured top pixel rather than blurring with transparent padding
                // outside the screen. Its bottom already feathers out.
                padding = if (transparentFrost) 0f else radius.toPx()
                blur(radius.toPx())
            },
            // Fill only missing samples at the physical screen edge. Captured blur draws over
            // this base, so artwork colors remain visible but sharp text cannot bleed through.
            onDrawBehind = if (transparentFrost) null else ({ drawRect(readGround()) }),
            onDrawSurface = if (transparentFrost) null else ({ drawRect(readGround(), alpha = tint) }),
        ) else if (transparentFrost) Modifier else Modifier.drawWithCache {
            onDrawBehind { drawRect(readGround(), alpha = if (fadesAtBottom) .27f else .58f) }
        }
    }
    val edge = remember(fadesAtBottom, fadeHeight, gradualGradient, dividerInsetPx, dividerOpacity, separator) {
        if (fadesAtBottom) Modifier
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithCache {
                // Clamp the shared fade for unusually short overlays, without moving their bottom edge.
                val ramp = fadeHeight.toPx().coerceIn(1f, size.height.coerceAtLeast(1f))
                val startY = (size.height - ramp).coerceAtLeast(0f)
                val endY = size.height.coerceAtLeast(1f)
                val mask = if (gradualGradient) Brush.verticalGradient(
                    0f to Color.Black, .24f to Color.Black.copy(alpha = .91f),
                    .54f to Color.Black.copy(alpha = .64f), .79f to Color.Black.copy(alpha = .33f),
                    1f to Color.Transparent, startY = startY, endY = endY,
                ) else Brush.verticalGradient(
                    0f to Color.Black, .12f to Color.Black.copy(alpha = .92f),
                    .34f to Color.Black.copy(alpha = .65f), .64f to Color.Black.copy(alpha = .24f),
                    .86f to Color.Black.copy(alpha = .045f), 1f to Color.Transparent,
                    startY = (size.height - ramp).coerceAtLeast(0f), endY = size.height.coerceAtLeast(1f),
                )
                onDrawWithContent {
                    drawContent()
                    drawRect(mask, blendMode = BlendMode.DstIn)
                }
            }
        else Modifier.drawWithCache {
            val line = 1f // one physical pixel, independent of display density
            onDrawWithContent {
                val edgeY = (size.height - (dividerInsetPx?.invoke() ?: 0f)).coerceIn(0f, size.height)
                if (edgeY >= line) {
                    clipRect(bottom = edgeY) { this@onDrawWithContent.drawContent() }
                    val opacity = dividerOpacity().coerceIn(0f, 1f)
                    if (opacity > 0f) drawRect(separator.copy(alpha = separator.alpha * opacity),
                        topLeft = Offset(0f, kotlin.math.floor(edgeY) - line), size = Size(size.width, line))
                }
            }
        }
    }
    val topBlend = if (blendHeight <= 0.dp) Modifier else Modifier
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithCache {
            val start = (blendHeight * .78f).toPx()
            val end = (blendHeight + statusBarMaskTail(blendHeight)).toPx()
            val fadeIn = Brush.verticalGradient(
                colors = listOf(Color.Transparent, Color.Black), startY = start, endY = end.coerceAtLeast(start + 1f),
            )
            onDrawWithContent {
                drawContent()
                drawRect(fadeIn, blendMode = BlendMode.DstIn)
            }
        }
    val fadeHeightPx = with(density) { fadeHeight.toPx() }
    // This is the actual painted header, not a transparent full-screen hit box.
    // The app-level status-only gradient is deliberately not an input surface.
    val tapGuard = if (transparentFrost) Modifier else Modifier.frostedTopMaskTapGuard(
        opacity = touchOpacity,
        visibleBottom = { bounds ->
            topMaskTouchBottom(bounds.height.toFloat(), dividerInsetPx?.invoke() ?: 0f,
                if (fadesAtBottom) fadeHeightPx else null, gradualGradient)
        },
    )
    Box(modifier.fillMaxWidth().height(height).clipToBounds().then(tapGuard)
        .then(topBlend).then(edge).then(contrast).then(frost))
}


/** Keep the hit target inside the same clipped/feathered area as the drawn glass. */
internal fun topMaskTouchBottom(height: Float, dividerInset: Float, fadeHeight: Float?, gradual: Boolean): Float {
    val h = height.coerceAtLeast(0f)
    if (fadeHeight == null) return (h - dividerInset.coerceAtLeast(0f)).coerceIn(0f, h)
    // The last few percent of a feathered gradient are effectively transparent.
    val tail = if (gradual) .032f else .14f
    return (h - fadeHeight.coerceIn(0f, h) * tail).coerceAtLeast(0f)
}

internal fun topMaskBlocksPress(opacity: Float, y: Float, bottom: Float): Boolean =
    opacity > .005f && y >= 0f && y < bottom

/**
 * Sibling sharing lets a scrollable under the frosted header still see a drag.
 * Consume only the opening/closing button transitions at Initial pass, before
 * the hidden row's tap/long-press detector can arm. Position changes and wheel
 * events are untouched, so a list can continue scrolling from under its header.
 * The toolbar controls are later siblings above this mask and remain interactive.
 */
internal fun Modifier.frostedTopMaskTapGuard(
    opacity: () -> Float,
    visibleBottom: (IntSize) -> Float,
): Modifier = then(FrostedTopTapGuardElement(opacity, visibleBottom))

private data class FrostedTopTapGuardElement(
    val opacity: () -> Float,
    val visibleBottom: (IntSize) -> Float,
) : ModifierNodeElement<FrostedTopTapGuardNode>() {
    override fun create() = FrostedTopTapGuardNode(opacity, visibleBottom)
    override fun update(node: FrostedTopTapGuardNode) {
        node.opacity = opacity
        node.visibleBottom = visibleBottom
    }
    override fun InspectorInfo.inspectableProperties() { name = "frostedTopMaskTapGuard" }
}

private class FrostedTopTapGuardNode(
    var opacity: () -> Float,
    var visibleBottom: (IntSize) -> Float,
) : Modifier.Node(), PointerInputModifierNode {
    private data class BlockedPress(val start: Offset, var moved: Boolean = false)
    private val blocked = HashMap<PointerId, BlockedPress>()
    override fun sharePointerInputWithSiblings() = true

    override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) {
        if (pass != PointerEventPass.Initial) return
        for (change in pointerEvent.changes) {
            if (change.changedToDownIgnoreConsumed() &&
                change.position.x >= 0f && change.position.x < bounds.width &&
                topMaskBlocksPress(opacity(), change.position.y, visibleBottom(bounds))) {
                blocked[change.id] = BlockedPress(change.position)
                change.consume()
            } else {
                val press = blocked[change.id] ?: continue
                if ((change.position - press.start).getDistance() > 1f) press.moved = true
                if (change.changedToUpIgnoreConsumed()) {
                    blocked.remove(change.id)
                    // Do not cancel the lower scrollable's drag end/fling.
                    if (!press.moved) change.consume()
                }
            }
        }
    }

    override fun onCancelPointerInput() { blocked.clear() }
}

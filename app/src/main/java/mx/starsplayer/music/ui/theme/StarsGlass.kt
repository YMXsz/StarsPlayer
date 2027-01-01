package mx.starsplayer.music.ui.theme

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemBars
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import mx.starsplayer.music.ContextPreviewKind
import mx.starsplayer.music.ContextMenuPreview
import mx.starsplayer.music.ContextPreviewUnderlay
import mx.starsplayer.music.contextualPreviewPlacement
import mx.starsplayer.music.contextPreviewWidth
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import mx.starsplayer.music.FirmSongMenuBounce
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import io.github.neoruaa.glasmio.core.LocalGlassColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import io.github.neoruaa.glasmio.core.GlassAppearance
import io.github.neoruaa.glasmio.glass.GlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.GlasmioMenuAnchorState
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.LayerBackdrop
import io.github.neoruaa.glasmio.ui.GlasmioMenu
import io.github.neoruaa.glasmio.ui.GlasmioMenuViewport
import io.github.neoruaa.glasmio.ui.menuContentScroll
import mx.starsplayer.music.isPhoneLandscapeLayout
import mx.starsplayer.music.scrollbar.GlasmioVerticalScrollBar

/** App-wide Glasmio defaults. Choose a surface role, not a new material at the call site. */
internal object StarsGlass {
    val appearance = GlassAppearance()
    // Cover-tinted pages already resolve the entire page's brightness. All glass
    // roles use that shared result rather than reclassifying each patch of artwork.
    val pagePaletteAppearance = appearance.copy(adaptiveColorScheme = false)
    val controlStyle = GlassSurfaceStyle.Navigation
    const val actionMorphMillis = mx.starsplayer.music.PairedPageMotionMillis
    const val songMenuMaxTextLines = 3
    const val actionSwell = .155f
    val toolbarActionGap = 10.dp
    val actionTransitionBlur = 3.2.dp
    const val actionAccentFill = .96f

    // Full-width frost has no lens edge; a lifted row is an actual refractive surface.
    // Classic full-width frosted navigation plane, without edge refraction.
    val headerFrost = 18.dp
    val gradientFrost = 7.dp
    const val headerFrostSampling = .72f
    const val headerTint = .56f
    const val gradientTint = .10f
    const val headerDividerOpacity = .12f
    val liftedRowFrost = 22.dp
    const val liftedRowSampling = .4f
    val liftedRowPadding = 16.dp
    val liftedRowLensHeight = 14.dp
    val liftedRowLensAmount = 8.dp
}

/** The line follows the menu's resolved ink, blending into the sampled glass instead of painting white. */
@Composable
internal fun StarsMenuDivider(inset: Dp) {
    val tint = LocalGlassColors.current.content.copy(alpha = .15f)
    Box(Modifier.fillMaxWidth().padding(horizontal = inset).height(0.5.dp).drawBehind {
        val y = size.height * .5f
        drawLine(tint, Offset(0f, y), Offset(size.width, y), strokeWidth = maxOf(1f, .5.dp.toPx()))
    })
}

internal val StarsMenuMinWidth = 194.dp
internal val StarsMenuMaxWidth = 260.dp
// The menu surface has a 34dp corner radius and 10dp content inset.
// Keep both ends of the thumb track on the straight trailing edge.
internal val StarsMenuScrollTrackPadding = PaddingValues(vertical = 24.dp)
internal const val StarsMenuFullRows = 8
private val StarsMenuContinuationBefore = 10.dp
private val StarsMenuContinuationAfter = 4.dp
private val StarsMenuContinuationStroke = 0.5.dp
internal val StarsMenuContinuationPreview =
    StarsMenuContinuationBefore + StarsMenuContinuationStroke + StarsMenuContinuationAfter / 2

/** At rest, the leading gap and the line fit; only half the following gap fits. */
@Composable
internal fun StarsMenuContinuation() {
    androidx.compose.foundation.layout.Spacer(Modifier.height(StarsMenuContinuationBefore))
    StarsMenuDivider(10.dp)
    androidx.compose.foundation.layout.Spacer(Modifier.height(StarsMenuContinuationAfter))
}

internal fun starsMenuWidth(width: Dp): Dp = width.coerceIn(StarsMenuMinWidth, StarsMenuMaxWidth)

internal fun starsMenuHeight(itemCount: Int, requested: Dp, preview: Dp,
    trailingAllowance: Dp = StarsMenuContinuationPreview): Dp =
    if (itemCount > StarsMenuFullRows) minOf(requested, preview + trailingAllowance) else requested

internal val LocalStarsMenuOwnsScroll = compositionLocalOf { false }

/** Menu variants keep their portrait scroll policy. The landscape host owns the single scroll. */
@Composable
internal fun Modifier.starsMenuContentScroll(state: ScrollState, allowScrolling: Boolean = true): Modifier =
    if (LocalStarsMenuOwnsScroll.current) this else menuContentScroll(state, allowScrolling)

/** All anchored menus share the same Glasmio material, refraction, and source morph.
 * Call sites specify only contents and the geometry/gestures of their available space.
 */
@Composable
internal fun StarsGlassMenu(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    itemCount: Int,
    backdrop: Backdrop,
    menuWidth: Dp = 238.dp,
    heightOverride: Dp? = null,
    previewHeight: Dp? = null,
    contentOwnsScroll: Boolean = false,
    menuAnchorState: GlasmioMenuAnchorState? = null,
    forceAboveAnchor: Boolean = false,
    forceBelowAnchor: Boolean = false,
    alignToAnchorStart: Boolean = false,
    adjacentAnchorGap: Dp? = null,
    animationOriginInWindow: Offset? = null,
    morphFromAnchor: Boolean = true,
    keepAnchorVisible: Boolean = false,
    anchorEnabled: Boolean = true,
    hideMenuSurface: Boolean = false,
    allowNativeOutsideDrag: Boolean = false,
    elasticOffsetY: (() -> Float)? = null,
    externalAnchorBounds: Rect? = null,
    targetRightInWindowPx: Int? = null,
    onMenuBoundsChanged: ((Rect) -> Unit)? = null,
    onClosed: (() -> Unit)? = null,
    previewTrailingAllowance: Dp = StarsMenuContinuationPreview,
    onElasticPull: (Float) -> Unit = {},
    overlayContent: @Composable androidx.compose.foundation.layout.BoxScope.(() -> Float) -> Unit = {},
    contextPreview: ContextMenuPreview? = null,
    anchor: @Composable (() -> Unit) -> Unit = {},
    closeForHandoff: Boolean = false,
    content: @Composable ColumnScope.(LayerBackdrop, close: () -> Unit) -> Unit,
) {
    val phoneLandscape = isPhoneLandscapeLayout()
    val fontScale = LocalDensity.current.fontScale
    val nominalRow = maxOf(38f, 17f * fontScale + 12f).dp
    val countCap = previewHeight ?: (20.dp + nominalRow * StarsMenuFullRows)
    val requestedHeight = heightOverride ?: (20.dp + 44.dp * itemCount)
    val cappedHeight = starsMenuHeight(itemCount, requestedHeight, countCap, previewTrailingAllowance)
    val density = LocalDensity.current
    val window = LocalWindowInfo.current.containerSize
    val direction = LocalLayoutDirection.current
    val systemBars = WindowInsets.systemBars
    val previewPlacement = if (contextPreview != null) {
        val safe = if (phoneLandscape) Rect(0f, 0f, window.width.toFloat(), window.height.toFloat()) else Rect(
            systemBars.getLeft(density, direction).toFloat(), systemBars.getTop(density).toFloat(),
            (window.width - systemBars.getRight(density, direction)).toFloat(),
            (window.height - systemBars.getBottom(density)).toFloat())
        val menuWidthPx = with(density) { starsMenuWidth(menuWidth).toPx() }
        val width = contextPreviewWidth(contextPreview, menuWidthPx, safe.width)
        remember(contextPreview, safe, density, menuWidth, width) {
            with(density) {
                contextualPreviewPlacement(contextPreview.original, safe, width, 100.dp.toPx(),
                    starsMenuWidth(menuWidth).toPx(), cappedHeight.toPx(), 12.dp.toPx(), 12.dp.toPx(),
                    alignMenuRight = contextPreview.pinnedAlbumRoute != null)
            }
        }
    } else null
    val miniContext = contextPreview?.takeIf { it.kind == ContextPreviewKind.Mini }
    val miniMenuOpacity = if (miniContext != null) {
        val dragging = miniContext.source.dragging
        animateFloatAsState(if (dragging) 0f else 1f,
            tween(if (dragging) 120 else 320, delayMillis = if (dragging) 0 else 90),
            label = "miniContextMenuReturn")
    } else null
    val contextBounds = previewPlacement?.let { Rect(it.menuLeft, it.card.top, it.menuLeft + with(density) { starsMenuWidth(menuWidth).toPx() }, it.card.bottom) }
    GlasmioMenu(
        expanded = expanded, onExpandedChange = onExpandedChange, itemCount = itemCount,
        backdrop = backdrop, menuWidth = starsMenuWidth(menuWidth),
        heightOverride = previewPlacement?.let { with(density) { it.menuHeight.toDp() } } ?: cappedHeight,
        viewportPolicy = if (phoneLandscape) GlasmioMenuViewport.FullWindow else GlasmioMenuViewport.SystemBars,
        menuAnchorState = if (contextPreview == null) menuAnchorState else null, externalAnchorBounds = contextBounds ?: externalAnchorBounds ?: menuAnchorState?.bounds,
        forceAboveAnchor = forceAboveAnchor && contextPreview == null, forceBelowAnchor = forceBelowAnchor || contextPreview != null,
        alignToAnchorStart = alignToAnchorStart || contextPreview != null, adjacentAnchorGap = if (contextPreview != null) 12.dp else adjacentAnchorGap,
        animationOriginInWindow = contextPreview?.original?.center ?: animationOriginInWindow,
        keepAnchorVisible = keepAnchorVisible, anchorEnabled = anchorEnabled, hideMenuSurface = hideMenuSurface || (miniContext == null && contextPreview?.source?.dragging == true),
        menuSurfaceOpacity = miniMenuOpacity?.let { state -> { state.value } },
        allowNativeOutsideDrag = allowNativeOutsideDrag, elasticOffsetY = elasticOffsetY,
        fullScreen = true, inWindow = true, freezeAnchorWhileOpen = true, morphFromAnchor = morphFromAnchor && contextPreview == null,
        targetRightInWindowPx = targetRightInWindowPx, onMenuBoundsChanged = onMenuBoundsChanged, onClosed = onClosed,
        closeForHandoff = closeForHandoff,
        overlayContent = overlayContent,
        underlayContent = { progress ->
            if (contextPreview != null && previewPlacement != null)
                ContextPreviewUnderlay(contextPreview, previewPlacement.card, progress, expanded) { onExpandedChange(false) }
        },
        anchor = anchor,
        content = { panel, close ->
            // Every menu has one scroll owner and the same elastic bounds.
            val state = rememberScrollState()
            var pull by remember { mutableFloatStateOf(0f) }
            val overflow = state.maxValue in 1 until Int.MAX_VALUE
            CompositionLocalProvider(LocalStarsMenuOwnsScroll provides true) {
                Box(Modifier.fillMaxWidth()) {
                    FirmSongMenuBounce(
                        enabled = expanded && overflow,
                        onPull = { pull = it; onElasticPull(it) },
                    ) {
                        Column(Modifier.fillMaxWidth().menuContentScroll(state)) {
                            content(panel, close)
                        }
                    }
                    if (expanded && overflow) {
                        Box(Modifier.matchParentSize()) {
                            GlasmioVerticalScrollBar(
                                state, Modifier.align(Alignment.CenterEnd).offset(x = 7.dp),
                                trackPadding = StarsMenuScrollTrackPadding,
                                contentEdgePullPx = pull,
                            )
                        }
                    }
                }
            }
        },
    )
}

@Composable
internal fun starsOverlappingMenuWidth(parentWidth: Dp): Dp {
    val windowWidth = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    return starsMenuWidth((parentWidth + 8.dp).coerceAtMost((windowWidth - 24.dp).coerceAtLeast(parentWidth)))
}

@Composable
internal fun StarsOverlappingMenu(
    expanded: Boolean, onExpandedChange: (Boolean) -> Unit, itemCount: Int, backdrop: Backdrop,
    menuWidth: Dp, heightOverride: Dp, menuAnchorState: GlasmioMenuAnchorState,
    targetRightInWindowPx: Int?, previewHeight: Dp? = null, onClosed: (() -> Unit)? = null,
    content: @Composable ColumnScope.(LayerBackdrop, close: () -> Unit) -> Unit,
) {
    StarsGlassMenu(expanded, onExpandedChange, itemCount, backdrop, menuWidth,
        heightOverride = heightOverride, previewHeight = previewHeight, menuAnchorState = menuAnchorState,
        targetRightInWindowPx = targetRightInWindowPx, onClosed = onClosed, content = content)
}
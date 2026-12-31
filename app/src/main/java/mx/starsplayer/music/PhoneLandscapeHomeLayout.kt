package mx.starsplayer.music

import androidx.compose.foundation.layout.*
import io.github.neoruaa.glasmio.ui.GlasmioMixedText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import io.github.neoruaa.glasmio.core.GlasmioTheme
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

internal val PhoneLandscapeHomeToolbarTop = 17.dp
internal val PhoneLandscapeToolbarButtonSize = 37.dp
internal val PhoneLandscapeToolbarButtonTop =
    PhoneLandscapeHomeToolbarTop + (TopChromeControlHeight - PhoneLandscapeToolbarButtonSize) / 2
internal val PhoneLandscapeToolbarPairGap = 10.dp
internal val PhoneLandscapeHomeToolbarEnd = 30.dp
internal val PhoneLandscapeHomeHeaderHeight = 65.dp
internal const val PhoneLandscapeHomeArtworkRatio = .75f

/** Full-width track; the resting margins keep the end cards clear of the cutout. */
internal class PhoneLandscapeHomeLayout(fullWidth: Dp, safeStart: Dp, safeEnd: Dp) {
    val start = maxOf(fullWidth * .10f, safeStart + 18.dp)
    val end = maxOf(fullWidth * .10f, safeEnd + 18.dp)
    val artworkWidth = fullWidth * .249f
    val gap = (fullWidth * .0166f).coerceAtLeast(8.dp)
}

internal fun phoneLandscapeChromeWidth(width: Dp, safeSide: Dp): Dp =
    minOf(width * .67f, width - (safeSide + 16.dp) * 2).coerceAtLeast(1.dp)

internal data class PhoneLandscapeSideInsets(
    private val fixedStart: Dp, private val fixedEnd: Dp,
    private val live: (() -> Pair<Dp, Dp>)? = null,
) {
    val start: Dp get() = live?.invoke()?.first ?: fixedStart
    val end: Dp get() = live?.invoke()?.second ?: fixedEnd
    fun contentPadding(gutter: Dp): PaddingValues = if (live == null) PaddingValues(start = start + gutter, end = end + gutter)
    else object : PaddingValues {
        override fun calculateLeftPadding(layoutDirection: androidx.compose.ui.unit.LayoutDirection): Dp =
            (if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Ltr) start else end) + gutter
        override fun calculateRightPadding(layoutDirection: androidx.compose.ui.unit.LayoutDirection): Dp =
            (if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Ltr) end else start) + gutter
        override fun calculateTopPadding(): Dp = 0.dp
        override fun calculateBottomPadding(): Dp = 0.dp
    }
}

internal fun symmetricPhoneLandscapeInsets(start: Dp, end: Dp): PhoneLandscapeSideInsets {
    val safe = maxOf(start, end)
    return PhoneLandscapeSideInsets(safe, safe)
}

/** Apply these to content or controls, never to the viewport that draws and clips. */
@Composable
internal fun phoneLandscapeSideInsets(): PhoneLandscapeSideInsets {
    if (isTabletContentLayout()) {
        val inset = LocalTabletViewportStart.current
        val live = remember(inset) { { inset() to 0.dp } }
        return remember(live) { PhoneLandscapeSideInsets(0.dp, 0.dp, live) }
    }
    if (!isPhoneLandscapeLayout()) return PhoneLandscapeSideInsets(0.dp, 0.dp)
    val side = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal).asPaddingValues()
    val direction = LocalLayoutDirection.current
    return symmetricPhoneLandscapeInsets(side.calculateStartPadding(direction), side.calculateEndPadding(direction))
}

internal val LandscapeAlbumCardGap = 11.dp

internal data class LandscapeAlbumTiles(val columns: Int, val artwork: Dp)

/** Use the library root's recent-album scale as the reference, fitting whole
 * columns to the same safe content width for grids and horizontal shelves. */
internal fun landscapeAlbumTiles(width: Dp, safeSide: Dp): LandscapeAlbumTiles {
    val available = (width - landscapeContentGutter(width, safeSide) * 2).coerceAtLeast(1.dp)
    val reference = (width * .187f).coerceIn(100.dp, 165.dp)
    val columns = ((available + LandscapeAlbumCardGap).value /
        (reference + LandscapeAlbumCardGap).value).roundToInt().coerceAtLeast(1)
    return LandscapeAlbumTiles(columns, (available - LandscapeAlbumCardGap * (columns - 1)) / columns)
}

internal fun tabletContentGutter(width: Dp, requested: Dp, safe: Dp) : Dp =
    maxOf(requested, (width * .024f).coerceIn(22.dp, 32.dp), safe + 8.dp)

internal fun tabletAlbumTiles(width: Dp, safe: Dp, safeEnd: Dp = safe): LandscapeAlbumTiles {
    val available = (width - tabletContentGutter(width, 18.dp, safe) - tabletContentGutter(width, 18.dp, safeEnd)).coerceAtLeast(1.dp)
    val gap = LandscapeAlbumCardGap
    val columns = ((available + gap).value / (170.dp + gap).value).roundToInt().coerceIn(1, 10)
    return LandscapeAlbumTiles(columns, (available - gap * (columns - 1)) / columns)
}

@Composable
internal fun isTabletContentLayout(): Boolean = !isPhoneLandscapeLayout() && phoneLandscapeFullViewportWidth() >= 600.dp

@Composable
internal fun isTabletLandscapeLayout(): Boolean =
    isTabletPlayerWindow(phoneLandscapeFullViewportWidth(), phoneLandscapeViewportHeight())

@Composable
private fun tabletSafeSides(leading: Dp): Pair<Dp, Dp> {
    val inset = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal).asPaddingValues()
    val direction = LocalLayoutDirection.current
    return (inset.calculateStartPadding(direction) - leading).coerceAtLeast(0.dp) to inset.calculateEndPadding(direction)
}

/** Column identity depends only on the true full viewport and its physical
 * safe edges. Pages which need just the count must not subscribe to the
 * sidebar's per-frame foreground width or artwork-size calculation. */
@Composable
internal fun tabletFullViewportAlbumColumns(): Int {
    val safe = tabletSafeSides(0.dp)
    return tabletAlbumTiles(phoneLandscapeFullViewportWidth(), safe.first, safe.second).columns
}

/** Stable full-window column identities, with continuously fitting actual foreground cells.
 * No terminal compact-width switch may replace the last visible row or rail item. */
internal fun tabletForegroundGridTiles(fullWidth: Dp, availableWidth: Dp, fullSafe: Dp, foregroundSafe: Dp,
    fullSafeEnd: Dp = fullSafe, foregroundSafeEnd: Dp = foregroundSafe): LandscapeAlbumTiles {
    val basis = tabletAlbumTiles(fullWidth, fullSafe, fullSafeEnd)
    val available = (availableWidth - tabletContentGutter(availableWidth, 18.dp, foregroundSafe) - tabletContentGutter(availableWidth, 18.dp, foregroundSafeEnd)).coerceAtLeast(1.dp)
    val size = ((available - LandscapeAlbumCardGap * (basis.columns - 1)) / basis.columns).coerceAtLeast(1.dp)
    return LandscapeAlbumTiles(basis.columns, size)
}

@Composable
internal fun phoneLandscapeAlbumTiles(): LandscapeAlbumTiles? = when {
    isTabletContentLayout() -> {
        val fullSafe = tabletSafeSides(0.dp)
        val liveSafe = tabletSafeSides(LocalTabletViewportStart.current())
        tabletForegroundGridTiles(phoneLandscapeFullViewportWidth(), phoneLandscapeViewportWidth(),
            fullSafe.first, liveSafe.first, fullSafe.second, liveSafe.second)
    }
    isPhoneLandscapeLayout() -> landscapeAlbumTiles(phoneLandscapeViewportWidth(), phoneLandscapeSideInsets().start)
    else -> null
}

@Composable
internal fun phoneLandscapeShelfArtwork(): Dp? = if (isTabletContentLayout())
    tabletSafeSides(0.dp).let { tabletAlbumTiles(phoneLandscapeFullViewportWidth(), it.first, it.second).artwork }
else phoneLandscapeAlbumTiles()?.artwork

// Content rests in the middle 80%; toolbar buttons live in the wider top rail.
internal fun landscapeContentGutter(width: Dp, safe: Dp): Dp = maxOf(width * .10f, safe + 8.dp)
internal fun landscapeToolbarGutter(width: Dp): Dp = (width * .039f).coerceAtLeast(16.dp)

@Composable
internal fun phoneLandscapeViewportWidth(): Dp {
    val full = LocalTabletFullViewport.current
    return if (full != null) (full.width - LocalTabletViewportStart.current()).coerceAtLeast(1.dp)
        else LocalStarsViewport.current?.width ?: with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
}

internal fun tabletForegroundContentInsets(fullWidth: Dp, dock: Dp, requested: Dp, safeStart: Dp, safeEnd: Dp): Pair<Dp, Dp> {
    val start = dock.coerceIn(0.dp, (fullWidth - 1.dp).coerceAtLeast(0.dp))
    val width = fullWidth - start
    return start + tabletContentGutter(width, requested, (safeStart - start).coerceAtLeast(0.dp)) to
        tabletContentGutter(width, requested, safeEnd)
}

@Composable
internal fun phoneLandscapePageSides(portrait: Dp): PhoneLandscapeSideInsets {
    if (isTabletContentLayout()) {
        val fullWidth = phoneLandscapeFullViewportWidth()
        val inset = LocalTabletViewportStart.current
        val direction = LocalLayoutDirection.current
        val safe = WindowInsets.safeDrawing.asPaddingValues()
        val safeStart = safe.calculateStartPadding(direction)
        val safeEnd = safe.calculateEndPadding(direction)
        val live = remember(fullWidth, portrait, inset, safeStart, safeEnd) {
            {
                tabletForegroundContentInsets(fullWidth, inset(), portrait, safeStart, safeEnd)
            }
        }
        // The actual scroll content uses a layout-time leading inset. Its viewport stays
        // full-window, allowing real items to pass behind the docked sidebar.
        return remember(live) { PhoneLandscapeSideInsets(0.dp, 0.dp, live) }
    }
    if (!isPhoneLandscapeLayout()) return PhoneLandscapeSideInsets(portrait, portrait)
    val gutter = landscapeContentGutter(phoneLandscapeViewportWidth(), phoneLandscapeSideInsets().start)
    return PhoneLandscapeSideInsets(gutter, gutter)
}

/** The full optical viewport remains untouched. Only the placeholder's own content
 * consumes the foreground lane and actual safe horizontal edges. */
internal fun tabletForegroundPlaceholderInsets(dock: Dp, safeStart: Dp, safeEnd: Dp, margin: Dp): Pair<Dp, Dp> =
    maxOf(dock, safeStart, 0.dp) + margin to maxOf(safeEnd, 0.dp) + margin

@Composable
internal fun pagePlaceholderPadding(margin: Dp = 0.dp): PaddingValues {
    if (LocalTabletFullViewport.current == null || !isTabletLandscapeLayout()) return PaddingValues(horizontal = margin)
    val leading = LocalTabletViewportStart.current
    val safe = WindowInsets.safeDrawing.asPaddingValues()
    val direction = LocalLayoutDirection.current
    val safeStart = safe.calculateStartPadding(direction)
    val safeEnd = safe.calculateEndPadding(direction)
    val live = remember(leading, safeStart, safeEnd, margin) {
        { tabletForegroundPlaceholderInsets(leading(), safeStart, safeEnd, margin) }
    }
    return remember(live) { PhoneLandscapeSideInsets(0.dp, 0.dp, live).contentPadding(0.dp) }
}

internal data class StarsViewport(val width: Dp, val height: Dp)
private val LocalStarsViewport = compositionLocalOf<StarsViewport?> { null }
internal val LocalStarsPlacementAnimations = compositionLocalOf { true }

internal fun measuredPhoneLandscape(width: Dp, height: Dp, shortestDp: Int, configLandscape: Boolean): Boolean =
    if (width > 0.dp && height > 0.dp)
        width > height && height < 600.dp
    else configLandscape && shortestDp in 1 until 600

@Composable
internal fun isPhoneLandscapeLayout(): Boolean {
    val config = LocalConfiguration.current
    val viewport = LocalTabletFullViewport.current ?: LocalStarsViewport.current
    return if (viewport == null) config.isPhoneLandscape()
    else measuredPhoneLandscape(viewport.width, viewport.height, config.smallestScreenWidthDp,
        config.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE)
}

@Composable
internal fun phoneLandscapeViewportHeight(): Dp =
    LocalStarsViewport.current?.height ?: with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun stableNavigationBarInsets(): WindowInsets = WindowInsets.navigationBarsIgnoringVisibility

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun starsNavigationStatusInset(): Dp =
    if (isPhoneLandscapeLayout()) 0.dp
    else with(LocalDensity.current) { WindowInsets.statusBarsIgnoringVisibility.getTop(this).toDp() }

@Composable
internal fun StarsMeasuredViewport(width: Dp, height: Dp, allowPlacementAnimations: Boolean = true, content: @Composable () -> Unit) {
    val viewport = StarsViewport(width, height)
    val wide = width > height
    // Reflow is not an item move. Discard positions from the previous viewport until
    // the new grid has measured, without resetting the user's scroll or route.
    var animations by remember(wide, allowPlacementAnimations) { mutableStateOf(false) }
    LaunchedEffect(wide, allowPlacementAnimations) {
        withFrameNanos { }
        withFrameNanos { }
        animations = true
    }
    CompositionLocalProvider(LocalStarsViewport provides viewport, LocalStarsPlacementAnimations provides (animations && allowPlacementAnimations), content = content)
}

/** One stable small title, above the content and clear of both toolbar clusters. */
@Composable
internal fun PhoneLandscapePageTitle(title: String, y: Dp, leading: Boolean = false, modifier: Modifier = Modifier) {
    val margin = if (leading) phoneLandscapePageSides(0.dp).start else 108.dp
    Box(modifier.fillMaxWidth().offset(y = y).height(TopChromeControlHeight),
        contentAlignment = if (leading) Alignment.CenterStart else Alignment.Center) {
        Text(title, Modifier.padding(horizontal = margin).semantics { heading() },
            color = GlasmioTheme.colors.content, fontSize = 16.sp, lineHeight = 21.sp,
            fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

internal val LocalTabletViewportStart = compositionLocalOf<() -> Dp> { { 0.dp } }
internal val LocalTabletMeasuredStart = compositionLocalOf { 0.dp }
internal val LocalTabletFullViewport = compositionLocalOf<StarsViewport?> { null }

@Composable
internal fun phoneLandscapeFullViewportWidth(): Dp = LocalTabletFullViewport.current?.width ?: phoneLandscapeViewportWidth()

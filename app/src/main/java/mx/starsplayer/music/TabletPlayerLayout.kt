package mx.starsplayer.music

import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.lerp

// Horizontal player bottom mask ends at the tool centre;
// the body and independently rendered scroll indicator share that viewport.
internal val TabletPlayerToolLaneHeight = 52.dp
internal val TabletPlayerToolTouch = 48.dp
internal val PlayerLyricsAnnotationFace = 33.dp
internal val TabletPlayerPanelBottomFade = 50.dp
// Keep the initial Continue Playing heading in its existing position inside
// the queue, rather than shortening the actual scroll viewport.
internal val TabletPlayerQueueHeaderLead = 14.dp

/** Wide player only when the actual window can host two useful columns. */
internal fun isTabletPlayerWindow(width: Dp, height: Dp) = width > height && height >= 600.dp

internal fun tabletChromeWidth(width: Dp, safeSide: Dp = 0.dp) =
    minOf(720.dp, width - 48.dp - safeSide * 2).coerceAtLeast(1.dp)

/** Physical, independent left/right protection; no symmetric artificial inset. */
internal class TabletHorizontalSafeArea(private val fullWidth: Dp, safeLeft: Dp, safeRight: Dp) {
    val left = safeLeft.coerceIn(0.dp, (fullWidth - 1.dp).coerceAtLeast(0.dp))
    val right = safeRight.coerceIn(0.dp, (fullWidth - left - 1.dp).coerceAtLeast(0.dp))
    val width = (fullWidth - left - right).coerceAtLeast(1.dp)
    val centerOffset = (left - right) / 2
    fun widthAfterSidebar(sidebarWidth: Dp): Dp =
        (fullWidth - maxOf(left, sidebarWidth) - right).coerceAtLeast(1.dp)
    fun centerOffsetAfterSidebar(sidebarWidth: Dp): Dp =
        (maxOf(left, sidebarWidth) - right) / 2
}

/** Size the song column to its actual height-limited artwork and reserve our unchanged
 * touch targets, text, sliders and shortcut row before sizing the artwork. */
internal fun tabletTransportReadoutGap(shortEdge: Dp): Dp {
    val compact = ((960.dp - shortEdge) / 126.dp).coerceIn(0f, 1f)
    return lerp(18.dp, 6.dp, compact)
}

internal class TabletSongLayout(
    private val width: Dp, private val height: Dp, safeLeft: Dp, safeRight: Dp, private val status: Dp, navigation: Dp,
) {
    private val left = safeLeft.coerceAtLeast(0.dp)
    private val right = (width - safeRight.coerceAtLeast(0.dp)).coerceAtLeast(left + 1.dp)
    private val availableWidth = right - left
    private val band = (height - status - navigation).coerceAtLeast(1.dp)
    val handleTopMin = status + 10.dp
    // Sheet chrome belongs to the entire safe viewport, not the moving song column.
    val sheetHandleCenterOffset = TabletHorizontalSafeArea(width, safeLeft, safeRight).centerOffset
    val sheetHandleTop = handleTopMin
    val sheetHandleTouchTop = status
    val toolsTop = height - navigation - TabletPlayerToolLaneHeight
    // Shorter wide tablets need less idle space between the existing controls,
    // not reduced lettering or smaller tap targets. Preserve the full-size
    // rhythm on tall windows and continuously recover only redundant spacing.
    private val compactSpacing = ((960.dp - height) / 126.dp).coerceIn(0f, 1f)
    val transportHeight = minOf((band * .10f).coerceIn(48.dp, 64.dp), lerp(64.dp, 52.dp, compactSpacing))
    private val titleGap = minOf((band * .027f).coerceIn(12.dp, 20.dp), lerp(20.dp, 14.dp, compactSpacing))
    private val metadataToSeek = lerp(56.dp, 48.dp, compactSpacing)
    private val seekToTransport = 20.dp + 16.dp + tabletTransportReadoutGap(height)
    private val controlsHeight = metadataToSeek + seekToTransport + transportHeight + 4.dp + 40.dp
    // Fill the real available song pane with a square, bounded by the usable
    // width and by the remaining height after reserving controls and safe chrome.
    private val coverMinTop = sheetHandleTop + 4.dp + 18.dp
    private val footerGap = 8.dp
    private val maximumCover = (toolsTop - coverMinTop - footerGap - controlsHeight - titleGap).coerceAtLeast(32.dp)
    // Reserve at least the five 48dp transport hit targets, then allow the
    // artwork to fill the real remaining height. Leave a usable detail lane
    // even in narrow desktop/tablet windows; it owns all leftover width.
    // Match the two external foreground edges while keeping the existing inter-column gap.
    private val outerMargin = 24.dp
    private val innerMargin = 16.dp
    private val songLanePadding = outerMargin + innerMargin
    private val minimumControlsWidth = 48.dp * 5
    private val maximumSongWidth = (availableWidth - songLanePadding - 4.dp - PlayerPanelShortcutFace / 2 -
        320.dp).coerceAtLeast(minimumControlsWidth)
        .coerceAtMost((availableWidth - songLanePadding - 4.dp - PlayerPanelShortcutFace / 2 - 1.dp).coerceAtLeast(1.dp))
    // A more square, larger tablet should reveal additional detail content,
    // rather than let its taller viewport consume nearly half the safe width.
    // This is only an artwork ceiling; the listening pane still hugs its
    // actual artwork/control width and can be considerably narrower.
    private val maximumCoverWidth = minOf(maximumSongWidth, availableWidth * .44f)
    val coverSize = minOf(maximumCoverWidth, maximumCover)
    val songWidth = maxOf(coverSize, minOf(minimumControlsWidth, maximumSongWidth))
    val split = left + songLanePadding + songWidth
    // Preserve the top artwork gap and use any width-limited spare height
    // as modest spacing between existing controls, rather than a blank top/bottom.
    val coverTop = coverMinTop
    private val controlSlack = (maximumCover - coverSize).coerceAtLeast(0.dp)
    private val groupSpacing = controlSlack / 4
    val handleTop = maxOf(handleTopMin, coverTop - 26.dp)
    val titleTop = coverTop + coverSize + titleGap + groupSpacing
    val seekTop = titleTop + metadataToSeek + groupSpacing
    val transportTop = seekTop + seekToTransport + groupSpacing
    val volumeTop = transportTop + transportHeight + 4.dp + groupSpacing
    val detailTop = coverTop
    val detailBottom = toolsTop + TabletPlayerToolTouch / 2
    val panelFadeStart = detailBottom - TabletPlayerPanelBottomFade
    // The indicator is clipped to the viewport independently of its content fade.
    val scrollbarBottom = detailBottom
    val detailLeft = split + 4.dp
    // The selected footer face and the right column share a centre line:
    // content ends at the queue button centre, not at its outer circle.
    val detailRightInset = PlayerPanelShortcutFace / 2
    val detailWidth = (right - detailLeft - detailRightInset).coerceAtLeast(1.dp)
    val detailViewportWidth = detailWidth + detailRightInset
    val detailInset = outerMargin
    // Keep the three bottom shortcuts inside the same two foreground lanes
    // as the split listening/lyrics/queue layout. Even when the artwork is
    // centred or full-bleed, use these resting split edges, not its animated
    // position. The existing touch sizes and bottom baseline are unchanged.
    val toolLaneLeft = columnLeft(1f)
    val toolLaneRight = right - detailInset
    // Hit boxes extend beyond the visual lanes, but the rendered symbols
    // do not. Use the local output glyph and maximum selected-panel face
    // instead of the invisible 48dp touch envelope.
    val toolLeft = (toolLaneLeft - (48.dp - mediaOutputVisualWidth(OutputGlyph.Local, false)) / 2).coerceAtLeast(left)
    val toolRight = (toolLaneRight + (48.dp - PlayerPanelShortcutFace) / 2).coerceAtMost(right)
    val toolWidth = (toolRight - toolLeft).coerceAtLeast(1.dp)
    // The lyric and queue viewports share the ordinary cover top, independent
    // of annotation availability or the current artwork presentation.
    val annotationTop = coverTop
    val lyricTop = coverTop
    val lyricBottom = detailBottom
    val lyricCenter = (coverTop + coverSize / 2 - lyricTop).coerceIn(0.dp, (lyricBottom - lyricTop).coerceAtLeast(1.dp))
    // Annotation and queue shortcuts share the same visual centre, not the queue content edge.
    val annotationLeft = toolRight - TabletPlayerToolTouch / 2 - PlayerLyricsAnnotationFace / 2

    fun columnLeft(pane: Float) = centredLeft(songWidth, pane)
    fun artworkLeft(pane: Float, size: Dp = coverSize) = centredLeft(size, pane)
    private val ordinaryArtworkMaximum = tabletArtworkBounceMaximum(
        coverSize, coverTop, titleTop, sheetHandleTop + 4.dp + 8.dp,
        songWidth + innerMargin,
    )
    fun ordinaryArtworkScale(pausedFraction: Float) = 1f - .25f *
        tabletArtworkFraction(pausedFraction, coverSize, coverSize * .75f, ordinaryArtworkMaximum)
    fun centredLeft(content: Dp, pane: Float): Dp {
        val centered = left + (availableWidth - content) / 2
        val withDetail = left + outerMargin + (songWidth - content) / 2
        return lerp(centered, withDetail, pane.coerceIn(0f, 1f))
    }

    /** The artwork has its own actual shape and its colour field fills the
     * full display, even when the listening column moves beside lyrics. */
    fun editorialFrame(aspect: Float, staticManual: Boolean = false): TabletEditorialFrame {
        // Grow the square beyond the listening lane when its panel is closed.
        // Controls retain their existing safe-area geometry. Expanded artwork
        // acts as a background and can reach the physical screen edge.
        if (staticManual && kotlin.math.abs(aspect - 1f) <= .015f) {
            val w = split.coerceAtLeast(1.dp)
            val centered = maxOf(w, minOf(availableWidth * .58f, titleTop * 1.12f))
                .coerceAtMost(availableWidth)
            return TabletEditorialFrame(w, w, 0.dp, minOf(titleTop, w),
                left + (availableWidth - centered) / 2, 0.dp, staticFullBleed = true,
                centeredWidth = centered, centeredHeight = centered,
                centeredVisibleHeight = minOf(centered, titleTop + centered * .035f))
        }
        val portrait = tabletEditorialIsPortrait(aspect)
        val w = if (portrait) minOf(availableWidth * .403f, height * .58f, split - left) else coverSize
        val h = if (portrait) w / .75f else w
        val top = maxOf(height * .033f, handleTop - w * .066f, titleTop - h * .94f)
        val visible = ((if (portrait) minOf(titleTop, height * .68f) else titleTop) - top)
            .coerceIn(1.dp, h)
        return TabletEditorialFrame(w, h, top, visible, centredLeft(w, 0f), centredLeft(w, 1f))
    }
}

/** The wide portrait canvas reserves the existing transport touch targets first,
 * rather than centering a handset-sized 540dp lane on a tablet.
 *
 * The iPad portrait player reference shows an approximately 81%-wide control
 * lane and progressively spaced controls toward the bottom. Its published
 * artwork is full-bleed; the square cover here shares the real control edges
 * and is limited by the remaining vertical space, not by a guessed cover size.
 */
/** Responsive, real measurements for the portrait tablet's existing controls. */
internal class TabletPortraitPlayerMetrics(width: Dp, band: Dp) {
    val scale = minOf(width.value / 600f, band.value / 650f).coerceIn(1f, 1.5f)
    val titleFont = 16.sp * scale
    val artistFont = 16.sp * (1f + (scale - 1f) * .5f)
    val titleLine = 20.sp * scale
    val artistLine = 20.sp * (1f + (scale - 1f) * .5f)
    val metadataHeight = (40.dp * scale).coerceAtMost(60.dp)
    val favoriteSize = (24.dp * scale).coerceAtMost(32.dp)
    val moreSize = (36.dp * scale).coerceAtMost(44.dp)
    val actionTouch = (34.dp * scale).coerceAtMost(48.dp)
    val actionGap = (12.dp * scale).coerceAtMost(16.dp)
    val skipSize = (44.dp * scale).coerceAtMost(56.dp)
    val playSize = (44.dp * scale).coerceAtMost(64.dp)
    val transportHeight = (64.dp * scale).coerceAtMost(88.dp)
    val modeSlot = 44.dp * scale
    val skipSlot = 56.dp * scale
    val playSlot = 72.dp * scale
    val transportGap = 12.dp * scale
    val transportGroupWidth = modeSlot * 2 + skipSlot * 2 + playSlot + transportGap * 4
    val transportAdjacentCenters = playSlot / 2 + transportGap + skipSlot / 2
    val seekTouch = 20.dp * scale
    val progressLabelHeight = 16.dp * scale
    val volumeTouch = (40.dp * scale).coerceAtMost(48.dp)
    val toolTouch = (48.dp * scale).coerceAtMost(56.dp)
    val toolFace = (34.dp * scale).coerceAtMost(44.dp)
    val toolIcon = (22.dp * scale).coerceAtMost(30.dp)
}

/**
 * The handset transport Row uses equal previous/play/next slots plus the
 * same outer weights on both sides. Tablet portrait instead uses its actual
 * fixed transport slots and gaps. The bottom shortcuts track the outer visible
 * edges independently of the current cover, lyrics or queue pose.
 */
internal fun portraitTransportOuterWeight(idle: Boolean): Float = if (idle) .55f else .4f

internal fun portraitTransportToolCenter(width: Dp, index: Int, idle: Boolean,
    metrics: TabletPortraitPlayerMetrics? = null): Dp {
    val step = metrics?.transportAdjacentCenters ?: width / (3f + 2f * portraitTransportOuterWeight(idle))
    // The resting two-triangle skip symbol occupies 0.875 of its nominal slot
    // (verified against its rendered SF glyphs); the shortcut SF ink fits
    // within 0.88 of its icon slot. Align visible ink, not the 48dp hit box.
    // The selection disc is a highlight around the same stable glyph.
    val skipSize = if (idle) 34.dp else metrics?.skipSize ?: 44.dp
    val toolSize = metrics?.toolIcon ?: if (idle) 20.dp else 22.dp
    val visualEdgeAdjustment = (skipSize * .875f - toolSize * .88f) / 2
    return width / 2 + (step + visualEdgeAdjustment) * (index.coerceIn(0, 2) - 1)
}

internal val LocalTabletPortraitPlayerMetrics =
    androidx.compose.runtime.compositionLocalOf<TabletPortraitPlayerMetrics?> { null }

internal fun tabletPortraitUsesOrdinaryArtworkMotion(aspect: Float, dynamicEditorial: Boolean): Boolean =
    !dynamicEditorial && kotlin.math.abs(aspect - 1f) <= .015f

// Retain the existing playback spring's overshoot while limiting its actual
// square. The artwork grows about its ordinary slot centre; each new edge
// can consume at most half the available clearance. A capped transient is
// independent of the final column width and of the fixed control anchors.
internal fun tabletArtworkBounceMaximum(playing: Dp, top: Dp, titleTop: Dp,
    minTop: Dp, maximumWidth: Dp, minimumTitleGap: Dp = 6.dp): Dp = minOf(
    playing * 1.025f,
    playing + (top - minTop).coerceAtLeast(0.dp) * 2,
    playing + (titleTop - top - playing - minimumTitleGap).coerceAtLeast(0.dp) * 2,
    maximumWidth,
).coerceAtLeast(playing)

internal fun tabletArtworkFraction(value: Float, playing: Dp, paused: Dp, maximum: Dp): Float {
    val travel = (playing - paused).value.coerceAtLeast(.01f)
    val overshoot = ((maximum - playing).value / travel).coerceAtLeast(0f)
    return value.coerceIn(-overshoot, 1f)
}

internal data class TabletPortraitArtworkLane(
    val width: Dp,
    val playingSize: Dp,
    val playingTop: Dp,
    val pausedSize: Dp,
    val pausedTop: Dp,
    val titleTop: Dp,
    val seekTop: Dp,
    val maximumArtworkSize: Dp,
) {
    private fun artworkFraction(pausedFraction: Float) =
        tabletArtworkFraction(pausedFraction, playingSize, pausedSize, maximumArtworkSize)
    fun size(pausedFraction: Float) = lerp(playingSize, pausedSize, artworkFraction(pausedFraction))
    fun top(pausedFraction: Float) = lerp(playingTop, pausedTop, artworkFraction(pausedFraction))
}

internal class TabletPortraitLayout(width: Dp, height: Dp, status: Dp, navigation: Dp,
    safeLeft: Dp = 0.dp, safeRight: Dp = 0.dp) {
    val safeArea = TabletHorizontalSafeArea(width, safeLeft, safeRight)
    private val band = (height - status - navigation).coerceAtLeast(1.dp)
    val metrics = TabletPortraitPlayerMetrics(safeArea.width, band)
    val laneWidth = safeArea.width * .81f
    // Start at the safe bottom and preserve each existing hit target (48dp
    // tools, 40dp volume, 64dp transport) even in a short resizable window.
    val toolsTop = height - navigation - maxOf(metrics.toolTouch, (band * .045f).coerceIn(48.dp, 76.dp))
    val volumeTop = toolsTop - maxOf(metrics.volumeTouch + 6.dp, (band * .055f).coerceIn(46.dp, 104.dp))
    val transportTop = volumeTop - maxOf(metrics.transportHeight + 6.dp, (band * .082f).coerceIn(70.dp, 140.dp))
    val seekTop = transportTop - maxOf(metrics.seekTouch + metrics.progressLabelHeight + 24.dp, (band * .077f).coerceIn(60.dp, 132.dp))
    val titleTop = seekTop - maxOf(metrics.metadataHeight + 16.dp, (band * .068f).coerceIn(66.dp, 112.dp))
    private val coverStart = status + 40.dp
    val coverSize = minOf(laneWidth, (titleTop - coverStart - 24.dp).coerceAtLeast(32.dp))
    val coverTop = coverStart + ((titleTop - coverStart - coverSize) / 2).coerceAtLeast(0.dp)

    // A normal square and its controls share the natural height-limited
    // width. Do not enlarge the cover by consuming the title/seek spacing.
    // Only extremely shallow windows can need extra width for the existing
    // minimum transport hit targets; in that case keep them accessible.
    val ordinaryArtworkLane: TabletPortraitArtworkLane
        get() {
            val compactSeek = transportTop - metrics.seekTouch - metrics.progressLabelHeight -
                tabletTransportReadoutGap(safeArea.width)
            val ordinarySeekTop = maxOf(seekTop, compactSeek)
            val ordinaryTitleTop = titleTop + (ordinarySeekTop - seekTop)
            val ordinaryCoverSize = minOf(laneWidth,
                (ordinaryTitleTop - coverStart - 40.dp).coerceAtLeast(32.dp))
            val ordinaryCoverTop = coverStart +
                ((ordinaryTitleTop - coverStart - ordinaryCoverSize) / 2).coerceAtLeast(0.dp)
            return TabletPortraitArtworkLane(
                maxOf(ordinaryCoverSize, metrics.transportGroupWidth).coerceAtMost(laneWidth),
                ordinaryCoverSize, ordinaryCoverTop,
                ordinaryCoverSize * .75f, ordinaryCoverTop + ordinaryCoverSize * .125f,
                ordinaryTitleTop, ordinarySeekTop,
                tabletArtworkBounceMaximum(ordinaryCoverSize, ordinaryCoverTop, ordinaryTitleTop,
                    coverStart - 18.dp, safeArea.width - 24.dp, minimumTitleGap = 12.dp),
            )
        }
}

/** Use these same placement primitives in the running scene and forced-size
 * component tests; no test configuration enters the production app. */
internal fun Modifier.placeTabletSongColumn(layout: TabletSongLayout, top: Dp, pane: () -> Float): Modifier =
    absoluteOffset { IntOffset(layout.columnLeft(pane()).roundToPx(), top.roundToPx()) }.requiredWidth(layout.songWidth)

internal fun Modifier.placeTabletDetailColumn(layout: TabletSongLayout, top: Dp): Modifier =
    absoluteOffset(layout.detailLeft, top).requiredWidth(layout.detailViewportWidth)

/** A narrow feather at the local immersive artwork's edges joins the existing
 * player background. No change to the handset's editorial renderer. */
internal fun Modifier.tabletEditorialFeather(progress: () -> Float): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithCache {
        onDrawWithContent {
            drawContent()
            val p = progress().coerceIn(0f, 1f)
            if (p > 0f) { drawRect(Brush.horizontalGradient(
                0f to Color.Black.copy(alpha = 1f - p), .085f to Color.Black,
                .915f to Color.Black, 1f to Color.Black.copy(alpha = 1f - p),
                startX = 0f, endX = size.width.coerceAtLeast(1f)), blendMode = BlendMode.DstIn)
                drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = 1f - p), 1f to Color.Black,
                    startY = 0f, endY = (size.width * .065f).coerceAtLeast(1f)), blendMode = BlendMode.DstIn)
            }
        }
    }


// The mode selectors sit closer to the transport triplet than the triplet's
// own interval. Keep the original five slots, so the middle three do not move.
internal fun tabletTransportModeOffset(songWidth: Dp): Dp {
    val slot = songWidth / 5
    return minOf(slot * .28f, ((slot - 48.dp) / 2).coerceAtLeast(0.dp))
}
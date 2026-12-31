package mx.starsplayer.music

import android.content.res.Configuration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal fun Configuration.isPhoneLandscape() = isPhoneLandscape(orientation, smallestScreenWidthDp)
internal fun isPhoneLandscape(orientation: Int, shortestDp: Int): Boolean =
    orientation == Configuration.ORIENTATION_LANDSCAPE && shortestDp in 1 until 600

internal val PhoneLandscapeShortcutTouchSize = 40.dp

/** Positions in sheet coordinates. The cover is shared by transport, lyrics and queue. */
internal class PhoneLandscapePlayerLayout(
    width: Dp, height: Dp, safeLeft: Dp, safeRight: Dp, navBottom: Dp,
) {
    private val margin = (width * .064f).coerceIn(32.dp, 58.dp)
    private val left = maxOf(safeLeft + 12.dp, margin)
    private val right = width - maxOf(safeRight + 12.dp, margin)
    private val band = (height - navBottom).coerceAtLeast(1.dp)
    val rightLeft = left + (right - left) * .476f
    val rightWidth = (right - rightLeft).coerceAtLeast(1.dp)
    private val leftWidth = (rightLeft - left).coerceAtLeast(1.dp)
    val coverSize = minOf(band * .80f, leftWidth - 24.dp).coerceAtLeast(1.dp)
    val coverLeft = left + (leftWidth - coverSize - 16.dp) / 2f
    val coverTop = (height - coverSize) / 2
    private val defaultControlsLift = (band * .026f).coerceIn(6.dp, 12.dp)
    val titleTop = band * .194f - defaultControlsLift
    val panelTop = coverTop
    // Native lyrics measure from below the song heading, not from the screen origin.
    val lyricFocusCenter = (height / 2 - panelTop - PhoneLandscapeQueueHeaderHeight).coerceAtLeast(0.dp)
    val transportHeight = (band * .157f).coerceIn(42.dp, 57.dp)
    val transportTop = band * .552f - transportHeight / 2f - defaultControlsLift
    val volumeTop = band * .708f - 16.dp - defaultControlsLift
    // The hit box stays larger than the circle; align the visible face, not its touch padding.
    val togglesTop = coverTop + coverSize - (PhoneLandscapeShortcutTouchSize + PlayerPanelShortcutFace) / 2
    val panelBottom = togglesTop + 4.dp
    val foldedPanelBottom = band - 8.dp

    fun auxiliaryPanelBottom(fold: Float) =
        panelBottom + (foldedPanelBottom - panelBottom) * fold.coerceIn(0f, 1f)
}

internal fun albumDetailCoverSize(width: Dp, height: Dp, phoneLandscape: Boolean): Dp =
    if (isTabletPlayerWindow(width, height)) minOf(width * .24f, height * .36f, 320.dp)
    else if (phoneLandscape) minOf(width * .21f, height * .456f, 188.dp)
    else (width * .695f).coerceAtMost(345.dp)
// Real text metrics determine the row height. Reuse its old spare space before
// moving the seek bar so fixing clipped letters does not undo alignment.
internal fun landscapeMetadataSeekGap(gap: Dp, metadataHeight: Dp): Dp =
    (gap - (metadataHeight - 40.dp).coerceAtLeast(0.dp)).coerceAtLeast(4.dp)
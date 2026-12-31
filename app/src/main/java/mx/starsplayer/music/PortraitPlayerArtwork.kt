package mx.starsplayer.music

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp

/** All three rows and the expanded artwork share the actual portrait inset.
 * The previous expanded size is retained as the vertical layout box so the
 * paused artwork's size and center do not change. */
internal data class PortraitPlayerArtwork(
    val playingSize: Dp, val previousExpandedSize: Dp, val inset: Dp,
) {
    fun coverSize(pausedFraction: Float): Dp = lerp(playingSize, previousExpandedSize * .75f, pausedFraction)
}

internal fun portraitPlayerArtwork(width: Dp, previousExpandedSize: Dp): PortraitPlayerArtwork {
    val playingSize = minOf(previousExpandedSize, (width - PlayerPanelSideInset * 2).coerceAtLeast(32.dp))
    return PortraitPlayerArtwork(playingSize, previousExpandedSize, (width - playingSize) / 2)
}
package mx.starsplayer.music

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal fun idlePlayerBrush(heightPx: Float) = Brush.verticalGradient(
    0f to Color(0xFF6B6B6E),
    0.5f to Color(0xFF6A6A6E),
    1f to Color(0xFF404042),
    endY = heightPx,
)

// Only the expanded player draws a neutral, opaque tile. The miniature is tinted
// by the actual material underneath it, regardless of the device's theme setting.
internal fun idleArtworkFill(expansion: Float, darkMini: Boolean): Color =
    lerp(Color.Black.copy(alpha = if (darkMini) .18f else .26f), Color(0xFF606063),
        expansion.coerceIn(0f, 1f))

@Composable
internal fun IdleArtwork(
    expansion: Float, description: String? = null, darkMini: Boolean = false,
    miniInk: Color = if (darkMini) Color.White else Color.Black,
) {
    val progress = expansion.coerceIn(0f, 1f)
    Icon(
        painterResource(R.drawable.idle_artwork_note), contentDescription = description,
        modifier = Modifier.fillMaxSize().background(idleArtworkFill(progress, darkMini)),
        tint = lerp(if (darkMini) miniInk.copy(alpha = .54f) else miniInk, Color(0xFF737376), progress),
    )
}

// Anchor the controls independently of the single-line title and reserve the navigation inset.
internal class IdlePlayerLayout(width: Dp, height: Dp, statusBar: Dp, navigationBar: Dp) {
    private val spacing = (height * 0.103f).coerceIn(66.dp, 94.dp)
    val bottomCenter = minOf(height * 0.918f, height - navigationBar - 24.dp)
    val volumeCenter = bottomCenter - maxOf(spacing * 0.53f, 44.dp)
    val playCenter = volumeCenter - spacing
    val seekTop = playCenter - spacing - 10.dp
    val titleHeight = 34.dp
    val titleGap = 13.dp
    val titleTop = seekTop - titleHeight - titleGap
    val handleTop = statusBar + 15.dp
    val queueTop = handleTop + 10.dp
    val coverSize = minOf(width * 0.623f, titleTop - queueTop - 16.dp).coerceAtLeast(28.dp)
    val coverTop = (height * 0.348f - coverSize / 2).coerceAtMost(titleTop - coverSize - 8.dp)
        .coerceAtLeast(queueTop)
}

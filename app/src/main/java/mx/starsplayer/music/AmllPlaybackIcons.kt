package mx.starsplayer.music

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.neoruaa.glasmio.icons.LocalGlasmioIconTint
import io.github.neoruaa.glasmio.icons.SfIcon

/** Player-only glyphs from AMLL. The caller keeps its own selection surface, hit
 * target, tint, padding and animations; no AMLL button background is imported. */
@DrawableRes
internal fun amllPlaybackDrawable(name: String): Int? = when (name) {
    "play.fill" -> R.drawable.amll_player_play
    "pause.fill" -> R.drawable.amll_player_pause
    "skip.triangle" -> R.drawable.amll_player_skip_triangle
    "shuffle" -> R.drawable.amll_player_shuffle
    "repeat" -> R.drawable.amll_player_repeat
    "repeat.1" -> R.drawable.amll_player_repeat_one
    "quote.bubble" -> R.drawable.amll_player_lyrics
    "quote.bubble.fill" -> R.drawable.amll_player_lyrics_on
    "list.bullet" -> R.drawable.amll_player_queue
    "star" -> R.drawable.amll_player_favorite
    "star.fill" -> R.drawable.amll_player_favorite_on
    "ellipsis" -> R.drawable.amll_player_more
    "airplay.audio" -> R.drawable.amll_player_airplay
    "speaker.fill" -> R.drawable.amll_player_speaker
    "plus" -> R.drawable.amll_player_add
    else -> null
}

@Composable
internal fun AmllPlaybackIcon(
    symbol: String, contentDescription: String?, modifier: Modifier = Modifier,
    tint: Color = LocalGlasmioIconTint.current(), size: Dp = 24.dp,
    weight: FontWeight? = null, visibleScale: Float = .88f,
) {
    val res = amllPlaybackDrawable(symbol)
    if (res == null) {
        SfIcon(symbol, contentDescription, modifier, tint, size, weight = weight)
        return
    }
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Icon(painterResource(res), contentDescription, Modifier.size(size * visibleScale), tint = tint)
    }
}

private val amllVolumeParts = intArrayOf(
    R.drawable.amll_player_volume_0, R.drawable.amll_player_volume_1,
    R.drawable.amll_player_volume_2, R.drawable.amll_player_volume_3,
)
private val amllVolumeOrigins = arrayOf(
    TransformOrigin(.213806f, .499820f), TransformOrigin(.587064f, .499408f),
    TransformOrigin(.750821f, .499446f), TransformOrigin(.914048f, .5f),
)
private val amllVolumeWidths = floatArrayOf(.427612f, .119734f, .145955f, .171904f)

/** Preserve the existing four independent speaker bounce tracks with AMLL paths. */
@Composable
internal fun AmllVolumeWaveIcon(
    waveScales: List<Float>, modifier: Modifier = Modifier, tint: Color, size: Dp,
) {
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        amllVolumeParts.forEachIndexed { index, res ->
            Icon(painterResource(res), null, Modifier.size(size * .88f).graphicsLayer {
                val factor = waveScales.getOrElse(index) { 1f }
                transformOrigin = amllVolumeOrigins[index]
                scaleX = factor
                scaleY = factor
                if (index > 0) translationX = (factor - 1f) * this.size.width * amllVolumeWidths[index] * .65f
            }, tint = tint)
        }
    }
}
package mx.starsplayer.music

import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import io.github.neoruaa.glasmio.core.GlasmioTheme

internal val ArtworkOutlineWidth = .5.dp
private val PaleArtworkOutline = Color(0xffd0d0d3)
private val DarkArtworkOutline = Color.White.copy(alpha = .32f)

internal fun artworkOutlineColor(dark: Boolean): Color = if (dark) DarkArtworkOutline else PaleArtworkOutline

@Composable
internal fun listArtworkOnDarkSurface(): Boolean = GlasmioTheme.colors.content.luminance() > .5f

@Composable
internal fun Modifier.listArtworkOutline(shape: Shape, dark: Boolean = listArtworkOnDarkSurface()): Modifier =
    border(ArtworkOutlineWidth, artworkOutlineColor(dark), shape)
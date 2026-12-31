package mx.starsplayer.music

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import io.github.neoruaa.glasmio.core.GlasmioTheme

// Ordinary page bodies and their masks share a neutral white. Grouped sheets
// and cover-derived palettes keep their own surfaces.
internal val LightAppPageBackground = Color(0xfffdfdfd)

@Composable
internal fun starsPageBackground(): Color =
    if (isSystemInDarkTheme()) GlasmioTheme.colors.groupedBackground else LightAppPageBackground
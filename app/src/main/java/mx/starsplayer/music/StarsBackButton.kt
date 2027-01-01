package mx.starsplayer.music

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** One back glyph and centered placement; each toolbar keeps its own glass presentation and hit area. */
@Composable
internal fun StarsBackButton(
    onClick: () -> Unit,
    size: Dp,
    description: String,
    ink: Color,
    modifier: Modifier = Modifier,
    glyphHeight: Dp = 19.301.dp,
    onLongClick: (() -> Unit)? = null,
    grouped: Boolean = false,
    showsClose: Boolean = false,
    glyphModifier: Modifier = Modifier,
) {
    StarsGlassIconButton(onClick, size, modifier, grouped = grouped, onLongClick = onLongClick) {
        if (showsClose) {
            StarsButtonGlyph(StarsButtonIcon.Close, description, 18.dp, ink, Modifier.align(Alignment.Center).then(glyphModifier))
        } else {
            Icon(painterResource(R.drawable.icon_back_custom), description,
                Modifier.align(Alignment.Center).size(width = glyphHeight * (11.251f / 19.301f), height = glyphHeight).then(glyphModifier),
                tint = ink)
        }
    }
}
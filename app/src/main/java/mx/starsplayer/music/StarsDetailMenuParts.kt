package mx.starsplayer.music

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import io.github.neoruaa.glasmio.ui.GlasmioMixedText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.GlasmioMenuAnchorState
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.ui.GlasmioMenuCompactAction
import io.github.neoruaa.glasmio.ui.GlasmioMenuItem
import mx.starsplayer.music.ui.theme.StarsGlassMenu
import mx.starsplayer.music.ui.theme.StarsMenuDivider

internal fun menuDrawableSize(resource: Int?, fallback: Dp = 17.dp): Dp = when (resource) {
    R.drawable.icon_song_menu_remove_playlist -> 15.dp
    R.drawable.icon_song_menu_add, R.drawable.icon_song_menu_love, R.drawable.icon_song_menu_share,
    R.drawable.icon_song_menu_playlist, R.drawable.icon_song_menu_station, R.drawable.icon_song_menu_artist,
    R.drawable.icon_song_menu_album, R.drawable.icon_song_menu_credits,
    R.drawable.icon_menu_album_play_next, R.drawable.icon_menu_album_play_later,
    R.drawable.icon_menu_pin_outline, R.drawable.icon_menu_unpin_outline, R.drawable.icon_menu_delete_outline -> 20.dp
    else -> fallback
}

@Composable
internal fun StarsDetailMenuDivider() {
    Spacer(Modifier.height(5.75.dp))
    StarsMenuDivider(10.dp)
    Spacer(Modifier.height(5.75.dp))
}

@Composable
internal fun RowScope.StarsDetailMenuShare(label: Int, onClick: () -> Unit) =
    GlasmioMenuCompactAction(stringResource(label), "square.and.arrow.up.fill", onClick,
        Modifier.weight(1f), iconGap = 3.dp, icon = {
            SongMenuGlyph(R.drawable.icon_song_menu_share)
        })

@Composable
internal fun StarsDetailMenuAction(
    label: Int, backdrop: Backdrop, rowHeight: Dp, onClick: () -> Unit,
    @DrawableRes drawable: Int? = null, symbol: String? = null, enabled: Boolean = true,
    destructive: Boolean = false, modifier: Modifier = Modifier,
    horizontalPadding: Dp = 10.dp, iconGap: Dp = 12.dp, iconSize: Dp = 17.dp,
    drawableSize: Dp = menuDrawableSize(drawable), maxLines: Int = 2, trailing: (@Composable () -> Unit)? = null,
    subtitle: String? = null,
) = GlasmioMenuItem(
    title = stringResource(label), checked = null, backdrop = backdrop, systemName = symbol,
    rowHeight = rowHeight, horizontalPadding = horizontalPadding, iconGap = iconGap, subtitle = subtitle,
    compactMultiline = true, maxCompactLines = maxLines, iconSize = iconSize,
    enabled = enabled, destructive = destructive, modifier = modifier, trailing = trailing,
    onClick = onClick, icon = if (symbol == "hand.thumbsdown.slash" || symbol == "hand.thumbsdown") { { CalibratedMenuGlyph(symbol, 18.dp) } } else drawable?.let { res ->
        {
            Icon(painterResource(res), null, Modifier.size(drawableSize),
                tint = if (destructive) LocalGlassColors.current.destructive else LocalGlassColors.current.content)
        }
    },
)

@Composable
internal fun StarsDetailDeleteMenu(
    expanded: Boolean, onExpandedChange: (Boolean) -> Unit,
    backdrop: Backdrop, anchor: GlasmioMenuAnchorState, question: Int, label: Int,
    remove: () -> Unit, width: Dp = 205.dp, right: Int? = null, contextBounds: androidx.compose.ui.geometry.Rect? = null, afterClosed: () -> Unit = {},
) {
    var confirmed by remember { mutableStateOf(false) }
    val scale = LocalDensity.current.fontScale
    StarsGlassMenu(expanded, onExpandedChange, 1, backdrop,
        menuWidth = width, menuAnchorState = if (contextBounds != null) null else anchor, targetRightInWindowPx = right, externalAnchorBounds = contextBounds, morphFromAnchor = contextBounds == null,
        heightOverride = 76.dp + maxOf(48f, 36f * scale + 10f).dp,
        onClosed = { if (confirmed) { confirmed = false; remove() }; afterClosed() },
    ) { _, close ->
        Column(Modifier.fillMaxWidth().padding(4.dp)) {
            Text(stringResource(question), Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                fontSize = 14.sp, lineHeight = 19.sp, color = LocalGlassColors.current.content)
            Spacer(Modifier.height(11.dp))
            Box(Modifier.fillMaxWidth().heightIn(min = 40.dp).clip(CircleShape)
                .background(LocalGlassColors.current.content.copy(alpha = .13f))
                .starsButtonAction(feedback = false) {
                    if (!confirmed) { confirmed = true; close() }
                }.padding(horizontal = 8.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
                Text(stringResource(label), fontSize = 14.sp, fontWeight = FontWeight.Medium,
                    color = LocalGlassColors.current.destructive)
            }
        }
    }
}

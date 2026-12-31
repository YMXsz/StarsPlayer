package mx.starsplayer.music

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.GlasmioMenuAnchorState
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.ui.GlasmioMenuCompactAction
import io.github.neoruaa.glasmio.ui.GlasmioMenuItem
import mx.starsplayer.music.ui.theme.StarsGlassMenu
import mx.starsplayer.music.ui.theme.StarsMenuDivider
import mx.starsplayer.music.ui.theme.starsMenuContentScroll

internal fun toggleAlbumRoute(routes: Set<String>, route: String): Set<String> =
    if (route in routes) routes - route else routes + route

internal data class AlbumDetailActions(
    val pinned: Boolean, val reduced: Boolean, val hasSavedTracks: Boolean,
    val share: () -> Unit, val pin: () -> Unit,
    val insertNext: () -> Unit, val reduce: () -> Unit,
    val remove: () -> Unit,
    val playLater: (() -> Unit)? = null, val playLaterSource: String? = null, val hasManualQueue: Boolean = false, val play: ((Boolean) -> Unit)? = null,
)

@Composable
internal fun AlbumDetailMoreMenu(
    actions: AlbumDetailActions, expanded: Boolean, onExpandedChange: (Boolean) -> Unit,
    anchor: GlasmioMenuAnchorState, backdrop: Backdrop, contextPreview: ContextMenuPreview? = null, onClosed: () -> Unit = {},
) {
    var pendingDelete by remember { mutableStateOf(false) }
    var deleteOpen by remember { mutableStateOf(false) }
    val fontScale = LocalDensity.current.fontScale
    val row = maxOf(38f, 17f * fontScale + 12f).dp
    val quick = maxOf(48f, 13f * fontScale + 29f).dp
    val finalRows = if (actions.hasSavedTracks) 1 else 0
    val laterRows = if (actions.playLater != null) 1 else 0
    val playRows = if (contextPreview != null && actions.play != null) 2 else 0
    val needed = 20.dp + quick + row * (4 + finalRows + laterRows + playRows) + (if (actions.playLaterSource != null && laterRows > 0) 16.dp else 0.dp) + 12.dp * (if (finalRows == 0) 3 else 4)
    val height = needed.coerceAtMost(410.dp)
    val scroll = rememberScrollState()
    LaunchedEffect(expanded) { if (expanded) scroll.scrollTo(0) }
    StarsGlassMenu(expanded, onExpandedChange, 5 + finalRows + laterRows + playRows, backdrop,
        menuWidth = 205.dp, heightOverride = height, menuAnchorState = anchor, contextPreview = contextPreview,
        allowNativeOutsideDrag = true, onClosed = {
            if (pendingDelete) {
                pendingDelete = false
                deleteOpen = true
            } else onClosed()
        },
    ) { panel, close ->
        @Composable fun Action(label: Int, iconRes: Int?, run: () -> Unit,
            symbol: String? = null, enabled: Boolean = true, destructive: Boolean = false) {
            StarsDetailMenuAction(label, panel, row, { close(); run() },
                drawable = iconRes, symbol = symbol, enabled = enabled, destructive = destructive)
        }
        Column(Modifier.fillMaxWidth().starsMenuContentScroll(scroll, allowScrolling = needed > height)) {
            Row(Modifier.fillMaxWidth().height(quick)) {
                GlasmioMenuCompactAction(stringResource(R.string.menu_love), "star.fill", {},
                    enabled = false, modifier = Modifier.weight(1f), iconGap = 3.dp, icon = {
                        Icon(painterResource(R.drawable.icon_song_menu_love), null, Modifier.size(16.dp), tint = LocalGlassColors.current.content)
                    })
                StarsDetailMenuShare(R.string.menu_share) { close(); actions.share() }
            }
            if (playRows > 0) {
                StarsDetailMenuDivider()
                Action(R.string.player_play, null, { actions.play?.invoke(false) }, symbol = "play.fill")
                Action(R.string.library_shuffle_play, null, { actions.play?.invoke(true) }, symbol = "shuffle")
            }
            StarsDetailMenuDivider()
            Action(if (actions.pinned) R.string.album_unpin else R.string.album_pin,
                if (actions.pinned) R.drawable.icon_menu_unpin_outline else R.drawable.icon_menu_pin_outline,
                actions.pin, enabled = actions.hasSavedTracks)
            Action(R.string.menu_add_playlist, R.drawable.icon_song_menu_playlist, {}, enabled = false)
            StarsDetailMenuDivider()
            Action(R.string.album_play_next, R.drawable.icon_menu_album_play_next, actions.insertNext)
            actions.playLater?.let { later ->
                GlasmioMenuItem(title = stringResource(if (actions.hasManualQueue) R.string.queue_add_menu else R.string.album_play_later), onClick = { close(); later() },
                    checked = null, systemName = "play.later", subtitle = actions.playLaterSource,
                    backdrop = panel, icon = { Icon(painterResource(R.drawable.icon_menu_album_play_later), null, Modifier.size(20.dp), tint = LocalGlassColors.current.content) })
            }
            StarsDetailMenuDivider()
            Action(if (actions.reduced) R.string.menu_undo_less_recommended else R.string.menu_less_recommended,
                null, actions.reduce,
                symbol = if (actions.reduced) "hand.thumbsdown.slash" else "hand.thumbsdown")
            if (finalRows > 0) StarsDetailMenuDivider()
            if (actions.hasSavedTracks) Action(R.string.album_delete_from_library, R.drawable.icon_menu_delete_outline,
                { pendingDelete = true }, destructive = true)
        }
    }
    StarsDetailDeleteMenu(deleteOpen, { deleteOpen = it }, backdrop, anchor,
        R.string.album_delete_question, R.string.album_delete_from_library, actions.remove, contextBounds = contextPreview?.original, afterClosed = onClosed)
}

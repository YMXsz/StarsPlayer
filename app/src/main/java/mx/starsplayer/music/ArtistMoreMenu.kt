package mx.starsplayer.music

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.GlasmioMenuAnchorState
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.ui.GlasmioMenuCompactAction
import io.github.neoruaa.glasmio.ui.GlasmioMenuItem
import mx.starsplayer.music.ui.theme.StarsMenuContinuation
import mx.starsplayer.music.ui.theme.starsMenuContentScroll
import mx.starsplayer.music.ui.theme.StarsGlass
import mx.starsplayer.music.ui.theme.StarsGlassMenu
import mx.starsplayer.music.ui.theme.StarsMenuDivider

internal val ArtistAlbumSorts = listOf(LibrarySort.Title, LibrarySort.Added, LibrarySort.Year)

internal data class ArtistAlbumDisplay(
    val grid: Boolean = true,
    val sort: LibrarySortOrder = LibrarySortOrder(LibrarySort.Title),
) {
    fun encode(): String = listOf(grid, sort.option.name, sort.reversed).joinToString(",")

    companion object {
        fun decode(value: String?): ArtistAlbumDisplay {
            val parts = value.orEmpty().split(',')
            val option = ArtistAlbumSorts.firstOrNull { it.name == parts.getOrNull(1) } ?: LibrarySort.Title
            return ArtistAlbumDisplay(parts.getOrNull(0)?.toBooleanStrictOrNull() ?: true,
                LibrarySortOrder(option, parts.getOrNull(2)?.toBooleanStrictOrNull() ?: false))
        }
    }
}

internal fun artistAlbumsInLibrary(
    albums: List<HubGroup>, display: ArtistAlbumDisplay, recent: Map<Long, Int>, locale: java.util.Locale,
): List<HubGroup> {
    val collator = java.text.Collator.getInstance(locale)
    val name = Comparator<HubGroup> { a, b -> collator.compare(a.title, b.title) }
    return display.sort.applyTo(when (display.sort.option) {
        LibrarySort.Added -> albums.sortedWith(compareBy<HubGroup> { album ->
            album.tracks.minOfOrNull { recent[it.id] ?: Int.MAX_VALUE } ?: Int.MAX_VALUE
        }.then(name))
        LibrarySort.Year -> albums.sortedWith(compareByDescending<HubGroup> { album ->
            album.tracks.maxOfOrNull(DeviceSong::year) ?: 0
        }.then(name))
        else -> albums.sortedWith(name)
    })
}

@Composable
internal fun ArtistMoreMenu(
    full: Boolean, expanded: Boolean, onExpandedChange: (Boolean) -> Unit,
    anchor: GlasmioMenuAnchorState, backdrop: Backdrop,
    liked: Boolean, pinned: Boolean, reduced: Boolean, display: ArtistAlbumDisplay,
    onFavorite: () -> Unit, onShare: () -> Unit, onPin: () -> Unit,
    onOpenArtist: () -> Unit,
    onReduce: () -> Unit, onDisplay: (ArtistAlbumDisplay) -> Unit, onCreateStation: () -> Unit,
) {
    val scroll = rememberScrollState()
    val scale = LocalDensity.current.fontScale
    val row = maxOf(40f, 16f * scale + 20f).dp
    val quick = maxOf(47f, 12f * scale + 31f).dp
    val optionRow = maxOf(35f, 14f * scale + 15f).dp
    val subtitleExtra = maxOf(13f, 13f * scale).dp
    val divider = 12.dp
    val rowCount = if (full) 2 else 9
    val needed = 20.dp + quick + row * (if (full) 2 else 4) + divider * (if (full) 2 else 6) +
        (if (full) 0.dp else optionRow * 5 + subtitleExtra)
    val height = needed
    val preview = if (full) null else 20.dp + quick + row * 4 + divider * 6 + optionRow * 3 +
        (if (display.sort.option == LibrarySort.Title) subtitleExtra else 0.dp)
    StarsGlassMenu(expanded, onExpandedChange, rowCount + 1, backdrop,
        menuWidth = 205.dp, heightOverride = height, previewHeight = preview,
        menuAnchorState = anchor, allowNativeOutsideDrag = true) { panel, close ->
        fun action(run: () -> Unit): () -> Unit = { close(); run() }
        @Composable
        fun Action(label: Int, symbol: String, run: () -> Unit, resource: Int? = null, enabled: Boolean = true) {
            StarsDetailMenuAction(label, panel, row, action(run),
                drawable = resource, symbol = symbol.takeIf { resource == null }, enabled = enabled,
                horizontalPadding = if (full) 8.dp else 20.dp, iconGap = 14.dp,
                drawableSize = if (resource == R.drawable.icon_menu_pin_outline || resource == R.drawable.icon_menu_unpin_outline) 19.dp else 17.dp,
                maxLines = StarsGlass.songMenuMaxTextLines)
        }
        Column(Modifier.fillMaxWidth().starsMenuContentScroll(scroll, allowScrolling = needed > height)) {
            Row(Modifier.fillMaxWidth().height(quick)) {
                GlasmioMenuCompactAction(stringResource(if (liked) R.string.library_unlove else R.string.menu_love),
                    if (liked) "star.slash" else "star.fill", action(onFavorite), Modifier.weight(1f),
                    iconGap = 3.dp, icon = if (liked) { { CalibratedMenuGlyph("star.slash", 17.dp) } } else { {
                        Icon(painterResource(R.drawable.icon_song_menu_love), null, Modifier.size(16.dp), tint = LocalGlassColors.current.content)
                    } })
                StarsDetailMenuShare(R.string.artist_share, action(onShare))
            }
            StarsDetailMenuDivider()
            if (!full) {
                Action(if (pinned) R.string.artist_unpin else R.string.artist_pin,
                    "pin", onPin, if (pinned) R.drawable.icon_menu_unpin_outline else R.drawable.icon_menu_pin_outline)
                StarsDetailMenuDivider()
            }
            Action(R.string.menu_create_station, "badge.plus.radiowaves.right", onCreateStation, R.drawable.icon_song_menu_station)
            StarsDetailMenuDivider()
            if (!full) {
                Action(R.string.menu_go_artist, ArtistIconName, onOpenArtist, R.drawable.icon_song_menu_artist)
                StarsDetailMenuDivider()
            }
            Action(if (reduced) R.string.menu_undo_less_recommended else R.string.menu_less_recommended,
                if (reduced) "hand.thumbsdown.slash" else "hand.thumbsdown", onReduce)

            if (!full) {
                StarsDetailMenuDivider()
                listOf(true, false).forEach { grid ->
                    GlasmioMenuItem(title = stringResource(if (grid) R.string.library_menu_layout_grid else R.string.library_menu_layout_list),
                        checked = display.grid == grid, icon = { LibraryLayoutGlyph(grid, LocalGlassColors.current.content) },
                        rowHeight = optionRow, compactMultiline = true, horizontalPadding = 7.dp, iconGap = 4.dp, iconSize = 16.dp,
                        backdrop = panel, onClick = action { onDisplay(display.copy(grid = grid)) })
                }
                StarsDetailMenuDivider()
                ArtistAlbumSorts.forEachIndexed { index, choice ->
                    if (index == 1) StarsMenuContinuation()
                    val selected = display.sort.option == choice
                    val direction = display.sort.copy(option = choice).directionLabelRes()
                    GlasmioMenuItem(title = stringResource(choice.label), checked = selected, reserveIconSpace = false,
                        subtitle = direction?.takeIf { selected }?.let { stringResource(it) },
                        rowHeight = optionRow + if (selected) subtitleExtra else 0.dp,
                        compactMultiline = true, horizontalPadding = 1.dp, backdrop = panel,
                        onClick = action { onDisplay(display.copy(sort = display.sort.select(choice))) })
                }
            }
        }
    }
}
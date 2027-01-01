package mx.starsplayer.music

import androidx.compose.ui.layout.LayoutCoordinates
import androidx.core.view.WindowInsetsCompat
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material3.Icon
import io.github.neoruaa.glasmio.glass.GlasmioMenuAnchorState
import io.github.neoruaa.glasmio.glass.glasmioMenuAnchor
import androidx.compose.ui.semantics.hideFromAccessibility
import mx.starsplayer.music.ui.theme.StarsGlassMenu
import mx.starsplayer.music.ui.theme.StarsOverlappingMenu
import mx.starsplayer.music.ui.theme.starsOverlappingMenuWidth
import mx.starsplayer.music.ui.theme.StarsMenuFullRows
import mx.starsplayer.music.ui.theme.StarsMenuContinuation
import mx.starsplayer.music.ui.theme.StarsMenuDivider
import mx.starsplayer.music.ui.theme.starsMenuContentScroll
import mx.starsplayer.music.ui.theme.LocalStarsMenuOwnsScroll
import io.github.neoruaa.glasmio.ui.GlasmioMenuItem
import io.github.neoruaa.glasmio.ui.GlasmioMenuCompactAction
import io.github.neoruaa.glasmio.ui.glasmioCompactMenuHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.*
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import kotlin.math.roundToInt
import mx.starsplayer.music.ui.theme.PlayerGlassMenuTheme
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.core.LocalGlassColors
import mx.starsplayer.music.ui.theme.StarsGlass
import io.github.neoruaa.glasmio.glass.rememberGlasmioMenuAnchorState
import mx.starsplayer.music.scrollbar.GlasmioVerticalScrollBar
import androidx.navigation3.runtime.NavEntry

internal val SongMenuWidth = 204.dp
private val SongMenuRowInset = 13.dp
private val SongMenuIconGap = 8.dp
internal val PlayerMenuDividerHeight = 20.5.dp
internal fun playerMenuRowHeight(fontScale: Float) = maxOf(38f, 17f * fontScale + 12f).dp

@Composable
internal fun playerMenuSubtitleHeight(menuWidth: androidx.compose.ui.unit.Dp, title: String, subtitle: String) =
    glasmioCompactMenuHeight(menuWidth, title, listOf(subtitle), SongMenuRowInset, SongMenuIconGap, StarsGlass.songMenuMaxTextLines) - 20.dp
private const val SongMenuAlbumIcon = "stars.song.album"
private const val PlayerNavigationAlbumIcon = "stars.player.navigation.album"

@Composable
internal fun PlayerMenuDivider(before: androidx.compose.ui.unit.Dp = 10.dp, after: androidx.compose.ui.unit.Dp = 10.dp) {
    Spacer(Modifier.height(before))
    StarsMenuDivider(inset = 8.dp)
    Spacer(Modifier.height(after))
}

@Composable
internal fun PlayerMenuItem(title: String, icon: String?, onClick: () -> Unit, subtitle: String? = null,
    backdrop: io.github.neoruaa.glasmio.glass.render.Backdrop, destructive: Boolean = false,
    modifier: Modifier = Modifier, enabled: Boolean = true,
    drawableOverride: Int? = null, checked: Boolean? = null, reserveIconSpace: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
) {
    val drawable = drawableOverride ?: when (icon) {
        ArtistIconName -> R.drawable.icon_song_menu_artist
        SongMenuAlbumIcon -> R.drawable.icon_song_menu_album
        PlayerNavigationAlbumIcon -> R.drawable.icon_ref_album
        "text.badge.plus" -> R.drawable.icon_song_menu_playlist
        "badge.plus.radiowaves.right" -> R.drawable.icon_song_menu_station
        "info.circle" -> R.drawable.icon_song_menu_credits

        "minus.circle" -> R.drawable.icon_song_menu_remove_playlist
        "pin" -> R.drawable.icon_menu_pin_outline
        "pin.slash" -> R.drawable.icon_menu_unpin_outline
        "play.next" -> R.drawable.icon_menu_album_play_next
        "play.later" -> R.drawable.icon_menu_album_play_later
        "trash" -> R.drawable.icon_menu_delete_outline
        else -> null
    }
    GlasmioMenuItem(title = title, onClick = onClick, checked = checked, systemName = icon,
        subtitle = subtitle, backdrop = backdrop, compactMultiline = true, destructive = destructive,
        maxCompactLines = StarsGlass.songMenuMaxTextLines, modifier = modifier, enabled = enabled,
        horizontalPadding = SongMenuRowInset, iconGap = SongMenuIconGap, iconSize = 17.dp,
        reserveIconSpace = reserveIconSpace, trailing = trailing,
        icon = when (icon) {
            "hand.thumbsdown", "hand.thumbsdown.slash" -> { { CalibratedMenuGlyph(icon, 18.dp) } }
            "pencil" -> { { CalibratedMenuGlyph(icon) } }
            else -> drawable?.let { resource ->
                { SongMenuGlyph(resource, destructive, menuDrawableSize(resource, 20.dp)) }
            }
        },
    )
}

@Composable
internal fun CalibratedMenuGlyph(symbol: String, size: Dp = 20.dp) {
    io.github.neoruaa.glasmio.icons.SfIcon(
        symbol, null, size = size,
        weight = androidx.compose.ui.text.font.FontWeight.Medium,
        tint = LocalGlassColors.current.content,
    )
}

@Composable
internal fun SongMenuGlyph(resource: Int, destructive: Boolean = false, size: Dp = 20.dp) {
    Icon(painterResource(resource), contentDescription = null, modifier = Modifier.size(size),
        tint = if (destructive) io.github.neoruaa.glasmio.core.LocalGlassColors.current.destructive else GlasmioTheme.colors.content)
}

@Composable
private fun RowScope.SongMenuQuickAction(
    title: String, systemName: String, onClick: () -> Unit, enabled: Boolean = true,
    icon: (@Composable () -> Unit)? = null,
) {
    GlasmioMenuCompactAction(title, systemName, onClick, enabled = enabled,
        modifier = Modifier.weight(1f).fillMaxHeight(), iconGap = 1.dp, labelLineHeight = 12.sp, icon = icon)
}

internal val LocalQueueActionNotice = compositionLocalOf<(Int) -> Unit> { {} }
internal val LocalOpenSongPlaylist = compositionLocalOf<(DeviceSong) -> Unit> { {} }
internal val LocalOpenSongCredits = compositionLocalOf<(DeviceSong) -> Unit> { {} }
internal val LocalOpenSongAlbum = compositionLocalOf<(DeviceSong) -> Unit> { {} }
internal val LocalOpenSongArtist = compositionLocalOf<(HubGroup) -> Unit> { {} }
internal val LocalSongMenuDestinations = compositionLocalOf<(DeviceSong) -> SongMenuDestinations> { { SongMenuDestinations() } }

@Composable
private fun SongMenuContent(song: DeviceSong?, backdrop: io.github.neoruaa.glasmio.glass.render.Backdrop, close: () -> Unit,
    inLibrary: Boolean, onAdd: (DeviceSong) -> Unit, onRemove: (DeviceSong) -> Unit,
    onBaselineHeightChanged: (Int) -> Unit = {}, onPreviewHeightChanged: (Int) -> Unit = {},
    onOpenAlbum: (DeviceSong) -> Unit,
    onOpenPlaylist: (DeviceSong) -> Unit, onOpenCredits: (DeviceSong) -> Unit, showCredits: Boolean,
    destinations: SongMenuDestinations, activateArtistRow: () -> Unit, artistRowModifier: Modifier,
    submenuVisible: Boolean, artistSubtitle: String?,
    onRemovePlaylist: ((DeviceSong) -> Unit)? = null,
    onEditCredits: ((DeviceSong) -> Unit)? = null,
    queueMoveToTop: (() -> Unit)? = null, queueContext: Boolean = false,
) {
    val playback = DevicePlayback.get(LocalContext.current.applicationContext)
    val notifyQueue = LocalQueueActionNotice.current
    val pinPreferences = LocalContext.current.applicationContext.getSharedPreferences("stars_player_song_library", android.content.Context.MODE_PRIVATE)
    val pinRevision = rememberPinPreferenceRevision(pinPreferences)
    val pinned = remember(pinRevision, song?.id) { song?.id?.let { songPinned(pinPreferences, it) } == true }
    val canPlayLater = songCanAddToManualQueue(playback.queue, song?.id)
    val isCurrentSong = song != null && playback.queue.current?.id == song.id
    val liked = song?.id in playback.favoriteIds
    val reduced = song?.id in playback.reducedSongIds
    val quickActions: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!inLibrary && song != null) {
                SongMenuQuickAction(stringResource(R.string.menu_add), "plus.circle.fill", {
                    onAdd(song)
                    close()
                }) { SongMenuGlyph(R.drawable.icon_song_menu_add) }
            }
            SongMenuQuickAction(stringResource(if (liked) R.string.library_unlove else R.string.menu_love),
                if (liked) "star.slash" else "star.fill", {
                    song?.id?.let(playback::toggleFavorite)
                    close()
                }, icon = if (liked) { { CalibratedMenuGlyph("star.slash") } } else { { SongMenuGlyph(R.drawable.icon_song_menu_love) } })
            SongMenuQuickAction(stringResource(R.string.menu_share), "square.and.arrow.up.fill", {}, enabled = false) {
                SongMenuGlyph(R.drawable.icon_song_menu_share)
            }
        }
    }
    val commands = remember(song?.id, inLibrary, destinations, onRemovePlaylist != null, showCredits, onEditCredits != null, canPlayLater, isCurrentSong, queueMoveToTop != null, queueContext) {
        songMenuCommands(song != null, inLibrary, destinations.album != null,
            destinations.artists.isNotEmpty(), onRemovePlaylist != null, showCredits, onEditCredits != null, canPlayLater, isCurrentSong, queueMoveToTop != null, queueContext)
    }
    val previewRows = remember(commands) { IntArray(minOf(commands.size, StarsMenuFullRows)) }
    Column(Modifier.fillMaxWidth()
        .then(if (submenuVisible) Modifier.semantics { hideFromAccessibility() } else Modifier)
        .onSizeChanged { onBaselineHeightChanged(it.height) }) {
        commands.forEachIndexed { index, command ->
            Column(Modifier.fillMaxWidth().then(if (index < previewRows.size) Modifier.onSizeChanged {
                if (previewRows[index] != it.height) {
                    previewRows[index] = it.height
                    if (previewRows.all { height -> height > 0 }) onPreviewHeightChanged(previewRows.sum())
                }
            } else Modifier)) {
                if (songMenuDividerBefore(commands, index)) PlayerMenuDivider()
                when (command) {
                    SongMenuCommand.QuickActions -> quickActions()
                    SongMenuCommand.PinSong -> if (song != null) PlayerMenuItem(
                        stringResource(if (pinned) R.string.song_unpin else R.string.song_pin), if (pinned) "pin.slash" else "pin",
                        { togglePinnedSong(pinPreferences, song.id); close() }, backdrop = backdrop)
                    SongMenuCommand.AddPlaylist -> PlayerMenuItem(
                        stringResource(R.string.menu_add_playlist), "text.badge.plus", { close(); song?.let(onOpenPlaylist) }, backdrop = backdrop, enabled = song != null)
                    SongMenuCommand.EditCredits -> if (song != null && onEditCredits != null) PlayerMenuItem(
                        stringResource(R.string.playlist_edit), "pencil", { close(); onEditCredits(song) }, backdrop = backdrop)
                    SongMenuCommand.InsertNext -> if (song != null) PlayerMenuItem(
                        stringResource(R.string.album_play_next), "play.next", {
                            val before = playback.queue
                            val next = before.insertNext(listOf(song))
                            if (next != before) {
                                if (before.current == null) playback.playQueue(next.copy(source = null), true)
                                else playback.updateQueue(next)
                                notifyQueue(R.string.queue_notice_next)
                            }
                            close()
                        }, backdrop = backdrop, enabled = playback.queue.current?.id != song.id)
                    SongMenuCommand.PlayLater -> if (song != null) PlayerMenuItem(
                        stringResource(R.string.queue_add_menu), "play.later", {
                            val before = playback.queue
                            val next = if (songCanAddToManualQueue(before, song.id)) before.playLater(listOf(song)) else before
                            if (next != before) {
                                playback.updateQueue(next)
                                notifyQueue(R.string.queue_notice_added)
                            }
                            close()
                        },
                        backdrop = backdrop)
                    SongMenuCommand.MoveToTop -> PlayerMenuItem(
                        stringResource(R.string.queue_move_top), "play.next",
                        { close(); queueMoveToTop?.invoke() }, backdrop = backdrop)
                    SongMenuCommand.CreateStation -> PlayerMenuItem(
                        stringResource(R.string.menu_create_station), "badge.plus.radiowaves.right",
                        { close(); song?.let(playback::createArtistStation) }, backdrop = backdrop,
                        enabled = song?.let(::songStationArtistRoute) != null)
                    SongMenuCommand.OpenAlbum -> destinations.album?.let { album ->
                        PlayerMenuItem(stringResource(R.string.menu_go_album), SongMenuAlbumIcon, {
                            close()
                            song?.let(onOpenAlbum)
                        }, album.title, backdrop)
                    }
                    SongMenuCommand.OpenArtist -> PlayerMenuItem(
                        stringResource(R.string.menu_go_artist), ArtistIconName, activateArtistRow,
                        subtitle = artistSubtitle, backdrop = backdrop, modifier = artistRowModifier)
                    SongMenuCommand.Credits -> PlayerMenuItem(
                        stringResource(R.string.menu_credits), "info.circle", { close(); song?.let(onOpenCredits) }, backdrop = backdrop, enabled = song != null)
                    SongMenuCommand.SuggestLess -> PlayerMenuItem(
                        stringResource(if (reduced) R.string.menu_undo_less_recommended else R.string.menu_less_recommended),
                        if (reduced) "hand.thumbsdown.slash" else "hand.thumbsdown",
                        { song?.id?.let(playback::toggleReducedRecommendation); close() }, backdrop = backdrop, enabled = song != null)
                    SongMenuCommand.RemovePlaylist -> if (song != null && onRemovePlaylist != null) PlayerMenuItem(
                        stringResource(R.string.playlist_remove_track), "minus.circle", {
                            close()
                            onRemovePlaylist(song)
                        }, backdrop = backdrop, destructive = true)
                    SongMenuCommand.RemoveLibrary -> if (song != null) PlayerMenuItem(
                        stringResource(R.string.menu_remove_from_library), "trash", {
                            close()
                            onRemove(song)
                        }, backdrop = backdrop, destructive = true)
                }
            }
        }
    }
}

internal data class PlayerArtistMenuSpec(
    val backdrop: io.github.neoruaa.glasmio.glass.render.Backdrop,
    val enabled: Boolean, val above: Boolean, val below: Boolean,
    val destinations: (DeviceSong) -> SongMenuDestinations,
    val onAlbum: (DeviceSong) -> Unit,
    val onArtist: (HubGroup) -> Unit,
    val onControlInteraction: (Any, Boolean) -> Unit = { _, _ -> },
)

@Composable
internal fun PlayerArtistNavigationMenu(
    song: DeviceSong, spec: PlayerArtistMenuSpec, animationOrigin: () -> Offset?,
    anchor: @Composable (Modifier) -> Unit,
) {
    val destinations = remember(song, spec.destinations) { spec.destinations(song) }
    val artistRows = destinations.artists.map { false to it }
    val albumRows = listOfNotNull(destinations.album?.let { true to it })
    val rows = if (spec.above) albumRows + artistRows else artistRows + albumRows
    if (rows.isEmpty()) { anchor(Modifier); return }
    var expanded by remember(song.id) { mutableStateOf(false) }
    HoldLyricControlInteraction(expanded, spec.onControlInteraction)
    var openingOrigin by remember(song.id) { mutableStateOf<Offset?>(null) }
    var pending by remember(song.id) { mutableStateOf<(() -> Unit)?>(null) }
    LaunchedEffect(spec.enabled) { if (!spec.enabled) expanded = false }
    val menuWidth = SongMenuWidth
    val albumLabel = stringResource(R.string.menu_go_album)
    val artistLabel = stringResource(R.string.menu_go_artist)
    PlayerGlassMenuTheme {
        val height = glasmioCompactMenuHeight(menuWidth, artistLabel, rows.map { it.second.title },
            SongMenuRowInset, SongMenuIconGap, StarsGlass.songMenuMaxTextLines)
        val previewHeight = glasmioCompactMenuHeight(menuWidth, artistLabel,
            rows.take(StarsMenuFullRows).map { it.second.title }, SongMenuRowInset, SongMenuIconGap,
            StarsGlass.songMenuMaxTextLines)
        StarsGlassMenu(
            expanded = expanded, onExpandedChange = {
                if (it && !expanded) openingOrigin = animationOrigin()
                expanded = it
            },
            itemCount = rows.size, backdrop = spec.backdrop, menuWidth = menuWidth,
            heightOverride = height, previewHeight = previewHeight,
            forceAboveAnchor = spec.above, forceBelowAnchor = spec.below,
            alignToAnchorStart = true, adjacentAnchorGap = 5.dp, morphFromAnchor = false,
            animationOriginInWindow = openingOrigin,
            keepAnchorVisible = true, anchorEnabled = spec.enabled, allowNativeOutsideDrag = spec.below,
            onClosed = { val action = pending; pending = null; action?.invoke() },
            anchor = { open ->
                anchor(if (spec.enabled) Modifier.semantics { role = Role.Button }
                    .clickable(indication = null, interactionSource = null, onClick = open) else Modifier)
            },
        ) { panel, close ->
            rows.forEach { (isAlbum, group) ->
                PlayerMenuItem(if (isAlbum) albumLabel else artistLabel,
                    if (isAlbum) PlayerNavigationAlbumIcon else ArtistIconName, onClick = {
                        pending = if (isAlbum) ({ spec.onAlbum(song) }) else ({ spec.onArtist(group) })
                        close()
                    }, subtitle = group.title, backdrop = panel)
            }
        }
    }
}

@Composable
internal fun SharedSongMenu(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    song: DeviceSong?,
    inLibrary: Boolean,
    onAdd: (DeviceSong) -> Unit,
    onRemove: (DeviceSong) -> Unit,
    backdrop: io.github.neoruaa.glasmio.glass.render.Backdrop,
    forceAboveAnchor: Boolean,
    heightOverride: androidx.compose.ui.unit.Dp,
    menuWidth: androidx.compose.ui.unit.Dp,
    anchor: @Composable (onClick: () -> Unit) -> Unit,
    onBaselineHeightChanged: (Int) -> Unit = {},
    anchorEnabled: Boolean = true,
    externalMenuAnchor: GlasmioMenuAnchorState? = null,
    externalAnchorBounds: androidx.compose.ui.geometry.Rect? = null,
    onMenuClosed: () -> Unit = {},
    rowMenu: Boolean = false,
    hideMenuSurface: Boolean = false,
    allowNativeOutsideDrag: Boolean = false,
    elasticFrameOffset: ((Float) -> Float)? = null,
    onOpenAlbum: ((DeviceSong) -> Unit)? = null,
    onOpenPlaylist: ((DeviceSong) -> Unit)? = null,
    onOpenCredits: ((DeviceSong) -> Unit)? = null,
    showCredits: Boolean = true,
    onOpenArtist: ((HubGroup) -> Unit)? = null,
    menuDestinations: ((DeviceSong) -> SongMenuDestinations)? = null,
    showArtistSubtitle: Boolean = false,
    onRemovePlaylist: ((DeviceSong) -> Unit)? = null,
    onEditCredits: ((DeviceSong) -> Unit)? = null,
    contextPreview: ContextMenuPreview? = null,
    queueMoveToTop: (() -> Unit)? = null, queueContext: Boolean = false,
) {
    val elastic = remember(expanded) { mutableFloatStateOf(0f) }
    val openAlbum = onOpenAlbum ?: LocalOpenSongAlbum.current
    val openPlaylist = onOpenPlaylist ?: LocalOpenSongPlaylist.current
    val openCredits = onOpenCredits ?: LocalOpenSongCredits.current
    val openArtist = onOpenArtist ?: LocalOpenSongArtist.current
    val resolveDestinations = menuDestinations ?: LocalSongMenuDestinations.current
    val destinations = remember(song, resolveDestinations) { song?.let(resolveDestinations) ?: SongMenuDestinations() }
    val artists = destinations.artists
    val liveQueue = DevicePlayback.get(LocalContext.current.applicationContext).queue
    val canPlayLater = songCanAddToManualQueue(liveQueue, song?.id)
    val isCurrentSong = song != null && liveQueue.current?.id == song.id
    val commands = remember(song?.id, inLibrary, destinations, onRemovePlaylist != null, showCredits, onEditCredits != null, canPlayLater, isCurrentSong, queueMoveToTop != null, queueContext) {
        songMenuCommands(song != null, inLibrary, destinations.album != null,
            artists.isNotEmpty(), onRemovePlaylist != null, showCredits, onEditCredits != null, canPlayLater, isCurrentSong, queueMoveToTop != null, queueContext)
    }
    var previewRowsPx by remember(commands) { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val previewHeight = with(density) {
        if (previewRowsPx > 0) 20.dp + previewRowsPx.toDp()
        else {
            val shown = commands.take(StarsMenuFullRows)
            val rowHeight = playerMenuRowHeight(fontScale)
            20.dp + 48.dp + rowHeight * (shown.size - 1) +
                PlayerMenuDividerHeight * shown.indices.count { songMenuDividerBefore(shown, it) }
        }
    }
    val trailingAllowance = if (songMenuDividerBefore(commands, StarsMenuFullRows)) 15.5.dp else 0.dp
    val artistMenuAnchor = rememberGlasmioMenuAnchorState()
    var parentMenuRight by remember { mutableStateOf<Int?>(null) }
    val menuView = LocalView.current
    val screenPosition = remember { IntArray(2) }
    val windowPosition = remember { IntArray(2) }
    var submenuMounted by remember(song?.id) { mutableStateOf(false) }
    var submenuOpen by remember(song?.id) { mutableStateOf(false) }
    var pendingArtist by remember(song?.id) { mutableStateOf<HubGroup?>(null) }
    var pendingSongAction by remember(song?.id) { mutableStateOf<(() -> Unit)?>(null) }
    LaunchedEffect(expanded, artists.size) {
        if (!expanded || artists.size < 2) {
            submenuOpen = false
            if (!expanded) submenuMounted = false
        }
    }
    StarsGlassMenu(
        expanded = expanded,
        onExpandedChange = { if (!it && submenuOpen) submenuOpen = false else onExpandedChange(it) },
        itemCount = commands.size,
        backdrop = backdrop,
        forceAboveAnchor = forceAboveAnchor,
        heightOverride = heightOverride,
        menuWidth = menuWidth,
        contentOwnsScroll = true,
        previewHeight = previewHeight,
        previewTrailingAllowance = trailingAllowance,
        onElasticPull = { elastic.floatValue = it },
        anchorEnabled = anchorEnabled,
        menuAnchorState = externalMenuAnchor, contextPreview = contextPreview,
        externalAnchorBounds = externalAnchorBounds,
        hideMenuSurface = hideMenuSurface,
        allowNativeOutsideDrag = allowNativeOutsideDrag,
        elasticOffsetY = elasticFrameOffset?.let { limit -> { limit(elastic.floatValue) } },
        onMenuBoundsChanged = if (artists.size > 1) ({ bounds ->
            menuView.getLocationOnScreen(screenPosition)
            menuView.getLocationInWindow(windowPosition)
            parentMenuRight = (bounds.right - (screenPosition[0] - windowPosition[0])).roundToInt()
        }) else null,
        onClosed = {
            pendingArtist?.let { chosen ->
                pendingArtist = null
                openArtist(chosen)
            }
            val action = pendingSongAction
            pendingSongAction = null
            onMenuClosed()
            action?.invoke()
        },
        overlayContent = {
            if (submenuMounted) Box(Modifier.fillMaxSize().pointerInput(Unit) {
                detectTapGestures { submenuOpen = false }
            })
        },
        anchor = anchor,
    ) { menuBackdrop, close ->
        SongMenuContent(song, menuBackdrop, close, inLibrary, onAdd, onRemove, onBaselineHeightChanged,
            onPreviewHeightChanged = { previewRowsPx = it }, onOpenAlbum = openAlbum,
            onOpenPlaylist = { selected -> pendingSongAction = { openPlaylist(selected) } },
            onOpenCredits = { selected -> pendingSongAction = { openCredits(selected) } }, showCredits = showCredits,
            // A credit edit changes the existing page, not its navigation destination.
            // Start the body transition with the close request; its toolbar retains
            // the More anchor independently until the menu returns to that source.
            onEditCredits = onEditCredits, queueMoveToTop = queueMoveToTop, queueContext = queueContext,
            destinations = destinations, submenuVisible = submenuMounted, onRemovePlaylist = onRemovePlaylist,
            artistSubtitle = song?.artist?.takeIf { showArtistSubtitle && artists.isNotEmpty() && it.isNotBlank() },
            artistRowModifier = if (artists.size > 1) Modifier.glasmioMenuAnchor(artistMenuAnchor) else Modifier,
            activateArtistRow = {
                if (artists.size == 1) {
                    close()
                    openArtist(artists.single())
                } else if (artists.size > 1 && artistMenuAnchor.bounds != null) {
                    submenuMounted = true
                    submenuOpen = true
                }
            },
        )
    }
    if (submenuMounted) {
        val childScroll = rememberScrollState()
        val label = stringResource(R.string.menu_go_artist)
        val childWidth = starsOverlappingMenuWidth(menuWidth)
        val titles = artists.map(HubGroup::title)
        val childHeight = glasmioCompactMenuHeight(childWidth, label, titles,
            SongMenuRowInset, SongMenuIconGap, StarsGlass.songMenuMaxTextLines)
        val preview = glasmioCompactMenuHeight(childWidth, label, titles.take(StarsMenuFullRows),
            SongMenuRowInset, SongMenuIconGap, StarsGlass.songMenuMaxTextLines)

        StarsOverlappingMenu(
            expanded = expanded && submenuOpen,
            onExpandedChange = { submenuOpen = it },
            itemCount = artists.size, backdrop = backdrop, menuWidth = childWidth,
            menuAnchorState = artistMenuAnchor,
            targetRightInWindowPx = parentMenuRight,
            heightOverride = childHeight, previewHeight = preview,
            onClosed = {
                submenuMounted = false
                if (pendingArtist != null) onExpandedChange(false)
            },
        ) { childBackdrop, close ->
            Column(Modifier.fillMaxWidth().starsMenuContentScroll(childScroll, allowScrolling = true)) {
                artists.forEachIndexed { index, artist ->
                    if (index == StarsMenuFullRows) StarsMenuContinuation()
                    PlayerMenuItem(label, ArtistIconName, {
                        pendingArtist = artist
                        close()
                    }, artist.title, childBackdrop)
                }
            }
        }
    }
}

internal class SongRowMenuAnchor(val source: GlasmioMenuAnchorState) {
    var coordinates: LayoutCoordinates? = null

    fun bounds(): androidx.compose.ui.geometry.Rect? {
        val current = coordinates?.takeIf { it.isAttached } ?: return null
        val topLeft = current.positionInWindow()
        return androidx.compose.ui.geometry.Rect(
            topLeft.x, topLeft.y, topLeft.x + current.size.width, topLeft.y + current.size.height,
        ).takeUnless { it.isEmpty }
    }
}

internal class SongRowMenuRequest(
    val song: DeviceSong,
    val anchor: SongRowMenuAnchor,
    val context: androidx.compose.runtime.CompositionLocalContext,
    val backdrop: io.github.neoruaa.glasmio.glass.render.Backdrop,
    val onAdd: (DeviceSong) -> Unit,
    val onRemove: (DeviceSong) -> Unit,
    val onRemovePlaylist: ((DeviceSong) -> Unit)? = null,
    onEditCredits: ((DeviceSong) -> Unit)? = null,
    val preview: ContextMenuPreview? = null,
    val openAlbum: ((DeviceSong) -> Unit)? = null,
    val openPlaylist: ((DeviceSong) -> Unit)? = null,
    val openCredits: ((DeviceSong) -> Unit)? = null,
    val openArtist: ((HubGroup) -> Unit)? = null,
    val destinations: ((DeviceSong) -> SongMenuDestinations)? = null,
    val moveToTop: (() -> Unit)? = null,
)

internal class SongRowMenuSession(val request: SongRowMenuRequest, val bounds: androidx.compose.ui.geometry.Rect)

internal class SongRowMenuHostState {
    var selected by mutableStateOf<SongRowMenuSession?>(null)
        private set
    var expanded by mutableStateOf(false)
        private set
    private var pending: SongRowMenuRequest? = null

    fun open(request: SongRowMenuRequest) {
        if (selected != null) {
            // The outgoing popup owns its source until its close morph completes.
            if (!expanded) pending = request
            return
        }
        val bounds = request.preview?.original ?: request.anchor.bounds() ?: return
        selected = SongRowMenuSession(request, bounds)
        expanded = true
    }

    fun dismiss() { expanded = false }

    fun dismissForNavigation() {
        pending = null
        dismiss()
    }

    fun onClosed(session: SongRowMenuSession) {
        if (selected !== session) return
        selected = null
        val queued = pending
        pending = null
        if (queued != null) open(queued)
    }
}

internal val LocalSongRowMenus = compositionLocalOf<SongRowMenuHostState?> { null }

@Composable
internal fun SongRowMenuHost(host: SongRowMenuHostState, inLibrary: (DeviceSong) -> Boolean) {
    val session = host.selected ?: return
    val request = session.request
    key(session) {
        // Album/artist/search rows can supply different palettes and navigation
        // callbacks. The shared popup uses the origin row's exact environment.
        CompositionLocalProvider(request.context) {
            if (request.preview?.player == true) PlayerGlassMenuTheme {
                ActiveSongRowMenu(session, host, inLibrary(request.song))
            } else ActiveSongRowMenu(session, host, inLibrary(request.song))
        }
    }
}

@Composable
private fun ActiveSongRowMenu(session: SongRowMenuSession, host: SongRowMenuHostState, inLibrary: Boolean) {
    val request = session.request
    val expanded = host.expanded
    var menuBaselineRowsPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val viewport = LocalWindowInfo.current.containerSize

    val desiredHeight = with(density) {
        songMenuBaselineHeight(menuBaselineRowsPx, 10.dp.roundToPx(), 408.dp.toPx() * maxOf(1f, fontScale))
    }

    SharedSongMenu(
        expanded = expanded,
        onExpandedChange = { if (!it) host.dismiss() },
        song = request.song,
        inLibrary = inLibrary,
        onAdd = request.onAdd,
        onRemove = request.onRemove,
        onRemovePlaylist = request.onRemovePlaylist,
        onBaselineHeightChanged = { menuBaselineRowsPx = it },
        backdrop = request.backdrop,
        externalMenuAnchor = request.anchor.source,
        contextPreview = request.preview,
        onOpenAlbum = request.openAlbum, onOpenPlaylist = request.openPlaylist,
        onOpenCredits = request.openCredits, onOpenArtist = request.openArtist,
        menuDestinations = request.destinations, queueMoveToTop = request.moveToTop, queueContext = request.preview?.player == true,
        externalAnchorBounds = session.bounds,
        onMenuClosed = { host.onClosed(session) },
        forceAboveAnchor = session.bounds.center.y >= viewport.height / 2f,
        heightOverride = with(density) { desiredHeight.coerceAtLeast(1f).toDp() },
        rowMenu = true,
        menuWidth = SongMenuWidth,
        anchor = {},
    )
}



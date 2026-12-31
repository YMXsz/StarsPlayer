package mx.starsplayer.music

import android.content.SharedPreferences
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.res.stringResource
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.glass.rememberGlasmioMenuAnchorState
import io.github.neoruaa.glasmio.glass.glasmioMenuAnchor
import mx.starsplayer.music.ui.theme.StarsGlassMenu
import mx.starsplayer.music.ui.theme.StarsOverlappingMenu
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioMixedText as Text
import org.json.JSONArray

/** Root editing and its transient song destination share one capture in MainActivity's large navigation renderer. */
internal class LibraryRootEditorState(hiddenEntries: Set<String>, entryOrder: List<LibraryCategory>) {
    var hidden by mutableStateOf(hiddenEntries)
    var order by mutableStateOf(entryOrder)
    var draft by mutableStateOf<LibraryEntryDraft?>(null)
    var editingPins by mutableStateOf(false)
    var targetSongId by mutableStateOf<Long?>(null)
    val editing: Boolean get() = draft != null || editingPins

    fun cancelEditing() {
        draft = null
        editingPins = false
    }
}

internal const val LibraryPinOrderKey = "library_pin_order"
internal const val LibraryPinnedSongIdsKey = "pinned_song_ids"
internal const val LibraryPinHintDismissedKey = "library_pin_hint_dismissed"

internal fun pinnedSongKey(id: Long) = "pinnedSong:$id"

internal fun mergeLibraryPinOrder(saved: List<String>, available: List<String>): List<String> =
    (saved.filter { it in available } + available).distinct()

private fun SharedPreferences.libraryPinOrder(): List<String> = runCatching {
    val array = JSONArray(getString(LibraryPinOrderKey, "[]"))
    List(array.length()) { array.getString(it) }
}.getOrDefault(emptyList())

internal fun recordLibraryPin(preferences: SharedPreferences, key: String, pinned: Boolean) {
    val previous = preferences.libraryPinOrder()
    val next = if (pinned) (previous + key).distinct() else previous - key
    preferences.edit().putString(LibraryPinOrderKey, JSONArray(next).toString()).apply {
        if (pinned) putBoolean(LibraryPinHintDismissedKey, true)
    }.apply()
}

internal fun reconcileAlbumPinOrder(preferences: SharedPreferences, aliases: Map<String, String>) {
    val previous = preferences.libraryPinOrder()
    val next = previous.map { aliases[it] ?: it }.distinct()
    if (next != previous) preferences.edit().putString(LibraryPinOrderKey, JSONArray(next).toString()).apply()
}

internal fun songPinned(preferences: SharedPreferences, id: Long): Boolean =
    id.toString() in preferences.getStringSet(LibraryPinnedSongIdsKey, emptySet()).orEmpty()

internal fun togglePinnedSong(preferences: SharedPreferences, id: Long) =
    setPinnedSong(preferences, id, !songPinned(preferences, id))

internal fun setPinnedSong(preferences: SharedPreferences, id: Long, pinned: Boolean) {
    val old = preferences.getStringSet(LibraryPinnedSongIdsKey, emptySet()).orEmpty().toSet()
    val updated = if (pinned) old + id.toString() else old - id.toString()
    if (updated != old) preferences.edit().putStringSet(LibraryPinnedSongIdsKey, updated).apply()
    recordLibraryPin(preferences, pinnedSongKey(id), pinned)
}

/** A listener is shared by the visible controls instead of adding another captured root state. */
@Composable
internal fun rememberPinPreferenceRevision(preferences: SharedPreferences): Int {
    var revision by remember(preferences) { mutableIntStateOf(0) }
    DisposableEffect(preferences) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == LibraryPinOrderKey || key == LibraryPinnedSongIdsKey ||
                key == LibraryPinHintDismissedKey || key == "pinned_album_routes" || key == "pinned_artist_routes" ||
                key.startsWith("playlist_pinned:") || key == "favorite_playlist_pinned") revision++
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return revision
}

internal fun libraryPinColumns(landscape: Boolean) = if (landscape) 6 else 3

internal sealed interface PinnedLibraryItem {
    val key: String
    val title: String
    data class Song(val song: DeviceSong) : PinnedLibraryItem {
        override val key get() = pinnedSongKey(song.id)
        override val title get() = song.title
    }
    data class Group(val group: HubGroup, val artist: Boolean) : PinnedLibraryItem {
        override val key get() = group.route
        override val title get() = group.title
    }
    data class Playlist(val entry: LocalPlaylistEntry) : PinnedLibraryItem {
        override val key get() = entry.route
        override val title get() = entry.name
    }
}

@Composable
internal fun rememberPinnedLibraryItems(preferences: SharedPreferences, library: HubCatalog,
    playlists: List<LocalPlaylistEntry>): List<PinnedLibraryItem> {
    val revision = rememberPinPreferenceRevision(preferences)
    return remember(preferences, revision, library, playlists) {
        val albums = preferences.getStringSet("pinned_album_routes", emptySet()).orEmpty()
        val artists = preferences.getStringSet("pinned_artist_routes", emptySet()).orEmpty()
        val songs = preferences.getStringSet(LibraryPinnedSongIdsKey, emptySet()).orEmpty()
        val all = buildList<PinnedLibraryItem> {
            addAll(library.songs.filter { it.id.toString() in songs }.map { PinnedLibraryItem.Song(it) })
            addAll(library.albums.filter { it.route in albums }.map { PinnedLibraryItem.Group(it, false) })
            addAll(library.artists.filter { it.route in artists }.map { PinnedLibraryItem.Group(it, true) })
            addAll(playlists.filter { it.pinned && it.folderId == null }.map { PinnedLibraryItem.Playlist(it) })
        }.associateBy(PinnedLibraryItem::key)
        mergeLibraryPinOrder(preferences.libraryPinOrder(), all.keys.toList()).mapNotNull(all::get)
    }
}

internal fun libraryPinnedSongIndex(sections: List<SongSection>, id: Long, leadingRows: Int, headers: Boolean): Int? {
    var index = leadingRows
    sections.forEach { section ->
        if (headers) index++
        val found = section.songs.indexOfFirst { it.id == id }
        if (found >= 0) return index + found
        index += section.songs.size
    }
    return null
}

internal fun moveLibraryPinnedItem(order: List<String>, key: String, destination: Int): List<String> {
    val previous = order.indexOf(key)
    if (previous < 0 || order.isEmpty()) return order
    val target = destination.coerceIn(order.indices)
    return order.toMutableList().apply { removeAt(previous); add(target, key) }
}

@Composable
internal fun LibraryPinnedSection(
    preferences: SharedPreferences, pinned: List<PinnedLibraryItem>,
    landscape: Boolean, coverFor: (String) -> Uri?, albumIdsFor: (String) -> List<Long>,
    onOpen: (String) -> Unit, onPlay: (DeviceSong) -> Unit,
    onGoSong: (DeviceSong) -> Unit, backdrop: Backdrop, editing: Boolean = false,
    onUnpin: (PinnedLibraryItem) -> Unit = {},
) {
    val revision = rememberPinPreferenceRevision(preferences)
    val hintDismissed = remember(preferences, revision) { preferences.getBoolean(LibraryPinHintDismissedKey, false) }
    LaunchedEffect(pinned.isNotEmpty(), hintDismissed) {
        if (pinned.isNotEmpty() && !hintDismissed)
            preferences.edit().putBoolean(LibraryPinHintDismissedKey, true).apply()
    }
    AnimatedVisibility(pinned.isNotEmpty() || !hintDismissed, enter = expandVertically(), exit = shrinkVertically()) {
        val sides = phoneLandscapePageSides(18.dp)
        val animations = LocalStarsPlacementAnimations.current
        // Retain the outgoing pinned contents while the final row shrinks away.
        // This also prevents the dismissed hint reappearing inside its exit.
        var retainedPins by remember { mutableStateOf(pinned) }
        var previousKeys by remember { mutableStateOf(pinned.mapTo(mutableSetOf(), PinnedLibraryItem::key)) }
        val displayed = if (pinned.isEmpty() && hintDismissed) retainedPins else pinned
        SideEffect {
            if (pinned.isNotEmpty() && retainedPins != pinned) retainedPins = pinned
            val keys = pinned.mapTo(mutableSetOf(), PinnedLibraryItem::key)
            if (keys != previousKeys) previousKeys = keys
        }
        val sizeMotion = if (animations) Modifier.animateContentSize(tween(TrackItemFadeInMillis)) else Modifier
        BoxWithConstraints(Modifier.fillMaxWidth().then(sizeMotion).padding(start = sides.start, end = sides.end, top = 8.dp, bottom = 26.dp)) {
            if (displayed.isEmpty()) {
                val ink = GlasmioTheme.colors.content
                Row(Modifier.fillMaxWidth().heightIn(min = 94.dp).clip(RoundedCornerShape(22.dp))
                    .background(ink.copy(alpha = .045f)).padding(horizontal = 18.dp, vertical = 18.dp),
                    verticalAlignment = Alignment.Top) {
                    Box(Modifier.size(40.dp).background(ink.copy(alpha = .12f), CircleShape), contentAlignment = Alignment.Center) {
                        Icon(painterResource(R.drawable.icon_menu_pin_outline), null, Modifier.size(19.dp), tint = ink)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.library_pin_hint_title), color = ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(3.dp))
                        Text(stringResource(R.string.library_pin_hint_message), color = GlasmioTheme.colors.secondaryContent, fontSize = 12.sp)
                    }
                    Box(Modifier.size(26.dp).clip(CircleShape).background(ink.copy(alpha = .04f))
                        .clickable { preferences.edit().putBoolean(LibraryPinHintDismissedKey, true).apply() },
                        contentAlignment = Alignment.Center) {
                        SfIcon("xmark", stringResource(R.string.library_pin_hint_close), size = 13.dp, weight = FontWeight.SemiBold, tint = ink.copy(alpha = .5f))
                    }
                }
            } else {
                val columns = if (isTabletContentLayout()) (phoneLandscapeAlbumTiles()?.columns ?: 3).coerceIn(3, 6)
                    else libraryPinColumns(landscape)
                val spacing = 11.dp
                val size = (maxWidth - spacing * (columns - 1)) / columns
                var heldKey by remember { mutableStateOf<String?>(null) }
                val density = LocalDensity.current
                val pitchX = with(density) { (size + spacing).toPx() }
                val pitchY = with(density) { (size + 36.dp).toPx() }
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    displayed.chunked(columns).forEachIndexed { index, row ->
                        Row(Modifier.fillMaxWidth().zIndex(if (row.any { it.key == heldKey }) 1f else 0f), horizontalArrangement = Arrangement.spacedBy(spacing,
                            if (index == 0 && row.size < columns) Alignment.CenterHorizontally else Alignment.Start)) {
                            row.forEach { item -> key(item.key) {
                                val alpha = remember(item.key) {
                                    Animatable(if (animations && item.key !in previousKeys && pinned.isNotEmpty()) 0f else 1f)
                                }
                                LaunchedEffect(alpha, animations) {
                                    if (animations) alpha.animateTo(1f, tween(TrackItemFadeInMillis)) else alpha.snapTo(1f)
                                }
                                var dragOffset by remember(item.key) { mutableStateOf(Offset.Zero) }
                                val dragging = heldKey == item.key
                                val offset by animateOffsetAsState(dragOffset, if (dragging) snap() else spring(dampingRatio = .72f), label = "pin drag")
                                val lift by animateFloatAsState(if (dragging) 1f else 0f, spring(dampingRatio = .78f), label = "pin lift")
                                val insert = Modifier.graphicsLayer { this.alpha = alpha.value }
                                val pixels = with(LocalDensity.current) { size.roundToPx() }
                                val shape = RoundedCornerShape(7.dp)
                                val frame = Modifier.size(size).shadow(5.dp, shape, clip = false)
                                val editDrag = if (!editing) Modifier else Modifier.pointerInput(item.key, displayed.map { it.key }, pitchX, pitchY) {
                                    detectDragGestures(
                                        onDragStart = { heldKey = item.key },
                                        onDragCancel = { heldKey = null; dragOffset = Offset.Zero },
                                        onDragEnd = {
                                            val order = displayed.map { it.key }
                                            val from = order.indexOf(item.key)
                                            val target = from + (dragOffset.x / pitchX).roundToInt() +
                                                (dragOffset.y / pitchY).roundToInt() * columns
                                            val next = moveLibraryPinnedItem(order, item.key, target)
                                            if (next != order) preferences.edit().putString(LibraryPinOrderKey, JSONArray(next).toString()).apply()
                                            heldKey = null; dragOffset = Offset.Zero
                                        },
                                    ) { change, delta -> change.consume(); dragOffset += delta }
                                }
                                Box(Modifier.width(size).zIndex(if (dragging) 2f else 0f)
                                    .graphicsLayer { translationX = offset.x; translationY = offset.y; scaleX = 1f + .05f * lift; scaleY = scaleX }
                                    .shadow(8.dp * lift, RoundedCornerShape(8.dp), clip = false)
                                    .background((if (GlasmioTheme.colors.isDark) Color(0xFF2C2C2E) else Color.White).copy(alpha = lift.coerceIn(0f, 1f)), RoundedCornerShape(8.dp))
                                    .then(editDrag)) {
                                when (item) {
                                    is PinnedLibraryItem.Song -> PinnedSongTile(item.song, preferences, size, frame, insert,
                                        editing, backdrop, { onGoSong(item.song) }, { onPlay(item.song) }, { onUnpin(item) })
                                    is PinnedLibraryItem.Group -> {
                                        val route = if (item.artist) libraryArtistDetailRoute(item.group.route) else item.group.route
                                        val origin = rememberAlbumOrigin(route, 7.dp)
                                        val centered = rememberCenteredCardOpen(route, onOpen)
                                        Column(insert.width(size).then(if (editing) Modifier else Modifier.albumPreviewAction(item.group, pinnedAlbum = !item.artist) { if (item.artist) centered() else origin.open(onOpen) }),
                                            horizontalAlignment = Alignment.CenterHorizontally) {
                                            if (item.artist) ArtistListCover(item.group.route, Modifier.size(size))
                                            else origin.Artwork(item.group.cover, frame, pixels)
                                            PinLabel(item.title)
                                        }
                                    }
                                    is PinnedLibraryItem.Playlist -> {
                                        val origin = rememberPlaylistEntryOrigin(item.entry, 7.dp)
                                        Column(insert.width(size).then(if (editing) Modifier else Modifier.clickable { origin.open(onOpen) }), horizontalAlignment = Alignment.CenterHorizontally) {
                                            PlaylistEntryArtwork(item.entry, coverFor, albumIdsFor, origin, frame, size)
                                            PinLabel(item.title)
                                        }
                                    }
                                }
                                androidx.compose.animation.AnimatedVisibility(editing && pinned.any { it.key == item.key }, Modifier.align(Alignment.TopStart),
                                    enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.scaleIn(),
                                    exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.scaleOut()) {
                                    // Keep the actual hit area inside its tile. The badge's paint
                                    // overhangs the corner, but its center is safely tappable.
                                    Box(Modifier.size(32.dp).clickable(interactionSource = null, indication = null) { onUnpin(item) }) {
                                        Box(Modifier.offset((-6).dp, (-6).dp).size(23.dp).shadow(2.dp, CircleShape)
                                            .background(if (GlasmioTheme.colors.isDark) Color(0xFF55555A) else Color(0xFFE5E5EA), CircleShape),
                                            contentAlignment = Alignment.Center) {
                                            val label = when (item) {
                                                is PinnedLibraryItem.Song -> R.string.song_unpin
                                                is PinnedLibraryItem.Group -> if (item.artist) R.string.artist_unpin else R.string.album_unpin
                                                is PinnedLibraryItem.Playlist -> R.string.playlist_unpin
                                            }
                                            SfIcon("minus", stringResource(label), size = 12.dp, tint = GlasmioTheme.colors.content)
                                        }
                                    }
                                }
                                }
                            } }
                        }
                    }
                }
            }
        }
    }
}

internal fun libraryPinTapActionKey(id: Long) = "library_pin_tap_play:$id"

@Composable
private fun PinnedSongTile(
    song: DeviceSong, preferences: SharedPreferences, size: Dp, frame: Modifier, modifier: Modifier,
    editing: Boolean, backdrop: Backdrop, goSong: () -> Unit, playSong: () -> Unit, unpin: () -> Unit,
) {
    val source = remember(song.id) { ContextPreviewSource() }
    var preview by remember(song.id) { mutableStateOf<ContextMenuPreview?>(null) }
    var expanded by remember(song.id) { mutableStateOf(false) }
    var pending by remember(song.id) { mutableStateOf<(() -> Unit)?>(null) }
    var tapsPlay by remember(song.id) { mutableStateOf(preferences.getBoolean(libraryPinTapActionKey(song.id), false)) }
    val openAlbum = LocalOpenSongAlbum.current
    val playback = DevicePlayback.get(LocalContext.current.applicationContext)
    val notifyQueue = LocalQueueActionNotice.current
    val actionAnchor = rememberGlasmioMenuAnchorState()
    var childMounted by remember { mutableStateOf(false) }
    var childOpen by remember { mutableStateOf(false) }
    var parentRight by remember { mutableStateOf<Int?>(null) }
    val goLabel = stringResource(R.string.library_pin_go_song)
    val playLabel = stringResource(R.string.player_play)
    val tapLabel = stringResource(R.string.library_pin_tap_action)
    val menuWidth = SongMenuWidth
    val rowHeight = playerMenuRowHeight(LocalDensity.current.fontScale)
    val subtitleHeight = playerMenuSubtitleHeight(menuWidth, tapLabel, if (tapsPlay) playLabel else goLabel)
    val press = if (editing) Modifier else Modifier.contextPreviewSource(source).combinedClickable(
        onClick = { if (tapsPlay) playSong() else goSong() },
        onLongClick = {
            source.songPreview(song, open = { openAlbum(song) }, kind = ContextPreviewKind.Cover, sourceArtSize = size, sourceInset = 0.dp)?.let {
                preview = it.copy(matchMenuWidth = true); expanded = true
            }
        },
    )
    Column(modifier.width(size).then(press), horizontalAlignment = Alignment.CenterHorizontally) {
        SongThumbnail(song.albumId, frame, corner = 7.dp, gridSong = song)
        PinLabel(song.title)
    }
    val context = preview
    if (context != null) {
        val parentInk by animateFloatAsState(if (childOpen) .42f else 1f, tween(150), label = "pin parent menu dim")
        val parentRow = Modifier.graphicsLayer { alpha = parentInk }
        val canInsert = playback.queue.current?.id != song.id
        val rowCount = if (canInsert) 4 else 3
        StarsGlassMenu(expanded = expanded, onExpandedChange = {
            expanded = it
            if (!it) childOpen = false
        }, itemCount = rowCount, menuWidth = menuWidth, heightOverride = 20.dp + rowHeight * (rowCount - 1) + subtitleHeight + PlayerMenuDividerHeight * (rowCount - 1), backdrop = backdrop,
            contextPreview = context, onMenuBoundsChanged = { parentRight = it.right.toInt() },
            onClosed = {
                preview = null
                childOpen = false; childMounted = false
                val action = pending
                pending = null
                action?.invoke()
            }
        ) { panel, close ->
            PlayerMenuItem(title = playLabel, icon = "play", backdrop = panel, modifier = parentRow,
                drawableOverride = R.drawable.icon_pin_menu_play_outline,
                onClick = { pending = playSong; close() })
            PlayerMenuDivider()
            if (canInsert) {
            PlayerMenuItem(title = stringResource(R.string.album_play_next), icon = "play.next", backdrop = panel, modifier = parentRow,
                onClick = {
                    pending = {
                        val before = playback.queue
                        val next = before.insertNext(listOf(song))
                        if (next != before) {
                            if (before.current == null) playback.playQueue(next.copy(source = null), true)
                            else playback.updateQueue(next)
                            notifyQueue(R.string.queue_notice_next)
                        }
                    }
                    close()
                })
            PlayerMenuDivider()
            }
            PlayerMenuItem(title = tapLabel, icon = "hand.tap", subtitle = if (tapsPlay) playLabel else goLabel,
                modifier = parentRow.glasmioMenuAnchor(actionAnchor), backdrop = panel,
                drawableOverride = R.drawable.icon_pin_menu_hand_tap_outline,
                trailing = { SfIcon("chevron.right", null, size = 12.dp, tint = GlasmioTheme.colors.content) },
                onClick = { if (actionAnchor.bounds != null) { childMounted = true; childOpen = true } })
            PlayerMenuDivider()
            PlayerMenuItem(title = stringResource(R.string.song_unpin), icon = "pin.slash", backdrop = panel, modifier = parentRow,
                onClick = { pending = unpin; close() })
        }
        if (childMounted) {
            StarsOverlappingMenu(expanded = expanded && childOpen, onExpandedChange = { childOpen = it },
                itemCount = 3, menuWidth = menuWidth, heightOverride = 20.dp + subtitleHeight + rowHeight * 2 + PlayerMenuDividerHeight,
                menuAnchorState = actionAnchor, targetRightInWindowPx = parentRight, backdrop = backdrop,
                onClosed = { childMounted = false }) { panel, close ->
                fun select(play: Boolean) {
                    preferences.edit().putBoolean(libraryPinTapActionKey(song.id), play).apply()
                    tapsPlay = play
                    close()
                }
                PlayerMenuItem(title = tapLabel, icon = "hand.tap", subtitle = if (tapsPlay) playLabel else goLabel, backdrop = panel,
                    drawableOverride = R.drawable.icon_pin_menu_hand_tap_outline,
                    trailing = { SfIcon("chevron.down", null, size = 12.dp, tint = GlasmioTheme.colors.content) },
                    onClick = close)
                PlayerMenuDivider()
                PlayerMenuItem(title = goLabel, icon = null, backdrop = panel, checked = !tapsPlay, reserveIconSpace = false,
                    onClick = { select(false) })
                PlayerMenuItem(title = playLabel, icon = null, backdrop = panel, checked = tapsPlay, reserveIconSpace = false,
                    onClick = { select(true) })
            }
        }
    }
}

internal enum class PinnedAlbumTapAction { Go, Play, Shuffle }
internal fun pinnedAlbumTapActionKey(route: String) = "library_pin_album_tap:$route"
internal fun pinnedAlbumTapAction(value: String?): PinnedAlbumTapAction =
    PinnedAlbumTapAction.entries.firstOrNull { it.name == value } ?: PinnedAlbumTapAction.Go

@Composable
internal fun PinnedAlbumContextMenu(
    actions: AlbumDetailActions, expanded: Boolean, onExpandedChange: (Boolean) -> Unit,
    backdrop: Backdrop, preview: ContextMenuPreview, onClosed: () -> Unit,
) {
    val route = requireNotNull(preview.pinnedAlbumRoute)
    val preferences = LocalContext.current.applicationContext
        .getSharedPreferences("stars_player_song_library", android.content.Context.MODE_PRIVATE)
    var choice by remember(route) { mutableStateOf(pinnedAlbumTapAction(preferences.getString(pinnedAlbumTapActionKey(route), null))) }
    var pending by remember(route) { mutableStateOf<(() -> Unit)?>(null) }
    val actionAnchor = rememberGlasmioMenuAnchorState()
    var childMounted by remember { mutableStateOf(false) }
    var childOpen by remember { mutableStateOf(false) }
    var parentRight by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(expanded) { if (!expanded) childOpen = false }
    val goLabel = stringResource(R.string.menu_go_album)
    val playLabel = stringResource(R.string.player_play)
    val shuffleLabel = stringResource(R.string.library_shuffle_play)
    val tapLabel = stringResource(R.string.library_pin_tap_action)
    val selectedLabel = when (choice) {
        PinnedAlbumTapAction.Go -> goLabel
        PinnedAlbumTapAction.Play -> playLabel
        PinnedAlbumTapAction.Shuffle -> shuffleLabel
    }
    val menuWidth = SongMenuWidth
    val rowHeight = playerMenuRowHeight(LocalDensity.current.fontScale)
    val subtitleHeight = playerMenuSubtitleHeight(menuWidth, tapLabel, selectedLabel)
    val parentInk by animateFloatAsState(if (childOpen) .42f else 1f, tween(150), label = "pinned album parent dim")
    val parentRow = Modifier.graphicsLayer { alpha = parentInk }
    StarsGlassMenu(expanded = expanded, onExpandedChange = onExpandedChange,
        itemCount = 5, menuWidth = menuWidth, heightOverride = 20.dp + rowHeight * 4 + subtitleHeight + PlayerMenuDividerHeight * 3,
        backdrop = backdrop, contextPreview = preview, onMenuBoundsChanged = { parentRight = it.right.toInt() },
        onClosed = {
            val action = pending
            pending = null
            onClosed()
            action?.invoke()
        }
    ) { panel, close ->
        PlayerMenuItem(title = playLabel, icon = "play", backdrop = panel, modifier = parentRow,
            enabled = actions.play != null, drawableOverride = R.drawable.icon_pin_menu_play_outline,
            onClick = { pending = { actions.play?.invoke(false) }; close() })
        PlayerMenuItem(title = shuffleLabel, icon = "shuffle", backdrop = panel, modifier = parentRow,
            enabled = actions.play != null,
            onClick = { pending = { actions.play?.invoke(true) }; close() })
        PlayerMenuDivider()
        PlayerMenuItem(title = stringResource(R.string.album_play_next), icon = "play.next", backdrop = panel, modifier = parentRow,
            onClick = { pending = actions.insertNext; close() })
        PlayerMenuDivider()
        PlayerMenuItem(title = tapLabel, icon = "hand.tap", subtitle = selectedLabel, modifier = parentRow.glasmioMenuAnchor(actionAnchor),
            backdrop = panel, drawableOverride = R.drawable.icon_pin_menu_hand_tap_outline,
            trailing = { SfIcon("chevron.right", null, size = 12.dp, tint = GlasmioTheme.colors.content) },
            onClick = { if (actionAnchor.bounds != null) { childMounted = true; childOpen = true } })
        PlayerMenuDivider()
        PlayerMenuItem(title = stringResource(R.string.album_unpin), icon = "pin.slash", backdrop = panel, modifier = parentRow,
            onClick = { pending = actions.pin; close() })
    }
    if (childMounted) {
        StarsOverlappingMenu(expanded = expanded && childOpen, onExpandedChange = { childOpen = it },
            itemCount = 4, menuWidth = menuWidth, heightOverride = 20.dp + subtitleHeight + rowHeight * 3 + PlayerMenuDividerHeight,
            menuAnchorState = actionAnchor, targetRightInWindowPx = parentRight, backdrop = backdrop,
            onClosed = { childMounted = false }) { panel, close ->
            PlayerMenuItem(title = tapLabel, icon = "hand.tap", subtitle = selectedLabel, backdrop = panel,
                drawableOverride = R.drawable.icon_pin_menu_hand_tap_outline,
                trailing = { SfIcon("chevron.down", null, size = 12.dp, tint = GlasmioTheme.colors.content) },
                onClick = close)
            PlayerMenuDivider()
            listOf(PinnedAlbumTapAction.Go to goLabel, PinnedAlbumTapAction.Play to playLabel, PinnedAlbumTapAction.Shuffle to shuffleLabel).forEach { (value, label) ->
                PlayerMenuItem(title = label, icon = null, backdrop = panel, checked = choice == value, reserveIconSpace = false,
                    onClick = {
                        preferences.edit().putString(pinnedAlbumTapActionKey(route), value.name).apply()
                        choice = value
                        close()
                    })
            }
        }
    }
}

@Composable
private fun PinLabel(title: String) {
    Text(title, Modifier.fillMaxWidth().padding(top = 4.dp), color = GlasmioTheme.colors.content,
        textAlign = TextAlign.Center, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
}
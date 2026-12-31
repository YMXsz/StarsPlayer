package mx.starsplayer.music

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import io.github.neoruaa.glasmio.ui.GlasmioMixedText as Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioAlertDialog
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import java.text.Collator
import java.util.Locale

private const val PlaylistFolderPrefix = "localPlaylistFolder/"
internal fun playlistFolderRoute(id: String) = PlaylistFolderPrefix + id
internal fun playlistFolderId(route: String) =
    route.takeIf { it.startsWith(PlaylistFolderPrefix) }?.removePrefix(PlaylistFolderPrefix)?.takeIf { it.isNotBlank() }

internal fun isPlaylistCollectionRoute(route: String) =
    route == LibraryCategory.Playlists.route || playlistFolderId(route) != null

internal data class LocalPlaylistFolder(val id: String, val name: String, val parent: String?, val created: Long)

internal data class PlaylistFolderView(
    val filter: LibraryFilter = LibraryFilter.All,
    val order: LibrarySortOrder = LibrarySortOrder(LibrarySort.PlaylistType),
    val grid: Boolean = false,
)

internal data class PlaylistFolderActions(
    val rename: () -> Unit, val move: () -> Unit, val delete: () -> Unit, val canMove: Boolean,
)

internal fun playlistFolderDestinations(folder: LocalPlaylistFolder, folders: List<LocalPlaylistFolder>): List<String?> {
    val byId = folders.associateBy { it.id }
    fun isOutsideSubtree(id: String?): Boolean {
        var cursor = id
        val seen = mutableSetOf<String>()
        while (cursor != null) {
            if (cursor == folder.id || !seen.add(cursor)) return false
            cursor = byId[cursor]?.parent
        }
        return true
    }
    return (listOf<String?>(null) + folders.map { it.id }).filter { id ->
        id != folder.parent && isOutsideSubtree(id) &&
            folders.none { it.id != folder.id && it.parent == id && it.name.equals(folder.name, ignoreCase = true) }
    }
}

internal fun playlistFolderSubtree(folderId: String, folders: List<LocalPlaylistFolder>): Set<String> {
    val byParent = folders.groupBy(LocalPlaylistFolder::parent)
    val subtree = mutableSetOf<String>()
    val pending = ArrayDeque<String>().apply { add(folderId) }
    while (pending.isNotEmpty()) {
        val id = pending.removeFirst()
        if (subtree.add(id)) byParent[id].orEmpty().forEach { pending.add(it.id) }
    }
    return subtree
}

internal fun android.content.SharedPreferences.Editor.removePlaylistMetadata(key: String) {
    for (prefix in listOf("cover:", "playlist_created:", "playlist_played:", "playlist_updated:",
        "playlist_pinned:", "playlist_reduced:", "playlist_tracks:", "playlist_track_order:", "playlist_parent:", "playlist_discovery_source:")) {
        remove(prefix + key)
    }
}
internal fun android.content.SharedPreferences.Editor.removeLibraryContents(
    playlistKeys: Iterable<String>, sync: LibrarySync,
) {
    remove("song_ids")
    remove("library_added_times")
    remove("local_playlists")
    remove("local_playlist_folders")
    remove("local_playlist_favorites")
    playlistKeys.forEach { removePlaylistMetadata(it) }
    remove("library_sync_imported")
    if (sync.enabled) putStringSet("library_sync_seen", sync.seen.mapTo(hashSetOf(), Long::toString))
    else remove("library_sync_seen")
}

internal fun encodePlaylistFolders(folders: List<LocalPlaylistFolder>): String = JSONArray().apply {
    folders.forEach { folder ->
        put(JSONObject().put("id", folder.id).put("name", folder.name)
            .put("parent", folder.parent ?: JSONObject.NULL).put("created", folder.created))
    }
}.toString()

internal fun decodePlaylistFolders(data: String?): List<LocalPlaylistFolder> = runCatching {
    val values = JSONArray(data ?: "[]")
    (0 until values.length()).mapNotNull { index ->
        val value = values.optJSONObject(index) ?: return@mapNotNull null
        LocalPlaylistFolder(value.optString("id"), value.optString("name"),
            if (value.isNull("parent")) null else value.optString("parent").takeIf(String::isNotBlank),
            value.optLong("created")).takeIf { it.id.isNotBlank() && it.name.isNotBlank() }
    }.distinctBy(LocalPlaylistFolder::id)
}.getOrDefault(emptyList())

internal data class LocalPlaylistEntry(
    val name: String,
    val parent: String?,
    val folderId: String? = null,
    val added: Long = 0,
    val updated: Long = added,
    val lastPlayed: Long = 0,
    val favorite: Boolean = false,
    val pinned: Boolean = false,
    val systemFavorite: Boolean = false,
    val artworkTemplate: PlaylistCoverTemplate? = null,
) {
    val route get() = if (systemFavorite) FavoriteSongsPlaylistRoute else folderId?.let(::playlistFolderRoute) ?: localPlaylistRoute(name)
}

internal fun localPlaylistEntriesIn(
    entries: List<LocalPlaylistEntry>, parent: String?, filter: LibraryFilter,
    order: LibrarySortOrder, locale: Locale,
): List<LocalPlaylistEntry> {
    val children = entries.groupBy(LocalPlaylistEntry::parent)
    fun matches(entry: LocalPlaylistEntry, seen: Set<String>): Boolean {
        if (filter == LibraryFilter.All) return true
        val folder = entry.folderId
        if (folder == null) return entry.favorite || entry.systemFavorite
        return folder !in seen && children[folder].orEmpty().any { matches(it, seen + folder) }
    }
    val nameOrder = compareBy<LocalPlaylistEntry, String>(Collator.getInstance(locale), LocalPlaylistEntry::name)
    val comparator = when (order.option) {
        LibrarySort.Title -> nameOrder
        LibrarySort.Added -> compareByDescending(LocalPlaylistEntry::added)
        LibrarySort.Updated -> compareByDescending(LocalPlaylistEntry::updated)
        LibrarySort.LastPlayed -> compareByDescending(LocalPlaylistEntry::lastPlayed)
        LibrarySort.PlaylistType -> compareBy<LocalPlaylistEntry> { it.folderId == null }.then(nameOrder)
        else -> nameOrder
    }
    return order.applyTo(children[parent].orEmpty().filter { matches(it, emptySet()) }.sortedWith(comparator))
        .sortedWith(compareBy<LocalPlaylistEntry> { !it.pinned }.thenBy { !it.systemFavorite })
}

@Composable
internal fun PlaylistCollectionPage(
    title: String, entries: List<LocalPlaylistEntry>, list: LazyListState, top: Dp, bottom: Dp,
    grid: Boolean, folderPlaylistCounts: Map<String, Int>, coverFor: (String) -> Uri?,
    albumIdsFor: (String) -> List<Long>, onBrowse: () -> Unit,
    onResetFilter: (() -> Unit)? = null, insideFolder: Boolean = false, search: LibraryListSearchState? = null, onOpen: (String) -> Unit,
) {
    val ground = starsPageBackground()
    val landscape = isPhoneLandscapeLayout()
    val sideInsets = phoneLandscapePageSides(18.dp).contentPadding(0.dp)
    val direction = androidx.compose.ui.platform.LocalLayoutDirection.current
    val tiles = phoneLandscapeAlbumTiles(); val tileSize = tiles?.artwork ?: 0.dp
    val gridWidth = phoneLandscapeViewportWidth() - (sideInsets.calculateStartPadding(direction) - LocalTabletViewportStart.current()) -
        sideInsets.calculateEndPadding(direction)
    val columns = tiles?.columns ?: 2
    val query = search?.query.orEmpty()
    val shown = remember(entries, query) { if (query.isBlank()) entries else entries.filter { libraryListMatches(query, it.name) } }
    val gridRows = remember(shown, columns) { shown.chunked(columns) }
    CollectionScrollChrome(title, list, top, Modifier.fillMaxSize().background(ground), search = search) { titleProgress ->
        StarsScrollableBody {
            LazyColumn(Modifier.fillMaxSize(), state = list,
                contentPadding = PaddingValues(top = libraryCollectionBodyTop(top, landscape), bottom = bottom)) {
                if (!landscape) item(LibraryBigTitleSlot) {
                    LibraryListHeading(title, search, { titleProgress.value })
                }
                if (search != null) item(LibrarySearchSlot) { LibrarySearchHeader(search) }
                if (shown.isEmpty() && query.isNotBlank()) item("library-search-empty") {
                    Box(animateTrackItem()) { LibraryListNoResults() }
                }
                if (grid) {
                    items(gridRows, key = { "grid:" + it.first().route }, contentType = { "playlist-grid-row" }) { pair ->
                        Row(animateTrackItem().fillMaxWidth().padding(sideInsets).padding(vertical = 7.dp),
                            horizontalArrangement = Arrangement.spacedBy(if (landscape) LandscapeAlbumCardGap else 12.dp)) {
                            val presented = rememberPreviouslyPresentedRowKeys(pair.map { it.route })
                            pair.forEach { entry ->
                                key(entry.route) {
                                    val origin = rememberPlaylistEntryOrigin(entry, 8.dp)
                                    Column((if (landscape) Modifier.width(tileSize) else Modifier.weight(1f))
                                        .animateRowInsertion(entry.route !in presented)
                                        .starsButtonAction(feedback = false) { origin.open(onOpen) }) {
                                        PlaylistEntryArtwork(entry, coverFor, albumIdsFor, origin, Modifier.fillMaxWidth().aspectRatio(1f),
                                            if (landscape) tileSize else gridWidth / columns)
                                        Spacer(Modifier.height(6.dp))
                                        PlaylistEntryLabel(entry, folderPlaylistCounts)
                                    }
                                }
                            }
                            if (!landscape) repeat(columns - pair.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                } else {
                    itemsIndexed(shown, key = { _, entry -> entry.route }) { index, entry ->
                        val size = if (landscape) 46.dp else 58.dp
                        val labelGap = 11.dp
                        val origin = rememberPlaylistEntryOrigin(entry, 5.dp)
                        Column(animateTrackItem().padding(sideInsets)) {
                            Row(Modifier.fillMaxWidth().starsButtonAction(feedback = false) { origin.open(onOpen) }
                                .padding(vertical = if (landscape) 5.dp else 7.dp),
                                horizontalArrangement = Arrangement.spacedBy(labelGap),
                                verticalAlignment = Alignment.CenterVertically) {
                                PlaylistEntryArtwork(entry, coverFor, albumIdsFor, origin, Modifier.size(size), size)
                                Column(Modifier.weight(1f)) { PlaylistEntryLabel(entry, folderPlaylistCounts) }
                                if (entry.favorite) SfIcon("star.fill", null, size = 14.dp,
                                    tint = GlasmioTheme.colors.secondaryContent)
                                EntryChevron(Modifier.padding(end = 2.dp), GlasmioTheme.colors.content.copy(alpha = .24f))
                            }
                            if (index < shown.lastIndex) {
                                HorizontalPlaylistEntryDivider(start = size + labelGap)
                            }
                        }
                    }
                }
            }
            LibraryEmptyOverlay(shown.isEmpty() && query.isBlank(), LibraryCategory.Playlists, top, bottom, onBrowse, onResetFilter,
                descriptionOverride = R.string.library_playlist_folder_empty.takeIf { insideFolder })
        }
    }
}

@Composable
private fun HorizontalPlaylistEntryDivider(start: Dp) {
    Box(Modifier.fillMaxWidth().padding(start = start).height(.65.dp)
        .background(GlasmioTheme.colors.separator))
}

@Composable
private fun PlaylistEntryLabel(entry: LocalPlaylistEntry, counts: Map<String, Int>) {
    Text(entry.name, fontSize = 15.sp, color = GlasmioTheme.colors.content,
        maxLines = 1, overflow = TextOverflow.Ellipsis)
    entry.folderId?.let { folder ->
        val count = counts[folder] ?: 0
        Text(pluralStringResource(R.plurals.playlist_folder_playlist_count, count, count),
            fontSize = 14.sp, color = GlasmioTheme.colors.secondaryContent,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

internal fun playlistFolderPlaylistCounts(entries: List<LocalPlaylistEntry>): Map<String, Int> =
    entries.asSequence().filter { it.folderId == null }.mapNotNull(LocalPlaylistEntry::parent)
        .groupingBy { it }.eachCount()

@Composable
internal fun PlaylistArtworkPlaceholder(modifier: Modifier, folder: Boolean = false) {
    val ink = GlasmioTheme.colors.content
    BoxWithConstraints(modifier.background(ink.copy(alpha = .085f).compositeOver(starsPageBackground())), contentAlignment = Alignment.Center) {
        val size = minOf(maxWidth, maxHeight) * .43f
        if (folder) Icon(painterResource(R.drawable.icon_ref_playlist_folder), null, Modifier.size(size),
            tint = ink.copy(alpha = .24f))
        else LibraryCategoryGlyph(LibraryCategory.Playlists, size, ink.copy(alpha = .24f))
    }
}

@Composable
internal fun rememberPlaylistEntryOrigin(entry: LocalPlaylistEntry, corner: Dp): AlbumOrigin =
    rememberAlbumOrigin(entry.route, corner, fallback = { PlaylistArtworkPlaceholder(it) })

@Composable
internal fun PlaylistEntryArtwork(
    entry: LocalPlaylistEntry, coverFor: (String) -> Uri?, albumIdsFor: (String) -> List<Long>,
    origin: AlbumOrigin, modifier: Modifier, size: Dp,
) {
    if (entry.systemFavorite) {
        FavoritePlaylistCover(modifier, tile = true)
    } else if (entry.folderId != null) {
        val corner = if (size >= 64.dp) 8.dp else 5.dp
        val shape = remember(corner) { RoundedCornerShape(corner) }
        PlaylistArtworkPlaceholder(modifier.clip(shape).listArtworkOutline(shape, listArtworkOnDarkSurface()),
            folder = true)
    } else {
        val cover = coverFor(entry.name)
        val generated = remember(cover, entry.route, entry.artworkTemplate) {
            if (cover == null) generatedPlaylistArtwork((entry.artworkTemplate ?: playlistCoverTemplate(entry.route, entry.name)).palette) else null
        }
        origin.Artwork(cover, modifier, with(LocalDensity.current) { size.roundToPx() }, generated = generated)
    }
}

@Composable
internal fun PlaylistFolderDialog(
    visible: Boolean, existing: List<String>, backdrop: Backdrop,
    onDismiss: () -> Unit, initialName: String? = null, onCreate: (String) -> Unit,
) {
    var name by rememberSaveable(initialName) { mutableStateOf(initialName.orEmpty()) }
    LaunchedEffect(visible) { if (!visible) name = initialName.orEmpty() }
    val normalized = localPlaylistName(name)
    val canCreate = visible && normalized.isNotEmpty() && existing.none { it.equals(normalized, ignoreCase = true) }
    val keyboard = LocalSoftwareKeyboardController.current
    val create: () -> Unit = { if (canCreate) { keyboard?.hide(); onCreate(normalized) } }
    val dismiss: () -> Unit = { keyboard?.hide(); onDismiss() }
    val title = stringResource(if (initialName == null) R.string.library_playlist_folder_title else R.string.library_playlist_folder_rename)
    val prompt = stringResource(R.string.library_playlist_folder_prompt)
    val placeholder = stringResource(R.string.library_playlist_folder_name)
    val ink = GlasmioTheme.colors.content
    val muted = GlasmioTheme.colors.secondaryContent
    GlasmioAlertDialog(
        visible = visible, title = title, backdrop = backdrop, onDismissRequest = dismiss,
        modifier = Modifier.widthIn(max = 264.dp),
        titleContent = {
            Column(Modifier.fillMaxWidth()) {
                Text(title, color = ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(3.dp))
                Text(prompt, color = muted, fontSize = 14.sp)
            }
        },
    ) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        val isDark = GlasmioTheme.colors.isDark
        SideEffect {
            window?.let { WindowCompat.getInsetsController(it, it.decorView).isAppearanceLightStatusBars = !isDark }
        }
        val focus = remember { FocusRequester() }
        val ime = LocalSoftwareKeyboardController.current
        LaunchedEffect(visible) { if (visible) { delay(220); focus.requestFocus(); ime?.show() } }
        BasicTextField(
            value = name, onValueChange = { name = it.take(80) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).focusRequester(focus),
            singleLine = true, textStyle = TextStyle(color = ink, fontSize = 16.sp),
            cursorBrush = SolidColor(GlasmioTheme.colors.accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { create() }),
            decorationBox = { field ->
                Box(Modifier.fillMaxWidth().heightIn(min = 44.dp)
                    .background(ink.copy(alpha = .09f), RoundedCornerShape(24.dp)).padding(horizontal = 14.dp),
                    contentAlignment = Alignment.CenterStart) {
                    if (name.isEmpty()) Text(placeholder, color = muted, fontSize = 16.sp)
                    field()
                }
            },
        )
        Spacer(Modifier.height(17.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FolderDialogButton(stringResource(android.R.string.cancel), true, dismiss)
            FolderDialogButton(stringResource(if (initialName == null) R.string.library_playlist_create else R.string.library_playlist_folder_rename), canCreate, create)
        }
    }
}

@Composable
private fun RowScope.FolderDialogButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    val ink = GlasmioTheme.colors.content
    val dark = GlasmioTheme.colors.isDark
    Box(
        Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(24.dp))
            .background(ink.copy(alpha = if (dark) .16f else .07f))
            .starsButtonAction(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (enabled) ink else GlasmioTheme.colors.secondaryContent,
            fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

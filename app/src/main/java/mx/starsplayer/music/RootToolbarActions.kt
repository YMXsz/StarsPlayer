package mx.starsplayer.music

import android.net.Uri
import androidx.compose.ui.text.input.TextFieldValue
import io.github.neoruaa.glasmio.ui.GlasmioAlertDialog
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonSpec
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonRole
import io.github.neoruaa.glasmio.ui.GlasmioAlertFieldGroup
import io.github.neoruaa.glasmio.ui.GlasmioAlertTextField
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
import io.github.neoruaa.glasmio.ui.GlasmioMixedText as Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.neoruaa.glasmio.core.GlasmioTheme
import mx.starsplayer.music.ui.theme.StarsTextButton as TextButton
import java.net.URLDecoder
import java.net.URLEncoder

internal enum class RootToolbarPanel { Profile, NewPlaylist, NewPlaylistFolder }

internal fun localPlaylistName(input: String): String = input.trim().take(80)
internal fun encodeLocalPlaylists(names: List<String>): String =
    names.joinToString("|") { URLEncoder.encode(it, "UTF-8") }
internal fun decodeLocalPlaylists(stored: String?): List<String> =
    stored.orEmpty().split('|').mapNotNull { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrNull() }
        .filter(String::isNotBlank).distinct()

internal fun visibleLibraryCategories(hidden: Set<String>): List<LibraryCategory> =
    LibraryCategory.mobileEntries.filterNot { it.route in hidden }

@Composable
internal fun ProfileToolbarGlyph(accessible: Boolean = true) {
    val label = stringResource(R.string.home_user)
    Box(
        Modifier.size(36.dp)
            .then(if (accessible) Modifier.semantics { contentDescription = label } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(R.drawable.icon_ref_home_profile),
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = GlasmioTheme.colors.content,
        )
    }
}

@Composable
internal fun LibraryRootActionGlyph(create: Boolean, modifier: Modifier = Modifier, accessible: Boolean = true) {
    val label = stringResource(if (create) R.string.library_new_playlist else R.string.library_entry_settings)
    Icon(
        painterResource(if (create) R.drawable.icon_ref_new_playlist else R.drawable.icon_ref_library_settings),
        contentDescription = label.takeIf { accessible }, modifier = modifier.size(if (create) 18.dp else 20.dp), tint = GlasmioTheme.colors.content,
    )
}

@Composable
internal fun ProfileEditDialog(profile: String, visible: Boolean, backdrop: io.github.neoruaa.glasmio.glass.render.Backdrop, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(profile)) }
    LaunchedEffect(visible) { if (visible) name = TextFieldValue(profile) }
    GlasmioAlertDialog(
        visible = visible, backdrop = backdrop, onDismissRequest = onDismiss, title = stringResource(R.string.home_user),
        buttons = listOf(
            GlasmioAlertButtonSpec(stringResource(android.R.string.cancel), onDismiss, GlasmioAlertButtonRole.Cancel),
            GlasmioAlertButtonSpec(stringResource(R.string.welcome_done), { onSave(localPlaylistName(name.text)) }),
        ),
    ) {
        GlasmioAlertFieldGroup {
            GlasmioAlertTextField(name, { if (it.text.length <= 80) name = it }, placeholder = stringResource(R.string.home_display_name))
        }
    }
}
@Composable
internal fun LocalPlaylistCover(uri: Uri, size: Dp) {
    ListArtworkThumbnail(uri, Modifier.size(size), corner = 5.dp, pixels = 384,
        missingBackground = GlasmioTheme.colors.separator) {
        LibraryCategoryGlyph(LibraryCategory.Playlists, size * .56f, GlasmioTheme.colors.content)
    }
}

internal fun libraryComposerRoute(name: String): String = "libraryComposer/" + encodeLocalPlaylists(listOf(name))

@Composable
internal fun LibraryAdditionalCollection(
    category: LibraryCategory, catalog: HubCatalog, top: Dp, bottom: Dp,
    onOpen: (String) -> Unit, row: @Composable (DeviceSong, List<DeviceSong>) -> Unit,
    onBrowse: () -> Unit,
    onResetFilter: (() -> Unit)? = null,
    composer: String? = null,
    list: LazyListState,
    search: LibraryListSearchState? = null,
) {
    val title = composer ?: stringResource(category.title)
    val landscape = isPhoneLandscapeLayout()
    val entries = remember(category, catalog, composer) {
        when (category) {
            LibraryCategory.Genres -> catalog.genres.map { it.route to it.title }

            LibraryCategory.Composers -> if (composer != null) emptyList()
                else catalog.songs.mapNotNull { knownMusicMetadata(it.composer) }.distinct().sorted()
                    .map { libraryComposerRoute(it) to it }
            else -> emptyList()
        }
    }
    val tracks = remember(catalog, category, composer) {
        when {
            composer != null -> catalog.songs.filter { knownMusicMetadata(it.composer) == composer }

            else -> emptyList()
        }
    }

    val query = search?.query.orEmpty()
    val shownEntries = remember(entries, query) { if (query.isBlank()) entries else entries.filter { libraryListMatches(query, it.second) } }
    val shownTracks = remember(tracks, query) { if (query.isBlank()) tracks else tracks.filter { libraryListMatches(query, it.title, it.album, it.artist) } }
    CollectionScrollChrome(title, list, top, Modifier.fillMaxSize().background(starsPageBackground()), search = search) { progress ->
        StarsScrollableBody {
            LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(top = libraryCollectionBodyTop(top, landscape), bottom = bottom)) {
                if (!landscape) item(LibraryBigTitleSlot) {
                    LibraryListHeading(title, search, { progress.value })
                }
                if (search != null) item(LibrarySearchSlot) { LibrarySearchHeader(search) }
                if (shownEntries.isEmpty() && shownTracks.isEmpty() && query.isNotBlank()) item("library-search-empty") {
                    LibraryListNoResults()
                }
                items(shownEntries, key = { it.first }) { (destination, label) ->
                    val origin = rememberAlbumOrigin(destination)
                    val album = catalog.groups[destination]?.takeIf { destination.startsWith("hubAlbum:") }
                    Column(animateTrackItem().padding(phoneLandscapeSideInsets().contentPadding(24.dp))) {
                        Row(Modifier.fillMaxWidth().height(if (landscape) 44.dp else 51.dp).then(if (album != null) Modifier.albumPreviewAction(album) { origin.open(onOpen) } else Modifier.clickable { origin.open(onOpen) }),
                            verticalAlignment = Alignment.CenterVertically) {
                            if (album != null) origin.Artwork(album.cover, Modifier.size(36.dp), 144)
                            else LibraryCategoryGlyph(category, 24.dp, GlasmioTheme.colors.content)
                            Text(label, Modifier.weight(1f).padding(start = 10.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            EntryChevron()
                        }
                        Spacer(Modifier.fillMaxWidth().padding(start = if (album != null) 46.dp else 34.dp)
                            .height(.5.dp).background(GlasmioTheme.colors.separator))
                    }
                }
                items(shownTracks, key = DeviceSong::id) { song -> Box(animateTrackItem()) { row(song, shownTracks) } }
            }
            LibraryEmptyOverlay(shownEntries.isEmpty() && shownTracks.isEmpty() && query.isBlank(), category, top, bottom, onBrowse, onResetFilter)
        }
    }
}

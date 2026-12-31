package mx.starsplayer.music

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.icons.SfIcon
import mx.starsplayer.music.ui.theme.StarsGlassMenu
import java.util.Locale

@Composable
internal fun LibraryRecommendationPage(
    recommendations: List<SavedRecommendation>, catalog: HubCatalog, list: LazyListState,
    top: Dp, bottom: Dp, grid: Boolean, filter: LibraryFilter, sort: LibrarySortOrder, locale: Locale,
    search: LibraryListSearchState?, backdrop: Backdrop, onOpen: (String) -> Unit,
    onBrowse: () -> Unit, onResetFilter: (() -> Unit)?, onFavorite: (String) -> Unit, onRemove: (String) -> Unit,
) {
    val landscape = isPhoneLandscapeLayout()
    val sideInsets = phoneLandscapePageSides(18.dp).contentPadding(0.dp)
    val direction = LocalLayoutDirection.current
    val tiles = phoneLandscapeAlbumTiles(); val tileSize = tiles?.artwork ?: 0.dp
    val gridWidth = phoneLandscapeViewportWidth() - (sideInsets.calculateStartPadding(direction) - LocalTabletViewportStart.current()) - sideInsets.calculateEndPadding(direction)
    val columns = tiles?.columns ?: 2
    val title = stringResource(R.string.library_recommendations)
    val query = search?.query.orEmpty()
    val shown = remember(recommendations, filter, sort, locale, query) {
        orderedRecommendations(recommendations, filter, sort, locale).filter { libraryListMatches(query, it.title, it.subtitle) }
    }
    CollectionScrollChrome(title, list, top, Modifier.fillMaxSize().background(starsPageBackground()), search = search) { titleProgress ->
        StarsScrollableBody {
            LazyColumn(Modifier.fillMaxSize(), state = list,
                contentPadding = PaddingValues(top = libraryCollectionBodyTop(top, landscape), bottom = bottom)) {
                if (!landscape) item(LibraryBigTitleSlot) { LibraryListHeading(title, search, { titleProgress.value }) }
                if (search != null) item(LibrarySearchSlot) { LibrarySearchHeader(search) }
                if (shown.isEmpty() && query.isNotBlank()) item("library-search-empty") { Box(animateTrackItem()) { LibraryListNoResults() } }
                if (grid) items(shown.chunked(columns), key = { "recommendation-grid:" + it.first().route }) { page ->
                    Row(animateTrackItem().fillMaxWidth().padding(sideInsets).padding(vertical = 7.dp), horizontalArrangement = Arrangement.spacedBy(if (landscape) LandscapeAlbumCardGap else 12.dp)) {
                        val presented = rememberPreviouslyPresentedRowKeys(page.map { it.route })
                        page.forEach { record ->
                            key(record.route) {
                                val entry = remember(record, catalog) { record.entry(catalog) }
                                val origin = rememberAlbumOrigin(record.route)
                                val style = homeRecommendationStyle(record.source)
                                val phase = remember(origin, style) { style?.let(origin::recommendationPhase) }
                                Column((if (landscape) Modifier.width(tileSize) else Modifier.weight(1f))
                                    .animateRowInsertion(record.route !in presented)) {
                                    RecommendationMenu(record, backdrop, { onFavorite(record.source) }, { onRemove(record.source) }) { open ->
                                        Column(Modifier.fillMaxWidth().combinedClickable(onClick = { origin.openRecommendation { onOpen(record.route) } }, onLongClick = open)) {
                                            HomeSavedRecommendationArtwork(entry, origin.recommendationAnchor(Modifier.fillMaxWidth().aspectRatio(1f)), sharedPhase = phase)
                                            Column(Modifier.padding(top = 5.dp)) { RecommendationLabel(record) }
                                        }
                                    }
                                }
                            }
                        }
                        if (!landscape) repeat(columns - page.size) { Spacer(Modifier.weight(1f)) }
                    }
                } else items(shown, key = SavedRecommendation::route) { record ->
                    val entry = remember(record, catalog) { record.entry(catalog) }
                    val size = if (landscape) 46.dp else 58.dp
                    val origin = rememberAlbumOrigin(record.route)
                    val style = homeRecommendationStyle(record.source)
                    val phase = remember(origin, style) { style?.let(origin::recommendationPhase) }
                    Column(animateTrackItem().padding(sideInsets)) {
                        RecommendationMenu(record, backdrop, { onFavorite(record.source) }, { onRemove(record.source) }) { open ->
                            Row(Modifier.fillMaxWidth().combinedClickable(onClick = { origin.openRecommendation { onOpen(record.route) } }, onLongClick = open)
                                .padding(vertical = if (landscape) 5.dp else 7.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                                HomeSavedRecommendationArtwork(entry, origin.recommendationAnchor(Modifier.size(size)), sharedPhase = phase)
                                Column(Modifier.weight(1f)) { RecommendationLabel(record) }
                                if (record.favorite) SfIcon("star.fill", null, size = 14.dp, tint = GlasmioTheme.colors.secondaryContent)
                                EntryChevron(tint = GlasmioTheme.colors.content.copy(alpha = .24f))
                            }
                        }
                        Spacer(Modifier.fillMaxWidth().padding(start = size + 11.dp).height(.65.dp).background(GlasmioTheme.colors.separator))
                    }
                }
            }
            LibraryEmptyOverlay(shown.isEmpty() && query.isBlank(), LibraryCategory.Recommendations, top, bottom, onBrowse, onResetFilter)
        }
    }
}

@Composable
private fun RecommendationLabel(record: SavedRecommendation) {
    MixedMusicText(record.title, fontSize = 15.sp, color = GlasmioTheme.colors.content,
        maxLines = 1, overflow = TextOverflow.Ellipsis)
    val relative = android.text.format.DateUtils.getRelativeTimeSpanString(record.updated, System.currentTimeMillis(), android.text.format.DateUtils.MINUTE_IN_MILLIS).toString()
    MixedMusicText(stringResource(R.string.playlist_updated_relative, relative), fontSize = 13.sp, color = GlasmioTheme.colors.secondaryContent,
        maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun RecommendationMenu(record: SavedRecommendation, backdrop: Backdrop, favorite: () -> Unit, remove: () -> Unit, anchor: @Composable (() -> Unit) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    var pendingRemove by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    StarsGlassMenu(expanded, { expanded = it }, 2, backdrop, menuWidth = 205.dp,
        onClosed = { if (pendingRemove) { pendingRemove = false; confirm = true } },
        morphFromAnchor = false, anchor = anchor) { panel, close ->
        StarsDetailMenuAction(if (record.favorite) R.string.library_unlove else R.string.menu_love, panel, 44.dp,
            { close(); favorite() }, drawable = R.drawable.icon_song_menu_love)
        StarsDetailMenuDivider()
        StarsDetailMenuAction(R.string.recommendation_remove, panel, 44.dp,
            { pendingRemove = true; close() }, drawable = R.drawable.icon_menu_delete_outline, destructive = true)
    }
    HistoryStyleConfirmDialog(confirm, backdrop, stringResource(R.string.recommendation_remove_question),
        stringResource(android.R.string.cancel), stringResource(R.string.recommendation_remove),
        onNeutral = { confirm = false }, onDestructive = { confirm = false; remove() }, onBack = { confirm = false })
}

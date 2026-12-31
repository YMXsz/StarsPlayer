package mx.starsplayer.music

import android.icu.text.AlphabeticIndex
import android.icu.text.Collator
import android.icu.util.ULocale
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items as shelfItems
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.zIndex
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.items
import io.github.neoruaa.glasmio.ui.GlasmioMixedText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.neoruaa.glasmio.core.GlasmioTheme
import mx.starsplayer.music.scrollbar.GlasmioVerticalScrollBar
import java.util.Locale

internal data class SongSection(val label: String, val songs: List<DeviceSong>)

private fun libraryIndexLocale(locale: Locale) =
    if (locale.language == "zh") ULocale.SIMPLIFIED_CHINESE else ULocale.forLocale(locale)

// ICU rule compilation is expensive on its first use. These instances are
// immutable and safe to share between sorting and index generation.
private object LibraryIndexResources {
    private val collators = LinkedHashMap<Locale, Collator>(4, .75f, true)
    private val indexes = LinkedHashMap<Locale, AlphabeticIndex.ImmutableIndex<Any>>(4, .75f, true)
 
    @Synchronized fun collator(locale: Locale): Collator =
        collators.getOrPut(locale) {
            Collator.getInstance(libraryIndexLocale(locale)).freeze()
        }.also { if (collators.size > 4) collators.remove(collators.keys.first()) }
 
    @Synchronized fun index(locale: Locale): AlphabeticIndex.ImmutableIndex<Any> =
        indexes.getOrPut(locale) {
            AlphabeticIndex<Any>(libraryIndexLocale(locale)).addLabels(Locale.ENGLISH).buildImmutableIndex()
        }.also { if (indexes.size > 4) indexes.remove(indexes.keys.first()) }
 }
 
internal fun libraryIndexCollator(locale: Locale): Collator = LibraryIndexResources.collator(locale)

private class LibraryLetterBuckets(locale: Locale) {
    private val index = LibraryIndexResources.index(locale)

    fun ordinal(value: String): Int {
        val name = value.trim()
        if (name.isEmpty()) return Int.MAX_VALUE
        val ordinal = index.getBucketIndex(name)
        val bucket = index.getBucket(ordinal)
        return if (bucket?.labelType == AlphabeticIndex.Bucket.LabelType.NORMAL) ordinal else Int.MAX_VALUE
    }

    fun label(ordinal: Int): String = if (ordinal == Int.MAX_VALUE) "#" else index.getBucket(ordinal).label
}

internal fun librarySongSections(songs: List<DeviceSong>, locale: Locale, byTitle: Boolean = false): List<SongSection> {
    if (songs.isEmpty()) return emptyList()
    val index = LibraryLetterBuckets(locale)
    val collator = libraryIndexCollator(locale)
    fun sortName(song: DeviceSong) = if (byTitle) song.title else song.artists.firstOrNull().orEmpty()
    return songs.sortedWith { first, second ->
        val byName = collator.compare(sortName(first), sortName(second))
        if (byName != 0) byName else {
            val bySong = collator.compare(first.title, second.title)
            if (bySong != 0) bySong else first.id.compareTo(second.id)
        }
    }.groupBy { song -> index.ordinal(sortName(song)) }
        .toSortedMap()
        .map { (ordinal, group) -> SongSection(index.label(ordinal), group) }
}

internal data class LibraryLetterAnchor(val label: String, val row: Int)

internal fun showLibraryLetterIndex(visibleItemCount: Int): Boolean = visibleItemCount > 20

internal fun libraryLetterAnchors(labels: List<String>, leadingItems: Int): List<LibraryLetterAnchor> =
    labels.mapIndexed { index, label -> LibraryLetterAnchor(label, leadingItems + index) }.distinctBy { it.label }

internal fun <T> libraryNameAnchors(
    rows: List<T>, locale: Locale, leadingItems: Int, name: (T) -> String,
): List<LibraryLetterAnchor> {
    if (rows.isEmpty()) return emptyList()
    val buckets = LibraryLetterBuckets(locale)
    return libraryLetterAnchors(rows.map { buckets.label(buckets.ordinal(name(it))) }, leadingItems)
}

internal fun librarySectionAnchors(sections: List<SongSection>, leadingItems: Int): List<LibraryLetterAnchor> {
    var row = leadingItems
    return sections.map { LibraryLetterAnchor(it.label, row).also { _ -> row += it.songs.size + 1 } }
}

private val RecentAlbumsEditPlacement = tween<androidx.compose.ui.unit.IntOffset>(
    440, easing = CubicBezierEasing(.58f, 0f, .82f, .40f),
)

@Composable
private fun LazyGridItemScope.recentAlbumMotion(editAmount: State<Float>?, editing: Boolean): Modifier {
    if (editAmount == null) return animateTrackItem()
    val motion = if (editing) {
        Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null, placementSpec = RecentAlbumsEditPlacement)
            .zIndex(-1f).semantics { hideFromAccessibility() }
    } else animateTrackItem()
    return motion.graphicsLayer {
        val p = editAmount.value
        alpha = (1f - p * 1.26f).coerceAtLeast(0f)
        translationY = 17.dp.toPx() * p
    }
}

internal fun LazyGridScope.recentLibraryItemsSection(
    recent: List<LibraryRecentItem>, onOpen: (String) -> Unit,
    coverFor: (String) -> android.net.Uri?, albumIdsFor: (String) -> List<Long>,
    editAmount: State<Float>? = null, editing: Boolean = false,
    phoneLandscape: Boolean = false,
    tabletColumns: Int? = null,
) {
    if (recent.isEmpty()) return
    item(key = "recent-library-albums", span = { GridItemSpan(maxLineSpan) }) {
        val type = if (phoneLandscape) GlasmioTheme.typography.titleMedium else GlasmioTheme.typography.titleLarge
        Text(
            stringResource(R.string.library_recently_added),
            style = type.copy(fontWeight = FontWeight.SemiBold),
            modifier = recentAlbumMotion(editAmount, editing)
                .padding(phoneLandscapePageSides(LibraryEntrySideInset).contentPadding(0.dp))
                .padding(top = if (phoneLandscape) 8.dp else 24.dp, bottom = if (phoneLandscape) 8.dp else 12.dp),
        )
    }
    if (phoneLandscape) {
        item(key = "recent-library-album-carousel", span = { GridItemSpan(maxLineSpan) }) {
            val width = checkNotNull(phoneLandscapeAlbumTiles()).artwork
            StarsCardRail(
                modifier = recentAlbumMotion(editAmount, editing).fillMaxWidth().padding(bottom = 12.dp),
                contentPadding = phoneLandscapePageSides(LibraryEntrySideInset).contentPadding(0.dp),
                horizontalArrangement = Arrangement.spacedBy(LandscapeAlbumCardGap),
            ) {
                shelfItems(recent, key = { it.route }) { card ->
                    RecentLibraryItemCard(card, animateTrackItem().width(width), width, editing, onOpen, coverFor, albumIdsFor)
                }
            }
        }
        return
    }
    if (tabletColumns != null) {
        // Keep library entry rows full bleed for edit/drag; only the recent
        // shelf grids reflow into evenly sized columns on a larger window.
        recent.chunked(tabletColumns).forEach { row ->
            item(key = "recent-library-tablet:" + row.first().route, span = { GridItemSpan(maxLineSpan) }) {
                val sides = phoneLandscapePageSides(LibraryEntrySideInset)
                val art = ((phoneLandscapeViewportWidth() - (sides.start - LocalTabletViewportStart.current()) - sides.end -
                    13.dp * (tabletColumns - 1)) / tabletColumns).coerceAtLeast(1.dp)
                Row(animateTrackItem().then(recentAlbumMotion(editAmount, editing))
                    .fillMaxWidth().padding(start = sides.start, end = sides.end, bottom = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                    row.forEach { card -> key(card.route) {
                        RecentLibraryItemCard(card, Modifier.weight(1f), art, editing, onOpen, coverFor, albumIdsFor)
                    } }
                    repeat(tabletColumns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        return
    }
    // Album and playlist keys stay stable as their positions change. Only new
    // cards fade in; the common artwork origin handles opening and closing.
    itemsIndexed(recent, key = { _, card -> "recent-library:" + card.route }) { index, card ->
        RecentLibraryItemCard(
            card, recentAlbumMotion(editAmount, editing).fillMaxWidth()
                .padding(start = if (index % 2 == 0) LibraryEntrySideInset else 0.dp,
                    end = if (index % 2 == 1) LibraryEntrySideInset else 0.dp)
                .padding(bottom = 16.dp),
            ((phoneLandscapeViewportWidth() - 13.dp) / 2 - LibraryEntrySideInset).coerceAtLeast(1.dp),
            editing, onOpen, coverFor, albumIdsFor,
        )
    }
}

/** The tablet-only Recently Added destination uses exactly the library's real
 * recent items, artwork cards and open transitions, not Browse's new releases. */
@Composable
internal fun LibraryRecentItemsPage(
    recent: List<LibraryRecentItem>, state: LazyListState, top: Dp, bottom: Dp,
    coverFor: (String) -> android.net.Uri?, albumIdsFor: (String) -> List<Long>,
    onOpen: (String) -> Unit, onBrowse: () -> Unit,
) {
    val title = stringResource(R.string.library_recently_added)
    val phoneLandscape = isPhoneLandscapeLayout()
    val tabletTitleInToolbar = LocalTabletCollectionTitleInToolbar.current
    val columns = phoneLandscapeAlbumTiles()?.columns ?: 2
    val gap = 13.dp
    val sides = phoneLandscapePageSides(LibraryEntrySideInset)
    val art = ((phoneLandscapeViewportWidth() - (sides.start - LocalTabletViewportStart.current()) -
        sides.end - gap * (columns - 1)) / columns).coerceAtLeast(1.dp)
    val rows = remember(recent, columns) { recent.chunked(columns) }
    CollectionScrollChrome(title, state, top, Modifier.fillMaxSize().background(starsPageBackground())) { heading ->
        StarsScrollableBody {
            LazyColumn(Modifier.fillMaxSize(), state = state,
                contentPadding = PaddingValues(top = libraryCollectionBodyTop(top, phoneLandscape, tabletTitleInToolbar),
                    bottom = bottom)) {
                if (!phoneLandscape && !tabletTitleInToolbar) item(LibraryBigTitleSlot) {
                    LibraryListHeading(title, null, { heading.value })
                }
                rows.forEach { row ->
                    item("recently-added-row:" + row.first().route) {
                        Row(Modifier.fillMaxWidth().tabletCollectionMaskRow().then(animateTrackItem())
                            .padding(start = sides.start, end = sides.end, bottom = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(gap)) {
                            row.forEach { card -> key(card.route) {
                                RecentLibraryItemCard(card, Modifier.weight(1f), art, false, onOpen, coverFor, albumIdsFor)
                            } }
                            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
            LibraryEmptyOverlay(recent.isEmpty(), LibraryCategory.RecentlyAdded, top, bottom, onBrowse)
        }
        GlasmioVerticalScrollBar(state, Modifier.align(Alignment.CenterEnd),
            trackPadding = PaddingValues(top = top + 56.dp, bottom = bottom))
    }
}

@Composable
private fun RecentLibraryItemCard(
    card: LibraryRecentItem, modifier: Modifier, artSide: Dp,
    editing: Boolean, onOpen: (String) -> Unit,
    coverFor: (String) -> android.net.Uri?, albumIdsFor: (String) -> List<Long>,
) {
    val origin = when (card) {
        is LibraryRecentItem.Album -> rememberAlbumOrigin(card.route)
        is LibraryRecentItem.Playlist -> rememberPlaylistEntryOrigin(card.entry, 6.dp)
        is LibraryRecentItem.Recommendation -> rememberAlbumOrigin(card.route)
    }
    val click = { if (card is LibraryRecentItem.Recommendation) origin.openRecommendation { onOpen(card.route) } else origin.open(onOpen) }
    val entryModifier = when (card) {
        is LibraryRecentItem.Album -> modifier.albumPreviewAction(card.group, !editing, click)
        else -> modifier.clickable(enabled = !editing, onClick = click)
    }
    Column(entryModifier) {
        val artwork = Modifier.fillMaxWidth().aspectRatio(1f)
        when (card) {
            is LibraryRecentItem.Album -> origin.Artwork(card.group.cover, artwork, LibraryGridArtworkSize)
            is LibraryRecentItem.Playlist -> PlaylistEntryArtwork(card.entry, coverFor, albumIdsFor, origin, artwork, artSide)
            is LibraryRecentItem.Recommendation -> {
                val style = homeRecommendationStyle(libraryRecommendationSource(card.entry.route) ?: card.entry.route)
                val phase = remember(origin, style) { style?.let(origin::recommendationPhase) }
                HomeSavedRecommendationArtwork(card.entry, origin.recommendationAnchor(artwork), sharedPhase = phase)
            }
        }
        MixedMusicText(
            card.title, Modifier.padding(top = 4.dp),
            style = GlasmioTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        val subtitle = when (card) {
            is LibraryRecentItem.Album -> card.group.subtitle
            is LibraryRecentItem.Playlist -> stringResource(R.string.library_playlists)
            is LibraryRecentItem.Recommendation -> stringResource(R.string.library_recommendations)
        }
        if (subtitle.isNotBlank()) MixedMusicText(subtitle, color = GlasmioTheme.colors.secondaryContent,
            maxLines = 1, overflow = TextOverflow.Ellipsis, style = GlasmioTheme.typography.bodySmall)
    }
}


internal val LibraryLetterRailWidth = 22.dp

// Put the quick index in the reserved outer gutter, not inside the last song
// column. Center it between the content edge and the safe screen edge.
internal fun landscapeLetterIndexEndInset(contentGutter: Dp, safeEnd: Dp): Dp =
    ((contentGutter + safeEnd - LibraryLetterRailWidth) / 2).coerceAtLeast(safeEnd)

internal fun libraryLetterIndexCell(height: Dp, count: Int, landscape: Boolean): Dp =
    (height / count.coerceAtLeast(1)).coerceAtMost(if (landscape) 18.dp else 14.dp)

internal fun libraryLetterIndexFontSize(cell: Dp, landscape: Boolean): Float =
    if (landscape) minOf(12f, cell.value * .95f) else minOf(10f, cell.value * .78f)

// Every displayed cell uses this exact integer pixel height; computing a fraction
// of the entire rail can pick the adjacent label when DP rounding differs.
internal fun libraryLetterIndexCellPixels(availablePx: Int, preferredPx: Int, count: Int): Int =
    minOf(preferredPx, availablePx / count.coerceAtLeast(1)).coerceAtLeast(1)

internal fun libraryLetterIndexPosition(y: Float, cellPx: Int, count: Int): Int? =
    if (count <= 0 || !y.isFinite()) null else (y / cellPx.coerceAtLeast(1)).toInt().coerceIn(0, count - 1)

internal fun libraryActiveLetter(
    anchors: List<LibraryLetterAnchor>, firstVisibleRow: Int, lastVisibleRow: Int, canScrollForward: Boolean,
): String? {
    // A short final section cannot always reach the top of the viewport. It is
    // still the final destination when scrolling has reached the bottom.
    val last = anchors.lastOrNull()
    if (!canScrollForward && last != null && last.row in firstVisibleRow..lastVisibleRow) return last.label
    return anchors.lastOrNull { it.row <= firstVisibleRow }?.label
}

@Composable
internal fun LibraryLetterIndex(anchors: List<LibraryLetterAnchor>, listState: LazyListState, modifier: Modifier) {
    if (anchors.isEmpty()) return
    fun jump(position: Int) {
        val anchor = anchors.getOrNull(position) ?: return
        // Scrubbing must not run a separate forceRemeasure/cancellable scroll
        // coroutine per letter. Keep only the newest target for the next
        // measure; Compose also resets item-placement animation on a snap.
        listState.requestScrollToItem(anchor.row)
    }
    val sectionLabel = stringResource(R.string.library_jump_to_section)
    val active by remember(listState, anchors) {
        derivedStateOf {
            val lastVisibleRow = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            libraryActiveLetter(anchors, listState.firstVisibleItemIndex, lastVisibleRow, listState.canScrollForward)
        }
    }
    val landscape = isPhoneLandscapeLayout()
    val density = LocalDensity.current
    BoxWithConstraints(modifier.width(LibraryLetterRailWidth), contentAlignment = Alignment.Center) {
        val cellPx = with(density) {
            libraryLetterIndexCellPixels(maxHeight.roundToPx(), libraryLetterIndexCell(maxHeight, anchors.size, landscape).roundToPx(), anchors.size)
        }
        val cell = with(density) { cellPx.toDp() }
        val fontSize = libraryLetterIndexFontSize(cell, landscape)
        Column(Modifier.fillMaxWidth().pointerInput(listState, anchors, cellPx) {
            awaitEachGesture {
                // Handle press and drag together. The inner clickables retain
                // keyboard/accessibility actions but do not compete on touch.
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                var previous = -1
                fun dragTo(y: Float) {
                    val target = libraryLetterIndexPosition(y, cellPx, anchors.size) ?: return
                    if (target != previous) {
                        previous = target
                        jump(target)
                    }
                }
                down.consume()
                dragTo(down.position.y)
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    change.consume()
                    dragTo(change.position.y)
                } while (change.pressed)
            }
        }, horizontalAlignment = Alignment.CenterHorizontally) {
            anchors.forEachIndexed { position, (label, _) ->
                Box(Modifier.fillMaxWidth().height(cell)
                    .semantics { contentDescription = sectionLabel.format(label) }
                    .clickable(interactionSource = null, indication = null, onClick = { jump(position) }),
                    contentAlignment = Alignment.Center) {
                    Text(label, color = GlasmioTheme.colors.accent, fontSize = fontSize.sp,
                        lineHeight = cell.value.sp,
                        fontWeight = if (active == label) FontWeight.Bold else FontWeight.SemiBold, maxLines = 1)
                }
            }
        }
    }
}

@Composable
internal fun BoxScope.LibraryIndexOrScrollBar(
    state: LazyListState, anchors: List<LibraryLetterAnchor>, top: Dp, bottom: Dp, edgePull: Float,
) {
    if (anchors.isEmpty()) {
        GlasmioVerticalScrollBar(state, Modifier.align(Alignment.CenterEnd),
            trackPadding = PaddingValues(top = top + 56.dp, bottom = bottom), contentEdgePullPx = edgePull)
    } else {
        val landscape = isPhoneLandscapeLayout()
        val side = if (landscape || isTabletContentLayout()) landscapeLetterIndexEndInset(
            phoneLandscapePageSides(0.dp).end, phoneLandscapeSideInsets().end,
        ) else 0.dp
        // Keep the index centered on the full window, not on the moving bottom chrome.
        // Reserve equal space at both ends so long alphabets still clear the toolbar.
        val verticalInset = if (landscape) PhoneLandscapeCollectionBodyTop else top + 60.dp
        LibraryLetterIndex(anchors, state, Modifier.align(Alignment.CenterEnd).fillMaxHeight()
            .padding(top = verticalInset, bottom = verticalInset, end = side))
    }
}
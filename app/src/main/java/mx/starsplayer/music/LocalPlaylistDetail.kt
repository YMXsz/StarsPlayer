package mx.starsplayer.music

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import androidx.compose.animation.EnterExitState
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ShaderBrush
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.Shader
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.res.pluralStringResource
import mx.starsplayer.music.ui.theme.StarsPlayerTheme
import mx.starsplayer.music.scrollbar.GlasmioVerticalScrollBar
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import io.github.neoruaa.glasmio.ui.GlasmioMixedText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation3.ui.NavDisplay
import io.github.neoruaa.glasmio.ui.GlasmioAlertDialog
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonSpec
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonRole
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.GlasmioMenuAnchorState
import io.github.neoruaa.glasmio.glass.glasmioMenuAnchor
import io.github.neoruaa.glasmio.glass.rememberGlasmioMenuAnchorState
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioMenuCompactAction
import io.github.neoruaa.glasmio.ui.GlasmioMenuItem
import mx.starsplayer.music.ui.theme.starsMenuContentScroll
import kotlinx.coroutines.delay
import java.text.Collator
import java.util.Locale
import mx.starsplayer.music.ui.theme.StarsGlassMenu
import mx.starsplayer.music.ui.theme.StarsMenuDivider
import mx.starsplayer.music.ui.theme.StarsOverlappingMenu
import mx.starsplayer.music.ui.theme.starsOverlappingMenuWidth

internal fun localPlaylistRoute(name: String) = "localPlaylist/" + encodeLocalPlaylists(listOf(name))
internal fun isPlaylistDetailRoute(route: String) = isFavoriteSongsPlaylistRoute(route) || albumContentRoute(route).startsWith("localPlaylist/")
internal fun playlistNameForRoute(route: String): String? = if (albumContentRoute(route).startsWith("localPlaylist/"))
    decodeLocalPlaylists(albumContentRoute(route).removePrefix("localPlaylist/")).firstOrNull() else null

internal fun playlistDetailCoverSize(width: Dp, height: Dp, landscape: Boolean) =
    if (isTabletPlayerWindow(width, height)) minOf(width * .21f, height * .30f, 280.dp)
    else if (landscape) (height * .24f).coerceIn(64.dp, 94.dp) else (width * .70f).coerceAtMost(350.dp)

internal fun playlistDetailCoverTop(landscape: Boolean) =
    if (landscape) PhoneLandscapeCollectionBodyTop else 72.dp

internal fun newPlaylistNavigationMotion() = NavDisplay.transitionSpec {
    (scaleIn(tween(PairedPageMotionMillis, easing = PairedPageMotionEasing), initialScale = .76f) + fadeIn(tween(PairedPageMotionMillis, easing = PairedPageMotionEasing))) togetherWith fadeOut(tween(PairedPageMotionMillis, easing = PairedPageMotionEasing), targetAlpha = .999f)
}

internal enum class PlaylistTrackSort(val label: Int) {
    Manual(R.string.playlist_sort_manual), Title(R.string.library_menu_sort_title),
    Artist(R.string.library_menu_sort_artist), Album(R.string.library_albums), Released(R.string.playlist_sort_released),
}
internal data class PlaylistTrackOrder(val key: PlaylistTrackSort = PlaylistTrackSort.Manual, val reversed: Boolean = false) {
    fun select(choice: PlaylistTrackSort): PlaylistTrackOrder =
        if (choice == key) copy(reversed = !reversed) else PlaylistTrackOrder(choice)

    fun direction(): Int = when (key) {
        PlaylistTrackSort.Manual -> if (reversed) R.string.playlist_sort_manual_reverse else R.string.playlist_sort_list_order
        PlaylistTrackSort.Released -> if (reversed) R.string.library_menu_sort_newest_last else R.string.library_menu_sort_newest_first
        else -> if (reversed) R.string.library_menu_sort_za else R.string.library_menu_sort_az
    }

    fun encode() = key.name + ":" + reversed
    companion object {
        fun decode(raw: String?): PlaylistTrackOrder {
            val parts = raw.orEmpty().split(':')
            return PlaylistTrackOrder(PlaylistTrackSort.entries.firstOrNull { it.name == parts.firstOrNull() }
                ?: PlaylistTrackSort.Manual, parts.getOrNull(1) == "true")
        }
    }
}
internal fun playlistTracksInOrder(tracks: List<DeviceSong>, order: PlaylistTrackOrder, locale: Locale): List<DeviceSong> {
    // No locale collation is needed for the restored manual order or an empty list.
    if (tracks.isEmpty()) return emptyList()
    if (order.key == PlaylistTrackSort.Manual) return if (order.reversed) tracks.asReversed().toList() else tracks.toList()
    val collator = Collator.getInstance(locale)
    val byTitle = compareBy<DeviceSong, String>(collator, DeviceSong::title)
    val known = if (order.key == PlaylistTrackSort.Released) tracks.filter { it.year > 0 } else tracks
    val ordered = when (order.key) {
        PlaylistTrackSort.Manual -> known
        PlaylistTrackSort.Title -> known.sortedWith(byTitle)
        PlaylistTrackSort.Artist -> known.sortedWith(compareBy<DeviceSong, String>(collator, DeviceSong::artist).then(byTitle))
        PlaylistTrackSort.Album -> known.sortedWith(compareBy<DeviceSong, String>(collator, DeviceSong::album).then(byTitle))
        PlaylistTrackSort.Released -> known.sortedWith(compareByDescending<DeviceSong>(DeviceSong::year).then(byTitle))
    }
    return (if (order.reversed) ordered.asReversed() else ordered) +
        if (order.key == PlaylistTrackSort.Released) tracks.filter { it.year <= 0 } else emptyList()
}
internal fun appendPlaylistTracks(existing: List<Long>, added: Iterable<Long>) =
    (existing + added).distinct()
internal fun decodePlaylistTracks(raw: String?) =
    raw.orEmpty().split(',').mapNotNull(String::toLongOrNull).distinct()
internal fun playlistSearchTracks(tracks: List<DeviceSong>, query: String): List<DeviceSong> =
    if (query.isBlank()) tracks else tracks.filter { libraryListMatches(query, it.title, it.artist, it.album) }

internal fun playlistSuggestions(catalog: List<DeviceSong>, used: Set<Long>, page: Int): List<DeviceSong> {
    val library = catalog.distinctBy(DeviceSong::id)
    if (library.size <= 5) return emptyList()
    val candidates = library.filterNot { it.id in used }
    if (candidates.isEmpty()) return emptyList()
    val step = if (candidates.size <= 5) 1 else 5
    val start = Math.floorMod(page.toLong() * step, candidates.size.toLong()).toInt()
    return List(minOf(5, candidates.size)) { candidates[(start + it) % candidates.size] }
}

internal fun shareLocalPlaylist(context: Context, name: String, songs: List<DeviceSong>) {
    val body = (listOf(name) + songs.map { it.title + " · " + it.artist }).joinToString("\n")
    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, name)
        putExtra(Intent.EXTRA_TEXT, body)
    }, null))
}

internal data class PlaylistDetailActions(
    val liked: Boolean, val pinned: Boolean, val reduced: Boolean, val canCopy: Boolean,
    val sort: PlaylistTrackOrder,
    val favorite: () -> Unit, val share: () -> Unit, val pin: () -> Unit, val copy: () -> Unit,
    val edit: () -> Unit, val move: () -> Unit, val reduce: () -> Unit, val delete: () -> Unit,
    val changeSort: (PlaylistTrackSort) -> Unit,
    val systemFavorite: Boolean = false,
)

@Composable
internal fun PlaylistDetailMoreMenu(
    actions: PlaylistDetailActions, expanded: Boolean, onExpandedChange: (Boolean) -> Unit,
    anchor: GlasmioMenuAnchorState, backdrop: Backdrop,
) {
    val sortAnchor = rememberGlasmioMenuAnchorState()
    var sortMounted by remember { mutableStateOf(false) }
    var sortOpen by remember { mutableStateOf(false) }
    var sortCommitted by remember { mutableStateOf(false) }
    var deleteRequested by remember { mutableStateOf(false) }
    var editRequested by remember { mutableStateOf(false) }
    var deleteOpen by remember { mutableStateOf(false) }
    var right by remember { mutableStateOf<Int?>(null) }
    val scale = LocalDensity.current.fontScale
    val row = maxOf(38f, 17f * scale + 12f).dp
    val quick = maxOf(48f, 13f * scale + 29f).dp
    val parentWidth = 205.dp
    val childWidth = starsOverlappingMenuWidth(parentWidth)
    val needed = if (actions.systemFavorite) 20.dp + quick + row * 4 + 12.dp * 2 else 20.dp + quick + row * 7 + 12.dp * 4
    val height = needed.coerceAtMost(430.dp)
    val scroll = rememberScrollState()
    LaunchedEffect(expanded) { if (!expanded) { sortOpen = false; sortMounted = false } }
    StarsGlassMenu(expanded, { if (!it && sortOpen) sortOpen = false else onExpandedChange(it) },
        itemCount = if (actions.systemFavorite) 5 else 8, backdrop = backdrop, menuWidth = parentWidth, heightOverride = height,
        menuAnchorState = anchor, allowNativeOutsideDrag = true, onMenuBoundsChanged = { right = it.right.toInt() },
        closeForHandoff = editRequested,
        onClosed = {
            if (editRequested) {
                editRequested = false
                actions.edit()
            }
            if (deleteRequested) {
                deleteRequested = false
                deleteOpen = true
            }
        },
        overlayContent = {
            if (sortMounted) Box(Modifier.fillMaxSize().pointerInput(Unit) {
                detectTapGestures { sortOpen = false }
            })
        }) { panel, close ->
        @Composable fun Action(
            label: Int, symbol: String?, action: () -> Unit, iconRes: Int? = null,
            destructive: Boolean = false, enabled: Boolean = true, child: Boolean = false,
        ) {
            StarsDetailMenuAction(label, panel, row, drawable = iconRes, symbol = symbol,
                modifier = if (child) Modifier.glasmioMenuAnchor(sortAnchor) else Modifier,
                destructive = destructive, enabled = enabled,
                trailing = if (child) { { SfIcon("chevron.right", null, size = 11.dp, tint = LocalGlassColors.current.content, weight = FontWeight.Medium) } } else null,
                onClick = {
                    if (child && sortAnchor.bounds != null) { sortMounted = true; sortOpen = true }
                    else if (!child && label == R.string.playlist_edit) {
                        editRequested = true
                        close()
                    } else if (!child) { close(); action() }
                },
            )
        }
        Column(Modifier.fillMaxWidth().graphicsLayer { alpha = if (sortMounted) .48f else 1f }
            .then(if (sortMounted) Modifier.semantics { hideFromAccessibility() } else Modifier)
            .starsMenuContentScroll(scroll, allowScrolling = needed > height)) {
            if (actions.systemFavorite) {
                Row(Modifier.fillMaxWidth().height(quick)) {
                    GlasmioMenuCompactAction(stringResource(if (actions.liked) R.string.library_unlove else R.string.menu_love),
                        if (actions.liked) "star.slash" else "star.fill", { close(); actions.favorite() }, Modifier.weight(1f), iconGap = 3.dp, icon = if (actions.liked) { { CalibratedMenuGlyph("star.slash", 20.dp) } } else { { SongMenuGlyph(R.drawable.icon_song_menu_love) } })
                    StarsDetailMenuShare(R.string.menu_share) { close(); actions.share() }
                }
                StarsDetailMenuDivider()
                Action(if (actions.pinned) R.string.playlist_unpin else R.string.playlist_pin,
                    null, actions.pin, if (actions.pinned) R.drawable.icon_menu_unpin_outline else R.drawable.icon_menu_pin_outline)
                Action(R.string.menu_add_playlist, null, actions.copy, R.drawable.icon_song_menu_playlist, enabled = actions.canCopy)
                StarsDetailMenuDivider()
                Action(R.string.playlist_sort, null, {}, R.drawable.icon_menu_sort_outline, child = true)
                Action(R.string.playlist_move, null, actions.move, R.drawable.icon_ref_playlist_folder)
            } else {
            Row(Modifier.fillMaxWidth().height(quick)) {
                GlasmioMenuCompactAction(stringResource(if (actions.liked) R.string.library_unlove else R.string.menu_love),
                    if (actions.liked) "star.slash" else "star.fill", { close(); actions.favorite() }, Modifier.weight(1f), iconGap = 3.dp, icon = if (actions.liked) { { CalibratedMenuGlyph("star.slash", 20.dp) } } else { { SongMenuGlyph(R.drawable.icon_song_menu_love) } })
                StarsDetailMenuShare(R.string.menu_share) { close(); actions.share() }
            }
            StarsDetailMenuDivider()
            Action(if (actions.pinned) R.string.playlist_unpin else R.string.playlist_pin,
                null, actions.pin, if (actions.pinned) R.drawable.icon_menu_unpin_outline else R.drawable.icon_menu_pin_outline)
            Action(R.string.menu_add_playlist, null, actions.copy, R.drawable.icon_song_menu_playlist, enabled = actions.canCopy)
            StarsDetailMenuDivider()
            Action(R.string.playlist_edit, null, actions.edit, R.drawable.icon_artist_edit_cover)
            Action(R.string.playlist_sort, null, {}, R.drawable.icon_menu_sort_outline, child = true)
            Action(R.string.playlist_move, null, actions.move, R.drawable.icon_ref_playlist_folder)
            StarsDetailMenuDivider()
            Action(if (actions.reduced) R.string.menu_undo_less_recommended else R.string.menu_less_recommended,
                if (actions.reduced) "hand.thumbsdown.slash" else "hand.thumbsdown", actions.reduce)
            StarsDetailMenuDivider()
            Action(R.string.playlist_delete, null, { deleteRequested = true }, R.drawable.icon_menu_delete_outline, destructive = true)
            }
        }
    }
    if (sortMounted) {
        val childScroll = rememberScrollState()
        val childNeeded = 20.dp + row * 6 + 25.dp
        val childHeight = childNeeded.coerceAtMost(365.dp)
        StarsOverlappingMenu(expanded && sortOpen, { sortOpen = it }, 6, backdrop = backdrop,
            menuWidth = childWidth, heightOverride = childHeight, menuAnchorState = sortAnchor,
            targetRightInWindowPx = right, onClosed = {
                sortMounted = false
                if (sortCommitted) { sortCommitted = false; onExpandedChange(false) }
            }) { panel, close ->
            Column(Modifier.fillMaxWidth().starsMenuContentScroll(childScroll, allowScrolling = childNeeded > childHeight)) {
                GlasmioMenuItem(title = stringResource(R.string.playlist_sort), checked = null, icon = {
                        Icon(painterResource(R.drawable.icon_menu_sort_outline), null, Modifier.size(17.dp), tint = LocalGlassColors.current.content)
                    },
                    rowHeight = row, compactMultiline = true, fontWeight = FontWeight.SemiBold, horizontalPadding = 8.dp,
                    trailing = { SfIcon("chevron.down", null, size = 11.dp, tint = LocalGlassColors.current.content, weight = FontWeight.Medium) },
                    onClick = close, backdrop = panel)
                Spacer(Modifier.height(6.dp))
                StarsMenuDivider(10.dp)
                Spacer(Modifier.height(6.dp))
                PlaylistTrackSort.entries.forEach { choice ->
                    val selected = choice == actions.sort.key
                    GlasmioMenuItem(title = stringResource(if (actions.systemFavorite && choice == PlaylistTrackSort.Manual) R.string.favorite_songs_sort_date else choice.label), checked = selected,
                        subtitle = if (selected) stringResource(if (actions.systemFavorite && choice == PlaylistTrackSort.Manual)
                            (if (actions.sort.reversed) R.string.library_menu_sort_newest_last else R.string.library_menu_sort_newest_first)
                            else actions.sort.direction()) else null,
                        rowHeight = row + if (selected) 12.dp else 0.dp, compactMultiline = true,
                        horizontalPadding = 8.dp, reserveIconSpace = false, backdrop = panel, onClick = {
                            actions.changeSort(choice); sortCommitted = true; close()
                        })
                }
            }
        }
    }
    StarsDetailDeleteMenu(deleteOpen, { deleteOpen = it }, backdrop, anchor,
        R.string.playlist_delete_menu_question, R.string.playlist_delete, actions.delete,
        width = parentWidth, right = right)
}

/** Artwork decoding changes pixels, never the page header geometry. */
/** Keep a mounted colored detail's last valid palette through route handoff. */
internal fun retainedPlaylistPagePalette(incoming: PlaylistPagePalette?, retained: PlaylistPagePalette?, darkPage: Boolean): PlaylistPagePalette? =
    if (darkPage) incoming ?: retained else null

internal fun playlistUsesFullCustomCover(darkPage: Boolean, landscape: Boolean, hero: Boolean, customCover: Boolean): Boolean =
    darkPage && !landscape && (hero || customCover)

@Composable
internal fun LocalPlaylistDetail(
    name: String, cover: Uri?, updated: Long, list: LazyListState, top: Dp, bottom: State<Dp>,
    tracks: List<DeviceSong>, suggestions: List<DeviceSong>, incomingPalette: PlaylistPagePalette?, firstAddPreview: Boolean = false, firstArtworkAlbum: Long? = null,
    search: LibraryListSearchState? = null,
    onAddMusic: () -> Unit, onAddSuggestion: (DeviceSong) -> Unit, onRefresh: () -> Unit,
    onPreview: (DeviceSong) -> Unit,
    onPlayCollection: (Boolean) -> Unit, allAdded: Boolean, onAddAll: () -> Unit, onRemoveAll: () -> Unit,
    row: @Composable (DeviceSong) -> Unit,
    editable: Boolean = true, publisher: String? = null, favoriteCollection: Boolean = false,
    heroArtwork: (@Composable (Modifier) -> Unit)? = null,
    chartDescription: String? = null,
) {
    LibraryListSearchLifecycle(search, list)
    val searchGesture = Modifier.librarySearchGesture(search, list)
    val query = search?.query.orEmpty()
    val displayedTracks = remember(tracks, query) { playlistSearchTracks(tracks, query) }
    val searching = search?.active == true
    val activation = search?.activation
    val populated = tracks.isNotEmpty()
    val darkPage = (populated || chartDescription != null) && !firstAddPreview && !favoriteCollection
    // The incoming route may lose shared chrome ownership before the outgoing
    // detail is off-screen. Never remove its gradient or substitute a fallback
    // during the interactive pop. Real palette changes still update normally.
    var retainedPalette by remember(name) { mutableStateOf(incomingPalette) }
    val palette = retainedPlaylistPagePalette(incomingPalette, retainedPalette, darkPage)
    SideEffect {
        if (!populated && chartDescription == null) retainedPalette = null
        else if (darkPage && incomingPalette != null) retainedPalette = incomingPalette
    }
    val generated = darkPage && cover == null && heroArtwork == null
    val generatedFraction by animateFloatAsState(if (generated) 1f else 0f, tween(300), label = "Playlist generated cover")
    val defaultGround = if (favoriteCollection) favoritePlaylistGround(GlasmioTheme.colors.isDark) else starsPageBackground()
    val targetGround = if (darkPage) palette?.bottom ?: Color(0xff40352f) else defaultGround
    val groundState = animateColorAsState(targetGround, tween(300), label = "Playlist page ground")
    val ground by groundState
    val normalDark = GlasmioTheme.colors.isDark
    val time by produceState(System.currentTimeMillis(), updated) {
        value = System.currentTimeMillis()
        while (updated > 0L) { delay(30_000); value = System.currentTimeMillis() }
    }
    val relative = remember(updated, time) {
        if (updated > 0L && time - updated >= DateUtils.MINUTE_IN_MILLIS)
            DateUtils.getRelativeTimeSpanString(updated, time, DateUtils.MINUTE_IN_MILLIS).toString()
        else null
    }
    val shuffleDescription = stringResource(R.string.library_shuffle_play)
    val saveDescription = stringResource(if (allAdded) R.string.menu_remove_from_library else R.string.album_save_to_library)
    val direction = LocalDensity.current
    val artProgress = albumCardArtworkReady()
    val settled by remember(artProgress) { derivedStateOf { (artProgress?.value ?: 1f) >= .9995f } }
    val nav = LocalNavAnimatedContentScope.current.transition
    val navSettled by remember(nav) { derivedStateOf {
        nav.currentState == EnterExitState.Visible && nav.targetState == EnterExitState.Visible && !nav.isRunning
    } }
    val pageSettled = settled && navSettled
    var settledBottom by remember { mutableStateOf(bottom.value) }
    val canUpdateViewport = pageSettled && !list.isScrollInProgress
    // Do not subscribe this page to changing bottom-inset pixels while its
    // viewport is deliberately frozen during a drag or fling.
    val nextBottom = if (canUpdateViewport) bottom.value else settledBottom
    SideEffect { if (canUpdateViewport) settledBottom = nextBottom }
    val count = pluralStringResource(R.plurals.album_track_count, tracks.size, tracks.size)
    val duration = remember(tracks) { ((tracks.sumOf(DeviceSong::durationMs) + 30_000L) / 60_000L).toInt().coerceAtLeast(1) }
    val minutes = pluralStringResource(R.plurals.album_minutes, duration, duration)
    val context = LocalContext.current
    val artwork by rememberArtwork(context, cover, 768)
    val templatePalette = palette ?: playlistTemplatePalette(localPlaylistRoute(name))
    val templateCover = remember(templatePalette, cover, heroArtwork != null) {
        if (cover == null && heroArtwork == null) generatedPlaylistArtwork(templatePalette) else null
    }
    val statusGround = remember(palette, groundState, list, direction, activation) { derivedStateOf {
        val base = groundState.value
        // Empty and favorite playlists have no changing top palette.
        if (palette == null || list.firstVisibleItemIndex > 0) base
        else {
            val visibleGround = lerp(palette.left, base,
                (list.firstVisibleItemScrollOffset / with(direction) { 340.dp.toPx() }).coerceIn(0f, 1f))
            val remaining = librarySearchRemaining(activation?.floatValue ?: 0f)
            if (remaining >= 1f) visibleGround else if (remaining <= 0f) base
            else lerp(base, visibleGround, remaining)
        }
    } }
    RegisterStatusBarMaskGround(list, statusGround)
    // During the first-cover handoff the title and row text must remain readable
    // until the underlying light page has actually darkened.
    val darkContents = if (darkPage) ground.luminance() < .36f else normalDark
    StarsPlayerTheme(darkTheme = darkContents, usePageGlassPalette = darkPage) {
        val ink = GlasmioTheme.colors.content
        val muted = if (darkPage) lerp(ink, targetGround, .37f) else GlasmioTheme.colors.secondaryContent
        BoxWithConstraints(Modifier.fillMaxSize().background(ground)) {
            val tabletLandscape = isTabletLandscapeLayout()
            val phoneLandscape = isPhoneLandscapeLayout() || tabletLandscape
            val wideTabletActions = tabletLandscape && maxWidth >= 900.dp
            val sideInsets = phoneLandscapePageSides(16.dp).contentPadding(0.dp)
            val coverSide = playlistDetailCoverSize(maxWidth, maxHeight, phoneLandscape)
            val pageWidth = maxWidth
            val heroSlot = if (chartDescription != null) pageWidth * 1.03f else artistPortraitHeroSlotHeight(pageWidth, top, true)
            val fullCustomCover = playlistUsesFullCustomCover(darkPage, phoneLandscape, heroArtwork != null, cover != null)
            val restingHeaderTop = if (fullCustomCover) 0.dp else if (generated && !phoneLandscape) top + 57.dp else top + playlistDetailCoverTop(phoneLandscape)
            val activeHeaderTop = top + if (phoneLandscape) PhoneLandscapeCollectionBodyTop else 56.dp
            val searchProgress = activation?.floatValue ?: 0f
            val headerTop = restingHeaderTop + (activeHeaderTop - restingHeaderTop) * searchProgress
            // The full-bleed photo starts at the status bar. Place an expanding
            // field *inside* its hero spacer, below the toolbar, without changing
            // the collapsed hero's height or displacing the background texture.
            val customSearchTop = if (fullCustomCover && search != null)
                minOf(activeHeaderTop, artistPortraitHeroSlotHeight(pageWidth, top, true)) else 0.dp
            // Full artwork followed by a constant extension of its bottom color.
            val gradientHeight = if (phoneLandscape) maxHeight else maxWidth
            if (darkPage && palette != null && !fullCustomCover) {
                // One cached static gradient moves with the first list item. No per-row bitmap
                // or shader allocation, and the background settles to the exact list color.
                val texture = remember(palette) { generatedPlaylistGradient(palette) }
                val gradient = remember(texture, gradientHeight, list, cover, activation) {
                    Modifier.drawWithCache {
                        val h = gradientHeight.toPx().coerceAtLeast(1f)
                        val shader = BitmapShader(texture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                        shader.setLocalMatrix(Matrix().apply {
                            setScale(size.width / texture.width, h / texture.height)
                        })
                        if (android.os.Build.VERSION.SDK_INT >= 33) shader.setFilterMode(BitmapShader.FILTER_MODE_LINEAR)
                        val brush = ShaderBrush(shader)
                        onDrawBehind {
                            val offset = if (list.firstVisibleItemIndex == 0)
                                list.firstVisibleItemScrollOffset.toFloat().coerceAtMost(h) else h
                            // Keep the lower area in the same shader color space as the
                            // cover. A separate solid Compose fill can differ in HDR.
                            translate(top = -offset) {
                                drawRect(brush, size = Size(size.width, size.height + offset),
                                    alpha = (if (cover == null) generatedFraction else 1f) *
                                        librarySearchRemaining(activation?.floatValue ?: 0f))
                            }
                        }
                    }
                }
                Box(Modifier.matchParentSize().then(gradient))
            }
            if (fullCustomCover && heroArtwork != null) {
                val heroHeight = if (chartDescription != null) pageWidth * 1.10f else artistPortraitArtworkHeight(maxWidth)
                val scrollDistance = with(direction) { heroSlot.toPx() }
                Box(Modifier.matchParentSize().graphicsLayer {
                    val progress = artistHeroFrostProgress(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset, scrollDistance)
                    alpha = (1f - progress) * librarySearchRemaining(activation?.floatValue ?: 0f)
                }) {
                    heroArtwork(Modifier.fillMaxWidth().height(if (chartDescription != null) heroHeight else pageWidth))
                    Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                        0f to Color.Transparent, (if (chartDescription != null) .62f else .47f) to Color.Transparent,
                        (if (chartDescription != null) .95f else .76f) to targetGround, 1f to targetGround,
                        endY = with(direction) { heroHeight.toPx() })))
                }
            } else if (fullCustomCover) artwork?.let { photo ->
                val heroHeight = artistPortraitArtworkHeight(maxWidth)
                val scrollDistance = with(direction) { artistPortraitHeroSlotHeight(maxWidth, top, true).toPx() }
                ArtistPortraitArtwork(photo, targetGround, Modifier.fillMaxWidth().height(heroHeight)
                    .graphicsLayer {
                        val progress = artistHeroFrostProgress(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset, scrollDistance)
                        alpha = (1f - progress) * librarySearchRemaining(activation?.floatValue ?: 0f)
                    })
            }
            @Composable fun Cover() {
                val finish = if (settled) Modifier.albumArtworkFinish(GlasmioTheme.colors.isDark,
                    strength = { if (artwork == null) .14f else 1f }) else Modifier
                if (heroArtwork != null) {
                    heroArtwork(Modifier.size(coverSide))
                    return
                }
                if (favoriteCollection) {
                    FavoritePlaylistCover(Modifier.size(coverSide), tile = false)
                    return
                }
                Box(Modifier.size(coverSide).then(finish).albumCardArtwork()) {
                    AlbumDetailCover(artwork ?: templateCover, GlasmioTheme.colors.isDark, fallback = { PlaylistArtworkPlaceholder(it) })
                }
            }
            @Composable fun GeneratedHeader() {
                // The collection name appears once in Label, not in the artwork.
                Box(Modifier.fillMaxWidth().height(coverSide), contentAlignment = Alignment.Center) {
                    val motif = remember(templatePalette) { generatedPlaylistMotif(templatePalette).asImageBitmap() }
                    Image(motif, null, Modifier.size(coverSide), contentScale = ContentScale.Fit)
                }
            }
            @Composable fun HeaderArtwork() {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (generatedFraction <= .001f) Cover()
                    else if (generatedFraction >= .999f) GeneratedHeader()
                    else {
                        Box(Modifier.graphicsLayer { alpha = 1f - generatedFraction }) { Cover() }
                        Box(Modifier.graphicsLayer { alpha = generatedFraction }) { GeneratedHeader() }
                    }
                }
            }
            @Composable fun Label() {
                Text(name, if (phoneLandscape) Modifier else Modifier.padding(horizontal = 18.dp),
                    fontSize = if (tabletLandscape) 22.sp else if (phoneLandscape || favoriteCollection) 18.sp else 20.sp,
                    lineHeight = if (tabletLandscape) 27.sp else if (phoneLandscape || favoriteCollection) 21.sp else 23.sp,
                    fontWeight = FontWeight.Bold, color = ink, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(1.dp))
                publisher?.let { Text(it, fontSize = if (tabletLandscape) 17.sp else 13.sp, lineHeight = if (tabletLandscape) 22.sp else 17.sp, color = muted) }
                if (updated > 0L) Text(
                    if (relative == null) stringResource(R.string.playlist_updated_now)
                    else stringResource(R.string.playlist_updated_relative, relative),
                    fontSize = if (tabletLandscape) 13.sp else 11.sp, lineHeight = if (tabletLandscape) 17.sp else 14.sp, fontWeight = FontWeight.Medium, color = muted,
                )
            }
            @Composable fun Controls() {
                val actionSize = if (wideTabletActions) 54.dp else 40.dp
                Row(
                    if (tabletLandscape) Modifier.padding(top = 18.dp)
                    else Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 19.dp),
                    horizontalArrangement = Arrangement.spacedBy(
                        if (wideTabletActions) 16.dp else 11.dp,
                        if (tabletLandscape) Alignment.Start else Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically) {
                    StarsPillButton(Modifier.size(actionSize), ink.copy(alpha = .11f), { onPlayCollection(true) }) {
                        PlaybackShuffleGlyph(Modifier.size(20.dp), ink)
                        Box(Modifier.matchParentSize().semantics { contentDescription = shuffleDescription })
                    }
                    StarsPlaybackPill(false, Modifier.width(if (wideTabletActions) 180.dp else 134.dp).height(actionSize),
                        if (darkContents) Color.White else ink, if (darkContents && darkPage) targetGround else defaultGround, 14.dp, 5.dp, 15.sp, { onPlayCollection(false) })
                    if (!favoriteCollection || !allAdded) StarsPillButton(Modifier.size(actionSize), ink.copy(alpha = .11f),
                        if (allAdded) onRemoveAll else onAddAll) {
                        Box(Modifier.matchParentSize().semantics { contentDescription = saveDescription })
                        SfIcon(if (allAdded) "checkmark" else "plus", null, size = if (allAdded) 15.dp else 18.dp,
                            tint = ink, weight = if (allAdded) FontWeight.Bold else FontWeight.Normal)
                    } else Spacer(Modifier.size(actionSize))
                }
            }
            StarsScrollableBody(searchGesture) {
                CompositionLocalProvider(LocalLibrarySearchLayout provides search) {
                LazyColumn(Modifier.fillMaxSize(), state = list, userScrollEnabled = pageSettled,
                    contentPadding = PaddingValues(top = headerTop,
                        bottom = settledBottom + if (suggestions.isEmpty()) 16.dp else 30.dp)) {
                    item("header") {
                        Column {
                            if (search != null) {
                                if (customSearchTop > 0.dp) LibrarySearchTitle(search) {
                                    Spacer(Modifier.height(customSearchTop))
                                }
                                LibrarySearchHeader(search)
                            }
                            LibrarySearchTitle(search) {
                                Column {
                                    if (phoneLandscape) {
                                        Row(Modifier.fillMaxWidth().padding(sideInsets).padding(bottom = if (tabletLandscape) 24.dp else 12.dp),
                                            horizontalArrangement = Arrangement.spacedBy(if (tabletLandscape) 32.dp else 14.dp),
                                            verticalAlignment = Alignment.CenterVertically) {
                                            Box(Modifier.width(if (generated || firstAddPreview) coverSide + 30.dp else coverSide)) { HeaderArtwork() }
                                            Column(Modifier.weight(1f)) { Label(); if (populated) Controls() }
                                        }
                                    } else {
                                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                                            if (fullCustomCover) {
                                                Spacer(Modifier.height((heroSlot - customSearchTop).coerceAtLeast(0.dp)))
                                            } else {
                                                HeaderArtwork()
                                                Spacer(Modifier.height(19.dp))
                                            }
                                            Label()
                                            if (populated) Controls() else Spacer(Modifier.height(30.dp))
                                        }
                                    }
                                    chartDescription?.let { description ->
                                        Text(description, Modifier.fillMaxWidth().padding(sideInsets).padding(bottom = 12.dp),
                                            fontSize = 13.sp, lineHeight = 18.sp, color = muted)
                                    }
                                    if (populated) Box(Modifier.padding(sideInsets)) { PlaylistDetailStarsDetailMenuDivider(favoriteCollection) }
                                }
                            }
                        }
                    }
                    items(displayedTracks, key = { "track:" + it.id }) { song ->
                        Box(if (pageSettled) animateTrackItem() else Modifier) { row(song) }
                    }
                    if (searching && query.isNotBlank() && displayedTracks.isEmpty()) item("playlist-no-results") {
                        Box(if (pageSettled) animateTrackItem() else Modifier) { LibraryListNoResults() }
                    }
                    if (!searching) item("add") {
                        Column((if (pageSettled) animateTrackItem() else Modifier).padding(sideInsets)) {
                            if (tracks.isEmpty()) PlaylistDetailStarsDetailMenuDivider(favoriteCollection)
                            if (chartDescription != null && tracks.isEmpty()) Text(stringResource(R.string.no_songs_found),
                                Modifier.fillMaxWidth().padding(vertical = 15.dp),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center, fontSize = 15.sp, color = muted)
                            if (favoriteCollection && tracks.isEmpty()) Text(stringResource(R.string.favorite_songs_empty),
                                Modifier.fillMaxWidth().padding(top = 15.dp, bottom = 15.dp),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center, fontSize = 15.sp, color = muted)
                            if (editable) Row(Modifier.fillMaxWidth().height(46.dp).clickable(onClick = onAddMusic),
                                verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(40.dp).clip(RoundedCornerShape(5.dp))
                                    .background(ink.copy(alpha = .07f))
                                    .border(ArtworkOutlineWidth, artworkOutlineColor(GlasmioTheme.colors.isDark), RoundedCornerShape(5.dp)),
                                    contentAlignment = Alignment.Center) {
                                    Icon(painterResource(R.drawable.icon_ref_playlist_plus), null, Modifier.size(18.dp), tint = ink)
                                }
                                Text(stringResource(R.string.playlist_add_music), Modifier.padding(start = 10.dp),
                                    fontSize = 15.sp, color = ink)
                            }
                            if (populated) {
                                if (editable) PlaylistDetailStarsDetailMenuDivider()
                                Text(stringResource(R.string.album_duration_summary, count, minutes),
                                    Modifier.padding(top = 13.dp, bottom = 14.dp), fontSize = 13.sp, lineHeight = 17.sp, color = muted)
                            }
                        }
                    }
                    if (!searching && suggestions.isNotEmpty()) {
                        // Visually one uninterrupted card; measure only the rows
                        // currently visible rather than all five on the transition frame.
                        val cardColor = ink.copy(alpha = .10f)
                        item("suggestions-header", contentType = "suggestions-header") {
                            Column(if (pageSettled) animateTrackItem() else Modifier) {
                            Spacer(Modifier.height(18.dp))
                            Row(Modifier.fillMaxWidth().padding(sideInsets)
                                .clip(RoundedCornerShape(topStart = 11.dp, topEnd = 11.dp))
                                .background(cardColor).padding(horizontal = 16.dp)
                                .heightIn(min = 62.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(stringResource(R.string.playlist_suggestions), fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold, color = ink)
                                    Text(stringResource(R.string.playlist_suggestions_subtitle), fontSize = 13.sp, lineHeight = 17.sp, color = muted)
                                }
                                Box(Modifier.size(35.dp).starsButtonAction(onClick = onRefresh), contentAlignment = Alignment.Center) {
                                    SfIcon("arrow.clockwise", stringResource(R.string.playlist_refresh), size = 18.dp, tint = ink)
                                }
                            }
                            }
                        }
                        items(suggestions, key = { "suggestion:" + it.id }, contentType = { "suggestion-row" }) { song ->
                            Column((if (pageSettled) animateTrackItem() else Modifier).fillMaxWidth().padding(sideInsets).background(cardColor).padding(horizontal = 16.dp)) {
                                if (song.id != suggestions.first().id) Box(Modifier.padding(start = 50.dp)) { PlaylistDetailStarsDetailMenuDivider() }
                                PlaylistDetailTrackRow(song, { onPreview(song) }, "plus.circle", stringResource(R.string.menu_add),
                                    { onAddSuggestion(song) })
                            }
                        }
                        item("suggestions-footer", contentType = "suggestions-footer") {
                            Spacer((if (pageSettled) animateTrackItem() else Modifier).fillMaxWidth().padding(sideInsets).height(14.dp)
                                .clip(RoundedCornerShape(bottomStart = 11.dp, bottomEnd = 11.dp)).background(cardColor))
                        }
                    }
                }
                }
            }
            if (pageSettled) GlasmioVerticalScrollBar(list, Modifier.align(Alignment.CenterEnd),
                trackPadding = PaddingValues(top = top + 56.dp, bottom = settledBottom))
        }
    }
}


@Composable
private fun PlaylistDetailStarsDetailMenuDivider(favorite: Boolean = false) {
    Spacer(Modifier.fillMaxWidth().height(.65.dp).background(if (favorite) favoritePlaylistDividerColor(GlasmioTheme.colors.isDark) else GlasmioTheme.colors.separator))
}

@Composable
private fun PlaylistDetailTrackRow(song: DeviceSong, onPlay: () -> Unit, icon: String, actionLabel: String, onAction: () -> Unit) {
    val ink = GlasmioTheme.colors.content
    val muted = GlasmioTheme.colors.secondaryContent
    Row(Modifier.fillMaxWidth().heightIn(min = 50.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).heightIn(min = 50.dp).clickable(onClick = onPlay),
            verticalAlignment = Alignment.CenterVertically) {
            SongThumbnail(song.albumId, Modifier.size(40.dp), corner = 5.dp,
                missingBackground = ink.copy(alpha = .10f)) {
                SfIcon("music.note", null, size = 18.dp, tint = muted)
            }
            Column(Modifier.padding(start = 10.dp).weight(1f)) {
                Text(song.title, fontSize = 14.sp, lineHeight = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = ink)
                Text(song.artist, fontSize = 12.sp, lineHeight = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = muted)
            }
        }
        Box(Modifier.size(40.dp).starsButtonAction(onClick = onAction), contentAlignment = Alignment.Center) {
            if (icon == "plus.circle" || icon == "minus.circle") {
                Icon(painterResource(if (icon == "plus.circle") R.drawable.icon_playlist_circle_plus else R.drawable.icon_playlist_circle_minus),
                    actionLabel, Modifier.size(16.dp), tint = muted)
            } else SfIcon(icon, actionLabel, size = 17.dp, tint = muted)
        }
    }
}

@Composable
private fun PlaylistDetailPicker(
    title: String, backdrop: io.github.neoruaa.glasmio.glass.render.Backdrop, onDismiss: () -> Unit, content: @Composable ColumnScope.(() -> Unit) -> Unit,
) {
    var visible by remember { mutableStateOf(true) }
    val close = { visible = false }
    GlasmioAlertDialog(
        visible = visible, title = title, backdrop = backdrop, onDismissRequest = close,
        onHidden = onDismiss,
        buttons = listOf(GlasmioAlertButtonSpec(stringResource(android.R.string.cancel), close, GlasmioAlertButtonRole.Cancel)),
    ) {
        content(close)
    }
}

@Composable
internal fun PlaylistDestinationPicker(title: String, options: List<Pair<String?, String>>, backdrop: io.github.neoruaa.glasmio.glass.render.Backdrop, onDismiss: () -> Unit,
    onChoose: (String?) -> Unit) {
    PlaylistDetailPicker(title, backdrop, onDismiss) { close ->
        if (options.isEmpty()) Text(stringResource(R.string.library_empty_playlists),
            Modifier.padding(vertical = 12.dp), color = GlasmioTheme.colors.secondaryContent)
        else LazyColumn(Modifier.heightIn(max = 320.dp)) {
            items(options) { (id, label) ->
                Box(Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable { onChoose(id); close() }
                    .padding(vertical = 10.dp), contentAlignment = Alignment.CenterStart) { Text(label) }
                PlaylistDetailStarsDetailMenuDivider()
            }
        }
    }
}

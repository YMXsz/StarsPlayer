package mx.starsplayer.music

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop
import io.github.neoruaa.glasmio.glass.glasmioMenuAnchor
import io.github.neoruaa.glasmio.glass.rememberGlasmioMenuAnchorState
import io.github.neoruaa.glasmio.glass.render.backdrops.layerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop
import io.github.neoruaa.glasmio.glass.trackBackdropPosition
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioMenuHost
import io.github.neoruaa.glasmio.ui.GlasmioMenuItem
import io.github.neoruaa.glasmio.ui.GlasmioMixedText as Text
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import mx.starsplayer.music.ui.theme.SharedChromeSurface
import mx.starsplayer.music.ui.theme.StarsForegroundGlassWindow
import mx.starsplayer.music.ui.theme.StarsGlassMenu
import java.util.Locale

/** Browse direct children normally; a nonblank search includes matching descendants
 * within the current folder. Sorting always uses the library's shared playlist sorter. */
internal fun songPlaylistPickerEntries(
    entries: List<LocalPlaylistEntry>, parent: String?, query: String,
    order: LibrarySortOrder, locale: Locale,
): List<LocalPlaylistEntry> {
    if (query.isBlank()) return localPlaylistEntriesIn(entries, parent, LibraryFilter.All, order, locale)
    val parents = entries.filter { it.folderId != null }.associateBy { it.folderId }
    fun isInside(entry: LocalPlaylistEntry): Boolean {
        if (parent == null) return true
        var ancestor = entry.parent
        val visited = mutableSetOf<String>()
        while (ancestor != null && visited.add(ancestor)) {
            if (ancestor == parent) return true
            ancestor = parents[ancestor]?.parent
        }
        return false
    }
    val matches = entries.filter { isInside(it) && libraryListMatches(query, it.name) }
    // The collection sorter is defined for siblings. Flatten the search results just
    // for sorting, then restore their actual parents for reliable folder navigation.
    val originals = matches.associateBy(LocalPlaylistEntry::route)
    return localPlaylistEntriesIn(matches.map { it.copy(parent = parent) },
        parent, LibraryFilter.All, order, locale).mapNotNull { originals[it.route] }
}

internal fun toggleSongPlaylistSelection(selected: Set<String>, entry: LocalPlaylistEntry): Set<String> =
    if (entry.folderId != null) selected else if (entry.name in selected) selected - entry.name else selected + entry.name

private enum class SongPlaylistMenu { Sort, Create }
private enum class SongPlaylistCreation { Folder, Playlist }

@Composable
internal fun SongPlaylistPicker(
    entries: List<LocalPlaylistEntry>,
    coverFor: (String) -> Uri?,
    albumIdsFor: (String) -> List<Long>,
    onDismiss: () -> Unit,
    onCloseStart: () -> Unit,
    onAdd: (List<String>) -> Unit,
    onCreateFolder: (parent: String?, name: String) -> Unit,
    onCreatePlaylist: (parent: String?, name: String, cover: Uri?) -> Unit,
) {
    var path by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    val parent = path.lastOrNull()
    var query by rememberSaveable { mutableStateOf("") }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var multi by rememberSaveable { mutableStateOf(false) }
    var order by remember { mutableStateOf(LibrarySortOrder(LibrarySort.PlaylistType)) }
    var menu by remember { mutableStateOf<SongPlaylistMenu?>(null) }
    var creation by remember { mutableStateOf<SongPlaylistCreation?>(null) }
    var pendingCreation by remember { mutableStateOf<SongPlaylistCreation?>(null) }
    var closing by remember { mutableStateOf(false) }
    var pull by remember { mutableFloatStateOf(0f) }
    var sheetHeight by remember { mutableFloatStateOf(1f) }
    var rebound by remember { mutableStateOf<Job?>(null) }
    val visibility = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val latestDismiss by rememberUpdatedState(onDismiss)
    val latestAdd by rememberUpdatedState(onAdd)
    val locale = LocalConfiguration.current.locales[0] ?: Locale.ROOT
    val shown = remember(entries, parent, query, order, locale) {
        songPlaylistPickerEntries(entries, parent, query, order, locale)
    }
    val title = stringResource(R.string.menu_add_playlist)
    val sortOptions = remember { libraryMenuSpec(LibraryCategory.Playlists).sortOptions }
    val ink = GlasmioTheme.colors.content
    val muted = GlasmioTheme.colors.secondaryContent
    val accent = GlasmioTheme.colors.accent
    val dark = GlasmioTheme.colors.isDark
    val ground = starsPageBackground()
    val listState = key(parent) { rememberLazyListState() }

    fun finish(destinations: List<String> = emptyList(), velocity: Float = 0f) {
        if (closing) return
        closing = true
        onCloseStart()
        rebound?.cancel()
        scope.launch {
            visibility.snapTo((visibility.value - pull / sheetHeight).coerceIn(0f, 1f))
            pull = 0f
            if (destinations.isNotEmpty()) latestAdd(destinations.distinct())
            visibility.animateTo(0f, PlayerSheetCloseSpring,
                initialVelocity = -velocity.coerceAtLeast(0f) / sheetHeight)
            latestDismiss()
        }
    }
    fun parentBack() {
        path = ArrayList(path.dropLast(1))
        query = ""
    }
    fun cancelMulti() {
        multi = false
        selected = emptySet()
    }
    Dialog(
        onDismissRequest = {
            when {
                closing -> Unit
                menu != null -> menu = null
                creation != null -> creation = null
                multi -> cancelMulti()
                query.isNotBlank() -> query = ""
                parent != null -> parentBack()
                else -> finish()
            }
        },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val keyboard = LocalSoftwareKeyboardController.current
        val focusManager = LocalFocusManager.current
        val focus = remember { FocusRequester() }
        val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK) {
                result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { query = it }
            }
        }
        fun clearFocus() {
            keyboard?.hide()
            focusManager.clearFocus()
        }
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        StarsForegroundGlassWindow(window)
        DisposableEffect(window, dark) {
            window?.apply {
                setWindowAnimations(0)
                setDimAmount(0f)
                WindowCompat.getInsetsController(this, decorView).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            onDispose { }
        }
        LaunchedEffect(Unit) { visibility.animateTo(1f, tween(310)) }
        val inset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 8.dp
        val landscape = isPhoneLandscapeLayout()
        val headerHeight = 104.dp
        val backdrop = rememberLayerBackdrop()
        val sortAnchor = rememberGlasmioMenuAnchorState()
        val createAnchor = rememberGlasmioMenuAnchorState()
        val density = LocalDensity.current
        val imeVisible = WindowInsets.ime.getBottom(density) > 0
        val fastVelocity = with(density) { 1000.dp.toPx() }
        val canStart by rememberUpdatedState {
            !closing && creation == null && menu == null && !imeVisible &&
                visibility.value > .995f && !listState.canScrollBackward
        }
        val onRelease by rememberUpdatedState<(Float?) -> Unit> { velocity ->
            when (playbackSheetPullRelease(pull, sheetHeight, velocity, fastVelocity)) {
                SheetPullRelease.Return -> {
                    rebound?.cancel()
                    rebound = scope.launch {
                        Animatable(pull).animateTo(0f, PlayerSheetReturnSpring) {
                            pull = value.coerceAtLeast(0f)
                        }
                    }
                }
                SheetPullRelease.Close, SheetPullRelease.Fling -> { clearFocus(); finish(velocity = velocity ?: 0f) }
            }
        }
        val drag = remember {
            PlayerSheetDrag(
                onStart = { rebound?.cancel() },
                onDelta = { dy -> pull = (pull + dy).coerceAtLeast(0f) },
                onFinish = { onRelease(it) },
            )
        }
        // Menus must be hosted inside this Dialog window, not behind it in the activity.
        GlasmioMenuHost {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.matchParentSize().starsModalBackdrop {
                modalBackdropProgress(visibility.value, pull / sheetHeight)
            })
            Box(
                Modifier.fillMaxSize().padding(top = inset)
                    .onSizeChanged { sheetHeight = it.height.toFloat().coerceAtLeast(1f) }
                    .graphicsLayer { translationY = size.height * (1f - visibility.value) + pull }
                    .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)).background(ground)
                    .semantics { paneTitle = title }.topEdgeDismissDrag(drag) { canStart() },
            ) {
                val frost = rememberTopMaskPresence(listState.canScrollBackward)
                val showFrost by remember(frost) { derivedStateOf { frost.value > .005f } }
                Box(Modifier.fillMaxSize().imePadding().navigationBarsPadding()) {
                    Box(Modifier.matchParentSize().layerBackdrop(backdrop, reuseContent = true)
                        .trackBackdropPosition(backdrop).background(ground)) {
                        StarsScrollableBody {
                            LazyColumn(
                                Modifier.fillMaxSize().background(ground), state = listState,
                                contentPadding = PaddingValues(top = headerHeight, bottom = 82.dp),
                                userScrollEnabled = !closing && menu == null && creation == null,
                            ) {
                                item("heading") {
                                    Text(if (parent == null) stringResource(R.string.song_playlist_picker_all)
                                        else entries.firstOrNull { it.folderId == parent }?.name.orEmpty(),
                                        Modifier.padding(start = 18.dp, top = 9.dp, bottom = 5.dp).semantics { heading() },
                                        fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = ink)
                                }
                                if (shown.isEmpty()) item("empty") {
                                    Text(stringResource(if (query.isBlank()) R.string.library_empty_playlists else R.string.hub_no_search_results),
                                        Modifier.padding(horizontal = 18.dp, vertical = 15.dp), color = muted, fontSize = 14.sp)
                                }
                                itemsIndexed(shown, key = { _, item -> item.route }) { index, entry ->
                                    val folder = entry.folderId
                                    val enabled = !closing && (folder == null || !multi)
                                    val checked = entry.name in selected
                                    val side = if (landscape) 38.dp else 39.dp
                                    val origin = rememberPlaylistEntryOrigin(entry, 6.dp)
                                    Column(animateTrackItem().fillMaxWidth().padding(horizontal = 18.dp)) {
                                        Row(Modifier.fillMaxWidth()
                                            .semantics { if (multi && folder == null) this.selected = checked }
                                            .starsButtonAction(enabled = enabled, feedback = false) {
                                                clearFocus()
                                                when {
                                                    folder != null -> {
                                                        path = ArrayList(path + folder)
                                                        query = ""
                                                    }
                                                    multi -> selected = toggleSongPlaylistSelection(selected, entry)
                                                    else -> finish(listOf(entry.name))
                                                }
                                            }.padding(vertical = 3.dp)
                                            .alpha(if (enabled) 1f else .42f),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(11.dp),
                                        ) {
                                            if (multi && folder == null) SfIcon(
                                                if (checked) "checkmark.circle.fill" else "circle",
                                                null, size = 20.dp, tint = if (checked) accent else muted.copy(alpha = .55f),
                                            )
                                            PlaylistEntryArtwork(entry, coverFor, albumIdsFor, origin, Modifier.size(side), side)
                                            Text(entry.name, Modifier.weight(1f), fontSize = 15.sp, color = ink,
                                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            if (folder != null) EntryChevron(Modifier.padding(end = 2.dp), ink.copy(alpha = .24f))
                                        }
                                        if (index < shown.lastIndex) Box(
                                            Modifier.fillMaxWidth().padding(start = side + 11.dp + if (multi && folder == null) 31.dp else 0.dp)
                                                .height(.65.dp).background(GlasmioTheme.colors.separator),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (showFrost) FrostedTopMask(
                        backdrop, headerHeight + 4.dp, ground,
                        modifier = Modifier.align(Alignment.TopCenter).graphicsLayer { alpha = frost.value },
                        fadesAtBottom = true, fadeHeight = 40.dp, gradualGradient = landscape,
                        dividerOwnsStatusBar = false, touchOpacity = { frost.value },
                    )
                    CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
                        Column(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(headerHeight)
                            .padding(horizontal = 18.dp).padding(top = 16.dp)) {
                            Box(Modifier.fillMaxWidth().height(40.dp)) {
                                StarsBackButton(
                                    onClick = { clearFocus(); if (parent != null && !multi) parentBack() else finish() },
                                    size = 40.dp, modifier = Modifier.align(Alignment.CenterStart),
                                    description = stringResource(if (parent != null && !multi) R.string.playlist_add_back else android.R.string.cancel),
                                    ink = ink, glyphHeight = 17.dp, showsClose = parent == null || multi,
                                )
                                Text(if (multi) stringResource(R.string.song_playlist_picker_add_to) else title,
                                    Modifier.align(Alignment.Center).padding(horizontal = 47.dp).semantics { heading() },
                                    color = ink, textAlign = TextAlign.Center, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (multi) {
                                    StarsPillButton(Modifier.align(Alignment.CenterEnd).size(40.dp),
                                        if (selected.isEmpty()) muted.copy(alpha = .18f) else accent,
                                        { clearFocus(); finish(selected.toList()) }, enabled = selected.isNotEmpty() && !closing,
                                    ) {
                                        StarsButtonGlyph(StarsButtonIcon.Done, stringResource(R.string.welcome_done), 18.dp,
                                            if (selected.isEmpty()) muted else Color.White)
                                    }
                                } else PickerIcon(R.drawable.icon_menu_sort_outline, stringResource(R.string.playlist_sort),
                                    Modifier.align(Alignment.CenterEnd).glasmioMenuAnchor(sortAnchor, onOpenMenu = { menu = SongPlaylistMenu.Sort }),
                                    size = 40.dp, ink = ink, onClick = { clearFocus(); menu = SongPlaylistMenu.Sort })
                            }
                            Spacer(Modifier.height(5.dp))
                            SharedChromeSurface(null, sharePalette = false, cancelPressFeedback = true,
                                modifier = Modifier.fillMaxWidth().height(40.dp), shape = CircleShape) {
                                Row(Modifier.fillMaxSize().padding(start = 12.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    SearchGlyph(SearchIcon.Magnifier, ink, 17.dp)
                                    BasicTextField(query, { query = it }, Modifier.weight(1f).padding(start = 8.dp).focusRequester(focus),
                                        textStyle = TextStyle(color = ink, fontSize = 15.sp), singleLine = true,
                                        cursorBrush = SolidColor(accent), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                        keyboardActions = KeyboardActions(onSearch = { clearFocus() }),
                                        decorationBox = { field ->
                                            Box {
                                                if (query.isEmpty()) Text(stringResource(R.string.song_playlist_picker_search),
                                                    fontSize = 15.sp, color = ink.copy(alpha = .42f), maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis)
                                                field()
                                            }
                                        },
                                    )
                                    Box(Modifier.size(34.dp).clip(CircleShape).starsButtonAction {
                                        if (query.isNotEmpty()) { query = ""; focus.requestFocus(); keyboard?.show() }
                                        else try {
                                            voice.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                                                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM))
                                        } catch (_: ActivityNotFoundException) {
                                            focus.requestFocus(); keyboard?.show()
                                        }
                                    }, contentAlignment = Alignment.Center) {
                                        SearchGlyph(if (query.isEmpty()) SearchIcon.Mic else SearchIcon.Clear, ink, 17.dp,
                                            stringResource(if (query.isEmpty()) R.string.hub_voice_search else R.string.hub_clear_search))
                                    }
                                }
                            }
                        }
                        if (!imeVisible) {
                            Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                                .padding(horizontal = 24.dp).padding(bottom = 14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                if (multi) Spacer(Modifier.size(44.dp))
                                else PickerIcon(R.drawable.icon_ref_playlist_plus, stringResource(R.string.library_playlist_add_menu),
                                    Modifier.glasmioMenuAnchor(createAnchor, onOpenMenu = { menu = SongPlaylistMenu.Create }),
                                    size = 44.dp, ink = ink, onClick = { clearFocus(); menu = SongPlaylistMenu.Create })
                                PickerIcon(if (multi) R.drawable.icon_ref_close else R.drawable.icon_ref_library_settings,
                                    stringResource(if (multi) android.R.string.cancel else R.string.song_playlist_picker_select),
                                    Modifier, 44.dp, ink) { clearFocus(); if (multi) cancelMulti() else multi = true }
                            }
                        }
                        StarsGlassMenu(
                            expanded = menu == SongPlaylistMenu.Sort,
                            onExpandedChange = { if (it) menu = SongPlaylistMenu.Sort else if (menu == SongPlaylistMenu.Sort) menu = null },
                            itemCount = sortOptions.size, backdrop = backdrop, menuAnchorState = sortAnchor,
                            menuWidth = 224.dp, heightOverride = 20.dp + 38.dp * sortOptions.size,
                        ) { panel, close ->
                            sortOptions.forEach { choice ->
                                GlasmioMenuItem(title = stringResource(choice.label), backdrop = panel, rowHeight = 38.dp,
                                    checked = order.option == choice, reserveIconSpace = false, compactMultiline = true,
                                    horizontalPadding = 14.dp, onClick = { order = LibrarySortOrder(choice); close() })
                            }
                        }
                        StarsGlassMenu(
                            expanded = menu == SongPlaylistMenu.Create,
                            onExpandedChange = { if (it) menu = SongPlaylistMenu.Create else if (menu == SongPlaylistMenu.Create) menu = null },
                            itemCount = 2, backdrop = backdrop, menuAnchorState = createAnchor,
                            targetRightInWindowPx = createAnchor.bounds?.left?.toInt()?.plus(with(density) { 224.dp.roundToPx() }),
                            forceAboveAnchor = true, menuWidth = 224.dp, heightOverride = 96.dp,
                            onClosed = { creation = pendingCreation; pendingCreation = null },
                        ) { panel, close ->
                            GlasmioMenuItem(title = stringResource(R.string.library_create_playlist_folder), backdrop = panel,
                                rowHeight = 38.dp, checked = null, compactMultiline = true, horizontalPadding = 16.dp,
                                icon = { Icon(painterResource(R.drawable.icon_ref_playlist_folder_add), null, Modifier.size(22.dp), tint = ink) },
                                onClick = { pendingCreation = SongPlaylistCreation.Folder; close() })
                            GlasmioMenuItem(title = stringResource(R.string.library_new_playlist), backdrop = panel,
                                rowHeight = 38.dp, checked = null, compactMultiline = true, horizontalPadding = 16.dp,
                                icon = { Icon(painterResource(R.drawable.icon_song_menu_playlist), null, Modifier.size(19.dp), tint = ink) },
                                onClick = { pendingCreation = SongPlaylistCreation.Playlist; close() })
                        }
                    }
                    if (creation == SongPlaylistCreation.Folder) PlaylistFolderDialog(
                        visible = true,
                        existing = entries.filter { it.parent == parent && it.folderId != null }.map { it.name },
                        backdrop = backdrop, onDismiss = { creation = null },
                        onCreate = { name -> onCreateFolder(parent, name); creation = null; query = "" },
                    )
                    if (creation == SongPlaylistCreation.Playlist) PlaylistCreateSheet(
                        existing = entries.filter { it.folderId == null }.map { it.name },
                        anchor = createAnchor, backdrop = backdrop,
                        onDismiss = { creation = null },
                        onCreate = { name, cover ->
                            onCreatePlaylist(parent, name, cover)
                            creation = null
                            finish(listOf(name))
                        },
                    )
                }
            }
        }
        }
    }
}

@Composable
private fun PickerIcon(drawable: Int, label: String, modifier: Modifier, size: androidx.compose.ui.unit.Dp,
    ink: Color, onClick: () -> Unit,
) {
    StarsGlassIconButton(onClick, size, modifier) {
        Icon(painterResource(drawable), label, Modifier.size(23.dp), tint = ink)
    }
}


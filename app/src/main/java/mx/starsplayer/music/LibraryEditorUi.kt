package mx.starsplayer.music


import android.content.Intent
import android.net.Uri
import android.view.Window
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.interaction.MutableInteractionSource
import mx.starsplayer.music.ui.theme.StarsPressIndication
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.res.painterResource
import io.github.neoruaa.glasmio.ui.GlasmioMixedText as Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.onGloballyPositioned
import io.github.neoruaa.glasmio.glass.GlasmioMenuAnchorState
import io.github.neoruaa.glasmio.ui.rememberGlasmioSurfaceTouch
import io.github.neoruaa.glasmio.glass.LiquidMenuMorphMotion
import io.github.neoruaa.glasmio.glass.LiquidMenuContour
import io.github.neoruaa.glasmio.glass.LiquidMenuContourWorkspace
import androidx.compose.ui.graphics.Outline
import io.github.neoruaa.glasmio.glass.LiquidMenuMorphSurface
import io.github.neoruaa.glasmio.glass.render.Backdrop
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import kotlinx.coroutines.launch
import io.github.neoruaa.glasmio.core.GlasmioTheme
import mx.starsplayer.music.ui.theme.StarsGlass
import io.github.neoruaa.glasmio.glass.GlasmioBackdropHost

internal data class LibraryEntryDraft(val order: List<LibraryCategory>, val hidden: Set<String>) {
    fun toggle(entry: LibraryCategory): LibraryEntryDraft =
        copy(hidden = if (entry.route in hidden) hidden - entry.route else hidden + entry.route)

    fun move(entry: LibraryCategory, direction: Int): LibraryEntryDraft {
        val index = order.indexOf(entry)
        val next = index + direction
        if (index < 0 || next !in order.indices) return this
        return copy(order = order.toMutableList().apply { add(next, removeAt(index)) })
    }
}

internal val LibraryEntrySideInset = 24.dp

/** The full-window morph canvas remains independent of the eventual editor
 * extent (centered on a tablet, expanded on a phone). */
internal fun playlistEditorMorphOrigin(destination: Rect?, dialogRoot: Offset?): Offset? =
    if (destination == null) null else dialogRoot

internal fun playlistEditorKeyboardOverlap(panelBottom: Dp, panelHeight: Dp, fullHeight: Dp, imeBottom: Dp): Dp =
    (panelBottom - (fullHeight - imeBottom)).coerceIn(0.dp, (panelHeight - 72.dp).coerceAtLeast(0.dp))

internal fun playlistEditorMorphBoundsAligned(frame: Rect, destination: Rect): Boolean =
    kotlin.math.abs(frame.left - destination.left) <= .75f &&
        kotlin.math.abs(frame.top - destination.top) <= .75f &&
        kotlin.math.abs(frame.right - destination.right) <= .75f &&
        kotlin.math.abs(frame.bottom - destination.bottom) <= .75f

internal fun readLibraryEntryOrder(stored: String?): List<LibraryCategory> =
    (stored.orEmpty().split(',').mapNotNull(LibraryCategory.byRoute::get).filterNot(LibraryCategory::tabletSidebarOnly) + LibraryCategory.mobileEntries).distinct()

@Composable
internal fun LibraryEntryRow(
    entry: LibraryCategory,
    draft: LibraryEntryDraft?,
    editing: Boolean,
    editAmount: State<Float>,
    lifted: Boolean = false,
    modifier: Modifier,
    capsule: Boolean = false,
    contentInset: Dp = LibraryEntrySideInset,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
    onMove: (Int) -> Boolean,
) {
    val ink = GlasmioTheme.colors.content
    val divider = GlasmioTheme.colors.separator
    val moveUp = stringResource(R.string.library_entry_move_up)
    val moveDown = stringResource(R.string.library_entry_move_down)
    val reorder = stringResource(R.string.library_entry_reorder)
    val index = draft?.order?.indexOf(entry) ?: -1
    val checked = draft == null || entry.route !in draft.hidden
    val available = editing || entry.available
    val rowInk = if (available) ink else ink.copy(alpha = .45f)
    val indicator = painterResource(if (checked) R.drawable.icon_ref_entry_checked else R.drawable.icon_ref_entry_unchecked)
    val handle = painterResource(R.drawable.icon_ref_reorder)
    val interaction = remember { MutableInteractionSource() }
    val press = remember(ink) { StarsPressIndication(ink, fullWidth = true) }
    Column(modifier) {
        // A fixed row layout: only translations and opacity follow the edit spring.
        // This keeps the grid and the existing labels from being remeasured every frame.
        val face = if (capsule) Modifier.padding(bottom = 13.dp).clip(CircleShape)
            .then(if (lifted) Modifier else Modifier.background(ink.copy(alpha = .053f))) else Modifier
        Box(Modifier.fillMaxWidth().then(face).height(if (capsule) 43.dp else 44.dp).then(
            when {
                lifted -> Modifier
                editing -> Modifier.toggleable(checked, interactionSource = interaction, indication = press,
                    role = Role.Checkbox, onValueChange = { onToggle() })
                else -> Modifier.starsButtonAction(enabled = available, interactionSource = interaction, indication = press, onClick = onOpen)
            }
        ).padding(horizontal = if (capsule) 17.dp else contentInset)) {
            Row(Modifier.fillMaxSize().padding(end = if (editing) 66.dp else 20.dp).graphicsLayer {
                translationX = 28.dp.toPx() * editAmount.value
            }, verticalAlignment = Alignment.CenterVertically) {
                LibraryCategoryGlyph(entry, 24.dp, rowInk)
                Text(stringResource(entry.title), Modifier.weight(1f).padding(start = 10.dp),
                    fontSize = 16.sp, color = rowInk, maxLines = 1)
            }
            Icon(indicator, null, Modifier.align(Alignment.CenterStart).size(18.dp).graphicsLayer {
                alpha = editAmount.value
            }, tint = if (checked) ink else ink.copy(alpha = if (capsule) .22f else .29f))
            Box(Modifier.align(Alignment.CenterEnd).graphicsLayer {
                alpha = (1f - editAmount.value) * if (available) 1f else .45f
            }) {
                EntryChevron()
            }
            Box(Modifier.align(Alignment.CenterEnd).width(38.dp).fillMaxHeight().then(
                if (editing && !lifted) Modifier.semantics {
                    contentDescription = reorder
                    customActions = buildList {
                        if (index > 0) add(CustomAccessibilityAction(moveUp) { onMove(-1) })
                        if (index >= 0 && index < (draft?.order?.lastIndex ?: -1)) {
                            add(CustomAccessibilityAction(moveDown) { onMove(1) })
                        }
                    }
                } else Modifier
            ), contentAlignment = Alignment.CenterEnd) {
                Icon(handle, null, Modifier.size(19.dp).graphicsLayer { alpha = editAmount.value },
                    tint = ink.copy(alpha = .27f))
            }
        }
        if (!capsule) Spacer(Modifier.fillMaxWidth().padding(horizontal = contentInset).height(1.dp).drawBehind {
            val start = (34.dp.toPx() + 28.dp.toPx() * editAmount.value).coerceAtMost(size.width)
            drawRect(divider, topLeft = Offset(start, 0f), size = Size(size.width - start, size.height))
        })
    }
}

/** Diagnostic-only timeline; the existing opt-in frame-probe build flag is false in normal releases. */
internal fun playlistMorphProbe(stage: String) {
    if (io.github.zennmn.lyrickt.BuildConfig.LYRIC_FRAME_PROBE) {
        android.util.Log.i("StarsPlaylistMorph", "t=${android.os.SystemClock.elapsedRealtimeNanos()} stage=$stage")
    }
}
@Composable
@OptIn(ExperimentalFoundationApi::class)
internal fun PlaylistCreateSheet(
    existing: List<String>, anchor: GlasmioMenuAnchorState, backdrop: Backdrop,
    onDismiss: () -> Unit, initialName: String? = null, initialCover: Uri? = null,
    onCloseStart: () -> Unit = {},
    onCreate: (String, Uri?) -> Unit,
) {
    if (io.github.zennmn.lyrickt.BuildConfig.LYRIC_FRAME_PROBE) remember { playlistMorphProbe("editor_compose") }
    val context = LocalContext.current
    val sourceView = LocalView.current
    val focus = remember { FocusRequester() }
    val nameVisibility = remember { BringIntoViewRequester() }
    var name by rememberSaveable(initialName) { mutableStateOf(initialName.orEmpty()) }
    var chosen by rememberSaveable(initialName) { mutableStateOf(initialCover?.toString()) }
    val cover = chosen?.let(Uri::parse)
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) chosen = uri.toString()
    }
    val normalized = localPlaylistName(name)
    val duplicate = normalized.isNotEmpty() && normalized != initialName && normalized in existing
    val canCreate = normalized.isNotEmpty() && !duplicate
    val scope = rememberCoroutineScope()
    val motion = remember { LiquidMenuMorphMotion() }
    val tabletSheet = isTabletContentLayout()
    val tabletFallback = remember { Animatable(0f) }
    val surfaceTouch = rememberGlasmioSurfaceTouch()
    DisposableEffect(anchor) {
        anchor.retainOpeningPress()
        onDispose { anchor.release() }
    }
    var closing by remember { mutableStateOf(false) }
    var sheetWindow by remember { mutableStateOf<Window?>(null) }
    fun finish(animateBack: Boolean = true, callback: () -> Unit) {
        if (closing) return
        closing = true
        onCloseStart()
        // The text field is in the Dialog window; the activity's IME controller cannot hide it.
        sheetWindow?.let { WindowCompat.getInsetsController(it, it.decorView).hide(WindowInsetsCompat.Type.ime()) }
        scope.launch {
            if (animateBack && motion.initialized) motion.animateTo(false)
            else if (tabletSheet) tabletFallback.animateTo(0f, tween(220))
            anchor.release()
            callback()
        }
    }
    val dismiss = { finish(callback = onDismiss) }
    val create: () -> Unit = {
        if (canCreate) {
            finish(animateBack = true) {
                val reusable = cover?.takeIf { uri ->
                    runCatching {
                        context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }.isSuccess
                }
                onCreate(normalized, reusable)
            }
        }
    }
    val foreground = GlasmioTheme.colors.content
    val ground = starsPageBackground()
    val accent = GlasmioTheme.colors.accent
    val dark = GlasmioTheme.colors.isDark
    val rule = GlasmioTheme.colors.separator
    val title = stringResource(if (initialName == null) R.string.library_new_playlist else R.string.playlist_edit)
    val nameHint = stringResource(R.string.library_playlist_name)

    Dialog(onDismissRequest = dismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        if (io.github.zennmn.lyrickt.BuildConfig.LYRIC_FRAME_PROBE) remember { playlistMorphProbe("dialog_compose") }
        val window = LocalWindowInfo.current
        val keyboard = LocalSoftwareKeyboardController.current
        val dialogView = LocalView.current
        val dialogWindow = (dialogView.parent as? DialogWindowProvider)?.window
        DisposableEffect(dialogWindow) {
            sheetWindow = dialogWindow
            onDispose { if (sheetWindow === dialogWindow) sheetWindow = null }
        }
        DisposableEffect(dialogWindow, dark) {
            dialogWindow?.apply {
                setWindowAnimations(0)
                setDimAmount(0f)
                WindowCompat.getInsetsController(this, decorView)
                    .isAppearanceLightStatusBars = !dark
            }
            onDispose { }
        }
        val density = LocalDensity.current
        val contourWorkspace = remember { LiquidMenuContourWorkspace() }
        val restClip = remember { Path() }
        val corner = with(density) { 34.dp.toPx() }
        var target by remember { mutableStateOf<Rect?>(null) }
        var dialogRootOrigin by remember { mutableStateOf<Offset?>(null) }
        var editorOpened by remember { mutableStateOf(false) }
        val firstVisibleDraw = if (io.github.zennmn.lyrickt.BuildConfig.LYRIC_FRAME_PROBE) remember { booleanArrayOf(false) } else null
        val fallback = if (tabletSheet) tabletFallback else remember { Animatable(0f) }
        fun revealed(): Float = if (motion.initialized) motion.frame.contentProgress else fallback.value
        BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned {
            val origin = it.localToScreen(Offset.Zero)
            if (origin.x.isFinite() && origin.y.isFinite()) {
                if (dialogRootOrigin == null) playlistMorphProbe("root_measured")
                dialogRootOrigin = origin
            }
        }.drawWithContent {
            val p = revealed()
            if (firstVisibleDraw != null && !firstVisibleDraw[0] && p > 0f) {
                firstVisibleDraw[0] = true
                playlistMorphProbe("first_visible_draw")
            }
            if (p > 0f) drawRect(Color.Black.copy(alpha = if (tabletSheet) modalBackdropDimAlpha(p)
                else (if (dark) .38f else .20f) * p))
            drawContent()
        }) {
        val direction = LocalLayoutDirection.current
        val safe = WindowInsets.systemBars.union(WindowInsets.displayCutout)
        val safeLeft = with(density) { safe.getLeft(this, direction).toDp() }
        val safeTop = with(density) { safe.getTop(this).toDp() }
        val safeRight = with(density) { safe.getRight(this, direction).toDp() }
        val safeBottom = with(density) { safe.getBottom(this).toDp() }
        val tabletPanel = tabletMusicFormPanel(maxWidth, maxHeight, safeLeft, safeTop, safeRight, safeBottom,
            widthCap = 560.dp, heightCap = 620.dp)
        // Keep the measured anchor-morph destination fixed while the IME appears:
        // only the overlapping bottom part of the form is taken out of the scroll viewport.
        val imeBottom = with(density) { WindowInsets.ime.getBottom(this).toDp() }
        val keyboardOverlap = playlistEditorKeyboardOverlap(tabletPanel.bottom, tabletPanel.height, maxHeight, imeBottom)
        val coverSize = ((if (tabletSheet) tabletPanel.width else maxWidth) * .41f).coerceIn(116.dp, 205.dp)
        // The native IME reports a changing inset. Once its actual viewport has
        // measured, make the focused name row visible rather than leaving it
        // below the keyboard behind the scrollable artwork. Restart on resize,
        // not every frame or manual scroll.
        LaunchedEffect(editorOpened, closing, imeBottom, keyboardOverlap, tabletPanel.height) {
            if (!editorOpened || closing || imeBottom <= 0.dp) return@LaunchedEffect
            withFrameNanos { }
            withFrameNanos { }
            if (!closing) nameVisibility.bringIntoView()
        }
        if (tabletSheet) TabletMusicFormOutsideDismiss(tabletPanel, maxWidth, maxHeight,
            !closing && revealed() >= .985f, dismiss)
        val destination = target
        @Composable fun RenderMorph(origin: Offset) {
            // Identical contour/portal to Glasmio's menus, in real screen coordinates.
            LiquidMenuMorphSurface(
                motion = motion, screenOrigin = origin, backdrop = backdrop,
                exportChildBackdrop = false, sourcePortal = anchor.portal,
                shaderPrograms = anchor.shaderPrograms, menuScale = { 1f },
                transformOrigin = TransformOrigin(.5f, 0f), highlight = surfaceTouch.highlight,
                sourceHasGlassBackground = anchor.sourceHasGlassBackground,
                sourceMaterial = anchor.sourceMaterial, sourceFrostRadius = anchor.sourceFrostRadius,
                sourceMaterialPaint = anchor.sourceMaterialPaint, sourceMaterialEffect = anchor.sourceMaterialEffect,
                sourceUsesShadowLift = anchor.sourceUsesShadowLift, sourceUsesInnerShadows = anchor.sourceUsesInnerShadows,
                sourceNativeMaterial = anchor.sourceNativeMaterial,
                sourceBackdrop = anchor.sourceBackdrop?.takeUnless { it === backdrop },
            ) { }
        }
        // The small tablet panel or inset phone sheet is a destination, not the
        // clipping/sampling viewport for the source toolbar's shared portal.
        if (motion.initialized && !motion.isExpandedSettled) {
            playlistEditorMorphOrigin(destination, dialogRootOrigin)?.let { RenderMorph(it) }
        }
        val targetModifier = if (tabletSheet) {
            Modifier.align(AbsoluteAlignment.TopLeft).absoluteOffset(tabletPanel.left, tabletPanel.top)
                .size(tabletPanel.width, tabletPanel.height)
                .then(if (!closing && ((motion.isExpandedSettled && destination != null && playlistEditorMorphBoundsAligned(motion.frame.bounds, destination)) || (!motion.initialized && fallback.value >= .985f)))
                    Modifier.shadow(24.dp, RoundedCornerShape(34.dp), clip = false) else Modifier)
        } else Modifier.fillMaxSize().statusBarsPadding().padding(top = 10.dp)
        Box(targetModifier.onGloballyPositioned {
                val position = it.localToScreen(Offset.Zero)
                if (position.x.isFinite() && position.y.isFinite() && it.size.width > 0 && it.size.height > 0) {
                    if (target == null) playlistMorphProbe("target_measured")
                    target = Rect(position, Size(it.size.width.toFloat(), it.size.height.toFloat()))
                }
            }) {
        Box(Modifier.fillMaxSize().graphicsLayer {
            val p = revealed()
            if (motion.initialized && destination != null && (!motion.isExpandedSettled ||
                    !playlistEditorMorphBoundsAligned(motion.frame.bounds, destination))) {
                val frame = motion.frame.bounds
                transformOrigin = TransformOrigin(0f, 0f)
                translationX = frame.left - destination.left
                translationY = frame.top - destination.top
                scaleX = frame.width / size.width.coerceAtLeast(1f)
                scaleY = frame.height / size.height.coerceAtLeast(1f)
            }
            alpha = ((p - .22f) / .78f).coerceIn(0f, 1f)
        }.drawWithContent {
            val moving = motion.initialized && !motion.isExpandedSettled
            val frame = if (moving) motion.frame else null
            val bounds = Rect(Offset.Zero, size)
            if (frame != null && revealed() < .985f) {
                // Clip the opaque editor to the same menu silhouette while it takes over.
                val radii = Offset(frame.radiusX * size.width / frame.bounds.width,
                    frame.radiusY * size.height / frame.bounds.height)
                val shape = LiquidMenuContour(bounds, radii, null, Offset.Zero, 0f, contourWorkspace)
                val outline = shape.createOutline(size, layoutDirection, this) as? Outline.Generic
                if (outline != null) clipPath(outline.path) { this@drawWithContent.drawContent() }
            } else {
                restClip.rewind()
                val lower = if (tabletSheet) CornerRadius(corner) else CornerRadius.Zero
                restClip.addRoundRect(RoundRect(bounds, CornerRadius(corner), CornerRadius(corner), lower, lower))
                clipPath(restClip) { this@drawWithContent.drawContent() }
            }
        }) {
            Column(Modifier.fillMaxSize().background(ground)
                .then(surfaceTouch.inputModifier(enabled = !closing))
                .then(surfaceTouch.targetModifier()).then(surfaceTouch.glowModifier(dark))
                .then(if (tabletSheet) Modifier.padding(bottom = keyboardOverlap) else Modifier.imePadding())) {
                Spacer(Modifier.height(72.dp))
                StarsScrollableBody(Modifier.weight(1f)) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState(), enabled = !closing)
                    .padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(Modifier.height(18.dp))
                    val shape = RoundedCornerShape(7.dp)
                    Box(Modifier.size(coverSize).clip(shape).border(.5.dp, rule, shape)
                        .background(foreground.copy(alpha = .055f))
                        .starsButtonAction() { keyboard?.hide(); gallery.launch(arrayOf("image/*")) },
                        contentAlignment = Alignment.Center) {
                        val bitmap by rememberArtwork(context, cover, 512)
                        if (bitmap != null) Image(remember(bitmap) { bitmap!!.asImageBitmap() }, null,
                            Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        Box(Modifier.size(53.dp).background(Color.Black.copy(alpha = .94f), CircleShape),
                            contentAlignment = Alignment.Center) {
                            Icon(painterResource(R.drawable.icon_ref_photo), stringResource(R.string.library_playlist_cover),
                                Modifier.size(22.dp), tint = Color.White)
                        }
                    }
                    Spacer(Modifier.height(48.dp))
                    Box(Modifier.fillMaxWidth().heightIn(min = 54.dp).bringIntoViewRequester(nameVisibility), contentAlignment = Alignment.Center) {
                        BasicTextField(name, { name = it.take(80) },
                            modifier = Modifier.fillMaxWidth().focusRequester(focus)
                                .semantics { contentDescription = nameHint },
                            singleLine = true,
                            textStyle = TextStyle(color = foreground, fontSize = 20.sp,
                                fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center),
                            cursorBrush = SolidColor(accent), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { if (canCreate) create() }),
                            decorationBox = { inner ->
                                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                    if (name.isEmpty()) Text(nameHint, color = foreground.copy(alpha = .25f),
                                        fontSize = 20.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                                    inner()
                                }
                            })
                    }
                    Spacer(Modifier.fillMaxWidth().height(.5.dp).background(rule))
                    if (duplicate) Text(stringResource(R.string.library_playlist_duplicate),
                        Modifier.padding(top = 8.dp), color = GlasmioTheme.colors.secondaryContent, fontSize = 13.sp)
                    Spacer(Modifier.height(16.dp))
                }
                }
            }
            // Only the header's two controls sample glass. The form below them is
            // opaque, so capturing the full scrolling/IME-resizing sheet is unnecessary.
            GlasmioBackdropHost(
                modifier = Modifier.fillMaxWidth().height(72.dp),
                sampledContent = { Box(Modifier.fillMaxSize().background(ground)) },
                overlayContent = {
                    Box(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
                        Box(Modifier.align(Alignment.CenterStart)) {
                            StarsGlassGlyphButton(StarsButtonIcon.Close, stringResource(android.R.string.cancel),
                                44.dp, 18.dp, foreground, dismiss)
                        }
                        Text(title, Modifier.align(Alignment.Center).padding(horizontal = 53.dp), fontSize = 17.sp,
                            textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold, color = foreground)
                        Box(Modifier.align(Alignment.CenterEnd)) {
                            EditorConfirmButton(canCreate && !closing, stringResource(if (initialName == null) R.string.library_playlist_create else R.string.welcome_done), create)
                        }
                    }
                },
            )
        }
        }
        }
        LaunchedEffect(window, closing) {
            if (closing) return@LaunchedEffect
            // Geometry, not keyboard focus, starts the opening transaction on
            // both phones and tablets. Only the input method needs focus.
            snapshotFlow { playlistEditorMorphOrigin(target, dialogRootOrigin) }.first { it != null }
            val destination = snapshotFlow { target }.first { it != null }!!
            val rootScreen = IntArray(2).also(sourceView::getLocationOnScreen)
            val rootWindow = IntArray(2).also(sourceView::getLocationInWindow)
            val toScreen = Offset((rootScreen[0] - rootWindow[0]).toFloat(), (rootScreen[1] - rootWindow[1]).toFloat())
            playlistMorphProbe("anchor_acquire_begin")
            val source = anchor.acquire(hideSource = false)?.translate(toScreen)
            playlistMorphProbe(if (source != null) "anchor_acquired" else "anchor_missing")
            if (source != null) {
                motion.initialize(source, destination, corner, density.density, through = source)
                if (!tabletSheet) motion.setOpeningDirection(false)
                // Compose the retained portal before handing off the source surface.
                withFrameNanos { }
                anchor.hideLiveSource()
            }
            anchor.releaseOpeningPress()
            playlistMorphProbe("morph_start")
            if (source != null) motion.animateTo(true)
            else fallback.animateTo(1f, tween(220))
            if (!closing) {
                editorOpened = true
                playlistMorphProbe("morph_settled")
            }
        }
        // The native keyboard still opens automatically. Let the original
        // source-to-panel animation settle first so IME insets cannot change
        // its destination during the initial morph.
        LaunchedEffect(editorOpened, closing, window) {
            if (!editorOpened || closing) return@LaunchedEffect
            snapshotFlow { window.isWindowFocused }.first { it }
            withFrameNanos { }
            if (!closing) focus.requestFocus()
            withFrameNanos { }
            if (!closing) keyboard?.show()
        }
        // Retarget only for genuine window/configuration geometry changes. IME
        // changes its internal scroll viewport, never the outer morph extent.
        // Cancel this observer before the reverse handoff.
        LaunchedEffect(editorOpened, closing) {
            if (!editorOpened || closing || !motion.initialized) return@LaunchedEffect
            snapshotFlow { target }.filterNotNull().collectLatest { updated ->
                motion.animateToTarget(updated, corner)
            }
        }
    }
}


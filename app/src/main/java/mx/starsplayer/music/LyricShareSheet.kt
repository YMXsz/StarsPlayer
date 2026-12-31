package mx.starsplayer.music

import android.content.Context
import android.content.Intent
import android.content.ActivityNotFoundException
import android.graphics.Bitmap
import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.layout.LayoutCoordinates
import io.github.neoruaa.glasmio.ui.measureMixedText
import io.github.neoruaa.glasmio.ui.GlasmioAlertDialog
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonSpec
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonRole
import io.github.zennmn.lyrickt.NativeLyricsView
import kotlin.math.min
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.draw.clipToBounds
import kotlin.math.roundToInt
import androidx.compose.animation.animateColorAsState
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.first
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import io.github.neoruaa.glasmio.ui.GlasmioMixedText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.text.font.FontFamily
import io.github.neoruaa.glasmio.icons.SfIcon
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.graphics.drawable.toBitmap
import androidx.core.view.WindowCompat
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.layerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop
import io.github.neoruaa.glasmio.glass.trackBackdropPosition
import io.github.zennmn.lyrickt.LyricLine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mx.starsplayer.music.ui.theme.StarsForegroundGlassWindow

internal const val LyricShareCharacterLimit = 150

internal data class LyricShareLine(val sourceIndex: Int, val text: String, val background: Boolean = false)
internal data class LyricShareRequest(
    val song: DeviceSong, val lines: List<LyricShareLine>, val selectedAt: Int?,
    val fromPlayback: Boolean = false, val sourceVisual: NativeLyricsView.LyricShareVisual? = null,
    val sourceTextSize: Float = 30f,
) {
    val sourceBounds: RectF? get() = sourceVisual?.bounds
}

internal fun lyricShareVisibleProgress(visibility: Float, pull: Float, height: Float): Float =
    (visibility - pull / height.coerceAtLeast(1f)).coerceIn(0f, 1f)

internal fun lyricShareEntryFlightActive(sourceHidden: Boolean, closing: Boolean, progress: Float): Boolean =
    sourceHidden && !closing && progress < .9999f

private data class LyricShareTone(val left: Color, val right: Color, val text: Color)

internal fun lyricShareLines(lines: List<LyricLine>): List<LyricShareLine> =
    lines.flatMapIndexed { index, line ->
        listOf(line.main, line.background).mapIndexedNotNull { voiceIndex, voice ->
            lyricReadingVoiceText(voice).takeIf { it.isNotBlank() }
                ?.let { LyricShareLine(index, it, background = voiceIndex == 1) }
        }
    }

internal fun lyricShareCount(lines: List<LyricShareLine>, selection: IntRange?): Int =
    selection?.let { lines.slice(it).sumOf { row -> row.text.codePointCount(0, row.text.length) } } ?: 0

/** A non-adjacent tap fills the gap exactly once; the following tap begins a new excerpt. */
internal data class LyricShareSelectionState(
    val range: IntRange? = null,
    val resetOnNextTap: Boolean = false,
)

private fun lyricShareCandidate(state: LyricShareSelectionState, index: Int): IntRange? {
    val current = state.range
    return when {
        current == null || state.resetOnNextTap -> index..index
        current.first == index && current.last == index -> null
        index == current.first -> (index + 1)..current.last
        index == current.last -> current.first..(index - 1)
        index in current -> current.first..index
        else -> minOf(index, current.first)..maxOf(index, current.last)
    }
}

internal fun lyricShareExceedsLimit(
    lines: List<LyricShareLine>, state: LyricShareSelectionState, index: Int,
): Boolean = index in lines.indices &&
    lyricShareCount(lines, lyricShareCandidate(state, index)) > LyricShareCharacterLimit

internal fun lyricShareCanReplace(lines: List<LyricShareLine>, index: Int): Boolean =
    index in lines.indices && lyricShareCount(lines, index..index) <= LyricShareCharacterLimit

internal fun lyricShareSelection(
    lines: List<LyricShareLine>, state: LyricShareSelectionState, index: Int,
): LyricShareSelectionState {
    if (index !in lines.indices || lyricShareExceedsLimit(lines, state, index)) return state
    val current = state.range
    val skipped = current != null && !state.resetOnNextTap &&
        (index < current.first - 1 || index > current.last + 1)
    return LyricShareSelectionState(lyricShareCandidate(state, index), resetOnNextTap = skipped)
}

internal fun lyricShareBody(request: LyricShareRequest, selection: IntRange): String =
    request.lines.slice(selection).joinToString("\n") { it.text } + "\n\n" + request.song.title + " — " + request.song.artist

private data class LyricShareTarget(val label: String, val packageName: String, val className: String, val icon: Bitmap)
private fun lyricShareIntent(text: String) = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
private fun launchLyricShare(context: Context, text: String, target: LyricShareTarget? = null) {
    try {
        val intent = lyricShareIntent(text)
        if (target == null) context.startActivity(Intent.createChooser(intent, null))
        else context.startActivity(intent.setClassName(target.packageName, target.className))
    } catch (_: ActivityNotFoundException) { }
}

@Composable
internal fun LyricShareSheet(
    request: LyricShareRequest, readerLayerProgress: MutableFloatState? = null,
    onSourceHidden: (Boolean) -> Unit = {}, onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dismiss by rememberUpdatedState(onDismiss)
    val lines = request.lines
    if (lines.isEmpty()) return
    val initial = request.selectedAt?.let { source -> lines.indexOfFirst { it.sourceIndex == source } }?.takeIf { it >= 0 }
    var selectionState by remember(request) { mutableStateOf(initial?.let { lyricShareSelection(lines, LyricShareSelectionState(), it) } ?: LyricShareSelectionState()) }
    val selection = selectionState.range
    var replacementIndex by remember(request) { mutableStateOf<Int?>(null) }
    var replacementVisible by remember(request) { mutableStateOf(false) }
    val count = lyricShareCount(lines, selection)
    val list = rememberLazyListState((initial ?: 0).let { if (request.sourceBounds != null) it else (it - 1).coerceAtLeast(0) })
    val visibility = remember { Animatable(0f) }
    var closing by remember { mutableStateOf(false) }
    var targetBounds by remember(request) { mutableStateOf<RectF?>(null) }
    var targetCoordinates by remember(request) { mutableStateOf<LayoutCoordinates?>(null) }
    var entryLaunched by remember(request) { mutableStateOf(false) }
    var panelCoordinates by remember(request) { mutableStateOf<LayoutCoordinates?>(null) }
    val entrySettled by remember { derivedStateOf { visibility.value >= .9999f } }
    var sourceHidden by remember(request) { mutableStateOf(false) }

    val targetTone = remember { mutableStateOf(LyricShareTone(Color(0xff526783), Color(0xff526783), Color.White)) }
    var moreOpen by remember(request) { mutableStateOf(false) }
    val moreLayerProgress = remember { mutableFloatStateOf(0f) }
    val sourceHiddenCallback by rememberUpdatedState(onSourceHidden)
    var pull by remember { mutableFloatStateOf(0f) }
    var height by remember { mutableFloatStateOf(1f) }
    var spring by remember { mutableStateOf<Job?>(null) }
    val ink = GlasmioTheme.colors.content
    val muted = GlasmioTheme.colors.secondaryContent
    val dark = GlasmioTheme.colors.isDark
    val ground = starsPageBackground()
    LaunchedEffect(readerLayerProgress) {
        if (readerLayerProgress != null) snapshotFlow { modalBackdropProgress(visibility.value, pull / height) }
            .collect { readerLayerProgress.floatValue = it }
    }
    val backdrop = rememberLayerBackdrop()
    val replacementBackdrop = rememberLayerBackdrop()
    val artwork by rememberArtwork(context, albumArtworkUri(request.song.albumId), 144)
    val palette by produceState(Color(0xff526783), artwork) {
        val bmp = artwork ?: return@produceState
        value = withContext(Dispatchers.Default) {
            val source = sampleAlbumPalette(bmp).firstOrNull() ?: 0xff526783.toInt()
            val hsl = FloatArray(3)
            androidx.core.graphics.ColorUtils.colorToHSL(source, hsl)
            hsl[1] = hsl[1].coerceIn(.08f, .55f)
            hsl[2] = .28f
            Color(androidx.core.graphics.ColorUtils.HSLToColor(hsl))
        }
    }
    val showShareTargets = request.selectedAt != null
    val targets by produceState(emptyList<LyricShareTarget>(), showShareTargets) {
        if (!showShareTargets) return@produceState
        value = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            pm.queryIntentActivities(lyricShareIntent(""), android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
                .filter { it.activityInfo.packageName != context.packageName }
                .distinctBy { it.activityInfo.packageName to it.activityInfo.name }.mapNotNull {
                    runCatching { LyricShareTarget(it.loadLabel(pm).toString(), it.activityInfo.packageName,
                        it.activityInfo.name, it.loadIcon(pm).toBitmap(100, 100)) }.getOrNull()
                }
        }
    }
    val primaryTargets = remember(targets) { targets.distinctBy { it.packageName }.take(3) }
    val moreTargets = remember(targets, primaryTargets) { targets.filterNot { target -> primaryTargets.any { it.packageName == target.packageName && it.className == target.className } } }
    fun close(velocity: Float = 0f) {
        if (closing) return
        closing = true
        // Exit is a plain sheet dismissal. Reveal the stationary original before moving the panel.
        sourceHiddenCallback(false)
        sourceHidden = false
        spring?.cancel()
        scope.launch {
            visibility.snapTo(lyricShareVisibleProgress(visibility.value, pull, height))
            pull = 0f
            visibility.animateTo(0f, PlayerSheetCloseSpring, initialVelocity = -velocity.coerceAtLeast(0f) / height)
            // The owning view restores its hold and ink atomically on dismissal.
            dismiss()
        }
    }
    fun share(target: LyricShareTarget? = null) {
        selection?.let { launchLyricShare(context, lyricShareBody(request, it), target) }
    }
    Dialog(onDismissRequest = { close() }, properties = DialogProperties(
        usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        StarsForegroundGlassWindow(window)
        DisposableEffect(window, dark) {
            window?.apply {
                setWindowAnimations(0)
                setDimAmount(0f)
                WindowCompat.getInsetsController(this, decorView).apply {
                    isAppearanceLightStatusBars = !dark && !request.fromPlayback
                    isAppearanceLightNavigationBars = !dark
                }
            }
            onDispose { }
        }
        val rearInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 8.dp
        val inset = rearInset + if (readerLayerProgress != null) 10.dp else 0.dp
        val fast = with(LocalDensity.current) { 1000.dp.toPx() }
        val release by rememberUpdatedState<(Float?) -> Unit> { velocity ->
            when (playbackSheetPullRelease(pull, height, velocity, fast)) {
                SheetPullRelease.Return -> {
                    spring?.cancel()
                    spring = scope.launch { Animatable(pull).animateTo(0f, PlayerSheetReturnSpring) { pull = value.coerceAtLeast(0f) } }
                }
                SheetPullRelease.Close, SheetPullRelease.Fling -> close(velocity ?: 0f)
            }
        }
        val drag = remember { PlayerSheetDrag(
            onStart = { spring?.cancel() },
            onDelta = { pull = (pull + it).coerceAtLeast(0f) },
            onFinish = { release(it) },
        ) }
        val rootOrigin = remember { IntArray(2) }
        val dialogView = LocalView.current
        val density = LocalDensity.current
        LaunchedEffect(Unit) {
            if (request.sourceBounds != null && initial != null) {
                // Wait for the final LazyColumn placement, including its end-of-list
                // correction. Capture both coordinates from the same completed layout.
                val ready = withTimeoutOrNull(180) {
                    snapshotFlow { targetCoordinates != null && panelCoordinates != null }.first { it }
                } != null
                if (ready) {
                    withFrameNanos { }
                    withFrameNanos { }
                    val row = targetCoordinates
                    if (row != null && row.isAttached) {
                        // The panel is at its final geometry, drawn with alpha zero.
                        // Its measured root coordinates are the actual landing position;
                        // no inferred inset or translated parent coordinates are needed.
                        val pos = row.positionInRoot()
                        targetBounds = RectF(pos.x, pos.y, pos.x + row.size.width, pos.y + row.size.height)
                        withFrameNanos { }
                        withFrameNanos { }
                        if (!closing) {
                            sourceHiddenCallback(true)
                            sourceHidden = true
                        }
                    }
                }
            }
            if (!closing) {
                entryLaunched = true
                visibility.animateTo(1f, tween(340, easing = FastOutSlowInEasing))
                if (!closing) {
                    sourceHiddenCallback(false)
                    sourceHidden = false
                }
            }
        }
        Box(Modifier.fillMaxSize().onGloballyPositioned { dialogView.getLocationOnScreen(rootOrigin) }
            .then(if (replacementIndex != null) Modifier.layerBackdrop(replacementBackdrop, reuseContent = true)
                .trackBackdropPosition(replacementBackdrop) else Modifier)) {
            if (readerLayerProgress != null) {
                Box(Modifier.matchParentSize().padding(top = rearInset).drawBehind {
                    drawRect(Color.Black, alpha = .14f * modalBackdropProgress(visibility.value, pull / height))
                })
            } else Box(Modifier.matchParentSize().starsModalBackdrop { modalBackdropProgress(visibility.value, pull / height) })
            Box(Modifier.fillMaxSize().padding(top = inset).onSizeChanged { height = it.height.toFloat().coerceAtLeast(1f) }
                .graphicsLayer {
                    alpha = if (entryLaunched || closing) 1f else 0f
                    translationY = if (entryLaunched || closing) size.height * (1f - visibility.value) + pull else 0f
                    val depth = (moreLayerProgress.floatValue * 1.6f).coerceIn(0f, 1f)
                    transformOrigin = TransformOrigin(.5f, 0f)
                    scaleX = 1f - .055f * depth
                    scaleY = scaleX
                }
                .onGloballyPositioned { panelCoordinates = it }
                .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)).background(ground)) {
                Box(Modifier.matchParentSize().layerBackdrop(backdrop, reuseContent = true)
                    .trackBackdropPosition(backdrop).background(ground))
                Column(Modifier.fillMaxSize().navigationBarsPadding()) {
                    CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
                        Row(Modifier.fillMaxWidth().topEdgeDismissDrag(drag) { !closing && visibility.value > .99f }
                            .padding(horizontal = 22.dp, vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            SongThumbnail(request.song.albumId, Modifier.size(54.dp), corner = 12.dp)
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(R.string.lyric_share_selected, selection?.count() ?: 0),
                                    color = ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                Text(stringResource(R.string.lyric_share_count, count, LyricShareCharacterLimit),
                                    color = muted, fontSize = 12.sp)
                            }
                            StarsBackButton(onClick = { close() }, size = 38.dp, description = stringResource(android.R.string.cancel),
                                ink = ink, showsClose = true)
                        }
                    }
                    val compact = isPhoneLandscapeLayout()
                    LazyColumn(state = list, modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp, max = if (compact) 106.dp else 230.dp)
                        .weight(1f, fill = false), contentPadding = PaddingValues(horizontal = 26.dp, vertical = 3.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp), userScrollEnabled = entrySettled && !closing) {
                        itemsIndexed(lines, key = { i, _ -> i }) { i, row ->
                            val selected = selection?.contains(i) == true
                            val blocked = lyricShareExceedsLimit(lines, selectionState, i)
                            val normalCard = if (dark) Color(0xff242426) else Color.White
                            val baseCard = if (blocked) (if (dark) Color(0xff1c1c1e) else Color(0xfff0f0f2)) else normalCard
                            val left by animateColorAsState(if (selected) lerp(palette, Color.White, .13f) else baseCard, tween(200), label = "share-row-left")
                            val right by animateColorAsState(if (selected) palette else baseCard, tween(200), label = "share-row-right")
                            val fg by animateColorAsState(if (selected) Color.White else if (blocked) muted else ink.copy(alpha = .94f), tween(160), label = "share-row-text")
                            val top = if (selected && selection?.contains(i - 1) == true) 5.dp else 12.dp
                            val bottom = if (selected && selection?.contains(i + 1) == true) 5.dp else 12.dp
                            val shape = RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
                            val shared = i == initial && request.sourceBounds != null
                            if (shared) SideEffect { targetTone.value = LyricShareTone(left, right, fg) }
                            val targetModifier = if (shared) Modifier.onGloballyPositioned { coords ->
                                if (!closing && targetBounds == null) targetCoordinates = coords
                            }.graphicsLayer {
                                // Only the opening overlay owns the target while its source travels.
                                alpha = if (lyricShareEntryFlightActive(sourceHidden, closing, visibility.value)) 0f else 1f
                            } else Modifier
                            Box(Modifier.fillMaxWidth().heightIn(min = 43.dp).then(targetModifier)
                                .shadow(if (selected) 5.dp else if (blocked) 0.dp else 1.dp, shape)
                                .clip(shape).background(Brush.horizontalGradient(listOf(left, right))).semantics { this.selected = selected }
                                .clickable(enabled = entrySettled && !closing && !replacementVisible) {
                                    if (lyricShareExceedsLimit(lines, selectionState, i)) {
                                        replacementIndex = i
                                        replacementVisible = true
                                    } else selectionState = lyricShareSelection(lines, selectionState, i)
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp), contentAlignment = Alignment.CenterStart) {
                                Text(row.text, color = fg, fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.SansSerif)
                            }
                        }
                    }
                    if (showShareTargets) {
                    Box(Modifier.fillMaxWidth().height(.5.dp).background(muted.copy(alpha = .25f)))
                    Row(Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        repeat(3) { slot ->
                            val target = primaryTargets.getOrNull(slot)
                            if (target == null) {
                                Spacer(Modifier.weight(1f))
                            } else {
                            val reveal = remember(target.packageName) { Animatable(0f) }
                            LaunchedEffect(target.packageName) { reveal.animateTo(1f, tween(160)) }
                            Column(Modifier.weight(1f).graphicsLayer { alpha = reveal.value }
                                .clickable(enabled = selection != null && !closing) { share(target) },
                                horizontalAlignment = Alignment.CenterHorizontally) {
                                Image(target.icon.asImageBitmap(), contentDescription = target.label, Modifier.size(46.dp).clip(RoundedCornerShape(10.dp))
                                    .graphicsLayer { alpha = if (selection != null) 1f else .5f })
                                Text(target.label, color = ink, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            }
                        }
                        Column(Modifier.weight(1f).clickable(enabled = selection != null && moreTargets.isNotEmpty() && !closing) { moreOpen = true },
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(46.dp).shadow(1.dp, RoundedCornerShape(10.dp))
                                .background(if (dark) Color(0xff242426) else Color.White, RoundedCornerShape(10.dp)),
                                contentAlignment = Alignment.Center) {
                                SfIcon("ellipsis", null, size = 24.dp, tint = Color(0xff66666b).copy(alpha = if (moreTargets.isEmpty()) .5f else 1f))
                            }
                            Text(stringResource(R.string.lyric_share_more), color = ink, fontSize = 10.sp)
                        }
                    }
                    }
                    Box(Modifier.fillMaxWidth().height(.5.dp).background(muted.copy(alpha = .25f)))
                    Row(Modifier.fillMaxWidth().padding(horizontal = 26.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                        Column(Modifier.clickable(enabled = selection != null && !closing) { share() }, horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(48.dp).background(ink.copy(alpha = .07f), CircleShape), contentAlignment = Alignment.Center) {
                                SfIcon("square.and.arrow.up", null, size = 24.dp, tint = muted)
                            }
                            Text(stringResource(R.string.lyric_share_song), color = ink, fontSize = 10.sp)
                        }

                    }
                }
            }
            val source = request.sourceVisual
            val target = targetBounds
            // Both text layouts are fixed at their actual endpoint geometry.
            // Only draw-phase position, scale and opacity move; no intermediate
            // line rewrapping, remeasurement or duplicate native row.
            if (source != null && target != null && initial != null) {
                val textMeasurer = rememberTextMeasurer()
                val textStyle = LocalTextStyle.current.copy(
                    fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.SansSerif,
                )
                val textPadding = with(density) { 12.dp.toPx() }
                val textLayout = remember(lines[initial].text, target.width(), textStyle, textPadding) {
                    textMeasurer.measureMixedText(lines[initial].text, style = textStyle,
                        constraints = Constraints(maxWidth = (target.width() - 2f * textPadding).roundToInt().coerceAtLeast(1)))
                }
                val heldImage = remember(source) { source.held?.asImageBitmap() }

                val sourceStyle = textStyle.copy(fontSize = request.sourceTextSize.sp, lineHeight = (request.sourceTextSize * 1.15f).sp)
                val fallback = remember(source, lines[initial].text, sourceStyle) {
                    textMeasurer.measureMixedText(lines[initial].text, style = sourceStyle,
                        constraints = Constraints(maxWidth = (source.bounds.width() - 2f * textPadding).roundToInt().coerceAtLeast(1)))
                }
                Canvas(Modifier.matchParentSize()) {
                    val progress = visibility.value
                    if (!lyricShareEntryFlightActive(sourceHidden, closing, progress)) return@Canvas
                    val originX = source.bounds.left - rootOrigin[0]
                    val originY = source.bounds.top - rootOrigin[1]
                    val end = target
                    val q = progress.coerceIn(0f, 1f)
                    fun mix(a: Float, b: Float) = a + (b - a) * q
                    val box = Size(mix(source.bounds.width(), end.width()).coerceAtLeast(1f),
                        mix(source.bounds.height(), end.height()).coerceAtLeast(1f))
                    val x = mix(originX, end.left)
                    val y = mix(originY, end.top)
                    fun smoothstep(t: Float): Float = t.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
                    val destinationAlpha = smoothstep((q - .14f) / .72f)
                    val sourceAlpha = 1f - destinationAlpha
                    val sourceImage = heldImage
                    if (sourceAlpha > 0f) {
                        if (sourceImage != null) {
                            val uniform = min(box.width / sourceImage.width, box.height / sourceImage.height)
                            // Keep the leading edge stable as the text scales. Centering a
                            // shrinking full-width snapshot moves its visible ink sideways.
                            val localY = y + (box.height - sourceImage.height * uniform) / 2f
                            translate(x, localY) {
                                scale(uniform, uniform, pivot = Offset.Zero) {
                                    drawImage(sourceImage, alpha = sourceAlpha)
                                }
                            }
                        } else {
                            val uniform = min(box.width / source.bounds.width(), box.height / source.bounds.height())
                            val localX = x
                            val localY = y + (box.height - source.bounds.height() * uniform) / 2f
                            translate(localX, localY) {
                                scale(uniform, uniform, pivot = Offset.Zero) {
                                    drawRoundRect(Color.White.copy(alpha = .15f * sourceAlpha),
                                        size = Size(source.bounds.width(), source.bounds.height()), cornerRadius = CornerRadius(12.dp.toPx()))
                                    drawText(fallback, color = Color.White.copy(alpha = sourceAlpha),
                                        topLeft = Offset(textPadding, (source.bounds.height() - fallback.size.height) / 2f))
                                }
                            }
                        }
                    }
                    if (destinationAlpha > 0f) {
                        val uniform = min(box.width / target.width(), box.height / target.height())
                        val localX = x
                        val localY = y + (box.height - target.height() * uniform) / 2f
                        val tone = targetTone.value
                        translate(localX, localY) {
                            scale(uniform, uniform, pivot = Offset.Zero) {
                                val cardSize = Size(target.width(), target.height())
                                val corner = CornerRadius(12.dp.toPx())
                                drawRoundRect(Color.Black.copy(alpha = .13f * destinationAlpha),
                                    topLeft = Offset(0f, 2.dp.toPx()), size = cardSize, cornerRadius = corner)
                                drawRoundRect(Brush.horizontalGradient(listOf(tone.left, tone.right), endX = cardSize.width),
                                    size = cardSize, cornerRadius = corner, alpha = destinationAlpha)
                                drawText(textLayout, color = tone.text.copy(alpha = tone.text.alpha * destinationAlpha),
                                    topLeft = Offset(textPadding, (cardSize.height - textLayout.size.height) / 2f))
                            }
                        }
                    }
                }
            }
        }
        val replaceable = replacementIndex?.let { lyricShareCanReplace(lines, it) } == true
        val prompt = stringResource(if (replaceable) R.string.lyric_share_replace_title else R.string.lyric_share_too_long)
        val cancelReplace = { replacementVisible = false }
        GlasmioAlertDialog(
            visible = replacementVisible,
            title = prompt,
            backdrop = replacementBackdrop,
            modifier = Modifier.widthIn(max = 284.dp),
            titlePadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 18.dp),
            onDismissRequest = cancelReplace,
            onHidden = { replacementIndex = null },
            titleContent = {
                val alertWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
                SideEffect {
                    alertWindow?.let {
                        WindowCompat.getInsetsController(it, it.decorView).isAppearanceLightStatusBars =
                            !dark && !request.fromPlayback
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(prompt, color = ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    if (replaceable) Text(stringResource(R.string.lyric_share_replace_message),
                        color = muted, fontSize = 15.sp, lineHeight = 20.sp)
                }
            },
            buttons = if (replaceable) listOf(
                GlasmioAlertButtonSpec(stringResource(android.R.string.cancel), cancelReplace, GlasmioAlertButtonRole.Cancel),
                GlasmioAlertButtonSpec(stringResource(R.string.lyric_share_replace), {
                    replacementIndex?.let { selectionState = lyricShareSelection(lines, LyricShareSelectionState(), it) }
                    replacementVisible = false
                }, GlasmioAlertButtonRole.Destructive),
            ) else listOf(GlasmioAlertButtonSpec(stringResource(android.R.string.ok), cancelReplace, GlasmioAlertButtonRole.Cancel)),
            properties = DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false),
        )
    }
    if (moreOpen) {
        LyricShareMoreSheet(
            targets = moreTargets,
            fromPlayback = request.fromPlayback,
            parentHasReader = readerLayerProgress != null,
            parentProgress = moreLayerProgress,
            onTarget = { target -> share(target) },
            onDismiss = {
                moreLayerProgress.floatValue = 0f
                moreOpen = false
            },
        )
    }
}


/** The overflow destinations are a separate modal above the resident selection sheet. */
@Composable
private fun LyricShareMoreSheet(
    targets: List<LyricShareTarget>,
    fromPlayback: Boolean,
    parentHasReader: Boolean,
    parentProgress: MutableFloatState,
    onTarget: (LyricShareTarget) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val visibility = remember { Animatable(0f) }
    var closing by remember { mutableStateOf(false) }
    var pull by remember { mutableFloatStateOf(0f) }
    var height by remember { mutableFloatStateOf(1f) }
    var spring by remember { mutableStateOf<Job?>(null) }
    val dismiss by rememberUpdatedState(onDismiss)
    val ink = GlasmioTheme.colors.content
    val dark = GlasmioTheme.colors.isDark
    val ground = starsPageBackground()
    val backdrop = rememberLayerBackdrop()
    val list = rememberLazyListState()
    LaunchedEffect(parentProgress) {
        snapshotFlow { modalBackdropProgress(visibility.value, pull / height) }
            .collect { parentProgress.floatValue = it }
    }
    fun close(velocity: Float = 0f) {
        if (closing) return
        closing = true
        spring?.cancel()
        scope.launch {
            visibility.snapTo(lyricShareVisibleProgress(visibility.value, pull, height))
            pull = 0f
            visibility.animateTo(0f, PlayerSheetCloseSpring, initialVelocity = -velocity.coerceAtLeast(0f) / height)
            dismiss()
        }
    }
    Dialog(onDismissRequest = { close() }, properties = DialogProperties(
        usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        StarsForegroundGlassWindow(window)
        DisposableEffect(window, dark) {
            window?.apply {
                setWindowAnimations(0)
                setDimAmount(0f)
                WindowCompat.getInsetsController(this, decorView).apply {
                    isAppearanceLightStatusBars = !dark && !fromPlayback
                    isAppearanceLightNavigationBars = !dark
                }
            }
            onDispose { }
        }
        LaunchedEffect(Unit) { visibility.animateTo(1f, tween(310, easing = FastOutSlowInEasing))
 }
        val rearInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 8.dp +
            if (parentHasReader) 10.dp else 0.dp
        val inset = rearInset + 10.dp
        val fast = with(LocalDensity.current) { 1000.dp.toPx() }
        val release by rememberUpdatedState<(Float?) -> Unit> { velocity ->
            when (playbackSheetPullRelease(pull, height, velocity, fast)) {
                SheetPullRelease.Return -> {
                    spring?.cancel()
                    spring = scope.launch { Animatable(pull).animateTo(0f, PlayerSheetReturnSpring) { pull = value.coerceAtLeast(0f) } }
                }
                SheetPullRelease.Close, SheetPullRelease.Fling -> close(velocity ?: 0f)
            }
        }
        val drag = remember { PlayerSheetDrag(onStart = { spring?.cancel() },
            onDelta = { pull = (pull + it).coerceAtLeast(0f) }, onFinish = { release(it) }) }
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.matchParentSize().padding(top = rearInset).drawBehind {
                drawRect(Color.Black, alpha = .14f * modalBackdropProgress(visibility.value, pull / height))
            })
            Box(Modifier.fillMaxSize().padding(top = inset).onSizeChanged { height = it.height.toFloat().coerceAtLeast(1f) }
                .graphicsLayer { translationY = size.height * (1f - visibility.value) + pull }
                .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)).background(ground)) {
                Box(Modifier.matchParentSize().layerBackdrop(backdrop, reuseContent = true)
                    .trackBackdropPosition(backdrop).background(ground))
                Column(Modifier.fillMaxSize().navigationBarsPadding()) {
                    CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
                        Box(Modifier.fillMaxWidth().topEdgeDismissDrag(drag) { !closing && visibility.value > .99f }
                            .padding(horizontal = 22.dp, vertical = 16.dp).height(44.dp)) {
                            Text(stringResource(R.string.lyric_share_more), color = ink,
                                fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.Center))
                            StarsBackButton(onClick = { close() }, size = 38.dp,
                                modifier = Modifier.align(Alignment.CenterEnd), description = stringResource(android.R.string.cancel),
                                ink = ink, showsClose = true)
                        }
                    }
                    val columns = if (isPhoneLandscapeLayout()) 6 else 4
                    LazyColumn(state = list, modifier = Modifier.fillMaxWidth().weight(1f),
                        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(22.dp), userScrollEnabled = !closing) {
                        itemsIndexed(targets.chunked(columns)) { _, group ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                repeat(columns) { i ->
                                    val target = group.getOrNull(i)
                                    if (target == null) Spacer(Modifier.weight(1f))
                                    else Column(Modifier.weight(1f).clickable(enabled = !closing) { onTarget(target) },
                                        horizontalAlignment = Alignment.CenterHorizontally) {
                                        Image(target.icon.asImageBitmap(), contentDescription = target.label,
                                            modifier = Modifier.size(49.dp).clip(RoundedCornerShape(12.dp)))
                                        Spacer(Modifier.height(5.dp))
                                        Text(target.label, color = ink, fontSize = 12.sp, maxLines = 2,
                                            overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
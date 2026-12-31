package mx.starsplayer.music

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import io.github.neoruaa.glasmio.ui.GlasmioMixedText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.text.font.FontFamily
import io.github.zennmn.lyrickt.alignLyricVoices
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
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
import io.github.neoruaa.glasmio.glass.GlassSurface
import mx.starsplayer.music.ui.theme.StarsGlass
import io.github.neoruaa.glasmio.glass.render.backdrops.layerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop
import io.github.neoruaa.glasmio.glass.trackBackdropPosition
import io.github.zennmn.lyrickt.LyricLine
import io.github.zennmn.lyrickt.LyricSong
import io.github.zennmn.lyrickt.LyricVoice
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import mx.starsplayer.music.ui.theme.StarsForegroundGlassWindow

internal data class SongLyricsReadingLine(
    val original: String,
    val translation: String = "",
    val rightAligned: Boolean = false,
    val background: Boolean = false,
    val narrow: Boolean = false,
)

internal data class SongLyricsReading(
    val paragraphs: List<String>,
    val creators: List<String>,
    val paragraphLines: List<List<SongLyricsReadingLine>> = emptyList(),
) {
    val hasTranslation: Boolean get() = paragraphLines.any { stanza -> stanza.any { it.translation.isNotBlank() } }

    fun shareText(translated: Boolean): String = if (translated && hasTranslation) {
        paragraphLines.joinToString("\n\n") { stanza ->
            stanza.joinToString("\n") { row ->
                if (row.translation.isNotBlank()) row.original + "\n" + row.translation else row.original
            }
        }
    } else paragraphs.joinToString("\n\n")
}

internal fun lyricReadingVoiceText(voice: LyricVoice): String = voice.text.ifBlank {
    buildString {
        for (token in voice.tokens) {
            append(token.text)
            if (token.spaceAfter) append(' ')
        }
    }
}.trim()

private data class ReadingLyricRow(val index: Int, val line: LyricLine, val text: List<SongLyricsReadingLine>)

private data class SungTime(val begin: Long, val end: Long)
private fun sungTime(begin: Long?, end: Long?): SungTime? =
    if (begin != null && end != null && begin >= 0L && end > begin) SungTime(begin, end) else null

/**
 * The line/paragraph can extend across a rest. Favor the actual sung word
 * boundaries; account for backing vocals extending after the primary voice.
 * A line-timed source without word timings falls back to its own authored interval.
 */
private fun actualSungTime(line: LyricLine): SungTime? {
    val fallback = sungTime(line.paragraphBegin, line.paragraphEnd) ?: sungTime(line.begin, line.end)
    val voices = listOf(line.main, line.background).filter { lyricReadingVoiceText(it).isNotBlank() }
    val ranges = voices.mapNotNull { voice ->
        val words = voice.tokens.mapNotNull { token ->
            if (token.text.isNotBlank()) sungTime(token.begin, token.end) else null
        }
        // Only prefer the individual word timeline if all audible tokens are
        // timed; missing word times cannot prove a silence.
        val allWordsTimed = words.isNotEmpty() &&
            words.size == voice.tokens.count { it.text.isNotBlank() }
        if (allWordsTimed) SungTime(words.minOf { it.begin }, words.maxOf { it.end })
        else sungTime(voice.begin, voice.end) ?: fallback
    }
    if (ranges.isEmpty() || ranges.size != voices.size) return null
    return SungTime(ranges.minOf { it.begin }, ranges.maxOf { it.end })
}

/** Infer only obvious rests in unsectioned timed lyrics. No line-count rule,
 * no inferred grouping in an untimed document, and no arbitrary subdivisions
 * in a document that already identifies its own internal sections.
 */
private fun inferredReadingSectionStarts(document: LyricSong, rows: List<ReadingLyricRow>): Set<Int> {
    if (document.timing.equals("None", ignoreCase = true) || rows.size < 2) return emptySet()
    val timedRows = rows.map { it to actualSungTime(it.line) }
    val pauses = timedRows.zipWithNext().mapNotNull { (a, b) ->
        val previous = a.second ?: return@mapNotNull null
        val next = b.second ?: return@mapNotNull null
        b.first.index to (next.begin - previous.end).coerceAtLeast(0L)
    }
    if (pauses.isEmpty()) return emptySet()
    val gaps = pauses.map { it.second }.sorted()
    val typical = gaps[(gaps.size - 1) / 2].coerceAtMost(60_000L)
    // A short sample has no reliable rhythm estimate, so demand a longer rest.
    val threshold = if (gaps.size == 1) 3_000L else maxOf(1_700L, typical * 2L + 650L)
    return pauses.filter { it.second >= threshold }.mapTo(mutableSetOf()) { it.first }
}

/**
 * When a timed lyric has no authored stanzas, look for a recurring multi-line
 * vocal rhythm, not an arbitrary number of lines. Compare the sequence of line
 * onsets over a whole musical phrase; reject uniform cadence, very short motifs
 * and substantial tempo changes. Start at actual rest boundaries (or the start
 * of the vocals), and only advance through confirmed recurring phrases.
 */
private fun cadenceReadingSectionStarts(
    rows: List<ReadingLyricRow>,
    pauseStarts: Set<Int>,
): Set<Int> {
    if (rows.size < 7) return emptySet()
    val onsets = rows.map { actualSungTime(it.line)?.begin ?: it.line.begin }
    val anchors = (listOf(0) + rows.indices.filter { rows[it].index in pauseStarts }).distinct().sorted()
    val templates = mutableListOf<List<Long>>()
    val starts = mutableSetOf<Int>()
    fun pattern(start: Int, count: Int): List<Long>? {
        if (start + count >= onsets.size) return null
        val intervals = (start until start + count).map { onsets[it + 1] - onsets[it] }
        val total = intervals.sum()
        if (intervals.any { it <= 0L } || total !in 9_000L..24_000L) return null
        // A constant rate tells us nothing about the underlying phrase length.
        if (intervals.max() < intervals.min() * 1.55 || intervals.max() - intervals.min() < 550L) return null
        return intervals
    }
    fun matches(a: List<Long>, b: List<Long>): Boolean {
        if (a.size != b.size) return false
        val totalA = a.sum().toDouble()
        val totalB = b.sum().toDouble()
        if (kotlin.math.abs(totalA - totalB) / maxOf(totalA, totalB) > .12) return false
        val errors = a.indices.map { i ->
            kotlin.math.abs(a[i] / totalA - b[i] / totalB) / maxOf(a[i] / totalA, b[i] / totalB)
        }
        return errors.average() <= .14 && errors.all { it <= .28 }
    }
    for ((anchorIndex, anchor) in anchors.withIndex()) {
        val limit = anchors.getOrNull(anchorIndex + 1) ?: rows.lastIndex
        var cursor = anchor
        while (cursor < limit) {
            var matched = templates.firstOrNull { template ->
                cursor + template.size <= limit &&
                    pattern(cursor, template.size)?.let { matches(template, it) } == true
            }
            if (matched == null) {
                matched = (3..12).firstNotNullOfOrNull { count ->
                    if (cursor + count * 2 > limit) null
                    else pattern(cursor, count)?.let { first ->
                        pattern(cursor + count, count)?.takeIf { matches(first, it) }?.let { first }
                    }
                }
                if (matched != null) templates += matched
            }
            if (matched == null) break
            cursor += matched.size
            if (cursor < rows.size) starts += rows[cursor].index
        }
    }
    return starts
}

/** LRC only records line starts, so its derived line ends cannot establish a
 * pause. Recognize substantial repeated refrains instead of forcing every N
 * lines into a paragraph; only use this fallback with no authored sections. */
private fun repeatedReadingSectionStarts(rows: List<ReadingLyricRow>): Set<Int> {
    if (rows.size < 6) return emptySet()
    val texts = rows.map { row ->
        row.text.joinToString(" ") { it.original }
            .lowercase(java.util.Locale.ROOT).replace(Regex("[\\p{P}\\p{Z}\\s]+"), "")
    }
    val candidates = mutableListOf<Triple<Int, Int, Int>>()
    for (first in texts.indices) {
        if (texts[first].isEmpty()) continue
        for (second in first + 3 until texts.size) {
            if (texts[first] != texts[second]) continue
            if (first > 0 && texts[first - 1] == texts[second - 1]) continue
            var length = 0
            while (first + length < second && second + length < texts.size &&
                texts[first + length] == texts[second + length] && texts[first + length].isNotEmpty()) length++
            if (length >= 3 && texts.subList(first, first + length).distinct().size >= 2)
                candidates += Triple(first, second, length)
        }
    }
    val blocks = mutableListOf<IntRange>()
    for ((first, second, length) in candidates.sortedByDescending { it.third }) {
        for (start in listOf(first, second)) {
            val block = start until start + length
            if (blocks.none { it.first <= block.last && block.first <= it.last }) blocks += block
        }
    }
    return blocks.flatMap { listOf(it.first, it.last + 1) }
        .filter { it > 0 && it < rows.size }.map { rows[it].index }.toSet()
}
/** Static reader keeps every original lyric (including repeated refrains),
 * original section boundaries and token spacing, without playback timestamps.
 * The parallel pronunciation and translation annotations are not song lyrics.
 */
internal fun songLyricsReading(document: LyricSong): SongLyricsReading {
    val rows = alignLyricVoices(document).mapIndexedNotNull { i, line ->
        // Keep the translation associated with the exact sung voice. Do not
        // treat pronunciation/transliteration or plain lyric metadata as translation.
        val voices = listOf(line.main, line.background).mapIndexedNotNull voiceLoop@{ voiceIndex, voice ->
            val original = lyricReadingVoiceText(voice)
            if (original.isBlank()) return@voiceLoop null
            val translation = voice.translation.trim().takeUnless { it == original }.orEmpty()
            SongLyricsReadingLine(original, translation, rightAligned = line.duetRightAligned == true,
                background = voiceIndex == 1, narrow = line.narrow)
        }
        if (voices.isEmpty()) null else ReadingLyricRow(i, line, voices)
    }
    val explicitStarts = rows.zipWithNext().mapNotNull { (a, b) ->
        if (b.line.sectionBreakBefore || b.index > a.index + 1) b.index else null
    }.toSet()
    // Multiple TTML divs/LRC stanza breaks/blank rows take precedence. Only an
    // unsectioned timed document is eligible for silence-based inference.
    val sections = explicitStarts.ifEmpty {
        val pauses = inferredReadingSectionStarts(document, rows)
        val cadence = if (document.timing.equals("None", ignoreCase = true)) emptySet()
            else cadenceReadingSectionStarts(rows, pauses)
        val confirmed = pauses + cadence
        // Repetition can begin in the final line of the preceding phrase (e.g.
        // a repeated hook pickup). Prefer the independently established vocal
        // phrase boundary when it is just one sung line away.
        val positions = rows.mapIndexed { position, row -> row.index to position }.toMap()
        val repetitions = repeatedReadingSectionStarts(rows).map { index ->
            confirmed.minByOrNull { kotlin.math.abs(positions.getValue(it) - positions.getValue(index)) }
                ?.takeIf { kotlin.math.abs(positions.getValue(it) - positions.getValue(index)) <= 1 }
                ?: index
        }.toSet()
        confirmed + repetitions
    }
    val paragraphLines = mutableListOf<List<SongLyricsReadingLine>>()
    val stanza = mutableListOf<SongLyricsReadingLine>()
    fun finish() {
        if (stanza.isNotEmpty()) paragraphLines += stanza.toList()
        stanza.clear()
    }
    for (row in rows) {
        if (row.index in sections) finish()
        stanza += row.text
    }
    finish()
    val paragraphs = paragraphLines.map { lines -> lines.joinToString("\n") { it.original } }
    val authored = document.credits.map(String::trim).filter(String::isNotEmpty).distinct()
    return SongLyricsReading(paragraphs, authored, paragraphLines)
}

/**
 * Independent lyrics reader: does not open the player, seek, queue a track,
 * or keep the screen awake. Only the selected track's actual lyric data is loaded.
 */
@Composable
internal fun SongLyricsSheet(song: DeviceSong, onDismiss: () -> Unit, onCloseStart: () -> Unit = {}) {
    val context = LocalContext.current
    val currentDismiss by rememberUpdatedState(onDismiss)
    val currentCloseStart by rememberUpdatedState(onCloseStart)
    val scope = rememberCoroutineScope()
    val visibility = remember { Animatable(0f) }
    var closing by remember { mutableStateOf(false) }
    var pull by remember { mutableFloatStateOf(0f) }
    var sheetHeight by remember { mutableFloatStateOf(1f) }
    var springJob by remember { mutableStateOf<Job?>(null) }
    var reading by remember(song.id) { mutableStateOf<SongLyricsReading?>(null) }
    var loading by remember(song.id) { mutableStateOf(true) }
    var shareRequest by remember(song.id) { mutableStateOf<LyricShareRequest?>(null) }
    val shareLayerProgress = remember { mutableFloatStateOf(0f) }
    fun openShare(lyrics: SongLyricsReading, index: Int?) {
        val rows = lyrics.paragraphLines.flatten().mapIndexed { i, row -> LyricShareLine(i, row.original, background = row.background) }
        if (rows.isNotEmpty()) shareRequest = LyricShareRequest(song, rows, index)
    }
    val readingPreferences = remember(context.applicationContext) {
        SongLyricsReadingPreferences(
            context.applicationContext.getSharedPreferences("stars_player_lyrics_reader", Context.MODE_PRIVATE),
        )
    }
    val showTranslation = readingPreferences.translationOn
    // One reveal phase is shared by every translated row. Read it at measure/draw
    // time so each original line remains composed and moves with its neighbours.
    val translationReveal = key(song.id) {
        animateFloatAsState(
            targetValue = if (showTranslation) 1f else 0f,
            animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing),
            label = "readingTranslationReveal",
        )
    }
    val list = rememberLazyListState()
    val ink = GlasmioTheme.colors.content
    val muted = GlasmioTheme.colors.secondaryContent
    val ground = starsPageBackground()
    val dark = GlasmioTheme.colors.isDark
    val title = stringResource(R.string.song_lyrics_view_title)
    val backdrop = rememberLayerBackdrop()

    LaunchedEffect(song.id) {
        try {
            val document = findPlayerLyricsDocument(context.applicationContext, song)
            if (document != null) {
                // Only credits explicitly declared by the lyric document belong here.
                reading = songLyricsReading(document)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            reading = null
        } finally {
            loading = false
        }
    }

    fun close(velocity: Float = 0f) {
        if (closing) return
        closing = true
        currentCloseStart()
        springJob?.cancel()
        scope.launch {
            visibility.snapTo((visibility.value - pull / sheetHeight).coerceIn(0f, 1f))
            pull = 0f
            visibility.animateTo(0f, PlayerSheetCloseSpring, initialVelocity = -velocity.coerceAtLeast(0f) / sheetHeight)
            currentDismiss()
        }
    }

    Dialog(
        onDismissRequest = { close() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false,
            dismissOnClickOutside = false),
    ) {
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
        val fastVelocity = with(LocalDensity.current) { 1000.dp.toPx() }
        val landscape = isPhoneLandscapeLayout()
        val contentInsets = phoneLandscapePageSides(29.dp)
        val toolbarInsets = phoneLandscapePageSides(18.dp)
        val onRelease by rememberUpdatedState<(Float?) -> Unit> { velocity ->
            when (playbackSheetPullRelease(pull, sheetHeight, velocity, fastVelocity)) {
                SheetPullRelease.Return -> {
                    springJob?.cancel()
                    springJob = scope.launch {
                        Animatable(pull).animateTo(0f, PlayerSheetReturnSpring) { pull = value.coerceAtLeast(0f) }
                    }
                }
                SheetPullRelease.Close, SheetPullRelease.Fling -> close(velocity ?: 0f)
            }
        }
        val drag = remember {
            PlayerSheetDrag(
                onStart = { springJob?.cancel() },
                onDelta = { dy -> pull = (pull + dy).coerceAtLeast(0f) },
                onFinish = { onRelease(it) },
            )
        }
        val canStart by rememberUpdatedState {
            !closing && visibility.value > .995f && !list.canScrollBackward
        }

        Box(Modifier.fillMaxSize()) {
            Box(Modifier.matchParentSize().starsModalBackdrop {
                modalBackdropProgress(visibility.value, pull / sheetHeight)
            })
            Box(Modifier.fillMaxWidth().height(inset)
                .clickable(indication = null, interactionSource = null) { close() })
            Box(Modifier.fillMaxSize().padding(top = inset)
                .onSizeChanged { sheetHeight = it.height.toFloat().coerceAtLeast(1f) }
                .graphicsLayer {
                    translationY = size.height * (1f - visibility.value) + pull
                    val p = (shareLayerProgress.floatValue * 1.6f).coerceIn(0f, 1f)
                    transformOrigin = TransformOrigin(.5f, 0f)
                    scaleX = 1f - .055f * p
                    scaleY = scaleX
                }
                .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
                .background(ground)
                .semantics { paneTitle = title }
                .topEdgeDismissDrag(drag) { canStart() }) {
                Box(Modifier.matchParentSize().layerBackdrop(backdrop, reuseContent = true)
                    .trackBackdropPosition(backdrop).background(ground))
                Column(Modifier.fillMaxSize().navigationBarsPadding()) {
                    CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
                        Box(Modifier.fillMaxWidth().padding(toolbarInsets.contentPadding(0.dp))
                            .padding(top = if (landscape) 10.dp else 17.dp).height(40.dp)) {
                            StarsBackButton(
                                onClick = { close() }, size = 40.dp,
                                modifier = Modifier.align(Alignment.CenterStart),
                                description = stringResource(android.R.string.cancel), ink = ink,
                                showsClose = true,
                            )
                            val shareReady = !closing && !reading?.paragraphs.isNullOrEmpty()
                            val hasTranslation = reading?.hasTranslation == true
                            val shareClick = { reading?.let { openShare(it, null) }; Unit }
                            if (hasTranslation) {
                                // Match the reference: two actions share one glass capsule; the
                                // selected translation action has a small blue circular fill.
                                GlassSurface(
                                    backdrop = backdrop,
                                    modifier = Modifier.align(Alignment.CenterEnd).width(84.dp).height(40.dp),
                                    style = StarsGlass.controlStyle,
                                    shape = CircleShape,
                                ) {
                                    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                                        StarsActionButton(
                                            onClick = readingPreferences::toggleTranslation,
                                            modifier = Modifier.weight(1f).fillMaxHeight()
                                                .semantics { selected = showTranslation },
                                            enabled = !closing,
                                            feedback = false,
                                        ) {
                                            Box(Modifier.size(28.dp)
                                                .background(if (showTranslation) GlasmioTheme.colors.accent else Color.Transparent, CircleShape),
                                                contentAlignment = Alignment.Center) {
                                                Icon(painterResource(R.drawable.icon_ref_lyrics_translation),
                                                    stringResource(if (showTranslation) R.string.song_lyrics_hide_translation else R.string.song_lyrics_show_translation),
                                                    Modifier.size(19.dp),
                                                    tint = if (showTranslation) Color.White else ink)
                                            }
                                        }
                                        StarsActionButton(
                                            onClick = shareClick,
                                            modifier = Modifier.weight(1f).fillMaxHeight(),
                                            enabled = shareReady,
                                            feedback = false,
                                        ) {
                                            Icon(painterResource(R.drawable.icon_ref_share_lyrics),
                                                stringResource(R.string.song_lyrics_share), Modifier.size(18.dp),
                                                tint = Color(0xff8e8e93).copy(alpha = if (shareReady) 1f else .45f))
                                        }
                                    }
                                }
                            } else {
                                StarsGlassIconButton(
                                    onClick = shareClick, size = 40.dp,
                                    modifier = Modifier.align(Alignment.CenterEnd), enabled = shareReady,
                                ) {
                                    Icon(painterResource(R.drawable.icon_ref_share_lyrics),
                                        stringResource(R.string.song_lyrics_share), Modifier.size(18.dp),
                                        tint = Color(0xff8e8e93).copy(alpha = if (shareReady) 1f else .45f))
                                }
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(contentInsets.contentPadding(0.dp))
                        .padding(top = 8.dp, bottom = if (landscape) 8.dp else 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SongThumbnail(song.albumId, Modifier.size(if (landscape) 43.dp else 54.dp), corner = 4.dp)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(song.title, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold,
                                color = ink, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
                            Text(song.artist, fontSize = 15.sp, lineHeight = 19.sp, color = muted,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Box(Modifier.fillMaxWidth().padding(start = contentInsets.start).height(.5.dp)
                        .background(muted.copy(alpha = .28f)))
                    val current = reading
                    if (loading || current?.paragraphs.isNullOrEmpty()) {
                        Box(Modifier.weight(1f).fillMaxWidth().padding(contentInsets.contentPadding(0.dp)),
                            contentAlignment = Alignment.Center) {
                            Text(stringResource(if (loading) R.string.player_lyrics_loading else R.string.player_lyrics_unavailable),
                                color = muted, fontSize = 15.sp, textAlign = TextAlign.Center)
                        }
                    } else {
                        val lyrics = checkNotNull(current)
                        StarsScrollableBody(Modifier.weight(1f).fillMaxWidth()) {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(), state = list,
                                userScrollEnabled = !closing,
                                contentPadding = PaddingValues(start = contentInsets.start, end = contentInsets.end,
                                    top = 19.dp, bottom = 28.dp),
                            ) {
                                itemsIndexed(lyrics.paragraphs) { i, stanza ->
                                    val rows = lyrics.paragraphLines.getOrNull(i).orEmpty()
                                    val firstLine = lyrics.paragraphLines.take(i).sumOf { it.size }
                                    val paragraphModifier = Modifier.fillMaxWidth()
                                        .padding(top = if (i == 0) 0.dp else with(LocalDensity.current) { 24.sp.toDp() })
                                    if (rows.none { it.translation.isNotBlank() || it.rightAligned || it.background || it.narrow }) {
                                        // Preserve the ordinary lyric size and exact original line
                                        // spacing; only stanza boundaries receive extra white space.
                                        var layoutResult by remember(stanza) { mutableStateOf<TextLayoutResult?>(null) }
                                        Text(stanza, modifier = paragraphModifier.pointerInput(stanza, firstLine) {
                                            detectTapGestures(onLongPress = { point ->
                                                val result = layoutResult ?: return@detectTapGestures
                                                val offset = result.getOffsetForPosition(point).coerceIn(0, result.layoutInput.text.length)
                                                val number = result.layoutInput.text.text.take(offset).count { it == '\n' }
                                                openShare(lyrics, firstLine + number.coerceIn(0, rows.lastIndex.coerceAtLeast(0)))
                                            })
                                        }, color = ink, onTextLayout = { layoutResult = it },
                                            fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.SansSerif)
                                    } else {
                                        Column(paragraphModifier) {
                                            val originalStyle = LocalTextStyle.current
                                            val originalHeightStyle = originalStyle.lineHeightStyle ?: LineHeightStyle.Default
                                            for ((rowIndex, row) in rows.withIndex()) {
                                                // Splitting a paragraph into independently measured lines
                                                // must retain its internal 24sp baseline spacing; trim only
                                                // the first and last paragraph edges as the original text did.
                                                val trim = originalHeightStyle.trim
                                                val top = rowIndex == 0 && (trim == LineHeightStyle.Trim.Both || trim == LineHeightStyle.Trim.FirstLineTop)
                                                val bottom = rowIndex == rows.lastIndex && (trim == LineHeightStyle.Trim.Both || trim == LineHeightStyle.Trim.LastLineBottom)
                                                val rowTrim = when {
                                                    top && bottom -> LineHeightStyle.Trim.Both
                                                    top -> LineHeightStyle.Trim.FirstLineTop
                                                    bottom -> LineHeightStyle.Trim.LastLineBottom
                                                    else -> LineHeightStyle.Trim.None
                                                }
                                                val voiceAlignment = if (row.rightAligned) Alignment.End else Alignment.Start
                                                val voiceTextAlignment = if (row.rightAligned) TextAlign.Right else TextAlign.Left
                                                val voiceWidth = if (row.narrow) .82f else 1f
                                                val voiceModifier = Modifier.fillMaxWidth(voiceWidth).align(voiceAlignment)
                                                Text(row.original, modifier = voiceModifier.pointerInput(lyrics, firstLine, rowIndex) {
                                                    detectTapGestures(onLongPress = { openShare(lyrics, firstLine + rowIndex) })
                                                },
                                                    color = ink, fontSize = 17.sp, lineHeight = 24.sp,
                                                    fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.SansSerif,
                                                    textAlign = voiceTextAlignment,
                                                    style = originalStyle.copy(lineHeightStyle =
                                                        LineHeightStyle(originalHeightStyle.alignment, rowTrim)))
                                                if (row.translation.isNotBlank()) {
                                                    Text(row.translation,
                                                        modifier = voiceModifier.pointerInput(lyrics, firstLine, rowIndex) {
                                                            detectTapGestures(onLongPress = { openShare(lyrics, firstLine + rowIndex) })
                                                        }.clipToBounds()
                                                            .layout { measurable, constraints ->
                                                                val placeable = measurable.measure(constraints.copy(minHeight = 0))
                                                                val p = translationReveal.value.coerceIn(0f, 1f)
                                                                val visibleHeight = (placeable.height * p).roundToInt()
                                                                layout(placeable.width, visibleHeight) {
                                                                    placeable.placeRelative(0, 0)
                                                                }
                                                            }
                                                            .graphicsLayer { alpha = translationReveal.value.coerceIn(0f, 1f) }
                                                            .then(if (showTranslation) Modifier else Modifier.clearAndSetSemantics {})
                                                            .padding(bottom = 4.dp),
                                                        color = muted, fontSize = 13.sp, lineHeight = 17.sp, textAlign = voiceTextAlignment, fontFamily = FontFamily.SansSerif,
                                                        fontWeight = FontWeight.SemiBold)
                                                }
                                            }
                                        }
                                    }
                                }
                                if (lyrics.creators.isNotEmpty()) item {
                                    Text(stringResource(R.string.song_lyrics_creators, lyrics.creators.joinToString(", ")),
                                        modifier = Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 18.dp),
                                        color = ink, fontSize = 16.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    shareRequest?.let { request ->
        LyricShareSheet(request, readerLayerProgress = shareLayerProgress) {
            shareLayerProgress.floatValue = 0f
            shareRequest = null
        }
    }

}
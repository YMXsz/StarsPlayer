package io.github.zennmn.lyrickt

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.os.Looper
import android.os.Build
import android.os.SystemClock
import android.os.Trace
import android.util.LongSparseArray
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.annotation.RequiresApi
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt


private val inkPreparationDispatcher = Dispatchers.Default.limitedParallelism(1)

private const val CLICK_CONFIRM_TIMEOUT_MS = 8_000L
private const val CLICK_CONFIRM_EARLY_MS = 80L
private const val AMLL_ROW_TRANSITION_MS = 400f
private const val AMLL_MAX_BLUR = 5f
private const val PRESENTATION_EMPHASIZED = 1 shl 0
private const val PRESENTATION_TAIL = 1 shl 1
private const val PRESENTATION_BACKGROUND = 1 shl 2
private const val PRESENTATION_REDUCED_MOTION = 1 shl 3
private const val PRESENTATION_PLAYING = 1 shl 4
private const val PRESENTATION_DEFER_BACKGROUND_SLIDE = 1 shl 5
private const val PRESENTATION_ACTIVE_RANGE = 1 shl 6
private const val PRESENTATION_SCALE_FOCUS = 1 shl 7
private const val PRESENTATION_CONCURRENT_BACKING = 1 shl 8

/**
 * Native Android lyrics surface. A host supplies a parsed song and its media clock, and owns
 * playback and seeking. Click and long-press callbacks report the original lyric line time.
 */
open class NativeLyricsView @JvmOverloads constructor(
    context: Context,
    private val theme: LyricInkTheme = DefaultLyricInkTheme,
    private val applyViewportFade: Boolean = true,
) : RecyclerView(context) {
    /** A prepared document can be handed to more than one view, each with its own playback cursor. */
    class PreparedSong internal constructor(
        internal val document: LyricSong,
        internal val timeline: LyricTimeline,
        internal val rows: List<Row>,
        internal val credits: String,
        internal val attribution: String,
        internal val breaks: Map<String, LyricWordBreaks>?,
        internal val followAtLineStart: Boolean = false,
    ) {
        val isTimed: Boolean get() = document.timing != "None"
        val lyricLines: List<LyricLine> get() = document.lines
        val hasTranslation: Boolean by lazy {
            document.lines.any { line -> listOf(line.main, line.background).any { voice ->
                val original = voice.text.ifBlank { buildString {
                    for (token in voice.tokens) {
                        append(token.text)
                        if (token.spaceAfter) append(' ')
                    }
                }.trim() }
                voice.translation.isNotBlank() && !voice.translation.equals(original, ignoreCase = true)
            } }
        }
        val hasPronunciation: Boolean by lazy {
            document.lines.any { line -> listOf(line.main, line.background).any { voice ->
                voice.pronunciation.isNotBlank() || document.timing == "Word" &&
                    voice.tokens.any { it.isTimed && it.text.isNotBlank() } &&
                    voice.tokens.any { it.pronunciation.isNotBlank() }
            } }
        }

        fun hasSameContentAs(other: PreparedSong): Boolean =
            this === other || (followAtLineStart == other.followAtLineStart && document == other.document)
    }

    internal data class Row(val line: Int? = null, val gap: LyricTimeline.Interlude? = null) {
        val id: Long get() = line?.toLong() ?: gap?.let { -2L - it.nextLineIndex } ?: Long.MAX_VALUE
    }

    companion object {
        // The immutable plans don't rasterize. Live glyphs get the per-view texture cache.
        private val layoutOnlyGlyphInk = LyricGlyphInk.Cache(1)

        /** Aligns voices and compiles the timeline without measuring a view or accessing the UI thread. */
        @JvmOverloads
        fun prepareSong(song: LyricSong, followAtLineStart: Boolean = false): PreparedSong =
            traced("LyricKt.prepare") { prepareDisplayedSong(displayedSong(song), followAtLineStart) }

        private fun LyricSong.withoutDuplicatePronunciation(): LyricSong {
            val wordTimed = timing == "Word"
            val prepared = lines.map { line ->
                val main = line.main.withoutDuplicatePronunciation(wordTimed)
                val background = line.background.withoutDuplicatePronunciation(wordTimed)
                if (main === line.main && background === line.background) line else
                    line.copy(main = main, background = background)
            }
            return copy(lines = prepared)
        }

        private fun LyricVoice.withoutDuplicatePronunciation(wordTimed: Boolean): LyricVoice {
            val hasWordReadings = wordTimed && tokens.any { it.pronunciation.isNotBlank() }
            if (pronunciation.isBlank() && !hasWordReadings) return this
            val original = text.ifEmpty {
                buildString {
                    for (token in tokens) {
                        append(token.text)
                        if (token.spaceAfter) append(' ')
                    }
                }
            }
            val duplicateLine = isDuplicatePronunciation(original, pronunciation, wordTimed)
            val duplicateWords = hasWordReadings &&
                isDuplicatePronunciation(original, tokens.joinToString("") { it.pronunciation }, wordTimed)
            if (!duplicateLine && !duplicateWords) return this
            return copy(
                tokens = if (duplicateWords) tokens.map { it.copy(pronunciation = "", pronunciationGroup = null) } else tokens,
                pronunciation = if (duplicateLine) "" else pronunciation,
            )
        }

        private fun prepareDisplayedSong(song: LyricSong, followAtLineStart: Boolean): PreparedSong {
            val credits = song.credits.filter { it.isNotBlank() }.joinToString(", ")
                .takeIf { it.isNotEmpty() }?.let { "创作者：$it" }.orEmpty()
            val attribution = if (song.timing == "None") "" else when {
                song.translationAutomatic && song.pronunciationAutomatic -> "Automatically created translation and pronunciation"
                song.translationAutomatic -> "Automatically created translation"
                song.pronunciationAutomatic -> "Automatically created pronunciation"
                else -> ""
            }
            val rows = buildList {
                for (index in song.lines.indices) add(Row(line = index))
                if (credits.isNotEmpty() || attribution.isNotEmpty()) add(Row())
            }
            val timed = song.timing != "None"
            val timeline = LyricTimeline(song, usePlaybackOrder = timed, advanceEntries = !followAtLineStart)
            val display = if (timed) song.copy(lines = timeline.lines.map { it.line }) else song
            val breaks = if (Looper.myLooper() == Looper.getMainLooper()) null else LyricWordBreaks.prepare(display)
            return PreparedSong(display, timeline, rows, credits, attribution, breaks, followAtLineStart)
        }

        private fun displayedSong(song: LyricSong): LyricSong {
            val display = song.withoutDuplicatePronunciation()
            if (display.timing == "None") {
                val paragraphs = buildList {
                    var afterBlank = false
                    for (line in display.lines) {
                        if (line.main.isBlankForDisplay() && line.background.isBlankForDisplay()) {
                            afterBlank = isNotEmpty()
                        } else {
                            add(if (afterBlank && !line.sectionBreakBefore) line.copy(sectionBreakBefore = true) else line)
                            afterBlank = false
                        }
                    }
                }
                return display.copy(lines = paragraphs)
            }
            return display.copy(lines = alignLyricVoices(display))
        }

        private fun LyricVoice.isBlankForDisplay(): Boolean =
            text.isLyricBlank() && tokens.all { it.text.isLyricBlank() } &&
                translation.isLyricBlank() && pronunciation.isLyricBlank()

        private inline fun <T> traced(section: String, block: () -> T): T {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || !Trace.isEnabled()) return block()
            Trace.beginSection(section)
            return try {
                block()
            } finally {
                Trace.endSection()
            }
        }
    }

    private data class Anchor(val line: Int, val top: Int)
    private data class RowPosition(val top: Float, val velocity: Float, val scale: Float?)
    private data class GapDismissal(
        val dots: InterludeDotsDismissal,
        val top: Float,
        val bottom: Float,
        val startedAt: Long,
    )
    private data class MotionLayoutSpace(val above: Int, val below: Int)

    private data class Move(
        val parameters: LyricSpring.Parameters,
        val stagger: Boolean,
        val fallbackOffset: Float = 0f,
        val restartFromBelow: Boolean = false,
        val annotationReflow: Boolean = false,
        val seeking: Boolean = false,
        val layoutSpace: MotionLayoutSpace? = null,
        val handoffIntervalMs: Long? = null,
        val outgoingFocusId: Long = NO_ID,
        val incomingFocusId: Long = NO_ID,
    )

    private class InkHolder(view: View) : ViewHolder(view) {
        var spring: LyricSpringTrajectory? = null
        var handoffScale: LyricHandoffScale? = null
        var layoutTop = Int.MIN_VALUE
        var staggerUntil = 0L
        var enteringFromBelow = false
        var boundId = NO_ID
        var presentationBits = -1
        var blur = 0f
        var blurFrom = 0f
        var blurTo = 0f
        var blurAt = 0L
        var blurDurationMs = AMLL_ROW_TRANSITION_MS
        var blurRadius = 0
        var wrapperInitialized = false
        var wrapperAlphaFrom = 1f
        var wrapperAlphaTo = 1f
        var wrapperAlphaAt = 0L
        var wrapperAlphaDurationMs = AMLL_ROW_TRANSITION_MS
    }

    internal data class FrameWorkCounters(
        val frames: Long,
        val rows: Long,
        val presentationCommits: Long,
        val presentationSkips: Long,
        val activeMediaInvalidations: Long,
        val focusLinearScans: Long,
        val focusUpdates: Long,
        val blurEases: Long,
        val blurRadiusChanges: Long,
        val fadeLayers: Long,
        val viewportShaderBuilds: Long,
        val rowBinds: Long,
        val layoutPasses: Long,
        val maxExtraLayoutPixels: Int,
    )

    private class MutableFrameWorkCounters {
        var frames = 0L
        var rows = 0L
        var presentationCommits = 0L
        var presentationSkips = 0L
        var activeMediaInvalidations = 0L
        var focusLinearScans = 0L
        var focusUpdates = 0L
        var blurEases = 0L
        var blurRadiusChanges = 0L
        var fadeLayers = 0L
        var viewportShaderBuilds = 0L
        var rowBinds = 0L
        var layoutPasses = 0L
        var maxExtraLayoutPixels = 0
    }

    private val layout = object : LinearLayoutManager(context) {
        override fun calculateExtraLayoutSpace(state: State, extraLayoutSpace: IntArray) {
            super.calculateExtraLayoutSpace(state, extraLayoutSpace)
            if (move?.restartFromBelow == true || rebuildingFromBelow) {
                // Every row starts below the viewport. Rows before the focus sweep through;
                // rows after it stay below and do not need another full screen of materialization.
                extraLayoutSpace[0] = maxOf(height, extraLayoutSpace[0])
            } else {
                val pending = move
                val motionSpace = if (pending != null) motionLayoutSpace(pending, height) else movingLayoutSpace
                if (motionSpace != null) {
                    extraLayoutSpace[0] = maxOf(extraLayoutSpace[0], motionSpace.above)
                    extraLayoutSpace[1] = maxOf(extraLayoutSpace[1], motionSpace.below)
                } else if (pending != null || anyMoving) {
                    extraLayoutSpace[0] = maxOf(height, extraLayoutSpace[0])
                    extraLayoutSpace[1] = maxOf(height, extraLayoutSpace[1])
                }
            }
            frameWork?.let { it.maxExtraLayoutPixels = maxOf(it.maxExtraLayoutPixels, extraLayoutSpace.sum()) }
        }
    }
    /**
     * Prepare only the next few measured text rows off the UI thread. If a seek, font,
     * viewport or lyric option changes, an unmatched result is never applied.
     * Hosts opting in must provide a worker-safe LyricInkTheme.typeface implementation.
     */
    var prepareUpcomingLyricRows = false

    private data class PreparedInk(
        val input: LyricInkView.LayoutInput,
        val apply: LyricInkView.PreparedLayout,
    )
    private val preparedInk = ArrayList<PreparedInk>(8)
    private var inkPreparation: Job? = null
    private val prepareInkRows = Runnable { startPreparingInkRows() }

    private fun scheduleInkPreparation() {
        if (!prepareUpcomingLyricRows || inkPreparation?.isActive == true || !isAttachedToWindow) return
        // Coalesce layout and scroll callbacks. Never do text shaping inside a traversal.
        removeCallbacks(prepareInkRows)
        post(prepareInkRows)
    }

    private fun startPreparingInkRows() {
        val song = document ?: return
        if (!prepareUpcomingLyricRows || inkPreparation?.isActive == true ||
            !isAttachedToWindow || song.timing == "None" || isComputingLayout) return
        val first = layout.findFirstVisibleItemPosition()
        val last = layout.findLastVisibleItemPosition()
        val rowWidth = width - paddingLeft - paddingRight
        if (first == NO_POSITION || last == NO_POSITION || rowWidth <= 0) return
        // A handoff can keep rows above the viewport for the outgoing spring as well
        // as revealing rows below it. These edges can recycle between two handoffs.
        val positions = buildList {
            if (last + 1 in rows.indices) add(last + 1)
            if (first - 1 in rows.indices) add(first - 1)
            if (last + 2 in rows.indices) add(last + 2)
            if (first - 2 in rows.indices) add(first - 2)
            for (offset in 3..5) if (last + offset in rows.indices) add(last + offset)
        }
        val lookAhead = positions.mapNotNull { position ->
            val index = rows[position].line ?: return@mapNotNull null
            if (index == displayLines.lastIndex) return@mapNotNull null
            val line = displayLines.getOrNull(index) ?: return@mapNotNull null
            LyricInkView.timedLayoutInput(rowWidth, line, song.timing, typography, lyricFontWeight,
                typefaceRevision, timeline?.lines?.getOrNull(index)?.backgroundAbove == true,
                translation, pronunciation, preparedBreaks.orEmpty(), protectedPhrases, layoutDirection,
                resources.displayMetrics).takeUnless { input -> preparedInk.any { it.input.matches(input) } }
        }
        if (lookAhead.isEmpty()) return
        val layoutContext = context
        val layoutTheme = theme
        val layoutGlyphInk = glyphInk
        inkPreparation = CoroutineScope(Dispatchers.Main).launch {
            for (input in lookAhead) {
                val result = withContext(inkPreparationDispatcher) {
                    traced("LyricKt.rowLayoutPrecompute") { LyricInkView.prepareLayout(input, layoutContext, layoutTheme, layoutGlyphInk) }
                }
                if (document !== song || !isAttachedToWindow) break
                while (preparedInk.size >= 8) preparedInk.removeAt(0)
                preparedInk.add(PreparedInk(input, result))
            }
            inkPreparation = null
            if (document !== song || layout.findFirstVisibleItemPosition() != first ||
                layout.findLastVisibleItemPosition() != last) scheduleInkPreparation()
        }
    }

    private class WholeSongLayout(
        val song: PreparedSong,
        private val rows: Map<LyricLine?, List<PreparedInk>>,
        val count: Int,
    ) {
        fun find(input: LyricInkView.LayoutInput): LyricInkView.PreparedLayout? =
            rows[input.line]?.firstOrNull { it.input.matches(input) }?.apply

        fun layoutsFor(lineIndex: Int): List<PreparedInk> =
            song.document.lines.getOrNull(lineIndex)?.let { rows[it] }.orEmpty()
    }

    private var wholeSongLayout: WholeSongLayout? = null
    private var wholeSongLayoutHits = 0
    private data class InkLookAhead(val song: WholeSongLayout, val lastVisible: Int, val lastAttached: Int, val focus: Int)
    private var inkLookAhead: InkLookAhead? = null
    private var inkLookAheadJob: Job? = null
    private val prepareEnteringInk = Runnable { startPreparingEnteringInk() }

    private fun scheduleEnteringInk() {
        if (!isAttachedToWindow || awaitingFirstVisibleInk || wholeSongLayout == null ||
            document?.timing != "Word") return
        removeCallbacks(prepareEnteringInk)
        post(prepareEnteringInk)
    }

    private fun cancelEnteringInk() {
        removeCallbacks(prepareEnteringInk)
        inkLookAheadJob?.cancel()
        inkLookAheadJob = null
        inkLookAhead = null
    }

    private fun startPreparingEnteringInk() {
        val geometry = wholeSongLayout ?: return
        if (geometry.song.document !== document || !isAttachedToWindow ||
            awaitingFirstVisibleInk || isComputingLayout || visibleBottom <= 0f) return
        var lastVisible = NO_POSITION
        var lastAttached = NO_POSITION
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            val position = getChildAdapterPosition(child)
            lastAttached = maxOf(lastAttached, position)
            // Use final layout positions, not in-flight spring offsets. The rows
            // already attached below the clip still need their first ink raster.
            if (child.top < visibleBottom && child.bottom > 0) {
                lastVisible = maxOf(lastVisible, position)
            }
        }
        if (lastVisible == NO_POSITION) return
        val focus = playbackFocusLine ?: snapshot?.scrollToIndex ?: -1
        val request = InkLookAhead(geometry, lastVisible, lastAttached, focus)
        if (inkLookAhead == request) return
        inkLookAhead = request
        inkLookAheadJob?.cancel()
        val upcoming = LinkedHashSet<LyricInkView.PreparedLayout>()
        // Prepare the next focus both with and without its backing voice.
        geometry.layoutsFor(focus + 1).forEach { upcoming.add(it.apply) }
        // A spring handoff can temporarily lay out rows beyond the clip.
        // Cover that extended window and the first rows it can pull in.
        val end = maxOf(lastVisible + 6, lastAttached + 2).coerceAtMost(lastVisible + 10)
        for (position in (lastVisible - 2).coerceAtLeast(0)..end) {
            val line = rows.getOrNull(position)?.line ?: continue
            geometry.layoutsFor(line).forEach { upcoming.add(it.apply) }
        }
        val tasks = ArrayList<(LyricGlyphInk.ColdInkBudget) -> Unit>()
        for (layout in upcoming) layout.collectWarmInk(glyphInk, tasks)
        if (tasks.isEmpty()) return
        inkLookAheadJob = CoroutineScope(inkPreparationDispatcher).launch {
            traced("LyricKt.enteringGlyphPrewarm") {
                val budget = LyricGlyphInk.ColdInkBudget()
                for (task in tasks) {
                    ensureActive()
                    task(budget)
                }
            }
        }
    }
    internal fun preparedInkCountForTest(): Int = wholeSongLayout?.count ?: preparedInk.size
    internal fun wholeSongCacheHitsForTest(): Int = wholeSongLayoutHits

    /**
     * Prepares every row, including both states of timed backing vocals. The complete
     * result is published together before the host mounts the document.
     */
    suspend fun prepareSongLayouts(
        value: PreparedSong,
        viewportWidthPx: Int,
        rowTypography: LyricTypography = typography,
        initialPositionMs: Long? = null,
    ): PreparedSong {
        if (viewportWidthPx <= 0 || value.document.lines.isEmpty()) return value
        val metrics = android.util.DisplayMetrics().apply { setTo(resources.displayMetrics) }
        val weight = lyricFontWeight
        val revision = typefaceRevision
        val translations = translation
        val readings = pronunciation
        val phrases = protectedPhrases
        val direction = layoutDirection
        val keepCreditsInline = writerCreditsFollowLastLyric
        val layoutContext = context.applicationContext
        val layoutTheme = theme
        val geometry = withContext(inkPreparationDispatcher) {
            val breaks = value.breaks ?: LyricWordBreaks.prepare(value.document)
            val prepared = if (value.breaks != null) value else PreparedSong(
                value.document, value.timeline, value.rows, value.credits, value.attribution, breaks, value.followAtLineStart,
            )
            val rows = java.util.IdentityHashMap<LyricLine?, List<PreparedInk>>()
            var count = 0
            val inline = if (value.isTimed && keepCreditsInline) formatInlineWriterCredits(value.document.credits) else ""
            val creditsPage = value.credits.takeIf { inline.isEmpty() }.orEmpty()
            fun make(index: Int?, line: LyricLine?, showBacking: Boolean = false): PreparedInk {
                ensureActive()
                val input = LyricInkView.timedLayoutInput(viewportWidthPx, line, value.document.timing, rowTypography,
                    weight, revision, index?.let { value.timeline.lines.getOrNull(it)?.backgroundAbove } == true,
                    translations, readings, breaks, phrases, direction, metrics,
                    credits = if (index == null) creditsPage else inline.takeIf { index == value.document.lines.lastIndex }.orEmpty(),
                    attribution = if (index == null) value.attribution else "",
                    expandBackground = showBacking,
                )
                val row = traced("LyricKt.songLayoutPrecompute") {
                    LyricInkView.prepareLayout(input, layoutContext, layoutTheme, layoutOnlyGlyphInk)
                }
                count++
                return PreparedInk(input, row)
            }
            for ((index, line) in value.document.lines.withIndex()) {
                val resting = make(index, line)
                rows[line] = if (value.isTimed && resting.input.hasBackground)
                    listOf(resting, make(index, line, showBacking = true)) else listOf(resting)
            }
            if (creditsPage.isNotBlank() || value.attribution.isNotBlank()) rows[null] = listOf(make(null, null))
            if (initialPositionMs != null && prepared.document.timing == "Word") {
                // The first lyric draw used to rasterize an entire viewport in one frame.
                // Warm only the initial visible bodies using the existing per-view cache.
                val focus = prepared.timeline.endFocusAt(initialPositionMs).line.coerceAtLeast(0)
                traced("LyricKt.initialGlyphPrewarm") {
                    val budget = LyricGlyphInk.ColdInkBudget()
                    for (index in (focus..focus + 7) + listOf(focus - 1, focus - 2)) {
                        ensureActive()
                        val line = prepared.document.lines.getOrNull(index) ?: continue
                        rows[line]?.firstOrNull()?.apply?.warmColdInk?.invoke(glyphInk, budget)
                    }
                }
            }
            ensureActive()
            WholeSongLayout(prepared, rows, count)
        }
        wholeSongLayout = geometry
        preparedInk.clear()
        return geometry.song
    }

    private fun takePreparedInk(input: LyricInkView.LayoutInput): LyricInkView.PreparedLayout? {
        wholeSongLayout?.find(input)?.let {
            wholeSongLayoutHits++
            return it
        }
        val index = preparedInk.indexOfFirst { it.input.matches(input) }
        return if (index < 0) null else preparedInk.removeAt(index).apply
    }

    private val ink = InkAdapter()
    private val glyphInk = LyricGlyphInk.Cache.forLyrics(resources.displayMetrics)
    private val clock = LyricPlaybackClock()
    private val readerClock = LyricReaderClock()
    private val captured = LongSparseArray<RowPosition>()
    private var frameWork: MutableFrameWorkCounters? = null
    private val verticalFade = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
    private val horizontalFade = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
    private var blurRenderCache: BlurRenderCache? = null
    private val animateFrame = Runnable { framePosted = false; updateFrame() }
    private val expireClickPreview = Runnable {
        if (clickPreviewDeadline != 0L) {
            val current = if (playbackPositionReader != null) playbackSampleMs
                else clock.position(SystemClock.uptimeMillis(), Long.MIN_VALUE)
            confirmSeek(current, playing)
        }
    }

    /** Read the current media position while playing. A null result holds the displayed position. */
    var playbackPositionReader: (() -> Long?)? = null
    /** Smooth fractional playback between repeated decoder position reports. */
    var smoothPlaybackReader: Boolean = false
    /** Advance only word animation, leaving line focus and media seeks unchanged. */
    var wordLeadMs = 0L
        set(value) {
            if (field == value) return
            field = value
            if (document?.timing == "Word") scheduleFrame()
        }
    /** Signed shift of lyric events relative to the media clock. Positive values delay lyrics. */
    var lyricOffsetMs = 0L
        set(value) {
            if (field == value) return
            field = value
            scheduleFrame()
        }
    private var playbackSampleMs = 0L

    private var document: LyricSong? = null
    private var preparedBreaks: Map<String, LyricWordBreaks>? = null
    private var breakJob: Job? = null
    private var displayLines = emptyList<LyricLine>()
    private var timeline: LyricTimeline? = null
    private var snapshot: LyricTimeline.Snapshot? = null
    private var lastEndFocusLine: Int? = null
    private var rows = emptyList<Row>()
    private var scrollParameters = LyricSpring.scroll(false, null)
    private var showingGap: LyricTimeline.Interlude? = null
    private var gapSeekAnchor: Long? = null
    private val gapEntranceClock = InterludeEntranceClock()
    private var gapDismissal: GapDismissal? = null
    // Layout focus may stay frozen while the listener is manually browsing.
    private var installedFocus = NO_ID
    private var playbackFocusLine: Int? = null
    private var installedFocusPosition = NO_POSITION
    private var overlapFocusFloor: Int? = null
    private var move: Move? = null
    private var anyMoving = false
    private var movingLayoutSpace: MotionLayoutSpace? = null
    private var rebuildingFromBelow = false
    private var framePosted = false
    private var hostPresentationPaused = false
    private var hostWasFollowing = false
    private var snapAfterHostResume = false
    private var resetTime = false
    private var clearClockDispatchForNextFrame = false
    private var resetFocus = false
    private var seekPreview: Long? = null
    private var seekPresentationPlaying: Boolean? = null
    private val presentationPlaying get() = playbackIntentForPresentation ?: seekPresentationPlaying ?: playing
    // Host play intent is separate from the clock; buffering stops the clock, not the row styling.
    var playbackIntentForPresentation: Boolean? = null
    var showTapSeekHighlight: Boolean = false
    /** A host may prefer clearing the old row rather than overlaying its captured frame on a seek. */
    var fadeInterludeOnSeek: Boolean = true
    /** Insert annotation sublines without sending already visible lyrics back to their entrance. */
    var reflowAnnotationsInPlace: Boolean = false
    var onlyEmphasizeCurrentLyric: Boolean = false
    /** Let authored overlapping word-timed voices sweep independently of the scroll focus. */
    var sweepOverlappingLyrics: Boolean = false
    /** Keeps automatic line changes smooth without changing seeks or manual browsing. */
    var smoothLineHandoffs: Boolean = false
    private var smoothHandoffAt = -1L
    private fun isSmoothHandoff(now: Long) = smoothHandoffAt >= 0L &&
        now - smoothHandoffAt in 0L..96L && !browsing && !touched && !resetFocus && !userScrubbing
    var disableLyricHaptics: Boolean = false
    var followAtLyricEnd: Boolean = false
    var enableHeldLyricFocus: Boolean = false
    var pinLastLyricToFocus: Boolean = false
    /** Attach timed writer credits to the last sung row rather than a separate focusable item. */
    var writerCreditsFollowLastLyric: Boolean = false
    private var heldLyricId = NO_ID
    private var browsingBeforeShare: Boolean? = null
    private var sharedLyricRowId = NO_ID
    private var hideSharedLyricRow = false
    private var userScrubbing = false
    // Keep middle instrumental slots out of the progress-bar preview until the
    // real playback clock resumes; the song's opening slot is exempt.
    private var suppressMiddleInterludeUntilPlayback = false
    private var measuredLastLyricTailPx: Int? = null
    private var tailReflowPosted = false
    private var tappedLyricId = NO_ID
    private var tappedLyricAt = -1L
    private var tapFocusLine: Int? = null
    private var seekConfirmationFloor: Long? = null
    private var clickPreviewDeadline = 0L
    private var position = 0L
    private var hasClock = false
    private var playing = false
    private var allowBackwardCorrection = false
    private var lightweightMode = false
    private var animate = true
    /** Hosts that transition the surrounding panel can place the initial lyric in situ. */
    var animateInitialAlignment = true
    private var intro = false
    private var snapInk = true
    private var touched = false
    private var externalBrowseActive = false
    private var browsing = false

    /** True while the timed-lyric viewport is following playback, even between line changes. */
    val isFollowingLyricPlayback: Boolean
        get() = timeline != null && document?.timing != "None" && hasClock &&
            !browsing && !externalBrowseActive && !userScrubbing && scrollState == SCROLL_STATE_IDLE

    val canSeekFromLyricRows: Boolean
        get() = timeline != null && document?.timing != "None" && onSeek != null
    private var followAtLineStart = false
    private var idleSince = Long.MIN_VALUE
    private var hostEndPaddingPx: Int? = null
    private var hostTopFadePx: Float? = null
    private var viewportShaderFadeEnd = -1f
    private var hostBottomFadePx = 0f
    private var hostEdgeDrawingOffsetPx = 0f

    /** Translate only the lyric ink within the stationary top/bottom viewport masks. */
    fun setHostEdgeDrawingOffset(offsetPx: Float) {
        val next = if (offsetPx.isFinite()) offsetPx else 0f
        if (hostEdgeDrawingOffsetPx == next) return
        hostEdgeDrawingOffsetPx = next
        invalidate()
    }
    var preferNarrowHostFadeLayers = false
    private var viewportInkLayer: RenderNode? = null

    /** Set the host's presentation geometry as one update, without relaying out timed rows. */
    fun setHostBottomPresentation(obstructionPx: Float, fadePx: Float) {
        val fade = if (fadePx.isFinite()) fadePx.coerceAtLeast(0f) else 0f
        val fadeChanged = fade != hostBottomFadePx
        hostBottomFadePx = fade
        val inset = obstructionPx.coerceAtLeast(0f)
        if (inset != bottomObstruction) setBottomObstruction(inset)
        else if (fadeChanged) invalidate()
    }
    private val bottomGradient = LinearGradient(0f, 0f, 0f, 1f,
        Color.BLACK, Color.TRANSPARENT, Shader.TileMode.CLAMP)

    private val bottomFade = Paint().apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        shader = bottomGradient
    }


    /** Optionally share the viewport's existing mask layer with a fade at the bottom. */
    fun setHostBottomFadeHeight(px: Float) {
        val next = if (px.isFinite()) px.coerceAtLeast(0f) else 0f
        if (hostBottomFadePx == next) return
        hostBottomFadePx = next
        invalidate()
    }

    /** Optional vertical mask length. Its transparent start is the top edge of the view. */
    fun setHostTopFadeHeight(px: Float?) {
        val next = px?.takeIf { it.isFinite() }?.coerceAtLeast(0f)
        if (hostTopFadePx == next) return
        hostTopFadePx = next
        updateViewport()
    }

    /** Quiet period before another lyric boundary may resume following; null uses stand-alone defaults. */
    var browseFollowDelayMs: Long? = null
    private var translation = true
    private var pronunciation = false
    private var distanceBlurEnabled = true
    private var distanceBlurOffsetPx = 0
    /** Scales the distance blur for non-focus rows while preserving its normal maximum. */
    var distanceBlurStrength: Float = 1f
    /** Seed blur when binding, so an expanding viewport never reveals unstyled lyrics for a frame. */
    var seedDistanceBlurOnBind: Boolean = false
    private var lyricFontWeight = 0
    private var typefaceRevision = 0
    private var focusCenter: Float? = null
    private var topInsetPx: Int? = null
    private var typography = LyricTypography()
    private var requestedFocusCenter: Float? = null
    private var requestedTopInsetPx: Int? = null
    private var protectedPhrases: Set<String> = emptySet()
    private var requestedPhrases = protectedPhrases
    private var requestedTypography = typography
    private val refreshViewportLayout = Runnable {
        val focusChanged = focusCenter != requestedFocusCenter
        val topInsetChanged = topInsetPx != requestedTopInsetPx
        val typographyChanged = typography != requestedTypography || protectedPhrases != requestedPhrases
        if (!focusChanged && !topInsetChanged && !typographyChanged) return@Runnable
        val pronunciationRoleChanged = typography.pronunciationAsPrimary != requestedTypography.pronunciationAsPrimary
        val anchor = browsingAnchorForReflow(preferVisibleTop = pronunciationRoleChanged)
        if ((focusCenter == null) != (requestedFocusCenter == null)) measuredLastLyricTailPx = null
        focusCenter = requestedFocusCenter
        topInsetPx = requestedTopInsetPx
        typography = requestedTypography
        protectedPhrases = requestedPhrases
        if (focusChanged || topInsetChanged) updateViewport()
        if (document == null) return@Runnable
        alignAfterReflow(anchor)
        if (typographyChanged) {
            gapDismissal = null
            ink.notifyItemRangeChanged(0, rows.size, TypographyChange)
        }
        scheduleFrame()
    }
    private var bottomObstruction = 0f
    private val visibleBottom get() = (height - bottomObstruction).coerceAtLeast(0f)
    private var topFadeEnd = 0f
    private var horizontalFadeWidth = 0f
    var hostHorizontalFadeEnabled: Boolean = true
        set(value) {
            if (field == value) return
            field = value
            updateViewport()
        }
    private var viewportShaderWidth = -1
    private var viewportShaderHeight = -1
    private var generation = 0
    private var credits = ""
    private var inlineWriterCredits = ""
    private var attribution = ""

    /** The callback delegates a freshly previewed seek to the host. */
    var onSeek: ((Long) -> Unit)? = null
    var onLyricLongPress: ((Long) -> Boolean)? = null
    /** Source line index, including untimed lyrics; does not seek. */
    var onLyricRowLongPress: ((Int) -> Boolean)? = null
    var onUserScroll: (() -> Unit)? = null
    /** Called before an automatic viewport move (including a seek or interlude focus). */
    var onAutomaticFollow: (() -> Unit)? = null

    val visibleLyricCount: Int
        get() = (0 until childCount).count { getChildAt(it).contentDescription?.isNotBlank() == true }

    internal fun resetFrameWorkCountersForTest() {
        frameWork = MutableFrameWorkCounters()
    }

    internal fun frameWorkCountersForTest(): FrameWorkCounters {
        val counters = frameWork ?: MutableFrameWorkCounters()
        return FrameWorkCounters(
            frames = counters.frames,
            rows = counters.rows,
            presentationCommits = counters.presentationCommits,
            presentationSkips = counters.presentationSkips,
            activeMediaInvalidations = counters.activeMediaInvalidations,
            focusLinearScans = counters.focusLinearScans,
            focusUpdates = counters.focusUpdates,
            blurEases = counters.blurEases,
            blurRadiusChanges = counters.blurRadiusChanges,
            fadeLayers = counters.fadeLayers,
            viewportShaderBuilds = counters.viewportShaderBuilds,
            rowBinds = counters.rowBinds,
            layoutPasses = counters.layoutPasses,
            maxExtraLayoutPixels = counters.maxExtraLayoutPixels,
        )
    }

    init {
        layoutManager = layout
        adapter = ink
        itemAnimator = null
        setHasFixedSize(true)
        overScrollMode = OVER_SCROLL_NEVER
        clipChildren = false
        clipToPadding = false
        isVerticalScrollBarEnabled = false
        addOnScrollListener(object : OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                if (newState == SCROLL_STATE_DRAGGING) {
                    heldLyricId = NO_ID
                    browsing = true
                    finishMoves()
                    isVerticalScrollBarEnabled = !followAtLineStart
                    onUserScroll?.invoke()
                }
                updateIdle()
            }

            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                refreshScrollBar()
                scheduleFrame()
                scheduleInkPreparation()
                scheduleEnteringInk()
            }
        })
    }

    /** Installs a new track. Supply the current position to show the correct first frame. */
    fun setSong(value: LyricSong?, positionMs: Long? = null, playing: Boolean = false,
        allowBackwardCorrection: Boolean = false) =
        installSong(value?.let { prepareSong(it) }, positionMs, playing, allowBackwardCorrection)

    fun setPreparedSong(value: PreparedSong, positionMs: Long? = null, playing: Boolean = false,
        allowBackwardCorrection: Boolean = false) =
        installSong(value, positionMs, playing, allowBackwardCorrection)

    private fun installSong(value: PreparedSong?, positionMs: Long?, playing: Boolean,
        allowBackwardCorrection: Boolean): Unit = traced("LyricKt.install") {
        if (browsingBeforeShare != null) endLyricShareFocus()
        stopScroll()
        finishMoves()
        clock.reset()
        readerClock.reset()
        playbackSampleMs = 0L
        hasClock = false
        this.playing = false
        browsing = false
        scrollParameters = LyricSpring.scroll(false, null)
        seekPreview = null
        seekPresentationPlaying = null
        seekConfirmationFloor = null
        clearClickPreviewTimer()
        tappedLyricId = NO_ID
        tappedLyricAt = -1L
        heldLyricId = NO_ID
        measuredLastLyricTailPx = null
        userScrubbing = false
        suppressMiddleInterludeUntilPlayback = false
        tapFocusLine = null
        snapshot = null
        showingGap = null
        installedFocus = NO_ID
        playbackFocusLine = null
        installedFocusPosition = NO_POSITION
        position = 0L
        resetFocus = false
        resetTime = false
        clearClockDispatchForNextFrame = false
        snapInk = true
        intro = animateInitialAlignment && value != null && positionMs != null
        applyDocument(value)
        updateViewport()
        if (rows.isNotEmpty() && (positionMs == null || document?.timing == "None")) {
            layout.scrollToPositionWithOffset(0, 0)
        }
        if (value != null && positionMs != null) {
            syncPlayback(positionMs, playing, allowBackwardCorrection = allowBackwardCorrection)
            updateFrame()
        }
    }

    /** Replaces annotations or timing for the same track, retaining a pending seek and browse position. */
    fun replaceSong(value: LyricSong) {
        val next = displayedSong(value)
        if (document != next) replacePreparedSong(prepareDisplayedSong(next, followAtLineStart))
    }

    fun replacePreparedSong(value: PreparedSong) {
        val previous = document
        if (previous == null) {
            setPreparedSong(value)
            return
        }
        val next = value.document
        if (previous == next) return
        val anchor = if (browsing) visibleAnchor() else null
        applyDocument(value)
        snapshot = null
        resetTime = true
        snapInk = true
        updateViewport()
        updateFrame(keepBrowse = browsing)
        if (anchor != null) restoreAnchor(anchor, previous, next)
        else alignFocusAfterResize()
    }

    fun setFontWeight(value: Int) {
        if (lyricFontWeight == value) return
        lyricFontWeight = value
        rebindLayout(FontWeightChange)
    }

    /** Reflows existing rows after [LyricInkTheme.typeface] changes, keeping the current playback state. */
    fun refreshTypeface() {
        typefaceRevision++
        for (i in 0 until childCount) {
            (getChildAt(i) as? LyricInkView)?.refreshTypeface(typefaceRevision)
        }
        requestLayout()
        invalidate()
    }

    /** Enables distance blur and adds [offsetPx] to its radius on inactive rows. */
    fun setDistanceBlur(enabled: Boolean, offsetPx: Int) {
        if (distanceBlurEnabled == enabled && distanceBlurOffsetPx == offsetPx) return
        distanceBlurEnabled = enabled
        distanceBlurOffsetPx = offsetPx
        if (document != null) updateFrame(keepBrowse = true)
    }

    /** Keeps lyric timing and sweep while suppressing decorative motion and distance blur. */
    fun setLightweightMode(enabled: Boolean) {
        if (lightweightMode == enabled) return
        lightweightMode = enabled
        if (document != null) updateFrame(keepBrowse = true)
    }

    /** Protect exact phrases that fit on one row. An empty collection clears this view's list. */
    fun setProtectedPhrases(phrases: Collection<String>) {
        val next = phrases.map { it.trim() }.filter { it.isNotEmpty() && '\n' !in it && '\r' !in it }.toSet()
        if (requestedPhrases == next) return
        requestedPhrases = next
        removeCallbacks(refreshViewportLayout)
        if (isComputingLayout) post(refreshViewportLayout) else refreshViewportLayout.run()
    }

    /** Reflows existing lyrics using host dimensions. Pass [LyricTypography] defaults to reset. */
    fun setTypography(value: LyricTypography) = setViewport(requestedFocusCenter, value, requestedTopInsetPx)

    /** Shows secondary text. For a promoted pronunciation, the toggle shows its original lyrics. */
    fun showAnnotations(translation: Boolean, pronunciation: Boolean) {
        if (this.translation == translation && this.pronunciation == pronunciation) return
        val timing = document?.timing
        val anchor = if (browsing || timing == "None") visibleAnchor(useLayoutPosition = true) else null
        val animatePronunciationReflow = this.pronunciation != pronunciation && reflowAnnotationsInPlace &&
            timing != null && timing != "None" && animate && !touched && isLaidOut
        this.translation = translation
        this.pronunciation = pronunciation
        var changed = false
        val reflowClock = if (animatePronunciationReflow) LyricInkView.AnnotationReflowClock() else null
        for (i in 0 until childCount) {
            val view = getChildAt(i) as? LyricInkView ?: continue
            if (view.setAnnotations(translation, pronunciation, animatePronunciationReflow && isInViewport(view), reflowClock)) changed = true
        }
        if (!changed) return
        if (timing != null && timing != "None" && animate && !touched && isLaidOut) {
            captured.clear()
            if (reflowAnnotationsInPlace) {
                // setAnnotations only invalidates row measurement. The old positions are
                // still on screen: capture those positions before RecyclerView lays out
                // the expanded/collapsed blocks and animate to their new destinations.
                captureLayout(SystemClock.uptimeMillis())
                move = Move(LyricSpring.scroll(true, null), stagger = false, annotationReflow = true)
            } else {
                move = Move(LyricSpring.scroll(true, null), stagger = false, restartFromBelow = true)
                restartInterludeForRebuild()
            }
        }
        if (anchor != null) layout.scrollToPositionWithOffset(adapterPosition(anchor.line), anchor.top - paddingTop)
        else alignFocusAfterResize()
    }

    private fun rebindLayout(payload: Any) {
        alignAfterReflow(browsingAnchorForReflow())
        ink.notifyItemRangeChanged(0, rows.size, payload)
    }

    private fun browsingAnchorForReflow(preferVisibleTop: Boolean = false): View? {
        if (!browsing && !touched && document?.timing != "None") return null
        var clipped: View? = null
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (getChildAdapterPosition(child) == NO_POSITION || !isInViewport(child)) continue
            // Swapping text roles can shrink a clipped row past the top of the viewport.
            if (!preferVisibleTop || child.y >= 0f) return child
            if (clipped == null) clipped = child
        }
        return clipped
    }

    private fun alignAfterReflow(anchor: View?) {
        if (anchor == null) alignFocusAfterResize()
        else layout.scrollToPositionWithOffset(getChildAdapterPosition(anchor), (anchor.y - paddingTop).roundToInt())
    }

    /**
     * Aligns the measured active lyric group center to a y coordinate in this view.
     * Pass null for the portrait anchor at 10% of the usable height.
     */
    fun setFocusCenter(centerPx: Float?) = setViewport(centerPx, requestedTypography)

    /** Commits one viewport so changes to the anchor and text metrics share one reflow. */
    fun setViewport(focusCenterPx: Float?, typography: LyricTypography) =
        setViewport(focusCenterPx, typography, topInsetPx = null)

    /**
     * Supplies a top inset for a host's top-aligned viewport.
     * A measured [focusCenterPx] takes precedence over [topInsetPx].
     */
    fun setViewport(
        focusCenterPx: Float?,
        typography: LyricTypography,
        topInsetPx: Int?,
    ) {
        val topInset = topInsetPx.takeIf { focusCenterPx == null }
        if (requestedFocusCenter == focusCenterPx && requestedTypography == typography &&
            requestedTopInsetPx == topInset) return
        requestedFocusCenter = focusCenterPx
        requestedTopInsetPx = topInset
        requestedTypography = typography
        removeCallbacks(refreshViewportLayout)
        if (isComputingLayout) post(refreshViewportLayout) else refreshViewportLayout.run()
    }

    /** Height in pixels covered by a host overlay at the bottom of this view. */
    fun setBottomObstruction(insetPx: Float) {
        val next = insetPx.coerceAtLeast(0f)
        if (bottomObstruction == next) return
        bottomObstruction = next
        // Timed rows and plain lyrics with fixed host padding are already
        // laid out for the stable viewport. Only standalone plain text uses
        // the exposed height to decide its own scrollable end padding.
        if (document?.timing == "None" && hostEndPaddingPx == null) updateViewport()
        invalidate()
        scheduleFrame()
    }

    /** Explicit scrollable blank space after the last row, or null for stand-alone padding. */
    fun setHostEndPadding(px: Int?) {
        val next = px?.coerceAtLeast(0)
        if (hostEndPaddingPx == next) return
        val anchor = browsingAnchorForReflow()
        hostEndPaddingPx = next
        updateViewport()
        alignAfterReflow(anchor)
    }

    /**
     * Pushes an authoritative player sample. During a seek preview, use [confirmSeek] to
     * publish the accepted position; regular samples cannot replace the pending preview.
     */
    fun syncPlayback(positionMs: Long, playing: Boolean, discontinuity: Boolean = false,
        allowBackwardCorrection: Boolean = true) {
        this.allowBackwardCorrection = allowBackwardCorrection
        receivePosition(positionMs, playing, discontinuity)
    }

    /** Keep the last presented rows stable while Android snapshots the task in Recents. */
    fun suspendHostPlaybackPresentation() {
        if (hostPresentationPaused) return
        hostWasFollowing = isFollowingLyricPlayback && heldLyricId == NO_ID && browsingBeforeShare == null
        hostPresentationPaused = true
        removeCallbacks(animateFrame)
        framePosted = false
    }

    /**
     * Background playback is elapsed media time, not a user seek or a series of visible
     * lyric handoffs. Restore its current timeline/layout once without the seek spring;
     * the next real line boundary still resumes the original animation. Manual browsing
     * and the reader/share view keep their existing viewport rather than being recentered.
     */
    fun resumeHostPlaybackPresentation(positionMs: Long, playing: Boolean) {
        if (!hostPresentationPaused) return
        hostPresentationPaused = false
        if (!hasClock || timeline == null || document?.timing == "None") {
            scheduleFrame()
            return
        }
        val reanchor = hostWasFollowing && (playing || positionMs != position || anyMoving || move != null)
        val now = SystemClock.uptimeMillis()
        if (reanchor) {
            finishMoves()
            cancelEnteringInk()
            gapDismissal = null
            snapAfterHostResume = true
            snapInk = true
            touched = false
            clearClickPreviewTimer()
            seekPreview = null
            seekPresentationPlaying = null
            seekConfirmationFloor = null
            tapFocusLine = null
            tappedLyricId = NO_ID
            tappedLyricAt = -1L
            receivePosition(positionMs, playing, discontinuity = true)
        } else {
            // Rebase the real clock but do not cancel an intentional browsing anchor.
            clock.sync(positionMs, playing, now, discontinuity = true, followOutput = allowBackwardCorrection)
            playbackSampleMs = positionMs
            this.playing = playing
            clearClockDispatchForNextFrame = true
            if (positionMs != position && seekPreview == null) resetTime = true
        }
        removeCallbacks(animateFrame)
        framePosted = false
        updateFrame(keepBrowse = !hostWasFollowing)
    }

    fun scrubLyricsTo(positionMs: Long) {
        if (!userScrubbing) {
            suppressMiddleInterludeUntilPlayback = true
            // A prior seek may already preview this exact time.
            resetTime = true
            resetFocus = true
            scheduleFrame()
        }
        userScrubbing = true
        previewSeek(positionMs)
    }

    fun finishLyricScrub(positionMs: Long, playing: Boolean) {
        if (!userScrubbing) return
        userScrubbing = false
        confirmSeek(positionMs, playing)
    }

    /** Drop the tap cue if the host rejected the request and did not move playback. */
    fun rejectLyricTap(positionMs: Long, playing: Boolean, requestedPositionMs: Long) {
        if (seekPreview != requestedPositionMs) return
        tappedLyricId = NO_ID
        tappedLyricAt = -1L
        tapFocusLine = null
        confirmSeek(positionMs, playing, requestedPositionMs)
    }

    /** Previews an external seek or scrub without causing a click callback. */
    fun previewSeek(positionMs: Long) {
        if (timeline == null || document?.timing == "None") return
        val target = positionMs.coerceAtLeast(0L)
        if (seekPreview == target) return
        tapFocusLine = null
        if (seekPreview == null) seekPresentationPlaying = playing
        clearClickPreviewTimer()
        seekPreview = target
        seekConfirmationFloor = null
        intro = false
        resetTime = true
        resetFocus = true
        browsing = false
        stopScroll()
        scheduleFrame()
    }

    /**
     * Confirms the host's latest seek, or cancels it by submitting the actual player position.
     * Supply the requested position when an older seek result can arrive after a newer preview.
     */
    fun confirmSeek(positionMs: Long, playing: Boolean, requestedPositionMs: Long? = null) {
        if (requestedPositionMs != null && seekPreview != requestedPositionMs) return
        val preview = seekPreview
        val earlyClickReceipt = preview != null && requestedPositionMs == preview && clickPreviewDeadline != 0L &&
            positionMs in ((preview - CLICK_CONFIRM_EARLY_MS).coerceAtLeast(0L) until preview)
        val keepsPreviewFocus = preview != null && requestedPositionMs == preview &&
            !resetTime && position == preview &&
            (earlyClickReceipt || positionMs == preview || confirmedPositionKeepsFocus(positionMs))
        clearClickPreviewTimer()
        seekPreview = null
        seekPresentationPlaying = null
        if (keepsPreviewFocus) {
            // The visual timeline already shows the preview. Adopt the player's
            // authoritative time without rebuilding the visual seek, but hard-rebase the
            // clock so a paused/backward confirmation is not hidden by its continuity guard.
            val now = SystemClock.uptimeMillis()
            clock.sync(positionMs, playing, now, discontinuity = true, followOutput = allowBackwardCorrection)
            playbackSampleMs = positionMs
            this.playing = playing
            hasClock = true
            clearClockDispatchForNextFrame = true
            scheduleFrame()
        } else {
            receivePosition(positionMs, playing, discontinuity = true)
        }
        // Some decoders report the start of the enclosing audio frame. Keep the lyric
        // preview through that partial frame while the actual clock starts at the receipt.
        seekConfirmationFloor = if (earlyClickReceipt) preview else null
    }

    private fun confirmedPositionKeepsFocus(positionMs: Long): Boolean {
        val lineIndex = rows.getOrNull(installedFocusPosition)?.line ?: return false
        val line = timeline?.lines?.getOrNull(lineIndex) ?: return false
        return (positionMs - lyricOffsetMs) in line.originalBegin..line.originalEnd
    }

    private fun clearClickPreviewTimer() {
        clickPreviewDeadline = 0L
        removeCallbacks(expireClickPreview)
    }

    private fun receivePosition(positionMs: Long, playing: Boolean, discontinuity: Boolean) {
        val first = !hasClock
        val now = SystemClock.uptimeMillis()
        clock.sync(positionMs, playing, now, discontinuity, allowBackwardCorrection)
        playbackSampleMs = positionMs
        this.playing = playing
        hasClock = true
        val resumedAfterScrub = playing && !userScrubbing && suppressMiddleInterludeUntilPlayback
        if (resumedAfterScrub) suppressMiddleInterludeUntilPlayback = false
        if (seekPreview == null && (discontinuity || first ||
                (resumedAfterScrub && snapshot?.activeInterlude?.previousLineIndex?.let { it >= 0 } == true))) {
            seekConfirmationFloor = null
            resetTime = true
            resetFocus = true
            browsing = false
            stopScroll()
        }
        scheduleFrame()
    }

    // Direct UI-thread setSong callers get an immediate ICU layout. Do not retain a
    // detached view or install the result of an earlier song after replacement.
    private fun prepareMissingBreaks() {
        val song = document ?: return
        if (preparedBreaks != null || !isAttachedToWindow || breakJob?.isActive == true) return
        breakJob = CoroutineScope(Dispatchers.Main).launch {
            val result = withContext(Dispatchers.Default) {
                LyricWordBreaks.prepare(song) { ensureActive() }
            }
            if (document !== song) return@launch
            preparedBreaks = result
            rebindLayout(TypographyChange)
        }
    }

    private fun applyDocument(value: PreparedSong?) {
        cancelEnteringInk()
        generation++
        overlapFocusFloor = null
        breakJob?.cancel()
        document = value?.document
        preparedBreaks = value?.breaks
        prepareMissingBreaks()
        displayLines = value?.document?.lines.orEmpty()
        followAtLineStart = value?.followAtLineStart == true
        timeline = value?.timeline?.newCursor()
        inlineWriterCredits = if (writerCreditsFollowLastLyric && value?.isTimed == true && displayLines.isNotEmpty()) {
            formatInlineWriterCredits(value.document.credits)
        } else ""
        credits = value?.credits.orEmpty().takeIf { inlineWriterCredits.isEmpty() }.orEmpty()
        attribution = value?.attribution.orEmpty()
        showingGap = null
        gapSeekAnchor = null
        gapEntranceClock.reset()
        gapDismissal = null
        val preparedRows = value?.rows.orEmpty()
        replaceRows(if (inlineWriterCredits.isNotEmpty() && attribution.isEmpty()) {
            preparedRows.dropLastWhile { it.line == null }
        } else preparedRows)
        ink.notifyDataSetChanged()
    }

    private fun setGap(gap: LyricTimeline.Interlude?, dismiss: Boolean, now: Long) {
        val old = showingGap
        if (old == gap) return
        val outgoing = old?.let { findViewHolderForItemId(Row(gap = it).id)?.itemView as? LyricInterludeView }
        gapDismissal = if (dismiss && outgoing != null && isInViewport(outgoing)) {
            outgoing.captureDismissal()?.let { dots ->
                GapDismissal(dots, outgoing.top + outgoing.translationY, outgoing.bottom + outgoing.translationY, now)
            }
        } else null
        // RecyclerView can retain the removed child's display list until its next layout.
        // Clear the live row after any intentional capture, before removing or recycling it.
        outgoing?.clearForRemoval()
        invalidate()
        val anchor = if (browsing) visibleAnchor() else null
        showingGap = gap
        gapEntranceClock.reset()
        replaceRows(ArrayList(rows).apply {
            if (old != null) removeAt(old.nextLineIndex)
            if (gap != null) add(gap.nextLineIndex, Row(gap = gap))
        })
        if (old != null) ink.notifyItemRemoved(old.nextLineIndex)
        if (gap != null) ink.notifyItemInserted(gap.nextLineIndex)
        for (nextLine in listOfNotNull(old?.nextLineIndex, gap?.nextLineIndex)) {
            if (nextLine > 0) ink.notifyItemChanged(adapterPosition(nextLine - 1), InterludeSpacingChange)
            ink.notifyItemChanged(adapterPosition(nextLine), InterludeSpacingChange)
        }
        if (anchor != null) layout.scrollToPositionWithOffset(adapterPosition(anchor.line), anchor.top - paddingTop)
    }

    private fun presentedInterlude(gap: LyricTimeline.Interlude): Boolean =
        !(gap.previousLineIndex >= 0 && suppressMiddleInterludeUntilPlayback) &&
            canShowInterludeDots(gap, gapSeekAnchor)

    private fun restartInterludeForRebuild() {
        val current = snapshot ?: return
        val gap = current.activeInterlude ?: return
        gapSeekAnchor = current.currentTime
        val next = gap.takeIf(::presentedInterlude)
        if (next == showingGap) return
        val now = SystemClock.uptimeMillis()
        setGap(next, dismiss = false, now = now)
        if (!browsing && (!followAtLineStart || next != null)) timeline?.let { updateFocus(it, current, current, now, first = false, gapChanged = true) }
    }

    private fun adapterPosition(line: Int): Int =
        if (showingGap?.let { line >= it.nextLineIndex } == true) line + 1 else line

    private fun replaceRows(value: List<Row>) {
        rows = value
        installedFocusPosition = if (installedFocus == NO_ID) NO_POSITION else {
            frameWork?.let { it.focusLinearScans++ }
            value.indexOfFirst { it.id == installedFocus }
        }
    }

    private fun visibleAnchor(useLayoutPosition: Boolean = false): Anchor? {
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            val line = rows.getOrNull(getChildAdapterPosition(child))?.line ?: continue
            val shift = if (useLayoutPosition) 0f else child.translationY
            if (child.bottom + shift > 0f) return Anchor(line, (child.top + shift).roundToInt())
        }
        return null
    }

    private fun restoreAnchor(anchor: Anchor, previous: LyricSong, value: LyricSong) {
        val oldLine = previous.lines.getOrNull(anchor.line) ?: return
        val match = value.lines.indexOfFirst {
            if (oldLine.key != null && it.key != null) it.key == oldLine.key
            else it.begin == oldLine.begin && it.main.text == oldLine.main.text
        }
        val target = if (match >= 0) match else anchor.line.coerceAtMost(value.lines.lastIndex)
        if (target >= 0) layout.scrollToPositionWithOffset(adapterPosition(target), anchor.top - paddingTop)
    }

    private fun scheduleFrame() {
        if (hostPresentationPaused || !isAttachedToWindow || framePosted) return
        framePosted = true
        postOnAnimation(animateFrame)
    }

    private fun updateFrame(keepBrowse: Boolean = false) {
        if (hostPresentationPaused) return
        val tapPreview = resetTime && clickPreviewDeadline != 0L && seekPreview != null
        traced(if (tapPreview) "LyricKt.seek.previewFrame" else "LyricKt.frame") {
            updateFrameBody(keepBrowse)
        }
    }

    private fun updateFrameBody(keepBrowse: Boolean) {
        if (isComputingLayout) {
            scheduleFrame()
            return
        }
        frameWork?.let { it.frames++ }
        val enabled = !lightweightMode && ValueAnimator.areAnimatorsEnabled()
        if (enabled != animate) {
            animate = enabled
            snapInk = true
            if (!animate) finishMoves()
        }
        val now = SystemClock.uptimeMillis()
        val engine = timeline
        if (engine != null && document?.timing != "None" && (seekPreview != null || hasClock)) {
            val forceClockRebase = clearClockDispatchForNextFrame
            val mediaTime = seekPreview ?: run {
                val floor = seekConfirmationFloor
                val rebase = resetTime || forceClockRebase
                val reader = playbackPositionReader
                val sample = if (reader == null) {
                    clock.position(now, if (rebase || floor != null) Long.MIN_VALUE else position)
                } else {
                    val read = if (playing && !rebase) reader() else playbackSampleMs
                    if (BuildConfig.LYRIC_FRAME_PROBE && Build.VERSION.SDK_INT >= 29 && Trace.isEnabled() && read != null) Trace.setCounter("LyricKt.probe.rawMs", read)
                    if (read == null) position
                    else if (smoothPlaybackReader) readerClock.sample(read, playing, now, position, rebase, allowBackwardCorrection)
                    else if (rebase || floor != null) read.coerceAtLeast(0L) else maxOf(read, position)
                }
                if (floor == null) sample else {
                    if (sample >= floor) seekConfirmationFloor = null
                    maxOf(sample, floor)
                }
            }
            clearClockDispatchForNextFrame = false
            if (seekPreview == null && playing && mediaTime < position) {
                // A confirmed reader rewind is a discontinuity, not a forward handoff.
                resetTime = true
                resetFocus = true
            }
            // Keep the monotonic guard and seek receipts in unmodified media time.
            position = mediaTime
            if (BuildConfig.LYRIC_FRAME_PROBE && Build.VERSION.SDK_INT >= 29 && Trace.isEnabled()) Trace.setCounter("LyricKt.probe.displayMs", mediaTime)
            val time = (mediaTime - lyricOffsetMs).coerceAtLeast(0L)
            if (time != snapshot?.currentTime || resetTime) {
                val previous = snapshot
                val next = if (resetTime || previous != null && time < previous.currentTime) {
                    traced("LyricKt.seek.timeline") { engine.sync(time, forceSeek = resetTime) }
                } else engine.sync(time)
                val first = previous == null
                val rawGap = next.activeInterlude
                if (next.isTimeJumped || rawGap != previous?.activeInterlude) {
                    gapSeekAnchor = time.takeIf { rawGap != null && next.isTimeJumped && !snapAfterHostResume }
                }
                val gap = rawGap?.takeIf(::presentedInterlude)
                val gapChanged = showingGap != gap

                snapshot = next
                if (next.isTimeJumped || next.isFocusOnInterlude || next.isEndOfSong ||
                    overlapFocusFloor?.let { next.scrollToIndex >= it } == true) {
                    overlapFocusFloor = null
                }
                val fadeDismissal = shouldCaptureInterludeSeekDismissal(
                    enabled = fadeInterludeOnSeek && !snapAfterHostResume, animatedPlayback = animate && presentationPlaying,
                    jumped = next.isTimeJumped, destinationHasInterlude = rawGap != null,
                )
                setGap(gap, dismiss = fadeDismissal, now = now)
                val entered = next.enteredLineIndices.lastOrNull()
                // Strictly follow real lyric start times; an instrumental row has its own
                // start boundary and takes the same focus slot until lyrics resume.
                val pendingGapFocus = gap != null && !browsing && !touched && installedFocus != Row(gap = gap).id
                val endFocus = if (followAtLyricEnd) engine.endFocusAt(time) else null
                val endBoundary = endFocus != null && previous != null &&
                    (lastEndFocusLine ?: engine.endFocusAt(previous.currentTime).line) != endFocus.line
                lastEndFocusLine = endFocus?.line
                val shouldFollow = when {
                    followAtLyricEnd -> endBoundary || gapChanged || pendingGapFocus
                    followAtLineStart -> entered != null || (gapChanged && gap != null) || pendingGapFocus
                    else -> next.hasChanged || gapChanged
                }
                val tappedLine = tapFocusLine?.takeIf { resetTime && it in next.playingLineIndices }
                val endTarget = tappedLine ?: endFocus?.line
                if (followAtLyricEnd) {
                    playbackFocusLine = playbackLyricFocus(
                        previous = playbackFocusLine, target = endTarget,
                        atBoundary = first || resetFocus || endBoundary || gapChanged,
                        showingInterlude = gap != null,
                    )
                }
                if (first || resetFocus || shouldFollow) scheduleEnteringInk()
                if (!keepBrowse && (first || resetFocus || shouldFollow)) {
                    val target = endTarget ?: if (followAtLineStart) entered ?: next.playingLineIndices.lastOrNull() else null
                    updateFocus(engine, next, previous, now, first, gapChanged, viewportTarget = target,
                        followBoundary = endBoundary, scrubFraction = endFocus?.fraction ?: 0f)
                }
                tapFocusLine = null
                resetTime = false
                resetFocus = false
                intro = false
            }
        }
        if (!followAtLineStart && !keepBrowse && engine != null) {
            snapshot?.let { updateOverlapFocus(engine, it, now) }
        }

        // A click that needs a new layout will render its final attached window in
        // onLayoutBody. Avoid updating the outgoing window first in the same frame.
        val justTappedFocus = showTapSeekHighlight && tappedLyricId == installedFocus &&
            now - tappedLyricAt in 0 until LYRIC_SEEK_HIGHLIGHT_MS
        if ((justTappedFocus || (clickPreviewDeadline != 0L && seekPreview != null)) &&
            move != null && isLayoutRequested) return

        anyMoving = false
        var fromBelowMoving = false
        var blurring = false
        var fading = false
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            val holder = getChildViewHolder(child) as InkHolder
            val row = rows.getOrNull(getChildAdapterPosition(child)) ?: continue
            frameWork?.let { it.rows++ }
            val spring = holder.spring?.sample(now)
            if (spring == null || spring.settled) {
                if (spring != null) {
                    holder.spring = null
                    child.translationY = 0f
                }
                holder.enteringFromBelow = false
            } else {
                child.translationY = spring.offset
                anyMoving = true
                if (holder.enteringFromBelow) fromBelowMoving = true
            }
            // The displayed size uses the same spring phase as this row's Y position.
            if (updateHandoffScale(holder, now)) anyMoving = true
            holder.layoutTop = child.top
            render(holder, row, snap = snapAfterHostResume, now = now)
            if (abs(holder.blur - holder.blurTo) > .0001f) blurring = true
            if (holder.wrapperAlphaFrom != holder.wrapperAlphaTo &&
                now < holder.wrapperAlphaAt + holder.wrapperAlphaDurationMs.toLong()) {
                fading = true
            }
        }
        if (BuildConfig.LYRIC_FRAME_PROBE && Build.VERSION.SDK_INT >= 29 && Trace.isEnabled()) {
            Trace.setCounter("LyricKt.probe.childCount", childCount.toLong())
            Trace.setCounter("LyricKt.probe.moving", if (anyMoving) 1L else 0L)
            if (childCount > 0) Trace.setCounter("LyricKt.probe.firstYx100", (getChildAt(0).y * 100).toLong())
        }
        if (rebuildingFromBelow && !fromBelowMoving) rebuildingFromBelow = false
        if (!anyMoving) movingLayoutSpace = null
        if (!isLayoutRequested) {
            snapInk = false
            snapAfterHostResume = false
        }
        refreshScrollBar()
        val timed = engine != null && document?.timing != "None"
        if ((timed && playing && seekPreview == null && snapshot?.isEndOfSong != true) ||
            anyMoving || blurring || fading) scheduleFrame()
    }

    private fun updateFocus(
        engine: LyricTimeline,
        next: LyricTimeline.Snapshot,
        previous: LyricTimeline.Snapshot?,
        now: Long,
        first: Boolean,
        gapChanged: Boolean,
        viewportTarget: Int? = null,
        followBoundary: Boolean = false,
        scrubFraction: Float = 0f,
    ) {
        frameWork?.let { it.focusUpdates++ }
        if (engine.lines.isEmpty()) return
        val gap = showingGap
        // Keep one layout handoff when the dots yield to the next lyric group.
        val inGap = gap != null
        val floor = overlapFocusFloor
        // The timeline can still contain older voices after a viewport-driven move.
        val lyricFocus = viewportTarget ?: floor?.let { minimum ->
            next.highlightedLineIndices.firstOrNull { it >= minimum } ?: minimum
        } ?: next.scrollToIndex
        val resumingFollow = browsing && !resetFocus
        val quietPeriod = browseFollowDelayMs ?: if (followAtLineStart) 0L else 500L
        val nextBoundary = if (followAtLyricEnd) followBoundary || (previous?.activeInterlude != null && next.activeInterlude == null)
            else next.enteredLineIndices.isNotEmpty() ||
            (!followAtLineStart && previous?.activeInterlude != null && next.activeInterlude == null)
        val canResume = resumingFollow && !inGap && !touched && !externalBrowseActive && scrollState == SCROLL_STATE_IDLE &&
            browseFollowDelayElapsed(now, idleSince, quietPeriod) && nextBoundary
        // The browsing window may contain neither lyric. Test the space at the
        // normal anchor before capturing or aligning to the final destination.
        val browsePromotion = next.latestHighlightedIndex?.takeUnless { followAtLineStart }?.takeIf { latest ->
            canResume && latest > lyricFocus &&
                ink.overlapExceedsViewport(lyricFocus, latest, next.expandedBackgroundLineIndices, now)
        }?.let { nextOverlapFocus(next, lyricFocus, it, now) }
        val line = (next.activeInterlude?.nextLineIndex
            ?.takeIf { !followAtLineStart && next.isFocusOnInterlude && !inGap } ?: browsePromotion ?: lyricFocus)
            .coerceIn(0, engine.lines.lastIndex)
        val target = if (inGap) gap.nextLineIndex else adapterPosition(line)
        if (followAtLineStart && resumingFollow && !visible(target)) return
        val id = rows.getOrNull(target)?.id ?: return
        val focusChanged = id != installedFocus
        val interval = if (line > 0) engine.lines[line].entryAt - engine.lines[line - 1].entryAt else null
        val seekingBrowseReturn = canResume && (browsePromotion != null || !visible(target))
        val spring = LyricSpring.scroll(
            resetFocus || next.isTimeJumped || next.activeInterlude != null || seekingBrowseReturn,
            interval,
            next.isEndOfSong,
        )
        // Refresh the AMLL parameters even when the active row does not need to scroll.
        scrollParameters = spring
        if (resumingFollow && !canResume) return
        if (canResume) browsing = false
        val reanchorInterlude = inGap && resetFocus
        // Removing the old dots can move the focused lyric even after focus has left the gap.
        val sameFocus = !focusChanged && !first && !reanchorInterlude
        if (touched && !resetFocus || sameFocus && !gapChanged && !resumingFollow && !(userScrubbing && resetFocus) && !snapAfterHostResume) return
        if (!userScrubbing) onAutomaticFollow?.invoke()
        val previousFocusId = installedFocus
        val previousLine = rows.getOrNull(installedFocusPosition)?.line ?: previous?.scrollToIndex
        val seeking = resetFocus || next.isTimeJumped || seekingBrowseReturn
        val useIntro = first && intro && animate && !touched
        val useMove = animate && !snapAfterHostResume && !userScrubbing && (!first || useIntro)
        // Only an ordinary forward change gets the compact wave. Keep the existing
        // transitions for seeks, returning from browse, and interlude layout changes.
        val handoffInterval = interval?.takeIf {
            smoothLineHandoffs && useMove && playing && focusChanged && previousLine != null &&
                line == previousLine + 1 && !seeking && !resumingFollow && !gapChanged && !inGap &&
                next.activeInterlude == null
        }
        smoothHandoffAt = if (handoffInterval != null) now else -1L
        if (!followAtLineStart && !inGap && (viewportTarget != null || browsePromotion != null || floor != null)) overlapFocusFloor = line
        installedFocus = id
        installedFocusPosition = target
        val targetView = if (first) null else attachedRowAt(target)
        if (userScrubbing) {
            finishMoves()
            val rowHeight = targetView?.height?.takeIf { it > 0 } ?: nominalTimedRowHeight()
            val offset = if (inGap) 0 else ((rowHeight + rowSpacingPx("Line")) * scrubFraction).roundToInt()
            layout.scrollToPositionWithOffset(target, -offset)
            return
        }
        if (useMove) {
            // A distant seek or offscreen browse return may replace the entire laid-out window.
            // Enter from the direction of travel when no old row can supply a measured displacement.
            val fallback = when {
                useIntro -> .8f
                seekingBrowseReturn -> browseReturnFallback(target)
                !next.isTimeJumped -> 0f
                previousLine == null -> 0f
                line > previousLine -> .65f
                line < previousLine -> -.65f
                else -> 0f
            }
            val layoutSpace = if (useIntro) null else {
                val origin = targetView ?: gap?.takeIf { inGap && gapChanged }?.let {
                    findViewHolderForItemId(it.nextLineIndex.toLong())?.itemView
                }
                val delta = origin?.let { it.top - focusTop(it) }
                if (gapChanged && !seeking) {
                    captureLayout(now, delta ?: 0f, interludeSlotPixels())
                } else captureLayout(now, delta)
            }
            move = Move(
                handoffInterval?.let(LyricLineHandoff::scroll) ?: spring,
                !seeking && !sameFocus, fallback,
                restartFromBelow = move?.restartFromBelow == true,
                seeking = seeking && !useIntro, layoutSpace = layoutSpace, handoffIntervalMs = handoffInterval,
                outgoingFocusId = previousFocusId, incomingFocusId = id)
        } else finishMoves()
        if (!gapChanged && targetView != null && alignAttachedFocus(target, targetView, now)) return
        val offset = if (targetView != null && (gapChanged || (pinLastLyricToFocus && line == displayLines.lastIndex))) {
            (focusTop(targetView) - paddingTop).roundToInt()
        } else 0
        layout.scrollToPositionWithOffset(target, offset)
    }

    private fun laterHighlightedLine(current: LyricTimeline.Snapshot): Int? =
        current.latestHighlightedIndex?.takeIf { it > (overlapFocusFloor ?: current.scrollToIndex) }

    private fun updateOverlapFocus(engine: LyricTimeline, current: LyricTimeline.Snapshot, now: Long) {
        val latest = laterHighlightedLine(current) ?: return
        if (showingGap != null || current.isFocusOnInterlude || current.isEndOfSong ||
            browsing || touched || scrollState != SCROLL_STATE_IDLE) return
        val floor = overlapFocusFloor
        val viewportTarget = if (floor != null && floor !in current.highlightedLineIndices) {
            // A touch can defer the normal move to the earliest remaining highlight.
            null
        } else {
            val focus = floor ?: current.scrollToIndex
            // Measure from the installed anchor once its pending scroll or reflow is applied.
            if (focusAdapterPosition() != adapterPosition(focus) || isLayoutRequested || hasPendingAdapterUpdates()) return
            if (!outsideLyricViewport(adapterPosition(latest))) return
            nextOverlapFocus(current, focus, latest, now)
        }
        updateFocus(engine, current, previous = null, now, first = false, gapChanged = false, viewportTarget = viewportTarget)
    }

    private fun nextOverlapFocus(current: LyricTimeline.Snapshot, focus: Int, latest: Int, now: Long): Int {
        val playing = current.playingLineIndices
        val candidates = if (playing.any { it > focus && it <= latest }) playing else current.highlightedLineIndices
        // The timeline's sets are ordered by display index.
        return candidates.firstOrNull { candidate ->
            candidate > focus && candidate < latest &&
                !ink.overlapExceedsViewport(
                    candidate, latest, current.expandedBackgroundLineIndices, now, requireFullLatest = true,
                )
        } ?: latest
    }

    private fun outsideLyricViewport(position: Int): Boolean {
        val bottom = visibleBottom
        if (bottom <= 0f) return false
        val row = attachedRowAt(position)
        if (row != null) return row.isLaidOut && rowOutsideLyricViewport(row.top, row.bottom, bottom)
        val last = layout.getChildAt(layout.childCount - 1) ?: return false
        val lastPosition = getChildAdapterPosition(last)
        return lastPosition != NO_POSITION && position > lastPosition
    }

    private fun rowOutsideLyricViewport(top: Int, bottom: Int, viewportBottom: Float): Boolean =
        // A row taller than the viewport can only be partially visible.
        if (bottom - top > viewportBottom) bottom <= 0 || top >= viewportBottom
        else top < 0 || bottom > viewportBottom

    private fun nominalTimedRowHeight(): Int = typography.timedLineBox(context, theme, lyricFontWeight)
        .heightPx.roundToInt().coerceAtLeast(1)

    private fun updateLastLyricTailAfterLayout() {
        if (!pinLastLyricToFocus || document?.timing == "None") return
        val last = rows.indexOfLast { it.line != null }
        val lastRow = attachedRowAt(last) ?: return
        if (lastRow.height <= 0) return
        val tail = if (last < rows.lastIndex) attachedRowAt(rows.lastIndex) else null
        val block = maxOf(lastRow.height, (tail?.bottom ?: lastRow.bottom) - lastRow.top)
        val offsetFromTop = if (focusCenter != null) lastRow.height / 2 else lastPrimaryOffset(lastRow)
        val tailFromMain = (block - offsetFromTop).coerceAtLeast(1)
        if (measuredLastLyricTailPx == tailFromMain) return
        measuredLastLyricTailPx = tailFromMain
        if (tailReflowPosted) return
        tailReflowPosted = true
        post {
            tailReflowPosted = false
            if (!pinLastLyricToFocus || !isAttachedToWindow) return@post
            val atEnd = !canScrollVertically(1)
            val anchor = browsingAnchorForReflow()
            updateViewport()
            if (atEnd && !touched && !userScrubbing && !externalBrowseActive && move == null && !anyMoving) {
                val finalRow = rows.indexOfLast { it.line != null }
                if (finalRow >= 0) {
                    val finalView = attachedRowAt(finalRow)
                    val offset = if (focusCenter != null)
                        ((finalView?.let(::focusTop) ?: focusTop(nominalTimedRowHeight())) - paddingTop).roundToInt()
                        else -(finalView?.let(::lastPrimaryOffset) ?: 0)
                    layout.scrollToPositionWithOffset(finalRow, offset)
                }
            } else if (anchor != null && !userScrubbing) alignAfterReflow(anchor)
        }
    }

    private fun interludeSlotPixels(): Float {
        if (typography.alignInterludeToLyricLine) {
            return typography.timedLineBox(context, theme, lyricFontWeight).heightPx +
                rowSpacingPx(document?.timing ?: "Line")
        }
        val metrics = resources.displayMetrics
        val fontPx = typography.timedMainTextPx(metrics)
        val viewportHeight = rootView.height.takeIf { it > 0 } ?: metrics.heightPixels
        return interludeSlotHeight(fontPx, viewportHeight.toFloat())
    }

    private fun rowSpacingPx(timing: String): Int {
        val spacing = typography.lineSpacingDp ?: if (timing == "None") 14f else 20f
        return dp((spacing + typography.lineSpacingOffsetDp).coerceAtLeast(0f))
    }

    private fun lastPrimaryOffset(view: View): Int = if (pinLastLyricToFocus && focusCenter == null) {
        (view as? LyricInkView)?.primaryLyricOffsetPx() ?: 0
    } else 0

    private fun focusTop(view: View): Float {
        val isLastLyric = (getChildViewHolder(view) as? InkHolder)?.boundId == displayLines.lastIndex.toLong()
        return focusTop(view.height) - if (isLastLyric) lastPrimaryOffset(view) else 0
    }

    private fun focusTop(rowHeight: Int): Float = focusCenter
        ?.let { it.coerceIn(0f, height.toFloat()) - rowHeight * .5f }
        ?: paddingTop.toFloat()

    private fun motionLayoutSpace(move: Move, viewportHeight: Int): MotionLayoutSpace? =
        move.layoutSpace ?: if (move.fallbackOffset != 0f || move.seeking) {
            // A newly attached view learns its viewport height during layout.
            motionLayoutSpace(move.fallbackOffset * viewportHeight)
        } else null

    private fun motionLayoutSpace(above: Float, below: Float = -above): MotionLayoutSpace {
        val overshoot = dp(12f)
        return MotionLayoutSpace(overshoot + ceil(above.coerceAtLeast(0f)).toInt(),
            overshoot + ceil(below.coerceAtLeast(0f)).toInt())
    }

    private fun alignAttachedFocus(target: Int, view: View, now: Long): Boolean {
        return traced("LyricKt.focus.scroll") {
            if (hasPendingAdapterUpdates() || isLayoutRequested || move?.restartFromBelow == true) return false
            if (!isInViewport(view, bottom = visibleBottom)) return false
            // A cut or tap with a measured target can reuse the existing layout window.
            // Start the normal spring from the positions captured before scrolling.
            val delta = (view.top - focusTop(view)).roundToInt()
            if (delta != 0) {
                scrollBy(0, delta)
                if (layout.findViewByPosition(target) !== view || abs(view.top - focusTop(view)) > 1f) return false
            }
            move?.let { startMove(it, now) }
            return true
        }
    }

    private fun attachedRowAt(position: Int): View? {
        val row = rows.getOrNull(position) ?: return null
        // LayoutManager positions refer to the previous rows until it applies the adapter edit.
        return if (hasPendingAdapterUpdates()) findViewHolderForItemId(row.id)?.itemView
        else layout.findViewByPosition(position)
    }

    private fun visible(adapterPosition: Int): Boolean {
        val child = attachedRowAt(adapterPosition) ?: return false
        return isInViewport(child, bottom = visibleBottom)
    }

    private fun browseReturnFallback(target: Int): Float {
        var first = Int.MAX_VALUE
        var last = Int.MIN_VALUE
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (!isInViewport(child, bottom = visibleBottom)) continue
            val pos = getChildAdapterPosition(child)
            if (pos == NO_POSITION) continue
            if (pos < first) first = pos
            if (pos > last) last = pos
        }
        if (first == Int.MAX_VALUE) {
            for (i in 0 until childCount) {
                val pos = getChildAdapterPosition(getChildAt(i))
                if (pos == NO_POSITION) continue
                if (pos < first) first = pos
                if (pos > last) last = pos
            }
        }
        return when {
            first == Int.MAX_VALUE -> 0f
            target > last -> .65f
            target < first -> -.65f
            else -> 0f
        }
    }

    private fun focusAdapterPosition(): Int = installedFocusPosition

    private fun alignFocusAfterResize() {
        if (browsing || touched) return
        val target = focusAdapterPosition()
        if (target == NO_POSITION) return
        val measured = attachedRowAt(target)
        val offset = measured?.let { (focusTop(it) - paddingTop).roundToInt() } ?: 0
        layout.scrollToPositionWithOffset(target, offset)
    }

    private fun prepareInkResize() {
        if (!isLaidOut || isComputingLayout || !animate || touched || browsing || move != null) return
        captureLayout(SystemClock.uptimeMillis())
        move = Move(scrollParameters, false)
    }

    private fun captureLayout(
        now: Long,
        scrollDelta: Float? = null,
        slotChange: Float = 0f,
    ): MotionLayoutSpace? {
        // A second request can arrive before RecyclerView consumes the pending scroll.
        // Keep the already captured trajectory and velocity in that case.
        val reuseCapture = move != null && captured.size() > 0
        if (reuseCapture && scrollDelta == null) return null
        if (!reuseCapture) captured.clear()
        var above = scrollDelta ?: 0f
        var below = -above
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            val holder = getChildViewHolder(child) as InkHolder
            val oldTop = if (reuseCapture) captured[holder.itemId]?.top ?: child.y else {
                val current = holder.spring?.sample(now)
                val top = child.top + (current?.offset ?: child.translationY)
                val scale = holder.handoffScale?.sample(now)?.scale
                    ?: (child as? LyricInkView)?.lineScaleAt(now)
                captured.put(holder.itemId, RowPosition(top, current?.velocity ?: 0f, scale))
                top
            }
            if (scrollDelta != null) {
                // Keep the old on-screen pose and the destination in the laid-out window.
                val displacement = oldTop - child.top + scrollDelta
                above = maxOf(above, displacement)
                below = maxOf(below, -displacement)
            }
        }
        return scrollDelta?.let { motionLayoutSpace(above + slotChange, below + slotChange) }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        traced("LyricKt.layout") { onLayoutBody(changed, l, t, r, b) }
    }

    private fun onLayoutBody(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        frameWork?.let { it.layoutPasses++ }
        super.onLayout(changed, l, t, r, b)
        updateLastLyricTailAfterLayout()
        scheduleInkPreparation()
        scheduleEnteringInk()
        val center = focusCenter
        if (center != null && !browsing && !touched && scrollState == SCROLL_STATE_IDLE) {
            val focused = attachedRowAt(focusAdapterPosition())
            if (focused != null) {
                // XBG can change the measured group height on subsequent layouts.
                val delta = focused.top - focusTop(focused)
                if (delta.roundToInt() != 0) scrollBy(0, delta.roundToInt())
            }
        }
        val now = SystemClock.uptimeMillis()
        val pending = move
        if (pending == null) {
            if (snapAfterHostResume) {
                // A distant rebase can replace the whole visible row window in layout.
                // Commit the fresh emphasis/blur before displaying that window.
                for (i in 0 until childCount) {
                    val child = getChildAt(i)
                    val row = rows.getOrNull(getChildAdapterPosition(child)) ?: continue
                    render(getChildViewHolder(child) as InkHolder, row, snap = true, now = now)
                }
                snapInk = false
                snapAfterHostResume = false
            }
            rebaseActiveSprings(now)
            // Reflow can push an overlap out of view even when the media time is unchanged.
            // Run the focus check after this layout so it can safely request another one.
            if (snapshot?.let { laterHighlightedLine(it) } != null) scheduleFrame()
            return
        }
        startMove(pending, now)
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            val row = rows.getOrNull(getChildAdapterPosition(child)) ?: continue
            render(getChildViewHolder(child) as InkHolder, row, snap = false, now = now)
        }
        scheduleFrame()
    }

    private fun startMove(pending: Move, now: Long) {
        traced("LyricKt.seek.springs") { startMoveBody(pending, now) }
    }

    private fun startMoveBody(pending: Move, now: Long) {
        move = null
        scrollParameters = pending.parameters
        if (!animate || touched || (browsing && !pending.restartFromBelow && !pending.annotationReflow) ||
            ((pending.restartFromBelow || pending.annotationReflow) && scrollState != SCROLL_STATE_IDLE)) {
            finishMoves()
            return
        }
        anyMoving = false
        movingLayoutSpace = motionLayoutSpace(pending, height)
        if (pending.restartFromBelow) {
            // AMLL rebuilds every lyric group at twice the viewport height, then lets the
            // seek spring move each row to its measured target in one simultaneous pass.
            val absoluteStart = 2f * maxOf(height, rootView.height).toFloat()
            rebuildingFromBelow = true
            for (i in 0 until childCount) {
                val child = getChildAt(i)
                val holder = getChildViewHolder(child) as InkHolder
                if (child is LyricInterludeView) {
                    snapInterludePosition(child, holder, now)
                    continue
                }
                clearHandoffScale(holder)
                val offset = absoluteStart - child.top
                val spring = LyricSpring(offset, 0f, now, pending.parameters)
                holder.spring = spring
                holder.layoutTop = child.top
                holder.staggerUntil = now
                holder.enteringFromBelow = true
                child.translationY = offset
                anyMoving = true
            }
            captured.clear()
            return
        }
        rebuildingFromBelow = false
        var delay = 0.0
        var baseDelay = 50.0
        val focus = focusAdapterPosition()
        val staggerFocus = if (rows.getOrNull(focus)?.gap != null) focus - 1 else focus
        val outgoingRow = if (pending.handoffIntervalMs != null) {
            // During a smooth handoff the outgoing stable ID is its lyric index.
            val position = adapterPosition(pending.outgoingFocusId.toInt())
            if (rows.getOrNull(position)?.id == pending.outgoingFocusId) position else staggerFocus - 1
        } else staggerFocus
        val layoutShifts = ArrayList<Float>(childCount)
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            val itemId = getChildViewHolder(child).itemId
            val source = captured[itemId] ?: continue
            layoutShifts += source.top - child.top
        }
        layoutShifts.sort()
        val commonOffset = if (layoutShifts.isEmpty()) height * pending.fallbackOffset
            else layoutShifts[layoutShifts.lastIndex / 2]
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            val holder = getChildViewHolder(child) as InkHolder
            val old = captured[holder.itemId]
            if (child is LyricInterludeView && (old == null || pending.seeking)) {
                snapInterludePosition(child, holder, now)
                continue
            }
            val offset = if (old == null) commonOffset else old.top - child.top
            val velocity = old?.velocity ?: 0f
            // AMLL queues the stagger on every visible row, including one whose previous
            // target has not settled yet. The old trajectory continues until the queue opens.
            val stagger = when {
                !pending.stagger -> 0
                pending.handoffIntervalMs != null -> LyricLineHandoff.delayMs(
                    getChildAdapterPosition(child) - outgoingRow, pending.handoffIntervalMs)
                else -> delay.roundToInt()
            }
            val rowParameters = pending.handoffIntervalMs?.let {
                LyricLineHandoff.scrollForRow(it, getChildAdapterPosition(child) - outgoingRow)
            } ?: pending.parameters
            val previous = holder.spring
            val previousTop = holder.layoutTop
            val runningPrevious = previous.takeIf { previousTop != Int.MIN_VALUE }
            val spring: LyricSpringTrajectory = if (stagger > 0 && runningPrevious != null) {
                DeferredLyricSpring(runningPrevious.runningAt(now), (previousTop - child.top).toFloat(),
                    now + stagger, rowParameters)
            } else {
                val sampledPrevious = runningPrevious?.sample(now)
                val initialOffset = sampledPrevious?.let {
                    it.offset + (previousTop - child.top).toFloat()
                } ?: offset
                val initialVelocity = sampledPrevious?.velocity ?: velocity
                LyricSpring(initialOffset, initialVelocity, now + stagger, rowParameters)
            }
            holder.staggerUntil = now + stagger
            holder.enteringFromBelow = false
            val initial = spring.sample(now)
            child.translationY = initial.offset
            holder.spring = if (initial.settled) null else spring
            if (holder.spring == null) child.translationY = 0f
            else anyMoving = true
            if (child is LyricInkView && pending.handoffIntervalMs != null) {
                val targetScale = when (holder.itemId) {
                    pending.incomingFocusId -> 1f
                    pending.outgoingFocusId -> {
                        // A viewport move does not demote a voice still being sung.
                        val index = rows.getOrNull(getChildAdapterPosition(child))?.line
                        val lyricTime = snapshot?.currentTime
                        val stillSinging = sweepOverlappingLyrics && document?.timing == "Word" &&
                            index != null && lyricTime != null && index in snapshot?.playingLineIndices.orEmpty() &&
                            timeline?.lines?.getOrNull(index)?.singsInGroupAt(lyricTime) == true
                        if (stillSinging) 1f else LyricMotion.normalScale
                    }
                    else -> holder.handoffScale?.target
                }
                if (targetScale != null) {
                    val fromScale = old?.scale ?: if (holder.itemId == pending.incomingFocusId)
                        LyricMotion.normalScale else child.lineScaleAt(now)
                    holder.handoffScale = LyricHandoffScale.forRow(
                        fromScale, targetScale, spring, now + stagger, rowParameters)
                    if (updateHandoffScale(holder, now)) anyMoving = true
                }
            } else clearHandoffScale(holder)
            holder.layoutTop = child.top
            if (child !is LyricInterludeView && child.bottom >= 0) {
                delay += baseDelay
                if (getChildAdapterPosition(child) >= staggerFocus) baseDelay /= 1.05
            }
        }
        captured.clear()
    }

    private fun updateHandoffScale(holder: InkHolder, now: Long): Boolean {
        val pose = holder.handoffScale ?: return false
        val frame = pose.sample(now)
        if (frame.settled) {
            clearHandoffScale(holder)
            return false
        }
        (holder.itemView as LyricInkView).setHandoffLineScale(frame.scale)
        return true
    }

    private fun clearHandoffScale(holder: InkHolder) {
        val pose = holder.handoffScale ?: return
        holder.handoffScale = null
        (holder.itemView as? LyricInkView)?.setHandoffLineScale(null, pose.target)
    }

    private fun snapInterludePosition(view: View, holder: InkHolder, now: Long) {
        // AMLL keeps the dots in a separate box. A restarted performance has
        // a fresh vertical origin even when ordinary lyric groups spring in.
        holder.spring = null
        holder.layoutTop = view.top
        holder.staggerUntil = now
        holder.enteringFromBelow = false
        view.translationY = 0f
    }

    /**
     * RecyclerView may lay out again for a second measured row, annotation growth, or
     * center alignment after a focus move. Preserve the already visible trajectory when
     * the parent moves that row, instead of restarting it from the new base position.
     */
    private fun rebaseActiveSprings(now: Long) {
        if (!animate || touched || browsing) return
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            val holder = getChildViewHolder(child) as InkHolder
            if (holder.layoutTop == Int.MIN_VALUE) {
                holder.layoutTop = child.top
                continue
            }
            if (holder.layoutTop == child.top) continue
            val spring = holder.spring
            if (spring == null) {
                holder.layoutTop = child.top
                continue
            }
            val rebased = spring.rebase((holder.layoutTop - child.top).toFloat(), now)
            val current = rebased.sample(now)
            holder.spring = rebased.takeUnless { current.settled }
            child.translationY = if (current.settled) 0f else current.offset
            holder.layoutTop = child.top
        }
    }

    private fun finishMoves() {
        smoothHandoffAt = -1L
        move = null
        anyMoving = false
        movingLayoutSpace = null
        rebuildingFromBelow = false
        captured.clear()
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            (getChildViewHolder(child) as InkHolder).apply {
                clearHandoffScale(this)
                spring = null
                staggerUntil = 0L
                enteringFromBelow = false
            }
            child.translationY = 0f
        }
    }

    /** A modal takes the touch stream before the held row necessarily receives UP.
     * Keep the selected row fixed during the slide and clear its hold on return. */
    /** Detached, transparent row ink. No screen/background pixels are copied. */
    data class LyricShareVisual(
        val bounds: android.graphics.RectF,
        val held: android.graphics.Bitmap?,

    )

    fun beginLyricShareFocus(index: Int): LyricShareVisual? {
        val row = findViewHolderForItemId(index.toLong())?.itemView as? LyricInkView
        if (browsingBeforeShare == null) browsingBeforeShare = browsing
        sharedLyricRowId = index.toLong()
        setExternalBrowseActive(true)
        if (row == null || row.width <= 0 || row.height <= 0) return null
        val location = IntArray(2)
        row.getLocationOnScreen(location)
        val inset = ((theme.centeredRowHighlightInsetDp ?: 16f) *
            resources.displayMetrics.density).roundToInt().coerceIn(0, (row.width - 1) / 2)
        val bounds = android.graphics.RectF((location[0] + inset).toFloat(), location[1].toFloat(),
            (location[0] + row.width - inset).toFloat(), (location[1] + row.height).toFloat())
        fun capture(held: Boolean): android.graphics.Bitmap? = runCatching {
            row.setHeldLyricFocus(held)
            android.graphics.Bitmap.createBitmap(row.width - 2 * inset, row.height,
                android.graphics.Bitmap.Config.ARGB_8888).also { bitmap ->
                val canvas = android.graphics.Canvas(bitmap)
                canvas.translate(-inset.toFloat(), 0f)
                row.draw(canvas)
            }
        }.getOrNull()

        val held = capture(true)
        row.setHeldLyricFocus(true)
        return LyricShareVisual(bounds, held)
    }

    fun setLyricShareSourceHidden(hidden: Boolean) {
        if (!hidden && browsingBeforeShare != null) {
            heldLyricId = NO_ID
            (findViewHolderForItemId(sharedLyricRowId)?.itemView as? LyricInkView)?.setHeldLyricFocus(false)
        }
        if (hideSharedLyricRow == hidden) return
        hideSharedLyricRow = hidden
        (findViewHolderForItemId(sharedLyricRowId)?.itemView as? LyricInkView)?.setShareSourceHidden(hidden)
        scheduleFrame()
    }

    fun endLyricShareFocus() {
        val wasBrowsing = browsingBeforeShare ?: return
        // Clear the press state before restoring the real row. Otherwise its
        // transient rounded highlight survives the dialog for one extra frame.
        heldLyricId = NO_ID
        (findViewHolderForItemId(sharedLyricRowId)?.itemView as? LyricInkView)?.setHeldLyricFocus(false)
        setLyricShareSourceHidden(false)
        sharedLyricRowId = NO_ID
        browsingBeforeShare = null
        touched = false
        externalBrowseActive = false
        browsing = wasBrowsing
        updateIdle()
    }

    /** Holds off automatic viewport movement while a host scrollbar is being dragged. */
    fun setExternalBrowseActive(active: Boolean) {
        if (externalBrowseActive == active) return
        externalBrowseActive = active
        if (active) {
            browsing = true
            stopScroll()
            finishMoves()
        }
        updateIdle()
    }

    private fun updateIdle() {
        val idle = !touched && !externalBrowseActive && scrollState == SCROLL_STATE_IDLE
        idleSince = if (idle) SystemClock.uptimeMillis() else Long.MIN_VALUE
        refreshScrollBar()
        scheduleFrame()
    }

    private fun refreshScrollBar() {
        if (scrollState == SCROLL_STATE_IDLE) {
            val enabled = !followAtLineStart && browsing && document?.timing != "None" && !visible(focusAdapterPosition())
            if (enabled != isVerticalScrollBarEnabled) isVerticalScrollBarEnabled = enabled
        }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> touched = true
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                touched = false
                heldLyricId = NO_ID
            }
        }
        val handled = if (event.actionMasked == MotionEvent.ACTION_UP) {
            traced("LyricKt.touch.up") { super.dispatchTouchEvent(event) }
        } else super.dispatchTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_DOWN && !handled) touched = false
        if (event.actionMasked == MotionEvent.ACTION_DOWN || event.actionMasked == MotionEvent.ACTION_UP ||
            event.actionMasked == MotionEvent.ACTION_CANCEL) updateIdle()
        return handled
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        prepareMissingBreaks()
        animate = !lightweightMode && ValueAnimator.areAnimatorsEnabled()
        if (clickPreviewDeadline != 0L) {
            postDelayed(expireClickPreview, (clickPreviewDeadline - SystemClock.uptimeMillis()).coerceAtLeast(0L))
        }
        scheduleFrame()
    }

    override fun onDetachedFromWindow() {
        if (Build.VERSION.SDK_INT >= 29) viewportInkLayer?.discardDisplayList()
        viewportInkLayer = null
        removeCallbacks(animateFrame)
        removeCallbacks(expireClickPreview)
        removeCallbacks(prepareInkRows)
        cancelEnteringInk()
        inkPreparation?.cancel()
        inkPreparation = null
        preparedInk.clear()
        wholeSongLayout = null
        framePosted = false
        touched = false
        gapDismissal = null
        finishMoves()
        breakJob?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val anchor = browsingAnchorForReflow()
        updateViewport()
        alignAfterReflow(anchor)
    }

    private fun updateViewport() {
        if (height <= 0 || width <= 0) return
        val timed = document?.timing != "None"
        val horizontal = timed && focusCenter != null
        val nextTopFadeEnd = (hostTopFadePx ?: if (horizontal) 0f else height * .1f)
            .coerceIn(0f, height.toFloat())
        val topPadding = topInsetPx?.coerceIn(0, height) ?: when {
            timed -> (focusCenter ?: nextTopFadeEnd).coerceIn(0f, height.toFloat()).roundToInt()
            applyViewportFade -> maxOf(dp(24f), ceil(nextTopFadeEnd).toInt())
            else -> dp(24f)
        }
        val bottomPadding = if (timed && pinLastLyricToFocus) {
            val nominalTail = if (focusCenter != null) nominalTimedRowHeight() / 2 else nominalTimedRowHeight()
            lyricTailPadding(height, topPadding, measuredLastLyricTailPx ?: nominalTail)
        } else hostEndPaddingPx ?: if (timed) (height - topPadding - 1).coerceAtLeast(0)
            else (height - visibleBottom).roundToInt() + dp(32f)
        var invalidate = false
        if (paddingTop != topPadding || paddingBottom != bottomPadding) {
            setPadding(0, topPadding, 0, bottomPadding)
            invalidate = true
        }
        val nextHorizontalFadeWidth = if (horizontal && hostHorizontalFadeEnabled) width * .05f else 0f
        if (topFadeEnd != nextTopFadeEnd || horizontalFadeWidth != nextHorizontalFadeWidth) {
            topFadeEnd = nextTopFadeEnd
            horizontalFadeWidth = nextHorizontalFadeWidth
            invalidate = true
        }
        if (applyViewportFade && (viewportShaderWidth != width || viewportShaderHeight != height ||
                viewportShaderFadeEnd != nextTopFadeEnd)) {
            viewportShaderWidth = width
            viewportShaderHeight = height
            viewportShaderFadeEnd = nextTopFadeEnd
            frameWork?.let { it.viewportShaderBuilds++ }
            verticalFade.shader = LinearGradient(0f, 0f, 0f, nextTopFadeEnd.coerceAtLeast(1f),
                Color.TRANSPARENT, Color.BLACK, Shader.TileMode.CLAMP)
            horizontalFade.shader = LinearGradient(0f, 0f, width.toFloat(), 0f,
                intArrayOf(Color.TRANSPARENT, Color.BLACK, Color.BLACK, Color.TRANSPARENT),
                floatArrayOf(0f, .05f, .95f, 1f), Shader.TileMode.CLAMP)
            invalidate = true
        }
        if (invalidate) invalidate()
    }

    var awaitingFirstVisibleInk: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            if (value) cancelEnteringInk() else scheduleEnteringInk()
            invalidate()
        }

    /** Called after the first native layout, before the host starts the entrance fade. */
    suspend fun warmAttachedLyricInk() {
        if (document?.timing != "Word") return
        val tasks = ArrayList<(LyricGlyphInk.ColdInkBudget) -> Unit>()
        val bottom = visibleBottom + dp(96f)
        for (index in 0 until childCount) {
            val row = getChildAt(index) as? LyricInkView ?: continue
            if (row.y + row.height > -dp(48f) && row.y < bottom) row.collectColdInkTasks(tasks)
        }
        if (tasks.isEmpty()) return
        withContext(inkPreparationDispatcher) {
            traced("LyricKt.visibleGlyphPrewarm") {
                val budget = LyricGlyphInk.ColdInkBudget()
                for (task in tasks) {
                    ensureActive()
                    task(budget)
                }
            }
        }
    }

    /** Records the real laid-out viewport without displaying it or allocating a pixel buffer. */
    fun recordFirstLyricViewport() {
        if (Build.VERSION.SDK_INT < 29 || !isHardwareAccelerated ||
            !isAttachedToWindow || width <= 0 || height <= 0 || childCount == 0) return
        traced("LyricKt.hiddenViewportRecord") {
            val node = RenderNode("LyricKt.hiddenFirstViewport")
            node.setPosition(0, 0, width, height)
            val canvas = node.beginRecording()
            try {
                drawLyricViewport(canvas)
            } finally {
                node.endRecording()
            }
            node.discardDisplayList()
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        if (awaitingFirstVisibleInk) return
        drawLyricViewport(canvas)
    }

    private fun drawLyricViewport(canvas: Canvas) {
        traced("LyricKt.composite") {
            val bottom = visibleBottom
            if (bottom <= 0f) return@traced
            val clip = canvas.save()
            canvas.clipRect(0f, 0f, width.toFloat(), bottom)
            dispatchDrawBody(canvas, bottom)
            canvas.restoreToCount(clip)
        }
    }

    private fun dispatchDrawBody(canvas: Canvas, bottom: Float) {
        val bottomFadeStart = (bottom - hostBottomFadePx).coerceAtLeast(0f)
        if ((verticalFade.shader == null && bottomFadeStart == bottom) ||
            !fadeOverlapsVisibleContent(bottom, bottomFadeStart)) {
            drawRowsAndDots(canvas)
            return
        }
        if (preferNarrowHostFadeLayers && Build.VERSION.SDK_INT >= 29 &&
            canvas.isHardwareAccelerated && horizontalFadeWidth == 0f &&
            drawNarrowHostFadeLayers(canvas, bottom, bottomFadeStart)) return
        frameWork?.let { it.fadeLayers++ }
        val layer = canvas.saveLayer(0f, 0f, width.toFloat(), bottom, null)
        drawRowsAndDots(canvas)
        if (verticalFade.shader != null) {
            if (horizontalFadeWidth > 0f) {
                canvas.drawRect(0f, 0f, horizontalFadeWidth, bottom, horizontalFade)
                canvas.drawRect(width - horizontalFadeWidth, 0f, width.toFloat(), bottom, horizontalFade)
            }
            if (topFadeEnd > 0f) canvas.drawRect(0f, 0f, width.toFloat(), topFadeEnd, verticalFade)
        }
        if (bottomFadeStart < bottom) {
            // Transform the drawing coordinates, not the shader: the same
            // native gradient covers the exact moving endpoints of the fade.
            val mask = canvas.save()
            canvas.translate(0f, bottomFadeStart)
            canvas.scale(1f, bottom - bottomFadeStart)
            canvas.drawRect(0f, 0f, width.toFloat(), 1f, bottomFade)
            canvas.restoreToCount(mask)
        }
        canvas.restoreToCount(layer)
    }

    @androidx.annotation.RequiresApi(29)
    private fun drawNarrowHostFadeLayers(canvas: Canvas, bottom: Float, fadeStart: Float): Boolean {
        // Use pixel-aligned joins outside the gradients. The center is already
        // opaque in the mask; only the two shallow strips need GPU isolation.
        val topEnd = if (verticalFade.shader != null) ceil(topFadeEnd).coerceAtMost(bottom) else 0f
        val bottomStart = kotlin.math.floor(fadeStart)
        if (bottomStart - topEnd < bottom * .40f) return false
        val right = width.toFloat()
        val node = viewportInkLayer ?: RenderNode("LyricKt.viewportInk").also { viewportInkLayer = it }
        node.setPosition(0, 0, width, height)
        val recording = node.beginRecording()
        try {
            // Record only the exposed ink, not attached rows hidden behind the
            // transport panel. The final viewport already uses this exact clip.
            recording.clipRect(0f, 0f, width.toFloat(), bottom)
            drawRowsAndDots(recording)
        } finally {
            node.endRecording()
        }

        if (topEnd > 0f) {
            frameWork?.let { it.fadeLayers++ }
            val clip = canvas.save()
            canvas.clipRect(0f, 0f, right, topEnd)
            val layer = canvas.saveLayer(0f, 0f, right, topEnd, null)
            canvas.drawRenderNode(node)
            canvas.drawRect(0f, 0f, right, topFadeEnd, verticalFade)
            canvas.restoreToCount(layer)
            canvas.restoreToCount(clip)
        }
        val middle = canvas.save()
        canvas.clipRect(0f, topEnd, right, if (fadeStart < bottom) bottomStart else bottom)
        canvas.drawRenderNode(node)
        canvas.restoreToCount(middle)
        if (fadeStart < bottom) {
            frameWork?.let { it.fadeLayers++ }
            val clip = canvas.save()
            canvas.clipRect(0f, bottomStart, right, bottom)
            val layer = canvas.saveLayer(0f, bottomStart, right, bottom, null)
            canvas.drawRenderNode(node)
            val mask = canvas.save()
            canvas.translate(0f, fadeStart)
            canvas.scale(1f, bottom - fadeStart)
            canvas.drawRect(0f, 0f, right, 1f, bottomFade)
            canvas.restoreToCount(mask)
            canvas.restoreToCount(layer)
            canvas.restoreToCount(clip)
        }
        return true
    }

    private fun drawRowsAndDots(canvas: Canvas) {
        if (hostEdgeDrawingOffsetPx == 0f) {
            drawRowsAndDotsUnshifted(canvas)
            return
        }
        val shifted = canvas.save()
        try {
            canvas.translate(0f, hostEdgeDrawingOffsetPx)
            drawRowsAndDotsUnshifted(canvas)
        } finally {
            canvas.restoreToCount(shifted)
        }
    }

    private fun drawRowsAndDotsUnshifted(canvas: Canvas) {
        super.dispatchDraw(canvas)
        val dismissal = gapDismissal ?: return
        val opacity = if (presentationPlaying && animate) interludeDismissalAlpha(SystemClock.uptimeMillis() - dismissal.startedAt)
            else 0f
        if (opacity <= 0f) {
            gapDismissal = null
            return
        }
        dismissal.dots.draw(canvas, dismissal.top, opacity)
        postInvalidateOnAnimation()
    }

    internal fun fadeOverlapsVisibleContentForTest(): Boolean =
        fadeOverlapsVisibleContent(visibleBottom, (visibleBottom - hostBottomFadePx).coerceAtLeast(0f))

    private fun fadeOverlapsVisibleContent(clipBottom: Float, bottomFadeStart: Float): Boolean {
        val hasBottomFade = bottomFadeStart < clipBottom
        val dismissal = gapDismissal
        if (dismissal != null && dismissal.bottom + hostEdgeDrawingOffsetPx > 0f &&
            dismissal.top + hostEdgeDrawingOffsetPx < clipBottom &&
            (horizontalFadeWidth > 0f || dismissal.top + hostEdgeDrawingOffsetPx < topFadeEnd ||
                (hasBottomFade && dismissal.bottom + hostEdgeDrawingOffsetPx > bottomFadeStart))) return true
        if (childCount == 0) return false
        // The RecyclerView scrollbar is part of the masked layer while it is shown.
        if (isVerticalScrollBarEnabled) return true
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            val outset = (child as? LyricInkView)?.drawingOutsetPx ?: 0
            val top = child.top + child.translationY + hostEdgeDrawingOffsetPx - outset
            val bottom = child.bottom + child.translationY + hostEdgeDrawingOffsetPx + outset
            if (bottom <= 0f || top >= clipBottom) continue
            if (hasBottomFade && bottom > bottomFadeStart) return true
            if (top < topFadeEnd) return true
            if (horizontalFadeWidth > 0f &&
                (child.left < horizontalFadeWidth || child.right > width - horizontalFadeWidth)) return true
        }
        return false
    }

    private fun render(holder: InkHolder, row: Row, snap: Boolean, now: Long, positioned: Boolean = true) {
        val lyricTime = snapshot?.currentTime ?: 0L
        val dots = holder.itemView as? LyricInterludeView
        if (dots != null) {
            val gap = checkNotNull(row.gap)
            val nextLineDuet = displayLines.getOrNull(gap.nextLineIndex)?.duetRightAligned == true
            dots.present(gap, lyricTime, !animate, nextLineDuet, seekAnchorMs = gapSeekAnchor,
                playing = presentationPlaying, presentationClock = gapEntranceClock)
            return
        }
        val view = holder.itemView as LyricInkView
        view.setShareSourceHidden(hideSharedLyricRow && row.id == sharedLyricRowId)
        val current = snapshot
        val line = row.line
        val floor = overlapFocusFloor
        // Intervening lines can finish their sweep behind the focus until they stop playing.
        val activeLine = line?.takeIf {
            floor == null || it >= floor ||
                (current != null && it > current.scrollToIndex && it in current.playingLineIndices)
        }
        val held = row.id == heldLyricId && heldLyricId != NO_ID
        val isCurrent = line != null && if (followAtLyricEnd) line == playbackFocusLine else row.id == installedFocus
        val permitsConcurrentInk = sweepOverlappingLyrics && document?.timing == "Word"
        // Word timing may enter the visual group early; never use that lead-in to start a second voice.
        val liveVoice = if (permitsConcurrentInk && line != null && current != null && line in current.playingLineIndices)
            timeline?.lines?.getOrNull(line)?.takeIf { it.singsInGroupAt(lyricTime) } else null
        val concurrentMain = liveVoice?.singsMainAt(lyricTime) == true
        val concurrentBacking = liveVoice?.hasBackground == true
        val scaleFocus = held || isCurrent || concurrentMain || concurrentBacking
        val emphasized = if (onlyEmphasizeCurrentLyric) held || isCurrent || concurrentMain
            else held || (activeLine != null && current != null && activeLine in current.highlightedLineIndices)
        view.setHeldLyricFocus(held)
        val tail = !onlyEmphasizeCurrentLyric && activeLine != null && current != null && activeLine in current.sweepTailLineIndices
        val background = concurrentBacking || ((!onlyEmphasizeCurrentLyric || isCurrent || held) &&
            activeLine != null && current != null && activeLine in current.expandedBackgroundLineIndices)
        val foregroundActive = emphasized || tail
        val latest = current?.latestHighlightedIndex
        val inActiveRange = !onlyEmphasizeCurrentLyric && line != null && current != null && latest != null &&
            line >= (floor ?: current.scrollToIndex) && line < latest
        val tapHighlight = showTapSeekHighlight && row.id == tappedLyricId &&
            now - tappedLyricAt in 0 until LYRIC_SEEK_HIGHLIGHT_MS
        if (showTapSeekHighlight) view.setSeekHighlight(if (tapHighlight) tappedLyricAt else -1L)
        val previewFocus = positioned && foregroundActive && isCurrent &&
            (tapHighlight || (clickPreviewDeadline != 0L && seekPreview != null))
        val pressFocus = positioned && held
        if (previewFocus || pressFocus) {
            // A clicked line is the selected target, so show it sharp before
            // starting its ink. Releasing its old distance blur on a timer would
            // allocate a blurred, expanded layer as soon as its glow starts.
            updateBlur(holder, row, current, visuallyActive = true, inViewport = true, now = now, snap = true)
        }
        val reduced = !animate
        val mediaActive = foregroundActive || background
        val inkTime = if (document?.timing == "Word") {
            (position - lyricOffsetMs + wordLeadMs).coerceAtLeast(0L)
        } else lyricTime
        val mediaPositionChanged = view.position != inkTime
        // A seek can make the player briefly report buffering. Keep the visual play
        // intent from the click so unrelated rows do not retarget their scale in both
        // directions while the media cursor is intentionally held at the preview.
        val presentationPlaying = this.presentationPlaying
        view.reduceMotion = reduced
        val deferBackingSlide = move?.stagger == true && line != null &&
            timeline?.lines?.getOrNull(line)?.hasBackground == true
        val presentationBits = (if (emphasized) PRESENTATION_EMPHASIZED else 0) or
            (if (tail) PRESENTATION_TAIL else 0) or
            (if (background) PRESENTATION_BACKGROUND else 0) or
            (if (reduced) PRESENTATION_REDUCED_MOTION else 0) or
            (if (presentationPlaying) PRESENTATION_PLAYING else 0) or
            (if (deferBackingSlide) PRESENTATION_DEFER_BACKGROUND_SLIDE else 0) or
            (if (inActiveRange) PRESENTATION_ACTIVE_RANGE else 0) or
            (if (permitsConcurrentInk && scaleFocus) PRESENTATION_SCALE_FOCUS else 0) or
            (if (concurrentBacking) PRESENTATION_CONCURRENT_BACKING else 0)
        val dropEmphasis = onlyEmphasizeCurrentLyric && holder.presentationBits >= 0 &&
            (holder.presentationBits and PRESENTATION_EMPHASIZED) != 0 && !emphasized
        val smoothHandoff = isSmoothHandoff(now)
        val presentationChanged = holder.presentationBits != presentationBits
        if (snap || presentationChanged) {
            frameWork?.let { it.presentationCommits++ }
            holder.presentationBits = presentationBits
            view.setLinePresentation(emphasized, snap || reduced || (dropEmphasis && !smoothHandoff), now,
                mainTail = tail, backgroundExpanded = background,
                animationDelayMs = (holder.staggerUntil - now).coerceAtLeast(0L),
                deferBackingSlide = deferBackingSlide,
                backingSpring = scrollParameters,
                playing = presentationPlaying,
                inActiveRange = inActiveRange, onlyCurrentScale = onlyEmphasizeCurrentLyric,
                quickFocusInk = !snap && !reduced && (smoothHandoff || (concurrentMain && !isCurrent)) && emphasized,
                currentScaleFocus = scaleFocus.takeIf { onlyEmphasizeCurrentLyric && permitsConcurrentInk },
                concurrentBackingInk = concurrentBacking)
        } else {
            frameWork?.let { it.presentationSkips++ }
        }
        // A completed line freezes its retirement at the cursor it last displayed. Commit
        // the new presentation before advancing that cursor so a forward seek cannot sweep
        // the outgoing row to the destination in one frame.
        view.position = inkTime
        if (mediaActive && mediaPositionChanged) {
            frameWork?.let { it.activeMediaInvalidations++ }
            view.invalidate()
        }
        // The viewport clips drawing. Crossing its edge must not change a row's opacity
        // or leave it invisible until another presentation event makes it redraw.
        updateWrapperOpacity(holder, row, foregroundActive || concurrentBacking, now, held, dropEmphasis && !smoothHandoff)
        if ((positioned || seedDistanceBlurOnBind) && !previewFocus && !pressFocus) {
            // Match AMLL's layout instructions. A spring crossing a viewport edge
            // does not change where the row is going or restart its blur transition.
            val inViewport = seedDistanceBlurOnBind || isInViewport(view, ignoreTranslation = true, bottom = visibleBottom)
            val creditsAtEnd = line == null && current?.isEndOfSong == true
            updateBlur(holder, row, current, foregroundActive || concurrentBacking || inActiveRange || creditsAtEnd,
                inViewport, now, snap = !positioned)
        }
    }

    private fun updateBlur(
        holder: InkHolder,
        row: Row,
        current: LyricTimeline.Snapshot?,
        visuallyActive: Boolean,
        inViewport: Boolean,
        now: Long,
        snap: Boolean = false,
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        // A displayed interlude occupies its own row. Do not treat it as a missing focus
        // just because there is no sung lyric (and thus no word-sweep focus) at this time.
        val heldFocus = heldLyricId.takeUnless { it == NO_ID }?.toInt()
        val dotRow = showingGap?.nextLineIndex?.takeIf { followAtLyricEnd && heldFocus == null }
        val lyricLine = row.line ?: displayLines.size
        val line = if (dotRow != null) lyricBlurRowAroundInterlude(lyricLine, dotRow) else lyricLine
        val focus = heldFocus ?: dotRow ?:
            if (followAtLyricEnd) playbackFocusLine else current?.let { overlapFocusFloor ?: it.scrollToIndex }
        val density = resources.displayMetrics.density
        val target = when {
            lightweightMode || !distanceBlurEnabled || focus == null || browsing || !inViewport || visuallyActive -> 0f
            else -> {
                val latest = if (heldFocus != null || dotRow != null) focus else current?.latestHighlightedIndex ?: focus
                val scaled = (amllBlurLevel(line, focus, latest) * distanceBlurStrength)
                    .coerceAtMost(AMLL_MAX_BLUR)
                (scaled + distanceBlurOffsetPx / density).coerceAtLeast(0f)
            }
        }
        if (target != holder.blurTo) {
            holder.blurFrom = holder.blur
            holder.blurTo = target
            holder.blurAt = now
            holder.blurDurationMs = if (isSmoothHandoff(now))
                LyricLineHandoff.blurMs(target < holder.blur) else AMLL_ROW_TRANSITION_MS
        }
        if (holder.blur == holder.blurTo) return
        val fraction = if (snap || !animate) 1f else ((now - holder.blurAt) / holder.blurDurationMs).coerceIn(0f, 1f)
        val eased = AmllWordMotion.rowEase(fraction)
        frameWork?.let { it.blurEases++ }
        holder.blur = if (fraction == 1f) holder.blurTo else
            holder.blurFrom + (holder.blurTo - holder.blurFrom) * eased
        val radius = (holder.blur.coerceAtLeast(0f) * density * 10).roundToInt()
        if (holder.blurRadius != radius) {
            frameWork?.let { it.blurRadiusChanges++ }
            holder.blurRadius = radius
            val cache = blurRenderCache ?: BlurRenderCache().also { blurRenderCache = it }
            cache.apply(holder.itemView as LyricInkView, radius)
        }
    }

    private fun amllBlurLevel(
        line: Int,
        focus: Int,
        latest: Int,
    ): Float {
        val distance = if (line < focus) {
            focus - line + 1
        } else {
            abs(line - latest)
        }
        var level = 1f + distance
        if (width / resources.displayMetrics.density <= 1024f) level *= .8f
        return level.coerceAtMost(AMLL_MAX_BLUR)
    }

    private fun updateWrapperOpacity(
        holder: InkHolder,
        row: Row,
        active: Boolean,
        now: Long,
        held: Boolean = false,
        dropEmphasis: Boolean = false,
    ) {
        val view = holder.itemView as LyricInkView
        val target = when {
            held -> 1f
            // The sweep palette handles the entire Word row's emphasis transition.
            document?.timing == "Word" -> 1f
            active -> .85f
            // `Line` has one untimed token per row, matching AMLL's non-dynamic data.
            // Static reader mode (`None`) stays fully readable.
            row.line != null && document?.timing == "Line" -> .2f
            else -> 1f
        }
        if (!holder.wrapperInitialized || !animate || held || dropEmphasis) {
            holder.wrapperInitialized = true
            holder.wrapperAlphaFrom = target
            holder.wrapperAlphaTo = target
            holder.wrapperAlphaAt = now
            view.wrapperOpacity = target
            return
        }
        if (target != holder.wrapperAlphaTo) {
            holder.wrapperAlphaFrom = view.wrapperOpacity
            holder.wrapperAlphaTo = target
            holder.wrapperAlphaAt = now
            holder.wrapperAlphaDurationMs = if (isSmoothHandoff(now)) LyricLineHandoff.alphaMs else AMLL_ROW_TRANSITION_MS
        }
        if (view.wrapperOpacity == target) return
        val fraction = ((now - holder.wrapperAlphaAt) / holder.wrapperAlphaDurationMs).coerceIn(0f, 1f)
        val eased = AmllWordMotion.rowEase(fraction)
        view.wrapperOpacity = if (fraction == 1f) holder.wrapperAlphaTo else holder.wrapperAlphaFrom +
            (holder.wrapperAlphaTo - holder.wrapperAlphaFrom) * eased
    }

    private fun isInViewport(view: View, ignoreTranslation: Boolean = false, bottom: Float = height.toFloat()): Boolean {
        if (bottom <= 0f) return false
        if (!view.isLaidOut) return true
        val translation = if (ignoreTranslation) 0f else view.translationY
        val top = view.top + translation
        return view.bottom + translation > 0f && top < bottom
    }

    private fun dp(value: Float) = (value * resources.displayMetrics.density).roundToInt()

    @RequiresApi(31)
    private class BlurRenderCache {
        // Keys are tenths of physical pixels, so a cache never crosses display densities.
        private val effects = HashMap<Int, RenderEffect>()
        fun apply(view: LyricInkView, tenths: Int) {
            val radius = tenths / 10f
            val effect = if (tenths == 0) null else effects.getOrPut(tenths) {
                traced("LyricKt.blurEffectCreate") {
                    RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.DECAL)
                }
            }
            view.setRowBlur(effect, radius)
        }
    }

    private object FontWeightChange
    private object TypographyChange
    private object InterludeSpacingChange

    private inner class InkAdapter : Adapter<InkHolder>() {
        init { setHasStableIds(true) }
        override fun getItemCount() = rows.size
        override fun getItemId(position: Int) = rows[position].id
        override fun getItemViewType(position: Int) = if (rows[position].gap == null) 0 else 1

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): InkHolder {
            val view = if (viewType == 1) LyricInterludeView(parent.context, theme) else LyricInkView(parent.context, theme, glyphInk).apply {
                onContentLayoutChanged = ::prepareInkResize
                if (disableLyricHaptics) isHapticFeedbackEnabled = false
            }
            view.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
            return InkHolder(view)
        }

        override fun onBindViewHolder(holder: InkHolder, position: Int, payloads: MutableList<Any>) {
            when {
                payloads.isEmpty() -> onBindViewHolder(holder, position)
                payloads.all { it === TypographyChange || it === InterludeSpacingChange } -> {
                    applyRowTypography(holder.itemView, position)
                }
                payloads.all { it === FontWeightChange || it === TypographyChange || it === InterludeSpacingChange } -> {
                    bind(holder, position, keepMotion = true)
                }
                else -> onBindViewHolder(holder, position)
            }
        }

        override fun onViewAttachedToWindow(holder: InkHolder) {
            super.onViewAttachedToWindow(holder)
            // A cached holder can return to the screen without being bound again.
            val position = holder.bindingAdapterPosition
            if (position in rows.indices) applyRowTypography(holder.itemView, position)
            (holder.itemView as? LyricInkView)?.setAnnotations(translation, pronunciation)
        }

        override fun onBindViewHolder(holder: InkHolder, position: Int) = bind(holder, position, keepMotion = false)

        fun overlapExceedsViewport(
            focus: Int, latest: Int, expanded: Set<Int>, now: Long, requireFullLatest: Boolean = false,
        ): Boolean {
            val viewportBottom = visibleBottom
            val rowWidth = width - paddingLeft - paddingRight
            if (viewportBottom <= 0f || rowWidth <= 0) return false
            val timing = document?.timing ?: return false
            val widthSpec = MeasureSpec.makeMeasureSpec(rowWidth, MeasureSpec.EXACTLY)
            val heightSpec = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
            val reuseLayout = !hasPendingAdapterUpdates() && !isLayoutRequested
            val probe by lazy(LazyThreadSafetyMode.NONE) {
                LyricInkView(context, theme, glyphInk).apply {
                    layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
                }
            }
            var nextTop = paddingTop
            // Overlap focus checks run without an interlude row. Measure only as far as the
            // viewport allows, using a detached row for unknown or changing heights.
            for (index in focus..latest) {
                if (index != focus && nextTop >= viewportBottom) return true
                val attached = if (reuseLayout && timeline?.lines?.getOrNull(index)?.hasBackground == false) {
                    attachedRowAt(index)
                } else null
                val row = attached?.takeIf { it.isLaidOut && !it.isLayoutRequested && it.width == rowWidth }
                    ?: probe.apply {
                        applyRowTypography(this, index)
                        bindLyric(this, index, timing)
                        setLinePresentation(emphasized = false, snap = true, now = now, backgroundExpanded = index in expanded)
                        measure(widthSpec, heightSpec)
                    }
                val margins = row.layoutParams as LayoutParams
                val top = if (index == focus && focusCenter != null) {
                    nextTop - (nextTop - focusTop(row.measuredHeight)).roundToInt()
                } else nextTop + margins.topMargin
                val bottom = top + row.measuredHeight
                if (index == latest) {
                    return (requireFullLatest && row.measuredHeight > viewportBottom) ||
                        rowOutsideLyricViewport(top, bottom, viewportBottom)
                }
                nextTop = bottom + margins.bottomMargin
            }
            return false
        }

        private fun applyRowTypography(view: View, position: Int) {
            when (view) {
                is LyricInkView -> {
                    view.preparedBreaks = preparedBreaks.orEmpty()
                    view.protectedPhrases = protectedPhrases
                    view.setTypography(typography)
                    view.refreshTypeface(typefaceRevision)
                    updateSpacing(view, position, document?.timing ?: "None")
                }
                is LyricInterludeView -> {
                    view.setTypography(typography, lyricFontWeight)
                    if (typography.alignInterludeToLyricLine) {
                        updateSpacing(view, position, document?.timing ?: "Line")
                    } else {
                        val params = view.layoutParams as LayoutParams
                        if (params.topMargin != 0 || params.bottomMargin != 0) {
                            params.topMargin = 0
                            params.bottomMargin = 0
                            view.layoutParams = params
                        }
                    }
                }
            }
        }

        private fun updateSpacing(view: View, position: Int, timing: String) {
            val params = view.layoutParams as LayoutParams
            val afterInterlude = !typography.alignInterludeToLyricLine && rows.getOrNull(position - 1)?.gap != null
            val beforeInterlude = !typography.alignInterludeToLyricLine && rows.getOrNull(position + 1)?.gap != null
            // The Android row already draws some of the reference .4em on each side.
            val gapPadding = if (beforeInterlude || afterInterlude) {
                (typography.timedMainTextPx(resources.displayMetrics) * .4f).roundToInt()
            } else 0
            val topMargin = when {
                afterInterlude -> gapPadding - dp(LyricMotion.karaokeRowTopPaddingDp)
                timing == "None" && position > 0 -> {
                    val line = rows[position].line
                    if (line == null || displayLines[line].sectionBreakBefore) dp(18f) else 0
                }
                else -> 0
            }
            val bottomMargin = when {
                position == itemCount - 1 -> 0
                beforeInterlude -> gapPadding - dp(LyricMotion.karaokeRowBottomPaddingDp)
                else -> rowSpacingPx(timing)
            }
            if (params.topMargin != topMargin || params.bottomMargin != bottomMargin) {
                params.topMargin = topMargin
                params.bottomMargin = bottomMargin
                view.layoutParams = params
            }
        }

        private fun bindLyric(view: LyricInkView, index: Int?, timing: String): LyricLine? {
            val line = index?.let(displayLines::getOrNull)
            val writers = when (index) {
                null -> credits
                displayLines.lastIndex -> inlineWriterCredits
                else -> ""
            }
            view.bind(line, timing, writers, if (index == null) attribution else "", false,
                translation, pronunciation, lyricFontWeight,
                backgroundAbove = index?.let { timeline?.lines?.getOrNull(it)?.backgroundAbove } == true)
            return line
        }

        private fun bind(
            holder: InkHolder,
            position: Int,
            keepMotion: Boolean,
        ): Unit = traced("LyricKt.rowBind") {
            frameWork?.let { it.rowBinds++ }
            val row = rows[position]
            val time = SystemClock.uptimeMillis()
            val view = holder.itemView
            applyRowTypography(view, position)
            if (!keepMotion || holder.boundId != row.id) {
                clearHandoffScale(holder)
                holder.boundId = row.id
                holder.spring = null
                holder.layoutTop = Int.MIN_VALUE
                holder.staggerUntil = 0L
                holder.enteringFromBelow = false
                holder.wrapperInitialized = false
                holder.blur = 0f
                holder.blurFrom = 0f
                holder.blurTo = 0f
                holder.blurAt = 0L
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && holder.blurRadius > 0 && view is LyricInkView) {
                    view.setRowBlur(null, 0f)
                }
                holder.blurRadius = 0
                view.translationY = 0f
            }
            if (view is LyricInkView) {
                view.takePreparedLayout = ::takePreparedInk
                val timed = document?.timing ?: "None"
                val line = bindLyric(view, row.line, timed)
                val serial = generation
                if (line != null && timed != "None") {
                    view.setOnClickListener {
                        val callback = onSeek
                        if (callback != null && generation == serial && view.rowActivationAllowed) {
                            traced("LyricKt.seek.tap") {
                                val targetMs = (line.begin + lyricOffsetMs).coerceAtLeast(0L)
                                previewSeek(targetMs)
                                val tapTime = SystemClock.uptimeMillis()
                                if (showTapSeekHighlight) {
                                    tappedLyricId = row.id
                                    tappedLyricAt = tapTime
                                    tapFocusLine = row.line
                                    view.setSeekHighlight(tapTime)
                                }
                                clickPreviewDeadline = tapTime + CLICK_CONFIRM_TIMEOUT_MS
                                removeCallbacks(expireClickPreview)
                                postDelayed(expireClickPreview, CLICK_CONFIRM_TIMEOUT_MS)
                                callback(targetMs)
                            }
                        }
                    }

                    view.isClickable = true
                } else {
                    view.setOnClickListener(null)
                    view.setOnLongClickListener(null)
                    view.isClickable = false
                }
                view.setOnLongClickListener(if (line == null || (onLyricRowLongPress == null && (timed == "None" || (!enableHeldLyricFocus && onLyricLongPress == null)))) null else OnLongClickListener {
                    if (generation != serial || !view.rowActivationAllowed) return@OnLongClickListener false
                    if (enableHeldLyricFocus) {
                        heldLyricId = row.id
                        finishMoves()
                        scheduleFrame()
                    }
                    val handled = row.line?.let { onLyricRowLongPress?.invoke(it) } == true || (timed != "None" && onLyricLongPress?.invoke((line.begin + lyricOffsetMs).coerceAtLeast(0L)) == true)
                    handled || enableHeldLyricFocus
                })
            }
            // LyricInkView.bind resets its presentation springs and backing visibility.
            holder.presentationBits = -1
            // Binding may happen for an offscreen prefetch or before a row is measured.
            // Only positioned children can enter the distance-blur transition.
            render(holder, row, snap = snapInk || !animate, now = time, positioned = false)
        }
    }
}

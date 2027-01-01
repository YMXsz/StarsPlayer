package io.github.zennmn.lyrickt

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.DrawableWrapper
import android.icu.text.BreakIterator
import android.os.Build
import android.os.SystemClock
import android.os.Trace
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.style.AlignmentSpan
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.annotation.RequiresApi
import java.text.Bidi
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** Draws a lyric group with a sweep for each timed text layer of each voice. */
internal class LyricInkView(
    context: Context,
    private val theme: LyricInkTheme = DefaultLyricInkTheme,
    private val glyphInk: LyricGlyphInk.Cache =
        LyricGlyphInk.Cache.forLyrics(context.resources.displayMetrics),
) : View(context) {
    private class Emphasis(val timing: AmllWordMotion.EmphasisTiming, val count: Int)

    private data class WordRetirement(val mediaTime: Long, val startedAt: Long)

    private class Glyph(
        val x: Float, val width: Float,
        val emphasis: Emphasis?, val index: Int,
        val animated: Boolean,
        var liftStart: Double,
        var liftDuration: Double,
        val ink: LyricGlyphInk,
    ) {
        val liftEnd: Double get() = liftStart + liftDuration.coerceAtLeast(1_000.0)
    }
    private class Band(val top: Float, val bottom: Float, val baseline: Float) {
        val glyphs = ArrayList<Glyph>()
        var inkBounds = InkBounds(0f, 0f)
        var sweep: LyricSweepBand? = null
    }
    private data class InkBounds(val left: Float, val width: Float)

    private class Block(
        val text: String, val paint: TextPaint, val layout: StaticLayout, val x: Float, val y: Float,
        val scaleX: Float = 1f, val rightAligned: Boolean? = null,
    ) {
        val bands = ArrayList<Band>()
        var backing = false
        var translation = false
        var pronunciation = false
        var writerCredit = false
        var attribution = false
        var motionCell: String? = null
        var motionRuby = false
        // Fixed annotation glyphs need a sweep, but never their own float or halo.
        var directFixedInk = false
        // Non-lyric blocks keep their center; lyrics pin the aligned bottom corner.
        val pivotX = x + when (rightAligned) {
            true -> layout.width * scaleX
            false -> 0f
            null -> layout.width * scaleX / 2f
        }
        val pivotY = y + if (rightAligned == null) layout.height / 2f else layout.height.toFloat()

        fun copyAppearanceFrom(source: Block) {
            backing = source.backing
            translation = source.translation
            pronunciation = source.pronunciation
            writerCredit = source.writerCredit
            attribution = source.attribution
            motionCell = source.motionCell
            motionRuby = source.motionRuby
            directFixedInk = source.directFixedInk
        }
    }

    private data class PositionedRuby(val layout: StaticLayout, val baseStart: Int, val baseEnd: Int)

    private class TimedCell(
        val main: Block, val ruby: Block? = null, val columnLeft: Float = 0f, columnWidth: Float = 0f,
        val rubyPlacement: JapaneseRubyPlacement? = null,
        val rubyRuns: List<Pair<Block, PositionedRuby>> = emptyList(),
    ) {
        val mainBounds = main.bands.map { it.inkBounds }
        val sharesColumn = columnWidth > 0f && main.bands.size == 1 &&
            (ruby?.bands?.size == 1 || rubyRuns.isNotEmpty() && rubyRuns.all { it.first.bands.size == 1 })
        val width = if (sharesColumn) columnWidth else mainBounds.sumOf { it.width.toDouble() }.toFloat() * main.scaleX
        var distance = 0f
    }

    private data class VoicePresentation(
        val text: String,
        val tokens: List<LyricToken>,
        val annotation: String,
        val timed: Boolean,
        val paired: Boolean,
        val promoted: Boolean,
    )

    private class SpanColumn(
        val token: LyricToken, val main: StaticLayout, val reading: StaticLayout?, val ruby: StaticLayout?,
        val width: Float, val gap: Float, val scale: Float, val offset: Int,
        val sourceWordEnd: Int, val sourceEnd: Int, val tokenIndex: Int,
        val grouped: Boolean, val total: Int, val mainSource: String, val rubySource: String,
        var wrapped: Boolean = false,
        val primaryWidth: Float = width,
        val primaryGap: Float = gap,
        val rubyPlacement: JapaneseRubyPlacement? = null,
        val rubyBodyWidth: Float = maxOf(main.width.toFloat(), ruby?.width?.toFloat() ?: 0f),
        val rubyRuns: List<PositionedRuby> = emptyList(),
    )

    private class ScalarSpring(initial: Float) {
        private data class Target(val value: Float, val at: Long, val parameters: LyricSpring.Parameters, val units: Float)

        private var value = initial
        private var targetValue = initial
        private var velocity = 0f
        private var spring: LyricSpring? = null
        private var pending: Target? = null
        private var units = 1f

        fun current(now: Long): Float {
            pending?.takeIf { now >= it.at }?.let {
                advance(it.at)
                start(it)
                pending = null
            }
            return advance(now)
        }

        private fun advance(now: Long): Float {
            val motion = spring ?: return value
            val sample = motion.sample(now)
            value = targetValue + sample.offset / units
            velocity = sample.velocity / units
            if (sample.settled) {
                value = targetValue
                velocity = 0f
                spring = null
            }
            return value
        }

        fun set(target: Float) {
            value = target
            targetValue = target
            velocity = 0f
            spring = null
            pending = null
        }

        fun retarget(
            target: Float,
            now: Long,
            delayMs: Long,
            parameters: LyricSpring.Parameters,
            units: Float = 1f,
        ) {
            current(now)
            if (target == pending?.value) return
            pending = null
            if (target == targetValue) return
            val next = Target(target, now + delayMs.coerceAtLeast(0L), parameters, units)
            if (delayMs > 0L) pending = next else start(next)
        }

        private fun start(target: Target) {
            units = target.units
            targetValue = target.value
            spring = LyricSpring(
                offset = (value - targetValue) * units,
                velocity = velocity * units,
                startMs = target.at,
                parameters = target.parameters,
            )
        }

        fun cancelPending(now: Long) {
            current(now)
            pending = null
        }

        fun moving(): Boolean = spring != null || pending != null
    }

    private class LyricBrightness {
        private var from = 0f
        private var target = 0f
        private var startsAt = 0L
        private var duration = 0L

        fun sample(now: Long): Float = if (duration == 0L) target else AmllWordMotion.lineOpacity(
            LyricMotion.fraction(now - startsAt, duration), from, target)

        fun set(active: Boolean, now: Long, snap: Boolean, enterMs: Long = AmllWordMotion.LINE_ENTER_MS): Boolean {
            val next = if (active) 1f else 0f
            val targetChanged = next != target
            if (snap) {
                from = next
                target = next
                duration = 0L
            } else if (targetChanged) {
                from = sample(now)
                target = next
                startsAt = now
                duration = if (active) enterMs else AmllWordMotion.LINE_EXIT_MS
            }
            return targetChanged
        }

        fun moving(now: Long): Boolean = duration > 0L && now < startsAt + duration
    }

    private val density get() = resources.displayMetrics.density
    private var effectLayer: RowEffectLayer? = null
    private var effectInkOutset = 0f
    private var blurOutset = 0
    private var rowRenderEffect: RenderEffect? = null
    private var mainGlowStart = Double.POSITIVE_INFINITY
    private var backingGlowStart = Double.POSITIVE_INFINITY
    private val hasGlowOverflow get() = mainGlowStart.isFinite() || backingGlowStart.isFinite()
    private var usesExpandedRowEffect = false
    private var appliedViewAlpha = 1f
    private var appliedViewRenderEffect: RenderEffect? = null
    private val inkOutsetPx get() = if (hasGlowOverflow) ceil(effectInkOutset).toInt() + blurOutset else 0
    private val backingOverflows get() = backgroundVisible && !backgroundAbove && !backingTargetVisible
    val drawingOutsetPx get() = inkOutsetPx + if (backingOverflows) expandedContentHeight - collapsedContentHeight else 0
    var wrapperOpacity = 1f
        set(value) {
            if (field == value) return
            val wasExpanded = usesExpandedRowEffect
            field = value
            applyRowEffectProperties()
            if (usesExpandedRowEffect || wasExpanded) invalidate()
        }

    private var shareSourceHidden = false

    /** Shared-element visibility is independent of the row's lyric emphasis. */
    fun setShareSourceHidden(hidden: Boolean) {
        if (shareSourceHidden == hidden) return
        shareSourceHidden = hidden
        applyRowEffectProperties()
    }

    @RequiresApi(31)
    fun setRowBlur(effect: RenderEffect?, radiusPx: Float) {
        val wasExpanded = usesExpandedRowEffect
        blurOutset = ceil(radiusPx * 3f).toInt()
        rowRenderEffect = effect
        applyRowEffectProperties()
        if (wasExpanded && usesExpandedRowEffect) effectLayer?.setBlur(effect)
        if (usesExpandedRowEffect || wasExpanded) invalidate()
    }

    /** Keeps ordinary rows on the platform alpha/effect properties used before glow overflow support. */
    private fun applyRowEffectProperties() {
        val mainTime = mainRetirement?.mediaTime ?: position
        val backingTime = backingRetirement?.mediaTime ?: position
        val glowCanPlay = !reduceMotion &&
            (((emphasized || mainRetirement != null) && mainTime > mainGlowStart) ||
                ((backingHighlighted || backingRetirement != null) && backingTime > backingGlowStart))
        val expanded = (glowCanPlay || backingOverflows || annotationReflow != null) && (wrapperOpacity < 1f || blurOutset > 0 || annotationReflow != null)
        if (expanded != usesExpandedRowEffect) {
            usesExpandedRowEffect = expanded
            if (expanded && Build.VERSION.SDK_INT >= 31) {
                (effectLayer ?: RowEffectLayer().also { effectLayer = it }).setBlur(rowRenderEffect)
            } else {
                if (Build.VERSION.SDK_INT >= 31) effectLayer?.clear()
                effectLayer = null
            }
        }
        val nextAlpha = if (shareSourceHidden) 0f else if (expanded) 1f else wrapperOpacity
        if (appliedViewAlpha != nextAlpha) {
            appliedViewAlpha = nextAlpha
            super.setAlpha(nextAlpha)
        }
        val nextRenderEffect = if (expanded) null else rowRenderEffect
        if (Build.VERSION.SDK_INT >= 31 && appliedViewRenderEffect !== nextRenderEffect) {
            appliedViewRenderEffect = nextRenderEffect
            super.setRenderEffect(nextRenderEffect)
        }
    }

    private fun dp(value: Float) = value * density
    private fun sp(value: Float) = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_SP, value.coerceAtLeast(1f), resources.displayMetrics,
    )
    private val texturePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { color = Color.WHITE }
    private val glowPaint = Paint(texturePaint)
    private val mask = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
    private val blocks = ArrayList<Block>(6)
    private data class AnnotationPose(val x: Float, val y: Float, val alpha: Float = 1f) {
        fun lerp(target: AnnotationPose, t: Float) = AnnotationPose(
            x + (target.x - x) * t, y + (target.y - y) * t, alpha + (target.alpha - alpha) * t)
    }
    private data class AnnotationDrawing(val block: Block, val pose: AnnotationPose, val sweep: LyricSweepTrack?)
    private data class AnnotationItem(val block: Block, val from: AnnotationPose, val to: AnnotationPose,
        val outgoing: Boolean = false, val oldSweep: LyricSweepTrack? = null)
    private class AnnotationReflow(val startedAt: Long, val previousHeight: Int, val items: List<AnnotationItem>) {
        fun progress(now: Long): Float {
            val t = ((now - startedAt).toFloat() / 320f).coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }
    }
    internal class AnnotationReflowClock {
        private var startedAt: Long? = null
        fun start(now: Long): Long = startedAt ?: now.also { startedAt = it }
    }
    private var pendingAnnotationReflow = false
    private var pendingAnnotationClock: AnnotationReflowClock? = null
    private var annotationReflow: AnnotationReflow? = null

    private fun sweepFor(block: Block): LyricSweepTrack? = when {
        block.backing && block.translation -> backingTranslationSweep
        block.translation -> mainTranslationSweep
        block.backing && block.pronunciation -> backingReadingSweep
        block.backing -> backingSweep
        block.pronunciation -> mainReadingSweep
        else -> mainSweep
    }

    private fun captureAnnotationDrawing(now: Long): List<AnnotationDrawing> {
        val motion = annotationReflow
        if (motion != null) {
            val progress = motion.progress(now)
            return motion.items.map { item -> AnnotationDrawing(item.block, item.from.lerp(item.to, progress),
                if (item.outgoing) item.oldSweep else sweepFor(item.block)) }.filter { it.pose.alpha > .001f }
        }
        return blocks.map { AnnotationDrawing(it, AnnotationPose(it.x, it.y), sweepFor(it)) }
    }

    private fun clearAnnotationReflow() {
        annotationReflow?.items?.filter { it.outgoing }?.forEach { item ->
            for (band in item.block.bands) for (glyph in band.glyphs) glyph.ink.releaseTextures()
        }
        annotationReflow = null
        pendingAnnotationReflow = false
        pendingAnnotationClock = null
    }

    private fun installAnnotationReflow(previous: List<AnnotationDrawing>, previousHeight: Int, now: Long) {
        fun sameRole(a: Block, b: Block) = a.backing == b.backing && a.pronunciation == b.pronunciation &&
            a.translation == b.translation && a.motionRuby == b.motionRuby && a.writerCredit == b.writerCredit && a.attribution == b.attribution
        fun bodyOf(block: Block) = !block.pronunciation && !block.translation && !block.motionRuby && !block.writerCredit && !block.attribution
        fun sameCell(a: Block, b: Block) = a.motionCell != null && a.motionCell == b.motionCell && a.backing == b.backing
        val unused = previous.toMutableList()
        val items = ArrayList<AnnotationItem>(blocks.size + previous.size)
        fun anchorFrom(block: Block): AnnotationPose {
            if (block.pronunciation) {
                val oldBody = previous.firstOrNull { bodyOf(it.block) && sameCell(it.block, block) }
                val newBody = blocks.firstOrNull { bodyOf(it) && sameCell(it, block) }
                if (oldBody != null && newBody != null) return AnnotationPose(
                    block.x + oldBody.pose.x - newBody.x,
                    oldBody.pose.y + oldBody.block.layout.height, 0f)
            }
            return AnnotationPose(block.x, block.y - if (block.pronunciation) dp(4f) else 0f, 0f)
        }
        for (block in blocks) {
            val same = unused.indexOfFirst { old -> sameRole(old.block, block) && old.block.text == block.text && sameCell(old.block, block) }
            val fallback = if (same >= 0) same else unused.indexOfFirst { old ->
                sameRole(old.block, block) && old.block.text == block.text && old.block.motionCell == null && block.motionCell == null
            }
            val prior = if (fallback >= 0) unused.removeAt(fallback) else null
            items += AnnotationItem(block, prior?.pose ?: anchorFrom(block), AnnotationPose(block.x, block.y))
        }
        for (old in unused) {
            val block = old.block
            val newBody = if (block.pronunciation) blocks.firstOrNull { bodyOf(it) && sameCell(it, block) } else null
            val oldBody = if (newBody != null) previous.firstOrNull { bodyOf(it.block) && sameCell(it.block, block) } else null
            val target = if (newBody != null && oldBody != null) AnnotationPose(
                old.pose.x + newBody.x - oldBody.pose.x, newBody.y + newBody.layout.height, 0f)
                else AnnotationPose(old.pose.x, old.pose.y - if (block.pronunciation) dp(4f) else 0f, 0f)
            items += AnnotationItem(block, old.pose, target, outgoing = true, oldSweep = old.sweep)
        }
        if (items.any { it.from != it.to }) annotationReflow = AnnotationReflow(now, previousHeight, items)
    }
    private var keepGlyphTextures = false
    private var mainSweep: LyricSweepTrack? = null
    private var backingSweep: LyricSweepTrack? = null
    private var mainReadingSweep: LyricSweepTrack? = null
    private var backingReadingSweep: LyricSweepTrack? = null
    private var mainTranslationSweep: LyricSweepTrack? = null
    private var backingTranslationSweep: LyricSweepTrack? = null
    private val attributionBadge: Drawable? = theme.attributionBadge(context)?.mutate()?.apply {
        setTint(Color.argb(LyricMotion.secondaryTextAlpha, 255, 255, 255))
    }
    private var builtWidth = -1
    private var hasBackground = false
    private var backgroundAbove = false
    private var backgroundAboveHeightPx = 0f
    private var backgroundContentHeightPx = 0f
    private var backgroundVisible = false
    private var backingTargetVisible = false
    private var backingHighlighted = false
    private var backingMotionActive = false
    private var awaitingBackingStagger = false
    private var backingMotionEnd = 0L
    private var backingAlphaFrom = 0f
    private var backingAlphaTarget = 0f
    private var backingAlphaAt = 0L
    private var backingAlphaDuration = 0L
    private val finishBackingExit = object : Runnable {
        override fun run() {
            updateBackingMotion(SystemClock.uptimeMillis())
            // A clipped row can stop receiving draw callbacks before its upper slot has settled.
            if (backgroundVisible && !backingTargetVisible) postDelayed(this, BACKGROUND_EXIT_CHECK_MS)
        }
    }
    private val backgroundSlide = ScalarSpring(-80f)
    private var foregroundPivotX = 0f
    private var foregroundPivotY = 0f
    private var foregroundBandTop = 0f
    // Translation and the final writer credit are below this primary lyric anchor.
    internal fun primaryLyricOffsetPx(): Int = (foregroundBandTop - dp(LyricMotion.karaokeRowTopPaddingDp) -
        backgroundAboveHeightPx * (1f - currentBackingReveal(SystemClock.uptimeMillis()))).roundToInt().coerceAtLeast(0)
    private var foregroundBandBottom = 0f
    private val centeredRowHighlight by lazy(LazyThreadSafetyMode.NONE) { theme.centeredRowHighlight(context) }
    private var backingPivotX = 0f
    private var backingPivotY = 0f
    private var backingWrapperPivotY = 0f
    private val rowPressInsetPx = dp(KARAOKE_ROW_MARGIN_DP).roundToInt()
    private var rowPressBackground: Drawable? = null
    private var touchActivationAllowed = true

    private var seekHighlightAtMs = -1L
    private var heldLyricFocus = false

    internal fun setHeldLyricFocus(held: Boolean) {
        if (heldLyricFocus == held) return
        heldLyricFocus = held
        invalidate()
    }
    private val seekHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }

    internal fun setSeekHighlight(startedAtMs: Long = -1L) {
        if (seekHighlightAtMs == startedAtMs) return
        seekHighlightAtMs = startedAtMs
        invalidate()
    }
    internal val rowActivationAllowed: Boolean get() = touchActivationAllowed

    private var expandedContentHeight = 0
    private var collapsedContentHeight = 0
    private var line: LyricLine? = null
    private var credits = ""
    private var creditsAttribution = ""
    private var interlude = false
    private var isWord = false
    private var isStatic = false
    private var hasTranslation = false
    private var hasPronunciation = false
    private var showTranslation = false
    private var showPronunciation = false
    private var lyricFontWeight = 0
    var preparedBreaks: Map<String, LyricWordBreaks> = emptyMap()
        set(value) {
            if (field === value) return
            field = value
            invalidateLayout()
        }

    var protectedPhrases: Set<String> = emptySet()
        set(value) {
            if (field == value) return
            field = value
            invalidateLayout()
        }

    private var typography = LyricTypography()
    private var typefaceRevision = 0
    private var scaleInitialized = false
    private var wasPlaying = true
    private val lineScale = ScalarSpring(LyricMotion.normalScale)
    private var handoffLineScale: Float? = null
    private val backingLineScale = ScalarSpring(.75f)
    private val mainInk = LyricBrightness()
    private val backingInk = LyricBrightness()
    private var mainRetirement: WordRetirement? = null
    private var backingRetirement: WordRetirement? = null

    var position = 0L
        set(value) {
            if (field == value) return
            field = value
            if (hasGlowOverflow && (emphasized || backingTargetVisible)) applyRowEffectProperties()
        }
    private var emphasized = false
    var reduceMotion = false
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    var onContentLayoutChanged: () -> Unit = {}
    fun bind(
        line: LyricLine?,
        timing: String,
        credits: String,
        attribution: String,
        interlude: Boolean,
        translation: Boolean,
        pronunciation: Boolean,
        fontWeight: Int,
        backgroundAbove: Boolean = false,
    ) {
        val sameLine = this.line === line && this.credits == credits &&
            this.creditsAttribution == attribution && this.interlude == interlude
        val wordModeChanged = isWord != (timing == "Word")
        val structuralLayoutChanged = !sameLine || wordModeChanged || isStatic != (timing == "None") ||
            lyricFontWeight != fontWeight || this.backgroundAbove != backgroundAbove
        if (!sameLine || wordModeChanged) {
            mainRetirement = null
            backingRetirement = null
            val voices = listOfNotNull(line?.main, line?.background)
            hasTranslation = voices.any { it.hasDistinctTranslation() }
            hasPronunciation = voices.any { voice ->
                voice.pronunciation.isNotBlank() || timing == "Word" &&
                    voice.tokens.any { it.isTimed && it.text.isNotBlank() } &&
                    voice.tokens.any { it.pronunciation.isNotBlank() }
            }
        }
        if (!structuralLayoutChanged) {
            setAnnotations(translation, pronunciation)
            return
        }
        clearAnnotationReflow()
        this.line = line
        this.credits = credits
        this.creditsAttribution = attribution
        this.interlude = interlude
        isWord = timing == "Word"
        isStatic = timing == "None"
        showTranslation = hasTranslation && translation
        showPronunciation = hasPronunciation && pronunciation
        lyricFontWeight = fontWeight
        this.backgroundAbove = backgroundAbove
        hasBackground = line?.background?.let { voice ->
            voice.text.isNotBlank() || voice.tokens.any { it.text.isNotBlank() } ||
                isStatic && (voice.translation.isNotBlank() || voice.pronunciation.isNotBlank())
        } == true
        if (!sameLine) {
            removeCallbacks(finishBackingExit)
            releaseGlyphTextures()
            emphasized = false
            scaleInitialized = false
            backgroundVisible = hasBackground && isStatic
            backingTargetVisible = backgroundVisible
            backingHighlighted = false
            backingMotionActive = false
            awaitingBackingStagger = false
            backingAlphaFrom = if (backgroundVisible) 1f else 0f
            backingAlphaTarget = backingAlphaFrom
            backingAlphaDuration = 0L
            backingMotionEnd = 0L
            mainInk.set(active = false, now = 0L, snap = true)
            backingInk.set(active = false, now = 0L, snap = true)
            handoffLineScale = null
            lineScale.set(LyricMotion.normalScale)
            backingLineScale.set(if (isStatic) 1f else .75f)
            backgroundSlide.set(if (backgroundVisible) 0f else hiddenBackgroundSlide())
        }
        val nextBackground = if (line != null && !isStatic && !interlude && centeredRowHighlight == null) pressBackground() else null
        if (background !== nextBackground) background = nextBackground
        invalidateLayout()
    }

    fun setAnnotations(translation: Boolean, pronunciation: Boolean, animateReflow: Boolean = false,
        reflowClock: AnnotationReflowClock? = null): Boolean {
        val nextTranslation = hasTranslation && translation
        val nextPronunciation = hasPronunciation && pronunciation
        if (nextTranslation == showTranslation && nextPronunciation == showPronunciation) return false
        if (animateReflow && !reduceMotion && nextPronunciation != showPronunciation && builtWidth > 0 && blocks.isNotEmpty()) {
            pendingAnnotationReflow = true
            pendingAnnotationClock = reflowClock
        } else if (nextPronunciation != showPronunciation) {
            clearAnnotationReflow()
        }
        showTranslation = nextTranslation
        showPronunciation = nextPronunciation
        invalidateLayout()
        return true
    }

    /** Rebuilds measured glyph and sweep geometry while keeping the current media position. */
    fun setTypography(value: LyricTypography) {
        if (typography == value) return
        val layoutChanged = typography.mainTextSizeSp != value.mainTextSizeSp ||
            typography.backgroundTextSizeSp != value.backgroundTextSizeSp ||
            typography.translationTextSizeSp != value.translationTextSizeSp ||
            typography.pronunciationTextSizeSp != value.pronunciationTextSizeSp ||
            typography.backgroundTranslationTextSizeSp != value.backgroundTranslationTextSizeSp ||
            typography.backgroundPronunciationTextSizeSp != value.backgroundPronunciationTextSizeSp ||
            typography.inheritBackgroundAnnotationSizes != value.inheritBackgroundAnnotationSizes ||
            typography.textSizeOffsetSp != value.textSizeOffsetSp ||
            typography.latinTextSizeScale != value.latinTextSizeScale ||
            typography.leftContentInsetDp != value.leftContentInsetDp ||
            typography.rightContentInsetDp != value.rightContentInsetDp ||
            typography.inlinePronunciationLayout != value.inlinePronunciationLayout ||
            typography.inlinePronunciationPaddingEm != value.inlinePronunciationPaddingEm ||
            typography.pronunciationLineGapDp != value.pronunciationLineGapDp ||
            typography.pronunciationRowPaddingDp != value.pronunciationRowPaddingDp ||
            typography.pronunciationAsPrimary != value.pronunciationAsPrimary
        typography = value
        if (layoutChanged) invalidateLayout()
    }

    private fun invalidateLayout() {
        builtWidth = -1
        updateContentDescription()
        requestLayout()
        invalidate()
    }

    internal fun refreshTypeface(revision: Int) {
        if (typefaceRevision == revision) return
        typefaceRevision = revision
        builtWidth = -1
        forceLayout()
        invalidate()
    }


    private fun updateContentDescription() {
        val value = line
        contentDescription = when {
            interlude -> "间奏"
            value != null -> buildList {
                fun addVoice(voice: LyricVoice) {
                    val display = presentVoice(voice)
                    // Keep timed syllables distinct for speech even when their glyphs touch.
                    add(if (display.promoted && display.timed) {
                        display.tokens.map { it.text.trim() }.filter(String::isNotEmpty).joinToString(" ")
                    } else display.text.trim())
                    if (display.paired) {
                        add(if (display.promoted) voice.originalText().trim()
                            else voice.tokens.map { it.pronunciation.trim() }.filter(String::isNotEmpty).joinToString(" "))
                    }
                    add(display.annotation.trim())
                    if (showTranslation && voice.hasDistinctTranslation()) add(voice.translation)
                }
                addVoice(value.main)
                if (backgroundVisible) addVoice(value.background)
                if (credits.isNotBlank()) add(credits)
            }.filter(String::isNotBlank).joinToString("，")
            else -> listOf(credits, creditsAttribution).filter(String::isNotBlank).joinToString("，")
        }
    }

    private fun presentVoice(voice: LyricVoice): VoicePresentation {
        val timed = isWord && voice.tokens.any { it.isTimed && it.text.isNotBlank() }
        val hasTimedReading = timed && voice.tokens.any { it.pronunciation.isNotBlank() }
        val paired = hasTimedReading && showPronunciation
        val original = voice.originalText()
        if (typography.pronunciationAsPrimary) {
            if (hasTimedReading) {
                val tokens = primaryReadingTokens(voice.tokens)
                return VoicePresentation(tokens.asText(), tokens, "", timed, paired, promoted = true)
            }
            if (!timed && voice.pronunciation.isNotBlank()) {
                return VoicePresentation(voice.pronunciation, emptyList(),
                    original.takeIf { showPronunciation }.orEmpty(), timed = false, paired = false, promoted = true)
            }
        }
        val annotation = voice.pronunciation.takeIf { showPronunciation && !paired }.orEmpty()
        return VoicePresentation(original, voice.tokens, annotation, timed, paired, promoted = false)
    }

    private fun pressInsetFor(width: Int): Int {
        val inset = theme.centeredRowHighlightInsetDp?.let { dp(it).roundToInt() } ?: rowPressInsetPx
        return if (width > 2 * inset) inset else 0
    }



    private fun hiddenBackgroundSlide(): Float = if (backgroundAbove) 80f else -80f

    private fun pressBackground(): Drawable? {
        rowPressBackground?.let { return it }
        val base = theme.rowPressBackground(context) ?: return null
        return object : DrawableWrapper(base) {
            override fun onBoundsChange(bounds: Rect) {
                val inset = pressInsetFor(bounds.width())
                drawable?.setBounds(bounds.left + inset, bounds.top, bounds.right - inset, bounds.bottom)
            }
        }.also { rowPressBackground = it }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            val inset = pressInsetFor(width)
            touchActivationAllowed = event.x >= inset && event.x < width - inset
        }
        if (event.actionMasked == MotionEvent.ACTION_UP &&
            event.eventTime - event.downTime >= ViewConfiguration.getLongPressTimeout()
        ) {
            // Cancel the deferred click when the user held the row.
            event.action = MotionEvent.ACTION_CANCEL
            return try {
                super.dispatchTouchEvent(event)
            } finally {
                event.action = MotionEvent.ACTION_UP
                touchActivationAllowed = true
            }
        }
        val handled = super.dispatchTouchEvent(event)
        if (!touchActivationAllowed) {
            // Cancel the scrolling container's deferred tap before restoring non-touch activation.
            cancelLongPress()
            isPressed = false
        }
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
            touchActivationAllowed = true
        }
        return handled
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        if (width > 0 && builtWidth != width) traced("LyricKt.rowLayout") { build(width) }
        val reveal = if (backgroundAbove) currentBackingReveal(SystemClock.uptimeMillis()) else 1f
        setMeasuredDimension(width, resolveSize(contentHeight(reveal), heightMeasureSpec))
    }

    private fun contentHeight(backingReveal: Float): Int = when {
        !backgroundVisible || backingOverflows -> collapsedContentHeight
        backgroundAbove -> collapsedContentHeight +
            ((expandedContentHeight - collapsedContentHeight) * backingReveal).roundToInt()
        else -> expandedContentHeight
    }

    fun setLinePresentation(
        emphasized: Boolean,
        snap: Boolean,
        now: Long,
        mainTail: Boolean = false,
        backgroundExpanded: Boolean = emphasized,
        animationDelayMs: Long = 0L,
        playing: Boolean = true,
        deferBackingSlide: Boolean = false,
        backingSpring: LyricSpring.Parameters = LyricSpring.background,
        inActiveRange: Boolean = false,
        onlyCurrentScale: Boolean = false,
        quickFocusInk: Boolean = false,
        currentScaleFocus: Boolean? = null,
        concurrentBackingInk: Boolean = false,
    ) {
        // A tail can hold an already highlighted line through its last word.
        // Receiving it after the line began to retire must not trigger another entrance.
        val foregroundActive = emphasized || (mainTail && this.emphasized)
        // A finished row within the active group range keeps its ink and scale.
        val mainRenderActive = foregroundActive || inActiveRange
        val shouldSnap = snap || reduceMotion
        val backingActive = hasBackground && (isStatic || backgroundExpanded)
        val presentationChanged = !scaleInitialized || foregroundActive != this.emphasized ||
            playing != wasPlaying ||
            (shouldSnap && (lineScale.moving() || mainInk.moving(now) || backingInk.moving(now)))
        val target = if (isStatic || (currentScaleFocus ?: mainRenderActive) || (!playing && !onlyCurrentScale)) 1f
            else LyricMotion.normalScale
        val backingTarget = if (isStatic || backingActive || !playing) 1f else .75f
        val mainInkChanged = mainInk.set(mainRenderActive, now, shouldSnap,
            enterMs = if (quickFocusInk) LyricLineHandoff.focusInkEnterMs else AmllWordMotion.LINE_ENTER_MS)
        val highlightBacking = backingActive && (emphasized || concurrentBackingInk)
        val backingInkChanged = backingInk.set(highlightBacking || (backingActive && inActiveRange), now, shouldSnap)
        if (shouldSnap || highlightBacking != backingHighlighted) {
            backingRetirement = if (!shouldSnap && !highlightBacking) WordRetirement(position, now) else null
        }
        backingHighlighted = highlightBacking
        if (shouldSnap) {
            mainRetirement = null
            lineScale.set(target)
            backingLineScale.set(backingTarget)
        } else {
            if (foregroundActive != this.emphasized) {
                mainRetirement = if (foregroundActive) null else WordRetirement(position, now)
            }
            // During an automatic handoff the row spring drives the displayed size.
            // Keep the fallback at the target; it must not start a second animation.
            if (handoffLineScale != null) lineScale.set(target)
            else lineScale.retarget(target, now, 0L, LyricSpring.scale, units = 100f)
            backingLineScale.retarget(backingTarget, now, 0L, LyricSpring.scale, units = 100f)
        }
        scaleInitialized = true
        this.emphasized = foregroundActive
        setBackingVisibility(
            show = backingActive,
            snap = isStatic || shouldSnap,
            now = now,
            animationDelayMs = animationDelayMs,
            deferSlide = deferBackingSlide,
            spring = backingSpring,
        )
        applyRowEffectProperties()
        wasPlaying = playing
        if (presentationChanged || mainInkChanged || backingInkChanged) invalidate()
    }

    private fun setBackingVisibility(
        show: Boolean,
        snap: Boolean,
        now: Long,
        animationDelayMs: Long,
        deferSlide: Boolean,
        spring: LyricSpring.Parameters,
    ) {
        val slideTarget = if (show) 0f else hiddenBackgroundSlide()
        if (!show && !backgroundVisible && !backingMotionActive) {
            removeCallbacks(finishBackingExit)
            backingTargetVisible = false
            awaitingBackingStagger = false
            return
        }
        if (show == backingTargetVisible && (show == backgroundVisible || backingMotionActive) &&
            (!snap || (!backingMotionActive && !backgroundSlide.moving() && !awaitingBackingStagger))) {
            if (awaitingBackingStagger && !deferSlide) {
                awaitingBackingStagger = false
                backgroundSlide.retarget(slideTarget, now, animationDelayMs, spring)
            }
            return
        }
        backingTargetVisible = show
        if (snap) {
            removeCallbacks(finishBackingExit)
            backingMotionActive = false
            awaitingBackingStagger = false
            backgroundVisible = show
            if (!show) releaseBackingInk()
            backingAlphaFrom = if (show) 1f else 0f
            backingAlphaTarget = backingAlphaFrom
            backingAlphaDuration = 0L
            backgroundSlide.set(slideTarget)
            builtWidth = -1
            updateContentDescription()
            requestLayout()
            invalidate()
            return
        }
        removeCallbacks(finishBackingExit)
        backgroundSlide.cancelPending(now)
        awaitingBackingStagger = deferSlide
        if (!deferSlide) backgroundSlide.retarget(slideTarget, now, animationDelayMs, spring)

        backingAlphaFrom = currentBackingAlpha(now)
        backingAlphaTarget = if (show) 1f else 0f
        backingAlphaAt = now
        // CSS shortens a reversed fade to the remaining opacity distance.
        backingAlphaDuration = (BACKGROUND_OPACITY_MS * abs(backingAlphaTarget - backingAlphaFrom)).roundToLong()
        backingMotionActive = backingAlphaDuration > 0L
        backingMotionEnd = now + backingAlphaDuration

        val opening = show && !backgroundVisible
        if (opening) {
            backgroundVisible = true
            // Untimed rows can reuse both measured voices after an exit.
            if (expandedContentHeight == collapsedContentHeight) builtWidth = -1
            updateContentDescription()
        }
        if (opening || !backgroundAbove) {
            onContentLayoutChanged()
            requestLayout()
        }
        if (!show) scheduleBackingExit()
        invalidate()
        postInvalidateOnAnimation()
    }

    private fun currentBackingAlpha(now: Long): Float {
        if (backingAlphaDuration == 0L) return backingAlphaTarget
        val fraction = LyricMotion.fraction(now - backingAlphaAt, backingAlphaDuration)
        val eased = AmllWordMotion.rowEase(fraction)
        return backingAlphaFrom + (backingAlphaTarget - backingAlphaFrom) * eased
    }

    private fun currentBackingReveal(now: Long): Float {
        if (!backgroundVisible) return 0f
        return (1f - abs(backgroundSlide.current(now)) / 80f).coerceIn(0f, 1f)
    }

    private fun updateBackingMotion(now: Long) {
        backgroundSlide.current(now)
        if (backingMotionActive && now >= backingMotionEnd) {
            backingMotionActive = false
            backingAlphaFrom = if (backingTargetVisible) 1f else 0f
            backingAlphaTarget = backingAlphaFrom
            backingAlphaDuration = 0L
        }
        finishBackingExitIfHidden()
    }

    private fun scheduleBackingExit() {
        removeCallbacks(finishBackingExit)
        if (!isAttachedToWindow) return
        val delay = (backingMotionEnd - SystemClock.uptimeMillis()).coerceAtLeast(0L)
        postDelayed(finishBackingExit, delay)
    }

    private fun finishBackingExitIfHidden() {
        if (backingTargetVisible || !backgroundVisible || backingMotionActive) return
        if (awaitingBackingStagger || (backgroundAbove && backgroundSlide.moving())) return
        removeCallbacks(finishBackingExit)
        backgroundVisible = false
        backingRetirement = null
        releaseBackingInk()
        if (backgroundAbove) {
            onContentLayoutChanged()
            requestLayout()
        }
        updateContentDescription()
        applyRowEffectProperties()
        invalidate()
    }

    private fun releaseBackingInk() {
        releaseGlyphTextures(backingOnly = true)
        if (backingSweep != null || backingReadingSweep != null || backingTranslationSweep != null) {
            backingSweep = null
            backingReadingSweep = null
            backingTranslationSweep = null
            builtWidth = -1
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (effectLayer != null) invalidate()
        if (!backingTargetVisible && backgroundVisible) scheduleBackingExit()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(finishBackingExit)
        clearAnnotationReflow()
        keepGlyphTextures = false
        releaseGlyphTextures()
        if (Build.VERSION.SDK_INT >= 31) effectLayer?.clear()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        val release = keepGlyphTextures && !isVisible
        keepGlyphTextures = isVisible
        if (release) releaseGlyphTextures()
    }

    private fun releaseGlyphTextures(backingOnly: Boolean = false) {
        for (block in blocks) {
            if (backingOnly && !block.backing) continue
            for (band in block.bands) {
                for (glyph in band.glyphs) glyph.ink.releaseTextures()
            }
        }
    }

    internal fun setHandoffLineScale(scale: Float?, settledScale: Float? = null) {
        if (settledScale != null) lineScale.set(settledScale)
        if (handoffLineScale == scale) return
        handoffLineScale = scale
        invalidate()
    }

    internal fun lineScaleAt(now: Long): Float = currentScale(now)

    private fun currentScale(now: Long): Float {
        if (isStatic) return 1f
        return handoffLineScale ?: lineScale.current(now)
    }
    internal val currentLineScale: Float get() = currentScale(SystemClock.uptimeMillis())

    private fun currentAlpha(now: Long): Float = mainInk.sample(now)

    internal class LayoutInput(
        val width: Int,
        val line: LyricLine?,
        val timing: String,
        val credits: String,
        val attribution: String,
        val interlude: Boolean,
        val typography: LyricTypography,
        val fontWeight: Int,
        val typefaceRevision: Int,
        val backgroundAbove: Boolean,
        val backgroundVisible: Boolean,
        val hasBackground: Boolean,
        val showTranslation: Boolean,
        val showPronunciation: Boolean,
        val breaks: Map<String, LyricWordBreaks>,
        val protectedPhrases: Set<String>,
        val layoutDirection: Int,
        val metrics: android.util.DisplayMetrics,
    ) {
        fun matches(other: LayoutInput): Boolean =
            width == other.width && line === other.line && timing == other.timing &&
                credits == other.credits && attribution == other.attribution && interlude == other.interlude &&
                typography == other.typography && fontWeight == other.fontWeight &&
                typefaceRevision == other.typefaceRevision && backgroundAbove == other.backgroundAbove &&
                backgroundVisible == other.backgroundVisible && hasBackground == other.hasBackground &&
                showTranslation == other.showTranslation && showPronunciation == other.showPronunciation &&
                breaks === other.breaks && protectedPhrases == other.protectedPhrases &&
                layoutDirection == other.layoutDirection && metrics == other.metrics &&
                metrics.scaledDensity == other.metrics.scaledDensity &&
                spAt(metrics, 12f) == spAt(other.metrics, 12f) && spAt(metrics, 48f) == spAt(other.metrics, 48f)

        private fun spAt(metrics: android.util.DisplayMetrics, size: Float): Float =
            TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, size, metrics)
    }

    internal class PreparedLayout(
        val warmInk: (LyricGlyphInk.Cache) -> Unit = {},
        val warmColdInk: (LyricGlyphInk.Cache, LyricGlyphInk.ColdInkBudget) -> Unit = { _, _ -> },
        val collectWarmInk: (LyricGlyphInk.Cache, MutableList<(LyricGlyphInk.ColdInkBudget) -> Unit>) -> Unit =
            { _, _ -> },
        val install: (LyricInkView) -> Unit,
    )

    // Snapshot the live row's drawing paint once per block on the main thread.
    // The returned tasks only rasterize and publish bitmaps on the worker.
    internal fun collectColdInkTasks(tasks: MutableList<(LyricGlyphInk.ColdInkBudget) -> Unit>) {
        for (block in blocks) {
            if (block.directFixedInk) continue
            val paint = TextPaint(block.paint)
            for (band in block.bands) for (glyph in band.glyphs) {
                tasks.add(glyph.ink.collectColdTask(paint))
            }
        }
    }

    internal var takePreparedLayout: ((LayoutInput) -> PreparedLayout?)? = null

    private fun build(width: Int) {
        val input = LayoutInput(width, line, if (isStatic) "None" else if (isWord) "Word" else "Line",
            credits, creditsAttribution, interlude, typography, lyricFontWeight, typefaceRevision,
            backgroundAbove, backgroundVisible, hasBackground, showTranslation, showPronunciation,
            preparedBreaks, protectedPhrases, layoutDirection, resources.displayMetrics)
        val cached = takePreparedLayout?.invoke(input)
        val prepared = cached ?: traced("LyricKt.rowLayoutCompute") { prepareLayout(input, context, theme, glyphInk) }
        traced(if (cached == null) "LyricKt.rowLayoutApply" else "LyricKt.rowLayoutReuse") {
            val now = SystemClock.uptimeMillis()
            val previous = if (pendingAnnotationReflow && !reduceMotion) captureAnnotationDrawing(now) else emptyList()
            val oldHeight = maxOf(height, annotationReflow?.previousHeight ?: 0)
            // The first measured visible row starts the shared transition. Subsequent
            // (possibly more expensive Ruby) rows use the same frame clock.
            val reflowStart = if (previous.isNotEmpty()) pendingAnnotationClock?.start(now) ?: now else now
            clearAnnotationReflow()
            builtWidth = width
            releaseGlyphTextures()
            blocks.clear()
            prepared.install(this)
            if (BuildConfig.LYRIC_FRAME_PROBE && line != null) {
                val blocksGeometry = blocks.filter { !it.translation && !it.writerCredit && !it.attribution }
                    .map { b -> listOf(b.backing, b.pronunciation, b.x, b.y, b.layout.width,
                        b.layout.lineCount, b.scaleX) }
                android.util.Log.d("LyricKtWrap", "installed begin=${line?.begin} width=$width " +
                    "cache=${cached != null} mode=${typography.inlinePronunciationLayout} " +
                    "insets=${typography.leftContentInsetDp},${typography.rightContentInsetDp} " +
                    "blocks(backing,reading,x,y,width,lines,scale)=$blocksGeometry")
            }
            if (previous.isNotEmpty()) installAnnotationReflow(previous, oldHeight, reflowStart)
            applyRowEffectProperties()
            updateContentDescription()
        }
    }

    // One row's geometry, built without creating or touching an Android View.
    private class LayoutBuilder(
        private val input: LayoutInput,
        private val context: Context,
        private val theme: LyricInkTheme,
        private val glyphInk: LyricGlyphInk.Cache,
    ) {
        private val metrics = input.metrics
        private fun dp(value: Float) = value * metrics.density
        private fun sp(value: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,
            value.coerceAtLeast(1f), metrics)
        private val line = input.line
        private val credits = input.credits
        private val creditsAttribution = input.attribution
        private val interlude = input.interlude
        private val isStatic = input.timing == "None"
        private val isWord = input.timing == "Word"
        private val typography = input.typography
        private val lyricFontWeight = input.fontWeight
        private val backgroundAbove = input.backgroundAbove
        private val backgroundVisible = input.backgroundVisible
        private val hasBackground = input.hasBackground
        private val showTranslation = input.showTranslation
        private val showPronunciation = input.showPronunciation
        private val protectedPhrases = input.protectedPhrases
        private val layoutDirection = input.layoutDirection
        private fun breaksFor(text: String, flow: LyricFlow = LyricFlow.MAIN) =
            input.breaks[if (flow == LyricFlow.TRANSLATION) LyricWordBreaks.translationKey(text) else text]
                ?: LyricWordBreaks.forLayout(text)
        private val glyphPath = Path()
        private val glyphLineClip = Path()
        private val glyphBounds = RectF()
        private val blocks = ArrayList<Block>(6)
        private var mainSweep: LyricSweepTrack? = null
        private var backingSweep: LyricSweepTrack? = null
        private var mainReadingSweep: LyricSweepTrack? = null
        private var backingReadingSweep: LyricSweepTrack? = null
        private var mainTranslationSweep: LyricSweepTrack? = null
        private var backingTranslationSweep: LyricSweepTrack? = null
        private var foregroundPivotX = 0f
        private var foregroundPivotY = 0f
        private var foregroundBandTop = 0f
        private var foregroundBandBottom = 0f
        private var backingPivotX = 0f
        private var backingPivotY = 0f
        private var backingWrapperPivotY = 0f
        private var backgroundAboveHeightPx = 0f
        private var backgroundContentHeightPx = 0f
        private var collapsedContentHeight = 0
        private var expandedContentHeight = 0
        private var effectInkOutset = 0f
        private var mainGlowStart = Double.POSITIVE_INFINITY
        private var backingGlowStart = Double.POSITIVE_INFINITY

        private fun LyricVoice.originalText() = tokens.asText().ifBlank { text }

        private fun LyricVoice.hasDistinctTranslation(): Boolean =
            translation.isNotBlank() && !translation.equals(text.ifBlank { originalText().trim() }, ignoreCase = true)

        private fun presentVoice(voice: LyricVoice): VoicePresentation {
            val timed = isWord && voice.tokens.any { it.isTimed && it.text.isNotBlank() }
            val hasTimedReading = timed && voice.tokens.any { it.pronunciation.isNotBlank() }
            val paired = hasTimedReading && showPronunciation
            val original = voice.originalText()
            if (typography.pronunciationAsPrimary) {
                if (hasTimedReading) {
                    val tokens = primaryReadingTokens(voice.tokens)
                    return VoicePresentation(tokens.asText(), tokens, "", timed, paired, promoted = true)
                }
                if (!timed && voice.pronunciation.isNotBlank()) {
                    return VoicePresentation(voice.pronunciation, emptyList(),
                        original.takeIf { showPronunciation }.orEmpty(), timed = false, paired = false, promoted = true)
                }
            }
            val annotation = voice.pronunciation.takeIf { showPronunciation && !paired }.orEmpty()
            return VoicePresentation(original, voice.tokens, annotation, timed, paired, promoted = false)
        }

        private fun lyricPaint(size: Float, weight: Int, customize: Boolean = true): TextPaint {
            val custom = if (customize) lyricFontWeight else 0
            val actualWeight = if (custom == 0) weight else custom
            return TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                color = Color.WHITE
                textSize = sp(size)
                typeface = theme.typeface(context, size, actualWeight, exactWeight = custom != 0)
                    ?: if (Build.VERSION.SDK_INT >= 28) Typeface.create(Typeface.DEFAULT, actualWeight, false)
                else Typeface.create(if (actualWeight in 500..699) "sans-serif-medium" else "sans-serif",
                    if (actualWeight >= 700) Typeface.BOLD else Typeface.NORMAL)
            }
        }

        private fun baseMainTextSize(): Float =
            typography.mainTextSizeSp ?: if (isStatic) LyricMotion.staticMainSp else LyricMotion.karaokeMainSp

        private fun mainWeight(backing: Boolean): Int = when {
            !isStatic -> 700
            backing -> 500
            else -> typography.staticMainWeight
        }

        private fun resolvedMainTextSize(backing: Boolean): Float {
            val baseMain = baseMainTextSize()
            val size = if (backing) {
                typography.backgroundTextSizeSp ?: if (isStatic) LyricMotion.staticBackgroundSp else LyricMotion.backgroundSp
            } else baseMain
            return typography.scaleTextSize(size, baseMain)
        }

        private fun resolvedTranslationTextSize(backing: Boolean): Float {
            val size = if (backing) {
                typography.backgroundTranslationTextSizeSp ?:
                    typography.translationTextSizeSp.takeIf { typography.inheritBackgroundAnnotationSizes } ?:
                    if (isStatic) LyricMotion.staticBackgroundAnnotationSp else LyricMotion.backgroundTranslationSp
            } else {
                typography.translationTextSizeSp ?:
                    if (isStatic) LyricMotion.staticAnnotationSp else LyricMotion.karaokeTranslationSp
            }
            return typography.scaleTextSize(size, baseMainTextSize())
        }

        private fun resolvedPronunciationTextSize(backing: Boolean): Float {
            val size = if (backing) {
                typography.backgroundPronunciationTextSizeSp ?:
                    typography.pronunciationTextSizeSp.takeIf { typography.inheritBackgroundAnnotationSizes } ?:
                    if (isStatic) LyricMotion.staticBackgroundAnnotationSp else LyricMotion.backgroundPronunciationSp
            } else {
                typography.pronunciationTextSizeSp ?:
                    if (isStatic) LyricMotion.staticAnnotationSp else LyricMotion.karaokePronunciationSp
            }
            return typography.scaleTextSize(size, baseMainTextSize())
        }

        private fun textLayout(
            text: CharSequence,
            paint: TextPaint,
            width: Int,
            rightAligned: Boolean? = null,
            staticMainSizeSp: Float? = null,
        ): StaticLayout {
            val direction = TextDirectionHeuristics.ANYRTL_LTR
            fun alignment(start: Int, end: Int): Layout.Alignment =
                if (rightAligned != null && direction.isRtl(text, start, end - start) != rightAligned)
                    Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL

            // Android restarts bidi at each inserted newline. Keep duet rows on their assigned side.
            val layoutText = if (rightAligned != null && '\n' in text) {
                SpannableStringBuilder(text).apply {
                    var start = 0
                    while (start < length) {
                        val newline = text.indexOf('\n', start)
                        val end = if (newline < 0) length else newline + 1
                        setSpan(AlignmentSpan.Standard(alignment(start, end)), start, end, Spanned.SPAN_PARAGRAPH)
                        start = end
                    }
                }
            } else text
            val builder = StaticLayout.Builder.obtain(layoutText, 0, layoutText.length, paint, width)
                .setAlignment(alignment(0, text.length))
                .setTextDirection(direction)
                .setBreakStrategy(Layout.BREAK_STRATEGY_BALANCED)
                .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
                .setIncludePad(false)
            if (staticMainSizeSp != null && Build.VERSION.SDK_INT >= 28) {
                val metrics = paint.fontMetricsInt
                val naturalHeight = metrics.descent - metrics.ascent
                val lineHeightSp = staticMainSizeSp * STATIC_LINE_HEIGHT_SP / LyricMotion.staticMainSp
                builder.setLineSpacing((sp(lineHeightSp) - naturalHeight).coerceAtLeast(0f), 1f)
            }
            return builder.build()
        }

        private fun plannedLayout(
            text: String, layoutText: CharSequence, paint: TextPaint, textWidth: Int,
            layoutAlignment: Boolean?, staticMainSizeSp: Float? = null,
        ): StaticLayout {
            fun layoutOf(value: CharSequence) = textLayout(value, paint, textWidth,
                rightAligned = layoutAlignment, staticMainSizeSp = staticMainSizeSp)
            val planned = layoutOf(layoutText)
            // Contextual shaping may widen a measured row. Avoid extra lines from a second wrap.
            val explicitLines = 1 + layoutText.count { it == '\n' }
            return if (planned.lineCount > explicitLines && explicitLines > 1 + text.count { it == '\n' }) {
                val system = layoutOf(LyricTextAutospace.apply(text).layoutText())
                if (system.lineCount < planned.lineCount) system else planned
            } else planned
        }

        private fun balancePlainLyric(text: String, paint: TextPaint, available: Int, flow: LyricFlow): CharSequence {
            if ('\n' !in text) return balancePlainParagraph(text, paint, available, flow)
            return SpannableStringBuilder().apply {
                text.split('\n').forEachIndexed { index, paragraph ->
                    if (index > 0) append('\n')
                    append(balancePlainParagraph(paragraph, paint, available, flow))
                }
            }
        }

        private fun balancePlainParagraph(text: String, paint: TextPaint, available: Int, flow: LyricFlow): CharSequence {
            val spaced = LyricTextAutospace.apply(text)
            val layoutText = spaced.layoutText()
            val fullWidth = Layout.getDesiredWidth(layoutText, paint)
            if (fullWidth <= available) return layoutText

            val words = breaksFor(text, flow)
            fun visibleEnd(start: Int, end: Int): Int {
                var offset = end
                while (offset > start && text[offset - 1] == ' ') offset--
                return spaced.displayEndOffset(offset).coerceAtLeast(spaced.displayOffset(start))
            }
            val ends = words.plainEnds { start, end ->
                Layout.getDesiredWidth(layoutText, spaced.displayOffset(start), visibleEnd(start, end), paint) > available
            }
            val widths = FloatArray(ends.size)
            val gaps = FloatArray(ends.size)
            var start = 0
            for (index in ends.indices) {
                val end = ends[index]
                val displayEnd = visibleEnd(start, end)
                widths[index] = Layout.getDesiredWidth(layoutText, spaced.displayOffset(start), displayEnd, paint)
                gaps[index] = Layout.getDesiredWidth(layoutText, displayEnd, spaced.displayOffset(end), paint)
                start = end
            }
            val measured = widths.sum() + gaps.sum()
            if (measured <= 0f) return layoutText
            val scale = fullWidth / measured
            widths.indices.forEach { index ->
                widths[index] *= scale
                gaps[index] *= scale
            }

            val rowEnds = words.plan(ends, widths, gaps, available.toFloat(), flow, protectedPhrases)
            if (rowEnds.size < 2) return layoutText
            val wrapped = buildString {
                var offset = 0
                for (rowEnd in rowEnds) {
                    if (offset > 0) append('\n')
                    val end = ends[rowEnd - 1]
                    append(text, offset, end)
                    offset = end
                }
            }
            return LyricTextAutospace.apply(wrapped).layoutText()
        }


        // Only the annotated layout groups authored pronunciation words into one column.
        // Keep each original source part available for the measured body sweep.
        private val groupedBodyClocks = java.util.IdentityHashMap<LyricToken, List<LyricToken>>()

        private fun pronunciationColumns(source: List<LyricToken>, rubyOnly: Boolean = false,
            bodyPaint: TextPaint? = null, available: Int = Int.MAX_VALUE): List<LyricToken> = buildList {
            var index = 0
            while (index < source.size) {
                val first = source[index]
                val group = first.pronunciationGroup
                val count = group?.sourceTokenCount ?: 0
                if (count <= 1 || count > source.size - index || first.pronunciation.isBlank()) {
                    add(first)
                    index++
                    continue
                }
                val pieces = source.subList(index, index + count)
                if (pieces.drop(1).any { it.pronunciation.isNotBlank() } ||
                    rubyOnly && pieces.none { it.ruby.isNotEmpty() }) {
                    add(first)
                    index++
                    continue
                }
                val text = buildString {
                    pieces.forEachIndexed { i, part ->
                        append(part.text)
                        if (part.spaceAfter && i < pieces.lastIndex) append(' ')
                    }
                }
                // A Ruby group needs a stable body identity even when its Roman reading
                // is hidden. If the body itself cannot fit, use the original spans
                // in both the hidden and the separate-flow fallback.
                if (rubyOnly && bodyPaint != null && ceil(Layout.getDesiredWidth(
                        LyricTextAutospace.apply(text.trim(::isSpace)).layoutText(), bodyPaint)).toInt() > available) {
                    add(first)
                    index++
                    continue
                }
                val leading = text.indexOfFirst { !isSpace(it) }.coerceAtLeast(0)
                var offset = -leading
                val ruby = buildList {
                    pieces.forEachIndexed { i, part ->
                        val partLeading = part.text.indexOfFirst { !isSpace(it) }.coerceAtLeast(0)
                        val partText = part.text.trim(::isSpace)
                        val baseOffset = offset + partLeading
                        val mapped = part.ruby.all { it.baseStart != null && it.baseEnd != null }
                        val inferred = if (!mapped) japaneseRubyPlacement(partText, part.ruby.joinToString("") { it.text }) else null
                        var readingOffset = 0
                        for (note in part.ruby) {
                            val start = readingOffset
                            readingOffset += note.text.length
                            val visible = if (inferred == null) note.text else {
                                val from = maxOf(start, inferred.readingStart)
                                val to = minOf(readingOffset, inferred.readingEnd)
                                if (to <= from) continue
                                note.text.substring(from - start, to - start)
                            }
                            val baseStart = note.baseStart ?: inferred?.baseStart ?: 0
                            val baseEnd = note.baseEnd ?: inferred?.baseEnd ?: partText.length
                            if (baseStart < baseEnd) add(note.copy(text = visible,
                                baseStart = baseOffset + baseStart, baseEnd = baseOffset + baseEnd))
                        }
                        offset += part.text.length + if (part.spaceAfter && i < pieces.lastIndex) 1 else 0
                    }
                }
                val merged = first.copy(end = pieces.last().end, text = text, spaceAfter = pieces.last().spaceAfter, ruby = ruby)
                groupedBodyClocks[merged] = pieces
                add(merged)
                index += count
            }
        }

        // AMLL creates separate timed atoms for whitespace-separated spans and unannotated CJK
        // characters. The logical document stays untouched, including seek and gap boundaries.
        private fun amllAnimationTokens(source: List<LyricToken>, showReading: Boolean): List<LyricToken> = buildList {
            for (original in source) {
                if (original.text.isBlank() || original.ruby.isNotEmpty() || groupedBodyClocks.containsKey(original)) {
                    add(original)
                    continue
                }
                val parts = wordAndSpace.findAll(original.text).map { it.value }.toList()
                val readings = if (showReading) original.pronunciation.trim().split(wordSpace)
                    .filter(String::isNotBlank) else emptyList()
                val textParts = parts.count { it.isNotBlank() }
                if (showReading && textParts > 1 && readings.isNotEmpty() && readings.size != textParts) {
                    // The full reading belongs to the original span when segment counts differ.
                    val leading = parts.first().takeIf(String::isBlank).orEmpty()
                    val trailing = parts.last().takeIf(String::isBlank).orEmpty()
                    if (leading.isNotEmpty()) add(LyricToken(original.begin, original.begin, leading))
                    val text = original.text.substring(leading.length, original.text.length - trailing.length)
                    add(original.copy(text = text, spaceAfter = original.spaceAfter && trailing.isEmpty()))
                    if (trailing.isNotEmpty()) {
                        add(LyricToken(original.end, original.end, trailing, spaceAfter = original.spaceAfter))
                    }
                    continue
                }
                val duration = (original.end - original.begin).coerceAtLeast(0L)
                val unit = duration.toDouble() / original.text.count { !isSpace(it) }
                val offset = size
                var used = 0.0
                var partIndex = 0
                for (part in parts) {
                    val begin = original.begin + (used * unit).roundToLong()
                    if (part.isBlank()) {
                        add(LyricToken(begin, begin, part))
                        continue
                    }
                    val reading = if (readings.size == textParts) readings[partIndex]
                    else if (partIndex == 0 && showReading) original.pronunciation else ""
                    partIndex++
                    if (part.length > 1 && reading.isBlank() && AmllWordMotion.isAmllCjk(part)) {
                        // Keep combining marks and joiners with their base even on separate timed rows.
                        val iterator = BreakIterator.getCharacterInstance()
                        val width = part.length.toDouble() / graphemeCount(part, iterator)
                        var start = iterator.first()
                        var limit = iterator.next()
                        while (limit != BreakIterator.DONE) {
                            val from = original.begin + (used * unit).roundToLong()
                            used += width
                            val end = original.begin + (used * unit).roundToLong()
                            add(LyricToken(from, end, part.substring(start, limit)))
                            start = limit
                            limit = iterator.next()
                        }
                    } else {
                        used += part.length
                        val end = original.begin + (used * unit).roundToLong()
                        add(LyricToken(begin, end, part, pronunciation = reading))
                    }
                }
                if (original.spaceAfter && size > offset) this[lastIndex] = last().copy(spaceAfter = true)
            }
        }

        private fun wordEnd(tokens: List<LyricToken>, first: Int): Int {
            if (tokens[first].ruby.isNotEmpty() || AmllWordMotion.isAmllCjk(tokens[first].text.trim())) return first
            var last = first
            while (last + 1 < tokens.size && !tokens[last].spaceAfter &&
                tokens[last].text.lastOrNull()?.let(::isSpace) == false &&
                tokens[last + 1].text.firstOrNull()?.let(::isSpace) == false &&
                tokens[last + 1].ruby.isEmpty() && !AmllWordMotion.isAmllCjk(tokens[last + 1].text.trim())) last++
            return last
        }

        private fun graphemeCount(text: String, iterator: BreakIterator): Int {
            iterator.setText(text.trim())
            iterator.first()
            var count = 0
            while (iterator.next() != BreakIterator.DONE) count++
            return count
        }

        private fun wordGroups(tokens: List<LyricToken>, groupIndices: IntArray): Array<Emphasis?> {
            val result = arrayOfNulls<Emphasis>(tokens.size)
            val iterator = BreakIterator.getCharacterInstance()
            val lastWord = tokens.lastOrNull { it.text.isNotBlank() }?.text.orEmpty()
            var index = 0
            while (index < tokens.size) {
                val first = index
                val last = wordEnd(tokens, first)
                index = last + 1
                if (tokens[first].text.isBlank()) continue
                val text = buildString { for (i in first..last) append(tokens[i].text.trim()) }
                val start = (first..last).minOf { tokens[it].begin }
                val end = (first..last).maxOf { tokens[it].end }
                val emphasized = (first..last).any { i ->
                    val word = tokens[i]
                    AmllWordMotion.shouldEmphasizeChunk(word.text, word.end - word.begin, word.pronunciation.isNotBlank())
                } || (!AmllWordMotion.isAmllCjk(text) && AmllWordMotion.shouldEmphasize(text, end - start))
                if (!emphasized) continue
                var count = 0
                for (i in first..last) {
                    groupIndices[i] = count
                    count += graphemeCount(tokens[i].text, iterator)
                }
                val rubyCount = (first..last).sumOf { i -> tokens[i].ruby.sumOf { it.text.length } }
                val timing = AmllWordMotion.emphasisTiming(start, end, lineStartMs = 0L,
                    characterCount = count, rubyCharCount = rubyCount, lastWord = lastWord in text)
                val group = Emphasis(timing, count)
                for (i in first..last) result[i] = group
            }
            return result
        }

        private fun addWordVoice(
            sourceTokens: List<LyricToken>, size: Float, backing: Boolean, duetRightAligned: Boolean?,
            x: Float, top: Float, available: Int, paired: Boolean, timed: Boolean,
            promotedOriginal: List<LyricToken>? = null,
        ): Float {
            // Keep each promoted reading and its original on the authored word interval.
            val mainPaint = lyricPaint(size, mainWeight(backing))
            fun rubyBodyTokens() = if (sourceTokens.none { it.ruby.isNotEmpty() }) sourceTokens else
                pronunciationColumns(sourceTokens, rubyOnly = true, bodyPaint = mainPaint, available = available)
            val tokens = if (promotedOriginal != null) sourceTokens else amllAnimationTokens(
                if (paired) pronunciationColumns(sourceTokens) else rubyBodyTokens(), showReading = paired)
            val readingPaint = if (paired) lyricPaint(resolvedPronunciationTextSize(backing), 700).apply {
                letterSpacing = if (backing) LyricMotion.backgroundAnnotationTrackingEm else LyricMotion.mainAnnotationTrackingEm
            } else null
            val rubyPaint = if (tokens.any { it.ruby.isNotEmpty() }) lyricPaint(size * .5f, mainWeight(backing)) else null
            val bottom = addWordRows(tokens, mainPaint, readingPaint, rubyPaint, backing, duetRightAligned,
                x, top, available, timed, inlineBody = paired || promotedOriginal != null,
                promoted = promotedOriginal != null)
            if (bottom != null) return bottom

            // Both flows use the original voice's edge, even if its reading uses another script.
            val rightAligned = duetRightAligned
                ?: (Bidi(tokens.asText(), Bidi.DIRECTION_DEFAULT_LEFT_TO_RIGHT).baseLevel == 1)
            val mainBottom = checkNotNull(addWordRows(
                amllAnimationTokens(if (promotedOriginal != null) sourceTokens else rubyBodyTokens(), showReading = false),
                mainPaint, null, rubyPaint, backing, rightAligned,
                x, top, available, timed, promoted = promotedOriginal != null,
            ))
            val readingSource = promotedOriginal?.map { it.copy(ruby = emptyList()) } ?: timedReadingTokens(sourceTokens)
            val readingTokens = amllAnimationTokens(readingSource, showReading = false)
            val readingBottom = checkNotNull(addWordRows(
                readingTokens, checkNotNull(readingPaint), null, null, backing, rightAligned,
                x, mainBottom + dp(typography.pronunciationLineGapDp), available, timed, pronunciation = true,
                sweepFeather = (mainPaint.descent() - mainPaint.ascent()) * WORD_FADE_WIDTH,
            ))
            return readingBottom + dp(typography.pronunciationRowPaddingDp)
        }

        // An overflowing inline column aborts before any blocks or sweep tracks are committed.
        private fun addWordRows(
            tokens: List<LyricToken>, mainPaint: TextPaint, readingPaint: TextPaint?, rubyPaint: TextPaint?,
            backing: Boolean, duetRightAligned: Boolean?, x: Float, top: Float, available: Int, timed: Boolean,
            pronunciation: Boolean = false, sweepFeather: Float? = null,
            inlineBody: Boolean = readingPaint != null,
            promoted: Boolean = false,
            translation: Boolean = false,
        ): Float? {
            val paired = readingPaint != null
            val alignToColumnStart = paired && typography.inlinePronunciationLayout == InlinePronunciationLayout.AMLL
            val readingPadding = if (promoted) 0f else (readingPaint?.textSize ?: 0f) * typography.inlinePronunciationPaddingEm
            val rawSource = tokens.asText()
            val flow = when {
                translation -> LyricFlow.TRANSLATION
                pronunciation || promoted -> LyricFlow.READING
                else -> LyricFlow.MAIN
            }
            val spacedSource = LyricTextAutospace.apply(rawSource)
            val source = spacedSource.text
            val rawReading = if (paired) buildString { for (token in tokens) append(token.pronunciation) } else ""
            val columns = ArrayList<SpanColumn>(tokens.size)
            var sourceOffset = 0
            var readingOffset = 0
            var wordFirst = 0
            var wordLast = -1
            var wordTotal = 0
            for ((tokenIndex, token) in tokens.withIndex()) {
                if (tokenIndex > wordLast) {
                    wordFirst = tokenIndex
                    wordLast = wordEnd(tokens, wordFirst)
                    wordTotal = (wordFirst..wordLast).sumOf { tokens[it].text.trim().length }
                }
                if (token.text.isBlank()) {
                    sourceOffset += token.text.length + if (token.spaceAfter) 1 else 0
                    readingOffset += token.pronunciation.length
                    continue
                }
                val leading = token.text.indexOfFirst { !isSpace(it) }.coerceAtLeast(0)
                val offset = spacedSource.displayOffset(sourceOffset + leading)
                var nextIndex = tokenIndex + 1
                var nextSourceOffset = sourceOffset + token.text.length + if (token.spaceAfter) 1 else 0
                var nextReadingOffset = readingOffset + token.pronunciation.length
                while (nextIndex < tokens.size && tokens[nextIndex].text.isBlank()) {
                    nextSourceOffset += tokens[nextIndex].text.length + if (tokens[nextIndex].spaceAfter) 1 else 0
                    nextReadingOffset += tokens[nextIndex].pronunciation.length
                    nextIndex++
                }
                val next = tokens.getOrNull(nextIndex)
                val nextLeading = next?.text?.indexOfFirst { !isSpace(it) }?.coerceAtLeast(0) ?: 0
                val nextReadingLeading = next?.pronunciation?.indexOfFirst { !it.isWhitespace() }?.coerceAtLeast(0) ?: 0
                val sourceWordEnd = sourceOffset + token.text.indexOfLast { !isSpace(it) } + 1
                val sourceEnd = nextSourceOffset + nextLeading
                // Like autospace, literal separators occupy width only between words on the same row.
                val bodyGap = when {
                    next == null -> 0f
                    sourceWordEnd < sourceEnd -> Layout.getDesiredWidth(rawSource, sourceWordEnd, sourceEnd, mainPaint)
                    spacedSource.hasGapBefore(sourceEnd) -> mainPaint.textSize * .125f
                    else -> 0f
                }
                val readingGapEnd = nextReadingOffset + if (duetRightAligned == true) 0 else nextReadingLeading
                val mainText = rawSource.substring(sourceOffset + leading, sourceWordEnd)
                val mainSpaced = LyricTextAutospace.apply(mainText)
                val mainLayoutText = mainSpaced.layoutText()
                val mainAdvance = Layout.getDesiredWidth(mainLayoutText, mainPaint)
                val naturalMainWidth = ceil(mainAdvance).toInt().coerceAtLeast(1)
                if (paired && naturalMainWidth > available) return null
                val readingLeading = token.pronunciation.indexOfFirst { !it.isWhitespace() }.coerceAtLeast(0)
                val readingStart = when {
                    columns.isEmpty() -> 0
                    duetRightAligned == true -> readingOffset
                    else -> readingOffset + readingLeading
                }
                val readingWithSeparators = if (paired) rawReading.substring(readingStart, readingGapEnd) else ""
                // In start-aligned columns separators belong between cells, never inside the
                // measured glyph box. Especially at row end they must not force a wrap.
                val readingText = if (promoted || alignToColumnStart) readingWithSeparators.trim(::isSpace)
                    else readingWithSeparators
                val readingLayoutText = LyricTextAutospace.apply(readingText).layoutText()
                val readingAdvance = if (readingPaint == null || readingText.isBlank()) 0f else
                    Layout.getDesiredWidth(readingLayoutText, readingPaint)
                val naturalReadingWidth = ceil(readingAdvance).toInt().coerceAtLeast(1)
                if (paired && naturalReadingWidth > available) return null
                // Soft newlines belong only to layout.text. Glyph bands use its offsets,
                // while column positions, Ruby segments and token clocks stay in source space.
                val mainLayout = if (naturalMainWidth > available) {
                    val wrapped = balancePlainLyric(mainText, mainPaint, available, flow)
                    plannedLayout(mainText, wrapped, mainPaint, available, duetRightAligned)
                } else textLayout(mainLayoutText, mainPaint, naturalMainWidth, rightAligned = duetRightAligned)
                val readingLayout = if (readingPaint == null || readingText.isBlank()) null else
                    textLayout(readingLayoutText, readingPaint, naturalReadingWidth, rightAligned = duetRightAligned)
                // StaticLayout's integer container is allocated independently of the float
                // advance. Rounding each column up would accumulate a fictitious row width.
                val mainColumnWidth = if (alignToColumnStart && mainLayout.lineCount == 1) mainAdvance else mainLayout.width.toFloat()
                val readingColumnWidth = readingLayout?.let {
                    if (alignToColumnStart) readingAdvance else
                        minOf(it.width + readingPadding * 2f, available.toFloat())
                } ?: 0f
                val authoredRubyText = token.ruby.joinToString("") { it.text }
                val rubyRuns = if (mainLayout.lineCount == 1 && rubyPaint != null) {
                    positionedRubyRuns(token.ruby, mainText, mainSpaced, mainLayout, rubyPaint, available)
                } else emptyList()
                val rubyPlacement = if (rubyRuns.isEmpty() && mainLayout.lineCount == 1 && rubyPaint != null) {
                    japaneseRubyPlacement(mainText, authoredRubyText)?.takeIf {
                        Layout.getDesiredWidth(it.text, rubyPaint) <= available
                    }
                } else null
                val rubyText = rubyPlacement?.text ?: authoredRubyText
                val rubyLayout = rubyPaint?.takeIf { rubyRuns.isEmpty() && rubyText.isNotBlank() }?.let { paint ->
                    val width = ceil(Layout.getDesiredWidth(rubyText, paint)).toInt().coerceAtLeast(1)
                    if (width > available) {
                        val wrapped = balancePlainLyric(rubyText, paint, available, LyricFlow.READING)
                        plannedLayout(rubyText, wrapped, paint, available, duetRightAligned)
                    } else textLayout(rubyText, paint, width, rightAligned = duetRightAligned)
                }
                // Ruby is an overlay: its overhang must not add gaps between body glyphs
                // or influence line wrapping. Inline Roman reading keeps its old width rules.
                val rubyBodyWidth = mainLayout.width.toFloat()
                val width = maxOf(1f, mainColumnWidth, readingColumnWidth)
                val readingGap = if (alignToColumnStart && readingLayout != null && next != null) {
                    val paint = checkNotNull(readingPaint)
                    val separators = readingWithSeparators.takeLastWhile(::isSpace) +
                        if (duetRightAligned == true) next.pronunciation.takeWhile(::isSpace) else ""
                    val authoredGap = if (separators.isEmpty()) 0f else Layout.getDesiredWidth(separators, paint)
                    val distinctReading = tokenIndex == wordLast && next.pronunciation.isNotBlank()
                    val naturalGap = if (distinctReading) Layout.getDesiredWidth(" ", paint) else 0f
                    // A single inter-cell gap protects both layers. Existing body slack
                    // can accommodate it, so do not charge twice for the same whitespace.
                    (readingAdvance + maxOf(authoredGap, naturalGap, readingPadding) - width).coerceAtLeast(0f)
                } else 0f
                columns += SpanColumn(token, mainLayout, readingLayout, rubyLayout, minOf(width, available.toFloat()),
                    maxOf(bodyGap, readingGap), (available / width).coerceAtMost(1f), offset, sourceWordEnd,
                    sourceEnd, tokenIndex, tokenIndex != wordLast, wordTotal, mainSpaced.text, rubyText,
                    primaryWidth = minOf(available.toFloat(), maxOf(1f, rubyBodyWidth)),
                    primaryGap = bodyGap, rubyPlacement = rubyPlacement, rubyBodyWidth = rubyBodyWidth, rubyRuns = rubyRuns)
                sourceOffset += token.text.length + if (token.spaceAfter) 1 else 0
                readingOffset += token.pronunciation.length
            }
            if (columns.isEmpty()) return top
            val cells = if (timed) arrayOfNulls<TimedCell>(tokens.size) else null
            val readingCells = if (timed && paired) arrayOfNulls<TimedCell>(tokens.size) else null
            val groupIndices = IntArray(tokens.size)
            val emphasis = if (timed && !pronunciation && !promoted && !translation) wordGroups(tokens, groupIndices) else null
            val bidi = Bidi(source, Bidi.DIRECTION_DEFAULT_LEFT_TO_RIGHT)
            val rightAligned = duetRightAligned ?: (bidi.baseLevel == 1)
            val groupWidths = FloatArray(columns.size)
            for (i in columns.lastIndex downTo 0) {
                val column = columns[i]
                groupWidths[i] = column.width + if (column.grouped && i < columns.lastIndex) column.gap + groupWidths[i + 1] else 0f
            }
            var groupStart = 0
            while (groupStart < columns.size) {
                var groupEnd = groupStart
                while (groupEnd < columns.lastIndex && columns[groupEnd].grouped) groupEnd++
                val keepTogether = groupEnd > groupStart && groupWidths[groupStart] <= available
                for (i in groupStart..groupEnd) columns[i].wrapped = keepTogether
                groupStart = groupEnd + 1
            }
            val hardBreaksAfter = if ('\n' in rawSource) IntArray(columns.size) { index ->
                val column = columns[index]
                (column.sourceWordEnd until column.sourceEnd).count { rawSource[it] == '\n' }
            } else null
            val singleRow = hardBreaksAfter == null &&
                columns.sumOf { it.width.toDouble() + it.gap } - columns.last().gap <= available
            val normalRowEnds = if (singleRow) listOf(columns.size) else breaksFor(rawSource, flow).plan(
                IntArray(columns.size) { columns[it].sourceEnd },
                FloatArray(columns.size) { columns[it].width },
                FloatArray(columns.size) { columns[it].gap },
                available.toFloat(),
                flow,
                protectedPhrases,
                BooleanArray(columns.size) { !columns[it].grouped || !columns[it].wrapped },
                hardBreaksAfter,
                IntArray(columns.size) { columns[it].main.lineCount },
                timedTokenAt = if (timed) { i -> columns[i].token } else null,
            )
            // Upstream: enabling inline readings should not change already-fitting primary breaks.
            // Keep StarsPlayer's fractional widths and natural word/reading gaps, and use the
            // ordinary legacy plan if any proposed primary row would overflow with annotations.
            val rowEnds = if (paired && !singleRow && columns.any { it.width > it.primaryWidth || it.gap > it.primaryGap }) {
                val primaryWidths = FloatArray(columns.size) { columns[it].primaryWidth }
                val primaryGaps = FloatArray(columns.size) { columns[it].primaryGap }
                val seams = BooleanArray(columns.size) { true }
                var group = 0
                while (group < columns.size) {
                    var end = group
                    var groupWidth = primaryWidths[end]
                    while (end < columns.lastIndex && columns[end].grouped) {
                        groupWidth += primaryGaps[end] + primaryWidths[end + 1]
                        end++
                    }
                    if (end > group && groupWidth <= available) seams.fill(false, group, end)
                    group = end + 1
                }
                val primary = breaksFor(rawSource).plan(
                    IntArray(columns.size) { columns[it].sourceEnd }, primaryWidths, primaryGaps,
                    available.toFloat(), flow,
                    protectedPhrases, seams, hardBreaksAfter,
                    IntArray(columns.size) { columns[it].main.lineCount },
                    timedTokenAt = if (timed) { i -> columns[i].token } else null,
                )
                var first = 0
                val fits = primary.all { end ->
                    var width = 0.0
                    for (i in first until end) {
                        width += columns[i].width
                        if (i > first) width += columns[i - 1].gap
                    }
                    first = end
                    width <= available + .001
                }
                if (fits) primary else normalRowEnds
            } else normalRowEnds
            if (BuildConfig.LYRIC_FRAME_PROBE) {
                // Opt-in development diagnostics: geometry and timing only, no lyric text.
                val used = columns.sumOf { it.width.toDouble() + it.gap } - columns.last().gap
                val widths = columns.map { c ->
                    listOf(c.tokenIndex, c.main.text.length, c.reading?.text?.length ?: 0,
                        c.width, c.gap,
                        Layout.getDesiredWidth(c.main.text, c.main.paint),
                        c.reading?.let { Layout.getDesiredWidth(it.text, it.paint) } ?: 0f,
                        c.main.lineCount, c.reading?.lineCount ?: 0)
                }
                android.util.Log.d("LyricKtWrap",
                    "begin=${line?.begin} end=${line?.end} backing=$backing paired=$paired " +
                        "width=${input.width} available=$available x=$x used=$used narrow=${line?.narrow} " +
                        "duet=$duetRightAligned sourceChars=${rawSource.length} sourceSpace=${rawSource.count(::isSpace)} " +
                        "readingSpace=${rawReading.count(::isSpace)} hard=${hardBreaksAfter?.toList()} " +
                        "density=${metrics.density} mainPx=${mainPaint.textSize} readingPx=${readingPaint?.textSize} " +
                        "fm=${mainPaint.fontMetricsInt} prepared=${input.breaks.containsKey(rawSource)} " +
                        "rowEnds=$rowEnds cols(index,mainChars,readingChars,width,gap,mainAdvance,readingAdvance,mainLines,readingLines)=$widths")
            }
            val leadingBreaks = if (hardBreaksAfter == null) 0 else rawSource.takeWhile(::isSpace).count { it == '\n' }
            var y = top + leadingBreaks * mainPaint.fontSpacing
            var start = 0
            for (end in rowEnds) {
                var rowWidth = 0f
                for (i in start until end) {
                    rowWidth += columns[i].width
                    if (i > start) rowWidth += columns[i - 1].gap
                }
                val row = Array(end - start) { columns[start + it] }
                val levels = ByteArray(row.size) { bidi.getLevelAt(row[it].offset).toByte() }
                Bidi.reorderVisually(levels, 0, row, 0, row.size)
                val rowLeft = x + if (rightAligned) available - rowWidth else 0f
                val lastOffset = columns[end - 1].offset
                fun bodyShift(column: SpanColumn, rightToLeft: Boolean): Float {
                    val room = (column.width - column.rubyBodyWidth * column.scale) / 2f
                    return when {
                        !alignToColumnStart -> 0f
                        rightToLeft -> room
                        else -> -room
                    }
                }
                data class RowRuby(val column: Int, val run: Int, val layout: StaticLayout,
                    val center: Float, val columnScale: Float)
                var rowShift = 0f
                val fittedRuby = if (row.any { it.ruby != null || it.rubyRuns.isNotEmpty() }) {
                    val rubyOnRow = mutableListOf<RowRuby>()
                    var cursor = rowLeft
                    for ((columnIndex, column) in row.withIndex()) {
                        val rtl = bidi.getLevelAt(column.offset) % 2 != 0
                        val gap = if (column.offset == lastOffset) 0f else column.gap
                        if (rtl) cursor += gap
                        val shift = bodyShift(column, rtl)
                        val mainLeft = cursor + (column.width - column.main.width * column.scale) / 2f + shift
                        column.ruby?.let { layout ->
                            val annotationLeft = column.rubyPlacement?.let { placement ->
                                val center = (column.main.getPrimaryHorizontal(placement.baseStart) +
                                    column.main.getPrimaryHorizontal(placement.baseEnd)) / 2f
                                mainLeft + (center - layout.width / 2f) * column.scale
                            } ?: alignedRubyLeft(column.main, mainLeft, layout, column.scale,
                                cursor + (column.width - layout.width * column.scale) / 2f + shift)
                            rubyOnRow += RowRuby(columnIndex, -1, layout,
                                annotationLeft + layout.width * column.scale / 2f, column.scale)
                        }
                        column.rubyRuns.forEachIndexed { runIndex, run ->
                            val center = (column.main.getPrimaryHorizontal(run.baseStart) +
                                column.main.getPrimaryHorizontal(run.baseEnd)) / 2f
                            rubyOnRow += RowRuby(columnIndex, runIndex, run.layout,
                                mainLeft + center * column.scale, column.scale)
                        }
                        cursor += column.width + if (rtl) 0f else gap
                    }
                    // Adjacent annotations share the available space only when they are on the
                    // same visual row. Unannotated neighbors are free overhang space.
                    rubyOnRow.sortBy { it.center }
                    val rubyWidths = rubyOnRow.map { it.layout.width * it.columnScale }
                    val rubyScales = rubyFitScales(rubyOnRow.map { it.center }, rubyWidths, available.toFloat())
                    // Edge overhang may move the entire row into its spare space, never its
                    // individual body glyphs. If there is no spare space, uniformly reduce only
                    // the annotation that would otherwise clip.
                    val rowMin = rubyOnRow.indices.minOfOrNull { rubyOnRow[it].center - rubyWidths[it] * rubyScales[it] / 2f } ?: rowLeft
                    val rowMax = rubyOnRow.indices.maxOfOrNull { rubyOnRow[it].center + rubyWidths[it] * rubyScales[it] / 2f } ?: (rowLeft + rowWidth)
                    val shiftMin = x - rowLeft
                    val shiftMax = (x + available - rowLeft - rowWidth).coerceAtLeast(shiftMin)
                    rowShift = when {
                        rowMin < x -> x - rowMin
                        rowMax > x + available -> x + available - rowMax
                        else -> 0f
                    }.coerceIn(shiftMin, shiftMax)
                    rubyOnRow.mapIndexed { i, ruby ->
                        val center = ruby.center + rowShift
                        val edgeWidth = (2f * minOf(center - x, x + available - center)).coerceAtLeast(1f)
                        val fit = minOf(rubyScales[i], edgeWidth / rubyWidths[i].coerceAtLeast(1f)).coerceAtMost(1f)
                        val layout = if (fit < 1f && ruby.layout.lineCount == 1) {
                            val paint = TextPaint(ruby.layout.paint).apply { textSize *= fit }
                            val width = ceil(Layout.getDesiredWidth(ruby.layout.text, paint)).toInt().coerceAtLeast(1)
                            textLayout(ruby.layout.text.toString(), paint, width, rightAligned = rightAligned)
                        } else ruby.layout
                        (ruby.column to ruby.run) to (layout to (center - layout.width * ruby.columnScale / 2f))
                    }.toMap()
                } else emptyMap()
                var left = rowLeft + rowShift
                val rubyHeight = row.maxOf { maxOf(it.ruby?.height ?: 0, it.rubyRuns.maxOfOrNull { ruby -> ruby.layout.height } ?: 0) }
                val mainTop = y + rubyHeight
                val mainBaseline = row.maxOf { it.main.getLineBaseline(0) }
                val mainDescent = row.maxOf { it.main.height - it.main.getLineBaseline(0) }
                val readingBaseline = row.maxOf { it.reading?.getLineBaseline(0) ?: 0 } + if (paired) dp(typography.pronunciationLineGapDp) else 0f
                val readingDescent = row.maxOf { it.reading?.let { layout -> layout.height - layout.getLineBaseline(0) } ?: 0 }
                for ((columnIndex, column) in row.withIndex()) {
                    val rightToLeft = bidi.getLevelAt(column.offset) % 2 != 0
                    val gap = if (column.offset == lastOffset) 0f else column.gap
                    if (rightToLeft) left += gap
                    val bodyShift = bodyShift(column, rightToLeft)

                    fun addCell(
                        layout: StaticLayout,
                        baseline: Float,
                        reading: Boolean = false,
                        ruby: Boolean = false,
                        cellLeft: Float = left + (column.width - layout.width * column.scale) / 2f + bodyShift,
                        rubyCellText: String? = null,
                    ): Block {
                        val sourceText = when {
                            ruby -> rubyCellText ?: column.rubySource
                            reading -> layout.text.toString()
                            else -> column.mainSource
                        }
                        val block = Block(sourceText, layout.paint, layout, cellLeft,
                            baseline - layout.getLineBaseline(0), scaleX = column.scale, rightAligned = rightAligned).apply {
                            this.backing = backing
                            this.pronunciation = reading || pronunciation
                            this.translation = translation
                            motionCell = "${column.token.begin}:${column.token.end}:${column.mainSource}"
                            motionRuby = ruby
                        }
                        if (timed) {
                            val floating = !reading && !ruby && !pronunciation && !translation
                            buildTimedCell(
                                block, column.token, if (floating) emphasis?.get(column.tokenIndex) else null,
                                groupIndices[column.tokenIndex], floating,
                            )
                        }
                        // Preserve the exact measured layout and sweep projection; avoid creating
                        // and uploading a separate bitmap mask for each stationary annotation.
                        block.directFixedInk = (ruby || translation) && block.bands.size == 1 &&
                            block.bands.single().glyphs.none { it.animated || it.ink.colorGlyph }
                        blocks += block
                        return block
                    }
                    val ruby = fittedRuby[columnIndex to -1]?.let { (layout, rubyLeft) ->
                        addCell(layout, mainTop - layout.height + layout.getLineBaseline(0), ruby = true,
                            cellLeft = rubyLeft)
                    }
                    val mappedRuby = column.rubyRuns.mapIndexed { runIndex, run ->
                        val (layout, rubyLeft) = checkNotNull(fittedRuby[columnIndex to runIndex])
                        addCell(layout, mainTop - layout.height + layout.getLineBaseline(0), ruby = true,
                            cellLeft = rubyLeft, rubyCellText = run.layout.text.toString()) to run.copy(layout = layout)
                    }
                    val main = addCell(column.main, mainTop + mainBaseline)
                    val reading = if (paired) column.reading?.let {
                        addCell(
                            it,
                            mainTop + mainBaseline + mainDescent + readingBaseline,
                            reading = true,
                            cellLeft = if (alignToColumnStart) startAlignedReadingLeft(it, left, column, rightToLeft) else
                                alignedReadingLeft(main, it, left, column.width, readingPadding),
                        )
                    } else null
                    // Keep the standalone Ruby mask. Paired layers each advance only
                    // through their own glyph bounds, so the feather spans the handoff
                    // without spending part of the word on padding between columns.
                    val sweepWidth = if (!paired && (ruby != null || mappedRuby.isNotEmpty())) column.width + gap else 0f
                    cells?.set(column.tokenIndex, TimedCell(main, ruby, left, sweepWidth, column.rubyPlacement, mappedRuby))
                    if (reading != null) readingCells?.set(column.tokenIndex, TimedCell(reading))
                    left += column.width + if (rightToLeft) 0f else gap
                }
                y = mainTop + mainBaseline + mainDescent + readingBaseline + readingDescent +
                    (if (paired) dp(typography.pronunciationRowPaddingDp) else 0f)
                val breaks = hardBreaksAfter?.get(end - 1) ?: 0
                if (breaks > 0) y += (if (end == columns.size) breaks else breaks - 1) * mainPaint.fontSpacing
                start = end
            }
            val bodyFeather = sweepFeather ?: if (inlineBody) (mainPaint.descent() - mainPaint.ascent()) * WORD_FADE_WIDTH else null
            val sweep = cells?.let { buildSweep(tokens, it, bodyFeather, inlineBody) }
            val readingSweep = readingCells?.let {
                val paint = checkNotNull(readingPaint)
                buildSweep(tokens.map { token ->
                    token.pronunciationGroup?.let { group -> token.copy(begin = group.begin, end = group.end) } ?: token
                }, it, (paint.descent() - paint.ascent()) * WORD_FADE_WIDTH)
            }
            when {
                backing && translation -> backingTranslationSweep = sweep
                translation -> mainTranslationSweep = sweep
                backing && pronunciation -> backingReadingSweep = sweep
                pronunciation -> mainReadingSweep = sweep
                backing -> backingSweep = sweep
                else -> mainSweep = sweep
            }
            if (paired) {
                if (backing) backingReadingSweep = readingSweep else mainReadingSweep = readingSweep
            }
            return y
        }

        private fun startAlignedReadingLeft(
            reading: StaticLayout,
            columnLeft: Float,
            column: SpanColumn,
            rightToLeft: Boolean,
        ): Float {
            val columnEdge = columnLeft + if (rightToLeft) column.width else 0f
            val text = reading.text
            val readingEdge = if (reading.lineCount == 1 && (isSpace(text.first()) || isSpace(text.last()))) {
                // Measure the visible edge without changing the column width or wrap points.
                val start = text.indexOfFirst { !isSpace(it) }
                val end = text.indexOfLast { !isSpace(it) } + 1
                reading.getSelectionPath(start, end, glyphPath)
                glyphPath.computeBounds(glyphBounds, true)
                if (rightToLeft) glyphBounds.right else glyphBounds.left
            } else {
                if (rightToLeft) reading.width.toFloat() else 0f
            }
            return columnEdge - readingEdge * column.scale
        }

        /** Layout each authored Ruby range over its own measured body glyphs. The layout is
         * still a single pronunciation word so its Roman reading is never broken into notes. */
        private fun positionedRubyRuns(
            notes: List<LyricRuby>, body: String, spaced: LyricTextAutospace.Result,
            main: StaticLayout, paint: TextPaint, available: Int,
        ): List<PositionedRuby> {
            if (notes.isEmpty() || notes.any {
                    it.baseStart == null || it.baseEnd == null ||
                        it.baseStart < 0 || it.baseEnd > body.length || it.baseStart >= it.baseEnd
                }) return emptyList()
            val groups = notes.groupBy { checkNotNull(it.baseStart) to checkNotNull(it.baseEnd) }.entries.toList()
            if (groups.zipWithNext().any { (a, b) -> a.key.second > b.key.first }) return emptyList()
            val ranges = groups.map { group ->
                spaced.displayOffset(group.key.first) to spaced.displayEndOffset(group.key.second)
            }
            val centers = ranges.map { (start, end) ->
                (main.getPrimaryHorizontal(start) + main.getPrimaryHorizontal(end)) / 2f
            }
            if (centers.zipWithNext().any { (a, b) -> b <= a }) return emptyList()
            return groups.mapIndexed { i, group ->
                val text = group.value.joinToString("") { it.text }
                val naturalWidth = ceil(Layout.getDesiredWidth(text, paint)).coerceAtLeast(1f)
                val rubyPaint = if (naturalWidth > available) TextPaint(paint).apply {
                    textSize *= available / naturalWidth
                } else paint
                val width = ceil(Layout.getDesiredWidth(text, rubyPaint)).toInt().coerceIn(1, available)
                PositionedRuby(textLayout(text, rubyPaint, width), ranges[i].first, ranges[i].second)
            }
        }

        // Ruby is centered over the sung letters, not decorative punctuation. This is
        // independent of the existing StarsPlayer inline Romanization alignment.
        private fun alignedRubyLeft(
            main: StaticLayout, mainLeft: Float, ruby: StaticLayout, scale: Float, fallback: Float,
        ): Float {
            if (main.lineCount != 1 || ruby.lineCount != 1) return fallback
            val source = main.text
            val target = ruby.text
            if (source.isEmpty() || target.isEmpty()) return fallback
            fun edge(cp: Int): Boolean = Character.isWhitespace(cp) || Character.isSpaceChar(cp) ||
                when (Character.getType(cp).toByte()) {
                    Character.CONNECTOR_PUNCTUATION, Character.DASH_PUNCTUATION,
                    Character.START_PUNCTUATION, Character.END_PUNCTUATION,
                    Character.INITIAL_QUOTE_PUNCTUATION, Character.FINAL_QUOTE_PUNCTUATION,
                    Character.OTHER_PUNCTUATION, Character.MATH_SYMBOL, Character.CURRENCY_SYMBOL,
                    Character.MODIFIER_SYMBOL, Character.OTHER_SYMBOL -> true
                    else -> false
                }
            fun hasEdge(text: CharSequence) =
                edge(Character.codePointAt(text, 0)) || edge(Character.codePointBefore(text, text.length))
            if (!hasEdge(source) && !hasEdge(target)) return fallback
            fun center(layout: StaticLayout): Float {
                val text = layout.text
                var start = 0
                var end = text.length
                if (inlineAlignmentLetter.containsMatchIn(text)) {
                    while (start < end && edge(Character.codePointAt(text, start))) {
                        start += Character.charCount(Character.codePointAt(text, start))
                    }
                    while (end > start && edge(Character.codePointBefore(text, end))) {
                        end -= Character.charCount(Character.codePointBefore(text, end))
                    }
                }
                layout.getSelectionPath(start, end, glyphPath)
                glyphPath.computeBounds(glyphBounds, true)
                return glyphBounds.centerX()
            }
            val sourceCenter = center(main)
            val targetCenter = center(ruby)
            val start = target.indexOfFirst { !isSpace(it) }
            val end = target.indexOfLast { !isSpace(it) } + 1
            if (start < 0 || end <= start) return fallback
            ruby.getSelectionPath(start, end, glyphPath)
            glyphPath.computeBounds(glyphBounds, true)
            return mainLeft + (sourceCenter - targetCenter) * scale
        }
        private fun alignedReadingLeft(
            main: Block,
            reading: StaticLayout,
            columnLeft: Float,
            columnWidth: Float,
            padding: Float,
        ): Float {
            val scale = main.scaleX
            val columnCenter = columnLeft + columnWidth / 2f
            val centered = columnCenter - reading.width * scale / 2f
            if (main.layout.lineCount != 1 || reading.lineCount != 1) return centered
            val source = main.text
            val roman = reading.text
            if (!hasInlineAlignmentEdges(source) && !hasInlineAlignmentEdges(roman)) return centered

            val sourceStart = source.indexOfFirst { !isSpace(it) }
            val sourceEnd = source.indexOfLast { !isSpace(it) } + 1
            val readingStart = roman.indexOfFirst { !isSpace(it) }
            val readingEnd = roman.indexOfLast { !isSpace(it) } + 1
            val sourceCenter = letterCenter(main.layout, sourceStart, sourceEnd)
            val readingCenter = letterCenter(reading, readingStart, readingEnd)

            // Preserve both insets when the reading shifts toward the body text.
            reading.getSelectionPath(readingStart, readingEnd, glyphPath)
            glyphPath.computeBounds(glyphBounds, true)
            val centeredReading = columnCenter - glyphBounds.centerX() * scale
            val room = ((columnWidth - glyphBounds.width() * scale) / 2f - padding * scale).coerceAtLeast(0f)
            val aligned = main.x + (sourceCenter - readingCenter) * scale
            return centeredReading + (aligned - centeredReading).coerceIn(-room, room)
        }

        private fun hasInlineAlignmentEdges(text: CharSequence): Boolean =
            isSpace(text.first()) || isSpace(text.last()) ||
                text.first() in INLINE_ALIGNMENT_PUNCTUATION || text.last() in INLINE_ALIGNMENT_PUNCTUATION

        private fun letterCenter(layout: StaticLayout, start: Int, end: Int): Float {
            val text = layout.text
            var left = start
            var right = end
            if ((text[start] in INLINE_ALIGNMENT_PUNCTUATION || text[end - 1] in INLINE_ALIGNMENT_PUNCTUATION) &&
                inlineAlignmentLetter.containsMatchIn(text)
            ) {
                while (text[left] in INLINE_ALIGNMENT_PUNCTUATION) left++
                while (text[right - 1] in INLINE_ALIGNMENT_PUNCTUATION) right--
            }
            // Use the laid-out advances, including the selected font and tracking.
            layout.getSelectionPath(left, right, glyphPath)
            glyphPath.computeBounds(glyphBounds, true)
            return glyphBounds.centerX()
        }

        private fun Block.copyForView(cache: LyricGlyphInk.Cache): Block =
            Block(text, paint, layout, x, y, scaleX, rightAligned).also { copy ->
                // Geometry and StaticLayout are shared. Draw uses their Paint only on
                // the main thread and restores temporary alpha. Glyph textures and
                // scratch rectangles, unlike geometry, must belong to the live row.
                copy.copyAppearanceFrom(this)
                for (band in bands) {
                    copy.bands += Band(band.top, band.bottom, band.baseline).also { target ->
                        target.inkBounds = band.inkBounds
                        target.sweep = band.sweep
                        for (glyph in band.glyphs) target.glyphs += Glyph(
                            glyph.x, glyph.width, glyph.emphasis, glyph.index, glyph.animated,
                            glyph.liftStart, glyph.liftDuration, glyph.ink.fork(cache))
                    }
                }
            }

        fun build(): PreparedLayout {
            val width = input.width
            val model = line
            val defaultEdgePx = dp(if (isStatic) 24f else LyricMotion.karaokeContentInsetDp)
            var leftInset = typography.leftContentInsetDp?.let(::dp) ?: defaultEdgePx
            var rightInset = typography.rightContentInsetDp?.let(::dp) ?: defaultEdgePx
            val availableWidth = width.toFloat().coerceAtLeast(1f)
            val requestedInsets = leftInset + rightInset
            if (requestedInsets > availableWidth - 1f) {
                val scale = (availableWidth - 1f).coerceAtLeast(0f) / requestedInsets
                leftInset *= scale
                rightInset *= scale
            }
            val usable = (width - leftInset - rightInset).toInt().coerceAtLeast(1)
            val duetRightAligned = model?.duetRightAligned
            val wordRightAligned = if (isWord && model != null) {
                duetRightAligned ?: startsRtl(model.main.text.ifBlank { model.main.originalText() })
            } else false
            val available = if (model?.narrow == true && duetRightAligned != null) {
                // The width fraction applies inside the row margins, before text padding.
                val margin = dp(KARAOKE_ROW_MARGIN_DP)
                ((width - 2 * margin) * .85f - (leftInset - margin) - (rightInset - margin))
                    .roundToInt().coerceAtLeast(1)
            } else usable
            val x = if (duetRightAligned == true) width - rightInset - available else leftInset
            val rowMargin = dp(KARAOKE_ROW_MARGIN_DP)
            val frameLeft = x - (leftInset - rowMargin)
            val frameRight = x + available + (rightInset - rowMargin)
            var y = if (isStatic) 0f else dp(LyricMotion.karaokeRowTopPaddingDp)
            val hasLeadingBackground = backgroundAbove && hasBackground && !interlude
            val renderBackgroundAbove = hasLeadingBackground && backgroundVisible && model != null
            backgroundAboveHeightPx = 0f
            backgroundContentHeightPx = 0f

            fun addText(
                text: String, size: Float, backing: Boolean,
                weight: Int = 700, translation: Boolean = false, pronunciation: Boolean = false,
                writerCredit: Boolean = false, attribution: Boolean = false,
                rightAligned: Boolean? = null, readingPrimary: Boolean = false, layoutAlignment: Boolean? = duetRightAligned,
            ) {
                if (text.isBlank()) return
                val paint = lyricPaint(size, weight, customize = !writerCredit && !attribution).apply {
                    if (translation || pronunciation) letterSpacing = when {
                        isStatic -> LyricMotion.staticAnnotationTrackingEm
                        backing -> LyricMotion.backgroundAnnotationTrackingEm
                        else -> LyricMotion.mainAnnotationTrackingEm
                    }
                }
                val staticMain = isStatic && line != null && !translation && !pronunciation && !backing
                val badgeWidth = if (attribution) dp(18f).roundToInt() else 0
                val textWidth = (available - badgeWidth).coerceAtLeast(1)
                val flow = when {
                    translation -> LyricFlow.TRANSLATION
                    pronunciation || readingPrimary -> LyricFlow.READING
                    else -> LyricFlow.MAIN
                }
                val layoutText = if (writerCredit || attribution) LyricTextAutospace.apply(text).layoutText()
                    else balancePlainLyric(text, paint, textWidth, flow)
                val layout = plannedLayout(text, layoutText, paint, textWidth, layoutAlignment, size.takeIf { staticMain })
                val textX = x + if (attribution && layoutDirection != LAYOUT_DIRECTION_RTL) badgeWidth else 0
                val block = Block(layout.text.toString(), paint, layout, textX, y, rightAligned = rightAligned).apply {
                    this.backing = backing
                    this.translation = translation
                    this.pronunciation = pronunciation
                    this.writerCredit = writerCredit
                    this.attribution = attribution
                }
                blocks += block
                y += layout.height
            }

            fun addVoice(voice: LyricVoice, backing: Boolean) {
                val voiceTop = y
                val display = presentVoice(voice)
                val original = voice.text.ifBlank { voice.originalText() }
                val voiceRightAligned = duetRightAligned ?: if (isStatic) {
                    Bidi(original, Bidi.DIRECTION_DEFAULT_LEFT_TO_RIGHT).baseLevel == 1
                } else startsRtl(original)
                val rightAligned = when {
                    display.promoted -> voiceRightAligned
                    isWord -> wordRightAligned
                    else -> voiceRightAligned
                }
                val mainSize = typography.sizeForLyricText(resolvedMainTextSize(backing), original)
                val layoutAlignment = if (display.promoted) rightAligned else duetRightAligned
                if (display.timed || display.tokens.any { it.ruby.isNotEmpty() }) {
                    y = addWordVoice(display.tokens, mainSize, backing, layoutAlignment, x, y, available,
                        display.paired, display.timed, promotedOriginal = voice.tokens.takeIf { display.promoted })
                } else {
                    addText(display.text, mainSize, backing, mainWeight(backing),
                        rightAligned = rightAligned, readingPrimary = display.promoted, layoutAlignment = layoutAlignment)
                }
                val staticAnnotationMargin = if (backing) LyricMotion.staticBackgroundAnnotationMarginDp
                    else LyricMotion.staticAnnotationMarginDp
                val annotationWeight = if (isStatic) 500 else 700
                if (display.annotation.isNotBlank()) {
                    val size = resolvedPronunciationTextSize(backing)
                    if (isStatic) y += dp(staticAnnotationMargin)
                    else y += dp(typography.pronunciationLineGapDp)
                    addText(display.annotation, size, backing, annotationWeight, pronunciation = true,
                        rightAligned = rightAligned, layoutAlignment = layoutAlignment)
                    if (!isStatic) y += dp(typography.pronunciationRowPaddingDp)
                }
                if (showTranslation && voice.hasDistinctTranslation()) {
                    val size = typography.sizeForLyricText(resolvedTranslationTextSize(backing), voice.translation)
                    val margin = when {
                        isStatic -> staticAnnotationMargin
                        backing -> LyricMotion.backgroundTranslationMarginDp
                        else -> LyricMotion.karaokeTranslationMarginDp
                    }
                    y += dp(margin)
                    val subtitleTokens = voice.translationTokens
                    val timedSubtitle = isWord && subtitleTokens.any { it.isTimed && it.text.isNotBlank() }
                    if (timedSubtitle) {
                        val paint = lyricPaint(size, annotationWeight).apply {
                            letterSpacing = if (backing) LyricMotion.backgroundAnnotationTrackingEm
                                else LyricMotion.mainAnnotationTrackingEm
                        }
                        y = addWordRows(subtitleTokens, paint, null, null, backing, duetRightAligned,
                            x, y, available, timed = true, translation = true) ?: y
                    } else {
                        addText(voice.translation, size, backing,
                            annotationWeight, translation = true, rightAligned = rightAligned)
                    }
                }
                if (backing) {
                    backingPivotY = (voiceTop + y) / 2f
                    backingWrapperPivotY = if (renderBackgroundAbove) y else voiceTop
                    backingPivotX = if (isWord) {
                        if (wordRightAligned) frameRight else frameLeft
                    } else x + if (rightAligned) available else 0
                }
            }

            if (renderBackgroundAbove) {
                val topBeforeBackground = y
                val padding = sp(resolvedMainTextSize(backing = true)) * .2f
                y += padding
                addVoice(model.background, backing = true)
                y += padding
                backingWrapperPivotY = y
                backgroundAboveHeightPx = y - topBeforeBackground
                backgroundContentHeightPx = backgroundAboveHeightPx
            }
            if (hasLeadingBackground && model != null) {
                // The leading harmony stays in the flex column when its own height collapses.
                y += sp(resolvedMainTextSize(backing = false)) * .3f
            }
            val foregroundTop = y
            when {
                interlude -> y += dp(36f)
                model != null -> addVoice(model.main, backing = false)
                else -> {
                    val size = if (isStatic) typography.scaleTextSize(LyricMotion.staticCreditsSp, baseMainTextSize()) else 22f
                    y += addWriterCredits(credits, size, available, x, y)
                    if (!isStatic && creditsAttribution.isNotBlank()) {
                        if (credits.isNotBlank()) y += sp(22f)
                        addText(creditsAttribution, 15f, backing = false,
                            weight = 400, attribution = true)
                    }
                }
            }
            foregroundBandTop = foregroundTop
            foregroundBandBottom = y
            if (!isStatic && model != null && credits.isNotBlank()) {
                // A separate ink block, not a timed voice: it shares the last row's motion and blur.
                y += dp(24f)
                y += addWriterCredits(credits, 16f, usable, leftInset, y, inline = true)
            }
            if (!isStatic && model != null) {
                val mainRightAligned = if (isWord) wordRightAligned else
                    duetRightAligned ?: startsRtl(model.main.text.ifBlank { model.main.originalText() })
                foregroundPivotX = if (mainRightAligned) frameRight else frameLeft
                foregroundPivotY = (foregroundTop + y) / 2f
            }
            val bottomPadding = dp(if (isStatic) 4f else LyricMotion.karaokeRowBottomPaddingDp)
            val mainBottom = y
            collapsedContentHeight = (mainBottom + bottomPadding - backgroundAboveHeightPx).roundToInt()
            expandedContentHeight = if (!interlude && model != null && hasBackground && backgroundVisible &&
                !renderBackgroundAbove) {
                val mainBlockCount = blocks.size
                if (!isStatic || mainBlockCount > 0) y += dp(if (isStatic) 8f else 22f)
                addVoice(model.background, backing = true)
                if (isStatic && blocks.size == mainBlockCount) collapsedContentHeight else (y + bottomPadding).roundToInt()
            } else if (renderBackgroundAbove) {
                (y + bottomPadding).roundToInt()
            } else collapsedContentHeight
            if (!renderBackgroundAbove && expandedContentHeight != collapsedContentHeight) {
                backgroundContentHeightPx = (expandedContentHeight - collapsedContentHeight).toFloat()
            }
            if (isStatic) applyStaticColors()
            effectInkOutset = blocks.maxOfOrNull { it.paint.textSize * INK_OVERFLOW_EM } ?: 0f
            mainGlowStart = Double.POSITIVE_INFINITY
            backingGlowStart = Double.POSITIVE_INFINITY
            for (block in blocks) {
                for (band in block.bands) {
                    for (glyph in band.glyphs) {
                        val emphasis = glyph.emphasis ?: continue
                        if (!glyph.ink.hasHalo) continue
                        val start = emphasis.timing.delayForCharacter(glyph.index)
                        if (block.backing) backingGlowStart = minOf(backingGlowStart, start)
                        else mainGlowStart = minOf(mainGlowStart, start)
                    }
                }
            }
            return PreparedLayout(
                warmInk = { cache ->
                    for (block in blocks) if (!block.directFixedInk) for (band in block.bands) for (glyph in band.glyphs) {
                        glyph.ink.prewarmIn(cache)
                    }
                },
                warmColdInk = { cache, budget ->
                    for (block in blocks) if (!block.directFixedInk) for (band in block.bands) for (glyph in band.glyphs) {
                        glyph.ink.prewarmBeforeFirstDraw(cache, budget)
                    }
                },
                collectWarmInk = { cache, tasks ->
                    // Live rows share the layout's paint and can change its alpha
                    // during a draw. Copy it before handing raster work to the worker.
                    for (block in blocks) {
                        if (block.directFixedInk) continue
                        val paint = TextPaint(block.paint)
                        for (band in block.bands) for (glyph in band.glyphs) {
                            tasks.add(glyph.ink.collectColdTask(paint, cache))
                        }
                    }
                },
            ) { view ->
                for (block in blocks) view.blocks.add(block.copyForView(view.glyphInk))
                view.mainSweep = mainSweep
                view.backingSweep = backingSweep
                view.mainReadingSweep = mainReadingSweep
                view.backingReadingSweep = backingReadingSweep
                view.mainTranslationSweep = mainTranslationSweep
                view.backingTranslationSweep = backingTranslationSweep
                view.foregroundPivotX = foregroundPivotX
                view.foregroundPivotY = foregroundPivotY
                view.foregroundBandTop = foregroundBandTop
                view.foregroundBandBottom = foregroundBandBottom
                view.backingPivotX = backingPivotX
                view.backingPivotY = backingPivotY
                view.backingWrapperPivotY = backingWrapperPivotY
                view.backgroundAboveHeightPx = backgroundAboveHeightPx
                view.backgroundContentHeightPx = backgroundContentHeightPx
                view.collapsedContentHeight = collapsedContentHeight
                view.expandedContentHeight = expandedContentHeight
                view.effectInkOutset = effectInkOutset
                view.mainGlowStart = mainGlowStart
                view.backingGlowStart = backingGlowStart
            }
        }


        private fun applyStaticColors() {
            for (block in blocks) {
                if (block.translation || block.pronunciation) {
                    block.paint.color = if (block.backing) LyricMotion.staticBackgroundAnnotationColor
                        else LyricMotion.staticAnnotationColor
                } else {
                    block.paint.alpha = when {
                        block.writerCredit -> LyricMotion.secondaryTextAlpha
                        block.backing -> LyricMotion.staticBackgroundAlpha
                        else -> typography.staticMainInkAlpha
                    }
                }
            }
        }

        private fun addWriterCredits(text: String, size: Float, available: Int, x: Float, y: Float, inline: Boolean = false): Int {
            if (text.isBlank()) return 0
            val styled = android.text.SpannableString(text)
            val prefixEnd = text.indexOf('：').takeIf { it >= 0 }?.plus(1) ?: 0
            if (prefixEnd > 0) styled.setSpan(android.text.style.StyleSpan(Typeface.BOLD), 0, prefixEnd,
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            val paint = lyricPaint(size, if (inline) 600 else 400, customize = false)
            val layout = textLayout(styled, paint, available)
            blocks += Block(text, paint, layout, x, y).apply { writerCredit = true }
            return layout.height
        }

        @Suppress("DEPRECATION")
        private fun buildTimedCell(
            block: Block,
            token: LyricToken,
            emphasis: Emphasis?,
            groupIndex: Int,
            floating: Boolean,
        ) {
            val layout = block.layout
            val text = layout.text.toString()
            val divide = floating && (emphasis != null ||
                (token.pronunciation.isNotBlank() && AmllWordMotion.isAmllCjk(token.text)))
            val individual = divide || LyricTextAutospace.GAP_CHAR in text
            val iterator = if (individual) BreakIterator.getCharacterInstance().apply { setText(text) } else null
            var index = 0
            for (row in 0 until layout.lineCount) {
                val band = Band(layout.getLineTop(row).toFloat(), layout.getLineBottom(row).toFloat(),
                    layout.getLineBaseline(row).toFloat())
                block.bands += band
                var at = layout.getLineStart(row)
                var limit = layout.getLineVisibleEnd(row)
                while (limit > at && isSpace(text[limit - 1])) limit--
                var runEnd = at
                while (at < limit) {
                    val codePoint = text.codePointAt(at)
                    if (codePoint == LyricTextAutospace.GAP_CHAR.code || Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint)) {
                        at += Character.charCount(codePoint)
                        continue
                    }
                    val rtl = layout.isRtlCharAt(at)
                    if (at >= runEnd) runEnd = textRunEnd(layout, text, at, limit, rtl)
                    val end = if (iterator == null) runEnd else {
                        val boundary = iterator.following(at)
                        if (boundary > at) minOf(boundary, runEnd) else runEnd
                    }
                    layout.getSelectionPath(at, end, glyphPath)
                    if (row + 1 < layout.lineCount && end == layout.getLineStart(row + 1)) {
                        // A soft-wrap selection also covers the blank edges of both lines.
                        glyphLineClip.rewind()
                        glyphLineClip.addRect(
                            layout.getLineLeft(row), band.top, layout.getLineRight(row), band.bottom, Path.Direction.CW,
                        )
                        glyphPath.op(glyphLineClip, Path.Op.INTERSECT)
                    }
                    glyphPath.computeBounds(glyphBounds, true)
                    val animated = token.isTimed && floating
                    val shadowRadius = (emphasis?.timing?.blur ?: 0f) * .3f * block.paint.textSize
                    val ink = glyphInk.get(
                        text, at, end, rtl, block.paint, glyphBounds.left, glyphBounds.width(),
                        band.top, band.bottom, band.baseline, shadowRadius,
                    )
                    val glyph = Glyph(glyphBounds.left, glyphBounds.width(),
                        emphasis, groupIndex + index, animated,
                        token.begin.toDouble(), (token.end - token.begin).toDouble(), ink)
                    band.glyphs += glyph
                    index++
                    at = end
                }
                if (band.glyphs.isNotEmpty()) {
                    val left = band.glyphs.minOf { it.x }
                    val right = band.glyphs.maxOf { it.x + it.width }
                    band.inkBounds = InkBounds(left, (right - left).coerceAtLeast(1f))
                }
            }
        }

        private fun textRunEnd(layout: StaticLayout, text: String, start: Int, limit: Int, rtl: Boolean): Int {
            var end = start + Character.charCount(text.codePointAt(start))
            while (end < limit && text[end] != LyricTextAutospace.GAP_CHAR && layout.isRtlCharAt(end) == rtl) {
                end += Character.charCount(text.codePointAt(end))
            }
            return end
        }

        private fun buildSweep(
            tokens: List<LyricToken>, cells: Array<TimedCell?>, featherOverride: Float?, inlineBody: Boolean = false,
        ): LyricSweepTrack? {
            val first = tokens.indexOfFirst { it.isTimed && it.text.isNotBlank() }
            if (first < 0) return null
            val words = ArrayList<LyricSweepTrack.Word>()
            var wordIndex = first
            var widths = ArrayList<Float>()
            var segments = emptyList<LyricSweepTrack.Segment>()
            var distance = 0f
            fun appendWord() {
                val token = tokens[wordIndex]
                // The ordinary track also absorbs nearby untimed punctuation into this word.
                val trailingWidth = if (segments.isEmpty()) 0f else
                    widths.sum() - segments.sumOf { it.width.toDouble() }.toFloat()
                val timedParts = if (trailingWidth > 0f) {
                    segments.dropLast(1) + segments.last().let { it.copy(width = it.width + trailingWidth) }
                } else segments
                words += LyricSweepTrack.Word(token.begin, token.end, widths, timedParts)
            }
            for (index in cells.indices) {
                val token = tokens[index]
                if (index > wordIndex && token.isTimed && token.text.isNotBlank()) {
                    appendWord()
                    wordIndex = index
                    widths = ArrayList()
                    segments = emptyList()
                }
                val cell = cells[index] ?: continue
                cell.distance = distance
                distance += cell.width
                // AMLL subdivides CJK carrying inline romanization into equal time slices
                // with measured character advances. Ordinary words use one time slice.
                val bodyParts = if (index == wordIndex) groupedBodyClocks[token] else null
                if (bodyParts != null && cell.width > 0f) {
                    widths.add(cell.width)
                    segments = groupedBodySweepSegments(cell, bodyParts)
                } else if (cell.rubyRuns.isNotEmpty() && index == wordIndex) {
                    if (cell.width > 0f) {
                        widths.add(cell.width)
                        val spaced = LyricTextAutospace.apply(token.text.trim(::isSpace))
                        segments = mappedRubyNoteSegments(token, cell.width) { offset ->
                            val start = offset.toInt().coerceIn(0, token.text.trim(::isSpace).length)
                            val end = (start + 1).coerceAtMost(token.text.trim(::isSpace).length)
                            val a = rubyBaseDistance(cell, spaced.displayOffset(start).toFloat())
                            val b = rubyBaseDistance(cell, spaced.displayEndOffset(end).toFloat())
                            a + (b - a) * (offset - start)
                        }
                    }
                } else if (cell.ruby != null && index == wordIndex) {
                    if (cell.width > 0f) {
                        widths.add(cell.width)
                        segments = rubySweepSegments(cell, cell.ruby, token)
                    }
                } else if (inlineBody && token.pronunciation.isNotBlank() && AmllWordMotion.isAmllCjk(token.text)) {
                    for ((band, bounds) in cell.main.bands.zip(cell.mainBounds)) {
                        if (bounds.width <= 0f) continue
                        var previousEdge = 0f
                        for (glyph in band.glyphs.sortedBy { it.x }) {
                            val edge = (glyph.x + glyph.width - bounds.left) * cell.main.scaleX
                            if (edge > previousEdge) {
                                widths.add(edge - previousEdge)
                                previousEdge = edge
                            }
                        }
                    }
                } else if (cell.width > 0f) {
                    if (tokens[index].isTimed || widths.isEmpty()) widths.add(cell.width)
                    else widths[widths.lastIndex] += cell.width
                }
            }
            appendWord()
            val track = LyricSweepTrack.compile(words) ?: return null
            for (index in cells.indices) {
                val cell = cells[index] ?: continue
                if (cell.width <= 0f) continue
                val token = tokens[index]
                projectSweep(cell, track, featherOverride,
                    inlineCjk = inlineBody && token.pronunciation.isNotBlank() && AmllWordMotion.isAmllCjk(token.text))
            }
            return track
        }

        /** In the combined visual word the body still advances through each original
         * authored timestamp, using actual horizontal text advances for its distance. */
        private fun groupedBodySweepSegments(cell: TimedCell, bodyParts: List<LyricToken>): List<LyricSweepTrack.Segment> {
            val main = cell.main
            val layout = main.layout
            val bounds = cell.mainBounds.singleOrNull()
            val spaced = LyricTextAutospace.apply(main.text)
            val leading = bodyParts.first().text.indexOfFirst { !isSpace(it) }.coerceAtLeast(0)
            val rtl = layout.getParagraphDirection(0) == Layout.DIR_RIGHT_TO_LEFT
            val bodyLength = bodyParts.sumOf { it.text.length + if (it.spaceAfter) 1 else 0 }.coerceAtLeast(1)
            var offset = 0
            var previousEdge = 0f
            return bodyParts.flatMapIndexed { index, part ->
                val partStart = offset
                offset += part.text.length + if (part.spaceAfter) 1 else 0
                val edge = when {
                    index == bodyParts.lastIndex -> cell.width
                    bounds != null && layout.lineCount == 1 -> {
                        val end = spaced.displayOffset((offset - leading).coerceIn(0, main.text.length))
                        val horizontal = layout.getPrimaryHorizontal(end.coerceIn(0, layout.text.length))
                        val distance = if (rtl) bounds.left + bounds.width - horizontal else horizontal - bounds.left
                        (distance * main.scaleX).coerceIn(previousEdge, cell.width)
                    }
                    else -> (cell.width * offset / bodyLength).coerceIn(previousEdge, cell.width)
                }
                val from = previousEdge
                val width = (edge - from).coerceAtLeast(0f)
                val partLeading = part.text.indexOfFirst { !isSpace(it) }.coerceAtLeast(0)
                val partBodyLength = part.text.trim(::isSpace).length.coerceAtLeast(1)
                val rubyParts = mappedRubyNoteSegments(part, width) { local ->
                    if (bounds == null || layout.lineCount != 1 || rtl) width * local / partBodyLength
                    else {
                        val global = (partStart + partLeading - leading + local).coerceIn(0f, main.text.length.toFloat())
                        val start = global.toInt()
                        val end = (start + 1).coerceAtMost(main.text.length)
                        val a = rubyBaseDistance(cell, spaced.displayOffset(start).toFloat())
                        val b = rubyBaseDistance(cell, spaced.displayEndOffset(end).toFloat())
                        (a + (b - a) * (global - start) - from).coerceIn(0f, width)
                    }
                }
                previousEdge = edge
                rubyParts.ifEmpty { listOf(LyricSweepTrack.Segment(part.begin, part.end, width)) }
            }
        }

        /** Preserve the original phonetic note clocks when a Ruby word shares a
         * longer Romanization column. Distances come from its actual base ranges. */
        private fun mappedRubyNoteSegments(token: LyricToken, width: Float,
            distanceAt: (Float) -> Float): List<LyricSweepTrack.Segment> {
            val notes = token.ruby
            if (notes.isEmpty() || width <= 0f) return emptyList()
            val timings = notes.map { note ->
                val begin = note.begin
                val end = note.end
                if (begin != null && end != null && end > begin) begin..end else null
            }
            if (timings.all { it == null } || width <= 0f) return emptyList()
            val body = token.text.trim(::isSpace)
            val inferred = if (notes.all { it.baseStart == null && it.baseEnd == null })
                japaneseRubyPlacement(body, notes.joinToString("") { it.text }) else null
            var previous = 0f
            var offset = 0
            var runStart = 0
            var runEnd = 0
            var runUnits = 0
            var usedUnits = 0
            val advances = notes.mapIndexed { index, note ->
                if (index >= runEnd) {
                    runStart = index
                    runEnd = index + 1
                    while (runEnd < notes.size && notes[runEnd].baseStart == note.baseStart &&
                        notes[runEnd].baseEnd == note.baseEnd) runEnd++
                    runUnits = notes.subList(runStart, runEnd).sumOf { it.text.length }.coerceAtLeast(1)
                    usedUnits = 0
                }
                usedUnits += note.text.length
                offset += note.text.length
                val baseStart = note.baseStart ?: 0
                val baseEnd = note.baseEnd ?: body.length
                val baseOffset = inferred?.baseOffset(offset)
                    ?: baseStart + (baseEnd - baseStart).toFloat() * usedUnits / runUnits
                val edge = if (index == notes.lastIndex) width else distanceAt(baseOffset).coerceIn(previous, width)
                (edge - previous).also { previous = edge }
            }
            return timedRubySegments(token, timings, advances)
        }

        private fun rubySweepSegments(cell: TimedCell, ruby: Block, token: LyricToken): List<LyricSweepTrack.Segment> {
            val timings = token.ruby.map { note ->
                val begin = note.begin
                val end = note.end
                if (begin != null && end != null && end > begin) begin..end else null
            }
            if (timings.all { it == null }) return emptyList()
            val unitCount = ruby.text.length
            val rubyBounds = ruby.bands.singleOrNull()?.inkBounds?.takeIf { it.width > 0f }
            val physical = rubyBounds != null && ruby.layout.getParagraphDirection(0) == Layout.DIR_LEFT_TO_RIGHT
            var offset = 0
            var previousEdge = 0f
            val advances = token.ruby.mapIndexed { index, note ->
                offset += note.text.length
                val edge = when {
                    index == token.ruby.lastIndex -> cell.width
                    cell.rubyPlacement != null -> rubyBaseDistance(cell, cell.rubyPlacement.baseOffset(offset))
                        .coerceIn(previousEdge, cell.width)
                    physical && cell.sharesColumn && !rubyOverhangsColumn(cell, ruby) -> (ruby.x - cell.columnLeft + ruby.layout.getPrimaryHorizontal(offset) * ruby.scaleX)
                        .coerceIn(previousEdge, cell.width)
                    physical -> with(checkNotNull(rubyBounds)) {
                        (cell.width * (ruby.layout.getPrimaryHorizontal(offset) - left) / width)
                            .coerceIn(previousEdge, cell.width)
                    }
                    else -> cell.width * offset / unitCount
                }
                (edge - previousEdge).also { previousEdge = edge }
            }

            return timedRubySegments(token, timings, advances)
        }

        private fun timedRubySegments(token: LyricToken, timings: List<LongRange?>,
            advances: List<Float>): List<LyricSweepTrack.Segment> {
            val result = ArrayList<LyricSweepTrack.Segment>(timings.size)
            var time = token.begin
            var index = 0
            while (index < timings.size) {
                val authored = timings[index]
                if (authored != null) {
                    val start = authored.first.coerceIn(time, token.end)
                    val end = authored.last.coerceIn(start, token.end)
                    if (advances[index] > 0f) result += LyricSweepTrack.Segment(start, end, advances[index])
                    time = end
                    index++
                    continue
                }
                // Lay out an untimed run in the room available before the next authored note.
                var next = index + 1
                while (next < timings.size && timings[next] == null) next++
                val end = (timings.getOrNull(next)?.first ?: token.end).coerceIn(time, token.end)
                val duration = end - time
                val runWidth = (index until next).sumOf { advances[it].toDouble() }
                var covered = 0.0
                var start = time
                while (index < next) {
                    val width = advances[index++]
                    if (width <= 0f) continue
                    covered += width
                    val boundary = time + (duration * covered / runWidth).roundToLong()
                    result += LyricSweepTrack.Segment(start, boundary, width)
                    start = boundary
                }
                time = end
            }
            return result
        }

        private fun projectSweep(cell: TimedCell, track: LyricSweepTrack, featherOverride: Float?, inlineCjk: Boolean) {
            val main = cell.main
            val firstBand = main.bands.first()
            // Each AMLL word mask gets a feather half the body line box's height.
            val feather = featherOverride ?: if (cell.sharesColumn) {
                (main.paint.descent() - main.paint.ascent()) * WORD_FADE_WIDTH
            } else (firstBand.bottom - firstBand.top) * WORD_FADE_WIDTH
            val characterCount = main.bands.sumOf { it.glyphs.size }.coerceAtLeast(1)
            var distanceBefore = cell.distance
            for (index in main.bands.indices) {
                val band = main.bands[index]
                val bounds = cell.mainBounds[index]
                if (bounds.width <= 0f) continue
                val origin = if (cell.sharesColumn) (cell.columnLeft - main.x) / main.scaleX else bounds.left
                val bandWidth = bounds.width * main.scaleX
                band.sweep = LyricSweepBand(origin, distanceBefore, feather, main.scaleX)
                if (inlineCjk) {
                    for (glyph in band.glyphs) {
                        // Only the ordinary float follows the mask. Emphasis has its own word timing.
                        if (glyph.emphasis != null) continue
                        val distance = distanceBefore + (glyph.x - origin) * main.scaleX
                        glyph.liftDuration /= characterCount
                        glyph.liftStart = track.firstTimeAt(distance, feather) ?: glyph.liftStart
                    }
                }
                distanceBefore += bandWidth
            }

            cell.ruby?.let { projectAnnotationSweep(cell, it, feather) }
            for ((block, run) in cell.rubyRuns) {
                val bounds = block.bands.singleOrNull()?.inkBounds ?: continue
                if (bounds.width <= 0f) continue
                val from = rubyBaseDistance(cell, run.baseStart.toFloat())
                val to = rubyBaseDistance(cell, run.baseEnd.toFloat())
                if (to > from) block.bands.single().sweep = LyricSweepBand(bounds.left, cell.distance + from, feather,
                    (to - from) / bounds.width)
            }
        }

        private fun rubyBaseDistance(cell: TimedCell, offset: Float): Float {
            val layout = cell.main.layout
            val start = offset.toInt().coerceIn(0, layout.text.length)
            val end = (start + 1).coerceAtMost(layout.text.length)
            val a = layout.getPrimaryHorizontal(start)
            val b = layout.getPrimaryHorizontal(end)
            val position = a + (b - a) * (offset - start)
            val origin = if (cell.sharesColumn) (cell.columnLeft - cell.main.x) / cell.main.scaleX
                else cell.mainBounds.singleOrNull()?.left ?: 0f
            return ((position - origin) * cell.main.scaleX).coerceIn(0f, cell.width)
        }

        private fun rubyOverhangsColumn(cell: TimedCell, ruby: Block): Boolean =
            ruby.x < cell.columnLeft - .5f ||
                ruby.x + ruby.layout.width * ruby.scaleX > cell.columnLeft + cell.width + .5f

        private fun projectAnnotationSweep(cell: TimedCell, ruby: Block, feather: Float) {
            val placement = cell.rubyPlacement
            val bounds = ruby.bands.singleOrNull()?.inkBounds
            if (placement != null && bounds != null && bounds.width > 0f) {
                val from = rubyBaseDistance(cell, placement.baseStart.toFloat())
                val to = rubyBaseDistance(cell, placement.baseEnd.toFloat())
                if (to > from) {
                    ruby.bands.single().sweep = LyricSweepBand(bounds.left, cell.distance + from, feather, (to - from) / bounds.width)
                    return
                }
            }
            if (cell.sharesColumn && !rubyOverhangsColumn(cell, ruby)) {
                val origin = (cell.columnLeft - ruby.x) / ruby.scaleX
                ruby.bands.single().sweep = LyricSweepBand(origin, cell.distance, feather, ruby.scaleX)
                return
            }
            val rubyWidth = ruby.bands.sumOf { it.inkBounds.width.toDouble() }.toFloat()
            if (rubyWidth <= 0f) return
            // Ruby keeps the entire base interval, including authored slices, even
            // when the annotation is wider than its base or wraps into several bands.
            val rubyScale = cell.width / rubyWidth
            var rubyStart = cell.distance
            for (band in ruby.bands) {
                val bounds = band.inkBounds
                if (bounds.width <= 0f) continue
                band.sweep = LyricSweepBand(bounds.left, rubyStart, feather, rubyScale)
                rubyStart += bounds.width * rubyScale
            }
        }


    }

    override fun draw(canvas: Canvas) {
        // Release the temporary layer before recording a new frame, never during its recording.
        if (annotationReflow?.let { reduceMotion || it.progress(SystemClock.uptimeMillis()) >= 1f } == true) {
            clearAnnotationReflow()
            applyRowEffectProperties()
        }
        if (!usesExpandedRowEffect) {
            // Record row content independently of the platform alpha property. Skipping
            // here can retain an empty hardware display list when the row becomes visible.
            super.draw(canvas)
            return
        }
        // Like AMLL's overflow-clip-margin, this affects the paint box only.
        // Include the blur kernel as well so a fading lyric can keep its glow.
        val outset = inkOutsetPx
        val contentBottom = maxOf(if (backingOverflows) maxOf(height, expandedContentHeight) else height, annotationReflow?.previousHeight ?: 0)
        if (Build.VERSION.SDK_INT >= 31 && canvas.isHardwareAccelerated) {
            traced("LyricKt.rowEffectRecord") {
                val layer = effectLayer ?: RowEffectLayer().also { effectLayer = it }
                val recording = layer.begin(width, contentBottom, outset, wrapperOpacity)
                try {
                    super.draw(recording)
                } finally {
                    layer.end()
                }
                layer.draw(canvas)
            }
        } else {
            traced("LyricKt.rowEffectSoftware") {
                val layer = canvas.saveLayerAlpha(-outset.toFloat(), -outset.toFloat(),
                    (width + outset).toFloat(), (contentBottom + outset).toFloat(),
                    (255f * wrapperOpacity).roundToInt())
                super.draw(canvas)
                canvas.restoreToCount(layer)
            }
        }
    }

    @RequiresApi(31)
    private class RowEffectLayer {
        private val node = RenderNode("LyricKt.rowEffects")

        fun setBlur(effect: RenderEffect?) {
            node.setRenderEffect(effect)
        }

        fun begin(width: Int, height: Int, outset: Int, opacity: Float): Canvas {
            node.setPosition(-outset, -outset, width + outset, height + outset)
            node.alpha = opacity
            return node.beginRecording().apply { translate(outset.toFloat(), outset.toFloat()) }
        }

        fun end() = node.endRecording()
        fun draw(canvas: Canvas) = canvas.drawRenderNode(node)
        fun clear() {
            if (node.hasDisplayList()) node.discardDisplayList()
        }
    }


    override fun onDraw(canvas: Canvas) {
        if (interlude) return
        if (centeredRowHighlight == null && (heldLyricFocus || seekHighlightAtMs >= 0)) {
            val elapsed = SystemClock.uptimeMillis() - seekHighlightAtMs
            val alpha = if (heldLyricFocus) .15f else lyricSeekHighlightAlpha(elapsed, reduceMotion)
            if (alpha > 0f && width > 0 && height > 0) {
                seekHighlightPaint.alpha = (255 * alpha).roundToInt()
                val inset = pressInsetFor(width).toFloat()
                val radius = dp(9f)
                canvas.drawRoundRect(inset, 0f, width - inset, height.toFloat(), radius, radius, seekHighlightPaint)
                if (!heldLyricFocus) postInvalidateOnAnimation()
            }
        }
        traced("LyricKt.inkDraw") { drawLyric(canvas) }
    }

    private inline fun <T> traced(section: String, block: () -> T): T {
        val tracing = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && Trace.isEnabled()
        if (tracing) Trace.beginSection(section)
        return try {
            block()
        } finally {
            if (tracing) Trace.endSection()
        }
    }

    private fun drawLyric(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        val motion = annotationReflow
        val annotationProgress = motion?.progress(now) ?: 1f
        updateBackingMotion(now)
        val expandingBacking = backgroundVisible && (!backingTargetVisible || backgroundSlide.moving())
        val backingAlpha = currentBackingAlpha(now)
        val reveal = currentBackingReveal(now)
        // Match the leading harmony's visual reveal to the space it takes in the list.
        if (backgroundAbove && backgroundVisible && contentHeight(reveal) != measuredHeight) {
            onContentLayoutChanged()
            requestLayout()
        }
        val backingWrapperScale = .8f + .2f * reveal
        val backingScale = backingLineScale.current(now)
        val backingSlide = backgroundSlide.current(now)
        val backingTranslation = backingSlide / 100f * backgroundContentHeightPx
        // Timed plain text gets its emphasis from the row opacity, including Ruby glyphs.
        val lineTimed = !isWord && !isStatic
        val mainFocusInk = if (heldLyricFocus) 1f else currentAlpha(now)
        val backingFocusInk = backingInk.sample(now)
        val mainPalette = LyricSweepPalette(mainFocusInk,
            backing = false, solid = lineTimed || heldLyricFocus,
            // Mixed LRC documents can contain a genuine line-only verse among word-timed rows.
            // Use the same row fade, but no word sweep means the entire active line is bright.
            focusedBaseOpacity = if (isWord && mainSweep == null && mainReadingSweep == null) 1f else typography.focusedWordBaseOpacity)
        val backingPalette = LyricSweepPalette(backingFocusInk, backing = true, solid = lineTimed,
            focusedBaseOpacity = if (isWord && backingSweep == null && backingReadingSweep == null) 1f else .2f)
        // Subtitles share the row's focus fade, independently of their optional word sweep.
        // Keep the previous resting ink and a modest focus lift; line-timed rows already
        // crossfade through the wrapper opacity, so do not apply a second focus fade there.
        val translationRestingOpacity = .3f
        val translationFocusedOpacity = maxOf(.4f, typography.focusedWordBaseOpacity)
        fun translationAlpha(backing: Boolean): Int {
            val focus = if (lineTimed) 0f else if (backing) backingFocusInk else mainFocusInk
            val ink = translationRestingOpacity + (translationFocusedOpacity - translationRestingOpacity) * focus
            return (255f * ink * if (backing) .4f else 1f).roundToInt()
        }
        val mainTranslationPalette = if (mainTranslationSweep == null && motion == null) mainPalette else LyricSweepPalette(mainFocusInk,
            backing = false, solid = heldLyricFocus, focusedBaseOpacity = translationFocusedOpacity, restingOpacity = translationRestingOpacity)
        val backingTranslationPalette = if (backingTranslationSweep == null && motion == null) backingPalette else LyricSweepPalette(backingFocusInk,
            backing = true, focusedBaseOpacity = translationFocusedOpacity, restingOpacity = translationRestingOpacity)
        val mainTime = mainRetirement?.mediaTime ?: position
        val backingTime = backingRetirement?.mediaTime ?: position
        val sampleMain = !heldLyricFocus && !lineTimed && mainPalette.maskBright != 0
        val sampleBacking = !lineTimed && backingAlpha > 0f && backingPalette.maskBright != 0
        val mainSample = if (sampleMain) mainSweep?.sample(mainTime) else null
        val mainReadingSample = if (sampleMain) mainReadingSweep?.sample(mainTime) else null
        val backingSample = if (sampleBacking) backingSweep?.sample(backingTime) else null
        val backingReadingSample = if (sampleBacking) backingReadingSweep?.sample(backingTime) else null
        val mainTranslationSample = if (sampleMain) mainTranslationSweep?.sample(mainTime) else null
        val backingTranslationSample = if (sampleBacking) backingTranslationSweep?.sample(backingTime) else null
        val scale = if (isStatic) 1f else currentScale(now)
        // Match the upper XBG's spring-driven margin. Its fade is independent of geometry.
        val backgroundAboveShift = -backgroundAboveHeightPx * (1f - reveal)
        centeredRowHighlight?.let { shape ->
            val elapsed = now - seekHighlightAtMs
            val flash = lyricSeekHighlightAlpha(elapsed, reduceMotion)
            val alpha = if (heldLyricFocus) .15f else flash
            if (alpha > 0f && line != null && foregroundBandBottom > foregroundBandTop && width > 0) {
                val band = lyricHighlightBand(
                    foregroundBandTop, foregroundBandBottom, scale, backgroundAboveShift,
                    dp(theme.centeredRowHighlightPaddingDp),
                )
                val left = pressInsetFor(width)
                shape.setBounds(left, band.top.roundToInt(), width - left, band.bottom.roundToInt())
                shape.alpha = (255f * alpha).roundToInt()
                shape.draw(canvas)
                if (!heldLyricFocus && flash > 0f) postInvalidateOnAnimation()
            }
        }
        val saved = canvas.save()
        val wordContainerMode = !isStatic && line != null
        var activeVoiceBacking: Boolean? = null
        var activeVoiceSaved = saved
        fun switchVoice(backing: Boolean) {
            if (activeVoiceBacking == backing) return
            if (activeVoiceBacking != null) canvas.restoreToCount(activeVoiceSaved)
            activeVoiceBacking = backing
            activeVoiceSaved = canvas.save()
            if (backing) {
                // Keep the fading lower voice drawable after its layout slot is released.
                val backingBottom = maxOf(height, expandedContentHeight) + effectInkOutset
                if (expandingBacking) canvas.clipRect(-effectInkOutset, -effectInkOutset,
                    width + effectInkOutset, backingBottom)
                if (backingAlpha < 1f) canvas.saveLayerAlpha(-effectInkOutset, -effectInkOutset,
                    width + effectInkOutset, backingBottom,
                    (255 * backingAlpha).roundToInt())
                canvas.translate(0f, backingTranslation + backgroundAboveShift)
                if (wordContainerMode) {
                    canvas.scale(backingWrapperScale, backingWrapperScale, backingPivotX, backingWrapperPivotY)
                    canvas.scale(backingScale, backingScale, backingPivotX, backingPivotY)
                }
            } else if (wordContainerMode) {
                canvas.translate(0f, backgroundAboveShift)
                canvas.scale(scale, scale, foregroundPivotX, foregroundPivotY)
            }
        }
        var hasRetiringMotion = false
        for (blockIndex in 0 until (motion?.items?.size ?: blocks.size)) {
            val entry = motion?.items?.get(blockIndex)
            val block = entry?.block ?: blocks[blockIndex]
            val pose = entry?.from?.lerp(entry.to, annotationProgress)
            val annotationOpacity = pose?.alpha ?: 1f
            if (annotationOpacity <= 0f) continue
            if (block.backing) {
                if (!backgroundVisible || backingAlpha <= 0f) continue
            }
            // Main-XBG build order can put either voice first, so both switches must unwind the prior scope.
            switchVoice(block.backing)
            val shifted = canvas.save()
            if (!wordContainerMode) {
                canvas.scale(scale, scale, block.pivotX, block.pivotY)
                if (block.backing) canvas.scale(backingScale, backingScale, backingPivotX, backingPivotY)
            }
            canvas.translate(pose?.x ?: block.x, pose?.y ?: block.y)
            if (block.scaleX != 1f) canvas.scale(block.scaleX, 1f)
            if (isStatic) {
                block.layout.draw(canvas)
            } else if (block.bands.isEmpty()) {
                val baseAlpha = when {
                    block.writerCredit -> if (line == null) LyricMotion.secondaryTextAlpha
                        else inlineWriterCreditAlpha(currentAlpha(now))
                    block.attribution -> LyricMotion.secondaryTextAlpha
                    // Untimed pronunciation is part of the voice, not a translation. It shares the row ink/opacity. 
                    // Paired word readings already use their own synchronized timed mask below.
                    block.translation -> translationAlpha(block.backing)
                    block.backing -> backingPalette.bright
                    else -> mainPalette.bright
                }
                block.paint.alpha = (baseAlpha * annotationOpacity).roundToInt()
                if (block.attribution && attributionBadge != null) {
                    val badgeWidth = dp(18f).roundToInt()
                    val badgeLeft = if (layoutDirection == LAYOUT_DIRECTION_RTL) block.layout.width else -badgeWidth
                    attributionBadge.setBounds(badgeLeft, 0, badgeLeft + badgeWidth, dp(20f).roundToInt())
                    attributionBadge.draw(canvas)
                }
                block.layout.draw(canvas)
                block.paint.alpha = 255
            } else {
                val voiceSample = if (block.backing) backingSample else mainSample
                val readingSample = if (block.backing) backingReadingSample else mainReadingSample
                val sample = if (entry?.outgoing == true) {
                    if (if (block.backing) sampleBacking else sampleMain) entry.oldSweep?.sample(if (block.backing) backingTime else mainTime) else null
                } else if (block.translation) {
                    if (block.backing) backingTranslationSample else mainTranslationSample
                } else if (block.pronunciation) readingSample else voiceSample
                val palette = if (block.translation) {
                    if (block.backing) backingTranslationPalette else mainTranslationPalette
                } else if (block.backing) backingPalette else mainPalette
                val retirement = if (block.backing) backingRetirement else mainRetirement
                val active = if (block.backing) backingHighlighted else emphasized
                for (bandIndex in block.bands.indices) {
                    hasRetiringMotion = paintBand(canvas, block, block.bands[bandIndex], sample, palette,
                        active, retirement, now, annotationOpacity) ||
                        hasRetiringMotion
                }
            }
            canvas.restoreToCount(shifted)
        }
        if (activeVoiceBacking != null) canvas.restoreToCount(activeVoiceSaved)
        canvas.restoreToCount(saved)
        if (!reduceMotion && (motion != null || hasRetiringMotion || expandingBacking ||
                lineScale.moving() || (backgroundVisible && backingLineScale.moving()) ||
                mainInk.moving(now) || backingInk.moving(now) ||
                backingMotionActive)) postInvalidateOnAnimation()
    }

    private fun paintBand(
        canvas: Canvas,
        block: Block,
        band: Band,
        sample: LyricSweepSample?,
        palette: LyricSweepPalette,
        active: Boolean,
        retirement: WordRetirement?,
        now: Long,
        annotationOpacity: Float = 1f,
    ): Boolean {
        if (band.glyphs.isEmpty()) return false
        val em = block.paint.textSize
        val pad = em * INK_OVERFLOW_EM
        val left = band.inkBounds.left - pad
        val top = band.top - pad
        val right = band.inkBounds.left + band.inkBounds.width + pad
        val bottom = band.bottom + pad
        val ordinaryTime = retirement?.mediaTime?.toDouble() ?: position.toDouble()
        val returningFor = if (retirement == null) 0L else (now - retirement.startedAt).coerceAtLeast(0L)
        // The sweep parks at the release position, ordinary float reverses, and the
        // already-started emphasis keeps its own clock after the row starts dimming.
        val emphasisTime = ordinaryTime + returningFor
        val animated = !reduceMotion && (active || retirement != null)
        val textureAlpha = applyInkMask(texturePaint, band.sweep, sample,
            (palette.bright * annotationOpacity).roundToInt(), (palette.dark * annotationOpacity).roundToInt(), left, right)
        val gradient = texturePaint.shader
        if (block.directFixedInk) {
            // A native single-line layout already shapes and caches this text on the
            // renderer. Apply exactly the existing sweep/opacity to the text paint,
            // rather than changing HDR bitmap shader uniforms for each fixed note.
            val paint = block.paint
            val oldAlpha = paint.alpha
            val oldShader = paint.shader
            try {
                paint.shader = gradient
                paint.alpha = textureAlpha
                block.layout.draw(canvas)
            } finally {
                paint.alpha = oldAlpha
                paint.shader = oldShader
                texturePaint.shader = null
            }
            return false
        }
        // The resting copy in AMLL has no shadow. Giving the glow its resting
        // alpha would keep a visible halo right up to the end of the fade.
        val glowAlpha = when {
            !animated || band.glyphs.first().emphasis == null || palette.maskBright == 0 -> 0
            palette.dim == 0 && palette.dark == palette.maskDark -> {
                glowPaint.shader = gradient
                textureAlpha
            }
            else -> applyInkMask(glowPaint, band.sweep, sample,
                (palette.maskBright * annotationOpacity).roundToInt(), (palette.maskDark * annotationOpacity).roundToInt(), left, right)
        }
        val saved = canvas.save()
        canvas.clipRect(left, top, right, bottom)
        val pivotY = band.baseline + (block.paint.ascent() + block.paint.descent()) / 2f
        val warmHalo = canvas.isHardwareAccelerated && !reduceMotion
        var hasRetiringMotion = false
        for (glyphIndex in band.glyphs.indices) {
            val glyph = band.glyphs[glyphIndex]
            val emphasis = glyph.emphasis
            val animationEnabled = glyph.animated && animated
            val emphasisStart = emphasis?.timing?.delayForCharacter(glyph.index) ?: Double.POSITIVE_INFINITY
            val emphasisFrame = if (emphasis != null && animationEnabled && ordinaryTime > emphasisStart) {
                if (retirement != null && emphasisTime - emphasisStart < emphasis.timing.floatDurationMs) {
                    hasRetiringMotion = true
                }
                AmllWordMotion.emphasis(emphasisTime, emphasis.timing, glyph.index, emphasis.count, block.backing)
            } else null
            val lift = if (emphasis == null && animationEnabled) {
                // Only the animation named float-word is reversed by the AMLL line on disable.
                val sampleTime = if (retirement == null) ordinaryTime else minOf(ordinaryTime, glyph.liftEnd) - returningFor
                if (sampleTime > glyph.liftStart) {
                    if (retirement != null) hasRetiringMotion = true
                    AmllWordMotion.normalFloatYEm(sampleTime, glyph.liftStart, glyph.liftDuration, block.backing)
                } else 0f
            } else 0f
            val scale = emphasisFrame?.scale ?: 1f
            val shiftX = if (emphasisFrame == null) 0f else
                (glyph.x + glyph.width / 2f) * (1f - scale) + em * emphasisFrame.translateXEm * scale
            val shiftY = if (emphasisFrame == null) em * lift else
                pivotY * (1f - scale) + em * (emphasisFrame.floatYEm + emphasisFrame.translateYEm * scale)
            if (emphasisFrame != null && glowAlpha != 0) {
                glyph.ink.drawHalo(canvas, glowPaint, glowAlpha, emphasisFrame.glowAlpha,
                    em * emphasisFrame.glowRadiusEm, scale, shiftX, shiftY, retainTexture = keepGlyphTextures)
            } else glyph.ink.releaseHalo()
            // ALPHA_8 glyphs use the shader directly. A color glyph needs a mask over
            // its existing colors only while the feather passes through its band.
            val colorLayer = if (gradient != null && glyph.ink.colorGlyph) {
                texturePaint.shader = null
                canvas.saveLayer(left, top, right, bottom, null)
            } else -1
            glyph.ink.drawBody(canvas, texturePaint, textureAlpha, scale, shiftX, shiftY,
                warmHalo = warmHalo, retainTexture = keepGlyphTextures)
            if (colorLayer != -1) {
                mask.shader = gradient
                canvas.drawRect(left, top, right, bottom, mask)
                mask.shader = null
                canvas.restoreToCount(colorLayer)
                texturePaint.shader = gradient
            }
        }
        texturePaint.shader = null
        glowPaint.shader = null
        canvas.restoreToCount(saved)
        return hasRetiringMotion
    }

    /** Projects the same moving feather into each band with fixed brightness levels. */
    private fun applyInkMask(
        paint: Paint,
        sweep: LyricSweepBand?,
        sample: LyricSweepSample?,
        brightAlpha: Int,
        darkAlpha: Int,
        left: Float,
        right: Float,
    ): Int {
        paint.shader = null
        if (sweep == null || sample == null || brightAlpha == darkAlpha) return darkAlpha
        val center = sweep.center(sample)
        val fadeLeft = center - sweep.halfFeather
        val fadeRight = center + sweep.halfFeather
        if (fadeRight <= left) return darkAlpha
        if (fadeLeft >= right) return brightAlpha
        paint.shader = LinearGradient(fadeLeft, 0f, fadeRight, 0f,
            Color.argb(brightAlpha, 255, 255, 255), Color.argb(darkAlpha, 255, 255, 255), Shader.TileMode.CLAMP)
        return 255
    }

    companion object {
        internal fun timedLayoutInput(
            width: Int, line: LyricLine?, timing: String, typography: LyricTypography,
            fontWeight: Int, typefaceRevision: Int, backgroundAbove: Boolean, translation: Boolean,
            pronunciation: Boolean, breaks: Map<String, LyricWordBreaks>, protectedPhrases: Set<String>,
            layoutDirection: Int, displayMetrics: android.util.DisplayMetrics,
            credits: String = "", attribution: String = "", expandBackground: Boolean = false,
        ): LayoutInput {
            val voices = listOfNotNull(line?.main, line?.background)
            val translationVisible = translation && voices.any { it.hasDistinctTranslation() }
            val pronunciationVisible = pronunciation && voices.any { voice ->
                voice.pronunciation.isNotBlank() || timing == "Word" &&
                    voice.tokens.any { it.isTimed && it.text.isNotBlank() } &&
                    voice.tokens.any { it.pronunciation.isNotBlank() }
            }
            val static = timing == "None"
            val hasBackground = line?.background?.let { voice ->
                voice.text.isNotBlank() || voice.tokens.any { it.text.isNotBlank() } ||
                    static && (voice.translation.isNotBlank() || voice.pronunciation.isNotBlank())
            } == true
            val metrics = android.util.DisplayMetrics().apply { setTo(displayMetrics) }
            return LayoutInput(width, line, timing, credits, attribution, false, typography, fontWeight,
                typefaceRevision, backgroundAbove, hasBackground && (static || expandBackground), hasBackground,
                translationVisible, pronunciationVisible,
                breaks, protectedPhrases, layoutDirection, metrics)
        }

        internal fun prepareLayout(input: LayoutInput, context: Context, theme: LyricInkTheme,
            glyphInk: LyricGlyphInk.Cache): PreparedLayout =
            LayoutBuilder(input, context, theme, glyphInk).build()

        const val KARAOKE_ROW_MARGIN_DP = 20f
        const val INK_OVERFLOW_EM = .5f
        const val STATIC_LINE_HEIGHT_SP = 26f
        const val WORD_FADE_WIDTH = .5f
        // MusicPlus AMLL's edge punctuation for inline pronunciation.
        const val INLINE_ALIGNMENT_PUNCTUATION =
            "‥…、。「」『』【】〔〗！（），．：；？［］｛｝"
        val inlineAlignmentLetter = Regex("[\\p{L}\\p{N}]")
        const val BACKGROUND_OPACITY_MS = 300L
        const val BACKGROUND_EXIT_CHECK_MS = 50L
        val wordSpace = Regex("[\\s\\p{Z}]+")
    }
}

private fun LyricVoice.originalText() = tokens.asText().ifBlank { text }

private fun LyricVoice.hasDistinctTranslation(): Boolean =
    translation.isNotBlank() && !translation.equals(text.ifBlank { originalText().trim() }, ignoreCase = true)

internal fun timedReadingTokens(source: List<LyricToken>): List<LyricToken> = buildList {
    for (token in source) {
        val group = token.pronunciationGroup
        val readingBegin = group?.begin ?: token.begin
        val readingEnd = group?.end ?: token.end
        val reading = token.pronunciation
        if (reading.isEmpty()) continue
        if (isNotEmpty() && !isSpace(last().text.last()) && !isSpace(reading.first())) {
            add(LyricToken(readingBegin, readingBegin, " "))
        }
        val length = reading.count { !isSpace(it) }
        val duration = (readingEnd - readingBegin).coerceAtLeast(0L)
        val unit = if (length > 0) duration.toDouble() / length else 0.0
        var offset = 0
        for (part in wordAndSpace.findAll(reading)) {
            val text = part.value
            val begin = readingBegin + (offset * unit).roundToLong()
            offset += text.count { !isSpace(it) }
            val end = readingBegin + (offset * unit).roundToLong()
            add(LyricToken(begin, end, text))
        }
    }
}

internal fun primaryReadingTokens(source: List<LyricToken>): List<LyricToken> = buildList {
    for (token in source) {
        val reading = token.pronunciation.takeIf { token.text.isNotBlank() && it.isNotBlank() }
        val text = if (reading == null) token.text else {
            val leading = token.text.takeWhile(::isSpace)
            val trailing = token.text.takeLastWhile(::isSpace)
            buildString {
                if (!isSpace(reading.first()) || '\n' in leading) append(leading)
                append(reading)
                if (!isSpace(reading.last()) || '\n' in trailing) append(trailing)
            }
        }
        val original = token.text + if (token.spaceAfter) " " else ""
        add(token.copy(text = text, pronunciation = original, ruby = emptyList()))
    }
}

internal fun List<LyricToken>.asText() = buildString {
    for (token in this@asText) {
        append(token.text)
        if (token.spaceAfter) append(' ')
    }
}

private fun isSpace(char: Char) = Character.isWhitespace(char) || Character.isSpaceChar(char)
private val wordAndSpace = Regex("[\\s\\p{Z}]+|[^\\s\\p{Z}]+")

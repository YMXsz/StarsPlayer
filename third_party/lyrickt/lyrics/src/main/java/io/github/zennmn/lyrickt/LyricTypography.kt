package io.github.zennmn.lyrickt

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.util.DisplayMetrics
import android.util.TypedValue

/** Horizontal placement within a word column when timed pronunciation is shown. */
public enum class InlinePronunciationLayout {
    /** Centers the original text and its pronunciation within the column. */
    CENTERED,

    /** Aligns to the column's start and keeps Ruby centered over its base. */
    AMLL,
}

/**
 * Optional host dimensions for [NativeLyricsView]. Null values use the built-in layout
 * for the current lyric type. Font sizes are in sp. Spacing and physical left/right
 * insets are in dp. [textSizeOffsetSp] adjusts the lead size and scales all lyric text
 * proportionally. [lineSpacingOffsetDp] adjusts the resolved row spacing.
 * [inheritBackgroundAnnotationSizes] lets the backing voice use explicitly set lead
 * annotation sizes when it has no override of its own.
 * [inlinePronunciationLayout] applies to timed pronunciation in both voices.
 * [pronunciationAsPrimary] gives timed word readings or a line reading the primary
 * text style. The pronunciation annotation toggle then shows the original as small text
 * for each voice where a reading is promoted.
 */
public data class LyricTypography(
    val mainTextSizeSp: Float? = null,
    val backgroundTextSizeSp: Float? = null,
    val translationTextSizeSp: Float? = null,
    val pronunciationTextSizeSp: Float? = null,
    val lineSpacingDp: Float? = null,
    val leftContentInsetDp: Float? = null,
    val rightContentInsetDp: Float? = null,
    val backgroundTranslationTextSizeSp: Float? = null,
    val backgroundPronunciationTextSizeSp: Float? = null,
    val inlinePronunciationLayout: InlinePronunciationLayout = InlinePronunciationLayout.CENTERED,
    val inheritBackgroundAnnotationSizes: Boolean = true,
    val textSizeOffsetSp: Float = 0f,
    val lineSpacingOffsetDp: Float = 0f,
    val pronunciationAsPrimary: Boolean = false,
    // Use the same row height, center, and spacing as a single timed lyric line.
    val alignInterludeToLyricLine: Boolean = false,
    val staticMainWeight: Int = 600,
    val staticMainInkAlpha: Int = LyricMotion.staticMainAlpha,
    /** Opacity before the sweep reaches a word on the focused row. */
    val focusedWordBaseOpacity: Float = .2f,
    /** Optional size multiplier for lyric lines written entirely in Latin script. */
    val latinTextSizeScale: Float = 1f,
    val inlinePronunciationPaddingEm: Float = .15f,
    val pronunciationLineGapDp: Float = 0f,
    val pronunciationRowPaddingDp: Float = LyricMotion.pronunciationRowPaddingDp,
) {
    init {
        require(listOfNotNull(mainTextSizeSp, backgroundTextSizeSp, translationTextSizeSp,
            pronunciationTextSizeSp, backgroundTranslationTextSizeSp, backgroundPronunciationTextSizeSp)
            .all { it.isFinite() && it > 0f }) { "Lyric text sizes must be finite and positive" }
        require(listOfNotNull(lineSpacingDp, leftContentInsetDp, rightContentInsetDp)
            .all { it.isFinite() && it >= 0f }) { "Lyric spacing and insets must be finite and nonnegative" }
        require(listOf(inlinePronunciationPaddingEm, pronunciationLineGapDp, pronunciationRowPaddingDp)
            .all { it.isFinite() && it >= 0f })
        require(staticMainWeight in 1..1000 && staticMainInkAlpha in 0..255)
        require(focusedWordBaseOpacity in 0f..1f)
        require(latinTextSizeScale.isFinite() && latinTextSizeScale > 0f)
        require(textSizeOffsetSp.isFinite() && lineSpacingOffsetDp.isFinite()) {
            "Lyric typography offsets must be finite"
        }
    }
}

internal fun LyricTypography.scaleTextSize(sizeSp: Float, baseMainSp: Float): Float {
    if (textSizeOffsetSp == 0f) return sizeSp
    val scale = ((baseMainSp + textSizeOffsetSp) / baseMainSp).coerceAtLeast(.5f)
    return (sizeSp * scale).coerceAtLeast(1f)
}

internal fun LyricTypography.sizeForLyricText(sizeSp: Float, text: String): Float {
    if (latinTextSizeScale == 1f) return sizeSp
    var hasLatinLetter = false
    var index = 0
    while (index < text.length) {
        val codePoint = text.codePointAt(index)
        index += Character.charCount(codePoint)
        if (Character.isLetter(codePoint)) {
            when (Character.UnicodeScript.of(codePoint)) {
                Character.UnicodeScript.LATIN -> hasLatinLetter = true
                Character.UnicodeScript.COMMON -> Unit
                else -> return sizeSp
            }
        }
    }
    return if (hasLatinLetter) (sizeSp * latinTextSizeScale).coerceAtLeast(1f) else sizeSp
}

internal fun LyricTypography.timedMainTextPx(metrics: DisplayMetrics): Float {
    return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, timedMainTextSp(), metrics)
}

internal fun LyricTypography.timedMainTextSp(): Float {
    val base = mainTextSizeSp ?: LyricMotion.karaokeMainSp
    return scaleTextSize(base, base).coerceAtLeast(1f)
}

internal fun LyricTypography.timedLineBox(
    context: Context,
    theme: LyricInkTheme,
    lyricFontWeight: Int,
): LyricLineBox {
    val metrics = context.resources.displayMetrics
    val sizeSp = timedMainTextSp()
    val weight = if (lyricFontWeight == 0) 700 else lyricFontWeight
    val metricsInt = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        textSize = timedMainTextPx(metrics)
        typeface = theme.typeface(context, sizeSp, weight, lyricFontWeight != 0)
            ?: if (Build.VERSION.SDK_INT >= 28) Typeface.create(Typeface.DEFAULT, weight, false)
            else Typeface.create(if (weight in 500..699) "sans-serif-medium" else "sans-serif",
                if (weight >= 700) Typeface.BOLD else Typeface.NORMAL)
    }.fontMetricsInt
    return lyricLineBox(
        textHeightPx = (metricsInt.descent - metricsInt.ascent).toFloat(),
        topPaddingPx = LyricMotion.karaokeRowTopPaddingDp * metrics.density,
        bottomPaddingPx = LyricMotion.karaokeRowBottomPaddingDp * metrics.density,
    )
}
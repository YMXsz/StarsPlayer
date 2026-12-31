package io.github.zennmn.lyrickt

import org.junit.Assert.assertEquals
import org.junit.Test

class LyricLatinTypographyTest {
    private val typography = LyricTypography(latinTextSizeScale = .9f)

    @Test fun latinLyricsShrinkWithPunctuationAndDigits() {
        assertEquals(27f, typography.sizeForLyricText(30f, "Caf\u00e9 at 7\u2014here I am!"), .001f)
        assertEquals(16.2f, typography.sizeForLyricText(18f, "A line of plain lyrics"), .001f)
    }

    @Test fun mixedAndNonLatinLyricsKeepTheirSize() {
        for (text in listOf("Hello \u4e16\u754c", "\u4e07\u53f6\u5ddd\u6d41", "\u3053\u3093\u306b\u3061\u306f", "\u0393\u03b5\u03b9\u03ac", "123...")) {
            assertEquals(text, 30f, typography.sizeForLyricText(30f, text), .001f)
        }
    }

    @Test fun libraryDefaultLeavesLatinLyricsAlone() {
        assertEquals(30f, LyricTypography().sizeForLyricText(30f, "Hello"), .001f)
    }
}

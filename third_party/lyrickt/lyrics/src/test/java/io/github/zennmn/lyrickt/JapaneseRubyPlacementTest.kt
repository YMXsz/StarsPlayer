package io.github.zennmn.lyrickt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JapaneseRubyPlacementTest {
    @Test
    fun omitsOnlyVerbatimKanaAndMapsRubyToHan() {
        val suffix = japaneseRubyPlacement("\u5b66\u3076", "\u307e\u306a\u3076")!!
        assertEquals("\u307e\u306a", suffix.text)
        assertEquals(0, suffix.baseStart)
        assertEquals(1, suffix.baseEnd)
        assertEquals(.5f, suffix.baseOffset(1), .001f)
        assertEquals(1f, suffix.baseOffset(2), .001f)
        assertEquals(2f, suffix.baseOffset(3), .001f)

        val prefix = japaneseRubyPlacement("\u304a\u8336", "\u304a\u3061\u3083")!!
        assertEquals("\u3061\u3083", prefix.text)
        assertEquals(1, prefix.baseStart)
        assertEquals(2, prefix.baseEnd)
        assertEquals(1f, prefix.baseOffset(1), .001f)
        assertEquals(2f, prefix.baseOffset(3), .001f)
    }

    @Test
    fun doesNotGuessCompoundOrUnmatchedReadings() {
        assertNull(japaneseRubyPlacement("\u4eca\u65e5", "\u304d\u3087\u3046"))
        assertNull(japaneseRubyPlacement("\u5c71\u304c\u5ddd", "\u3084\u307e\u304c\u304b\u308f"))
        assertNull(japaneseRubyPlacement("\u5b66\u3076", "\u304c\u304f"))
        assertNull(japaneseRubyPlacement("\u307e\u306a\u3076", "\u307e\u306a\u3076"))
    }
    @Test
    fun wideReadingMayOverhangWhenItsNeighborIsShort() {
        assertEquals(listOf(1f, 1f), rubyFitScales(
            listOf(30f, 70f), listOf(58f, 20f), 160f))
    }

    @Test
    fun genuineCollisionFitsTheTwoReadingsWithoutDistortingTheirAspectRatio() {
        val scales = rubyFitScales(listOf(30f, 70f, 150f), listOf(60f, 40f, 18f), 160f)
        assertEquals(.78f, scales[0], .001f)
        assertEquals(.78f, scales[1], .001f)
        assertEquals(1f, scales[2], .001f)
    }

    @Test
    fun isolatedCompoundKeepsItsFullReadingWidth() {
        assertEquals(listOf(1f), rubyFitScales(listOf(30f), listOf(90f), 160f))
    }
}

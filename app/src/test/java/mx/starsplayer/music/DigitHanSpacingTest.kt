package mx.starsplayer.music

import androidx.compose.ui.text.AnnotatedString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class DigitHanSpacingTest {
    @Test fun onlyDigitHanBoundariesGetLayoutGaps() {
        assertEquals(listOf(2), mixedHanBoundaries("24位/48 kHz ALAC"))
        assertEquals(listOf(4, 5, 6, 7, 9), mixedHanBoundaries("2024年5月15日"))
        assertEquals(emptyList<Int>(), mixedHanBoundaries("24-bit/48 kHz ALAC"))
        assertEquals(emptyList<Int>(), mixedHanBoundaries("24 位、48 kHz"))
    }

    @Test fun latinLettersAndCombiningMarksAlsoGetVisualGaps() {
        assertEquals(listOf(1), mixedHanBoundaries("阿YueYue"))
        assertEquals(listOf(5), mixedHanBoundaries("Café中文"))
        assertEquals(listOf(2, 3), mixedHanBoundaries("𠮷A年"))
        assertEquals(emptyList<Int>(), mixedHanBoundaries("中文 ALAC、中文"))
        assertEquals(listOf(3), mixedHanBoundaries("OST原声"))
    }

    @Test fun dateLayoutKeepsTabularNumberRunsAndWordJoiners() {
        val value = "2024年5月15日"
        val date = albumTimeText(value, addHairSpaces = false).withMixedHanSpacing()
        assertEquals(value, date.text.replace("\u2060", ""))
        assertEquals(listOf("2024", "5", "15"),
            date.spanStyles.map { date.text.substring(it.start, it.end) })
        assertEquals(listOf("tnum", "tnum", "tnum"), date.spanStyles.map { it.item.fontFeatureSettings })
        val english = AnnotatedString("24-bit/48 kHz ALAC")
        assertSame(english, english.withMixedHanSpacing())
    }
    @Test fun globalDisplaySpacingDoesNotRepeatOrModifyExistingSeparators() {
        val value = AnnotatedString("Stars Player\u8D44\u6599\u5E9310\u9996\u6B4C")
        val spaced = value.withMixedHanSpacing()
        assertEquals("Stars Player\u2060\u8D44\u6599\u5E93\u206010\u2060\u9996\u6B4C", spaced.text)
        assertSame(spaced, spaced.withMixedHanSpacing())
        val units = AnnotatedString("1:24 / 24-bit / 48 kHz")
        assertSame(units, units.withMixedHanSpacing())
        val existing = AnnotatedString("OST \u6B4C\u66F2 10 \u9996")
        assertSame(existing, existing.withMixedHanSpacing())
    }

    @Test fun sharedDisplaySpacingPreservesAnnotatedStyles() {
        val text = androidx.compose.ui.text.buildAnnotatedString {
            append("\u8D44\u6599")
            pushStyle(androidx.compose.ui.text.SpanStyle(fontFeatureSettings = "tnum"))
            append("42")
            pop()
            append("\u9996")
        }
        val spaced = text.withMixedHanSpacing()
        assertEquals(text.text, spaced.text.replace("\u2060", ""))
        assertEquals("42", spaced.text.substring(spaced.spanStyles.single().start, spaced.spanStyles.single().end))
        assertEquals("tnum", spaced.spanStyles.single().item.fontFeatureSettings)
    }
    @Test fun artistCommasKeepNaturalGlyphSpacingAndOriginalSeparators() {
        val names = listOf(
            "\u77E5\u66F4\u9E1F, HOYO-MiX & Chevy", "\u77E5\u66F4\u9E1F,HOYO-MiX",
            "\u94F6\u4E34, \u9EC4\u8BD7\u6276", "Smith, John", "\u77E5\u66F4\u9E1F , HOYO-MiX",
            "\u77E5\u66F4\u9E1F\uFF0C HOYO-MiX",
        )
        for (name in names) {
            val raw = AnnotatedString(name)
            assertEquals(emptyList<Int>(), mixedHanBoundaries(name))
            assertSame(raw, raw.withMixedHanSpacing())
        }
        val mixed = "\u77E5\u66F4\u9E1F, HOYO-MiX\u4E0E123"
        val boundaries = mixedHanBoundaries(mixed)
        assertEquals(listOf('\u4E0E', '1'), boundaries.map { mixed[it] })
        val gaps = io.github.neoruaa.glasmio.ui.mixedHanPlaceholders(boundaries)
        assertEquals(listOf(.125f, .125f), gaps.map { it.item.width.value })
        val raw = AnnotatedString(mixed)
        val annotated = raw.withMixedHanSpacing()
        assertEquals(mixed, annotated.text.replace("\u2060", ""))
        assertSame(annotated, annotated.withMixedHanSpacing())
        val styled = androidx.compose.ui.text.buildAnnotatedString {
            pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold))
            append("\u77E5\u66F4\u9E1F")
            pop()
            append(", HOYO-MiX")
        }
        assertSame(styled, styled.withMixedHanSpacing())
    }
}
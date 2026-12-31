package mx.starsplayer.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerLrcTest {
    @Test fun sortsTimestampsAndUsesSongDurationForFinalLine() {
        val lyrics = parsePlayerLrc("[00:12.5]B\n[00:02.345]A", 20_000)
        assertEquals("Line", lyrics.timing)
        assertEquals(listOf(2_345L, 12_500L), lyrics.lines.map { it.begin })
        assertEquals(listOf(12_500L, 20_000L), lyrics.lines.map { it.end })
    }

    @Test fun supportsRepeatsOffsetsAndBlankBoundaries() {
        val lyrics = parsePlayerLrc("[offset:+100]\n[00:01][00:03.00]line\n[00:02.0]\n[00:03.000]translation", 5_000)
        assertEquals(listOf(900L, 2_900L), lyrics.lines.map { it.begin })
        assertEquals(1_900L, lyrics.lines.first().end)
        assertEquals("line\ntranslation", lyrics.lines.last().main.text)
    }

    @Test fun ignoresMetadataAndUntimedLines() {
        assertTrue(parsePlayerLrc("[ar:Artist]\nno timing", 5_000).lines.isEmpty())
    }

    @Test fun authoredEndTimestampsKeepActualLineBoundariesWithoutWordSweep() {
        val lyrics = parsePlayerLrc("[00:01.125]First line[00:03.345]\n[00:15.25]Second line<00:16.7>", 25000)
        assertEquals("Line", lyrics.timing)
        assertEquals(listOf(1125L, 15250L), lyrics.lines.map { it.begin })
        assertEquals(listOf(3345L, 16700L), lyrics.lines.map { it.end })
        assertEquals(listOf("First line", "Second line"), lyrics.lines.map { it.main.text })
        assertTrue(lyrics.lines.all { it.main.tokens.isEmpty() })
    }

    @Test fun enhancedLrcKeepsWordBoundariesAndMixedPlainRows() {
        val lyrics = parsePlayerLrc("[00:01.000]Some [00:01.400]words[00:02.100]\n[00:03.0]<00:03.1>More <00:03.5>words<00:04.2>\n[00:06]Whole line[00:08]", 10000)
        assertEquals("Word", lyrics.timing)
        assertEquals(listOf("Some words", "More words", "Whole line"), lyrics.lines.map { it.main.text })
        assertEquals(listOf(1000L, 1400L), lyrics.lines[0].main.tokens.map { it.begin })
        assertEquals(listOf(1400L, 2100L), lyrics.lines[0].main.tokens.map { it.end })
        assertEquals(listOf(3100L, 3500L), lyrics.lines[1].main.tokens.map { it.begin })
        assertEquals(listOf(3500L, 4200L), lyrics.lines[1].main.tokens.map { it.end })
        assertEquals(listOf("More ", "words"), lyrics.lines[1].main.tokens.map { it.text })
        assertEquals(8000L, lyrics.lines.last().end)
        assertTrue(lyrics.lines.last().main.tokens.isEmpty())
    }

    @Test fun explicitEndFollowsRepeatedLineOffsetsAndInvalidEndingIsInferred() {
        val lyrics = parsePlayerLrc("[offset:+250]\n[00:01.000][00:10.000]Repeat[00:02.500]\n[00:12]Fallback[00:11.000]\n[00:14]Next", 16000)
        assertEquals(listOf(750L, 9750L, 11750L, 13750L), lyrics.lines.map { it.begin })
        assertEquals(listOf(2250L, 11250L, 13750L, 16000L), lyrics.lines.map { it.end })
        assertEquals(listOf("Repeat", "Repeat", "Fallback", "Next"), lyrics.lines.map { it.main.text })
    }

    @Test fun enhancedWordsWithoutATrailingStampUseTheNextLineBoundary() {
        val lyrics = parsePlayerLrc("[00:01]A[00:02]B\n[00:04]C", 5000)
        assertEquals("Word", lyrics.timing)
        assertEquals(listOf(2000L, 4000L), lyrics.lines.first().main.tokens.map { it.end })
        assertEquals("AB", lyrics.lines.first().main.text)
    }
}


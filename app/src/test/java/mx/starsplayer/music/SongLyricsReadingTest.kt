package mx.starsplayer.music

import io.github.zennmn.lyrickt.LyricLine
import io.github.zennmn.lyrickt.LyricSong
import io.github.zennmn.lyrickt.LyricToken
import io.github.zennmn.lyrickt.LyricVoice
import org.junit.Assert.*
import org.junit.Test

class SongLyricsReadingTest {
    @Test fun keepsParagraphsAndRepeatedRefrainsWithoutTiming() {
        val document = parsePlainPlayerLyrics("First\nSecond\n\nRepeat\n\nRepeat")
        val reading = songLyricsReading(document)
        assertEquals(listOf("First\nSecond", "Repeat", "Repeat"), reading.paragraphs)
    }

    @Test fun timedLrcRetainsBlankStanzaBoundariesAndOnlySongwriterAttribution() {
        val document = parsePlayerLrc("[au:Writer]\n[by:Uploader]\n[00:01]One\n[00:03]\n[00:05]Two\n\n[00:09]Three", 12_000)
        assertEquals(listOf(false, true, true), document.lines.map { it.sectionBreakBefore })
        assertEquals(listOf(3_000L, 9_000L, 12_000L), document.lines.map { it.end })
        val reading = songLyricsReading(document)
        assertEquals(listOf("One", "Two", "Three"), reading.paragraphs)
        assertEquals(listOf("Writer"), reading.creators)
    }

    @Test fun rendersTokenSpacingAndSecondarySungVoiceWithoutAnnotations() {
        val doc = LyricSong(lines = listOf(LyricLine(0, 1,
            main = LyricVoice(tokens = listOf(LyricToken(0, 1, "Here", spaceAfter = true),
                LyricToken(1, 2, "we")), translation = "Not sung"),
            background = LyricVoice(text = "Echo"))))
        val reading = songLyricsReading(doc)
        assertEquals(listOf("Here we\nEcho"), reading.paragraphs)
        assertEquals(emptyList<String>(), reading.creators)
    }

    @Test fun skipBlankLinesAndUseExistingCreditsRatherThanInventingThem() {
        val doc = LyricSong(lines = listOf(LyricLine(0, 1, LyricVoice(text = " ")),
            LyricLine(1, 2, LyricVoice(text = "A")),
            LyricLine(2, 3, LyricVoice()),
            LyricLine(3, 4, LyricVoice(text = "B"))), credits = listOf("A writer"))
        val result = songLyricsReading(doc)
        assertEquals(listOf("A", "B"), result.paragraphs)
        assertEquals(listOf("A writer"), result.creators)
        assertEquals(emptyList<String>(), songLyricsReading(LyricSong()).creators)
    }

    @Test fun unsectionedTtmlBreaksOnlyOnAnUnusuallyLongActualSungPause() {
        fun word(begin: Long, end: Long, lineEnd: Long, text: String) =
            LyricLine(begin, lineEnd, LyricVoice(text = text, tokens = listOf(LyricToken(begin, end, text))))
        val doc = LyricSong(timing = "Word", lines = listOf(
            word(0, 1_000, 1_400, "One"),
            word(1_400, 2_500, 5_100, "Two"),
            word(5_100, 6_100, 6_450, "Three"),
            word(6_450, 7_500, 7_900, "Four"),
            word(7_900, 9_000, 9_000, "Five"),
        ))
        assertEquals(listOf("One\nTwo", "Three\nFour\nFive"), songLyricsReading(doc).paragraphs)
    }

    @Test fun authoredSectionsTakePriorityOverTimingAndBackgroundSingingPreventsFalseBreaks() {
        val lines = listOf(
            LyricLine(0, 1_000, LyricVoice(text = "One"), background = LyricVoice(
                text = "Echo", begin = 800L, end = 3_500L)),
            LyricLine(4_000, 5_000, LyricVoice(text = "Two")),
            LyricLine(5_400, 6_500, LyricVoice(text = "Three")),
            LyricLine(8_700, 9_800, LyricVoice(text = "Four")),
            LyricLine(10_200, 11_300, LyricVoice(text = "Five")),
        )
        val unsectioned = LyricSong(timing = "Line", lines = lines)
        assertEquals(listOf("One\nEcho\nTwo\nThree", "Four\nFive"), songLyricsReading(unsectioned).paragraphs)
        val authored = unsectioned.copy(lines = lines.mapIndexed { index, line ->
            line.copy(sectionBreakBefore = index == 1)
        })
        assertEquals(listOf("One\nEcho", "Two\nThree\nFour\nFive"), songLyricsReading(authored).paragraphs)
    }

    @Test fun unknownTimingAndOrdinaryCadenceDoNotCreateEstimatedParagraphs() {
        val rows = listOf(
            LyricLine(0, 1_000, LyricVoice(text = "One")),
            LyricLine(1_600, 2_600, LyricVoice(text = "Two")),
            LyricLine(3_200, 4_200, LyricVoice(text = "Three")),
            LyricLine(4_700, 5_700, LyricVoice(text = "Four")),
        )
        assertEquals(listOf("One\nTwo\nThree\nFour"), songLyricsReading(LyricSong(timing = "Line", lines = rows)).paragraphs)
        assertEquals(listOf("One\nTwo\nThree\nFour"), songLyricsReading(LyricSong(timing = "None", lines = rows)).paragraphs)
    }

    @Test fun translationStaysUnderItsOwnOriginalAndDoesNotChangeStanzaBoundaries() {
        val doc = LyricSong(timing = "Word", lines = listOf(
            LyricLine(0, 1_000, LyricVoice(text = "One", translation = "First translation", pronunciation = "Pronunciation")),
            LyricLine(1_400, 2_500, LyricVoice(text = "Two")),
            LyricLine(2_800, 3_900, LyricVoice(text = "Three", translation = "Third translation"),
                background = LyricVoice(text = "Echo", translation = "Echo translation"), sectionBreakBefore = true),
        ), credits = listOf("Author"))
        val reading = songLyricsReading(doc)
        assertTrue(reading.hasTranslation)
        // Turning translation on/off never changes the authored stanza breaks.
        assertEquals(listOf("One\nTwo", "Three\nEcho"), reading.paragraphs)
        assertEquals(listOf(
            listOf(SongLyricsReadingLine("One", "First translation"), SongLyricsReadingLine("Two")),
            listOf(SongLyricsReadingLine("Three", "Third translation"), SongLyricsReadingLine("Echo", "Echo translation", background = true)),
        ), reading.paragraphLines)
        assertEquals("One\nTwo\n\nThree\nEcho", reading.shareText(false))
        assertEquals("One\nFirst translation\nTwo\n\nThree\nThird translation\nEcho\nEcho translation", reading.shareText(true))
        assertEquals(listOf("Author"), reading.creators)
    }

    @Test fun pronunciationOrDuplicateSelfTextDoesNotEnableTranslation() {
        val doc = LyricSong(lines = listOf(
            LyricLine(0, 0, LyricVoice(text = "One", pronunciation = "wan", translation = "One")),
            LyricLine(0, 0, LyricVoice(text = "Two", pronunciation = "tu")),
        ))
        val reading = songLyricsReading(doc)
        assertFalse(reading.hasTranslation)
        assertEquals(reading.shareText(false), reading.shareText(true))
        assertEquals(emptyList<String>(), reading.creators)
    }

    @Test fun lrcWithoutStanzaMarkersCanRecognizeRepeatedRefrain() {
        val text = listOf("Verse one", "Verse two", "Chorus alpha", "Chorus beta", "Chorus gamma", "Verse three", "Verse four", "Chorus alpha", "Chorus beta", "Chorus gamma", "Ending")
        val lrc = text.mapIndexed { i, line -> "[00:" + (i * 3).toString().padStart(2, '0') + "]" + line }.joinToString("\n")
        val result = songLyricsReading(parsePlayerLrc(lrc, 35_000))
        assertEquals(listOf("Verse one\nVerse two", "Chorus alpha\nChorus beta\nChorus gamma", "Verse three\nVerse four", "Chorus alpha\nChorus beta\nChorus gamma", "Ending"), result.paragraphs)
    }

    private fun rhythmDocument(intervals: List<Long>): LyricSong {
        var current = 0L
        val lines = (intervals + 1_500L).mapIndexed { index, length ->
            val start = current
            current += length
            LyricLine(start, current, LyricVoice(text = "Unique line " + index))
        }
        return LyricSong(timing = "Line", lines = lines)
    }

    @Test fun unsectionedRhythmicPhrasesFollowRepeatedCadenceRatherThanLineCount() {
        val four = listOf(2_000L, 5_100L, 2_200L, 4_900L)
        val six = listOf(1_100L, 2_500L, 1_700L, 3_200L, 1_900L, 3_500L)
        val fourReading = songLyricsReading(rhythmDocument(four + four + listOf(3_200L, 3_200L, 3_200L)))
        assertEquals(listOf(4, 4, 4), fourReading.paragraphLines.map { it.size })
        val sixReading = songLyricsReading(rhythmDocument(six + six + listOf(3_200L, 3_200L)))
        assertEquals(listOf(6, 6, 3), sixReading.paragraphLines.map { it.size })
    }

    @Test fun uniformCadenceDoesNotInventStanzasAndAuthoredBoundariesAlwaysWin() {
        val uniform = rhythmDocument(List(24) { 2_700L })
        assertEquals(listOf(25), songLyricsReading(uniform).paragraphLines.map { it.size })
        val intervals = listOf(2_000L, 5_100L, 2_200L, 4_900L)
        val authored = rhythmDocument(intervals + intervals).let { doc ->
            doc.copy(lines = doc.lines.mapIndexed { index, line ->
                line.copy(sectionBreakBefore = index == 3)
            })
        }
        assertEquals(listOf(3, 6), songLyricsReading(authored).paragraphLines.map { it.size })
    }

    @Test fun readerRetainsSingerSidesAndBackgroundVoices() {
        val doc = LyricSong(timing = "Line", lines = listOf(
            LyricLine(0, 1000, LyricVoice(text = "First", agent = "a")),
            LyricLine(1000, 2000, LyricVoice(text = "Second", translation = "Other", agent = "b"),
                background = LyricVoice(text = "Echo"))
        ))
        val rows = songLyricsReading(doc).paragraphLines.flatten()
        assertEquals(listOf("First", "Second", "Echo"), rows.map { it.original })
        assertFalse(rows[0].rightAligned)
        assertTrue(rows[1].rightAligned)
        assertTrue(rows[2].rightAligned)
        assertTrue(rows[2].background)
        assertEquals("Other", rows[1].translation)
    }
}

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
        assertEquals("line", lyrics.lines.last().main.text)
        assertEquals("translation", lyrics.lines.last().main.translation)
    }

    @Test fun identicalStartAndEndRowsBecomeTranslation() {
        val lyrics = parsePlayerLrc(
            "[00:01.123]Original[00:03.456]\n[00:01.123]Meaning[00:03.456]\n" +
                "[00:05]Second[00:06]\n[00:05]Second meaning[00:06]", 10_000)
        assertEquals("Line", lyrics.timing)
        assertEquals(listOf("Original", "Second"), lyrics.lines.map { it.main.text })
        assertEquals(listOf("Meaning", "Second meaning"), lyrics.lines.map { it.main.translation })
        assertEquals(listOf(1123L, 5000L), lyrics.lines.map { it.begin })
        assertEquals(listOf(3456L, 6000L), lyrics.lines.map { it.end })
        assertTrue(lyrics.lines.all { it.main.tokens.isEmpty() && it.main.translationTokens.isEmpty() })
    }

    @Test fun identicalStartOnlyRowsBecomeTranslation() {
        val lyrics = parsePlayerLrc("[00:01]One\n[00:01]Meaning\n[00:04]Next", 8000)
        assertEquals(listOf("One", "Next"), lyrics.lines.map { it.main.text })
        assertEquals(listOf("Meaning", ""), lyrics.lines.map { it.main.translation })
        assertEquals(4000L, lyrics.lines.first().end)
    }

    @Test fun differentOrMissingEndDoesNotSilentlyBecomeTranslation() {
        val lyrics = parsePlayerLrc(
            "[00:01]A[00:03]\n[00:01]B[00:04]\n" +
                "[00:05]C[00:06]\n[00:05]D\n[00:07]E\n[00:08]F", 10_000)
        assertEquals(listOf("A\nB", "C\nD", "E", "F"), lyrics.lines.map { it.main.text })
        assertTrue(lyrics.lines.all { it.main.translation.isEmpty() })
        assertEquals(listOf(4000L, 6000L, 8000L, 10000L), lyrics.lines.map { it.end })
    }

    @Test fun sameIntervalWordTimedOriginalAndPlainTranslation() {
        val lyrics = parsePlayerLrc("[00:01]Alpha [00:02]Beta[00:03]\n[00:01]Meaning[00:03]", 8000)
        val voice = lyrics.lines.single().main
        assertEquals("Word", lyrics.timing)
        assertEquals("Alpha Beta", voice.text)
        assertEquals("Meaning", voice.translation)
        assertEquals(listOf(1000L, 2000L), voice.tokens.map { it.begin })
        assertEquals(listOf(2000L, 3000L), voice.tokens.map { it.end })
        assertTrue(voice.translationTokens.isEmpty())
    }

    @Test fun sameIntervalSeparateWordTimingsForOriginalAndTranslation() {
        val lyrics = parsePlayerLrc(
            "[00:01]Alpha [00:01.8]Beta[00:03]\n[00:01]Meaning [00:02.2]here[00:03]", 8000)
        val voice = lyrics.lines.single().main
        assertEquals("Word", lyrics.timing)
        assertEquals("Alpha Beta", voice.text)
        assertEquals("Meaning here", voice.translation)
        assertEquals(listOf(1000L, 1800L), voice.tokens.map { it.begin })
        assertEquals(listOf(1000L, 2200L), voice.translationTokens.map { it.begin })
        assertEquals(listOf(2200L, 3000L), voice.translationTokens.map { it.end })
    }

    @Test fun plainOriginalWithWordTimedTranslationKeepsTranslationClock() {
        val lyrics = parsePlayerLrc(
            "[00:01]Original[00:03]\n[00:01]Meaning [00:02]here[00:03]", 8000)
        val voice = lyrics.lines.single().main
        assertEquals("Word", lyrics.timing)
        assertEquals("Original", voice.text)
        assertTrue(voice.tokens.isEmpty())
        assertEquals("Meaning here", voice.translation)
        assertEquals(listOf(1000L, 2000L), voice.translationTokens.map { it.begin })
        assertEquals(listOf(2000L, 3000L), voice.translationTokens.map { it.end })
    }

    @Test fun sameStartWordTimedRowsWithoutEndRetainTheirOwnClocks() {
        val lyrics = parsePlayerLrc(
            "[00:01]Alpha [00:02]Beta\n[00:01]Meaning [00:02.5]here\n[00:04]Next", 8000)
        val voice = lyrics.lines.first().main
        assertEquals("Alpha Beta", voice.text)
        assertEquals("Meaning here", voice.translation)
        assertEquals(listOf(2000L, 4000L), voice.tokens.map { it.end })
        assertEquals(listOf(2500L, 4000L), voice.translationTokens.map { it.end })
        assertEquals(4000L, lyrics.lines.first().end)
    }

    @Test fun ambiguousOrInvalidWordTimedGroupsDoNotBecomeTranslation() {
        val lyrics = parsePlayerLrc(
            "[00:01]Alpha [00:02]Beta[00:03]\n[00:01]Gamma[00:04]\n" +
                "[00:05]X\n[00:05]Y\n[00:05]Z\n" +
                "[00:06]Q[00:05]R\n[00:06]S", 8000)
        assertEquals(listOf("Alpha Beta\nGamma", "X", "QR\nS"), lyrics.lines.map { it.main.text })
        assertTrue(lyrics.lines.all { it.main.pronunciation.isEmpty() })
        assertTrue(lyrics.lines.all { it.main.translation.isEmpty() })
    }

    @Test fun labeledMultilingualRowsChooseAppLanguageAndExplicitPronunciation() {
        val lrc = "[00:01][lang:ja]\u60c5\u5831[00:03]\n" +
            "[00:01][lang:ja-Latn]jouhou[00:03]\n" +
            "[00:01][lang:zh-Hans]\u4fe1\u606f[00:03]\n" +
            "[lang:en][00:01]Information[00:03]"
        val chinese = parsePlayerLrc(lrc, 8000, "zh-Hans").lines.single().main
        assertEquals("\u60c5\u5831", chinese.text)
        assertEquals("\u4fe1\u606f", chinese.translation)
        assertEquals("jouhou", chinese.pronunciation)
        val english = parsePlayerLrc(lrc, 8000, "en-US").lines.single().main
        assertEquals("Information", english.translation)
        assertEquals("jouhou", english.pronunciation)
        val noMatch = parsePlayerLrc(lrc, 8000, "fr").lines.single().main
        assertEquals("", noMatch.translation)
        assertEquals("jouhou", noMatch.pronunciation)
    }

    @Test fun unlabelledJapaneseReadingWithKanaAnchorsIsNotForeignTranslation() {
        val lrc = "[00:01]\u79c1\u306f\u6b69\u304f\n" +
            "[00:01]I walk\n" +
            "[00:01]\u308f\u305f\u3057\u306f\u3042\u308b\u304f\n" +
            "[00:01]\u6211\u5728\u8d70"
        val voice = parsePlayerLrc(lrc, 8000, "zh-Hans").lines.single().main
        assertEquals("\u79c1\u306f\u6b69\u304f", voice.text)
        assertEquals("\u6211\u5728\u8d70", voice.translation)
        assertEquals("\u308f\u305f\u3057\u306f\u3042\u308b\u304f", voice.pronunciation)
    }

    @Test fun otherLabeledTranslationLanguageNeverBecomesPronunciation() {
        val lrc = "[00:01][lang:ja]\u60c5\u5831\n[00:01][lang:en]Information\n[00:01][lang:fr]Renseignement"
        val voice = parsePlayerLrc(lrc, 8000, "zh-Hans").lines.single().main
        assertEquals("\u60c5\u5831", voice.text)
        assertEquals("", voice.translation)
        assertEquals("", voice.pronunciation)
    }

    @Test fun exactAuthoredWordReadingClockCanFollowTheOriginal() {
        val lrc = "[00:01][lang:ja]\u60c5[00:02]\u5831[00:03]\n" +
            "[00:01][lang:en]Information[00:03]\n" +
            "[00:01][lang:ja-Latn]jou[00:02]hou[00:03]"
        val voice = parsePlayerLrc(lrc, 8000, "en").lines.single().main
        assertEquals("Information", voice.translation)
        assertEquals("jouhou", voice.pronunciation)
        assertEquals(listOf("jou", "hou"), voice.tokens.map { it.pronunciation })
    }

    @Test fun phoneticComparisonUsesActualSoundNotMerelyLatinScript() {
        val matcher = PlayerLrcAnnotations("zh-Hans") { id, text ->
            when (id to text) {
                "Han-Latin" to "\u4f60\u597d" -> "n\u01d0 h\u01ceo"
                "Hangul-Latin" to "\uc548\ub155" -> "annyeong"
                "Hiragana-Latin" to "\u306f" -> "ha"
                "Hiragana-Latin" to "\u304f" -> "ku"
                else -> null
            }
        }
        assertTrue(matcher.isReading("\u4f60\u597d", null, "ni hao", null))
        assertTrue(!matcher.isReading("\u4f60\u597d", null, "Hello", null))
        assertTrue(matcher.isReading("\uc548\ub155", null, "annyeong", null))
        assertTrue(!matcher.isReading("\uc548\ub155", null, "Greetings", null))
        assertTrue(matcher.isReading("\u79c1\u306f\u6b69\u304f", null, "watashi wa aruku", null))
        assertTrue(!matcher.isReading("\u79c1\u306f\u6b69\u304f", null, "I walk", null))
        assertTrue(matcher.isReading("\u60c5\u5831", null, "jouhou", "ja-Latn"))
    }

    @Test fun offsetClippingDoesNotPairDifferentAuthoredStarts() {
        val lyrics = parsePlayerLrc("[offset:+2500]\n[00:01]Early\n[00:02]Later\n[00:03]Next", 8000)
        assertEquals("Early\nLater", lyrics.lines.first().main.text)
        assertEquals("", lyrics.lines.first().main.translation)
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


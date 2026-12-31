package io.github.zennmn.lyrickt

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class UntimedPronunciationAlignmentTest {
    private fun token(text: String, begin: Long, end: Long) = ParsedToken(begin, end, text)

    @Test
    fun exactKanaAnchorsKeepNeighbouringKanjiReadingWithinItsOwnInterval() {
        val body = listOf(token("\u7a7a", 100, 600), token("\u3092", 600, 800),
            token("\u898b", 800, 1000), token("\u308b", 1000, 1200))
        val reading = "so ra o mi ru"
        val aligned = checkNotNull(pairUntimedPronunciation(body, reading))
        assertEquals(listOf("so ra ", "o ", "mi ", "ru"), aligned.map { it.pronunciation })
        assertEquals(body, aligned.map { it.copy(pronunciation = "", pronunciationGroup = null) })
    }

    @Test
    fun joinedSmallKanaLongMarkAndGeminationRemainOnTheirOriginalSpans() {
        val body = listOf(token("\u304d", 100, 200), token("\u3083", 200, 400), token("\u30fc", 400, 500),
            token("\u3063", 500, 600), token("\u3066", 600, 800), token("\u306d", 800, 1000))
        val reading = "kya a tte ne"
        val aligned = checkNotNull(pairUntimedPronunciation(body, reading))
        assertEquals(reading, aligned.joinToString("") { it.pronunciation })
        assertEquals("kya a ", aligned.take(3).joinToString("") { it.pronunciation })
        assertEquals("tte ", aligned.subList(3, 5).joinToString("") { it.pronunciation })
        assertEquals("ne", aligned.last().pronunciation)
        assertEquals(body, aligned.map { it.copy(pronunciation = "", pronunciationGroup = null) })
    }

    @Test
    fun contiguousHanRunUsesOnlyItsLocalReadingAndWeightedAuthoredDurations() {
        val body = listOf(token("\u3042", 100, 200), token("\u65b0", 200, 300),
            token("\u661f", 300, 600), token("\u3092", 600, 700))
        val aligned = checkNotNull(pairUntimedPronunciation(body, "a shi n se i o"))
        assertEquals(listOf("a ", "shi n se i ", "", "o"), aligned.map { it.pronunciation })
        assertEquals(LyricPronunciationGroup(2, 200, 600), aligned[1].pronunciationGroup)
        assertEquals(body, aligned.map { it.copy(pronunciation = "", pronunciationGroup = null) })
    }

    @Test
    fun hanWithoutPhoneticAnchorsPairsOnlyOneToOneAndRejectsAmbiguousWholeLine() {
        val body = listOf(token("\u5929", 100, 300), token("\u7a7a", 300, 600))
        val aligned = checkNotNull(pairUntimedPronunciation(body, "tian kong"))
        assertEquals(listOf("tian ", "kong"), aligned.map { it.pronunciation })
        assertNull(pairUntimedPronunciation(body, "a bi c"))
        assertNull(pairUntimedPronunciation(body, "unsegmented"))
        assertNull(pairUntimedPronunciation(body.map { it.copy(begin = 0, end = 0) }, "tian kong"))
    }

    @Test
    fun lowConfidenceWholeLineIsNotInvented() {
        val body = listOf(token("\u3042", 100, 200), token("\u3044", 200, 300), token("\u3046", 300, 400))
        assertNull(pairUntimedPronunciation(body, "x y z"))
    }

    @Test
    fun independentAuthoredReadingBreakRemainsIntact() = runBlocking {
        val song = TtmlLyricsParser.parse("""
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata">
              <body><div><p begin="1" end="3"><span begin="1" end="2">&#x3042;</span><span begin="2" end="3">&#x3044;</span><span ttm:role="x-roman">a<br/>i</span></p></div></body>
            </tt>
        """.trimIndent())
        val voice = song.lines.single().main
        assertEquals("a\ni", voice.pronunciation)
        assertTrue(voice.tokens.all { it.pronunciation.isEmpty() })
    }

    @Test
    fun independentLatinReadingAndUnsegmentedHanReadingRemainIndependent() = runBlocking {
        val song = TtmlLyricsParser.parse("""
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata">
              <body><div>
                <p begin="1" end="3"><span begin="1" end="2">One</span> <span begin="2" end="3">day</span><span ttm:role="x-roman">other reading</span></p>
                <p begin="3" end="5"><span begin="3" end="4">&#x5929;</span><span begin="4" end="5">&#x7a7a;</span><span ttm:role="x-roman">tenkuu</span></p>
              </div></body>
            </tt>
        """.trimIndent())
        assertEquals(listOf("other reading", "tenkuu"), song.lines.map { it.main.pronunciation })
        assertTrue(song.lines.all { line -> line.main.tokens.all { it.pronunciation.isEmpty() } })
    }

    @Test
    fun legacySubtitleFlowsIntoTimedInlineReadingWithoutChangingBodyOrTranslation() = runBlocking {
        val song = TtmlLyricsParser.parse("""
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:am="http://music.apple.com/lyric-ttml-internal"
                xmlns:ttm="http://www.w3.org/ns/ttml#metadata" am:timing="Word">
              <head><metadata><am:iTunesMetadata><am:translations>
                <am:translation type="subtitle" xml:lang="und-Latn"><am:text for="L1">so ra o<span ttm:role="x-bg">(a o)</span></am:text></am:translation>
                <am:translation type="subtitle" xml:lang="zh-CN"><am:text for="L1">Sky<span ttm:role="x-bg">Blue</span></am:text></am:translation>
              </am:translations></am:iTunesMetadata></metadata></head>
              <body><div><p am:key="L1" begin="1" end="4"><span begin="1" end="2">&#x7a7a;</span><span begin="2" end="3">&#x3092;</span><span ttm:role="x-bg"><span begin="3" end="4">&#x9752;</span></span></p></div></body>
            </tt>
        """.trimIndent())
        val line = song.lines.single()
        assertEquals("", line.main.pronunciation)
        assertEquals(listOf("sora ", "o"), line.main.tokens.map { it.pronunciation })
        assertEquals(listOf(1000L, 2000L), line.main.tokens.map { it.begin })
        assertEquals(listOf(2000L, 3000L), line.main.tokens.map { it.end })
        assertEquals("a o", line.background.tokens.single().pronunciation)
        assertEquals("Sky", line.main.translation)
        assertEquals("Blue", line.background.translation)
        assertEquals("", line.background.pronunciation)
    }
    @Test
    fun readableLatinSourceMayBeUnannotatedOnlyWhenOtherAnchorsMatch() {
        val body = listOf(token("\u3042", 100, 200), token("\u7a7a", 200, 600),
            token("\u3092", 600, 800), token("OK", 800, 1000))
        val reading = "a so ra o"
        val aligned = checkNotNull(pairUntimedPronunciation(body, reading))
        assertEquals(listOf("a ", "so ra ", "o", ""), aligned.map { it.pronunciation })
        assertEquals(reading, aligned.joinToString("") { it.pronunciation })
        assertEquals(body, aligned.map { it.copy(pronunciation = "", pronunciationGroup = null) })
        assertNull(pairUntimedPronunciation(body, "a so ra x"))
    }

    @Test
    fun japaneseCompoundReadingIsIntactButChineseStillUsesIndividualCharacters() {
        val body = listOf(token("\u65b0", 100, 200), token("\u661f", 200, 900))
        val japanese = checkNotNull(pairUntimedPronunciation(body, "shinsei", "ja"))
        assertEquals(listOf("shinsei", ""), japanese.map { it.pronunciation })
        assertEquals(LyricPronunciationGroup(2, 100, 900), japanese[0].pronunciationGroup)
        assertEquals(body, japanese.map { it.copy(pronunciation = "", pronunciationGroup = null) })
        val chinese = checkNotNull(pairUntimedPronunciation(body, "xin xing", "zh"))
        assertEquals(listOf("xin ", "xing"), chinese.map { it.pronunciation })
        assertTrue(chinese.all { it.pronunciationGroup == null })
    }

    @Test
    fun authoredTtmlReadingSpanAcrossBodyCharactersKeepsItsOwnClock() = runBlocking {
        val song = TtmlLyricsParser.parse("""
            <tt xmlns="http://www.w3.org/ns/ttml" xml:lang="ja"
                xmlns:am="http://music.apple.com/lyric-ttml-internal"
                xmlns:ttm="http://www.w3.org/ns/ttml#metadata" am:timing="Word">
              <body><div><p begin="1" end="3">
                <span begin="1" end="1.2">&#x65b0;</span><span begin="1.2" end="2.5">&#x661f;</span><span begin="2.5" end="3">&#x3092;</span><span ttm:role="x-roman"><span begin="1" end="2.5">shi n se i </span><span begin="2.5" end="3">o</span></span>
              </p></div></body>
            </tt>
        """.trimIndent())
        val body = song.lines.single().main.tokens
        assertEquals(listOf(1000L, 1200L, 2500L), body.map { it.begin })
        assertEquals(listOf(1200L, 2500L, 3000L), body.map { it.end })
        assertEquals(listOf("shinsei ", "", "o"), body.map { it.pronunciation })
        assertEquals(LyricPronunciationGroup(2, 1000, 2500), body.first().pronunciationGroup)
        assertEquals("", song.lines.single().main.pronunciation)
    }

    @Test
    fun inferredJapaneseMoraeAreJoinedByDictionaryWordWithoutChangingCharacterClock() {
        // These are individual source character spans, not pre-segmented words.
        val body = "\u9065\u304b\u9060\u304f\u306b\u6d6e\u304b\u3076\u661f"
        val readings = listOf("ha ru ", "ka ", "to o ", "ku ", "ni ", "u ", "ka ", "bu ", "ho shi")
        val tokens = body.mapIndexed { i, c -> token(c.toString(), 100L * (i + 1), 100L * (i + 2))
            .copy(pronunciation = readings[i]) }
        val formatted = formatJapanesePronunciation(tokens, "ja", inferred = true)
        assertEquals(listOf("haruka ", "tooku ", "ni ", "ukabu ", "hoshi"),
            formatted.map { it.pronunciation }.filter { it.isNotEmpty() })
        assertEquals(tokens.map { Triple(it.text, it.begin, it.end) },
            formatted.map { Triple(it.text, it.begin, it.end) })
        assertEquals(LyricPronunciationGroup(2, 100, 300), formatted.first().pronunciationGroup)
        assertEquals(LyricPronunciationGroup(3, 600, 900), formatted[5].pronunciationGroup)
    }

    @Test
    fun authoredJapaneseReadingGroupsStayDistinctWhileChineseSpacingIsUntouched() {
        val source = listOf(token("\u8a18", 100, 200).copy(pronunciation = "ki o ku ",
            pronunciationGroup = LyricPronunciationGroup(2, 100, 300)),
            token("\u61b6", 200, 300), token("\u6614", 300, 900).copy(pronunciation = "mu ka shi"))
        val formatted = formatJapanesePronunciation(source, "ja", inferred = false)
        assertEquals(listOf("kioku ", "", "mukashi"), formatted.map { it.pronunciation })
        assertEquals(source.first().pronunciationGroup, formatted.first().pronunciationGroup)
        assertEquals(source, formatJapanesePronunciation(source, "zh", inferred = false))
    }

    @Test
    fun inferredInflectionChainsStayTogetherAndIndependentParticlesRemainSeparate() {
        fun format(body: String, syllables: List<String>): List<ParsedToken> {
            val tokens = body.mapIndexed { i, c -> token(c.toString(), 100L * (i + 1), 100L * (i + 2))
                .copy(pronunciation = syllables[i] + if (i == body.lastIndex) "" else " ") }
            val formatted = formatJapanesePronunciation(tokens, "ja", inferred = true)
            assertEquals(tokens.map { Triple(it.text, it.begin, it.end) },
                formatted.map { Triple(it.text, it.begin, it.end) })
            return formatted
        }
        val progressive = format("\u7d9a\u3044\u3066\u3044\u3066\u3082", listOf("tsu zu", "i", "te", "i", "te", "mo"))
        assertEquals(listOf("tsuzuiteitemo"), progressive.map { it.pronunciation }.filter(String::isNotEmpty))
        assertEquals(LyricPronunciationGroup(6, 100, 700), progressive.first().pronunciationGroup)
        val passive = format("\u9023\u308c\u3089\u308c\u3066", listOf("tsu", "re", "ra", "re", "te"))
        assertEquals(listOf("tsurerarete"), passive.map { it.pronunciation }.filter(String::isNotEmpty))
        assertEquals(LyricPronunciationGroup(5, 100, 600), passive.first().pronunciationGroup)
        val particle = format("\u5171\u306b", listOf("to mo", "ni"))
        assertEquals(listOf("tomo ", "ni"), particle.map { it.pronunciation })
        assertTrue(particle.all { it.pronunciationGroup == null })
        val motion = format("\u4f55\u51e6\u3078", listOf("do", "ko", "e"))
        assertEquals(listOf("doko ", "e"), motion.map { it.pronunciation }.filter(String::isNotEmpty))
    }
}

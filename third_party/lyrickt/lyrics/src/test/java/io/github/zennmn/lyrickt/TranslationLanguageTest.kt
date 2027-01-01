package io.github.zennmn.lyrickt

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TranslationLanguageTest {
    @Test fun headerTracksMatchApplicationLanguageAndNeverFallbackToAnotherTranslation() = runBlocking {
        val xml = """
          <tt xmlns="http://www.w3.org/ns/ttml" xmlns:m="http://www.w3.org/ns/ttml#metadata"
              xmlns:a="http://music.apple.com/lyric-ttml-internal" a:timing="Word" xml:lang="ja">
            <head><metadata><a:iTunesMetadata><a:translations>
              <a:translation type="subtitle" xml:lang="zh-TW" automaticallyCreated="true"><a:text for="L">Traditional</a:text></a:translation>
              <a:translation type="subtitle" xml:lang="en-Latn"><a:text for="L"><span begin="1s" end="2s">English</span><span m:role="x-bg">Echo English</span></a:text></a:translation>
              <a:translation type="subtitle" xml:lang="zh-CN"><a:text for="L"><span begin="1s" end="2s">Simplified</span><span m:role="x-bg">Echo Chinese</span></a:text></a:translation>
              <a:translation type="subtitle" xml:lang="und-Latn"><a:text for="L">roma</a:text></a:translation>
            </a:translations></a:iTunesMetadata></metadata></head>
            <body><p begin="1s" end="3s" a:key="L"><span begin="1s" end="2s">Original</span>
                <span m:role="x-bg" begin="2s" end="3s"><span begin="2s" end="3s">Echo</span></span>
            </p></body>
          </tt>
        """.trimIndent()
        val en = TtmlLyricsParser.parse(xml, "en-US").lines.single()
        assertEquals("English", en.main.translation)
        assertEquals("Echo English", en.background.translation)
        assertEquals(1000L, en.main.translationTokens.single().begin)
        val hans = TtmlLyricsParser.parse(xml, "zh-Hans").lines.single()
        assertEquals("Simplified", hans.main.translation)
        assertEquals("Echo Chinese", hans.background.translation)
        assertEquals("Traditional", TtmlLyricsParser.parse(xml, "zh-Hant").lines.single().main.translation)
        val unmatched = TtmlLyricsParser.parse(xml, "ko")
        val line = unmatched.lines.single()
        assertEquals("", line.main.translation)
        assertEquals("", line.background.translation)
        assertTrue(line.main.translationTokens.isEmpty())
        assertEquals("roma", line.main.pronunciation)
        assertFalse(unmatched.translationAutomatic)
        val prepared = NativeLyricsView.prepareSong(unmatched)
        assertFalse(prepared.hasTranslation)
        assertTrue(prepared.hasPronunciation)
        assertEquals("Original", line.main.text)
    }

    @Test fun inlineTranslationsDoNotBecomePronunciationAndChineseScriptsDoNotCrossFallback() = runBlocking {
        val xml = """
          <tt xmlns:m="http://www.w3.org/ns/ttml#metadata">
            <body><p begin="1" end="3">Original
              <span m:role="x-translation" xml:lang="zh-Hant">Traditional</span>
              <span m:role="x-translation" xml:lang="en">English</span>
              <span m:role="x-bg">Echo<span m:role="x-translation" xml:lang="en">Echo English</span></span>
            </p></body>
          </tt>
        """.trimIndent()
        val hans = TtmlLyricsParser.parse(xml, "zh-Hans")
        assertFalse(NativeLyricsView.prepareSong(hans).hasTranslation)
        assertFalse(NativeLyricsView.prepareSong(hans).hasPronunciation)
        val en = TtmlLyricsParser.parse(xml, "en-GB").lines.single()
        assertEquals("English", en.main.translation)
        assertEquals("Echo English", en.background.translation)
        assertEquals("", en.main.pronunciation)
        assertEquals("", en.background.pronunciation)
    }

    @Test fun explicitRomanizationIsIndependentOfTranslationAndUntypedLegacySingleTrackRemainsReadable() = runBlocking {
        val xml = """
          <tt xmlns:m="http://www.w3.org/ns/ttml#metadata"><body>
            <p begin="1" end="2">Original
              <span m:role="x-translation" xml:lang="en">English</span>
              <span m:role="x-roman" xml:lang="ja-Latn">reading</span>
            </p><p begin="2" end="3">Other
              <span m:role="x-translation">Legacy single translation</span>
            </p></body></tt>
        """.trimIndent()
        val song = TtmlLyricsParser.parse(xml, "zh-Hans")
        assertEquals("", song.lines[0].main.translation)
        assertEquals("reading", song.lines[0].main.pronunciation)
        assertEquals("Legacy single translation", song.lines[1].main.translation)
    }
}
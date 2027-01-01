package io.github.zennmn.lyrickt

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AmllTtmlCompatibilityTest {
    @Test fun bothAppleNamespacesAndTimingCaseAreEquivalent() = runBlocking {
        val template = """
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:i="NS" i:timing="MODE">
              <head><metadata><iTunesMetadata xmlns="http://music.apple.com/lyric-ttml-internal">
                <translations><translation type="subtitle" xml:lang="en"><text for="L1">Example meaning</text></translation></translations>
              </iTunesMetadata></metadata></head>
              <body dur="3s"><div i:PART="Chorus"><p i:key="L1" begin="1s" end="3s"><span begin="1s" end="2s">Test</span> <span begin="2s" end="3s">phrase</span></p></div></body>
            </tt>
        """.trimIndent()
        val legacy = parseNativeTtml(template.replace("NS", "http://music.apple.com/lyric-ttml-internal").replace("MODE", "Word").replace("PART", "songPart"), "en")
        val amll = parseNativeTtml(template.replace("NS", "http://itunes.apple.com/lyric-ttml-extensions").replace("MODE", "word").replace("PART", "song-part"), "en")
        assertEquals("chorus", legacy.sections.single().type)
        assertEquals("chorus", amll.sections.single().type)
        assertEquals(legacy.toLyricSong(), amll.toLyricSong())
        val song = amll.toLyricSong()
        assertEquals("Word", song.timing)
        assertEquals("L1", song.lines.single().key)
        assertEquals("Example meaning", song.lines.single().main.translation)
        assertEquals(listOf(1000L, 2000L), song.lines.single().main.tokens.map { it.begin })
    }

    @Test fun directBodyAndNestedDivisionsRetainAuthoredOrder() = runBlocking {
        val song = TtmlLyricsParser.parse("""
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:i="http://itunes.apple.com/lyric-ttml-extensions" i:timing="line">
              <body><p begin="1s" end="2s">Alpha</p><div i:song-part="Verse"><p begin="2s" end="3s">Beta</p><div><p begin="3s" end="4s">Gamma</p></div><p begin="4s" end="5s">Delta</p></div><p begin="5s" end="6s">Epsilon</p></body>
            </tt>
        """.trimIndent())
        assertEquals("Line", song.timing)
        assertEquals(listOf("Alpha", "Beta", "Gamma", "Delta", "Epsilon"), song.lines.map { it.main.text })
        assertEquals(listOf(1000L, 2000L, 3000L, 4000L, 5000L), song.lines.map { it.begin })
        assertTrue(song.lines.drop(1).all { it.sectionBreakBefore })
    }

    @Test fun onlyActuallyTimedSpansInferWordMode() = runBlocking {
        val template = """<tt><body><p begin="1s" end="2s"><span ATTR>Sample</span></p></body></tt>"""
        assertEquals("Line", TtmlLyricsParser.parse(template.replace("ATTR", "")).timing)
        assertEquals("Word", TtmlLyricsParser.parse(template.replace("ATTR", "begin=\"1s\" end=\"2s\"")).timing)
        assertEquals("None", TtmlLyricsParser.parse("<tt><body><p><span>Sample</span></p></body></tt>").timing)
    }
}
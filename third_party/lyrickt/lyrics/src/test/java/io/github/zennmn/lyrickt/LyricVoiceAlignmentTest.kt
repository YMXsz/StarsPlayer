package io.github.zennmn.lyrickt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlinx.coroutines.runBlocking

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LyricVoiceAlignmentTest {
    @Test
    fun theSameSingerKeepsTheSameSideAcrossScriptsAndTimingModes() {
        val lines = listOf(
            LyricLine(1000, 2000, LyricVoice("אחת", agent = "lead")),
            LyricLine(1020, 2200, LyricVoice("a second voice"), agent = "second"),
            LyricLine(2300, 3000, LyricVoice("now in English", agent = "lead")),
        )
        for (timing in listOf("Line", "Word")) {
            val rendered = alignLyricVoices(LyricSong(timing = timing, lines = lines))
            assertEquals(listOf(false, true, false), rendered.map { it.duetRightAligned })
            assertEquals(lines.map { it.main }, rendered.map { it.main })
        }
    }

    @Test
    fun ensembleFallbackPreservesExistingLayout() {
        val lines = listOf("a", "b", "c").mapIndexed { i, singer ->
            LyricLine(i * 1000L, i * 1000L + 900L, LyricVoice(singer), agent = singer)
        }
        assertSame(lines, alignLyricVoices(LyricSong(timing = "Word", lines = lines)))
    }

    @Test
    fun nativeDisplayPreparationDoesNotNarrowTheOnlyLeadWhenOtherVoiceAppears() = runBlocking {
        val source = TtmlLyricsParser.parse("""
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata"
                xmlns:am="http://music.apple.com/lyric-ttml-internal" am:timing="Word" xml:lang="ja">
              <head><metadata><ttm:agent xml:id="lead" type="person"/><ttm:agent xml:id="echo" type="other"/></metadata></head>
              <body><div>
                <p begin="1" end="2" ttm:agent="lead"><span begin="1" end="2">&#x6771;&#x4eac;</span></p>
                <p begin="2" end="3" ttm:agent="echo"><span begin="2" end="3">&#x591c;</span></p>
                <p begin="3" end="4" ttm:agent="lead"><span begin="3" end="4">&#x661f;</span></p>
              </div></body>
            </tt>
        """.trimIndent())
        assertEquals(listOf(false, true, false), source.lines.map { it.narrow })
        val displayed = NativeLyricsView.prepareSong(source).document.lines
        assertEquals(listOf(false, true, false), displayed.map { it.duetRightAligned })
        assertEquals(listOf(false, true, false), displayed.map { it.narrow })
        assertEquals(source.lines.map { it.main.tokens }, displayed.map { it.main.tokens })
    }

    @Test
    fun twoActualLeadSingersRemainNarrowAndTheirBackgroundsAreUnchanged() {
        val background = LyricVoice(text = "echo", agent = "background")
        val lines = listOf(
            LyricLine(1000, 2000, LyricVoice("one", agent = "a"), background),
            LyricLine(2000, 3000, LyricVoice("two", agent = "b")),
        )
        val song = LyricSong(timing = "Word", lines = lines, agents = mapOf(
            "a" to LyricAgent("person"), "b" to LyricAgent("person"), "background" to LyricAgent("other"),
        ))
        val displayed = NativeLyricsView.prepareSong(song).document.lines
        assertEquals(listOf(false, true), displayed.map { it.duetRightAligned })
        assertEquals(listOf(true, true), displayed.map { it.narrow })
        assertEquals(background, displayed.first().background)
    }
}

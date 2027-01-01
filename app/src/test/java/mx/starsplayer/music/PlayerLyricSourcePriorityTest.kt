package mx.starsplayer.music

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class PlayerLyricSourcePriorityTest {
    private val ttml = """<tt xmlns="http://www.w3.org/ns/ttml" xmlns:m="http://www.w3.org/ns/ttml#metadata"><body><p begin="1s" end="2s">TTML sample<span m:role="x-translation" xml:lang="en">English sample</span><span m:role="x-translation" xml:lang="zh-CN">Chinese sample</span></p></body></tt>"""
    private val ordinary = "[00:01.00]Ordinary sample"

    @Test fun sidecarWinsWithoutReadingEitherEmbeddedTag() = runBlocking {
        val selected = selectPlayerLyrics(
            sidecars = listOf("Broken", "[00:00.50]Sidecar sample"),
            readSidecar = { it to false },
            readTtml = { error("Must not read embedded TTML") },
            readOrdinary = { error("Must not read embedded ordinary lyric") },
            parse = { text, plain -> parsePlayerLyricsDocument(text, 5000, plain, "en") },
        )!!
        assertEquals(listOf("Sidecar sample"), searchableLyricLines(selected))
    }

    @Test fun validTtmlWinsAndUsesOnlyRequestedLanguage() = runBlocking {
        val selected = selectPlayerLyrics(
            sidecars = emptyList<String>(), readSidecar = { null },
            readTtml = { ttml }, readOrdinary = { error("Must not read ordinary lyrics") },
            parse = { text, plain -> parsePlayerLyricsDocument(text, 5000, plain, "en") },
        )!!
        val lines = searchableLyricLines(selected)
        assertTrue(lines.contains("English sample"))
        assertFalse(lines.contains("Chinese sample"))
        assertTrue(lines.any { it.contains("TTML sample") })
    }

    @Test fun invalidMissingOrEmptyTtmlFallsBackToOrdinaryWithoutDisplayingXmlOrMislabelledText() = runBlocking {
        for (invalid in listOf(null, "", "not XML", "[00:00.50]Mislabeled LRC", "<tt><body/></tt>", "<tt><broken>", "<!DOCTYPE tt [<!ENTITY test 'x'>]><tt><body>&test;</body></tt>")) {
            val selected = selectPlayerLyrics(
                sidecars = emptyList<String>(), readSidecar = { null },
                readTtml = { invalid }, readOrdinary = { ordinary },
                parse = { text, plain -> runCatching { parsePlayerLyricsDocument(text, 5000, plain) }.getOrNull() },
            )!!
            assertEquals(listOf("Ordinary sample"), searchableLyricLines(selected))
        }
    }
}

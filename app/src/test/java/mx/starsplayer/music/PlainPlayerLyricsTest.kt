package mx.starsplayer.music

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class PlainPlayerLyricsTest {
    @Test fun creditsAndParagraphsKeepTheirOriginalOrderWithoutTimestamps() {
        val song = parsePlainPlayerLyrics("Song - Artist\nWords: Author\n\nFirst line\nSecond line")
        assertEquals("None", song.timing)
        assertEquals(listOf("Song - Artist", "Words: Author", "First line", "Second line"), song.lines.map { it.main.text })
        assertEquals(listOf(false, false, true, false), song.lines.map { it.sectionBreakBefore })
    }

    @Test fun timedContentStillUsesTheTimedRendererEvenWhenPlainIsAllowed() = runBlocking {
        val song = checkNotNull(parsePlayerLyricsDocument("[00:01.00]First line\n[00:02.00]Next line", 4_000, true))
        assertEquals("Line", song.timing)
        assertEquals(1_000L, song.lines.first().begin)
    }
}

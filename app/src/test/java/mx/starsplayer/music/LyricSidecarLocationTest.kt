package mx.starsplayer.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LyricSidecarLocationTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun onlySameStemInSameDirectoryIsEligible() {
        val album = temporary.newFolder("album")
        val other = temporary.newFolder("other")
        val audio = File(album, "song.live.flac").apply { writeText("") }
        File(other, "song.live.lrc").writeText("not a sibling")
        File(album, "song.lrc").writeText("different stem")
        File(album, "song.live.md").writeText("unsupported extension")
        assertTrue(sameFolderLyricFiles(audio).isEmpty())
    }

    @Test fun sameStemTextFileIsReadOnlyAfterTimedFormats() {
        val album = temporary.newFolder("textAlbum")
        val audio = File(album, "track.flac").apply { writeText("") }
        File(album, "track.txt").writeText("plain")
        File(album, "track.lrc").writeText("[00:01.00]timed")
        assertEquals(listOf("track.lrc", "track.txt"), sameFolderLyricFiles(audio).map(File::getName))
    }

    @Test fun sameStemSupportsBothFormatsAndPrefersTtml() {
        val album = temporary.newFolder("album")
        val audio = File(album, "track.flac").apply { writeText("") }
        File(album, "track.LRC").writeText("lrc")
        File(album, "track.ttml").writeText("ttml")
        assertEquals(listOf("track.ttml", "track.LRC"), sameFolderLyricFiles(audio).map(File::getName))
    }
    @Test fun wordTtmlV2IsFoundBeforeLrcAndOnlyForExactAudioStem() {
        val album = temporary.newFolder("wordTtml")
        val audio = File(album, "song.live.flac").apply { writeText("") }
        File(album, "song.live.WORD.TTML").writeText("v2")
        File(album, "song.word.ttml").writeText("other song")
        File(album, "song.live.lrc").writeText("fallback")
        val expected = listOf("song.live.WORD.TTML", "song.live.lrc")
        assertEquals(expected, sameFolderLyricFiles(audio).map(File::getName))
        assertEquals(expected, sameFolderLyricFiles(audio, SearchLyricNeighbors()).map(File::getName))
        File(album, "song.live.ttml").writeText("standard")
        assertEquals(listOf("song.live.ttml") + expected, sameFolderLyricFiles(audio).map(File::getName))
    }
}

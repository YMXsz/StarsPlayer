package mx.starsplayer.music

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class LocalLyricsIndexTest {
    @Test fun signaturesDetectAudioUpdatesAndSidecarEditsIdentityAndRemoval() {
        val audio = IndexedAudio(null, 10L, 2000L, 12L)
        val file = LyricFileStamp("/music/track.flac", 20L, 2000L)
        val lrc = LyricFileStamp("/music/track.lrc", 30L, 240L)
        val ttml = LyricFileStamp("/music/track.ttml", 40L, 380L)
        val original = lyricSourceFingerprint(audio, file, listOf(lrc))
        assertEquals(original, lyricSourceFingerprint(audio, file, listOf(lrc)))
        assertNotEquals(original, lyricSourceFingerprint(audio, file, listOf(lrc), "en"))
        assertTrue(original.startsWith(lyricIndexLanguagePrefix("zh-Hans")))
        assertFalse(original.startsWith(lyricIndexLanguagePrefix("en")))
        assertNotEquals(original, lyricSourceFingerprint(audio.copy(generation = 13L), file, listOf(lrc)))
        assertNotEquals(original, lyricSourceFingerprint(audio, file.copy(modified = 21L), listOf(lrc)))
        assertNotEquals(original, lyricSourceFingerprint(audio, file, listOf(lrc.copy(modified = 31L))))
        assertNotEquals(original, lyricSourceFingerprint(audio, file, emptyList()))
        assertNotEquals(original, lyricSourceFingerprint(audio, file, listOf(ttml, lrc)))
    }

    @Test fun preloadFindsTheSameCaseInsensitiveSidecarsInPlayerOrder() {
        val dir = createTempDirectory("preload-lyrics-test").toFile()
        try {
            val audio = File(dir, "Song.FLAC")
            File(dir, "song.LRC").createNewFile()
            File(dir, "Song.TTML").createNewFile()
            File(dir, "other.txt").createNewFile()
            val player = sameFolderLyricFiles(audio)
            val preload = sameFolderLyricFiles(audio, SearchLyricNeighbors())
            assertEquals(listOf("Song.TTML", "song.LRC"), player.map(File::getName))
            assertEquals(player, preload)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun persistentSearchNormalizesCaseWithoutAlteringStoredText() {
        assertEquals("blue 青", foldLyricSearch("BLUE 青"))
        assertEquals(foldLyricSearch("I"), foldLyricSearch("ı"))
        assertEquals("BLUE 青", findLyricExcerpt(listOf("BLUE 青"), "blue"))
    }
}

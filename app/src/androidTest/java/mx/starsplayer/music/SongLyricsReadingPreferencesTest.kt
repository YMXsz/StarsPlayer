package mx.starsplayer.music

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test

class SongLyricsReadingPreferencesTest {
    @Test fun readerDefaultsToTranslationAndRemembersExplicitChoiceIndependentlyOfPlayer() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("test_reader_" + java.util.UUID.randomUUID(), Context.MODE_PRIVATE)
        try {
            val reader = SongLyricsReadingPreferences(prefs)
            val player = PlayerLyricAnnotationPreferences(prefs)
            assertTrue(reader.translationOn)
            assertFalse(player.translationOn)
            assertFalse(player.pronunciationOn)
            reader.toggleTranslation()
            assertFalse(SongLyricsReadingPreferences(prefs).translationOn)
            player.toggleTranslation()
            player.togglePronunciation()
            assertFalse(SongLyricsReadingPreferences(prefs).translationOn)
            val reopened = SongLyricsReadingPreferences(prefs)
            reopened.toggleTranslation()
            assertTrue(SongLyricsReadingPreferences(prefs).translationOn)
            assertTrue(PlayerLyricAnnotationPreferences(prefs).translationOn)
            assertTrue(PlayerLyricAnnotationPreferences(prefs).pronunciationOn)
        } finally {
            prefs.edit().clear().commit()
        }
    }
}
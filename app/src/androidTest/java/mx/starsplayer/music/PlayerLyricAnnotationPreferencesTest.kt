package mx.starsplayer.music

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test

class PlayerLyricAnnotationPreferencesTest {
    @Test fun independentSelectionsSurviveReloadUntilExplicitlyToggled() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("test_annotations_" + java.util.UUID.randomUUID(), Context.MODE_PRIVATE)
        try {
            val settings = PlayerLyricAnnotationPreferences(prefs)
            assertFalse(settings.translationOn)
            assertFalse(settings.pronunciationOn)
            settings.toggleTranslation()
            val reopened = PlayerLyricAnnotationPreferences(prefs)
            assertTrue(reopened.translationOn)
            assertFalse(reopened.pronunciationOn)
            reopened.togglePronunciation()
            val again = PlayerLyricAnnotationPreferences(prefs)
            assertTrue(again.translationOn)
            assertTrue(again.pronunciationOn)
            again.toggleTranslation()
            val finalSettings = PlayerLyricAnnotationPreferences(prefs)
            assertFalse(finalSettings.translationOn)
            assertTrue(finalSettings.pronunciationOn)
        } finally {
            prefs.edit().clear().commit()
        }
    }
}
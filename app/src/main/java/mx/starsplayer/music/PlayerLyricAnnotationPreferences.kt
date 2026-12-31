package mx.starsplayer.music

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit

/** User display preferences, independent of the currently mounted lyric pane or song. */
internal class PlayerLyricAnnotationPreferences(private val preferences: SharedPreferences) {
    var translationOn by mutableStateOf(preferences.getBoolean("lyrics_translation_on", false))
        private set
    var pronunciationOn by mutableStateOf(preferences.getBoolean("lyrics_pronunciation_on", false))
        private set

    fun toggleTranslation() {
        translationOn = !translationOn
        preferences.edit { putBoolean("lyrics_translation_on", translationOn) }
    }

    fun togglePronunciation() {
        pronunciationOn = !pronunciationOn
        preferences.edit { putBoolean("lyrics_pronunciation_on", pronunciationOn) }
    }
}
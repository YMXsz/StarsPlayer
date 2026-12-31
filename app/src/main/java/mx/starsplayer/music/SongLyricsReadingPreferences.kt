package mx.starsplayer.music

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit

/** Static lyrics reader supports translation only, independently of playback annotations. */
internal class SongLyricsReadingPreferences(private val preferences: SharedPreferences) {
    var translationOn by mutableStateOf(preferences.getBoolean("lyrics_reader_translation_on", true))
        private set

    fun toggleTranslation() {
        translationOn = !translationOn
        preferences.edit { putBoolean("lyrics_reader_translation_on", translationOn) }
    }
}
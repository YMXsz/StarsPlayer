package mx.starsplayer.music

import org.junit.Assert.*
import org.junit.Test

class LyricAudioOutputTest {
    @Test fun aQuietNonzeroOutputStillReacts() {
        assertTrue(hasLyricAudioOutput(true, 1f, 8, false))
        assertTrue(hasLyricAudioOutput(true, .0001f, 1, false))
    }

    @Test fun pauseBufferingMuteAndZeroGainDoNotReact() {
        assertFalse(hasLyricAudioOutput(false, 1f, 8, false))
        assertFalse(hasLyricAudioOutput(true, 0f, 8, false))
        assertFalse(hasLyricAudioOutput(true, 1f, 0, false))
        assertFalse(hasLyricAudioOutput(true, 1f, 8, true))
    }
}

package mx.starsplayer.music

import android.media.session.PlaybackState
import androidx.media3.common.Player
import org.junit.Assert.assertEquals
import org.junit.Test

class SystemPlaybackStateTest {
    @Test fun reportsPlayingOnlyWhileAudioActuallyPlays() {
        assertEquals(PlaybackState.STATE_PLAYING, systemPlaybackState(true, true, Player.STATE_READY))
        assertEquals(PlaybackState.STATE_PAUSED, systemPlaybackState(true, false, Player.STATE_READY))
    }

    @Test fun bufferingAndPreparingDoNotAdvanceSystemProgress() {
        assertEquals(PlaybackState.STATE_BUFFERING, systemPlaybackState(true, false, Player.STATE_BUFFERING))
        assertEquals(PlaybackState.STATE_BUFFERING, systemPlaybackState(true, false, null))
    }

    @Test fun pausingWhileBufferingImmediatelyRestoresSystemPlayButton() {
        assertEquals(PlaybackState.STATE_PAUSED, systemPlaybackState(false, false, Player.STATE_BUFFERING))
    }
}
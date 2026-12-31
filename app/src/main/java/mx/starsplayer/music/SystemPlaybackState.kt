package mx.starsplayer.music

import android.media.session.PlaybackState
import androidx.media3.common.Player

// Never advance the system seek bar while waiting for a decoder or audio focus.
internal fun systemPlaybackState(wantsPlayback: Boolean, isPlaying: Boolean, playerState: Int?): Int = when {
    !wantsPlayback -> PlaybackState.STATE_PAUSED
    isPlaying -> PlaybackState.STATE_PLAYING
    playerState == null || playerState == Player.STATE_BUFFERING -> PlaybackState.STATE_BUFFERING
    else -> PlaybackState.STATE_PAUSED
}
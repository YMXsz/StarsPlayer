package mx.starsplayer.music

import android.media.AudioManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.Player
import kotlinx.coroutines.delay

internal fun hasLyricAudioOutput(
    playerIsPlaying: Boolean, playerGain: Float, mediaVolume: Int, mediaMuted: Boolean,
): Boolean = playerIsPlaying && playerGain > 0f && mediaVolume > 0 && !mediaMuted

/**
 * Only gates the visual reaction. The curve stays normalized and is not scaled by
 * volume. Read the routed media stream instead of assuming a speaker or asking
 * for a microphone/capture permission. Sample only while the lyrics can react.
 */
@Composable
internal fun rememberLyricAudioOutput(
    audioManager: AudioManager, player: Player?, active: Boolean,
): State<Boolean> {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    return produceState(false, audioManager, player, active, lifecycle) {
        value = false
        if (!active || player == null) return@produceState
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                while (true) {
                    value = hasLyricAudioOutput(
                        playerIsPlaying = player.isPlaying,
                        playerGain = if (player.isCommandAvailable(Player.COMMAND_GET_VOLUME)) player.volume else 1f,
                        mediaVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC),
                        mediaMuted = audioManager.isStreamMute(AudioManager.STREAM_MUSIC),
                    )
                    delay(125)
                }
            } finally {
                value = false
            }
        }
    }
}

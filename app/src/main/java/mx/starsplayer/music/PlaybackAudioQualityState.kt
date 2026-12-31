package mx.starsplayer.music

import android.content.ContentUris
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class PlaybackAudioSnapshot(
    val songId: Long? = null,
    val displayed: SourceAudioFormat? = null,
    val resolved: Boolean = false,
) {
    fun pending(nextId: Long) = PlaybackAudioSnapshot(nextId, displayed, resolved = false)
    fun detailFor(currentId: Long?): SourceAudioFormat? =
        displayed?.takeIf { resolved && songId != null && songId == currentId && it.quality != null }
}

@Composable
internal fun rememberPlaybackAudioQuality(song: DeviceSong?, mediaRevision: Int): State<PlaybackAudioSnapshot> {
    val context = LocalContext.current.applicationContext
    val source = song?.sourceAudioKey(mediaRevision)
    val ready = source?.let(sourceAudioHeaders::get)
    // This state holder is intentionally not keyed away: a same-tier next track
    // must not remove or animate the badge while the new file header is read.
    return produceState(PlaybackAudioSnapshot(source?.id, ready?.format, ready != null), source) {
        if (source == null) {
            value = PlaybackAudioSnapshot()
            return@produceState
        }
        if (ready != null) {
            value = PlaybackAudioSnapshot(source.id, ready.format, resolved = true)
            return@produceState
        }
        value = value.pending(source.id)
        val result = withContext(Dispatchers.IO) {
            sourceAudioHeaders.load(source) {
                runCatching {
                    val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, source.id)
                    context.contentResolver.openFileDescriptor(uri, "r")?.let { descriptor ->
                        ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { input ->
                            CheckedSourceAudio(readSourceAudioFormat(input.channel))
                        }
                    }
                }.getOrNull()
            }
        }
        value = PlaybackAudioSnapshot(source.id, result?.format, resolved = true)
    }
}

package mx.starsplayer.music

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

internal class PlayerMediaVolume(initial: Int, private val max: Int) {
    private val level = mutableIntStateOf(initial)
    private class Request(val level: Int)
    private var pending: Request? = null
    private val wake = Channel<Unit>(Channel.CONFLATED)
    val fraction: Float get() = level.intValue.toFloat() / max

    fun seek(fraction: Float) {
        val next = (fraction.coerceIn(0f, 1f) * max).roundToInt()
        if (next == level.intValue) return
        level.intValue = next
        pending = Request(next)
        refresh()
    }

    fun refresh() { wake.trySend(Unit) }

    // Access state on the UI thread. Only the latest request is kept while a
    // serial worker is in AudioManager; delayed broadcast echoes cannot yank the slider back.
    suspend fun run(read: () -> Int, write: (Int) -> Unit) {
        for (event in wake) {
            val request = pending
            val actual = withContext(Dispatchers.IO) {
                if (request != null) try { write(request.level) } catch (_: SecurityException) { }
                read()
            }
            if (pending === request) {
                level.intValue = actual.coerceIn(0, max)
                pending = null
            }
        }
    }
}

@Composable
internal fun rememberPlayerMediaVolume(context: Context, manager: AudioManager): PlayerMediaVolume {
    val stream = AudioManager.STREAM_MUSIC
    val volume = remember(manager) {
        PlayerMediaVolume(manager.getStreamVolume(stream), manager.getStreamMaxVolume(stream).coerceAtLeast(1))
    }
    LaunchedEffect(volume) {
        volume.run(read = { manager.getStreamVolume(stream) }, write = { manager.setStreamVolume(stream, it, 0) })
    }
    DisposableEffect(context, volume) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", stream) == stream) {
                    volume.refresh()
                }
            }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter("android.media.VOLUME_CHANGED_ACTION"),
            ContextCompat.RECEIVER_EXPORTED)
        volume.refresh()
        onDispose { context.unregisterReceiver(receiver) }
    }
    return volume
}

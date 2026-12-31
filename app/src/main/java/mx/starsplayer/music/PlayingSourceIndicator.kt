package mx.starsplayer.music

import android.content.Context
import android.media.AudioManager
import androidx.compose.foundation.Canvas
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import io.github.neoruaa.glasmio.core.GlasmioTheme

internal val LocalPlayingRowSource = compositionLocalOf<String?> { null }
internal fun playbackListSourceKey(tab: String, route: String): String = "$tab|" + albumContentRoute(route)

internal fun isPlayingSourceRow(queue: PlaybackQueue, songId: Long, sourceKey: String?): Boolean =
    sourceKey != null && queue.historyReplay == null && queue.rowSourceKey == sourceKey && queue.current?.id == songId &&
        songId !in queue.manualQueueIds && !queue.isRadio

@Composable
internal fun rememberIsPlayingSourceRow(song: DeviceSong): Boolean {
    val sourceKey = LocalPlayingRowSource.current
    val playback = DevicePlayback.get(LocalContext.current.applicationContext)
    val active by remember(sourceKey, song.id, playback) {
        derivedStateOf { isPlayingSourceRow(playback.queue, song.id, sourceKey) }
    }
    return active
}

@Composable
internal fun PlayingSourceThumbnail(song: DeviceSong, size: Dp, active: Boolean, corner: Dp = 6.dp) {
    val shape = RoundedCornerShape(corner)
    Box(Modifier.size(size).clip(shape)) {
        SongThumbnail(song.albumId, Modifier.fillMaxSize(), corner = corner)
        if (active) {
            Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = .36f)))
            PlayingSourceBars(Modifier.align(Alignment.Center).size(20.dp, 17.dp), Color.White)
        }
    }
}

@Composable
internal fun PlayingSourceBars(modifier: Modifier = Modifier, tint: Color = GlasmioTheme.colors.content) {
    val context = LocalContext.current
    val playback = DevicePlayback.get(context.applicationContext)
    val audio = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val isPlaying = playback.isPlaying && playback.prepared
    val output by rememberLyricAudioOutput(audio, playback.player, isPlaying)
    val meter = produceState(0, playback, isPlaying, output) {
        value = 0
        if (isPlaying && output) while (true) {
            value = playback.currentOutputBands()
            delay(33L)
        }
    }
    val packed = if (isPlaying && output) meter.value else 0
    val levels = List(4) { band ->
        val energy = ((packed ushr (8 * band)) and 255) / 255f
        animateFloatAsState(energy, tween(90, easing = FastOutSlowInEasing), label = "Playing output band")
    }
    Canvas(modifier) {
        val dot = 2.2.dp.toPx().coerceAtMost(size.width / 8f)
        val gap = dot * .85f
        val stripWidth = dot * 4 + gap * 3
        val left = (size.width - stripWidth) / 2
        val maxHeight = minOf(size.height, 10.dp.toPx()).coerceAtLeast(dot)
        repeat(4) { bar ->
            val height = dot + (maxHeight - dot) * levels[bar].value
            drawRoundRect(tint, Offset(left + bar * (dot + gap), playingBarTop(size.height, dot, height)),
                Size(dot, height), CornerRadius(dot / 2, dot / 2))
        }
    }
}

/** The dot starts at center; the rising capsule expands at both ends.
 * Its center lifts by a fraction of the growth, never snapping into a new shape. */
internal fun playingBarTop(canvasHeight: Float, dot: Float, height: Float): Float =
    (canvasHeight - height) * .5f - (height - dot).coerceAtLeast(0f) * .15f
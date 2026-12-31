package mx.starsplayer.music

import androidx.media3.common.C
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicLongArray
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Read-only analysis of the same PCM passed to the audio sink, after deck gain.
 * A timestamped 20ms ring follows the playhead, not the decoder's ahead-of-play time. */
internal class PlaybackOutputMeter {
    private val frameMs = 20L
    private val frames = AtomicLongArray(512)
    private var bucket = Long.MIN_VALUE
    private var count = 0
    private var rawSquares = 0.0
    private val bandSquares = DoubleArray(4)
    private val filters = FloatArray(3)
    private val cutoffs = floatArrayOf(160f, 550f, 1600f)
    private var sampleRate = 0
    private var lastUs = Long.MIN_VALUE
    private val coefficients = FloatArray(3)

    fun reset() {
        for (i in 0 until frames.length()) frames.set(i, 0L)
        bucket = Long.MIN_VALUE
        count = 0
        rawSquares = 0.0
        bandSquares.fill(0.0)
        filters.fill(0f)
        lastUs = Long.MIN_VALUE
        sampleRate = 0
    }

    fun read(positionMs: Long): Int {
        if (positionMs < 0) return 0
        val key = positionMs / frameMs
        val packed = frames.get((key % frames.length()).toInt())
        return if (packed ushr 32 == key + 1) packed.toInt() else 0
    }

    fun accept(buffer: ByteBuffer, encoding: Int, channels: Int, rate: Int, startUs: Long) {
        val width = when (encoding) {
            C.ENCODING_PCM_16BIT -> 2
            C.ENCODING_PCM_24BIT -> 3
            C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 4
            else -> return
        }
        if (channels <= 0 || rate <= 0 || startUs < 0) return
        val stride = (rate / 8000).coerceAtLeast(1)
        if (sampleRate != rate || (lastUs != Long.MIN_VALUE && kotlin.math.abs(startUs - lastUs) > 200_000L)) {
            reset()
            sampleRate = rate
            for (i in coefficients.indices) coefficients[i] = (1.0 - exp(-2 * PI * cutoffs[i] * stride / rate)).toFloat()
        }
        val data = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        val frameBytes = width * channels
        val frameCount = data.remaining() / frameBytes
        val first = data.position()
        fun sample(offset: Int): Float = when (encoding) {
            C.ENCODING_PCM_16BIT -> data.getShort(offset) / 32768f
            C.ENCODING_PCM_FLOAT -> data.getFloat(offset).takeIf { it.isFinite() }?.coerceIn(-1f, 1f) ?: 0f
            C.ENCODING_PCM_32BIT -> data.getInt(offset) / 2147483648f
            else -> ((data.get(offset).toInt() and 255) or
                ((data.get(offset + 1).toInt() and 255) shl 8) or (data.get(offset + 2).toInt() shl 16)) / 8388608f
        }
        var frame = 0
        while (frame < frameCount) {
            val time = startUs + frame * 1_000_000L / rate
            val nextBucket = time / (frameMs * 1000)
            if (nextBucket != bucket) {
                publish()
                bucket = nextBucket
                count = 0
                rawSquares = 0.0
                bandSquares.fill(0.0)
            }
            val offset = first + frame * frameBytes
            val left = sample(offset)
            val right = if (channels > 1) sample(offset + width) else left
            // Use signed strongest channel, so antiphase stereo does not appear silent.
            val x = if (kotlin.math.abs(left) >= kotlin.math.abs(right)) left else right
            rawSquares += (x * x).toDouble()
            for (i in filters.indices) filters[i] += coefficients[i] * (x - filters[i])
            val a = filters[0]
            val b = filters[1] - filters[0]
            val c = filters[2] - filters[1]
            val d = x - filters[2]
            bandSquares[0] += (a * a).toDouble()
            bandSquares[1] += (b * b).toDouble()
            bandSquares[2] += (c * c).toDouble()
            bandSquares[3] += (d * d).toDouble()
            count++
            frame += stride
        }
        lastUs = startUs + frameCount * 1_000_000L / rate
        // Publish the accumulated partial frame as well, then refine it when the next
        // buffer completes that frame. Nothing is fabricated for unavailable timestamps.
        publish()
    }

    private fun publish() {
        if (bucket < 0 || count == 0) return
        val rms = sqrt(rawSquares / count)
        var packed = 0
        if (rms > .0005) {
            for (i in bandSquares.indices) {
                val energy = sqrt(bandSquares[i] / count)
                val db = 20 * log10(energy.coerceAtLeast(.000001))
                val level = (((db + 62.0) / 52.0).coerceIn(0.0, 1.0) * 255.0).roundToInt()
                packed = packed or (level shl (i * 8))
            }
        }
        frames.set((bucket % frames.length()).toInt(), ((bucket + 1) shl 32) or (packed.toLong() and 0xffffffffL))
    }
}
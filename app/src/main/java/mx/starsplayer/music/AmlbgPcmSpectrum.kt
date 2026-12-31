package mx.starsplayer.music

import androidx.media3.common.C
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLongArray
import kotlin.math.roundToInt

/**
 * Feed AMLBG's existing 48-band FFT from the decoded PCM already going
 * to the audio sink. The audio thread only copies downsampled samples.
 * The bounded, background-priority worker performs FFT and publishes
 * timestamped energy; it never blocks audio or the UI, nor decodes again.
 */
internal class AmlbgPcmSpectrum {
    private class Stream {
        val frames = AtomicLongArray(512)
        val pending = ConcurrentLinkedQueue<Chunk>()
        val queued = AtomicInteger()
    }
    private data class Chunk(val stream: Stream, val samples: FloatArray,
        val rate: Int, val stride: Int, val startUs: Long)
    @Volatile private var stream = Stream()
    private val running = AtomicBoolean(false)
    private var inputRate = 0
    private var nextFrame = 0
    private var expectedUs = Long.MIN_VALUE

    // Accessed only by the spectrum executor.
    private var analyzedStream: Stream? = null
    private var analyzer: BreathSpectrum? = null
    private var analyzedRate = 0
    private var analyzedNextUs = Long.MIN_VALUE

    fun reset() {
        stream = Stream()
        inputRate = 0
        nextFrame = 0
        expectedUs = Long.MIN_VALUE
    }

    fun read(positionMs: Long): Int {
        // Always read all neighbouring samples from the same seek generation.
        val frames = stream.frames
        return sampleAmlbgBands(positionMs) { key ->
            val entry = frames.get((key % 512).toInt())
            if (entry ushr 32 == key + 1) entry.toInt() else null
        }
    }

    fun accept(buffer: ByteBuffer, encoding: Int, channels: Int, rate: Int, startUs: Long) {
        val width = when (encoding) {
            C.ENCODING_PCM_16BIT -> 2
            C.ENCODING_PCM_24BIT -> 3
            C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 4
            else -> return
        }
        if (channels <= 0 || rate <= 0 || startUs < 0) return
        if (inputRate != rate || (expectedUs != Long.MIN_VALUE &&
                kotlin.math.abs(startUs - expectedUs) > 200_000L)) {
            reset()
            inputRate = rate
        }
        val data = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        val frameBytes = width * channels
        val frames = data.remaining() / frameBytes
        val stride = (rate / 22050).coerceAtLeast(1)
        val firstFrame = nextFrame
        val count = if (frames <= firstFrame) 0 else (frames - firstFrame + stride - 1) / stride
        nextFrame = firstFrame + count * stride - frames
        expectedUs = startUs + frames * 1_000_000L / rate
        if (count == 0) return
        val target = stream
        if (target.queued.incrementAndGet() > 24) {
            target.queued.decrementAndGet()
            return
        }
        val samples = FloatArray(count)
        val first = data.position()
        fun sample(offset: Int): Float = when (encoding) {
            C.ENCODING_PCM_16BIT -> data.getShort(offset) / 32768f
            C.ENCODING_PCM_FLOAT -> data.getFloat(offset).takeIf(Float::isFinite)?.coerceIn(-1f, 1f) ?: 0f
            C.ENCODING_PCM_32BIT -> data.getInt(offset) / 2147483648f
            else -> ((data.get(offset).toInt() and 255) or
                ((data.get(offset + 1).toInt() and 255) shl 8) or (data.get(offset + 2).toInt() shl 16)) / 8388608f
        }
        for (i in samples.indices) {
            val offset = first + (firstFrame + i * stride) * frameBytes
            val left = sample(offset)
            val right = if (channels > 1) sample(offset + width) else left
            samples[i] = (left + right) * .5f
        }
        target.pending.offer(Chunk(target, samples, rate, stride, startUs + firstFrame * 1_000_000L / rate))
        schedule()
    }

    private fun schedule() {
        if (!running.compareAndSet(false, true)) return
        worker.execute {
            try {
                // Bound a turn so two decks can share the same worker during AutoMix.
                repeat(16) {
                    val active = stream
                    val chunk = active.pending.poll() ?: return@execute
                    active.queued.decrementAndGet()
                    if (chunk.stream === stream) analyze(chunk)
                }
            } finally {
                running.set(false)
                if (stream.pending.isNotEmpty()) schedule()
            }
        }
    }

    private fun analyze(chunk: Chunk) {
        val old = analyzer
        if (analyzedStream !== chunk.stream || analyzedRate != chunk.rate || old == null ||
            old.size >= 44_900 || (analyzedNextUs != Long.MIN_VALUE &&
                kotlin.math.abs(chunk.startUs - analyzedNextUs) > 8_000L)) {
            analyzedStream = chunk.stream
            analyzedRate = chunk.rate
            val anchor = chunk.startUs / 1000
            val target = chunk.stream
            analyzer = BreathSpectrum(chunk.rate, chunk.stride, captureAmlbg = true,
                onAmlbgFrame = { frame, packed, offsetMs ->
                    // Same time origin as LyricBreathTrack. The output ring
                    // remains local to this stream even if a seek resets it.
                    val time = anchor + frame * LyricBreathStepMs.toLong() + offsetMs
                    if (time >= 0) {
                        val key = time / LyricBreathStepMs
                        target.frames.set((key % 512).toInt(),
                            ((key + 1) shl 32) or (packed.toLong() and 0xffffffffL))
                    }
                })
        }
        val current = checkNotNull(analyzer)
        for (sample in chunk.samples) current.add(sample)
        analyzedNextUs = chunk.startUs + chunk.samples.size.toLong() * chunk.stride * 1_000_000L / chunk.rate
    }

    private companion object {
        val worker = Executors.newSingleThreadExecutor { action ->
            Thread({
                runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND) }
                action.run()
            }, "Stars-AMLBG-Spectrum").apply { isDaemon = true }
        }
    }
}


/** Interpolate real timestamped PCM analyses. A missing worker result is not
 * the same as a valid zero-energy frame (silence). Bridge at most one missing
 * 20ms slot, never extrapolate a stale spectrum across a seek or outage. */
internal inline fun sampleAmlbgBands(positionMs: Long, sample: (Long) -> Int?): Int {
    if (positionMs < 0) return 0
    val key = positionMs / LyricBreathStepMs
    val fraction = (positionMs % LyricBreathStepMs).toFloat() / LyricBreathStepMs
    val current = sample(key)
    val next = sample(key + 1)
    if (current != null) return if (next != null) interpolateAmlbgBands(current, next, fraction) else current
    val previous = if (key > 0) sample(key - 1) else null
    return if (previous == null) 0
        else if (next != null) interpolateAmlbgBands(previous, next, (1f + fraction) * .5f)
        else previous
}

internal fun interpolateAmlbgBands(a: Int, b: Int, fraction: Float): Int {
    var result = 0
    for (i in 0 until 4) {
        val left = (a ushr (i * 8)) and 255
        val right = (b ushr (i * 8)) and 255
        result = result or ((left + (right - left) * fraction).roundToInt().coerceIn(0, 255) shl (i * 8))
    }
    return result
}
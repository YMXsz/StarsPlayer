package mx.starsplayer.music

import android.content.ContentUris
import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.provider.MediaStore
import android.util.LruCache
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.decodeLocalMp4Pcm
import androidx.compose.runtime.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

internal const val LyricBreathStepMs = 20

// Raise real accents above the quiet background bed; zero never invents motion.
internal fun lyricPulsePressure(level: Float): Float {
    val accent = ((level - .09f) / .56f).coerceIn(0f, 1f)
    return accent * accent * (3f - 2f * accent)
}

internal class LyricBreathTrack(internal val levels: ByteArray, private val firstMs: Int,
    private val amlbgLevels: ByteArray = ByteArray(0)) {
    fun amlbgEnergyAt(positionMs: Long): FloatArray {
        val t = (positionMs - firstMs).toDouble() / LyricBreathStepMs
        if (t < 0 || t >= levels.size || amlbgLevels.size < levels.size*4) return FloatArray(4)
        val i = t.toInt()
        return FloatArray(4) { b ->
            val a = (amlbgLevels[i*4+b].toInt() and 255) / 255f
            val next = (amlbgLevels.getOrNull((i+1)*4+b)?.toInt()?.and(255) ?: 0) / 255f
            a + (next-a)*(t-i).toFloat()
        }
    }
    fun levelAt(positionMs: Long): Float {
        val t = (positionMs - firstMs).toDouble() / LyricBreathStepMs
        if (t < 0 || t >= levels.size) return 0f
        val i = t.toInt()
        val a = (levels[i].toInt() and 255) / 255f
        val b = (levels.getOrNull(i + 1)?.toInt()?.and(255) ?: 0) / 255f
        return a + (b - a) * (t - i).toFloat()
    }

    companion object { val Empty = LyricBreathTrack(ByteArray(0), 0) }
}

/**
 * Relative band energy plus positive spectral flux: an attack is a change,
 * not a sustained bass note. Long-term baselines adapt to each recording.
 * The short envelope is indexed by media time; no synthetic BPM clock.
 */
internal class LyricEnergyFollower {
    private var lowAverage = 0f
    private var midAverage = 0f
    private var lowFluxAverage = 0f
    private var midFluxAverage = 0f
    private var previousLow = 0f
    private var previousMid = 0f
    private var envelope = 0f

    fun step(low: Float, mid: Float, lowFlux: Float = 0f, midFlux: Float = 0f): Float {
        val lowRise = maxOf(0f, low - previousLow)
        val midRise = maxOf(0f, mid - previousMid)
        previousLow = low
        previousMid = mid
        val lowChange = maxOf(lowRise, lowFlux)
        val midChange = maxOf(midRise, midFlux)
        fun accent(change: Float, baseline: Float, energy: Float, average: Float): Float {
            // A fixed floor rejects numerical noise; a relative floor adapts
            // to dense percussion and different mastering levels.
            val threshold = maxOf(.012f, baseline * 1.45f)
            val novelty = ((change - threshold) / maxOf(.055f, baseline * 2.4f)).coerceIn(0f, 1f)
            val relative = (energy / maxOf(.08f, average)).coerceIn(0f, 1f)
            return novelty * relative
        }
        val bassAccent = accent(lowChange, lowFluxAverage, low, lowAverage)
        val midAccent = accent(midChange, midFluxAverage, mid, midAverage)
        lowAverage += (low - lowAverage) * Baseline
        midAverage += (mid - midAverage) * Baseline
        lowFluxAverage += (lowChange - lowFluxAverage) * Baseline
        midFluxAverage += (midChange - midFluxAverage) * Baseline
        val target = maxOf(bassAccent, .38f * midAccent)
        envelope = maxOf(target, envelope * Release)
        return envelope.coerceIn(0f, 1f)
    }

    private companion object {
        val Baseline = 1f - exp(-LyricBreathStepMs / 1800f)
        val Release = exp(-LyricBreathStepMs / 220f)
    }
}

private const val BreathFftSize = 1024
private const val MaxBreathFrames = 45_001
private val bitReverse = IntArray(BreathFftSize) { Integer.reverse(it) ushr 22 }
private val cosine = FloatArray(BreathFftSize / 2) { cos(2.0 * Math.PI * it / BreathFftSize).toFloat() }
private val sine = FloatArray(BreathFftSize / 2) { -sin(2.0 * Math.PI * it / BreathFftSize).toFloat() }
private val audioWindow = FloatArray(BreathFftSize) {
    val phase = 2.0 * Math.PI * it / (BreathFftSize - 1)
    (.42 - .5 * cos(phase) + .08 * cos(2 * phase)).toFloat()
}
private val magnitudeScale = 2f / audioWindow.sum()

internal class BreathSpectrum(
    private val inputRate: Int,
    private val stride: Int,
    expectedDurationMs: Long = 0,
    private val captureAmlbg: Boolean = false,
    private val onAmlbgFrame: ((frame: Int, packed: Int, offsetMs: Int) -> Unit)? = null,
) {
    private val binHop = inputRate * LyricBreathStepMs
    private val hzPerBin = inputRate.toFloat() / (stride * BreathFftSize)
    private val low = ceil(40f / hzPerBin).toInt().coerceIn(1, BreathFftSize / 2 - 1)
    private val high = floor(180f / hzPerBin).toInt().coerceIn(low, BreathFftSize / 2 - 1)
    private val midEnd = ceil(2200f / hzPerBin).toInt().coerceIn(high + 2, BreathFftSize / 2)
    private val windowMiddleMs = (500f / hzPerBin).roundToInt()
    private val waveform = FloatArray(BreathFftSize)
    private val spectrumRe = FloatArray(BreathFftSize)
    private val spectrumIm = FloatArray(BreathFftSize)
    private val previousLevels = FloatArray(midEnd)
    private val motion = LyricEnergyFollower()
    private var cursor = 0
    private var binClock = 0
    private var values = ByteArray((expectedDurationMs / LyricBreathStepMs + 2).toInt().coerceIn(128, MaxBreathFrames))
    private var amlValues = if (captureAmlbg) ByteArray(values.size*4) else ByteArray(0)
    private val amlSmoothed = FloatArray(48)
    private val amlEdges = IntArray(49) { i ->
        val top = minOf(16000f, hzPerBin * (BreathFftSize/2) * .98f)
        val bottom = minOf(40f, top*.5f)
        (bottom * Math.pow((top/bottom).toDouble(), i/48.0) / hzPerBin).roundToInt()
            .coerceIn(1, BreathFftSize/2-1)
    }
    private fun recordAmlbg(frame: Int) {
        if (!captureAmlbg) return
        if (amlValues.size < (frame+1)*4) amlValues = amlValues.copyOf(values.size*4)
        var low = 0f; var mid = 0f; var high = 0f
        val decay = exp(-LyricBreathStepMs/430f)
        for (b in 0 until 48) {
            val from=amlEdges[b]; val to=maxOf(from+1, amlEdges[b+1]).coerceAtMost(BreathFftSize/2)
            var sum=0f
            for (k in from until to) {
                val re=spectrumRe[k]; val im=spectrumIm[k]
                sum += sqrt(re*re+im*im)*magnitudeScale
            }
            val db=20f*log10((sum/(to-from).coerceAtLeast(1)).coerceAtLeast(.00001f))
            val normalized=((db+66f)/66f).coerceIn(0f,1f)
            val smoothed=maxOf(amlSmoothed[b]*decay, normalized)
            amlSmoothed[b]=smoothed
            when { b<14 -> low+=smoothed; b<30 -> mid+=smoothed; else -> high+=smoothed }
        }
        low/=14f;mid/=16f;high/=18f
        amlValues[frame*4]=(low*255f).roundToInt().toByte()
        amlValues[frame*4+1]=(mid*255f).roundToInt().toByte()
        amlValues[frame*4+2]=(high*255f).roundToInt().toByte()
        amlValues[frame*4+3]=((.5f*low+.35f*mid+.15f*high)*255f).roundToInt().toByte()
        if (onAmlbgFrame != null) {
            var packed = 0
            for (i in 0..3) packed = packed or ((amlValues[frame*4+i].toInt() and 255) shl (8*i))
            onAmlbgFrame.invoke(frame, packed, LyricBreathStepMs - windowMiddleMs)
        }
    }
    var size = 0
        private set

    fun add(sample: Float) {
        waveform[cursor] = sample
        cursor = (cursor + 1) and (BreathFftSize - 1)
        binClock += stride * 1000
        if (binClock < binHop || size == MaxBreathFrames) return
        binClock -= binHop
        transform()
        var lowSum = 0f
        var midSum = 0f
        var lowFlux = 0f
        var midFlux = 0f
        var lowMagnitude = 0f
        var midMagnitude = 0f
        for (i in low until midEnd) {
            val re = spectrumRe[i]
            val im = spectrumIm[i]
            val magnitude = sqrt(re * re + im * im) * magnitudeScale
            // Log compression retains soft percussion without letting a
            // loud sustained tone dominate. Only positive changes count.
            val db = 20f * log10(magnitude.coerceAtLeast(.00001f))
            val level = ((db + 90f) / 75f).coerceIn(0f, 1f)
            val flux = (level - previousLevels[i]).coerceAtLeast(0f)
            previousLevels[i] = level
            if (i <= high) {
                lowMagnitude += magnitude
                lowSum += level
                lowFlux += flux
            } else {
                midMagnitude += magnitude
                midSum += level
                midFlux += flux
            }
        }
        if (size == values.size) values = values.copyOf((values.size * 2).coerceAtMost(MaxBreathFrames))
        val lowCount = high - low + 1
        val midCount = midEnd - high - 1
        // Suppress tiny FFT leakage from distant frequencies before log-level
        // changes can masquerade as a bass attack.
        val lowGate = ((lowMagnitude / lowCount - .0004f) / .004f).coerceIn(0f, 1f)
        val midGate = ((midMagnitude / midCount - .0002f) / .0015f).coerceIn(0f, 1f)
        recordAmlbg(size)
        values[size++] = (255f * motion.step(lowSum / lowCount * lowGate, midSum / midCount * midGate,
            lowFlux / lowCount * lowGate, midFlux / midCount * midGate))
            .roundToInt().toByte()
    }

    private fun transform() {
        for (i in 0 until BreathFftSize) {
            val destination = bitReverse[i]
            spectrumRe[destination] = waveform[(cursor + i) and (BreathFftSize - 1)] * audioWindow[i]
            spectrumIm[destination] = 0f
        }
        var width = 2
        while (width <= BreathFftSize) {
            val half = width / 2
            val coefficientStep = BreathFftSize / width
            for (base in 0 until BreathFftSize step width) {
                for (j in 0 until half) {
                    val a = base + j
                    val b = a + half
                    val k = j * coefficientStep
                    val re = spectrumRe[b] * cosine[k] - spectrumIm[b] * sine[k]
                    val im = spectrumRe[b] * sine[k] + spectrumIm[b] * cosine[k]
                    spectrumRe[b] = spectrumRe[a] - re
                    spectrumIm[b] = spectrumIm[a] - im
                    spectrumRe[a] += re
                    spectrumIm[a] += im
                }
            }
            width *= 2
        }
    }

    fun finish(startMs: Int): LyricBreathTrack =
        LyricBreathTrack(values.copyOf(size), startMs + LyricBreathStepMs - windowMiddleMs, if(captureAmlbg) amlValues.copyOf(size*4) else ByteArray(0))
}

/** Publish bounded immutable prefixes so real audio can drive the effect
 * before the entire song has finished decoding. Only complete tracks are cached. */
private class BreathProgress(private val publish: (LyricBreathTrack) -> Unit) {
    private var lastPublishedAt = 0L
    private var publishedSize = 0
    fun report(spectrum: BreathSpectrum, startMs: Int) {
        if (startMs < 0 || spectrum.size < 15 || spectrum.size <= publishedSize) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (publishedSize != 0 && now - lastPublishedAt < 350L) return
        publishedSize = spectrum.size
        lastPublishedAt = now
        publish(spectrum.finish(startMs))
    }
}

private data class LyricBreathSource(val id: Long, val durationMs: Long, val dateAdded: Long)
private val breathCache = LruCache<LyricBreathSource, LyricBreathTrack>(10)
private val breathWorker = Dispatchers.IO.limitedParallelism(1)

@Composable
internal fun rememberLyricBreathTrack(context: Context, song: DeviceSong?, eligible: Boolean): State<LyricBreathTrack> {
    val source = song?.let { LyricBreathSource(it.id, it.durationMs, it.dateAdded) }
    return key(source) {
        produceState(source?.let(breathCache::get) ?: LyricBreathTrack.Empty, source, eligible) {
            if (!eligible || source == null) return@produceState
            breathCache[source]?.let { value = it; return@produceState }
            delay(320) // Never make decoding compete with the pane's first animation frames.
            val result = withContext(breathWorker) {
                withTimeoutOrNull(18_000) {
                    analyzeLyricBreathing(context.applicationContext, source) { prefix ->
                        // The source-keyed State only receives immutable, time-aligned frames.
                        if (prefix.levels.size > value.levels.size) value = prefix
                    }
                }
            }
            if (result != null && result.levels.isNotEmpty()) {
                breathCache.put(source, result)
                value = result
                android.util.Log.i("StarsLyricBreath", "Rendered ${result.levels.size} audio envelope frames")
            }
        }
    }
}

private suspend fun analyzeLyricBreathing(context: Context, source: LyricBreathSource,
    publish: (LyricBreathTrack) -> Unit): LyricBreathTrack {
    if (source.durationMs !in 2_300L..900_000L) return LyricBreathTrack.Empty
    return analyzePlatformPcm(context, source, BreathProgress(publish))
        ?.takeIf { it.levels.isNotEmpty() }
        ?: analyzeSoftwareMp4(context, source, BreathProgress(publish))
}

private suspend fun analyzeSoftwareMp4(context: Context, source: LyricBreathSource,
    progress: BreathProgress): LyricBreathTrack {
    val jobContext = coroutineContext
    var envelope: BreathSpectrum? = null
    var stride = 1
    var nextFrame = 0
    var startMs = -1
    return try {
        val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, source.id)
        decodeLocalMp4Pcm(context, uri, { jobContext.ensureActive() }) { input, timeUs, rate, channels ->
            if (rate > 0 && channels > 0) {
                if (envelope == null) {
                    stride = (rate / 22050).coerceAtLeast(1)
                    envelope = BreathSpectrum(rate, stride, source.durationMs, (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0)
                    startMs = (timeUs / 1000).toInt().coerceAtLeast(0)
                }
                val frameBytes = channels * 2
                val frames = input.remaining() / frameBytes
                val start = input.position()
                var frame = nextFrame
                while (frame < frames) {
                    val offset = start + frame * frameBytes
                    val left = input.getShort(offset) / 32768f
                    val right = if (channels > 1) input.getShort(offset + 2) / 32768f else left
                    envelope?.add((left + right) * .5f)
                    frame += stride
                }
                nextFrame = frame - frames
                envelope?.let { progress.report(it, startMs) }
            }
        }
        envelope?.finish(startMs) ?: LyricBreathTrack.Empty
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        LyricBreathTrack.Empty
    }
}

private suspend fun analyzePlatformPcm(context: Context, source: LyricBreathSource,
    progress: BreathProgress): LyricBreathTrack? {
    val extractor = MediaExtractor()
    var decoder: MediaCodec? = null
    try {
        val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, source.id)
        extractor.setDataSource(context, uri, null)
        val track = (0 until extractor.trackCount).firstOrNull {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        } ?: return null
        extractor.selectTrack(track)
        val format = extractor.getTrackFormat(track)
        val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
        // Android's built-in decoder support for ALAC varies across devices.
        if (mime == "audio/alac") return null
        val codec = MediaCodec.createDecoderByType(mime)
        decoder = codec
        codec.configure(format, null, null, 0)
        codec.start()
        var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        var stride = (rate / 22050).coerceAtLeast(1)
        var encoding = AudioFormat.ENCODING_PCM_16BIT
        var envelope = BreathSpectrum(rate, stride, source.durationMs, (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0)
        var startMs = -1
        var inputEnded = false
        var outputEnded = false
        var iterations = 0
        var nextFrame = 0
        val info = MediaCodec.BufferInfo()
        while (!outputEnded && envelope.size < MaxBreathFrames) {
            coroutineContext.ensureActive()
            if (++iterations % 32 == 0) delay(1)
            if (!inputEnded) {
                val input = codec.dequeueInputBuffer(0)
                if (input >= 0) {
                    val dst = codec.getInputBuffer(input) ?: return LyricBreathTrack.Empty
                    dst.clear()
                    val n = extractor.readSampleData(dst, 0)
                    if (n < 0) {
                        codec.queueInputBuffer(input, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputEnded = true
                    } else {
                        codec.queueInputBuffer(input, 0, n, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
            }
            when (val output = codec.dequeueOutputBuffer(info, 6_000)) {
                MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    val pcm = codec.outputFormat
                    rate = pcm.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    channels = pcm.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    encoding = if (pcm.containsKey(MediaFormat.KEY_PCM_ENCODING))
                        pcm.getInteger(MediaFormat.KEY_PCM_ENCODING) else AudioFormat.ENCODING_PCM_16BIT
                    stride = (rate / 22050).coerceAtLeast(1)
                    if (startMs < 0) envelope = BreathSpectrum(rate, stride, source.durationMs, (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0)
                }
                else -> if (output >= 0) {
                    val pcm = codec.getOutputBuffer(output)?.order(ByteOrder.LITTLE_ENDIAN)
                    if (pcm != null && info.size > 0 && channels > 0 &&
                        info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                        val width = when (encoding) {
                            AudioFormat.ENCODING_PCM_FLOAT, AudioFormat.ENCODING_PCM_32BIT -> 4
                            AudioFormat.ENCODING_PCM_24BIT_PACKED -> 3
                            AudioFormat.ENCODING_PCM_16BIT -> 2
                            else -> return LyricBreathTrack.Empty
                        }
                        if (startMs < 0) startMs = (info.presentationTimeUs / 1_000).toInt().coerceAtLeast(0)
                        val frameBytes = width * channels
                        val frames = (minOf(info.size, pcm.limit() - info.offset) / frameBytes).coerceAtLeast(0)
                        var frame = nextFrame
                        while (frame < frames) {
                            val offset = info.offset + frame * frameBytes
                            fun readSample(index: Int): Float = when (encoding) {
                                AudioFormat.ENCODING_PCM_FLOAT -> pcm.getFloat(index).let { if (it.isFinite()) it.coerceIn(-1f, 1f) else 0f }
                                AudioFormat.ENCODING_PCM_32BIT -> pcm.getInt(index) / 2147483648f
                                AudioFormat.ENCODING_PCM_24BIT_PACKED ->
                                    (((pcm.get(index).toInt() and 255) or ((pcm.get(index + 1).toInt() and 255) shl 8) or
                                        (pcm.get(index + 2).toInt() shl 16)) / 8388608f)
                                else -> pcm.getShort(index) / 32768f
                            }
                            val left = readSample(offset)
                            val right = if (channels > 1) readSample(offset + width) else left
                            envelope.add((left + right) * .5f)
                            frame += stride
                        }
                        nextFrame = frame - frames
                        progress.report(envelope, startMs)
                    }
                    outputEnded = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    codec.releaseOutputBuffer(output, false)
                }
            }
        }
        return if (startMs < 0) null else envelope.finish(startMs)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        return null
    } finally {
        runCatching { decoder?.release() }
        extractor.release()
    }
}

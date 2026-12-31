package mx.starsplayer.music

import android.content.ContentUris
import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.provider.MediaStore
import android.util.LruCache
import android.util.Log
import android.os.SystemClock
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.decodeLocalMp4Pcm
import kotlinx.coroutines.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext
import kotlin.math.sqrt

private data class MixAnalysisKey(val id: Long,val duration: Long,val added: Long)
private val mixCache = LruCache<MixAnalysisKey, MixTrackAnalysis>(24)
private val unavailableUntil = LruCache<MixAnalysisKey,Long>(32)
private val analysisWorker = BoundedMixAnalysisWorker<MixAnalysisKey,MixTrackAnalysis>()

internal suspend fun analyzeMixTrack(context: Context,song: DeviceSong): MixTrackAnalysis? {
    if (song.durationMs !in 12_000L..3_600_000L) return null
    val key = MixAnalysisKey(song.id,song.durationMs,song.dateAdded)
    mixCache[key]?.let { return it }
    if ((unavailableUntil[key] ?: 0L) > SystemClock.elapsedRealtime()) return null
    val application = context.applicationContext
    val attempt = analysisWorker.run(key) {
        try {
            val platform = analyzeMixPlatform(application,song)
            coroutineContext.ensureActive()
            platform ?: analyzeMixMp4(application,song)
        } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
    }
    when(attempt.status) {
        MixAnalysisStatus.Completed -> {
            val result = attempt.value
            if (result != null) {
                mixCache.put(key,result)
                unavailableUntil.remove(key)
            } else {
                unavailableUntil.put(key,SystemClock.elapsedRealtime()+60_000L)
            }
            return result
        }
        MixAnalysisStatus.TimedOut -> {
            // Do not retry a slow/stuck decoder for the next song immediately.
            unavailableUntil.put(key,SystemClock.elapsedRealtime()+300_000L)
            Log.w("StarsAutoMix","Analysis timed out id=${song.id}; returning without waiting for decoder cancellation")
        }
        MixAnalysisStatus.Busy -> {
            // No queue and no negative-cache penalty for otherwise valid tracks.
            Log.i("StarsAutoMix","Analysis capacity busy id=${song.id}; using safe fallback")
        }
    }
    return null
}

private class MixAccumulator(val startMs: Long,val finishMs: Long) {
    private val count = ((finishMs-startMs+MixFrameMs-1)/MixFrameMs).toInt().coerceAtLeast(1)
    private val power = DoubleArray(count)
    private val lowPower = DoubleArray(count)
    private val samples = IntArray(count)
    private var low = 0f
    private var lastMs = -100L
    private var spectrum:MixSpectrumAnalysis?=null
    fun accept(input: ByteBuffer,timeUs: Long,rate: Int,channels: Int,encoding: Int) {
        if (rate <= 0 || channels <= 0) return
        val width = when(encoding) {
            AudioFormat.ENCODING_PCM_FLOAT, AudioFormat.ENCODING_PCM_32BIT -> 4
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> 3
            AudioFormat.ENCODING_PCM_16BIT -> 2
            else -> return
        }
        val frameBytes = width*channels
        val origin = input.position()
        val frames = input.remaining()/frameBytes
        if (timeUs/1000 > finishMs || timeUs/1000 + frames*1000L/rate < startMs) return
        val stride = (rate/11025).coerceAtLeast(1)
        val alpha = (2 * Math.PI * 180.0 * stride / rate).toFloat().coerceIn(.01f,.5f)
        fun sample(p:Int):Float = when(encoding) {
            AudioFormat.ENCODING_PCM_FLOAT -> input.getFloat(p).let { if(it.isFinite()) it.coerceIn(-1f,1f) else 0f }
            AudioFormat.ENCODING_PCM_32BIT -> input.getInt(p)/2147483648f
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> (((input.get(p).toInt() and 255) or ((input.get(p+1).toInt() and 255) shl 8) or (input.get(p+2).toInt() shl 16))/8388608f)
            else -> input.getShort(p)/32768f
        }
        var f = 0
        while (f < frames) {
            val ms = timeUs/1000 + f*1000L/rate
            val i=((ms-startMs)/MixFrameMs).toInt()
            if(ms>=startMs && i in 0 until count) {
                val p=origin+f*frameBytes
                val l=sample(p)
                val r=if(channels>1) sample(p+width) else l
                val mono=(l+r)*.5f
                val spectral=spectrum ?: MixSpectrumAnalysis(rate/stride).also{spectrum=it}
                spectral.accept(mono,ms)
                if (ms-lastMs>50) low=mono
                low += (mono-low)*alpha
                lastMs=ms
                power[i] += ((l*l+r*r)*.5f).toDouble()
                lowPower[i] += (low*low).toDouble()
                samples[i]++
            }
            f+=stride
        }
    }
    fun finish():MixSegment? {
        if (samples.count { it>0 } < count*.75) return null
        return MixSegment(startMs,FloatArray(count){sqrt(power[it]/samples[it].coerceAtLeast(1)).toFloat()},
            FloatArray(count){sqrt(lowPower[it]/samples[it].coerceAtLeast(1)).toFloat()},spectrum?.finish(),spectrum?.localFeatures().orEmpty())
    }
}

private suspend fun analyzeMixMp4(context:Context,song:DeviceSong):MixTrackAnalysis? {
    val active=coroutineContext
    val head=MixAccumulator(0,minOf(MixAnalysisWindowMs,song.durationMs))
    val tail=MixAccumulator(maxOf(0,song.durationMs-MixAnalysisWindowMs),song.durationMs)
    val uri=ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,song.id)
    return try {
        decodeLocalMp4Pcm(context,uri,{active.ensureActive()}){pcm,time,rate,channels->
            head.accept(pcm,time,rate,channels,AudioFormat.ENCODING_PCM_16BIT)
            tail.accept(pcm,time,rate,channels,AudioFormat.ENCODING_PCM_16BIT)
        }
        MixTrackAnalysis(head.finish() ?: return null,tail.finish() ?: return null)
    } catch(e:CancellationException){throw e}catch(_:Exception){null}
}

private suspend fun analyzeMixPlatform(context:Context,song:DeviceSong):MixTrackAnalysis? {
    val head=decodeMixSegment(context,song,0,minOf(MixAnalysisWindowMs,song.durationMs)) ?: return null
    val tailStart=maxOf(0,song.durationMs-MixAnalysisWindowMs)
    val tail=if(tailStart==0L) head else decodeMixSegment(context,song,tailStart,song.durationMs) ?: return null
    return MixTrackAnalysis(head,tail)
}

private suspend fun decodeMixSegment(context:Context,song:DeviceSong,start:Long,end:Long):MixSegment? {
    val extractor=MediaExtractor()
    var decoder:MediaCodec?=null
    try {
        val uri=ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,song.id)
        extractor.setDataSource(context,uri,null)
        val track=(0 until extractor.trackCount).firstOrNull{extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/")==true} ?: return null
        extractor.selectTrack(track)
        val format=extractor.getTrackFormat(track)
        val mime=format.getString(MediaFormat.KEY_MIME) ?: return null
        if(mime=="audio/alac") return null
        if(start>0) extractor.seekTo(start*1000,MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        val codec=MediaCodec.createDecoderByType(mime)
        decoder=codec
        codec.configure(format,null,null,0); codec.start()
        var rate=format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var channels=format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        var encoding=AudioFormat.ENCODING_PCM_16BIT
        val accumulator=MixAccumulator(start,end)
        val info=MediaCodec.BufferInfo()
        var inputEnded=false; var outputEnded=false; var iterations=0
        while(!outputEnded){
            coroutineContext.ensureActive()
            if(++iterations%32==0) delay(1)
            if(!inputEnded){
                val idx=codec.dequeueInputBuffer(0)
                if(idx>=0){
                    val dst=codec.getInputBuffer(idx) ?: return null
                    dst.clear()
                    val n=if(extractor.sampleTime>end*1000+100_000) -1 else extractor.readSampleData(dst,0)
                    if(n<0){codec.queueInputBuffer(idx,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM); inputEnded=true}
                    else{codec.queueInputBuffer(idx,0,n,extractor.sampleTime,0); extractor.advance()}
                }
            }
            when(val idx=codec.dequeueOutputBuffer(info,6000)){
                MediaCodec.INFO_OUTPUT_FORMAT_CHANGED->{
                    val f=codec.outputFormat
                    rate=f.getInteger(MediaFormat.KEY_SAMPLE_RATE);channels=f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    encoding=if(f.containsKey(MediaFormat.KEY_PCM_ENCODING)) f.getInteger(MediaFormat.KEY_PCM_ENCODING) else AudioFormat.ENCODING_PCM_16BIT
                }
                else->if(idx>=0){
                    val pcm=codec.getOutputBuffer(idx)?.order(ByteOrder.LITTLE_ENDIAN)
                    if(pcm!=null&&info.size>0&&info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG==0){
                        pcm.position(info.offset);pcm.limit(minOf(pcm.capacity(),info.offset+info.size))
                        accumulator.accept(pcm,info.presentationTimeUs,rate,channels,encoding)
                    }
                    outputEnded=info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    codec.releaseOutputBuffer(idx,false)
                }
            }
        }
        return accumulator.finish()
    }catch(e:CancellationException){throw e}catch(_:Exception){return null}
    finally{runCatching{decoder?.release()};runCatching{extractor.release()}}
}

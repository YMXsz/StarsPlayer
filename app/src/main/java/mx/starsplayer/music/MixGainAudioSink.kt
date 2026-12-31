package mx.starsplayer.music

import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** An immutable gain envelope expressed in each deck's original media timestamps. */
internal data class MixGainEnvelope(val startUs: Long, val endUs: Long, val incoming: Boolean,
    val reserveBeatHeadroom: Boolean = false, val technique: MixTechnique = MixTechnique.BeatBlend, val energyBalance:MixEnergyBalance=MixEnergyBalance(),val echoDelayMs:Long=380L) {
    fun progressAt(timeUs:Long):Float=((timeUs-startUs).toDouble()/(endUs-startUs).coerceAtLeast(1L)).toFloat().coerceIn(0f,1f)
    fun at(timeUs: Long): Float {
        val progress = ((timeUs-startUs).toDouble()/(endUs-startUs).coerceAtLeast(1L)).toFloat().coerceIn(0f,1f)
        val gains = styledMixGains(progress,technique,energyBalance,reserveBeatHeadroom)
        return if (incoming) gains.second else gains.first
    }
}

internal class MixPcmGain {
    @Volatile var envelope: MixGainEnvelope? = null
    @Volatile var pcmSupported = true
    @Volatile var format:MixPcmFormat?=null
    @Volatile var streamOffsetUs:Long=0L
    @Volatile var bridge:MixPcmBridge?=null
    val meter = PlaybackOutputMeter()
    val amlbgSpectrum = AmlbgPcmSpectrum()
}

/** Scale the decoded PCM itself. AudioTrack volume is not consistently represented
 * in Android playback capture and is not a dependable mixing implementation. */
@UnstableApi
internal class MixGainAudioSink(
    sink: AudioSink,
    private val control: MixPcmGain,
) : ForwardingAudioSink(sink) {
    private var format: Format? = null
    private var offsetUs = 0L
    private var configuredBufferSize=0
    private var configuredChannelMap:IntArray?=null
    private var nativeEntryProbe:MixPcmBridge?=null
    private var activeInput: ByteBuffer? = null
    private var activeOutput: ByteBuffer? = null
    private var inputStart = 0
    private var scratch: ByteBuffer? = null
    private var toneFilter:MixToneFilter?=null
    private var echo:MixEchoOut?=null
    private var lastEnvelope:MixGainEnvelope?=null
    private var peakProtection:MixPeakProtection?=null
    private var mixScratch=DoubleArray(0)

    override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {
        val bridge=control.bridge
        val old=format
        // The decoded raw sample contract, not song metadata/id, determines
        // the PCM processing pipeline. A proven native ALAC splice with identical
        // geometry, zero trimming and a new stream offset need not drain and
        // reconfigure the already playing AudioTrack. Forward every actual
        // format change and every non-bridge configure normally.
        val retainTrack=bridge?.nativeSpliceUs!=null && bridge.rendered &&
            bridge.renderedThrough>=bridge.frames-bridge.format.rate/20 &&
            offsetUs!=bridge.streamOffsetUs && old!=null &&
            sameBridgePcmContract(old,inputFormat,configuredBufferSize,specifiedBufferSize,
                configuredChannelMap,outputChannels)
        if(bridge!=null)Log.i("StarsAutoMix","Bridge sink configure previous="+control.format+
            " next="+inputFormat.sampleRate+"/"+inputFormat.channelCount+"/"+inputFormat.pcmEncoding+
            " oldTrim="+old?.encoderDelay+"/"+old?.encoderPadding+
            " newTrim="+inputFormat.encoderDelay+"/"+inputFormat.encoderPadding+
            " oldOffset="+bridge.streamOffsetUs+" newOffset="+offsetUs+
            " oldBuffer="+configuredBufferSize+" newBuffer="+specifiedBufferSize+" retainTrack="+retainTrack)
        format = inputFormat
        control.meter.reset(); control.amlbgSpectrum.reset()
        control.pcmSupported = inputFormat.sampleMimeType == MimeTypes.AUDIO_RAW &&
            pcmWidth(inputFormat.pcmEncoding) > 0 && inputFormat.sampleRate > 0 && inputFormat.channelCount > 0
        control.format=if(control.pcmSupported) MixPcmFormat(inputFormat.sampleRate,inputFormat.channelCount,inputFormat.pcmEncoding) else null
        toneFilter=null;lastEnvelope=null
        configuredBufferSize=specifiedBufferSize
        configuredChannelMap=outputChannels?.clone()
        if(!retainTrack)super.configure(inputFormat,specifiedBufferSize,outputChannels)
    }

    override fun setOutputStreamOffsetUs(outputStreamOffsetUs: Long) {
        offsetUs = if(outputStreamOffsetUs==C.TIME_UNSET) 0L else outputStreamOffsetUs
        control.bridge?.takeIf{it.nativeSpliceUs!=null && offsetUs!=it.streamOffsetUs}?.let{
            nativeEntryProbe=it
            Log.i("StarsAutoMix","Native bridge stream offset changed old="+it.streamOffsetUs+" next="+offsetUs)
        }
        control.streamOffsetUs=offsetUs
        super.setOutputStreamOffsetUs(outputStreamOffsetUs)
    }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        if(activeInput !== buffer) {
            activeInput = buffer
            inputStart = buffer.position()
            val f = format
            val env = control.envelope
            val bridge=control.bridge
            nativeEntryProbe?.let{probe->
                Log.i("StarsAutoMix","Native bridge first input mediaUs="+(presentationTimeUs-offsetUs)+
                    " expectedUs="+probe.nativeSpliceUs+" bytes="+buffer.remaining())
                nativeEntryProbe=null
            }
            var output = buffer
            if(f!=null && bridge!=null && control.format==bridge.format && offsetUs==bridge.streamOffsetUs && buffer.hasRemaining()) {
                val frames=buffer.remaining()/(mixPcmWidth(f.pcmEncoding)*f.channelCount)
                val start= presentationTimeUs-offsetUs
                if(start+frames*1_000_000L/f.sampleRate>=bridge.startMs*1000L) {
                    val size=buffer.remaining()
                    val copy=scratch?.takeIf{it.capacity()>=size} ?: ByteBuffer.allocateDirect(size).order(ByteOrder.LITTLE_ENDIAN).also{scratch=it}
                    copy.clear();copy.put(buffer.duplicate());copy.flip()
                    bridge.render(copy,start);output=copy
                }
            }
            if(output===buffer && f != null && env != null && control.pcmSupported && buffer.hasRemaining()) {
                val width = pcmWidth(f.pcmEncoding)
                val frames = buffer.remaining()/(width*f.channelCount)
                val start = presentationTimeUs-offsetUs
                val end = start+frames.coerceAtLeast(1)*1_000_000L/f.sampleRate
                val a = env.at(start)
                val b = env.at(end)
                if(a < .99999f || b < .99999f) {
                    val size = buffer.remaining()
                    val copy = scratch?.takeIf { it.capacity()>=size }
                        ?: ByteBuffer.allocateDirect(size).order(ByteOrder.LITTLE_ENDIAN).also { scratch=it }
                    copy.clear()
                    copy.put(buffer.duplicate())
                    copy.flip()
                    if(env.technique==MixTechnique.BassSwap || env.technique==MixTechnique.FilterSweep || env.technique==MixTechnique.VocalHandoff || env.technique==MixTechnique.EnergyBridge || env.technique==MixTechnique.EchoOut) {
                        if(lastEnvelope!==env){toneFilter=MixToneFilter(f.sampleRate,f.channelCount);echo=if(env.technique==MixTechnique.EchoOut && !env.incoming)MixEchoOut(f.sampleRate,f.channelCount,env.echoDelayMs)else null;peakProtection=MixPeakProtection(f.sampleRate,f.channelCount);lastEnvelope=env}
                        val filter=checkNotNull(toneFilter)
                        val data=copy.duplicate().order(ByteOrder.LITTLE_ENDIAN)
                        val ta=mixTone(env.technique,env.progressAt(start),env.incoming)
                        val tb=mixTone(env.technique,env.progressAt(end),env.incoming)
                        val fraction=env.echoDelayMs*1000f/(env.endUs-env.startUs).coerceAtLeast(1L)
                        val sa=echoSend(env.progressAt(start),fraction);val sb=echoSend(env.progressAt(end),fraction)
                        val wa=echoWet(env.progressAt(start));val wb=echoWet(env.progressAt(end))
                        val samples=frames*f.channelCount
                        if(mixScratch.size<samples)mixScratch=DoubleArray(samples)
                        for(frame in 0 until frames){
                            val t=frame.toFloat()/frames.coerceAtLeast(1)
                            val lo=ta.low+(tb.low-ta.low)*t;val mid=ta.mid+(tb.mid-ta.mid)*t;val hi=ta.high+(tb.high-ta.high)*t
                            val gain=a+(b-a)*frame/frames.coerceAtLeast(1)
                            for(ch in 0 until f.channelCount){
                                val p=frame*f.channelCount*width+ch*width
                                val original=readMixSample(data,p,f.pcmEncoding)
                                val reflected=echo?.sample(original,ch,sa+(sb-sa)*t) ?: 0.0
                                mixScratch[frame*f.channelCount+ch]=filter.process(original,ch,lo,mid,hi)*gain+reflected*(wa+(wb-wa)*t)
                            }
                            echo?.advance()
                        }
                        checkNotNull(peakProtection).apply(mixScratch,frames)
                        for(sample in 0 until samples)writeMixSample(data,sample*width,f.pcmEncoding,mixScratch[sample])
                    }else scaleMixPcm(copy,f.pcmEncoding,f.channelCount,a,b)
                    output=copy
                }
            }
            if (f != null && control.pcmSupported && output.hasRemaining()) {
                control.meter.accept(output, f.pcmEncoding, f.channelCount, f.sampleRate, presentationTimeUs - offsetUs)
                control.amlbgSpectrum.accept(output, f.pcmEncoding, f.channelCount, f.sampleRate, presentationTimeUs - offsetUs)
            }
            activeOutput=output
        }
        val output = checkNotNull(activeOutput)
        val consumed = super.handleBuffer(output,presentationTimeUs,encodedAccessUnitCount)
        if(output !== buffer) buffer.position((inputStart+output.position()).coerceAtMost(buffer.limit()))
        if(consumed) { activeInput=null; activeOutput=null }
        return consumed
    }

    override fun flush() { nativeEntryProbe=null; if(control.bridge!=null)Log.w("StarsAutoMix","Bridge sink flush offset="+offsetUs); activeInput=null; activeOutput=null; toneFilter=null;lastEnvelope=null; control.meter.reset(); control.amlbgSpectrum.reset(); super.flush() }
    override fun reset() { nativeEntryProbe=null; format=null; configuredChannelMap=null; configuredBufferSize=0; activeInput=null; activeOutput=null; toneFilter=null;lastEnvelope=null;control.format=null; scratch=null; mixScratch=DoubleArray(0); peakProtection=null; control.meter.reset(); control.amlbgSpectrum.reset(); super.reset() }
    override fun release() { nativeEntryProbe=null; format=null; configuredChannelMap=null; activeInput=null; activeOutput=null; scratch=null; mixScratch=DoubleArray(0); peakProtection=null; control.meter.reset(); control.amlbgSpectrum.reset(); super.release() }
}

/** Requirements for preserving a native bridge's existing float PCM output.
 * Raw audio metadata does not affect DefaultAudioSink's PCM geometry. Trimming
 * counts must be zero because a new nonzero value has per-stream semantics. */
@androidx.annotation.OptIn(UnstableApi::class)
internal fun sameBridgePcmContract(previous:Format,next:Format,previousBuffer:Int,nextBuffer:Int,
    previousMap:IntArray?,nextMap:IntArray?):Boolean =
    previous.sampleMimeType==MimeTypes.AUDIO_RAW && next.sampleMimeType==MimeTypes.AUDIO_RAW &&
    previous.pcmEncoding==C.ENCODING_PCM_FLOAT && next.pcmEncoding==previous.pcmEncoding &&
    previous.sampleRate==next.sampleRate && previous.channelCount==next.channelCount &&
    previous.encoderDelay==0 && next.encoderDelay==0 &&
    previous.encoderPadding==0 && next.encoderPadding==0 &&
    previous.bitrate==next.bitrate && previousBuffer==nextBuffer &&
    (if(previousMap==null)nextMap==null else nextMap!=null && previousMap.contentEquals(nextMap))

/** Stereo-linked peak protection over the available PCM buffer. Gain starts
 * smoothly before a predicted peak and recovers without clipping each channel
 * independently. No playback latency, no extra quantization. */
internal class MixPeakProtection(rate:Int,private val channels:Int){
    private var gains=DoubleArray(0)
    private var previousGain=1.0
    private val attackStep=1.0/(rate*.005).coerceAtLeast(1.0)
    private val releaseAlpha=1-exp(-1.0/(rate*.035).coerceAtLeast(1.0))
    fun apply(samples:DoubleArray,frames:Int){
        if(frames<=0)return
        if(gains.size<frames)gains=DoubleArray(frames)
        var ahead=1.0
        for(frame in frames-1 downTo 0){
            var peak=0.0
            val base=frame*channels
            for(c in 0 until channels){
                val v=samples[base+c]
                if(!v.isFinite())samples[base+c]=0.0
                else peak=maxOf(peak,abs(v))
            }
            val safe=if(peak>1.0) .999/peak else 1.0
            ahead=min(safe,min(1.0,ahead+attackStep))
            gains[frame]=ahead
        }
        for(frame in 0 until frames){
            previousGain=min(gains[frame],previousGain+(1-previousGain)*releaseAlpha)
            if(previousGain>0.999999)previousGain=1.0
            if(previousGain!=1.0){
                val base=frame*channels
                for(c in 0 until channels)samples[base+c]*=previousGain
            }
        }
    }
}

private fun pcmWidth(encoding: Int): Int = when(encoding) {
    C.ENCODING_PCM_16BIT -> 2
    C.ENCODING_PCM_24BIT -> 3
    C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 4
    else -> 0
}

/** Preserve the original sample format and buffer position; no resampling or extra
 * quantization outside a transition. Interpolate gain by frame, not by channel. */
internal fun scaleMixPcm(buffer: ByteBuffer, encoding: Int, channels: Int, from: Float, to: Float) {
    val width=pcmWidth(encoding)
    if(width==0 || channels<=0) return
    val frameBytes=width*channels
    val frames=buffer.remaining()/frameBytes
    val first=buffer.position()
    val data=buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
    val step=(to-from)/frames.coerceAtLeast(1)
    for(frame in 0 until frames){
        val requested=from+step*frame
        val gain=if(requested.isFinite()) requested.coerceIn(0f,1f) else 0f
        for(channel in 0 until channels){
            val p=first+frame*frameBytes+channel*width
            when(encoding){
                C.ENCODING_PCM_16BIT -> data.putShort(p,(data.getShort(p)*gain).roundToInt()
                    .coerceIn(Short.MIN_VALUE.toInt(),Short.MAX_VALUE.toInt()).toShort())
                C.ENCODING_PCM_FLOAT -> {
                    val sample=data.getFloat(p)
                    data.putFloat(p,if(sample.isFinite()) (sample*gain).coerceIn(-1f,1f) else 0f)
                }
                C.ENCODING_PCM_32BIT -> data.putInt(p,(data.getInt(p).toDouble()*gain).roundToLong()
                    .coerceIn(Int.MIN_VALUE.toLong(),Int.MAX_VALUE.toLong()).toInt())
                C.ENCODING_PCM_24BIT -> {
                    val sample=(data.get(p).toInt() and 255) or ((data.get(p+1).toInt() and 255) shl 8) or (data.get(p+2).toInt() shl 16)
                    val value=(sample*gain.toDouble()).roundToInt().coerceIn(-8_388_608,8_388_607)
                    data.put(p,value.toByte());data.put(p+1,(value shr 8).toByte());data.put(p+2,(value shr 16).toByte())
                }
            }
        }
    }
}
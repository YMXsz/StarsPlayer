
package mx.starsplayer.music

import android.content.ContentUris
import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.util.Log
import androidx.media3.common.C
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.decodeLocalMp4Pcm
import kotlinx.coroutines.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.BitSet
import kotlin.coroutines.coroutineContext
import kotlin.math.*

internal data class MixPcmFormat(val rate:Int,val channels:Int,val encoding:Int)
internal data class MixClipOffset(val milliseconds:Long)

/** Original decoded native-rate PCM is mixed at the outgoing AudioSink's
 * presentation clock. The prepared incoming segment is only audible here,
 * not in an independently clocked AudioTrack. */
internal class MixPcmBridge(
    val startMs:Long,
    val overlapMs:Long,
    val nextStartMs:Long,
    val format:MixPcmFormat,
    val streamOffsetUs:Long,
    val technique:MixTechnique,
    val incoming:FloatArray,
    val outgoing:FloatArray?=null,
    val mixDelayMs:Long=0L,
    val energyBalance:MixEnergyBalance=MixEnergyBalance(),
    val echoDelayMs:Long=380L,
    val incomingSourceStartMs:Long=0L,
    val incomingTiming:MixBridgeTiming?=null,
    val outgoingTiming:MixOutgoingTiming?=null,
    // Proven independently decodable packet boundary from the same MP4 extractor.
    // Only this special path can suppress the clipping period's initial reset.
    val nativeSpliceUs:Long?=null,
    // Preserve sample-accurate packet alignment even if the delay is not
    // representable as whole milliseconds.
    val exactDelayFrames:Int?=null,
) {
    val frames get() = incoming.size/format.channels
    @Volatile var rendered=false
    @Volatile var renderedThrough=0
        private set
    private val outFilter=MixToneFilter(format.rate,format.channels)
    private val inFilter=MixToneFilter(format.rate,format.channels)
    private val echo=if(technique==MixTechnique.EchoOut)MixEchoOut(format.rate,format.channels,echoDelayMs)else null
    private val peakProtection=MixPeakProtection(format.rate,format.channels)
    private var mixScratch=DoubleArray(0)
    private val automationStep=64
    private val delayFrames=exactDelayFrames ?: (mixDelayMs*format.rate/1000L).toInt()
    private val overlapFrames=minOf(overlapMs*format.rate/1000L,(frames-delayFrames).toLong()).coerceAtLeast(1L)

    // The audio thread performs no trigonometry, Pair or MixTone allocation per sample.
    private val automation=Array(frames/automationStep+2){block->
        val p=((block.toDouble()*automationStep-delayFrames)/overlapFrames).toFloat().coerceIn(0f,1f)
        val (a,b)=styledMixGains(p,technique,energyBalance,true)
        val x=mixTone(technique,p,false);val y=mixTone(technique,p,true)
        floatArrayOf(a,b,x.low,x.mid,x.high,y.low,y.mid,y.high,echoSend(p,echoDelayMs.toFloat()/overlapMs.coerceAtLeast(1)),echoWet(p))
    }
    // Change presentation where incoming gain overtakes outgoing gain.
    // The later Media3 item boundary can include several seconds of tail.
    val displayHandoffMs:Long = run {
        val block=automation.indices.firstOrNull{ i ->
            i*automationStep>=delayFrames && automation[i][1]>=automation[i][0]
        } ?: ((delayFrames+overlapFrames/2)/automationStep).toInt()
        startMs+(block.toLong()*automationStep*1000L/format.rate)
            .coerceIn(mixDelayMs,mixDelayMs+overlapMs)
    }
    fun incomingPositionAt(transportMs:Long):Long {
        val elapsed=(transportMs-startMs-delayFrames*1000.0/format.rate).coerceAtLeast(0.0)
        val timing=incomingTiming
        val consumed=if(timing!=null)
            (timing.inputPosition((elapsed*timing.rate/1000.0).roundToInt())*1000/timing.rate).roundToLong()
        else elapsed.roundToLong()
        return (incomingSourceStartMs+consumed).coerceIn(incomingSourceStartMs,nextStartMs.coerceAtLeast(incomingSourceStartMs))
    }
    fun outgoingPositionAt(transportMs:Long):Long {
        val timing=outgoingTiming ?: return transportMs
        if(transportMs<=startMs)return transportMs
        val frame=((transportMs-startMs)*timing.rate/1000.0).roundToInt()
        return startMs+(timing.inputPosition(frame)*1000/timing.rate).roundToLong()
    }
    fun render(buffer:ByteBuffer,mediaUs:Long) {
        val width=mixPcmWidth(format.encoding)
        if(width<=0)return
        val frameBytes=width*format.channels
        val count=buffer.remaining()/frameBytes
        val first=buffer.position()
        val data=buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        val startFrame=((mediaUs-startMs*1000L)*format.rate/1_000_000.0).roundToInt()
        val firstMixed=max(0,-startFrame)
        val lastMixed=min(count,frames-startFrame)
        if(lastMixed<=firstMixed)return
        val mixedCount=(lastMixed-firstMixed)*format.channels
        if(mixScratch.size<mixedCount)mixScratch=DoubleArray(mixedCount)
        for(i in firstMixed until lastMixed){
            val index=startFrame+i
            val block=index/automationStep
            val t=(index%automationStep).toFloat()/automationStep
            val x=automation[block];val y=automation[block+1]
            val a=x[0]+(y[0]-x[0])*t;val b=x[1]+(y[1]-x[1])*t
            val loA=x[2]+(y[2]-x[2])*t;val midA=x[3]+(y[3]-x[3])*t;val hiA=x[4]+(y[4]-x[4])*t
            val loB=x[5]+(y[5]-x[5])*t;val midB=x[6]+(y[6]-x[6])*t;val hiB=x[7]+(y[7]-x[7])*t
            val send=x[8]+(y[8]-x[8])*t
            val wet=x[9]+(y[9]-x[9])*t
            val warm=(index/(format.rate*.04)).coerceIn(0.0,1.0)
            val outSamples=outgoing
            for(ch in 0 until format.channels){
                val pos=first+i*frameBytes+ch*width
                val baseSample=readMixSample(data,pos,format.encoding)
                val sampleIndex=index*format.channels+ch
                val original=if(outSamples!=null && sampleIndex<outSamples.size)baseSample*(1-warm)+outSamples[sampleIndex]*warm else baseSample
                val incomingSample=incoming[index*format.channels+ch].toDouble()
                val wetSample=echo?.sample(original,ch,send) ?: 0.0
                val result=outFilter.process(original,ch,loA,midA,hiA)*a+inFilter.process(incomingSample,ch,loB,midB,hiB)*b+wetSample*wet
                mixScratch[(i-firstMixed)*format.channels+ch]=result
            }
            echo?.advance()
        }
        // Protect EQ transients and summed peaks before final quantization.
        peakProtection.apply(mixScratch,lastMixed-firstMixed)
        for(i in firstMixed until lastMixed)for(ch in 0 until format.channels){
            writeMixSample(data,first+i*frameBytes+ch*width,format.encoding,
                mixScratch[(i-firstMixed)*format.channels+ch])
        }
        val through=min(frames,startFrame+count)
        if(through>0){renderedThrough=max(renderedThrough,through);rendered=true}
    }
}

internal fun mixPcmWidth(encoding:Int):Int=when(encoding){
    C.ENCODING_PCM_16BIT->2
    C.ENCODING_PCM_24BIT->3
    C.ENCODING_PCM_FLOAT,C.ENCODING_PCM_32BIT->4
    else->0
}
internal fun readMixSample(data:ByteBuffer,pos:Int,encoding:Int):Double=when(encoding){
    C.ENCODING_PCM_FLOAT->data.getFloat(pos).toDouble().let{if(it.isFinite())it.coerceIn(-1.0,1.0) else 0.0}
    C.ENCODING_PCM_16BIT->data.getShort(pos)/32768.0
    C.ENCODING_PCM_24BIT->((data.get(pos).toInt() and 255) or ((data.get(pos+1).toInt() and 255) shl 8) or (data.get(pos+2).toInt() shl 16))/8388608.0
    C.ENCODING_PCM_32BIT->data.getInt(pos)/2147483648.0
    else->0.0
}
internal fun writeMixSample(data:ByteBuffer,pos:Int,encoding:Int,sample:Double){
    val v=if(sample.isFinite())sample.coerceIn(-1.0,1.0) else 0.0
    when(encoding){
        C.ENCODING_PCM_FLOAT->data.putFloat(pos,v.toFloat())
        C.ENCODING_PCM_16BIT->data.putShort(pos,(v*32768).roundToInt().coerceIn(-32768,32767).toShort())
        C.ENCODING_PCM_24BIT->{val n=(v*8388608).roundToInt().coerceIn(-8388608,8388607)
            data.put(pos,n.toByte());data.put(pos+1,(n shr 8).toByte());data.put(pos+2,(n shr 16).toByte())}
        C.ENCODING_PCM_32BIT->data.putInt(pos,(v*2147483648).roundToLong().coerceIn(Int.MIN_VALUE.toLong(),Int.MAX_VALUE.toLong()).toInt())
    }
}

/** A variable-rate position map which returns to unity before the splice.
 * Beat matching uses the outgoing recording as the reference clock, recovery
 * gradually returns the incoming deck to its natural tempo. No Sonic flush. */
internal interface MixStretchTiming{
    val frames:Int
    val rate:Int
    val identity:Boolean
    fun inputPosition(frame:Int):Double
    val sourceEndFrame:Int
}
internal data class MixBridgeTiming(override val frames:Int,override val rate:Int,val ratio:Double,val recoveryStart:Int,val recoveryEnd:Int,
    val alignedEndFrame:Int?=null):MixStretchTiming{
    private fun basePosition(frame:Int):Double{
        val f=frame.coerceIn(0,frames)
        val ramp=(recoveryEnd-recoveryStart).coerceAtLeast(1)
        if(f<=recoveryStart)return f*ratio
        val start=recoveryStart*ratio
        if(f<=recoveryEnd){
            val x=(f-recoveryStart).toDouble()/ramp
            // integral of smoothstep speed ramp
            return start+ramp*(ratio*x+(1-ratio)*(x*x*x-.5*x*x*x*x))
        }
        return start+ramp*(ratio+1)*.5+(f-recoveryEnd)
    }
    private val correction get()=(alignedEndFrame?.toDouble() ?: basePosition(frames))-basePosition(frames)
    override val identity get()=abs(ratio-1.0)<.0001 && abs(correction)<.001
    override fun inputPosition(frame:Int):Double{
        val f=frame.coerceIn(0,frames)
        // Gently move toward the exact sync-packet splice; speed is unity
        // at the end. No abrupt seek, inserted silence or pitch shift.
        val span=minOf(frames,(rate*1.8).roundToInt()).coerceAtLeast(1)
        val x=((f-(frames-span)).toDouble()/span).coerceIn(0.0,1.0)
        return basePosition(f)+correction*(x*x*(3-2*x))
    }
    val consumedMs get()=(inputPosition(frames)*1000/rate).roundToLong()
    override val sourceEndFrame get()=alignedEndFrame ?: (consumedMs*rate/1000.0).roundToInt()
}

/** A packet time is from the same Mp4Extractor that playback uses. ALAC frames
 * are independent. Never suppress a renderer discontinuity for arbitrary
 * compressed samples or an unverified timestamp. */
internal data class MixNativeSplice(val positionUs:Long,val relativeFrame:Int)
internal fun chooseAlacSplice(startMs:Long,timing:MixBridgeTiming,packetTimes:List<Long>):MixNativeSplice?{
    val desired=startMs*1000L+(timing.inputPosition(timing.frames)*1_000_000/timing.rate).roundToLong()
    val boundary=packetTimes.asSequence().filter{it>startMs*1000L && abs(it-desired)<=100_000L}
        .minByOrNull{abs(it-desired)} ?: return null
    val frame=((boundary-startMs*1000L)*timing.rate/1_000_000.0).roundToInt()
    if(frame<=0)return null
    return MixNativeSplice(boundary,frame)
}

/** A non-beat transition at 1x does not need any time stretching. Choose the
 * previous independently decodable packet within one normal ALAC packet and
 * delay the incoming entry by exactly the missing PCM frames. This preserves
 * every original incoming sample and the outgoing transport clock. */
internal fun chooseUnityAlacSplice(startMs:Long,frames:Int,rate:Int,packetTimes:List<Long>):MixNativeSplice?{
    return packetTimes.asSequence()
        .map{time->MixNativeSplice(time,((time-startMs*1000L)*rate/1_000_000.0).roundToInt())}
        .filter{it.positionUs>startMs*1000L && it.relativeFrame in 1..frames &&
            frames-it.relativeFrame<=rate/10}
        .maxByOrNull{it.positionUs}
}

/** WSOLA-style overlap/add: normalized waveform matching around the expected
 * source position, independent of channels, preserving the native pitch.
 * The last window returns to the exact direct PCM splice, avoiding a jump when
 * Media3 continues from nextStartMs. All expensive work happens off-thread. */
internal fun renderMixIncoming(input:FloatArray,channels:Int,timing:MixStretchTiming,spliceToDirect:Boolean=true,checkActive:()->Unit={}):FloatArray {
    val frames=timing.frames
    val sourceFrames=input.size/channels
    require(channels in 1..2 && frames>0 && sourceFrames>=timing.sourceEndFrame)
    if(timing.identity) return input.copyOf(frames*channels)
    val hop=(timing.rate*.020).roundToInt().coerceAtLeast(32)
    val search=(timing.rate*.010).roundToInt()
    val window=hop*2
    val stride=(timing.rate/8000).coerceAtLeast(1)
    val result=FloatArray(frames*channels)
    var at=0
    var previous=0
    while(at<frames){
        checkActive()
        val predicted=timing.inputPosition(at).roundToInt().coerceIn(0,(sourceFrames-window).coerceAtLeast(0))
        var best=predicted
        if(at>0){
            val continuation=previous+hop
            // A packet adjustment affects only the final timing ramp. Preserve
            // exact-rate portions instead of repeatedly blending shifted samples.
            val nextFrame=minOf(frames,at+window)
            val directRun=predicted==continuation &&
                abs(timing.inputPosition(at)-predicted)<.000001 &&
                abs(timing.inputPosition(nextFrame)-timing.inputPosition(at)-(nextFrame-at))<.000001
            if(!directRun){
                var score=Double.NEGATIVE_INFINITY
                val lower=(predicted-search).coerceAtLeast(0)
                val upper=(predicted+search).coerceAtMost((sourceFrames-window).coerceAtLeast(0))
                fun consider(candidate:Int){
                    if(candidate !in lower..upper)return
                    var dot=0.0;var aa=0.0;var bb=0.0
                    for(j in 0 until hop step stride){
                        val old=previous+hop+j
                        if(old>=sourceFrames || candidate+j>=sourceFrames)break
                        // A single stereo-coherent alignment, including right-only
                        // passages, rather than matching only the left channel.
                        for(c in 0 until channels){
                            val a=input[old*channels+c].toDouble()
                            val b=input[(candidate+j)*channels+c].toDouble()
                            dot+=a*b;aa+=a*a;bb+=b*b
                        }
                    }
                    val sim=if(aa*bb>1e-12)dot/sqrt(aa*bb) else 0.0
                    val rank=sim-.04*abs(candidate-predicted)/search.coerceAtLeast(1)
                    if(rank>score){score=rank;best=candidate}
                }
                // 44.1 kHz coarse grids can miss the exact predicted/continuing
                // sample. Always offer them and refine at native precision.
                consider(predicted)
                consider(continuation)
                for(candidate in lower..upper step (stride*2))consider(candidate)
                val coarse=best
                for(candidate in max(lower,coarse-stride*2)..min(upper,coarse+stride*2))consider(candidate)
            }
        }
        for(j in 0 until minOf(window,frames-at,sourceFrames-best)){
            // First block has no old overlap. The next window blends its
            // first half with the already written second half of this block.
            val blend=if(at==0 || j>=hop)1.0 else .5-.5*cos(PI*j/hop)
            for(c in 0 until channels){
                val p=(at+j)*channels+c
                val v=input[(best+j)*channels+c]
                result[p]=if(at==0 || j>=hop || best==previous+hop) v
                    else (result[p]*(1-blend)+v*blend).toFloat()
            }
        }
        previous=best;at+=hop
    }
    val spliceFrames=if(spliceToDirect)(timing.rate*.06).roundToInt().coerceAtMost(frames) else 0
    for(i in frames-spliceFrames until frames){
        val source=timing.sourceEndFrame-(frames-i)
        if(source !in 0 until sourceFrames)continue
        val t=(i-(frames-spliceFrames)).toDouble()/(spliceFrames-1).coerceAtLeast(1)
        val w=.5-.5*cos(PI*t)
        for(c in 0 until channels)result[i*channels+c]=(result[i*channels+c]*(1-w)+input[source*channels+c]*w).toFloat()
    }
    return result
}

/** Outgoing ramp from 1x to the common beat tempo, then steady during
 * the overlap. Its original tail is already fully faded before recovery. */
internal data class MixOutgoingTiming(override val frames:Int,override val rate:Int,
    val ratio:Double,val rampFrames:Int):MixStretchTiming{
    override val identity get()=abs(ratio-1.0)<.0001
    override fun inputPosition(frame:Int):Double{
        val f=frame.coerceIn(0,frames)
        val ramp=rampFrames.coerceAtLeast(1)
        if(f<=ramp){
            val x=f.toDouble()/ramp
            return ramp*(x+(ratio-1)*(x*x*x-.5*x*x*x*x))
        }
        return ramp*(1+ratio)*.5+(f-ramp)*ratio
    }
    override val sourceEndFrame get()=inputPosition(frames).roundToInt()
}

/** Windowed-sinc rate conversion is restricted to the temporary bridge.
 * The next recording resumes from its original rate and bit depth. */
internal fun resampleBridge(input:FloatArray,from:Int,to:Int,channels:Int,checkActive:()->Unit={}):FloatArray{
    if(from==to)return input
    val sourceFrames=input.size/channels
    val count=(sourceFrames.toDouble()*to/from).toInt()
    val result=FloatArray(count*channels)
    val cutoff=min(1.0,to.toDouble()/from)*.94
    val radius=16
    for(i in 0 until count){
        if(i%4096==0)checkActive()
        val pos=i.toDouble()*from/to
        val center=pos.toInt()
        var norm=0.0;var left=0.0;var right=0.0
        for(j in center-radius+1..center+radius){
            if(j !in 0 until sourceFrames)continue
            val x=pos-j
            val kernel=if(abs(x)<1e-9)cutoff else sin(PI*x*cutoff)/(PI*x)
            val win=.5+.5*cos(PI*x/radius)
            val w=kernel*win
            norm+=w;left+=input[j*channels]*w
            if(channels==2)right+=input[j*channels+1]*w
        }
        if(abs(norm)>1e-9){
            result[i*channels]=(left/norm).toFloat()
            if(channels==2)result[i*channels+1]=(right/norm).toFloat()
        }
    }
    return result
}

private data class BridgeDecodeKey(val id:Long,val start:Long,val length:Long,val format:MixPcmFormat)
private val bridgeWorker=BoundedMixAnalysisWorker<BridgeDecodeKey,MixPcmBridge>(timeoutMs=15_000L)

/** Only use the new path on native-format stereo PCM with verified source
 * coverage; incompatible sample rates/decoders retain the prior safe path. */
internal suspend fun prepareMixPcmBridge(context:Context,outgoing:DeviceSong,incoming:DeviceSong,plan:SmartTransitionPlan,
    actualEndMs:Long,format:MixPcmFormat,streamOffsetUs:Long):MixPcmBridge? {
    if(!plan.intelligent || format.channels!=2 || format.rate !in 32_000..192_000 ||
        mixPcmWidth(format.encoding)==0)return null
    if(actualEndMs-plan.endMs !in -50L..(if(plan.kind==SmartTransitionKind.AdaptiveMix)10000L else 5100L))return null
    // Prefer the common tempo for BOTH recordings. The original media stream
    // carries the bridge for its remaining wall duration, including a quiet
    // tail. If that duration cannot fit the mutual ramp, use an incoming-only
    // match with a small tempo change or reject rather than cutting material.
    val rampWall=((plan.startMs-plan.tempoRampStartMs)*2.0/(1+plan.outgoingSpeed)).roundToLong()
    val overlapWall=(plan.durationMs/plan.outgoingSpeed).roundToLong()
    val dualLength=actualEndMs-plan.tempoRampStartMs
    val dual=abs(plan.outgoingSpeed-1f)>.002f && dualLength in 2600L..24_000L &&
        rampWall+overlapWall<=dualLength-150L
    val start=if(dual)plan.tempoRampStartMs else plan.startMs
    val delayMs=if(dual)rampWall else 0L
    val wallOverlap=if(dual)overlapWall else plan.durationMs
    val length=actualEndMs-start
    val ratio=if(dual)plan.incomingSpeed.toDouble() else plan.incomingSpeed.toDouble()/plan.outgoingSpeed
    if(length !in 2600L..24_000L || ratio !in .879..1.121)return null
    val total=(length*format.rate/1000L).toInt()
    val delayFrames=(delayMs*format.rate/1000L).toInt()
    val frames=total-delayFrames
    val overlapFrames=(wallOverlap*format.rate/1000L).toInt()
    val recoveryEnd=frames-(format.rate*.10).toInt()
    val recoveryStart=minOf(overlapFrames,(recoveryEnd-format.rate*1.8).toInt()).coerceAtLeast((overlapFrames*.60).toInt()).coerceAtMost(recoveryEnd-1)
    val timing=MixBridgeTiming(frames,format.rate,ratio,recoveryStart,recoveryEnd)
    val next=plan.incomingMs+timing.consumedMs
    if(next>=incoming.durationMs-1500)return null
    val decodeMs=timing.consumedMs+150
    val key=BridgeDecodeKey(incoming.id,plan.incomingMs,decodeMs,format)
    return bridgeWorker.run(key) bridge@{
        val active=coroutineContext
        val source=bridgeSourceFormat(context,incoming)
        val sourceRate=source?.sampleRate ?: format.rate
        if(sourceRate !in 32_000..192_000)return@bridge null
        val inputFormat=format.copy(rate=sourceRate)
        val packetTimes=mutableListOf<Long>()
        val packetCollector:((Long)->Unit)?=if(source?.codec==PlaybackCodec.Alac &&
            sourceRate==format.rate && format.encoding==C.ENCODING_PCM_FLOAT) { time->packetTimes+=time } else null
        Log.i("StarsAutoMix","Preparing PCM bridge: incoming id="+incoming.id+" duration="+decodeMs+" rate="+sourceRate+" dual="+dual)
        val native=decodeBridgeInput(context,incoming,plan.incomingMs,decodeMs,inputFormat,packetCollector) ?: run{Log.w("StarsAutoMix","Incoming PCM region unavailable");return@bridge null}
        val samples=withContext(Dispatchers.Default){resampleBridge(native,sourceRate,format.rate,format.channels){active.ensureActive()}}
        val unityAdaptive=plan.kind==SmartTransitionKind.AdaptiveMix && !dual && ratio==1.0
        val splice=(if(packetCollector!=null){
            if(unityAdaptive)chooseUnityAlacSplice(plan.incomingMs,frames,format.rate,packetTimes)
            else chooseAlacSplice(plan.incomingMs,timing,packetTimes)
        } else null)?.takeIf{it.relativeFrame+format.rate/25<samples.size/format.channels}
        val directUnity=unityAdaptive && splice!=null
        val finalTiming=when {
            directUnity->timing.copy(frames=checkNotNull(splice).relativeFrame,alignedEndFrame=splice.relativeFrame)
            splice!=null->timing.copy(alignedEndFrame=splice.relativeFrame)
            else->timing
        }
        val finalDelayFrames=if(directUnity)total-finalTiming.frames else delayFrames
        val finalDelayMs=(finalDelayFrames*1000.0/format.rate).roundToLong()
        val finalNext=splice?.positionUs?.let{(it/1000.0).roundToLong()} ?: next
        if(splice!=null)Log.i("StarsAutoMix","Verified ALAC packet splice us="+splice.positionUs+
            " correctionMs="+(finalNext-next)+" unityDirect="+directUnity+" exactEntryDelayFrames="+finalDelayFrames)
        val rendered=withContext(Dispatchers.Default){renderMixIncoming(samples,format.channels,finalTiming){active.ensureActive()}}
        val padded=if(finalDelayFrames>0)FloatArray(total*format.channels).also{rendered.copyInto(it,finalDelayFrames*format.channels)} else rendered
        val outTiming=if(dual)MixOutgoingTiming(minOf(total,delayFrames+overlapFrames),
            format.rate,plan.outgoingSpeed.toDouble(),delayFrames) else null
        val renderedOut=if(outTiming!=null){
            val outMs=(outTiming.sourceEndFrame*1000.0/format.rate).roundToLong()+150L
            Log.i("StarsAutoMix","Preparing outgoing PCM region id="+outgoing.id+" start="+start+" duration="+outMs)
            val pcm=decodeBridgeInput(context,outgoing,start,outMs,format)?:run{Log.w("StarsAutoMix","Outgoing PCM region unavailable");return@bridge null}
            withContext(Dispatchers.Default){renderMixIncoming(pcm,format.channels,outTiming,spliceToDirect=false){active.ensureActive()}}
        }else null
        Log.i("StarsAutoMix","PCM bridge render completed outputFrames="+total+" nativeRate="+format.rate+" overlapMs="+wallOverlap)
        MixPcmBridge(start,wallOverlap,finalNext,format,streamOffsetUs,plan.technique,padded,renderedOut,finalDelayMs,plan.energyBalance,plan.echoDelayMs,plan.incomingMs,finalTiming,outTiming,splice?.positionUs,finalDelayFrames)
    }.value
}

private fun bridgeSourceFormat(context:Context,song:DeviceSong):SourceAudioFormat?=runCatching{
    val uri=ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,song.id)
    context.contentResolver.openFileDescriptor(uri,"r")?.let{
        ParcelFileDescriptor.AutoCloseInputStream(it).use{stream->readSourceAudioFormat(stream.channel)}
    }
}.getOrNull()

private suspend fun decodeBridgeInput(context:Context,song:DeviceSong,start:Long,duration:Long,format:MixPcmFormat,onAlacPacket:((Long)->Unit)?=null):FloatArray? {
    val uri=ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,song.id)
    val source=runCatching{context.contentResolver.openFileDescriptor(uri,"r")?.let{
        ParcelFileDescriptor.AutoCloseInputStream(it).use{stream->readSourceAudioFormat(stream.channel)}
    }}.getOrNull()
    val minBits=source?.bits?:16
    if(source!=null && (source.sampleRate!=format.rate || source.bits>24 ||
        source.bits>16 && format.encoding==C.ENCODING_PCM_16BIT))return null
    val count=(duration*format.rate/1000L).toInt()
    val result=FloatArray(count*format.channels)
    val coverage=BitSet(count)
    fun accept(pcm:ByteBuffer,time:Long,rate:Int,channels:Int,encoding:Int):Boolean{
        val width=mixPcmWidth(encoding)
        if(rate!=format.rate || channels!=format.channels || width==0 ||
            (minBits>16 && encoding==C.ENCODING_PCM_16BIT))return false
        val data=pcm.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        val frameBytes=width*channels
        val n=data.remaining()/frameBytes
        val base=((time-start*1000L)*rate/1_000_000.0).roundToInt()
        for(i in max(0,-base) until minOf(n,count-base)){
            val f=base+i
            for(c in 0 until channels)result[f*channels+c]=readMixSample(data,data.position()+i*frameBytes+c*width,encoding).toFloat()
            coverage.set(f)
        }
        return true
    }
    if(source?.codec==PlaybackCodec.Alac){
        val active=coroutineContext
        var valid=true
        return try {
            decodeLocalMp4Pcm(context,uri,{active.ensureActive()},outputFloat=true,stopAfterUs=(start+duration+150)*1000){pcm,time,rate,channels->
                onAlacPacket?.invoke(time)
                if(valid && coverage.nextClearBit(0)<count)valid=accept(pcm,time,rate,channels,C.ENCODING_PCM_FLOAT)
            }
            if(valid)repairBridgeCoverage(result,coverage,count,format.channels) else null
        }catch(e:CancellationException){throw e}catch(e:Exception){Log.w("StarsAutoMix","ALAC PCM bridge decode unavailable",e);null}
    }
    val extractor=MediaExtractor()
    var decoder:MediaCodec?=null
    val active=coroutineContext
    try {
        extractor.setDataSource(context,uri,null)
        val track=(0 until extractor.trackCount).firstOrNull{extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/")==true}?:return null
        extractor.selectTrack(track)
        val cfg=extractor.getTrackFormat(track)
        val mime=cfg.getString(MediaFormat.KEY_MIME)?:return null
        if(mime=="audio/alac"){
            var valid=true
            decodeLocalMp4Pcm(context,uri,{active.ensureActive()},outputFloat=true,stopAfterUs=(start+duration+150)*1000){pcm,time,rate,channels->
                onAlacPacket?.invoke(time)
                if(valid && coverage.nextClearBit(0)<count)valid=accept(pcm,time,rate,channels,C.ENCODING_PCM_FLOAT)
            }
            if(!valid)return null
            return repairBridgeCoverage(result,coverage,count,format.channels)
        }
        if(start>0) extractor.seekTo(start*1000,MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        if(minBits>16)cfg.setInteger(MediaFormat.KEY_PCM_ENCODING,AudioFormat.ENCODING_PCM_FLOAT)
        val codec=MediaCodec.createDecoderByType(mime);decoder=codec
        codec.configure(cfg,null,null,0);codec.start()
        var rate=cfg.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var channels=cfg.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        var encoding=C.ENCODING_PCM_16BIT
        val info=MediaCodec.BufferInfo()
        var inputEnded=false;var outputEnded=false
        while(!outputEnded && coverage.nextClearBit(0)<count-2){
            active.ensureActive()
            if(!inputEnded){
                val idx=codec.dequeueInputBuffer(0)
                if(idx>=0){
                    val dst=codec.getInputBuffer(idx)?:return null
                    dst.clear()
                    val n=if(extractor.sampleTime>(start+duration)*1000+100_000)-1 else extractor.readSampleData(dst,0)
                    if(n<0){codec.queueInputBuffer(idx,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM);inputEnded=true}
                    else{codec.queueInputBuffer(idx,0,n,extractor.sampleTime,0);extractor.advance()}
                }
            }
            when(val idx=codec.dequeueOutputBuffer(info,6000)){
                MediaCodec.INFO_OUTPUT_FORMAT_CHANGED->{
                    val f=codec.outputFormat
                    rate=f.getInteger(MediaFormat.KEY_SAMPLE_RATE);channels=f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    encoding=if(f.containsKey(MediaFormat.KEY_PCM_ENCODING))f.getInteger(MediaFormat.KEY_PCM_ENCODING) else C.ENCODING_PCM_16BIT
                }
                else->if(idx>=0){
                    val pcm=codec.getOutputBuffer(idx)?.order(ByteOrder.LITTLE_ENDIAN)
                    if(pcm!=null && info.size>0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG==0){
                        pcm.position(info.offset);pcm.limit(minOf(pcm.capacity(),info.offset+info.size))
                        if(!accept(pcm,info.presentationTimeUs,rate,channels,encoding))return null
                    }
                    outputEnded=info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM!=0
                    codec.releaseOutputBuffer(idx,false)
                }
            }
        }
        return repairBridgeCoverage(result,coverage,count,format.channels)
    }catch(e:CancellationException){throw e}catch(e:Exception){Log.w("StarsAutoMix","PCM bridge decode unavailable",e);return null}
    finally{runCatching{decoder?.release()};runCatching{extractor.release()}}
}

private fun repairBridgeCoverage(result:FloatArray,coverage:BitSet,count:Int,channels:Int):FloatArray?{
    // Only repair isolated timestamp rounding holes; reject missing audio.
    var i=coverage.nextClearBit(0)
    while(i<count){
        if(i==0 || i>=count-1 || !coverage[i-1] || !coverage[i+1])return null
        for(c in 0 until channels)result[i*channels+c]=(result[(i-1)*channels+c]+result[(i+1)*channels+c])*.5f
        coverage.set(i);i=coverage.nextClearBit(i+1)
    }
    return result
}
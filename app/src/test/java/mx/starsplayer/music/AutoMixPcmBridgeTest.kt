
package mx.starsplayer.music

import androidx.media3.common.C
import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

class AutoMixPcmBridgeTest {
    @Test fun nativeSpliceUsesAnExactAlacPacketAndReturnsToUnitySpeed(){
        val rate=48_000
        val t=MixBridgeTiming(529_440,rate,1.0,rate*6,rate*10)
        val splice=checkNotNull(chooseAlacSplice(970L,t,listOf(11_946_667L,12_032_000L,12_117_333L)))
        assertEquals(12_032_000L,splice.positionUs)
        assertEquals(530_976,splice.relativeFrame)
        val adjusted=t.copy(alignedEndFrame=splice.relativeFrame)
        assertFalse(adjusted.identity)
        assertEquals(splice.relativeFrame.toDouble(),adjusted.inputPosition(adjusted.frames),.00001)
        assertEquals(splice.relativeFrame,adjusted.sourceEndFrame)
        assertEquals(1.0,adjusted.inputPosition(adjusted.frames)-adjusted.inputPosition(adjusted.frames-1),.0001)
        assertEquals(t.inputPosition(rate*3),adjusted.inputPosition(rate*3),.00001)
        assertNull(chooseAlacSplice(970L,t,listOf(11_500_000L,12_300_000L)))
    }

    @Test fun unityAlacSpliceUsesOriginalContinuousSamplesWithOnlyEntryDelay(){
        val rate=48000
        val frames=518880
        val startMs=1000L
        val splice=checkNotNull(chooseUnityAlacSplice(startMs,frames,rate,
            listOf(11_690_667L,11_776_000L,11_861_333L)))
        assertEquals(11_776_000L,splice.positionUs)
        assertEquals(517248,splice.relativeFrame)
        val delay=frames-splice.relativeFrame
        assertEquals(1632,delay)
        val timing=MixBridgeTiming(splice.relativeFrame,rate,1.0,rate*6,rate*10,splice.relativeFrame)
        val pcm=FloatArray((splice.relativeFrame+2048)*2){i->(sin(i*.013)*.4).toFloat()}
        val rendered=renderMixIncoming(pcm,2,timing)
        assertTrue(timing.identity)
        assertArrayEquals(pcm.copyOf(splice.relativeFrame*2),rendered,0f)
        val bridge=MixPcmBridge(245190L,6000L,11776L,MixPcmFormat(rate,2,C.ENCODING_PCM_FLOAT),
            0,MixTechnique.FilterSweep,FloatArray(frames*2).also{rendered.copyInto(it,delay*2)},
            mixDelayMs=34L,incomingSourceStartMs=startMs,incomingTiming=timing,nativeSpliceUs=splice.positionUs,
            exactDelayFrames=delay)
        assertEquals(1000L,bridge.incomingPositionAt(245224L))
        assertEquals(11776L,bridge.incomingPositionAt(256000L))
        assertNull(chooseUnityAlacSplice(startMs,frames,rate,listOf(11_861_333L)))
    }

    @Test fun timingReturnsToOriginalRateAndMapsExactSplice() {
        val t=MixBridgeTiming(480_000,48_000,1.10,330_000,450_000)
        assertEquals(1.10*1000,t.inputPosition(1000),.00001)
        assertEquals(1000.0,t.inputPosition(470_000)-t.inputPosition(469_000),.00001)
        assertTrue(t.consumedMs>10_000)
        assertTrue(abs(t.inputPosition(t.frames)-t.sourceEndFrame)<25)
    }

    @Test fun stretchKeepsPitchAndSplicesToOriginalSamples() {
        val rate=8000;val frames=rate*5
        val t=MixBridgeTiming(frames,rate,1.10,rate*3,rate*4)
        val input=FloatArray((t.sourceEndFrame+rate)*2){i->
            (.45*sin(2*PI*440*(i/2)/rate)).toFloat()
        }
        val output=renderMixIncoming(input,2,t)
        assertEquals(frames*2,output.size)
        var crossings=0
        for(i in 1 until rate*2){
            if(output[(i-1)*2]<=0f && output[i*2]>0f)crossings++
        }
        // Frequency, not BPM, remains unchanged under time stretching.
        assertTrue("Pitch="+crossings/2.0,abs(crossings/2.0-440)<12)
        assertEquals(input[(t.sourceEndFrame-1)*2],output[output.size-2],.0001f)
        assertTrue(output.all{it.isFinite() && abs(it)<=.46f})
    }

    @Test fun packetCorrectionKeepsUnwarpedStereoIntroSampleIdentical(){
        val rate=44100
        val frames=rate*4
        val timing=MixBridgeTiming(frames,rate,1.0,rate,rate*3,frames+1100)
        val input=FloatArray((timing.sourceEndFrame+rate/5)*2){i->
            if(i%2==0)0f else (.5*sin(2*PI*650*(i/2)/rate)).toFloat()
        }
        val output=renderMixIncoming(input,2,timing)
        // The packet correction is in the last 1.8s, not in the preceding 2s.
        for(i in 0 until rate*2*2)assertEquals(input[i],output[i],0f)
        assertEquals(input[(timing.sourceEndFrame-1)*2+1],output.last(),.000001f)
    }

    @Test fun stereoStretchMatchesTheRightChannelWhenLeftIsSilent(){
        val rate=8000
        val timing=MixBridgeTiming(rate*5,rate,1.1,rate*3,rate*4)
        val input=FloatArray((timing.sourceEndFrame+rate)*2){i->
            if(i%2==0)0f else (.45*sin(2*PI*440*(i/2)/rate)).toFloat()
        }
        val output=renderMixIncoming(input,2,timing)
        var crossings=0
        var power=0.0
        for(i in 1 until rate*2){
            val x=output[i*2+1]
            if(output[(i-1)*2+1]<=0f && x>0f)crossings++
            power+=x*x
            assertEquals(0f,output[i*2],0f)
        }
        assertTrue(abs(crossings/2.0-440)<12)
        assertTrue(sqrt(power/(rate*2-1))>.29)
    }

    @Test fun stablyInRangePcmPassesPeakProtectionWithoutModification(){
        val protection=MixPeakProtection(48000,2)
        val pcm=DoubleArray(480*2){i->sin(i*.19)}
        val original=pcm.clone()
        protection.apply(pcm,480)
        assertArrayEquals(original,pcm,0.0)
    }

    @Test fun transientPeakProtectionAvoidsFlatteningAndKeepsStereoRatio(){
        val rate=8000
        val protection=MixPeakProtection(rate,2)
        val pcm=DoubleArray(800*2){i->
            val frame=i/2
            val sample=if(frame in 200..202)1.3 else .5
            if(i%2==0)sample else -sample*.5
        }
        protection.apply(pcm,800)
        for(i in 0 until 800){
            assertTrue(abs(pcm[i*2])<1.0)
            assertEquals(-pcm[i*2]*.5,pcm[i*2+1],.0000001)
        }
        assertEquals(.5,pcm[0],0.0)
        assertTrue(pcm[198*2]<.5)
        assertTrue(pcm[200*2]>.95)
        assertTrue(pcm[203*2]<.5)
        assertTrue(pcm.last() < pcm[203*2+1])
    }

    @Test fun singleClockMixUsesOriginalAndIncomingAtExactEndpoints(){
        val rate=8000
        val bridge=MixPcmBridge(2000,1000,1800,MixPcmFormat(rate,2,C.ENCODING_PCM_FLOAT),
            0,MixTechnique.BassSwap,FloatArray(rate*2*2){.3f})
        val pcm=ByteBuffer.allocate(rate*2*2*4).order(ByteOrder.LITTLE_ENDIAN)
        repeat(rate*2*2){pcm.putFloat(.2f)}
        pcm.flip()
        bridge.render(pcm,2_000_000)
        assertEquals(.2f,pcm.getFloat(0),.000001f)
        assertEquals(.3f,pcm.getFloat(pcm.limit()-4),.000001f)
        assertTrue(bridge.rendered)
        assertEquals(bridge.frames,bridge.renderedThrough)
        assertEquals(0,pcm.position())
        for(i in 0 until pcm.limit() step 4)assertTrue(abs(pcm.getFloat(i))<=1f)
    }

    @Test fun displayChangesAtGainCrossoverAndMapsIncomingTimeBeforePhysicalSplice(){
        val rate=8_000
        val timing=MixBridgeTiming(rate*10,rate,.9,rate*6,rate*9)
        val begin=970L
        val bridge=MixPcmBridge(100_000,6000,begin+timing.consumedMs,
            MixPcmFormat(rate,2,C.ENCODING_PCM_FLOAT),0,MixTechnique.EnergyBridge,
            FloatArray(rate*12*2),mixDelayMs=2000,incomingSourceStartMs=begin,incomingTiming=timing)
        assertTrue(bridge.displayHandoffMs in 104_800L..105_200L)
        assertEquals(begin,bridge.incomingPositionAt(102_000L))
        assertEquals(begin+2700,bridge.incomingPositionAt(105_000L))
        assertEquals(begin+timing.consumedMs,bridge.incomingPositionAt(112_000L))
        assertTrue(bridge.incomingPositionAt(108_000L)>bridge.incomingPositionAt(105_000L))
    }

    @Test fun echoHandoffUsesItsOwnGainCurveNotEndOfMedia(){
        val rate=8000
        val bridge=MixPcmBridge(1000,4000,6000,MixPcmFormat(rate,2,C.ENCODING_PCM_FLOAT),
            0,MixTechnique.EchoOut,FloatArray(rate*6*2))
        assertTrue(bridge.displayHandoffMs in 3000L..4000L)
        assertTrue(bridge.displayHandoffMs<5000L)
    }

    @Test fun fullPrecisionPcmIsNotRequantizedToSixteenBits(){
        val pcm=ByteBuffer.allocate(3).order(ByteOrder.LITTLE_ENDIAN)
        writeMixSample(pcm,0,C.ENCODING_PCM_24BIT,1.0/8388608)
        assertEquals(1,pcm.get(0).toInt())
        assertEquals(1.0/8388608,readMixSample(pcm,0,C.ENCODING_PCM_24BIT),0.0)
        val f=ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
        writeMixSample(f,0,C.ENCODING_PCM_FLOAT,1.0/8388608)
        assertEquals(1.0/8388608,readMixSample(f,0,C.ENCODING_PCM_FLOAT),0.0)
    }

    @Test fun bassSwapActuallyAttenuatesLowFrequenciesAndPreservesHigherBands(){
        val rate=48_000
        val filter=MixToneFilter(rate,1)
        fun measured(hz:Int):Double{
            var power=0.0;var normal=0.0
            repeat(rate/2){i->
                val x=sin(2*PI*hz*i/rate)
                val y=filter.process(x,0,MixTone(.12f,1f,1f))
                if(i>rate/10){power+=y*y;normal+=x*x}
            }
            return sqrt(power/normal)
        }
        assertTrue(measured(50)<.42)
        assertTrue(measured(4000)>.9)
    }

    @Test fun outgoingRampUsesOneClockAndReachesSharedTempo(){
        val m=MixOutgoingTiming(48_000*8,48_000,1.09,48_000*2)
        assertEquals(48_000*2*1.045,m.inputPosition(48_000*2),1.0)
        assertEquals(1.09*48_000,m.inputPosition(48_000*5)-m.inputPosition(48_000*4),.001)
    }

    @Test fun nonmatchingTempoCanUseRealFilterMixButFixedFadeNeverDoes(){
        val song=DeviceSong(1,"A",listOf("A"),90_000,1,"A",genre="Pop")
        val next=song.copy(id=2,albumId=2)
        val notes=floatArrayOf(1f,0f,.3f,0f,.8f,.3f,0f,.8f,0f,.2f,0f,.1f)
        val feature=MixMusicFeatures(notes,.45f,.7f,.2f)
        val tail=FloatArray(3600){i->if(i>3200).015f else if(i%50<3).5f else .05f}
        val head=FloatArray(3600){i->if(i%70<3).5f else .08f}
        val a=MixTrackAnalysis(MixSegment(0,head,head,feature),MixSegment(54_000,tail,tail,feature))
        val b=MixTrackAnalysis(MixSegment(0,head,head,feature),MixSegment(54_000,tail,tail,feature))
        val plan=planSmartTransition(song,next,false,a,b)
        assertEquals(SmartTransitionKind.AdaptiveMix,plan.kind)
        assertTrue(plan.intelligent)
        assertTrue(plan.technique==MixTechnique.VocalHandoff || plan.technique==MixTechnique.EchoOut)
        assertFalse(planFixedCrossfade(song,next,false,4).intelligent)
    }

    @Test fun echoOutHasActualDecayingDelayAndNoRequirementForBeatGrid(){
        val rate=8000
        val echo=MixEchoOut(rate,1,380)
        var first=0.0;var second=0.0
        repeat(rate*2){i->
            val wet=echo.sample(if(i==0)1.0 else 0.0,0,if(i==0)1f else 0f)
            echo.advance()
            if(i in 3040..3060)first=max(first,abs(wet))
            if(i in 6080..6100)second=max(second,abs(wet))
        }
        assertTrue(first>.1)
        assertTrue(second>0 && second<first)
        assertEquals(0f,echoSend(0f),0f)
        assertTrue(echoSend(EchoHandoffProgress)>.9)
        assertEquals(0f,echoSend(.8f),0f)
        assertTrue(echoWet(.76f)>.1)
        assertEquals(0f,echoWet(1f),0f)
        val song=DeviceSong(1,"A",listOf("A"),90_000,1,"A",genre="Pop")
        val next=song.copy(id=2,albumId=2)
        val feature=MixMusicFeatures(FloatArray(12){1f},.15f,.3f,.2f)
        val stable=FloatArray(3600){.20f}
        val bass=FloatArray(3600){.03f}
        val entrance=FloatArray(3600){if(it<400).12f else .20f}
        val a=MixTrackAnalysis(MixSegment(0,entrance,bass,feature),MixSegment(54_000,stable,bass,feature))
        val plan=planSmartTransition(song,next,false,a,a)
        assertNull(a.tail.beats())
        assertEquals(SmartTransitionKind.AdaptiveMix,plan.kind)
        assertTrue(plan.technique==MixTechnique.EnergyBridge || plan.technique==MixTechnique.EchoOut)
        assertEquals(380L,plan.echoDelayMs)
        val unsuitable=feature.copy(tonalStrength=.05f,midFraction=.85f,spectralFlux=0f)
        val flat=MixTrackAnalysis(MixSegment(0,stable,bass,unsuitable),MixSegment(54_000,stable,bass,unsuitable))
        assertFalse(planSmartTransition(song,next,false,flat,flat).intelligent)
    }

    @Test fun keyRelationsAndFilterHandoffAreConservative(){
        assertTrue(MixMusicalKey(0,false).compatible(MixMusicalKey(9,true)))
        assertTrue(MixMusicalKey(0,false).compatible(MixMusicalKey(7,false)))
        assertFalse(MixMusicalKey(0,false).compatible(MixMusicalKey(6,false)))
        assertEquals(1f,mixTone(MixTechnique.FilterSweep,0f,false).high,0f)
        assertTrue(mixTone(MixTechnique.FilterSweep,.8f,false).high<.4f)
        assertEquals(1f,mixTone(MixTechnique.FilterSweep,1f,true).low,0f)
        assertEquals(MixTone(),mixTone(MixTechnique.BeatBlend,.5f,false))
    }
}

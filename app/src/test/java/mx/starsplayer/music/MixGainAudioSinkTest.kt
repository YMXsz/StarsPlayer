package mx.starsplayer.music

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.*
import org.junit.Test

class MixGainAudioSinkTest {
    @Test fun nativeBridgeOnlyRetainsExactlyEquivalentUntrimmedFloatPcm(){
        val format=Format.Builder().setSampleMimeType(MimeTypes.AUDIO_RAW).setSampleRate(48000)
            .setChannelCount(2).setPcmEncoding(C.ENCODING_PCM_FLOAT).setEncoderDelay(0).setEncoderPadding(0).build()
        val other=format.buildUpon().setId("next").setLabel("next song").build()
        assertTrue(sameBridgePcmContract(format,other,0,0,null,null))
        assertTrue(sameBridgePcmContract(format,other,0,0,intArrayOf(0,1),intArrayOf(0,1)))
        assertFalse(sameBridgePcmContract(format,other,0,1,null,null))
        assertFalse(sameBridgePcmContract(format,other,0,0,null,intArrayOf(0,1)))
        assertFalse(sameBridgePcmContract(format,other,0,0,intArrayOf(0,1),intArrayOf(1,0)))
        assertFalse(sameBridgePcmContract(format,other.buildUpon().setSampleRate(44100).build(),0,0,null,null))
        assertFalse(sameBridgePcmContract(format,other.buildUpon().setPcmEncoding(C.ENCODING_PCM_16BIT).build(),0,0,null,null))
        assertFalse(sameBridgePcmContract(format,other.buildUpon().setEncoderPadding(1).build(),0,0,null,null))
        assertFalse(sameBridgePcmContract(format,other.buildUpon().setEncoderDelay(1).build(),0,0,null,null))
    }

    @Test fun decodedStereoSamplesAreFadedTogether() {
        val pcm = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
        repeat(4) { pcm.putShort(12000);pcm.putShort((-12000).toShort()) }
        pcm.flip()
        scaleMixPcm(pcm,C.ENCODING_PCM_16BIT,2,0f,1f)
        assertEquals(0,pcm.position())
        for(i in 0..3){
            assertEquals(i*3000,pcm.getShort(i*4).toInt())
            assertEquals(-i*3000,pcm.getShort(i*4+2).toInt())
        }
    }

    @Test fun preservesFloatAnd24BitFormat(){
        val floats=ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
        floats.putFloat(.75f);floats.putFloat(-.6f);floats.flip()
        scaleMixPcm(floats,C.ENCODING_PCM_FLOAT,2,.5f,.5f)
        assertEquals(.375f,floats.getFloat(0),.00001f)
        assertEquals(-.3f,floats.getFloat(4),.00001f)
        val ints=ByteBuffer.wrap(byteArrayOf(0x00,0x00,0x40,0x00,0x00,0xc0.toByte()))
        scaleMixPcm(ints,C.ENCODING_PCM_24BIT,2,.5f,.5f)
        assertArrayEquals(byteArrayOf(0x00,0x00,0x20,0x00,0x00,0xe0.toByte()),ints.array())
    }

    @Test fun gainEnvelopeCoversBothTracksAtIndependentMediaOffsets(){
        val outgoing=MixGainEnvelope(240_000_000,248_000_000,false)
        val incoming=MixGainEnvelope(330_000,8_330_000,true)
        assertEquals(1f,outgoing.at(239_000_000),.0001f)
        assertEquals(0f,incoming.at(0),.0001f)
        assertEquals(.5f,outgoing.at(244_000_000),.0001f)
        assertEquals(.5f,incoming.at(4_330_000),.0001f)
        assertEquals(0f,outgoing.at(248_000_000),.0001f)
        assertEquals(1f,incoming.at(9_000_000),.0001f)
    }

    @Test fun beatMixReservesHeadroomWithoutChangingOrdinaryCrossfadeOrEndpoints(){
        val start=0L
        val end=4_000_000L
        val outgoing=MixGainEnvelope(start,end,false,true)
        val incoming=MixGainEnvelope(start,end,true,true)
        assertEquals(1f,outgoing.at(start),.00001f)
        assertEquals(0f,incoming.at(start),.00001f)
        assertEquals(0f,outgoing.at(end),.00001f)
        assertEquals(1f,incoming.at(end),.00001f)
        assertEquals(.44f,outgoing.at(end/2),.0001f)
        assertEquals(.44f,incoming.at(end/2),.0001f)
        assertEquals(.5f,MixGainEnvelope(start,end,false).at(end/2),.0001f)
        // Independent clocks can drift by tens of milliseconds; both
        // pronounced peaks still have additional headroom during the overlap.
        assertTrue(outgoing.at(1_920_000L)+incoming.at(2_080_000L)<1f)
        for(i in 0..100) assertTrue(outgoing.at(end*i/100)+incoming.at(end*i/100)<=1.00001f)
    }

    @Test fun extremePcmSamplesCannotWrapAndMalformedFloatCannotPropagate(){
        val shorts=ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
        shorts.putShort(Short.MIN_VALUE);shorts.putShort(Short.MAX_VALUE);shorts.flip()
        scaleMixPcm(shorts,C.ENCODING_PCM_16BIT,1,1f,1f)
        assertEquals(Short.MIN_VALUE,shorts.getShort(0))
        assertEquals(Short.MAX_VALUE,shorts.getShort(2))
        val ints=ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
        ints.putInt(Int.MIN_VALUE);ints.putInt(Int.MAX_VALUE);ints.flip()
        scaleMixPcm(ints,C.ENCODING_PCM_32BIT,1,1f,1f)
        assertEquals(Int.MIN_VALUE,ints.getInt(0))
        assertEquals(Int.MAX_VALUE,ints.getInt(4))
        val packed=ByteBuffer.wrap(byteArrayOf(0,0,0x80.toByte(),0xff.toByte(),0xff.toByte(),0x7f))
        scaleMixPcm(packed,C.ENCODING_PCM_24BIT,1,1f,1f)
        assertArrayEquals(byteArrayOf(0,0,0x80.toByte(),0xff.toByte(),0xff.toByte(),0x7f),packed.array())
        val floats=ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
        floats.putFloat(2f);floats.putFloat(-2f);floats.putFloat(Float.NaN);floats.putFloat(Float.POSITIVE_INFINITY);floats.flip()
        scaleMixPcm(floats,C.ENCODING_PCM_FLOAT,1,.75f,.75f)
        assertEquals(1f,floats.getFloat(0),.00001f)
        assertEquals(-1f,floats.getFloat(4),.00001f)
        assertEquals(0f,floats.getFloat(8),.00001f)
        assertEquals(0f,floats.getFloat(12),.00001f)
    }

    @Test fun quietTailOverlapBeginsBeforeFadeToSilence(){
        val a=DeviceSong(1,"A",listOf("A"),90_000,1,"A",genre="Pop")
        val b=DeviceSong(2,"B",listOf("B"),90_000,2,"B",genre="Pop")
        val tail=FloatArray(3600){i-> when {i<2600 -> .18f; i<3000 -> .10f; else -> .005f}}
        val head=FloatArray(3600){.11f}
        val an=MixTrackAnalysis(MixSegment(0,head,head),MixSegment(54_000,tail,tail))
        val bn=MixTrackAnalysis(MixSegment(0,head,head),MixSegment(54_000,head,head))
        val plan=planSmartTransition(a,b,false,an,bn)
        assertEquals(SmartTransitionKind.Crossfade,plan.kind)
        assertTrue(plan.startMs < 80_000)
        assertTrue(plan.endMs < 86_000)
        assertTrue(plan.durationMs>=5600L)
    }
}
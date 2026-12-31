package mx.starsplayer.music

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class AmlbgSpectrumTest {
    @Test fun timeAlignedFourBandInterpolation() {
        val track=LyricBreathTrack(byteArrayOf(1,1),100,
            byteArrayOf(0,0,0,0,100,80,60,40))
        val e=track.amlbgEnergyAt(110)
        assertEquals(50f/255f,e[0],.0001f)
        assertEquals(40f/255f,e[1],.0001f)
        assertEquals(30f/255f,e[2],.0001f)
        assertEquals(20f/255f,e[3],.0001f)
        assertTrue(track.amlbgEnergyAt(99).all { it==0f })
        assertTrue(track.amlbgEnergyAt(140).all { it==0f })
    }

    @Test fun silenceDoesNotProduceFakeBands() {
        val fft=BreathSpectrum(22050,1,1000L,true)
        repeat(22050) { fft.add(0f) }
        assertTrue(fft.finish(0).amlbgEnergyAt(400).all{it==0f})
    }

    @Test fun numericBassTestSignalProducesMoreLowThanHighEnergy() {
        val fft=BreathSpectrum(22050,1,1000L,true)
        repeat(22050) { i -> fft.add(.5f*sin(2.0*PI*100*i/22050).toFloat()) }
        val e=fft.finish(0).amlbgEnergyAt(400)
        assertTrue(e[0]>e[2]+.05f)
        assertTrue(e[3]>0f)
    }
}

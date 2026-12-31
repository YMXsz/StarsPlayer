package mx.starsplayer.music

import androidx.media3.common.C
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.*
import org.junit.Test

class PlaybackOutputMeterTest {
    @Test fun realPcmCreatesEnergyAndSilentPcmDoesNot() {
        val rate = 8000
        val meter = PlaybackOutputMeter()
        val signal = ByteBuffer.allocate(160 * 2).order(ByteOrder.LITTLE_ENDIAN)
        repeat(160) { signal.putShort((12000 * sin(2 * PI * 250 * it / rate)).toInt().toShort()) }
        signal.flip()
        meter.accept(signal, C.ENCODING_PCM_16BIT, 1, rate, 0)
        assertNotEquals(0, meter.read(0))
        assertEquals(0, signal.position())
        meter.accept(ByteBuffer.allocate(320), C.ENCODING_PCM_16BIT, 1, rate, 20_000)
        assertEquals(0, meter.read(20))
        assertEquals(0, meter.read(2000))
        meter.reset()
        assertEquals(0, meter.read(0))
    }

    @Test fun amlbgUsesActualOutputBandsAndSilence() {
        assertArrayEquals(FloatArray(4), amlbgLiveEnergy(0), .001f)
        val energy = amlbgLiveEnergy(0xff8040ff.toInt())
        assertEquals(1f, energy[0], .001f)
        assertEquals(64f / 255f, energy[1], .001f)
        assertEquals(128f / 255f, energy[2], .001f)
        assertEquals(1f, energy[3], .001f)
    }

    @Test fun streamingAmlbgSpectrumMatchesOriginalFftAndResetsAfterSeek() {
        val rate = 22050
        val signal = ByteBuffer.allocate(rate * 2).order(ByteOrder.LITTLE_ENDIAN)
        val offline = BreathSpectrum(rate, 1, captureAmlbg = true)
        repeat(rate) {
            val sample = (12000 * sin(2 * PI * 95 * it / rate)).toInt().toShort()
            signal.putShort(sample)
            offline.add(sample / 32768f)
        }
        signal.flip()
        val live = AmlbgPcmSpectrum()
        live.accept(signal, C.ENCODING_PCM_16BIT, 1, rate, 0)
        val deadline = System.nanoTime() + 2_000_000_000L
        while (live.read(500) == 0 && System.nanoTime() < deadline) Thread.sleep(5)
        val energy = amlbgLiveEnergy(live.read(500))
        assertTrue(energy[0] > .1f)
        val expected = offline.finish(0).amlbgEnergyAt(500)
        for (i in expected.indices) assertEquals(expected[i], energy[i], .08f)
        assertEquals(0, signal.position())
        live.reset()
        assertEquals(0, live.read(500))
    }

    @Test fun capsuleRisesAndBothEdgesExpandFromTheOriginalDot() {
        val dotTop = playingBarTop(17f, 2f, 2f)
        val top = playingBarTop(17f, 2f, 8f)
        assertTrue(top < dotTop)
        assertTrue(top + 8f > dotTop + 2f)
        assertTrue(top + 4f < dotTop + 1f)
    }
}
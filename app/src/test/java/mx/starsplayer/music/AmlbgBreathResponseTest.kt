package mx.starsplayer.music

import org.junit.Assert.*
import org.junit.Test

class AmlbgBreathResponseTest {
    private val silence = FloatArray(4)
    private val bass = floatArrayOf(1f, 0f, 0f, .5f)
    private val full = FloatArray(4) { 1f }

    @Test fun aBassAttackExpandsOverSeveralFramesInsteadOfFlashing() {
        val initial = AmlbgBreathResponse()
        val one = initial.advance(1f / 30f, 1f, bass)
        val three = (1..2).fold(one) { state, _ -> state.advance(1f / 30f, 1f, bass) }
        val six = (1..3).fold(three) { state, _ -> state.advance(1f / 30f, 1f, bass) }
        assertTrue(one.zoom > .015f && one.zoom <= .0301f)
        assertTrue(three.zoom > one.zoom * 2f)
        assertTrue(six.zoom > .15f) // still follows a real beat within a fifth of a second
        assertTrue(one.contrast <= .006f)
        assertTrue(one.saturation <= .0121f)
    }

    @Test fun aMissingAnalysisFrameCannotCauseAVisibleSnap() {
        var response = AmlbgBreathResponse()
        repeat(30) { response = response.advance(1f / 30f, 1f, bass) }
        val gap = response.advance(1f / 30f, 1f, silence)
        assertTrue(response.zoom - gap.zoom <= .022f)
        assertTrue(response.contrast - gap.contrast <= .006f)
        assertTrue(response.saturation - gap.saturation <= .0121f)
        val resumed = gap.advance(1f / 30f, 1f, bass)
        assertTrue(resumed.zoom - gap.zoom <= .0301f)
        assertTrue(resumed.zoom > gap.zoom)
    }

    @Test fun pauseAndSilenceReleaseTheRealPulseWithoutInventingAnother() {
        var pulse = AmlbgBreathResponse()
        repeat(30) { pulse = pulse.advance(1f / 30f, 1f, full) }
        repeat(90) {
            val next = pulse.advance(1f / 30f, 1f, silence)
            assertTrue(next.zoom <= pulse.zoom && next.zoom >= 0f)
            assertTrue(next.contrast <= pulse.contrast && next.contrast >= 0f)
            assertTrue(next.saturation <= pulse.saturation && next.saturation >= 0f)
            pulse = next
        }
        assertEquals(0f, pulse.zoom, .0002f)
        assertEquals(0f, pulse.contrast, .0002f)
        assertEquals(0f, pulse.saturation, .0002f)
        assertEquals(AmlbgBreathResponse(), AmlbgBreathResponse().advance(.03f, 1f, silence))
    }

    @Test fun lyricGeometryRespondsToBassNotMidOrHighTransients() {
        val high = floatArrayOf(0f, 1f, 1f, .5f)
        var response = AmlbgBreathResponse()
        repeat(20) { response = response.advance(.05f, 1f, high) }
        assertEquals(0f, response.zoom, 0f)
        assertEquals(0f, response.contrast, 0f)
        assertTrue(response.advance(.05f, 1f, bass).zoom > .02f)
    }

    @Test fun steadyStateKeepsTheOriginalMaximumAndQuietBaseline() {
        var response = AmlbgBreathResponse()
        repeat(90) { response = response.advance(.04f, 1f, full) }
        assertEquals(.33f, response.zoom, .0001f)
        assertEquals(.076f, response.contrast, .0001f)
        assertEquals(.166f, response.saturation, .0001f)
        val normal = (1..90).fold(AmlbgBreathResponse()) { state, _ -> state.advance(.04f, 0f, full) }
        val p = .2f * .2f * .2f * (.2f * (.2f * 6f - 15f) + 10f)
        assertEquals(.33f * p * p, normal.zoom, .0001f)
        assertEquals(.076f * p, normal.contrast, .0001f)
        assertEquals(.166f * p, normal.saturation, .0001f)
    }

    @Test fun frameRateAndDroppedFramesDoNotChangeTheEnvelopeTrajectory() {
        // Two 300ms segments (attack followed by release), partitioned in three different ways.
        fun run(parts: List<Float>): AmlbgBreathResponse {
            var response = AmlbgBreathResponse()
            for (dt in parts) response = response.advance(dt, 1f, full)
            for (dt in parts) response = response.advance(dt, 1f, silence)
            return response
        }
        val hz60 = run(List(18) { 1f / 60f })
        val hz30 = run(List(9) { 1f / 30f })
        val dropped = run(List(3) { listOf(.02f, .08f) }.flatten())
        for (candidate in listOf(hz30, dropped)) {
            assertEquals(hz60.zoom, candidate.zoom, .0002f)
            assertEquals(hz60.contrast, candidate.contrast, .0002f)
            assertEquals(hz60.saturation, candidate.saturation, .0002f)
        }
        // A long stalled frame must not teleport the zoom or color.
        val fresh = AmlbgBreathResponse()
        assertEquals(fresh.advance(.08f, 1f, full), fresh.advance(.40f, 1f, full))
        val preserved = fresh.advance(.03f, 1f, full)
        assertEquals(preserved, preserved.advance(0f, 0f, silence))
    }

    @Test fun enteringOrLeavingLyricsKeepsTheCurrentBreathingPose() {
        val held = (1..15).fold(AmlbgBreathResponse()) { state, _ -> state.advance(.05f, 1f, full) }
        assertEquals(held, held.advance(0f, 0f, full))
        val leaving = held.advance(.03f, .8f, full)
        assertTrue(held.zoom - leaving.zoom <= .020f)
        assertTrue(held.contrast - leaving.contrast <= .006f)
        assertTrue(held.saturation - leaving.saturation <= .011f)
    }

    @Test fun interpolateOnlyActualAnalysisSamplesAndBoundMissingSlots() {
        val a = 0xffC86400.toInt()
        val b = 0x006432FF
        val frames = mapOf(0L to a, 1L to b)
        assertEquals(a, sampleAmlbgBands(0) { frames[it] })
        assertEquals(0x80964B80.toInt(), sampleAmlbgBands(10) { frames[it] })
        assertEquals(b, sampleAmlbgBands(20) { frames[it] })
        // Explicit zero is actual silent PCM, not a missing result.
        assertEquals(0, sampleAmlbgBands(20) { mapOf(0L to a, 1L to 0)[it] })
        assertEquals(a, sampleAmlbgBands(25) { mapOf(0L to a)[it] })
        assertEquals(0, sampleAmlbgBands(45) { mapOf(0L to a)[it] })
        assertEquals(0x80964B80.toInt(), sampleAmlbgBands(20) { mapOf(0L to a, 2L to b)[it] })
        assertEquals(0, sampleAmlbgBands(-1) { a })
    }
}
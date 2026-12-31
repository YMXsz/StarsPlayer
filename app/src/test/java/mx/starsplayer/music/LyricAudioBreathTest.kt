package mx.starsplayer.music

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.sin

class LyricAudioBreathTest {
    @Test fun noAudioMeansNoRespiration() {
        val follower = LyricEnergyFollower()
        repeat(100) { assertEquals(0f, follower.step(0f, 0f), .001f) }
    }

    @Test fun respondsQuicklyAndReturnsGentlyWithoutPredictingAnotherHit() {
        val follower = LyricEnergyFollower()
        repeat(10) { follower.step(0f, 0f) }
        val attack = follower.step(.60f, .23f)
        assertTrue(attack in .30f..1f)
        val next = follower.step(0f, 0f)
        assertTrue(next in attack * .80f..attack)
        repeat(50) { follower.step(0f, 0f) }
        assertTrue(follower.step(0f, 0f) < .03f)
    }

    @Test fun sustainedBassDoesNotKeepPulsingAndNewHitsRetrigger() {
        val follower = LyricEnergyFollower()
        repeat(20) { follower.step(0f, 0f) }
        val first = follower.step(.5f, .2f, .2f, .1f)
        assertTrue(first > .8f)
        repeat(80) { follower.step(.5f, .2f) }
        assertTrue(follower.step(.5f, .2f) < .01f)
        val second = follower.step(.8f, .3f, .2f, .1f)
        assertTrue(second > .7f)
    }

    @Test fun spectralChangeCanTriggerEvenWhenTotalBandEnergyDoesNotChange() {
        val follower = LyricEnergyFollower()
        repeat(100) { follower.step(.4f, .2f) }
        assertTrue(follower.step(.4f, .2f, .14f, .08f) > .7f)
    }

    @Test fun repeatingBassBurstsFollowMediaTimeAndLeaveQuietGaps() {
        val an = BreathSpectrum(44_100, 2)
        for (i in 0 until 66_150) {
            val t = i / 22_050.0
            val active = (t >= .5 && t < .58) || (t >= 1.5 && t < 1.58)
            an.add(if (active) (.4 * sin(2 * Math.PI * 82 * t)).toFloat() else 0f)
        }
        val track = an.finish(0)
        fun peak(start: Long, end: Long) = (start..end step 10).maxOf(track::levelAt)
        assertTrue(peak(450, 620) > .7f)
        assertTrue(peak(1450, 1620) > .7f)
        assertTrue(track.levelAt(1250) < .1f)
        assertTrue(track.levelAt(2300) < .1f)
    }

    @Test fun matchesTheCurrentMediaPositionAndInterpolatesBetweenSamples() {
        val track = LyricBreathTrack(byteArrayOf(0, 255.toByte(), 0), 1000)
        assertEquals(0f, track.levelAt(960), .001f)
        assertEquals(.5f, track.levelAt(1010), .01f)
        assertEquals(1f, track.levelAt(1020), .001f)
        assertEquals(0f, track.levelAt(960), .001f)
        assertEquals(0f, track.levelAt(1200), .001f)
    }

    @Test fun aBassHitMovesTheBackgroundMoreThanAnEquallyLoudTrebleTone() {
        fun response(hz: Int): Float {
            val an = BreathSpectrum(44_100, 2)
            for (i in 0 until 24_000) {
                val time = i / 22_050.0
                an.add(if (i in 4400..8800) (.48 * sin(2 * Math.PI * hz * time)).toFloat() else 0f)
            }
            return an.finish(0).levelAt(340)
        }
        val bass = response(74); val treble = response(2600)
        assertTrue("bass=$bass treble=$treble", bass > treble + .15f)
    }
}

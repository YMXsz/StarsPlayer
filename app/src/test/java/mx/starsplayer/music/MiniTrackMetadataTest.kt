package mx.starsplayer.music

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MiniTrackMetadataTest {
    private val first = DeviceSong(1L, "First", listOf("A"), 3000L, 5L, "Album")
    private val second = DeviceSong(2L, "Second", listOf("A"), 3000L, 5L, "Album")
    private val third = DeviceSong(3L, "Third", listOf("B"), 3000L, 5L, "Album")

    @Test fun artistMenuPivotUsesOnlyVisibleArtistText() {
        val lane = Rect(20f, 100f, 320f, 140f)
        assertEquals(Offset(78f, 120f), trackArtistMenuOrigin(lane, Offset(28f, 120f), Offset(128f, 120f)))
        assertEquals(Offset(174f, 120f), trackArtistMenuOrigin(lane, Offset(28f, 120f), Offset(500f, 120f)))
        assertNull(trackArtistMenuOrigin(Rect.Zero, Offset.Zero, Offset.Zero))
    }

    @Test fun marqueeHasSevenSecondDwellAndTwoAndHalfCharacterGap() {
        val timing = requireNotNull(trackMarqueeTiming(300, 200, 16, 32f, 60f))
        assertEquals(7_000L, TrackMarqueeDwellMillis)
        assertEquals(80, timing.gapPx + 16)
        assertEquals(380, timing.stridePx)
        assertNull(trackMarqueeTiming(200, 200, 16, 32f, 60f))
        assertNull(trackMarqueeTiming(100, 200, 16, 32f, 60f))
    }

    @Test fun twoLongRowsDepartTogetherAndShorterWaitsForTheLonger() {
        val a = requireNotNull(trackMarqueeTiming(300, 200, 16, 28f, 60f))
        val b = requireNotNull(trackMarqueeTiming(600, 200, 16, 28f, 60f))
        val plan = TrackMarqueePlan(a, b)
        assertEquals(b.durationMillis, plan.cycleMillis)
        assertEquals(0f, trackMarqueeOffset(a, 0f, a.stridePx.toFloat()), .0001f)
        assertEquals(0f, trackMarqueeOffset(b, 0f, b.stridePx.toFloat()), .0001f)
        assertEquals(0f, trackMarqueeOffset(a, a.durationMillis.toFloat(), a.stridePx.toFloat()), .0001f)
        assertTrue(trackMarqueeOffset(b, a.durationMillis.toFloat(), b.stridePx.toFloat()) > 0f)
        assertEquals(0f, trackMarqueeOffset(a, plan.cycleMillis.toFloat(), a.stridePx.toFloat()), .0001f)
        assertEquals(0f, trackMarqueeOffset(b, plan.cycleMillis.toFloat(), b.stridePx.toFloat()), .0001f)
    }

    @Test fun marqueeKeepsCruiseSpeedThenSmoothlyBrakesToZero() {
        val timing = requireNotNull(trackMarqueeTiming(500, 200, 16, 32f, 60f))
        val duration = timing.durationMillis.toFloat()
        fun pixels(t: Float) = timing.stridePx * trackMarqueeTravelFraction(timing, t)
        val cruiseDelta = pixels(200f) - pixels(100f)
        val earlyBrakeDelta = pixels(duration - 300f) - pixels(duration - 400f)
        val lastDelta = pixels(duration) - pixels(duration - 100f)
        assertEquals(6f, cruiseDelta, .01f)
        assertTrue(earlyBrakeDelta in lastDelta..cruiseDelta)
        assertTrue(lastDelta > 0f && lastDelta < cruiseDelta / 3f)
        assertEquals(timing.stridePx.toFloat(), pixels(duration), .001f)
    }
    @Test fun bothLongRowsCanShareOneFadeMaskButOneLongRowCanRollAlone() {
        val long = trackMarqueeTiming(300, 200, 16, 32f, 60f)
        val short = trackMarqueeTiming(200, 200, 16, 32f, 60f)
        assertTrue(TrackMarqueePlan(long, long).sharesFadeMask)
        assertFalse(TrackMarqueePlan(long, short).sharesFadeMask)
        assertFalse(TrackMarqueePlan(short, long).sharesFadeMask)
        assertEquals(0, TrackMarqueePlan(short, short).cycleMillis)
    }

    @Test fun swipePreviewsAndSelectsTheMatchingTrackInBothDirections() {
        val queue = PlaybackQueue(order = listOf(first, second, third), index = 1)
        assertEquals(third, queue.miniTrackTarget(MiniTrackDirection.Next)?.current)
        assertEquals(first, queue.miniTrackTarget(MiniTrackDirection.Previous)?.current)
        assertEquals(first, queue.copy(index = 2).miniTrackTarget(MiniTrackDirection.Next)?.current)
        assertNull(PlaybackQueue(order = listOf(first)).miniTrackTarget(MiniTrackDirection.Previous))
    }

    @Test fun fullPlayerSwipeUsesWindowTravelWithoutExtendingTheClippedTextLane() {
        val range = trackSwipeRange(300f, 960f, true)
        val stride = trackSwipeStride(300f, 8f, 20f)
        assertEquals(960f, range, .001f)
        assertEquals(312f, stride, .001f)
        assertEquals(97.5f, trackSwipeVisualOffset(300f, range, stride), .001f)
        assertEquals(156f, trackSwipeVisualOffset(480f, range, stride), .001f)
        assertEquals(312f, trackSwipeVisualOffset(960f, range, stride), .001f)
        assertEquals(-312f, trackSwipeVisualOffset(-960f, range, stride), .001f)
        assertEquals(312f, trackSwipeVisualOffset(1000f, range, stride), .001f)
        assertEquals(0f, trackSwipeVisualOffset(0f, range, stride), .001f)
    }

    @Test fun slowFullPlayerSwipeRequiresHalfOfWindowInBothDirections() {
        val range = trackSwipeRange(300f, 960f, true)
        assertFalse(fullPlayerTrackSwipeShouldCommit(64f, range, 0f, 1000f))
        assertFalse(fullPlayerTrackSwipeShouldCommit(479.99f, range, 999f, 1000f))
        assertFalse(fullPlayerTrackSwipeShouldCommit(-479.99f, range, -999f, 1000f))
        assertTrue(fullPlayerTrackSwipeShouldCommit(480f, range, 0f, 1000f))
        assertTrue(fullPlayerTrackSwipeShouldCommit(-480f, range, 0f, 1000f))
        // Cancellation never commits, even after half of the window.
        assertFalse(fullPlayerTrackSwipeShouldCommit(900f, range, null, 1000f))
    }

    @Test fun onlyARecentFlingTowardsThePreviewCommitsBeforeHalf() {
        assertFalse(fullPlayerTrackSwipeShouldCommit(35f, 960f, 1000f, 1000f))
        assertTrue(fullPlayerTrackSwipeShouldCommit(35f, 960f, 1001f, 1000f))
        assertTrue(fullPlayerTrackSwipeShouldCommit(-35f, 960f, -1001f, 1000f))
        assertFalse(fullPlayerTrackSwipeShouldCommit(-35f, 960f, 1200f, 1000f))
        assertFalse(fullPlayerTrackSwipeShouldCommit(35f, 960f, -1200f, 1000f))
        assertFalse(fullPlayerTrackSwipeShouldCommit(0f, 960f, 1200f, 1000f))
        assertEquals(1200f, trackSwipeRecentVelocity(1200f, 79L), .001f)
        assertEquals(0f, trackSwipeRecentVelocity(1200f, 80L), .001f)
        assertFalse(fullPlayerTrackSwipeShouldCommit(35f, 960f,
            trackSwipeRecentVelocity(1200f, 120L), 1000f))
    }

    @Test fun miniSwipeRetainsItsOwnLaneAndWindowMeasurementHasSafeFallback() {
        assertEquals(300f, trackSwipeRange(300f, 960f, false), .001f)
        assertEquals(300f, trackSwipeRange(300f, 0f, true), .001f)
        assertEquals(1f, trackSwipeRange(0f, 0f, true), .001f)
    }

    @Test fun keepTheArtistStillWhenTheArtistTextHasNotChanged() {
        assertFalse(miniArtistShouldSlide(first.artist, second.artist))
        assertTrue(miniArtistShouldSlide(second.artist, third.artist))
    }

    @Test fun keepTheLandedTrackWhileItsPlaybackUiCatchesUpButNotAfterAnotherChange() {
        val landing = MiniSwipeLanding(first.id, second)
        assertTrue(landing.applies(first.id, second.id))
        assertTrue(landing.applies(second.id, second.id))
        assertFalse(landing.applies(first.id, first.id))
        assertFalse(landing.applies(third.id, third.id))
    }
}

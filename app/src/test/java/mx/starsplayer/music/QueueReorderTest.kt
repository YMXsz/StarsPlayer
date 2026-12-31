package mx.starsplayer.music

import org.junit.Assert.*
import org.junit.Test

class QueueReorderTest {
    @Test fun scrollbarNeverExtendsBelowToolsWhenViewportExpands() {
        assertEquals(600, boundedPlayerScrollbarHeight(600, 900))
        assertEquals(900, boundedPlayerScrollbarHeight(1200, 900))
        assertEquals(900, boundedPlayerScrollbarHeight(900, 900))
        assertEquals(0, boundedPlayerScrollbarHeight(30, -10))
    }
    @Test fun autoplayHeaderReplacesOnlyAfterReachingTopAndReturnsOnReverseScroll() {
        assertEquals("modes", queueStickyHeaderKey(null))
        assertEquals("modes", queueStickyHeaderKey(1))
        assertEquals("autoplay_header", queueStickyHeaderKey(0))
        assertEquals("autoplay_header", queueStickyHeaderKey(-5))
        assertEquals("modes", queueStickyHeaderKey(8))
        assertEquals("continued_header", queueStickyHeaderKey(10, 0))
        assertEquals("autoplay_header", queueStickyHeaderKey(0, -5))
        assertEquals("modes", queueStickyHeaderKey(null, 5))
    }

    @Test fun lastAutoplaySectionCanStickEvenWhenShorterThanViewport() {
        assertEquals(420, queueStickyTailPadding(50, 1000, 580))
        assertEquals(50, queueStickyTailPadding(50, 1000, 1200))
        assertEquals(80, queueStickyTailPadding(80, 1000, 960))
    }

    @Test fun modeControlsRetainAnchorWhileTitlesArePushedOffAndReplaced() {
        assertEquals(7, queueModeControlAnchor(7))
        assertEquals(0, queueModeControlAnchor(0))
        assertEquals(0, queueModeControlAnchor(-32))
        assertEquals(0, queueModeControlAnchor(null))
    }
    @Test fun previewMatchesCommittedOrderAcrossLongDragsAndReversals() {
        val library = List(1500) { DeviceSong(it.toLong(), "Song $it", emptyList(), 2000, 1L, "") }
        val queue = PlaybackQueue(order = library, index = 3, history = library.take(3))
        val tracks = queue.upcoming
        for (from in listOf(0, 500, tracks.lastIndex)) {
            for (to in listOf(tracks.lastIndex, 0, 620, from)) {
                val preview = tracks.indices.map { tracks[previewIndex(it, from, to)] }
                val committed = queue.move(tracks[from].id, tracks[to].id)
                assertEquals(preview, committed.upcoming)
                assertEquals(queue.history, committed.history)
                assertEquals(queue.current, committed.current)
            }
        }
        assertSame(queue, queue.move(tracks[0].id, queue.history.last().id))
        assertSame(queue, queue.move(tracks[0].id, queue.current!!.id))
    }

    @Test fun edgeScrollAcceleratesSmoothlyInBothDirectionsAndIsCapped() {
        fun speed(y: Float) = edgeSpeed(y, 80f, 680f, 46f)
        assertEquals(0f, speed(380f), 0f)
        assertTrue(speed(600f) > 0f)
        assertTrue(speed(600f) < speed(650f))
        assertEquals(-speed(650f), speed(110f), 0.001f)
        assertEquals(speed(680f), speed(1200f), 0f)
        assertEquals(speed(80f), speed(-80f), 0f)
        assertEquals(40f * 46f, speed(670f), 0f)
        assertEquals(-40f * 46f, speed(90f), 0f)
    }

    @Test fun floatingRowCanCoverPinnedModesWithoutReorderingTheScrollAnchor() {
        // At the top edge a reverse drag must progress monotonically across row boundaries.
        var previous = Int.MAX_VALUE
        for (offset in 40 * 46 downTo 0) {
            val first = offset / 46
            val target = previewSlot(0f, 74, first, -(offset % 46), 46, 99)
            assertTrue(target > first)
            assertTrue(target <= previous)
            assertEquals(previewIndex(first, 52, previous), previewIndex(first, 52, target))
            previous = target
        }
    }

    @Test fun firstUpcomingSlotIsReachableAsCoverAndModesMoveDown() {
        for (now in 0..300) {
            val bottom = now + 72 + 74
            val top = liftedTop(-90f, now, 45, 654)
            assertEquals(0, previewSlot(top, bottom, 0, bottom, 46, 9))
            assertEquals(2, previewSlot(bottom + 92f, bottom, 0, bottom, 46, 9))
            assertEquals(1, previewSlot(654f, bottom, 0, bottom, 46, 1))
        }
    }

    @Test fun liftedSongFollowsTheCoverInsteadOfTheModesOrTheFingerInHistory() {
        assertEquals(0f, liftedTop(-100f, null, 45, 654), 0f)
        assertEquals(45f, liftedTop(-100f, 0, 45, 654), 0f)
        assertEquals(245f, liftedTop(-100f, 200, 45, 654), 0f)
        assertEquals(320f, liftedTop(320f, 200, 45, 654), 0f)
        assertEquals(654f, liftedTop(800f, 200, 45, 654), 0f)
    }

    @Test fun holdingAtTopRevealsHistoryAndRetreatingUnwindsIt() {
        fun delta(y: Float, now: Int?) = reorderScrollDelta(y, 700, 46, now, 45, 0.016f)
        assertTrue(delta(0f, null) < 0f)
        assertTrue(delta(0f, 0) < 0f)
        assertTrue(delta(0f, 200) < 0f)
        assertEquals(-1f, delta(0f, 608), 0f)
        assertEquals(0f, delta(0f, 609), 0f)
        assertTrue(delta(300f, 609) > 0f)
        assertEquals(0f, delta(300f, 0), 0f)
        assertTrue(delta(700f, null) > 0f)
    }
}

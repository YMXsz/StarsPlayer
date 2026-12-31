package io.github.zennmn.lyrickt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricLineHandoffTest {
    @Test fun translationAndBothFocusSizesReadTheSameSpringPhase() {
        val parameters = LyricLineHandoff.scroll(900L)
        val y = LyricSpring(116f, 0f, 150L, parameters)
        val incoming = LyricHandoffScale.forRow(.95f, 1f, y, 150L, parameters)
        val outgoing = LyricHandoffScale.forRow(1f, .95f, y, 150L, parameters)
        assertEquals(.95f, incoming.sample(149L).scale, .0001f)
        assertEquals(1f, outgoing.sample(149L).scale, .0001f)
        for (clock in listOf(182L, 250L, 340L, 525L, 720L)) {
            val remaining = y.sample(clock).offset / 116f
            assertEquals(1f - .05f * remaining, incoming.sample(clock).scale, .0001f)
            assertEquals(.95f + .05f * remaining, outgoing.sample(clock).scale, .0001f)
        }
        assertTrue(incoming.sample(2000L).settled)
        assertTrue(outgoing.sample(2000L).settled)
    }

    @Test fun takingOverAStillMovingRowKeepsItsDisplayedSize() {
        val params = LyricLineHandoff.scroll(260L)
        val first = LyricSpring(90f, 0f, 0L, params)
        val firstPose = LyricHandoffScale.forRow(.95f, 1f, first, 0L, params)
        val before = firstPose.sample(105L).scale
        val moving = first.sample(105L)
        val second = LyricSpring(moving.offset + 90f, moving.velocity, 105L, params)
        val secondPose = LyricHandoffScale.forRow(before, .95f, second, 105L, params)
        assertEquals(before, secondPose.sample(105L).scale, .0001f)
        assertTrue(secondPose.sample(150L).scale < before)
    }

    @Test fun outgoingRowMovesBeforeIncomingRowAndTheRestFollowInOrder() {
        assertEquals(0, LyricLineHandoff.delayMs(-2, 2000L))
        assertEquals(0, LyricLineHandoff.delayMs(0, 2000L))
        assertEquals(52, LyricLineHandoff.delayMs(1, 2000L))
        assertEquals(104, LyricLineHandoff.delayMs(2, 2000L))
        assertEquals(208, LyricLineHandoff.delayMs(4, 2000L))
        assertEquals(128, LyricLineHandoff.delayMs(4, 200L))
        for (row in 5..15) {
            val slow = LyricLineHandoff.delayMs(row, 2000L)
            val fast = LyricLineHandoff.delayMs(row, 200L)
            assertTrue(slow > LyricLineHandoff.delayMs(row - 1, 2000L))
            assertTrue(fast > LyricLineHandoff.delayMs(row - 1, 200L))
            assertTrue(fast < slow)
        }
    }

    @Test fun lowerRowsRetainAnElasticTailWithoutChangingTheFocusSpring() {
        assertEquals(LyricLineHandoff.scroll(900L), LyricLineHandoff.scrollForRow(900L, 1))
        val top = LyricSpring(100f, 0f, 0L, LyricLineHandoff.scrollForRow(900L, 1))
        val bottom = LyricSpring(100f, 0f, 0L, LyricLineHandoff.scrollForRow(900L, 7))
        assertTrue((0L..900L step 10).all { top.sample(it).offset >= 0f })
        assertTrue((0L..900L step 10).any { bottom.sample(it).offset < -1f })
        assertTrue(bottom.sample(2000L).settled)
    }

    @Test fun incomingRowKeepsBothPositionAndScaleUntilItsOwnSpringStarts() {
        val p = LyricLineHandoff.scroll(900L)
        val delay = LyricLineHandoff.delayMs(1, 900L).toLong()
        val leaving = LyricSpring(90f, 0f, 0L, p)
        val arriving = LyricSpring(90f, 0f, delay, p)
        val from = LyricHandoffScale.forRow(1f, .95f, leaving, 0L, p)
        val to = LyricHandoffScale.forRow(.95f, 1f, arriving, delay, p)
        assertTrue(leaving.sample(delay - 1).offset < 90f)
        assertTrue(from.sample(delay - 1).scale < 1f)
        assertEquals(90f, arriving.sample(delay - 1).offset, .0001f)
        assertEquals(.95f, to.sample(delay - 1).scale, .0001f)
        assertTrue(arriving.sample(delay + 50L).offset < 90f)
        assertTrue(to.sample(delay + 50L).scale > .95f)
    }

    @Test fun regularMotionEasesInAndSettlesWithoutBouncing() {
        val motion = LyricSpring(100f, 0f, 0L, LyricLineHandoff.scroll(2000L))
        var remaining = 100f
        for (time in 16L..640L step 16) {
            val offset = motion.sample(time).offset
            assertTrue(offset in 0f..remaining)
            remaining = offset
        }
        assertTrue(motion.sample(50L).offset in 80f..87f)
        assertTrue(motion.sample(320L).offset in 5f..6f)
        assertTrue(motion.sample(352L).offset < 5f)
    }

    @Test fun tallerRowTravelsFasterOnTheSameSpringWithoutASeparateBoost() {
        val params = LyricLineHandoff.scroll(900L)
        val short = LyricSpring(80f, 0f, 0L, params)
        val tall = LyricSpring(160f, 0f, 0L, params)
        for (time in listOf(16L, 50L, 100L, 200L, 400L)) {
            val shortFrame = short.sample(time)
            val tallFrame = tall.sample(time)
            assertTrue(tallFrame.velocity < shortFrame.velocity)
            assertEquals(shortFrame.velocity * 2f, tallFrame.velocity, .001f)
            assertEquals(shortFrame.offset * 2f, tallFrame.offset, .001f)
            assertTrue(tallFrame.offset >= 0f)
        }
    }

    @Test fun shortCuesUseAShorterTravelAndKeepTheMainLineSharp() {
        val slow = LyricSpring(100f, 0f, 0L, LyricLineHandoff.scroll(1200L))
        val fast = LyricSpring(100f, 0f, 0L, LyricLineHandoff.scroll(200L))
        assertTrue(fast.sample(240L).offset < slow.sample(240L).offset)
        assertTrue(LyricLineHandoff.blurMs(true) < LyricLineHandoff.blurMs(false))
    }
}

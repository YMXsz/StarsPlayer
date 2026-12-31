package mx.starsplayer.music

import org.junit.Assert.*
import org.junit.Test

class LyricShareSelectionTest {
    private val lines = listOf(
        LyricShareLine(1, "one"),
        LyricShareLine(2, "two"),
        LyricShareLine(4, "three"),
        LyricShareLine(7, "four"),
    )

    private fun tap(state: LyricShareSelectionState, index: Int) =
        lyricShareSelection(lines, state, index)

    @Test fun sequentialAdjacentTapsExtendInEitherDirection() {
        val initial = tap(LyricShareSelectionState(), 1)
        assertEquals(1..1, initial.range)
        val right = tap(initial, 2)
        assertEquals(1..2, right.range)
        assertFalse(right.resetOnNextTap)
        assertEquals(1..3, tap(right, 3).range)
        val left = tap(right, 0)
        assertEquals(0..2, left.range)
        assertFalse(left.resetOnNextTap)
        assertEquals(3, lyricShareCount(lines, initial.range))
        assertEquals(12, lyricShareCount(lines, 1..3))
    }

    @Test fun skippedRowsFillOnlyOnceThenNextTapStartsOver() {
        val initial = tap(LyricShareSelectionState(), 0)
        val jump = tap(initial, 2)
        assertEquals(0..2, jump.range)
        assertTrue(jump.resetOnNextTap)
        assertEquals(LyricShareSelectionState(3..3), tap(jump, 3))
        assertEquals(LyricShareSelectionState(1..1), tap(jump, 1))
        val reverse = tap(tap(LyricShareSelectionState(), 3), 0)
        assertEquals(0..3, reverse.range)
        assertTrue(reverse.resetOnNextTap)
        val restart = tap(reverse, 0)
        assertEquals(LyricShareSelectionState(0..0), restart)
        assertEquals(LyricShareSelectionState(0..1), tap(restart, 1))
    }

    @Test fun deselectsWithoutHolesAndHonorsExactLimit() {
        assertNull(tap(LyricShareSelectionState(1..1), 1).range)
        assertEquals(2..3, tap(LyricShareSelectionState(1..3), 1).range)
        val long = listOf(LyricShareLine(0, "x".repeat(148)), LyricShareLine(1, "yy"), LyricShareLine(2, "z"))
        val exact = lyricShareSelection(long, LyricShareSelectionState(0..0), 1)
        assertEquals(0..1, exact.range)
        assertEquals(150, lyricShareCount(long, exact.range))
        assertEquals(exact, lyricShareSelection(long, exact, 2))
        val tooLong = listOf(LyricShareLine(0, "x".repeat(151)))
        assertNull(lyricShareSelection(tooLong, LyricShareSelectionState(), 0).range)
        val singleExact = listOf(LyricShareLine(0, "x".repeat(150)))
        assertEquals(0..0, lyricShareSelection(singleExact, LyricShareSelectionState(), 0).range)
        val rejectedJump = lyricShareSelection(long, LyricShareSelectionState(0..0), 2)
        assertEquals(LyricShareSelectionState(0..0), rejectedJump)
    }

    @Test fun overLimitRowsAreBlockedButCanReplaceExistingSelection() {
        val rows = List(7) { LyricShareLine(it, "x".repeat(30)) }
        val selected = LyricShareSelectionState(0..0)
        assertFalse(lyricShareExceedsLimit(rows, selected, 4))
        assertTrue(lyricShareExceedsLimit(rows, selected, 5))
        assertTrue(lyricShareExceedsLimit(rows, selected, 6))
        assertEquals(selected, lyricShareSelection(rows, selected, 5))
        assertTrue(lyricShareCanReplace(rows, 5))
        val replaced = lyricShareSelection(rows, LyricShareSelectionState(), 5)
        assertEquals(LyricShareSelectionState(5..5), replaced)
        assertFalse(lyricShareExceedsLimit(rows, replaced, 6))
        assertTrue(lyricShareExceedsLimit(rows, replaced, 0))
        val exactJump = lyricShareSelection(rows, selected, 4)
        assertTrue(exactJump.resetOnNextTap)
        assertFalse(lyricShareExceedsLimit(rows, exactJump, 6))
        assertEquals(LyricShareSelectionState(6..6), lyricShareSelection(rows, exactJump, 6))
        val individuallyTooLong = listOf(LyricShareLine(0, "x".repeat(151)))
        assertTrue(lyricShareExceedsLimit(individuallyTooLong, LyricShareSelectionState(), 0))
        assertFalse(lyricShareCanReplace(individuallyTooLong, 0))
    }

    @Test fun countsUnicodeScalarsAndRejectsInvalidIndices() {
        val emoji = listOf(LyricShareLine(0, "\uD83C\uDFB5"))
        assertEquals(1, lyricShareCount(emoji, 0..0))
        assertNull(lyricShareSelection(emoji, LyricShareSelectionState(), -1).range)
        assertEquals(0..0, lyricShareSelection(emoji, LyricShareSelectionState(0..0), 100).range)
    }

    @Test fun separateVoicesRemainVisibleAndSelectIndependently() {
        val source = listOf(
            io.github.zennmn.lyrickt.LyricLine(0, 1000,
                io.github.zennmn.lyrickt.LyricVoice(text = "Main"),
                background = io.github.zennmn.lyrickt.LyricVoice(text = "Echo")),
            io.github.zennmn.lyrickt.LyricLine(1000, 2000,
                io.github.zennmn.lyrickt.LyricVoice(text = "Other"), duetRightAligned = true)
        )
        val rows = lyricShareLines(source)
        assertEquals(listOf("Main", "Echo", "Other"), rows.map { it.text })
        assertEquals(listOf(0, 0, 1), rows.map { it.sourceIndex })
        assertTrue(rows[1].background)
        assertEquals(1..1, lyricShareSelection(rows, LyricShareSelectionState(), 1).range)
    }

    @Test fun dragToDismissKeepsSheetProgressAndNeverStartsReturnFlight() {
        val dragged = lyricShareVisibleProgress(1f, 300f, 1000f)
        val committed = lyricShareVisibleProgress(dragged, 0f, 1000f)
        assertEquals(.7f, dragged, .0001f)
        assertEquals(dragged, committed, .0001f)
        assertTrue(lyricShareEntryFlightActive(true, false, .4f))
        assertFalse(lyricShareEntryFlightActive(true, false, 1f))
        assertFalse(lyricShareEntryFlightActive(false, false, .4f))
        assertFalse(lyricShareEntryFlightActive(true, true, .7f))
        assertFalse(lyricShareEntryFlightActive(false, true, .1f))
    }
}

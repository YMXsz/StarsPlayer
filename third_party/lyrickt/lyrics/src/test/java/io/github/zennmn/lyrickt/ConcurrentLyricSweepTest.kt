package io.github.zennmn.lyrickt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConcurrentLyricSweepTest {
    @Test fun overlappingVoicesKeepIndependentWordClocks() {
        fun voice(begin: Long, end: Long, text: String) = LyricVoice(text, listOf(LyricToken(begin, end, text)))
        val song = LyricSong(timing = "Word", lines = listOf(
            LyricLine(1000, 4000, voice(1000, 4000, "First voice"), agent = "v1"),
            LyricLine(2000, 5000, voice(2000, 5000, "Second voice"), agent = "v2"),
            LyricLine(6000, 9000, voice(6000, 8000, "Main"), voice(7000, 9000, "Harmony")),
        ))
        val timeline = LyricTimeline(song, usePlaybackOrder = true, advanceEntries = false)
        fun liveAt(time: Long): Set<Int> {
            val active = timeline.sync(time).playingLineIndices
            return active.filterTo(mutableSetOf()) { timeline.lines[it].singsMainAt(time) }
        }
        assertEquals(setOf(0), liveAt(1_999L))
        assertEquals(setOf(0, 1), liveAt(2_500L))
        assertEquals(0, timeline.endFocusAt(2_500L).line)
        assertEquals(setOf(0, 1), liveAt(2_750L))
        assertEquals(setOf(1), liveAt(4_000L))
        assertEquals(1, timeline.endFocusAt(4_000L).line)
        assertEquals(setOf(0, 1), liveAt(2_750L))
        val harmony = timeline.lines[2]
        assertEquals(7_000L, harmony.backgroundBegin)
        assertEquals(9_000L, harmony.backgroundEnd)
        assertTrue(harmony.singsMainAt(7_500L) && harmony.singsInGroupAt(7_500L))
        assertTrue(!harmony.singsMainAt(8_500L) && harmony.singsInGroupAt(8_500L))
    }

    @Test fun readerInterpolatesDuplicateFramesButDoesNotRunThroughAStallOrSeek() {
        val clock = LyricReaderClock()
        var shown = clock.sample(1000L, true, 0L, 0L, rebase = true)
        assertEquals(1000L, shown)
        var previous = shown
        for (now in listOf(8L, 16L, 24L, 32L)) {
            shown = clock.sample(1000L, true, now, shown, rebase = false)
            assertTrue(shown > previous)
            previous = shown
        }
        for (now in 40L..1000L step 16L) {
            shown = clock.sample(1000L, true, now, shown, rebase = false)
            assertTrue(shown <= 1034L)
        }
        assertEquals(1034L, shown)
        val resumed = clock.sample(1016L, true, 1010L, shown, rebase = false)
        assertTrue(resumed in 1034L..1050L)
        assertEquals(520L, clock.sample(520L, true, 1020L, resumed, rebase = true))
    }
}
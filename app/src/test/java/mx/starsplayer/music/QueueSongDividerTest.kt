package mx.starsplayer.music

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueSongDividerTest {
    @Test fun separatorsOnlyAppearBetweenAdjacentTabletSongs() {
        for ((wide, portrait) in listOf(true to false, false to true)) {
            assertTrue(queueSongHasDivider(wide, portrait, 0, 2))
            assertTrue(queueSongHasDivider(wide, portrait, 1, 2))
            assertFalse(queueSongHasDivider(wide, portrait, 2, 2))
            assertFalse(queueSongHasDivider(wide, portrait, 0, 0))
            assertTrue(queueSongHasDivider(wide, portrait, 2, 2, followingGroup = true))
            assertTrue(queueSongHasDivider(wide, portrait, 0, 0, followingGroup = true))
        }
        assertFalse(queueSongHasDivider(false, false, 0, 2))
        assertFalse(queueSongHasDivider(false, false, 0, 0, followingGroup = true))
    }
}
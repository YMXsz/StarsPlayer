package mx.starsplayer.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerLyricControlIdleTest {
    private fun eligible(
        holds: LyricControlHolds = LyricControlHolds(),
        collapsed: Boolean = false,
        scrubbing: Boolean = false,
        browsing: Boolean = false,
        modal: Boolean = false,
        focused: Boolean = true,
    ) = lyricControlsMayAutoCollapse(collapsed, holds, scrubbing, browsing, modal, focused)

    @Test fun anyPressOrDragContinuesHoldingUntilReleasedEvenWithoutMovement() {
        val pointer = Any()
        val idle = LyricControlHolds()
        val held = idle.set(pointer, true)
        assertTrue(eligible(idle))
        assertFalse(eligible(held))
        assertEquals(held, held.set(pointer, true))
        val released = held.set(pointer, false)
        assertTrue(eligible(released))
        // A press/release between two flow emissions must still cancel an old timer.
        assertNotEquals(idle.revision, released.revision)
        assertEquals(idle.sources, released.sources)
    }

    @Test fun menuAndPointerHoldIndependentlyUntilBothAreFinished() {
        val pointer = Any()
        val menu = Any()
        val held = LyricControlHolds().set(pointer, true).set(menu, true)
        assertFalse(eligible(held.set(pointer, false)))
        assertFalse(eligible(held.set(menu, false)))
        assertTrue(eligible(held.set(pointer, false).set(menu, false)))
    }

    @Test fun existingScrubBrowseManualFoldAndWindowOrModalInteractionAllBlockTimeout() {
        assertFalse(eligible(scrubbing = true))
        assertFalse(eligible(browsing = true))
        assertFalse(eligible(modal = true))
        assertFalse(eligible(focused = false))
        assertFalse(eligible(collapsed = true))
        assertTrue(eligible())
    }
}

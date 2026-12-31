package mx.starsplayer.music

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.*
import org.junit.Test

class TabletSidebarNativeMotionTest {
    private val tabs = Rect(430f, 20f, 770f, 64f)
    private val sidebar = Rect(0f, 0f, 300f, 720f)

    private fun motion(): TabletSidebarMotion = TabletSidebarMotion(false).also {
        it.updateGeometry(tabs, sidebar, 1f)
    }
    private fun settle(motion: TabletSidebarMotion) {
        repeat(200) { motion.advance(1f / 60f) }
        assertFalse(motion.running)
    }

    @Test fun wideTabsStartHorizontalBeforeSidebarOpensAndInsetMoves() {
        val m = motion()
        m.retarget(true)
        assertEquals(0, m.phase)
        m.advance(1f / 60f)
        assertTrue(m.bounds.center.x < tabs.center.x)
        assertEquals(tabs.height, m.bounds.height, .01f)
        assertTrue(m.contentInsetProgress > 0f)
        assertEquals(0f, m.materialProgress, 0f)
        settle(m)
        assertEquals(sidebar, m.bounds)
        assertEquals(1f, m.contentInsetProgress, 0f)
    }
    @Test fun reverseStartsVerticalAndRestoresInsetOnlyAtTargetStage() {
        val m = motion()
        m.retarget(true); settle(m)
        m.retarget(false)
        m.advance(1f / 60f)
        assertEquals(0, m.phase)
        assertEquals(sidebar.width, m.bounds.width, .01f)
        assertTrue(m.bounds.height < sidebar.height)
        assertEquals(1f, m.contentInsetProgress, 0f)
        settle(m)
        assertEquals(tabs.left, m.bounds.left, .01f)
        assertEquals(tabs.bottom, m.bounds.bottom, .01f)
        assertEquals(0f, m.contentInsetProgress, 0f)
    }
    @Test fun interruptedSpringKeepsPresentationAndReducedMotionCompletes() {
        val m = motion()
        m.retarget(true); m.advance(.04f)
        val before = m.bounds
        m.retarget(false)
        assertEquals(before, m.bounds)
        m.advance(.016f, reduceMotion = true)
        assertFalse(m.running)
        assertEquals(tabs.left, m.bounds.left, .01f)
        assertEquals(0f, m.contentInsetProgress, 0f)
    }
}

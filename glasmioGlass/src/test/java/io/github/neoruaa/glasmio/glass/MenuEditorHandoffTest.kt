package io.github.neoruaa.glasmio.glass

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MenuEditorHandoffTest {
    @Test fun closesVisiblyBeforeReleasingTheEditorAnchor() {
        val source = Rect(1100f, 30f, 1250f, 84f)
        val target = Rect(900f, 90f, 1240f, 220f)
        fun run(handoff: Boolean): Int {
            val motion = LiquidMenuMorphMotion()
            motion.initialize(source, target, 34f, 1.5f)
            motion.retarget(true)
            motion.advanceBy(2f)
            assertFalse(motion.finishHandoffIfVisuallyLanded())
            motion.retarget(false)
            assertFalse(motion.finishHandoffIfVisuallyLanded())
            for (index in 1..240) {
                val settled = motion.advanceBy((if (handoff) 1.4f else 1f) / 60f)
                if (settled || (handoff && motion.finishHandoffIfVisuallyLanded())) {
                    val frame = motion.frame
                    val shell = frame.sourceLobe!!
                    assertEquals(source.left, shell.left, .01f)
                    assertEquals(source.top, shell.top, .01f)
                    assertEquals(source.right, shell.right, .01f)
                    assertEquals(source.bottom, shell.bottom, .01f)
                    assertEquals(0f, frame.contentProgress, .0001f)
                    assertEquals(1f, frame.sourceOpacity, .0001f)
                    return index
                }
            }
            throw AssertionError("Closing time did not converge")
        }
        val normal = run(false)
        val handoff = run(true)
        assertTrue("Dedicated handoff must not wait for the ordinary invisible tail", handoff < normal)
    }
}
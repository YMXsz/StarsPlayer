package io.github.neoruaa.glasmio.glass

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FixedMenuSourceLandingTest {
    @Test fun circleCannotShrinkBelowItsRestingDiameterAfterMenuArrival() {
        val source = Rect(96f, 1606f, 212f, 1722f)
        val target = Rect(96f, 1386f, 818f, 1722f)
        val motion = LiquidMenuMorphMotion().apply { fixedSourceLanding = true }
        motion.initialize(source, target, 34f, 3.5f)
        motion.retarget(true)
        motion.advanceBy(2f)
        motion.retarget(false)
        var arrived = false
        repeat(160) {
            motion.advanceBy(1f / 60f)
            val frame = motion.frame
            if (frame.bounds.width <= source.width && frame.bounds.height <= source.height) arrived = true
            if (arrived) {
                assertEquals(source.width, frame.sourceLobe!!.width, .01f)
                assertEquals(source.height, frame.sourceLobe!!.height, .01f)
                assertEquals(1f, frame.sourceZoom, .0001f)
            }
        }
        assertTrue(arrived)
    }
}

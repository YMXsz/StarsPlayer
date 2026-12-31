package mx.starsplayer.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RootReturnScrollTest {
    @Test fun flingVelocityTargetsTheDistanceRatherThanAFixedSpeed() {
        val distanceAtVelocity: (Float) -> Float = { it * it / 1000f }
        val near = rootReturnFlingVelocity(200f, distanceAtVelocity)
        val far = rootReturnFlingVelocity(4500f, distanceAtVelocity)
        assertEquals(200f, distanceAtVelocity(near), .01f)
        assertEquals(4500f, distanceAtVelocity(far), .01f)
        assertTrue(far > near)
        assertEquals(0f, rootReturnFlingVelocity(0f, distanceAtVelocity))
    }
}
package mx.starsplayer.music

import org.junit.Assert.*
import org.junit.Test

class LyricBoundaryReboundTest {
    @Test fun dampingKeepsOriginalMiuixCurveAndSymmetry() {
        val span = 1200f
        assertEquals(0f, lyricBoundaryDampedOffset(0f, span), .001f)
        assertEquals(350f, lyricBoundaryDampedOffset(600f, span), .001f)
        assertEquals(-350f, lyricBoundaryDampedOffset(-600f, span), .001f)
        assertEquals(400f, lyricBoundaryDampedOffset(2400f, span), .001f)
        assertEquals(0f, lyricBoundaryDampedOffset(100f, 0f), .001f)
    }

    @Test fun interruptingSpringResumesFromSameDampedPose() {
        for (raw in listOf(-1000f, -400f, -50f, 0f, 50f, 400f, 1000f)) {
            val pose = lyricBoundaryDampedOffset(raw, 1200f)
            val recovered = lyricBoundaryRawOffset(pose, 1200f)
            assertEquals(pose, lyricBoundaryDampedOffset(recovered, 1200f), .001f)
        }
    }

    @Test fun releaseKeepsOriginalVelocityAttenuation() {
        assertEquals(0f, lyricBoundaryReleaseVelocity(250f, 1800f), .001f)
        assertEquals(900f / 1.53333f, lyricBoundaryReleaseVelocity(0f, 900f), .001f)
        assertEquals(-1800f / 2.13333f / 1.53333f, lyricBoundaryReleaseVelocity(250f, -1800f), .001f)
    }
}

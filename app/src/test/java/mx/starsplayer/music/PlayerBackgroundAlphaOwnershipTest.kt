package mx.starsplayer.music

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerBackgroundAlphaOwnershipTest {
    @Test fun onlyAnOpaqueUnsampledNativeFrameOwnsTheFade() {
        for (bits in 0..15) {
            val visible = bits and 1 != 0
            val opaque = bits and 2 != 0
            val queue = bits and 4 != 0
            val annotation = bits and 8 != 0
            assertEquals(bits == 3, useFixedNativePlayerBackgroundAlpha(visible, opaque, queue, annotation))
        }
    }
}

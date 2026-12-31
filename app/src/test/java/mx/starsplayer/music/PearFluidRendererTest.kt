package mx.starsplayer.music
import org.junit.Assert.*
import org.junit.Test

class PearFluidRendererTest {
    @Test fun sameFieldHasSubtleOrdinaryAndStrongLyricCurvature() {
        assertEquals(0f, pearFluidWarpStrength(0f,.5f,1f),.001f)
        assertEquals(.055f, pearFluidWarpStrength(.5f,.5f,0f),.001f)
        assertEquals(.76f, pearFluidWarpStrength(.5f,.5f,1f),.001f)
        assertTrue(pearFluidWarpStrength(.04f,.5f,1f)<pearFluidWarpStrength(.12f,.5f,1f))
    }
    @Test fun perCoverBlurPreservesUniformColorAndSmoothsBoundary() {
        val c = 0xff634782.toInt()
        assertArrayEquals(IntArray(32*32){c},pearSoftArtwork(IntArray(32*32){c},32))
        val a=IntArray(32*32){if(it%32<16)0xffff0000.toInt() else 0xff0000ff.toInt()}
        val soft=pearSoftArtwork(a,32)
        assertEquals(a.size,soft.size)
        val mid=soft[16*32+16]
        assertTrue((mid ushr 16 and 255)>0)
        assertTrue((mid and 255)>0)
    }
}

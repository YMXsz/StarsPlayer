package mx.starsplayer.music

import org.junit.Assert.*
import org.junit.Test

class SharedFluidFieldTest {
    @org.junit.Test fun realAccentsMoveColorRegionsWithinOriginalTravelLimit() {
        org.junit.Assert.assertEquals(0f, sharedFluidPulseTravel(1f), 0f)
        org.junit.Assert.assertEquals(.0405f, sharedFluidPulseTravel(1.09f), .0001f)
        org.junit.Assert.assertEquals(.081f, sharedFluidPulseTravel(1.18f), .0001f)
        org.junit.Assert.assertEquals(.081f, sharedFluidPulseTravel(2f), .0001f)
    }

    @Test fun grayHighlightsAreNotRecoloredByWarmBase() {
        val base = 0xff975e43.toInt()
        val white = 0xffeeeeee.toInt()
        val player = sharedFluidMaterialColor(white, base, 0f)
        val lyric = sharedFluidMaterialColor(white, base, 1f)
        fun spread(c: Int) = (c ushr 16 and 255) - (c and 255)
        assertTrue(spread(player) > 30)
        assertTrue(spread(lyric) in 0..6)
    }

    @Test fun lyricsReleaseBothWarmAndCoolCoverRegions() {
        val base=0xff743b43.toInt()
        val warm = 0xffcf875b.toInt()
        val cool = 0xff838acb.toInt()
        fun contrast(amount: Float): Int {
            val a=sharedFluidMaterialColor(warm,base,amount)
            val b=sharedFluidMaterialColor(cool,base,amount)
            return kotlin.math.abs((a ushr 16 and 255)-(b ushr 16 and 255))+
                kotlin.math.abs((a and 255)-(b and 255))
        }
        assertTrue(contrast(1f) > contrast(0f)*2)
    }

    @Test fun twistHasSmoothLocalFalloff() {
        assertEquals(2f,fluidTwistAngle(0f,.6f,2f),.0001f)
        assertEquals(.5f,fluidTwistAngle(.3f,.6f,2f),.0001f)
        assertEquals(0f,fluidTwistAngle(.6f,.6f,2f),.0001f)
        assertEquals(0f,fluidTwistAngle(.9f,.6f,2f),.0001f)
        assertTrue(fluidTwistAngle(.59f,.6f,2f)<.001f)
    }
    @Test fun significantColorFamiliesOnly() {
        val base=0xffa64432.toInt()
        val pale=0xffe5e4e7.toInt()
        val dark=0xff29304c.toInt()
        val speck=0xff14eea4.toInt()
        val source=IntArray(1000) { when {
            it<500 -> base
            it<775 -> pale
            it<990 -> dark
            else -> speck
        } }
        val palette=sharedFluidPalette(source,base)
        assertEquals(base,palette.first())
        assertEquals(3,palette.size)
        assertTrue(pale in palette)
        assertTrue(dark in palette)
        assertFalse(speck in palette)
    }

    @Test fun regionWeightFallsSmoothlyWithDistance() {
        assertTrue(sharedFluidRegionWeight(0f,0f,true)>sharedFluidRegionWeight(0f,0f,false))
        assertTrue(sharedFluidRegionWeight(.2f,.2f,false)>sharedFluidRegionWeight(.4f,.4f,false))
    }
}
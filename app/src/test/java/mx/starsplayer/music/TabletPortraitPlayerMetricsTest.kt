package mx.starsplayer.music

import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.junit.Assert.*
import org.junit.Test

class TabletPortraitPlayerMetricsTest {
    @Test fun portraitTabletUsesReadableMeasuredControls() {
        val layout = TabletPortraitLayout(960.dp, 1707.dp, 24.dp, 42.dp)
        val m = layout.metrics
        assertEquals(24.sp, m.titleFont)
        assertEquals(20.sp, m.artistFont)
        assertEquals(56.dp, m.skipSize)
        assertEquals(64.dp, m.playSize)
        assertEquals(30.dp, m.toolIcon)
        assertEquals(56.dp, m.toolTouch)
        assertTrue(m.seekTouch > 20.dp)
        assertTrue(m.volumeTouch > 40.dp)
    }

    @Test fun resizedPortraitWindowsReserveActualControlTouchHeights() {
        for ((width, height) in listOf(600.dp to 600.dp, 768.dp to 1024.dp,
            960.dp to 1707.dp, 1200.dp to 1920.dp)) {
            val layout = TabletPortraitLayout(width, height, 24.dp, 42.dp)
            val m = layout.metrics
            assertTrue(layout.coverTop + layout.coverSize + 12.dp <= layout.titleTop)
            assertTrue(layout.titleTop + m.metadataHeight < layout.seekTop)
            assertTrue(layout.seekTop + m.seekTouch + m.progressLabelHeight < layout.transportTop)
            assertTrue(layout.transportTop + m.transportHeight < layout.volumeTop)
            assertTrue(layout.volumeTop + m.volumeTouch < layout.toolsTop)
            assertTrue(layout.toolsTop + m.toolTouch <= height - 42.dp)
            assertTrue(m.transportGroupWidth <= layout.laneWidth)
            assertTrue(m.playSize <= m.transportHeight)
            assertTrue(m.toolIcon <= m.toolFace)
            assertTrue(m.toolFace <= m.toolTouch)
        }
        val compact = TabletPortraitLayout(600.dp, 600.dp, 24.dp, 42.dp).metrics
        assertEquals(1f, compact.scale, .001f)
    }

    @Test fun ordinaryCoverIsHeightLimitedAndControlsUsePortraitSafeLane() {
        for ((w, h) in listOf(835.dp to 1194.dp, 1032.dp to 1376.dp, 600.dp to 600.dp, 960.dp to 1707.dp)) {
            val layout = TabletPortraitLayout(w,h,45.dp,24.dp)
            val g = layout.ordinaryArtworkLane
            val m = layout.metrics
            assertTrue(g.playingSize <= layout.laneWidth)
            assertTrue(g.playingSize <= layout.laneWidth)
            assertTrue(g.width >= m.transportGroupWidth)
            assertEquals((g.playingTop - layout.sheetHandleTop - 4.dp).value,
                (g.titleTop - g.playingTop - g.playingSize).value, .01f)
            assertEquals((g.pausedTop - layout.sheetHandleTop - 4.dp).value,
                (g.titleTop - g.pausedTop - g.pausedSize).value, .01f)
            assertTrue(g.playingTop + g.playingSize + 12.dp <= g.titleTop)
            assertTrue(g.titleTop + m.metadataHeight <= g.seekTop)
            assertTrue(g.seekTop + m.seekTouch + m.progressLabelHeight <= layout.transportTop)
            if (w >= 835.dp && h >= 1194.dp) assertTrue(g.titleTop - g.playingTop - g.playingSize >= 20.dp)
            assertEquals(g.playingSize.value * .75f, g.size(1f).value, .01f)
            assertEquals((g.playingTop + g.playingSize * .125f).value, g.top(1f).value, .01f)
            assertTrue(g.titleTop >= layout.titleTop)
            assertTrue(g.seekTop >= layout.seekTop)
            assertEquals(tabletTransportReadoutGap(w).value,
                (layout.transportTop - g.seekTop - m.seekTouch - m.progressLabelHeight).value, .01f)
            assertEquals(maxOf(g.playingSize, minOf(m.transportGroupWidth, layout.laneWidth)), g.width)
            if (g.playingSize >= m.transportGroupWidth) assertEquals(g.playingSize, g.width)
        }
    }

    @Test fun ordinaryPortraitArtworkStaysInsideLaneDuringSpringAndRapidReversal() {
        for ((w, h) in listOf(835.dp to 1194.dp, 1032.dp to 1376.dp,
            600.dp to 600.dp, 960.dp to 1707.dp)) {
            val g = TabletPortraitLayout(w, h, 45.dp, 24.dp).ordinaryArtworkLane
            val minimumGap = minOf(12.dp, g.titleTop - g.playingTop - g.playingSize)
            assertTrue(minimumGap > 0.dp)
            val center = g.playingTop + g.playingSize / 2
            // Includes extreme spring velocities and interrupted/reversed
            // trajectories; the normal spring remains visibly underdamped.
            for (step in -100..200) {
                val f = step / 100f
                assertTrue(g.size(f).value <= g.maximumArtworkSize.value + .001f)
                assertEquals(center.value, (g.top(f) + g.size(f) / 2).value, .001f)
                assertTrue(g.top(f).value + g.size(f).value <=
                    (g.titleTop - minimumGap).value + .001f)
            }
            assertEquals(g.playingSize, g.size(0f))
            assertEquals(g.playingTop, g.top(0f))
            if (w >= 835.dp && h >= 1194.dp) assertTrue(g.size(-.06f) > g.playingSize)
            assertEquals(g.size(1f), g.size(1.15f))
            assertEquals(g.top(1f), g.top(1.15f))
        }
    }

    @Test fun squareArtworkUsesExistingPhoneMotionAndSpecialArtworkDoesNot() {
        val tablet = TabletPortraitLayout(960.dp, 1707.dp, 24.dp, 42.dp)
        assertTrue(tabletPortraitUsesOrdinaryArtworkMotion(1f, false))
        assertFalse(tabletPortraitUsesOrdinaryArtworkMotion(.75f, false))
        assertFalse(tabletPortraitUsesOrdinaryArtworkMotion(1f, true))
        val artwork = portraitPlayerArtwork(960.dp, tablet.coverSize)
        assertEquals(tablet.coverSize.value, artwork.coverSize(0f).value, .01f)
        assertEquals(tablet.coverSize.value * .75f, artwork.coverSize(1f).value, .01f)
    }
}
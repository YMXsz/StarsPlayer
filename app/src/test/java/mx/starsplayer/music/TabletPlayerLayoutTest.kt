package mx.starsplayer.music

import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Test

class TabletPlayerLayoutTest {
    @Test fun measuredWindowSelectsOnlyWideTabletPlayer() {
        assertFalse(isTabletPlayerWindow(800.dp, 360.dp))
        assertFalse(isTabletPlayerWindow(800.dp, 599.dp))
        assertFalse(isTabletPlayerWindow(1000.dp, 1600.dp))
        assertTrue(isTabletPlayerWindow(1024.dp, 600.dp))
        assertTrue(isTabletPlayerWindow(1600.dp, 1000.dp))
        // A resizable desktop window may still have the handset's old
        // smallestScreenWidthDp; the measured window must win.
        assertFalse(measuredPhoneLandscape(1600.dp, 1000.dp, 360, true))
        assertTrue(measuredPhoneLandscape(1000.dp, 500.dp, 800, false))
        assertFalse(measuredPhoneLandscape(1000.dp, 1000.dp, 360, true))
    }

    @Test fun landscapeSheetHandleStaysAtActualSafeViewportTopCenter() {
        val width = 1376.dp
        val height = 1032.dp
        val status = 24.dp
        for ((left, right) in listOf(0.dp to 0.dp, 61.dp to 0.dp, 0.dp to 61.dp, 10.dp to 20.dp)) {
            val g = TabletSongLayout(width, height, left, right, status, 24.dp)
            val expected = (left - right) / 2
            assertEquals(expected.value, g.sheetHandleCenterOffset.value, .001f)
            assertEquals(status + 20.dp, g.sheetHandleTop)
            assertEquals(status, g.sheetHandleTouchTop)
            assertEquals(((g.volumeTop + 20.dp + height - 24.dp) / 2).value, (g.toolsTop + TabletPlayerToolTouch / 2).value, .01f)
            assertEquals(TabletPlayerOuterMargin, g.columnLeft(1f) - left)
            assertEquals(TabletPlayerOuterMargin, width - right - g.toolLaneRight)
            // Changing song-column pose or full-bleed geometry cannot move sheet chrome.
            for (pose in listOf(0f, .25f, .5f, 1f)) {
                g.columnLeft(pose)
                g.editorialFrame(1f, staticManual = true).left(pose)
                assertEquals(expected, g.sheetHandleCenterOffset)
                assertEquals(status + 20.dp, g.sheetHandleTop)
            }
        }
    }
    @Test fun coverAndTransportShareTheColumnWhileDetailMovesIndependently() {
        for ((w, h) in listOf(1024.dp to 600.dp, 1280.dp to 800.dp, 1600.dp to 1000.dp)) {
            val g = TabletSongLayout(w, h, 12.dp, 20.dp, 24.dp, 24.dp)
            val safeCenter = (12.dp + w - 20.dp) / 2
            assertEquals(safeCenter.value, (g.columnLeft(0f) + g.songWidth / 2).value, .01f)
            assertTrue(g.columnLeft(0f) > g.columnLeft(1f))
            assertEquals((g.columnLeft(0f).value + g.columnLeft(1f).value)/2, g.columnLeft(.5f).value, .01f)
            assertTrue(g.columnLeft(1f) >= 12.dp)
            assertTrue(g.columnLeft(1f) + g.songWidth < g.detailLeft)
            assertTrue(g.detailLeft + g.detailWidth <= w - 20.dp)
            assertEquals((w - 20.dp).value, (g.detailLeft + g.detailViewportWidth).value, .001f)
            assertEquals(g.detailRightInset, g.detailViewportWidth - g.detailWidth)
            assertTrue(g.coverTop + g.coverSize < g.titleTop)
            assertTrue(g.titleTop + 40.dp < g.seekTop)
            assertTrue(g.seekTop + 40.dp < g.transportTop)
            assertTrue(g.transportTop + g.transportHeight < g.volumeTop)
            assertTrue(g.volumeTop + 40.dp <= g.toolsTop)
            assertTrue(g.toolsTop + 48.dp <= h - 24.dp)
            assertTrue(g.lyricTop < g.lyricTop + g.lyricCenter)
            assertTrue(g.lyricTop + g.lyricCenter < g.lyricBottom)
            assertEquals(g.coverTop, g.lyricTop)
            assertEquals(g.detailTop, g.lyricTop)
            assertEquals(g.coverTop, g.annotationTop)
            assertEquals(g.lyricTop, g.annotationTop)
            assertEquals((g.coverTop + g.coverSize / 2).value, (g.lyricTop + g.lyricCenter).value, .01f)
            assertEquals(g.detailBottom, g.lyricBottom)
            val editorial = g.editorialFrame(.75f)
            assertEquals(editorial.width.value / .75f, editorial.height.value, .01f)
            assertEquals(g.centredLeft(editorial.width, 1f), editorial.splitLeft)
            assertTrue(editorial.visibleHeight <= editorial.height)
            assertTrue(editorial.top + editorial.visibleHeight <= g.titleTop)
            assertEquals((editorial.centeredLeft.value + editorial.splitLeft.value) / 2, editorial.left(.5f).value, .01f)
            assertTrue(editorial.geometry().blendStart < editorial.geometry().blendEnd)
            val square = g.editorialFrame(1f)
            val wide = g.editorialFrame(1.6f)
            assertEquals(g.coverSize, square.width)
            assertEquals(square.width, square.height)
            assertEquals(square, wide)
        }
    }

    @Test fun ordinaryLandscapeCoverScalesOnlyWithinFixedArtworkSlot() {
        for ((w, h) in listOf(1194.dp to 834.dp, 1376.dp to 1032.dp,
            1024.dp to 600.dp, 1600.dp to 1000.dp)) {
            val g = TabletSongLayout(w, h, 61.dp, 0.dp, 42.dp, 24.dp)
            for (pane in listOf(0f, .25f, .5f, 1f)) {
                val center = g.artworkLeft(pane) + g.coverSize / 2
                for (step in -100..200) {
                    val scale = g.ordinaryArtworkScale(step / 100f)
                    val size = g.coverSize * scale
                    val top = g.coverTop + (g.coverSize - size) / 2
                    assertTrue(scale in .75f..1.0251f)
                    assertEquals(center.value, (g.artworkLeft(pane, size) + size / 2).value, .001f)
                    assertEquals((g.coverTop + g.coverSize / 2).value, (top + size / 2).value, .001f)
                    assertTrue(g.artworkLeft(pane, size).value >= 61f + 8f - .001f)
                    assertTrue(top.value + size.value <= (g.titleTop - 6.dp).value + .001f)
                }
            }
            assertEquals(1f, g.ordinaryArtworkScale(0f), .001f)
            assertTrue(g.ordinaryArtworkScale(-.06f) > 1f)
            assertEquals(.75f, g.ordinaryArtworkScale(1.15f), .001f)
        }
    }

    @Test fun sharedBottomFadeEndsAtSelectedShortcutFace() {
        for ((width, height) in listOf(1194.dp to 834.dp, 1376.dp to 1032.dp, 1600.dp to 900.dp)) {
            val g = TabletSongLayout(width, height, 61.dp, 0.dp, 42.dp, 24.dp)
            assertTrue(g.detailBottom <= height - 24.dp)
            assertEquals(g.detailBottom, g.lyricBottom)
            assertEquals(g.toolsTop + TabletPlayerToolTouch / 2, g.detailBottom)
            assertEquals(g.detailBottom - g.panelFadeStart, TabletPlayerPanelBottomFade)
            assertEquals(50.dp, TabletPlayerPanelBottomFade)
            assertTrue(g.panelFadeStart < g.detailBottom)
        }
    }

    @Test fun scrollbarEndsAtToolsWithoutChangingContentFade() {
        for ((width, height) in listOf(1194.dp to 834.dp, 1376.dp to 1032.dp, 1600.dp to 900.dp)) {
            val g = TabletSongLayout(width, height, 61.dp, 0.dp, 42.dp, 24.dp)
            assertEquals(g.detailBottom, g.scrollbarBottom)
            assertEquals(0.dp, g.detailBottom - g.scrollbarBottom)
            assertEquals(50.dp, g.detailBottom - g.panelFadeStart)
            assertEquals(g.detailBottom, g.lyricBottom)
            assertTrue(g.scrollbarBottom > g.detailTop)
        }
    }

    @Test fun bottomToolsUseFixedSplitForegroundEdgesRegardlessOfArtworkPose() {
        for ((w, h) in listOf(1024.dp to 600.dp, 1280.dp to 800.dp,
            1376.dp to 1032.dp, 1707.dp to 960.dp)) {
            val g = TabletSongLayout(w, h, 12.dp, 20.dp, 24.dp, 24.dp)
            val left = g.columnLeft(1f)
            val right = g.detailLeft + g.detailWidth - g.detailInset
            val expectedLeft = (left - (48.dp - mediaOutputVisualWidth(OutputGlyph.Local, false)) / 2).coerceAtLeast(12.dp)
            val expectedRight = (right + PlayerPanelShortcutFace / 2 + (48.dp - PlayerPanelShortcutFace) / 2).coerceAtMost(w - 20.dp)
            assertEquals(expectedLeft.value, g.toolLeft.value, .001f)
            assertEquals(expectedRight.value, g.toolRight.value, .001f)
            assertEquals((PlayerPanelShortcutFace / 2).value, (g.toolRight - (48.dp - PlayerPanelShortcutFace) / 2 - right).value, .001f)
            assertEquals(expectedRight.value, (g.toolLeft + g.toolWidth).value, .001f)
            assertTrue(g.toolLeft >= 12.dp)
            assertTrue(g.toolRight <= w - 20.dp)
            assertEquals((w - 20.dp - PlayerPanelShortcutFace / 2).value, (g.detailLeft + g.detailWidth).value, .001f)
            assertEquals(right.value, (g.toolRight - 48.dp / 2).value, .001f)
            assertTrue(g.toolWidth >= 48.dp * 3 + 8.dp)
            assertTrue(g.columnLeft(0f) > g.toolLeft)
            val staticFull = g.editorialFrame(1f, staticManual = true)
            // Full-bleed and interpolated cover poses do not re-anchor the tools.
            for (pose in listOf(0f, .25f, .5f, 1f)) {
                staticFull.left(pose)
                g.columnLeft(pose)
                assertEquals(expectedLeft.value, g.toolLeft.value, .001f)
                assertEquals(expectedRight.value, g.toolRight.value, .001f)
            assertEquals((PlayerPanelShortcutFace / 2).value, (g.toolRight - (48.dp - PlayerPanelShortcutFace) / 2 - right).value, .001f)
            }
        }
    }

    @Test fun portraitToolsAlignVisibleTransportEdgesOnPhoneAndTablet() {
        for (width in listOf(320.dp, 360.dp, 412.dp, 500.dp)) {
            for (idle in listOf(false, true)) {
                val outer = portraitTransportOuterWeight(idle)
                val unit = width / (3f + outer * 2)
                for (index in 0..2) {
                    val skip = if (idle) 34.dp else 44.dp
                    val tool = if (idle) 20.dp else 22.dp
                    val adjustment = (skip * .875f - tool * .88f) / 2
                    val expected = unit * (outer + .5f + index) + adjustment * (index - 1)
                    assertEquals(expected.value,
                        portraitTransportToolCenter(width, index, idle).value, .001f)
                }
            }
        }
        for ((width, height) in listOf(600.dp to 960.dp, 1032.dp to 1376.dp, 900.dp to 1200.dp)) {
            val metrics = TabletPortraitPlayerMetrics(width, height)
            val lane = width - 200.dp
            val start = (lane - metrics.transportGroupWidth) / 2
            val prev = start + metrics.modeSlot + metrics.transportGap + metrics.skipSlot / 2
            val play = prev + metrics.skipSlot / 2 + metrics.transportGap + metrics.playSlot / 2
            val next = play + metrics.playSlot / 2 + metrics.transportGap + metrics.skipSlot / 2
            for ((index, expected) in listOf(prev, play, next).withIndex()) {
                for (idle in listOf(false, true)) {
                    val skip = if (idle) 34.dp else metrics.skipSize
                    val adjustment = (skip * .875f - metrics.toolIcon * .88f) / 2
                    assertEquals((expected + adjustment * (index - 1)).value,
                        portraitTransportToolCenter(lane, index, idle, metrics).value, .001f)
                }
            }
        }
    }

    @Test fun horizontalTabletOuterForegroundMarginsAndAdaptiveColumnGap() {
        for ((w, h) in listOf(1194.dp to 834.dp, 1376.dp to 1032.dp, 1024.dp to 600.dp)) {
            for ((safeLeft, safeRight) in listOf(0.dp to 0.dp, 61.dp to 0.dp, 0.dp to 84.dp)) {
                val g = TabletSongLayout(w, h, safeLeft, safeRight, 24.dp, 24.dp)
                val outputEdge = g.toolLeft + (48.dp - mediaOutputVisualWidth(OutputGlyph.Local, false)) / 2
                val queueFaceEdge = g.toolRight - (48.dp - PlayerPanelShortcutFace) / 2
                assertEquals(50.dp, g.columnLeft(1f) - safeLeft)
                assertEquals(50.dp, outputEdge - safeLeft)
                assertEquals(50.dp, w - safeRight - queueFaceEdge)
                assertEquals((g.toolRight - TabletPlayerToolTouch / 2).value, (g.annotationLeft + PlayerLyricsAnnotationFace / 2).value, .001f)
                assertEquals(g.coverTop, g.annotationTop)
                assertEquals(maxOf(4.dp, (w - safeLeft - safeRight) * .06f - 50.dp).value,
                    (g.detailLeft - (g.columnLeft(1f) + g.songWidth)).value, .001f)
                assertEquals(17.dp, g.detailRightInset)
                assertEquals(50.dp + 17.dp, w - safeRight - (g.detailLeft + g.detailWidth - g.detailInset))
                assertEquals((safeLeft + w - safeRight).value / 2,
                    (g.columnLeft(0f) + g.songWidth / 2).value, .001f)
            }
        }
    }

    @Test fun squareFillsUsableSongPaneAndControlsRemainCloseToFooter() {
        for ((width, height) in listOf(1376.dp to 1032.dp, 1024.dp to 600.dp, 1707.dp to 960.dp)) {
            val left = 61.333f.dp
            val g = TabletSongLayout(width, height, left, 0.dp, 44.dp, 27.dp)
            val available = width - left
            assertEquals(50f, (g.columnLeft(1f) - left).value, .01f)
            assertTrue(g.coverSize <= g.songWidth)
            assertTrue(g.coverTop - g.sheetHandleTop - 4.dp >= 18.dp)
            assertEquals(0f, (g.detailTop - g.coverTop).value, .001f)
            assertEquals(14.dp, TabletPlayerQueueHeaderLead)
            val reserved = height - 27.dp - 40.dp - (TabletPlayerToolTouch + PlayerPanelShortcutFace) / 2
            assertEquals((8.dp + (g.coverTop - g.sheetHandleTop - 22.dp) * 2).value, (reserved - g.volumeTop - 40.dp).value, .02f)
            assertEquals(((g.volumeTop + 20.dp + height - 27.dp) / 2).value, (g.toolsTop + TabletPlayerToolTouch / 2).value, .01f)
        }
        val tall = TabletSongLayout(1376.dp, 1032.dp, 61.333f.dp, 0.dp, 44.dp, 27.dp)
        assertEquals(tall.artworkLeft(1f), tall.columnLeft(1f))
    }
    @Test fun adaptiveListeningLaneTakesOnlyNeededWidthAndLeavesRemainderForDetail() {
        val short = TabletSongLayout(1194.dp, 834.dp, 53.333f.dp, 0.dp, 42.dp, 24.dp)
        val tall = TabletSongLayout(1376.dp, 1032.dp, 61.333f.dp, 0.dp, 42.dp, 24.dp)
        val wider = TabletSongLayout(1707.dp, 834.dp, 53.333f.dp, 0.dp, 42.dp, 24.dp)
        assertTrue(wider.coverSize >= short.coverSize)
        assertTrue(wider.songWidth >= short.songWidth)
        assertTrue(wider.coverSize <= 480.dp)
        assertTrue(wider.detailWidth > short.detailWidth)
        assertTrue(tall.coverSize > short.coverSize)
        assertTrue(short.coverSize >= 420.dp)
        assertEquals(52.dp, short.transportHeight)
        assertEquals(64.dp, tall.transportHeight)
        assertEquals(48f, (short.seekTop - short.titleTop - (short.transportTop - short.seekTop - 42.dp)).value, .01f)
        assertTrue(short.transportTop - short.seekTop >= 42.dp)
        assertEquals(((1376.dp - 61.333f.dp) * .43f - 50.dp).value, tall.coverSize.value, .01f)
        assertTrue(tall.detailWidth > short.detailWidth)
        for ((g, left) in listOf(short to 53.333f.dp, wider to 53.333f.dp, tall to 61.333f.dp)) {
            assertEquals(50f, (g.artworkLeft(1f) - left).value, .01f)
            assertTrue(g.split - left >= g.songWidth + 50.dp)
            assertEquals(g.columnLeft(1f), g.artworkLeft(1f))
            assertTrue(g.detailWidth >= 320.dp)
            assertTrue(g.editorialFrame(.75f).splitLeft + g.editorialFrame(.75f).width <= g.detailLeft)
        }
        val compact = TabletSongLayout(660.dp, 600.dp, 0.dp, 0.dp, 24.dp, 24.dp)
        assertTrue(compact.songWidth >= 240.dp)
        assertTrue(compact.coverSize <= compact.songWidth)
        assertTrue(compact.artworkLeft(1f) >= compact.columnLeft(1f))
        assertTrue(compact.detailLeft > compact.columnLeft(1f) + compact.songWidth)
    }
    @Test fun centerGutterNarrowsWholeSongColumnAndCapsControlSpacing() {
        for ((width, height) in listOf(1376.dp to 1032.dp, 1200.dp to 900.dp, 1024.dp to 768.dp)) {
            val g = TabletSongLayout(width, height, 0.dp, 0.dp, 24.dp, 0.dp)
            val visibleEnd = g.columnLeft(1f) + g.songWidth
            val visibleDetailStart = g.detailLeft + g.detailInset
            assertEquals(g.coverSize, g.songWidth)
            assertEquals(g.columnLeft(1f), g.artworkLeft(1f))
            assertTrue(width / 2 - visibleEnd >= width * .07f - .01.dp)
            assertTrue(visibleDetailStart <= width / 2 + .01.dp)
            assertEquals(maxOf(54.dp, width * .06f).value, (visibleDetailStart - visibleEnd).value, .01f)
            assertTrue(g.titleTop - (g.coverTop + g.coverSize) >= 12.dp)
            assertTrue(g.seekTop - g.titleTop <= 68.dp)
            assertTrue(g.transportTop - g.seekTop <= 66.dp)
            assertTrue(g.volumeTop - g.transportTop - g.transportHeight <= 16.dp)
            assertTrue(g.volumeTop + 40.dp <= g.toolsTop)
            val reserved = height - 40.dp - (TabletPlayerToolTouch + PlayerPanelShortcutFace) / 2
            assertEquals((8.dp + (g.coverTop - g.sheetHandleTop - 22.dp) * 2).value, (reserved - g.volumeTop - 40.dp).value, .02f)
            assertEquals(((g.volumeTop + 20.dp + height) / 2).value, (g.toolsTop + TabletPlayerToolTouch / 2).value, .01f)
        }
    }

    @Test fun sixPercentDetailGutterKeepsTheEstablishedListeningLane() {
        val width = 1376.dp
        val g = TabletSongLayout(width, 1032.dp, 0.dp, 0.dp, 24.dp, 20.dp)
        assertEquals((width * .43f - 50.dp).value, g.songWidth.value, .01f)
        assertEquals(g.songWidth, g.coverSize)
        assertEquals((width * .06f).value,
            (g.detailLeft + g.detailInset - g.columnLeft(1f) - g.songWidth).value, .01f)
        assertEquals((width * .49f).value, (g.detailLeft + g.detailInset).value, .01f)
    }

    @Test fun squareManualArtworkFillsListeningPaneWithoutChangingControls() {
        val w = 1707.dp
        val g = TabletSongLayout(w, 960.dp, 0.dp, 0.dp, 24.dp, 24.dp)
        val frame = g.editorialFrame(1f, staticManual = true)
        assertTrue(frame.staticFullBleed)
        assertEquals(g.split.value, frame.width.value, .01f)
        assertTrue(frame.width > g.coverSize)
        assertEquals(frame.width, frame.height)
        assertEquals(0.dp, frame.top)
        assertEquals(0.dp, frame.splitLeft)
        assertEquals(w.value / 2, (frame.centeredLeft + frame.centeredWidth / 2).value, .01f)
        assertTrue(frame.centeredWidth > frame.width)
        assertEquals(frame.centeredWidth, frame.centeredHeight)
        assertEquals((frame.centeredWidth + frame.width).value / 2, frame.widthAt(.5f).value, .01f)
        assertEquals(frame.centeredLeft.value / 2, frame.left(.5f).value, .01f)
        assertEquals(minOf(g.titleTop, frame.height), frame.visibleHeight)
        assertFalse(g.editorialFrame(.75f, staticManual = true).staticFullBleed)
        assertFalse(g.editorialFrame(1f).staticFullBleed)
    }

    @Test fun staticFullBleedGrowsInBothTabletSizesWithoutMovingControls() {
        for ((w, h) in listOf(1194.dp to 834.dp, 1376.dp to 1032.dp)) {
            val g = TabletSongLayout(w, h, 61.dp, 0.dp, 24.dp, 24.dp)
            val f = g.editorialFrame(1f, staticManual = true)
            assertTrue(f.widthAt(0f) > f.widthAt(1f))
            assertTrue(f.widthAt(0f) > (g.split - 61.dp) * 1.10f)
            for (pose in listOf(0f, .25f, .5f, .75f, 1f)) {
                val art = f.geometry(pose)
                assertEquals(art.imageWidth, art.imageHeight, .001f)
                assertTrue(f.left(pose) >= 0.dp)
                assertTrue(f.left(pose) + f.widthAt(pose) <= w)
                assertTrue(art.blendStart < art.blendEnd)
                assertTrue(art.blendEnd <= art.imageHeight)
                assertTrue(art.blendEnd <= (g.titleTop + f.widthAt(pose) * .035f).value + .01f)
                assertEquals(g.coverTop, g.detailTop)
                assertTrue(g.coverTop + g.coverSize < g.titleTop)
            }
        }
    }

    @Test fun portraitFooterPreservesReferencePhoneAndUsesResponsiveVolumeBaseline() {
        // Physical 1260x2800 at 560dpi, measured 18dp gesture inset,
        // volume-track centre 693dp and shortcut centre 738dp.
        val reference = portraitBottomToolsTop(800.dp, 18.dp, 48.dp, 673.dp, 40.dp, 714.dp)
        assertEquals(714.dp, reference)
        for ((height, nav, volumeTop) in listOf(Triple(880.dp, 24.dp, 660.dp),
            Triple(1000.dp, 32.dp, 710.dp), Triple(940.dp, 0.dp, 690.dp))) {
            val originalTop = volumeTop + 41.dp
            val footerTop = portraitBottomToolsTop(height, nav, 48.dp, volumeTop, 40.dp, originalTop)
            assertEquals(((volumeTop + 20.dp + height - nav) / 2).value,
                (footerTop + 24.dp).value, .001f)
            assertTrue(footerTop >= volumeTop + 40.dp)
            assertTrue(footerTop + 48.dp <= height - nav)
        }
    }

    @Test fun portraitTabletChangesOnlyFooterAndKeepsOriginalVolumeAndTransportAnchors() {
        for ((width, height) in listOf(768.dp to 1024.dp, 1032.dp to 1376.dp, 1200.dp to 1920.dp)) {
            val status = 24.dp
            val nav = 27.dp
            val g = TabletPortraitLayout(width, height, status, nav)
            val band = height - status - nav
            val m = g.metrics
            val originalFooterTop = height - nav - maxOf(m.toolTouch, (band * .045f).coerceIn(48.dp, 76.dp))
            val originalVolumeTop = originalFooterTop - maxOf(m.volumeTouch + 6.dp, (band * .055f).coerceIn(46.dp, 104.dp))
            val reserved = height - nav - 40.dp - (m.toolTouch + m.toolFace) / 2
            val expectedVolumeTop = minOf(originalVolumeTop, reserved - m.volumeTouch - 1.dp)
            val originalTransportTop = expectedVolumeTop - maxOf(m.transportHeight + 6.dp, (band * .082f).coerceIn(70.dp, 140.dp))
            val originalSeekTop = originalTransportTop - maxOf(m.seekTouch + m.progressLabelHeight + 24.dp, (band * .077f).coerceIn(60.dp, 132.dp))
            assertEquals(expectedVolumeTop, g.volumeTop)
            assertEquals(originalTransportTop, g.transportTop)
            assertEquals(originalSeekTop, g.seekTop)
            val desiredCenter = (expectedVolumeTop + m.volumeTouch / 2 + height - nav) / 2
            val boundedTop = desiredCenter - m.toolTouch / 2
            assertEquals(boundedTop.value, g.toolsTop.value, .001f)
            assertEquals(status + 20.dp, g.sheetHandleTop)
            assertTrue(g.volumeTop + m.volumeTouch <= g.toolsTop)
        }
    }

    @Test fun portraitTabletKeepsASafeCenteredContentLaneAndBottomTools() {
        // The user's actual 1440x2560/240dpi setup corresponds to 960x1707dp.
        for ((width, height) in listOf(600.dp to 600.dp, 768.dp to 1024.dp,
            960.dp to 1707.dp, 1000.dp to 1600.dp, 1200.dp to 1920.dp)) {
            val g = TabletPortraitLayout(width, height, 24.dp, 42.dp)
            assertEquals(width.value - 200f, g.laneWidth.value, .01f)
            assertTrue(g.coverSize <= g.laneWidth)
            assertEquals((g.coverTop - g.sheetHandleTop - 4.dp).value, (g.titleTop - g.coverTop - g.coverSize).value, .01f)
            assertTrue(g.coverTop + g.coverSize + 12.dp <= g.titleTop)
            assertTrue(g.titleTop + 44.dp < g.seekTop)
            assertTrue(g.seekTop + 40.dp < g.transportTop)
            assertTrue(g.transportTop + 64.dp < g.volumeTop)
            assertTrue(g.volumeTop + 40.dp <= g.toolsTop)
            assertTrue(g.toolsTop + 48.dp <= height - 42.dp)
        }
        val userTablet = TabletPortraitLayout(960.dp, 1707.dp, 24.dp, 42.dp)
        assertTrue(userTablet.coverSize > 700.dp)
        assertTrue(userTablet.titleTop > 1707.dp * .62f)
        assertTrue(userTablet.titleTop < 1707.dp * .70f)
        assertEquals(720.dp, tabletChromeWidth(1600.dp))
        assertEquals(552.dp, tabletChromeWidth(600.dp))
    }

    @Test fun independentLyricViewportUsesItsOwnZeroTranslationAndLargeArtworkStaysBounded() {
        val g = TabletSongLayout(1600.dp, 1000.dp, 0.dp, 0.dp, 24.dp, 63.dp)
        val height = (g.lyricBottom - g.lyricTop).value
        assertEquals(height, playerLyricVisiblePanelHeight(height, height, 0f, 1f), .01f)
        assertTrue(playerLyricVisiblePanelHeight(height, height, g.titleTop.value, 1f) < height)
        assertTrue(albumDetailCoverSize(1600.dp, 1000.dp, true) > 188.dp)
        assertTrue(albumDetailCoverSize(1600.dp, 1000.dp, true) <= 320.dp)
        assertTrue(playlistDetailCoverSize(1600.dp, 1000.dp, true) > 94.dp)
        assertTrue(playlistDetailCoverSize(1600.dp, 1000.dp, true) <= 280.dp)
    }

    @Test fun widerCollectionsUseMoreColumnsRatherThanStretchingTheirCovers() {
        val narrow = tabletAlbumTiles(600.dp, 0.dp)
        val wide = tabletAlbumTiles(1280.dp, 0.dp)
        assertTrue(narrow.columns >= 3)
        assertTrue(wide.columns > narrow.columns)
        val gutter = tabletContentGutter(1280.dp, 18.dp, 0.dp)
        assertEquals(1280f, (wide.artwork * wide.columns + LandscapeAlbumCardGap * (wide.columns - 1) + gutter * 2).value, .01f)
    }
    @Test fun wideMiniKeepsTransportAndToolbarClearOfTrack() {
        for (width in listOf(460.dp, 552.dp, 720.dp)) {
            val g = TabletMiniGeometry(width)
            assertEquals(width >= 546.dp, g.modes)
            assertTrue(g.coverStart > 12.dp + g.transport * g.transportCount)
            assertTrue(g.coverStart + g.cover + 8.dp + g.tool * g.toolCount + 20.dp <= width)
            assertTrue(g.transport >= 33.dp)
            assertTrue(g.tool >= 36.dp)
        }
    }
    @Test fun narrowSidebarMiniKeepsOnlyTransportArtworkAndMore() {
        val g = TabletMiniGeometry(tabletMiniWidth(640.dp))
        assertFalse(g.modes)
        assertFalse(g.detailTools)
        assertEquals(3, g.transportCount)
        assertEquals(1, g.toolCount)
        assertTrue(g.coverStart + g.cover + 8.dp + g.tool + 20.dp <= tabletMiniWidth(640.dp))
    }
    @Test fun sidebarMiniShrinksShellAndOptionalControlsContinuouslyAndReversibly() {
        var p = 0f
        val mini = TabletMiniGeometry(720.dp, 520.dp) { p }
        var previousWidth = mini.width
        var previousSlots = mini.optionalTool + mini.optionalTransport
        for (value in listOf(.10f, .25f, .50f, .75f, .90f, 1f)) {
            p = value
            assertEquals(720f - 200f * value, mini.width.value, .01f)
            assertEquals(1f - value, mini.controlsVisibility, .001f)
            assertTrue(mini.width < previousWidth)
            assertTrue(mini.optionalTool + mini.optionalTransport < previousSlots)
            assertTrue(mini.coverStart + mini.cover + 8.dp + mini.tool + mini.optionalTool * 2 + 20.dp <= mini.width)
            previousWidth = mini.width
            previousSlots = mini.optionalTool + mini.optionalTransport
        }
        assertEquals(0.dp, mini.optionalTool)
        assertEquals(0.dp, mini.optionalTransport)
        p = .5f
        val middle = mini.coverStart
        p = .8f; p = .5f
        assertEquals(middle, mini.coverStart)
    }

    @Test fun tabletDrawerScrimIsOnlyTheActualBackdropAmount() {
        assertEquals(0f, tabletOverlayScrimAlpha(-.1f), .0001f)
        assertEquals(.1f, tabletOverlayScrimAlpha(.5f), .0001f)
        assertEquals(.2f, tabletOverlayScrimAlpha(1.1f), .0001f)
    }
    @Test fun asymmetricCutoutProtectionUsesOnlyActualOccupiedSides() {
        val width = 1376.dp
        val area = TabletHorizontalSafeArea(width, 61.333f.dp, 0.dp)
        assertEquals(1314.667f, area.width.value, .002f)
        assertEquals(30.6665f, area.centerOffset.value, .002f)
        assertEquals(1056.dp, area.widthAfterSidebar(320.dp))
        assertEquals(160.dp, area.centerOffsetAfterSidebar(320.dp))
        val rightOnly = TabletHorizontalSafeArea(width, 0.dp, 84.dp)
        assertEquals(1292.dp, rightOnly.width)
        assertEquals((-42).dp, rightOnly.centerOffset)
        assertEquals(972.dp, rightOnly.widthAfterSidebar(320.dp))
        assertEquals(118.dp, rightOnly.centerOffsetAfterSidebar(320.dp))
        val noCutout = TabletHorizontalSafeArea(width, 0.dp, 0.dp)
        assertEquals(width, noCutout.width)
        assertEquals(0.dp, noCutout.centerOffset)
        assertEquals(1056.dp, noCutout.widthAfterSidebar(320.dp))
    }

    @Test fun tabletArtworkControlsAndLyricsAvoidRealSingleSidedCutout() {
        for ((left, right) in listOf(61.333f.dp to 0.dp, 0.dp to 84.dp, 76.dp to 32.dp)) {
            val w = 1376.dp
            val g = TabletSongLayout(w, 1032.dp, left, right, 44.dp, 27.dp)
            assertTrue(g.columnLeft(1f) >= left)
            assertTrue(g.columnLeft(1f) + g.songWidth < g.detailLeft)
            assertTrue(g.detailLeft + g.detailWidth <= w - right)
            assertTrue(g.toolLeft >= left)
            assertTrue(g.toolRight <= w - right)
            assertTrue(g.coverTop >= 44.dp)
            val art = g.editorialFrame(1f, staticManual = true)
            assertEquals(0f, art.splitLeft.value, .001f)
            assertEquals((left + w - right).value / 2,
                (art.centeredLeft + art.centeredWidth / 2).value, .001f)
            assertEquals(g.split.value, art.width.value, .001f)
            assertTrue(art.splitLeft + art.width < g.detailLeft)
            val portrait = TabletPortraitLayout(1032.dp, 1376.dp, 50.dp, 27.dp, left, right)
            val safe = portrait.safeArea
            val laneLeft = safe.left + (safe.width - portrait.laneWidth) / 2
            val laneRight = laneLeft + portrait.laneWidth
            assertTrue(laneLeft >= left)
            assertTrue(laneRight <= 1032.dp - right)
            assertEquals((portrait.coverTop - portrait.sheetHandleTop - 4.dp).value, (portrait.titleTop - portrait.coverTop - portrait.coverSize).value, .01f)
            assertTrue(portrait.toolsTop + portrait.metrics.toolTouch <= 1376.dp - 27.dp)
        }
    }

    @Test fun outerTransportModesApproachTripletWithoutOverlappingItsSlots() {
        assertEquals(33.6f, tabletTransportModeOffset(600.dp).value, .001f)
        assertEquals(16f, tabletTransportModeOffset(400.dp).value, .001f)
        assertEquals(0f, tabletTransportModeOffset(200.dp).value, .001f)
        for (w in listOf(250.dp, 350.dp, 450.dp, 600.dp, 900.dp)) {
            val slot = w / 5
            assertTrue(tabletTransportModeOffset(w) + minOf(48.dp, slot) / 2 <= slot / 2)
        }
    }}


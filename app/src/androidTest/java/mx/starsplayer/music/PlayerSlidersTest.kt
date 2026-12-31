package mx.starsplayer.music

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import io.github.neoruaa.glasmio.core.GlasmioTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import kotlin.math.roundToInt

class PlayerSlidersTest {
    @get:Rule val compose = createComposeRule()

    private val track get() = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))

    @Test fun qualityBadgeStaysCenteredBelowProgressAndClearsForUnknownTracks() {
        val quality = mutableStateOf<PlaybackAudioQuality?>(PlaybackAudioQuality.Lossless)
        val idle = mutableStateOf(false)
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val standard = context.getString(R.string.playback_lossless)
        val hiRes = context.getString(R.string.playback_hi_res_lossless)
        compose.setContent {
            PlayerProgressControl(500L, 1000L, false, true, idle.value,
                onSeek = {}, quality = quality.value)
        }
        val bar = track.fetchSemanticsNode().boundsInRoot
        compose.onNodeWithText(standard).assertIsDisplayed()
        val badge = compose.onNodeWithTag("playback-quality-badge").fetchSemanticsNode().boundsInRoot
        val elapsed = compose.onNodeWithText("0:00").fetchSemanticsNode().boundsInRoot
        val remaining = compose.onNodeWithText("-0:00").fetchSemanticsNode().boundsInRoot
        assertEquals(bar.center.x, badge.center.x, 2f)
        assertEquals(elapsed.center.y, badge.center.y, 2f)
        assertTrue(elapsed.right < badge.left && remaining.left > badge.right)
        compose.runOnIdle { quality.value = PlaybackAudioQuality.HiResLossless }
        compose.onNodeWithText(standard).assertDoesNotExist()
        compose.onNodeWithText(hiRes).assertIsDisplayed()
        assertEquals(bar, track.fetchSemanticsNode().boundsInRoot)
        compose.runOnIdle { quality.value = null }
        compose.onNodeWithText(hiRes).assertDoesNotExist()
        assertEquals(elapsed, compose.onNodeWithText("0:00").fetchSemanticsNode().boundsInRoot)
        assertEquals(remaining, compose.onNodeWithText("-0:00").fetchSemanticsNode().boundsInRoot)
        compose.runOnIdle { quality.value = PlaybackAudioQuality.Lossless; idle.value = true }
        compose.onNodeWithText(standard).assertDoesNotExist()
    }

    @Test fun bothTrackAndFillBrightenOnPressWithoutSeeking() {
        compose.setContent {
            Column(Modifier.background(Color.Black).padding(28.dp)) {
                PlayerProgressControl(500L, 1000L, false, true, false, onSeek = { fail("Press must not seek") })
            }
        }
        fun levels(): Pair<Float, Float> {
            val image = track.captureToImage().toPixelMap()
            return image[image.width / 4, image.height / 2].red to
                image[image.width * 3 / 4, image.height / 2].red
        }
        val resting = levels()
        assertTrue(resting.first in 0.58f..0.66f && resting.second in 0.16f..0.22f)
        track.performTouchInput { down(Offset(width * 0.9f, centerY)) }
        val pressed = levels()
        assertTrue(pressed.first > 0.95f && pressed.second > resting.second)
        track.performTouchInput { up() }
        assertEquals(resting, levels())
    }

    @Test fun tappingOrMovingVerticallyDoesNotAdjustEitherTrack() {
        var writes = 0
        compose.setContent {
            GlasmioTheme {
                Column(Modifier.padding(28.dp)) {
                    PlayerProgressControl(200L, 1000L, true, true, false, onSeek = { writes++ })
                    PlayerVolumeControl({ 0.2f }, true, false) { writes++ }
                }
            }
        }
        val tracks = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
        for (index in 0..1) {
            tracks[index].performTouchInput {
                click(Offset(width * 0.8f, centerY))
                down(center)
                moveBy(Offset(1f, 2f * height))
                up()
            }
        }
        compose.runOnIdle { assertEquals(0, writes) }
    }

    @Test fun visibleSlidersKeepDiagonalHorizontalDragsAndBlockVerticalSheetPulls() {
        var sheetStarts = 0
        var progress = 400L
        var volume = 0.4f
        compose.setContent {
            GlasmioTheme {
                Column(Modifier.padding(28.dp).pointerInput(Unit) {
                    detectVerticalDragGestures(onDragStart = { sheetStarts++ }) { change, _ -> change.consume() }
                }) {
                    PlayerProgressControl(400L, 1000L, false, true, false, onSeek = { progress = it })
                    PlayerVolumeControl({ 0.4f }, true, false) { volume = it }
                }
            }
        }
        val tracks = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
        for (index in 0..1) {
            tracks[index].performTouchInput {
                down(center)
                // Horizontal lock wins even with enough vertical jitter to exceed normal slop.
                moveBy(Offset(width * 0.22f, width * 0.10f))
                moveBy(Offset(width * 0.03f, width * 0.08f))
                up()
            }
        }
        compose.runOnIdle {
            assertEquals(0, sheetStarts)
            assertTrue(kotlin.math.abs(650L - progress) <= 2L)
            assertEquals(0.65f, volume, 0.005f)
        }
        for (index in 0..1) {
            tracks[index].performTouchInput {
                down(center)
                moveBy(Offset(width * 0.02f, width * 0.22f))
                up()
            }
        }
        compose.runOnIdle {
            assertEquals(0, sheetStarts)
            assertTrue(kotlin.math.abs(650L - progress) <= 2L)
            assertEquals(0.65f, volume, 0.005f)
        }
    }

    @Test fun seekPreviewsBothDirectionsAndCommitsOnceOnRelease() {
        val commits = mutableListOf<Long>()
        compose.setContent {
            Column(Modifier.padding(28.dp)) {
                PlayerProgressControl(60_000L, 100_000L, false, true, false, onSeek = { commits.add(it) })
            }
        }
        track.performTouchInput { down(center); moveBy(Offset(width * 0.2f, 0f)) }
        compose.onNodeWithText("1:20").assertExists()
        assertTrue(commits.isEmpty())
        track.performTouchInput { moveTo(Offset(width * 0.1f, centerY)); up() }
        compose.runOnIdle { assertEquals(listOf(20_000L), commits) }
    }

    @Test fun hiddenResidentMiniDoesNotBlockVolumeAtMetadataOrTransportPositions() {
        val writes = mutableListOf<Float>()
        val song = DeviceSong(1L, "Track", listOf("Artist"), 1000L, 2L, "Album")
        compose.setContent {
            GlasmioTheme {
                Box(Modifier.fillMaxWidth().padding(horizontal = 28.dp).height(44.dp)) {
                    Box(Modifier.align(Alignment.Center).fillMaxWidth()) {
                        PlayerVolumeControl({ 0.4f }, true, false) { writes += it }
                    }
                    // Same composition order as the real player: the resident mini is a
                    // later sibling and remains mounted, even though its alpha is zero.
                    StarsMiniPlayerContent(
                        modifier = Modifier.align(Alignment.Center).fillMaxWidth(),
                        song = song, queue = PlaybackQueue(order = listOf(song)), playing = false,
                        enabled = false, nextEnabled = false, height = 44.dp,
                        coverSize = 32.dp, coverStart = 8.dp,
                        playScale = remember { mutableFloatStateOf(1f) },
                        skipProgress = remember { mutableFloatStateOf(0f) },
                        compactProgress = remember { mutableFloatStateOf(0f) },
                        opacity = { 0f }, onOpen = { fail("Hidden mini opened") },
                        onTogglePlayback = { fail("Hidden mini toggled") },
                        onSkipForward = { fail("Hidden mini skipped") },
                        onSwitch = { fail("Hidden mini switched"); false },
                        onContextMenu = { _, _ -> fail("Hidden mini context menu") },
                        previewSource = remember { ContextPreviewSource() },
                    )
                }
            }
        }
        for ((start, delta) in listOf(0.30f to 0.18f, 0.88f to -0.18f, 0.97f to -0.18f)) {
            val before = writes.size
            track.performTouchInput {
                down(Offset(width * start, centerY))
                moveBy(Offset(width * delta, 0f))
                up()
            }
            compose.runOnIdle {
                assertTrue("Volume at $start must receive drag despite hidden mini", writes.size > before)
                assertEquals(0.4f + delta, writes.last(), 0.005f)
            }
        }
    }
    @Test fun volumeMovesBetweenSystemStepsAndSettlesOnRelease() {
        compose.setContent {
            GlasmioTheme {
                var step by remember { mutableIntStateOf(1) }
                Column(Modifier.padding(28.dp)) {
                    PlayerVolumeControl({ step / 4f }, true, false) { step = (4 * it).roundToInt() }
                }
            }
        }
        track.performTouchInput { down(Offset(width * 0.6f, centerY)); moveBy(Offset(width * 0.07f, 0f)) }
        assertEquals(0.32f, track.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current, 0.001f)
        track.performTouchInput { moveTo(Offset(width * 0.69f, centerY)); up() }
        track.assertRangeInfoEquals(ProgressBarRangeInfo(0.25f, 0f..1f))
    }

    @Test fun volumeFillsContinuouslyAndStaysInsideBoundsWhenReversed() {
        compose.setContent {
            GlasmioTheme {
                Column(Modifier.background(Color.Black).padding(28.dp)) {
                    PlayerVolumeControl({ 0.25f }, true, false) {}
                }
            }
        }
        compose.mainClock.autoAdvance = false
        track.performTouchInput { down(Offset(width * 0.25f, centerY)) }
        compose.mainClock.advanceTimeBy(300)
        track.performTouchInput { moveTo(Offset(width * 1.1f, centerY)) }
        compose.mainClock.advanceTimeBy(48)
        val middle = edge()
        assertTrue("moving right: $middle", middle in 0.26f..0.99f)
        compose.mainClock.advanceTimeBy(250)
        assertEquals(1f, edge(), 0.01f)
        track.performTouchInput { moveTo(Offset(-0.1f * width, centerY)) }
        compose.mainClock.advanceTimeBy(48)
        assertTrue(edge() in 0.01f..0.99f)
        compose.mainClock.advanceTimeBy(250)
        assertEquals(0f, edge(), 0.01f)
        track.performTouchInput { up() }
        compose.mainClock.advanceTimeBy(500)
        assertEquals(0.25f, edge(), 0.02f)
    }

    private fun edge(): Float {
        val pixels = track.captureToImage().toPixelMap()
        return (0 until pixels.width).count { pixels[it, pixels.height / 2].red > 0.55f }.toFloat() / pixels.width
    }

    @Test fun playbackFillSweepsThroughIntermediatePixels() {
        val position = mutableLongStateOf(100L)
        compose.setContent {
            Column(Modifier.background(Color.Black).padding(28.dp)) {
                PlayerProgressControl(position.longValue, 1_000L, true, true, false, onSeek = {})
            }
        }
        compose.mainClock.autoAdvance = false
        assertEquals(0.1f, edge(), 0.02f)
        position.longValue = 350L
        compose.mainClock.advanceTimeBy(128)
        assertTrue(edge() in 0.15f..0.3f)
        compose.mainClock.advanceTimeBy(200)
        assertEquals(0.35f, edge(), 0.02f)
        position.longValue = 0L
        compose.mainClock.advanceTimeByFrame()
        assertEquals(0f, edge(), 0f)
    }
}

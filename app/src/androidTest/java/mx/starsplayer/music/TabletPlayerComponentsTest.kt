package mx.starsplayer.music

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.media.AudioManager
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop
import io.github.zennmn.lyrickt.NativeLyricsView
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

/** Exercise the real player components and the same placement modifiers used
 * by MainActivity in a forced-size Compose host. No device density/size or
 * production preference is changed; this is a component-level layout test. */
@OptIn(ExperimentalTestApi::class)
class TabletPlayerComponentsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun controlsStayInTheMovingSongColumnAndRemainDraggableWithBothDetailPanes() {
        var pane by mutableIntStateOf(0)
        var position by mutableLongStateOf(15_000)
        var volume by mutableFloatStateOf(.40f)
        val queue = PlaybackQueue(order = List(12) { i ->
            DeviceSong(i + 1L, if (i == 0) "Morning Geometry" else "Preview track ${i + 1}",
                listOf("Layout QA"), 60_000L, 1L, "Test collection")
        })
        val song = queue.current!!
        val prepared = NativeLyricsView.prepareSong(parsePlayerLrc(
            "[00:00.000]A quiet morning\n[00:06.000]A silver line across the sky\n[00:12.000]The mountain holds the light\n[00:18.000]Clouds drift over the water\n[00:24.000]Every color finds its place\n[00:30.000]The empty road turns toward the sun", 60_000L), followAtLineStart = true)

        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(1600.dp, 1000.dp))) {
                GlasmioTheme {
                    BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFF273747)).testTag("wide-tablet")) {
                        val g = remember(maxWidth, maxHeight) {
                            TabletSongLayout(maxWidth, maxHeight, 0.dp, 0.dp, 24.dp, 24.dp)
                        }
                        val open by animateFloatAsState(if (pane == 0) 0f else 1f, spring(dampingRatio = .85f, stiffness = 250f))
                        val art = remember { sampleArtwork() }
                        val drag = remember { PlayerSheetDrag({}, {}, {}) }
                        val backdrop = rememberLayerBackdrop()
                        val list = rememberLazyListState(queue.nowIndex)
                        val buttonPhase = remember { mutableFloatStateOf(0f) }
                        val buttonScale = remember { mutableFloatStateOf(1f) }
                        Box(Modifier.align(Alignment.TopStart).placeTabletSongColumn(g, g.coverTop) { open }
                            .height(g.coverSize).testTag("song-art").clip(RoundedCornerShape(12.dp))) {
                            ArtworkImage(art, null, Modifier.fillMaxSize())
                        }
                        Row(Modifier.align(Alignment.TopStart).placeTabletSongColumn(g, g.titleTop) { open }
                            .heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                            SwipeTrackMetadata(song, queue, true, null, 0.dp, Modifier.weight(1f), nowPlaying = true)
                        }
                        PlayerProgressControl(position, song.durationMs, false, true, false, onSeek = { position = it },
                            modifier = Modifier.align(Alignment.TopStart).placeTabletSongColumn(g, g.seekTop) { open }.testTag("progress-placement"))
                        Row(Modifier.align(Alignment.TopStart).placeTabletSongColumn(g, g.transportTop) { open }
                            .height(g.transportHeight), verticalAlignment = Alignment.CenterVertically) {
                            StarsSkipButton(buttonPhase, 44.dp, Color.White, Modifier.weight(1f).fillMaxHeight(), true, {}, mirrored = true)
                            StarsPlayPauseButton(false, buttonScale, false, Modifier.weight(1f).fillMaxHeight(), true, {}, 44.dp)
                            StarsSkipButton(buttonPhase, 44.dp, Color.White, Modifier.weight(1f).fillMaxHeight(), true, {})
                        }
                        Row(Modifier.align(Alignment.TopStart).placeTabletSongColumn(g, g.volumeTop) { open }.testTag("volume-placement"),
                            verticalAlignment = Alignment.CenterVertically) {
                            PlayerVolumeControl({ volume }, true, false) { volume = it }
                        }
                        if (pane != 0) {
                            val detailModifier = Modifier.align(Alignment.TopStart).placeTabletDetailColumn(g, g.detailTop)
                                .height(g.detailBottom - g.detailTop).testTag("detail-placement")
                            if (pane == 1) {
                                PlayerQueue(detailModifier, queue, list, art, showArtwork = false, showHeader = false,
                                    headerAppearance = Modifier, sheetDrag = drag, allowGestures = true,
                                    fluidBackdrop = backdrop, restingHeight = g.detailBottom - g.detailTop,
                                    playerBackdrop = backdrop, enabled = true, onShuffle = {}, onChange = {},
                                    onClearHistory = {}, onPick = {}, onHistoryPick = {}, onMove = { _, _ -> },
                                    onRemove = {}, onDragging = {}, onShowCover = { pane = 0 }, tabletPane = true,
                                    sideInset = g.detailInset, actions = {})
                            } else {
                                val widthPx = with(LocalDensity.current) { g.detailWidth.roundToPx() }
                                PlayerLyricsPane(song, prepared, remember { PlayerLyricsWarmup() }, widthPx, g.detailInset, art,
                                    showArtwork = false, showHeader = false, headerAppearance = Modifier,
                                    enabled = true, allowGestures = true, canSeek = true,
                                    headerDragModifier = Modifier, sheetDrag = drag, scrubPositionMs = null,
                                    collapsedControlsTop = null, controlsFoldProgress = { 0f },
                                    onBrowseStateChanged = {}, onSwipeControls = {}, onRevealControls = {},
                                    positionSample = { position }, playing = false, playbackIntent = false,
                                    seekRevision = 0L, readPosition = { position },
                                    onSeek = { position = it; LyricTapPlayback(it, false, false) },
                                    onShowCover = { pane = 0 }, modifier = detailModifier, trackQueue = queue,
                                    tabletPane = true, timedFocusCenter = g.lyricCenter, showTranslation = false,
                                    showPronunciation = false, stablePanelHeight = g.detailBottom - g.detailTop,
                                    visiblePanelHeight = { g.detailBottom - g.detailTop }, actions = {})
                            }
                        }
                        Box(Modifier.align(Alignment.TopStart).absoluteOffset(g.toolLeft, g.toolsTop)
                            .requiredWidth(g.toolWidth).height(48.dp)) {
                            val audio = LocalContext.current.getSystemService(AudioManager::class.java)
                            if (audio != null) MediaOutputButton(audio, false, false, false, false, 48.dp,
                                Modifier.align(Alignment.CenterStart))
                            PlayerPanelToggle(pane == 2, false, false, true, "quote.bubble",
                                "Tablet lyrics", Modifier.align(Alignment.CenterEnd).offset(x = -56.dp)
                                    .size(48.dp).testTag("lyrics-toggle")) { pane = if (pane == 2) 0 else 2 }
                            QueueToggle(queue, pane == 1, false, true,
                                Modifier.align(Alignment.CenterEnd).size(48.dp).testTag("queue-toggle")) {
                                pane = if (pane == 1) 0 else 1
                            }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        val root = compose.onNodeWithTag("wide-tablet")
        val cover = compose.onNodeWithTag("song-art")
        val initial = cover.fetchSemanticsNode().boundsInRoot
        val rootBounds = root.fetchSemanticsNode().boundsInRoot
        assertEquals(rootBounds.center.x, initial.center.x, 2f)
        save("landscape-center", root)
        compose.onNodeWithTag("queue-toggle").performTouchInput { click(center) }
        compose.waitForIdle()
        val left = cover.fetchSemanticsNode().boundsInRoot
        val detail = compose.onNodeWithTag("detail-placement").fetchSemanticsNode().boundsInRoot
        val rail = compose.onNodeWithTag("progress-placement").fetchSemanticsNode().boundsInRoot
        assertTrue(left.left < initial.left && left.right < detail.left)
        assertEquals(left.left, rail.left, 2f)
        assertEquals(left.right, rail.right, 2f)
        assertTrue(compose.onNodeWithText("Preview track 2").fetchSemanticsNode().boundsInRoot.left > left.right)
        save("landscape-queue", root)
        val tracks = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
        for (i in 0..1) tracks[i].performTouchInput {
            down(center); moveBy(Offset(width * .20f, 0f)); up()
        }
        compose.runOnIdle {
            assertTrue(position > 22_000)
            assertTrue(volume > .5f)
        }
        compose.onNodeWithTag("lyrics-toggle").performClick()
        compose.waitForIdle()
        val lyricsDetail = compose.onNodeWithTag("detail-placement").fetchSemanticsNode().boundsInRoot
        assertEquals(detail.left, lyricsDetail.left, 2f)
        assertTrue(cover.fetchSemanticsNode().boundsInRoot.right < lyricsDetail.left)
        assertEquals(left.left, compose.onNodeWithTag("progress-placement").fetchSemanticsNode().boundsInRoot.left, 2f)
        compose.mainClock.advanceTimeBy(1000)
        compose.waitForIdle()
        save("landscape-lyrics", root)
        compose.onNodeWithTag("lyrics-toggle").performClick()
        compose.waitForIdle()
        assertEquals(initial.left, cover.fetchSemanticsNode().boundsInRoot.left, 2f)
        compose.onNodeWithTag("detail-placement").assertDoesNotExist()
    }

    @Test fun portraitTabletUsesSingleCenteredLaneAndKeepsVolumeAndProgressReachable() {
        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(1000.dp, 1600.dp))) {
                GlasmioTheme {
                    BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFF273747)).testTag("portrait-tablet")) {
                        val g = remember(maxWidth, maxHeight) { TabletPortraitLayout(maxWidth, maxHeight, 24.dp, 24.dp) }
                        val art = remember { sampleArtwork() }
                        Box(Modifier.align(Alignment.TopCenter).offset(y = g.coverTop).size(g.coverSize)
                            .testTag("portrait-art").clip(RoundedCornerShape(12.dp))) {
                            ArtworkImage(art, null, Modifier.fillMaxSize())
                        }
                        PlayerProgressControl(15000L, 60000L, false, true, false, onSeek = {},
                            modifier = Modifier.align(Alignment.TopCenter).offset(y = g.seekTop).width(g.coverSize).testTag("portrait-progress"))
                        Row(Modifier.align(Alignment.TopCenter).offset(y = g.volumeTop).width(g.coverSize).testTag("portrait-volume")) {
                            PlayerVolumeControl({ .4f }, true, false) {}
                        }
                    }
                }
            }
        }
        val root = compose.onNodeWithTag("portrait-tablet")
        val rootBounds = root.fetchSemanticsNode().boundsInRoot
        val art = compose.onNodeWithTag("portrait-art").fetchSemanticsNode().boundsInRoot
        val progress = compose.onNodeWithTag("portrait-progress").fetchSemanticsNode().boundsInRoot
        val volume = compose.onNodeWithTag("portrait-volume").fetchSemanticsNode().boundsInRoot
        assertEquals(rootBounds.center.x, art.center.x, 2f)
        assertEquals(art.left, progress.left, 2f)
        assertEquals(art.right, volume.right, 2f)
        assertTrue(art.bottom < progress.top && progress.bottom < volume.top && volume.bottom <= rootBounds.bottom)
        save("portrait-components", root)
    }

    private fun save(name: String, node: SemanticsNodeInteraction) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = requireNotNull(context.getExternalFilesDir("tablet-layout-qa"))
        File(directory, "$name.png").outputStream().use {
            node.captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun sampleArtwork() = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888).apply {
        val canvas = Canvas(this)
        canvas.drawColor(0xFF476879.toInt())
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = 0xFFF4C384.toInt()
        canvas.drawCircle(128f, 100f, 62f, paint)
        paint.color = 0xFF34445E.toInt()
        canvas.drawRect(0f, 164f, 256f, 256f, paint)
        paint.color = 0xFF648698.toInt()
        for (i in 0..5) canvas.drawRect(70f-i*6f, 172f+i*12f, 186f+i*6f, 175f+i*12f, paint)
    }
}


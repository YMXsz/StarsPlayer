package mx.starsplayer.music

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import io.github.neoruaa.glasmio.core.GlasmioTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class QueueDropTest {
    @get:Rule val compose = createComposeRule()

    @Test fun droppedSongStaysVisibleAsThePanelReturns() {
        val songs = List(32) { DeviceSong(it.toLong(), "Track $it", emptyList(), 60000, -1L, "") }
        var queue by mutableStateOf(PlaybackQueue(order = songs))
        var dragging by mutableStateOf(false)
        lateinit var list: LazyListState
        compose.setContent {
            GlasmioTheme {
                list = rememberLazyListState()
                val height by animateDpAsState(if (dragging) 500.dp else 320.dp,
                    spring(dampingRatio = 0.92f, stiffness = 390f))
                PlayerQueue(
                    modifier = Modifier.height(height).testTag("queue"),
                    queue = queue, list = list, artwork = null, showArtwork = false,
                    showHeader = true, headerAppearance = Modifier,
                    sheetDrag = remember { PlayerSheetDrag({}, {}, {}) }, allowGestures = true,
                    fluidBackdrop = io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop(),
                    playerBackdrop = io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop(),
                    restingHeight = 320.dp, enabled = true,
                    onShuffle = {}, onChange = {}, onClearHistory = {}, onPick = {}, onHistoryPick = {},
                    onMove = { from, to -> queue = queue.move(from, to) }, onRemove = {},
                    onDragging = { dragging = it }, onShowCover = {}, actions = {},
                )
            }
        }
        val surface = compose.onNodeWithTag("queue")
        val first = compose.runOnIdle { list.layoutInfo.visibleItemsInfo.first { it.key == 1L } }
        compose.mainClock.autoAdvance = false
        surface.performTouchInput { down(Offset(width - 32.dp.toPx(), first.offset + first.size / 2f)) }
        compose.mainClock.advanceTimeBy(500)
        assertTrue(dragging)
        surface.performTouchInput { moveBy(Offset(0f, 4f * first.size)) }
        compose.mainClock.advanceTimeByFrame()
        fun top() = compose.onNodeWithText("Track 1").fetchSemanticsNode().positionInRoot.y
        val releasedAt = top()
        surface.performTouchInput { up() }
        val positions = List(14) {
            compose.mainClock.advanceTimeBy(32)
            top()
        }
        val landedAt = positions.last()
        assertTrue("Expected the panel to lift the row: $positions", releasedAt - landedAt > first.size)
        for ((a, b) in (listOf(releasedAt) + positions).zipWithNext()) {
            assertTrue("Drop reversed or jumped: $positions", a - b in -2f..first.size.toFloat())
        }
        compose.mainClock.advanceTimeBy(300)
        assertEquals(landedAt, top(), 2f)
        compose.runOnIdle {
            assertFalse(dragging)
            assertEquals(songs[1], queue.order[5])
            val layout = list.layoutInfo
            val row = layout.visibleItemsInfo.single { it.key == 1L }
            assertTrue(row.offset + row.size <= layout.viewportEndOffset)
        }
        compose.onAllNodesWithText("Track 1").assertCountEquals(1)
    }
}

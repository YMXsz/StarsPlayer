package mx.starsplayer.music

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class AlbumTransitionTest {
    @get:Rule val compose = createComposeRule()

    @Test fun rapidChangesStartFromDisplayedColors() {
        var palette by mutableStateOf(List(6) { 0xFFFF0000.toInt() })
        compose.setContent {
            val background = rememberPlayerBackground(palette, false, true, 200f, 200f, artworkAvailable = false, motionActive = false)
            Box(Modifier.size(80.dp).testTag("background").drawBehind { background.draw(this) })
        }
        fun pixel(): Color = compose.onNodeWithTag("background").captureToImage().toPixelMap()[10, 10]
        compose.mainClock.autoAdvance = false
        assertTrue(pixel().red > 0.98f)
        palette = List(6) { 0xFF0000FF.toInt() }
        compose.mainClock.advanceTimeBy(128)
        val midway = pixel()
        assertTrue(midway.blue in 0.2f..0.85f)
        palette = List(6) { 0xFF00FF00.toInt() }
        compose.mainClock.advanceTimeByFrame()
        val changed = pixel()
        assertEquals(midway.blue, changed.blue, 0.15f)
        assertTrue(changed.red > 0.05f)
        compose.mainClock.advanceTimeBy(450)
        assertTrue(pixel().green > 0.98f)
    }
}

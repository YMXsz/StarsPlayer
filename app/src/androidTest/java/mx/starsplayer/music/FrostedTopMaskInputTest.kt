package mx.starsplayer.music

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class FrostedTopMaskInputTest {
    @get:Rule val compose = createComposeRule()

    @Test fun maskGuardsHiddenTapsButAllowsScrollAndForegroundButton() {
        val rows = mutableIntStateOf(0)
        val controls = mutableIntStateOf(0)
        val alpha = mutableIntStateOf(1)
        var scroll = 0
        compose.setContent {
            val state = rememberScrollState()
            androidx.compose.runtime.SideEffect { scroll = state.value }
            Box(Modifier.size(240.dp, 300.dp).testTag("scene")) {
                Column(Modifier.fillMaxSize().verticalScroll(state)) {
                    repeat(12) {
                        Box(Modifier.fillMaxWidth().height(72.dp).clickable { rows.intValue++ })
                    }
                }
                Box(Modifier.fillMaxWidth().height(100.dp).frostedTopMaskTapGuard(
                    opacity = { alpha.intValue.toFloat() },
                    visibleBottom = { it.height * .8f },
                ))
                Box(Modifier.align(Alignment.TopEnd).size(48.dp).clickable { controls.intValue++ })
            }
            // Observe actual scroll without using the semantics scroll action.
            androidx.compose.runtime.LaunchedEffect(state) {
                androidx.compose.runtime.snapshotFlow { state.value }.collect { scroll = it }
            }
        }
        val scene = compose.onNodeWithTag("scene")
        scene.performTouchInput { click(Offset(width * .25f, height * .12f)) }
        compose.runOnIdle { assertEquals(0, rows.intValue) }
        scene.performTouchInput { click(Offset(width * .93f, height * .08f)) }
        compose.runOnIdle { assertEquals(1, controls.intValue) }
        // Tap the clear area below the glass (outside the painted bottom).
        scene.performTouchInput { click(Offset(width * .25f, height * .32f)) }
        compose.runOnIdle { assertEquals(1, rows.intValue) }
        scene.performTouchInput {
            swipe(Offset(width * .25f, height * .22f),
                Offset(width * .25f, height * .03f), durationMillis = 300)
        }
        compose.runOnIdle { assertTrue("Vertical drag should still scroll the covered list", scroll > 0) }
        compose.runOnIdle { alpha.intValue = 0 }
        scene.performTouchInput { click(Offset(width * .25f, height * .12f)) }
        compose.runOnIdle { assertEquals(2, rows.intValue) }
    }
}

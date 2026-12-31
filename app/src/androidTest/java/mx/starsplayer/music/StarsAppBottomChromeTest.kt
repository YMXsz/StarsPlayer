package mx.starsplayer.music

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class StarsAppBottomChromeTest {
    @get:Rule val compose = createComposeRule()

    @Test fun routeChangesDoNotRemountChromeAndOnlyTheModalOwnsTouches() {
        val route = mutableStateOf("songs")
        val modal = mutableStateOf(false)
        var mounts = 0
        var disposals = 0
        var tabClicks = 0
        var playerClicks = 0
        val controlBounds = Modifier.size(72.dp)
        compose.setContent {
            Box(Modifier.testTag("app-root")) {
                key(route.value) { Text(route.value) }
                StarsAppBottomChrome(playerModal = modal.value) {
                    DisposableEffect(Unit) { mounts++; onDispose { disposals++ } }
                    Box(controlBounds.align(Alignment.BottomEnd).testTag("tab-hit")
                        .starsAppTabLayer(modal.value).clickable { tabClicks++ })
                    Box(controlBounds.align(Alignment.TopStart).testTag("player-hit")
                        .starsAppPlayerLayer().clickable { playerClicks++ })
                }
            }
        }
        val tab = compose.onNodeWithTag("tab-hit", useUnmergedTree = true)
        tab.performTouchInput { click() }
        compose.runOnIdle { route.value = "album" }
        tab.performTouchInput { click() }
        val scene = compose.onNodeWithTag("app-root")
        val bottomTap = tab.fetchSemanticsNode().boundsInRoot.center - scene.fetchSemanticsNode().boundsInRoot.topLeft
        compose.runOnIdle { modal.value = true }
        scene.performTouchInput { click(bottomTap) }
        compose.onNodeWithTag("player-hit").performTouchInput { click() }
        compose.runOnIdle {
            assertEquals(1, mounts)
            assertEquals(0, disposals)
            assertEquals(2, tabClicks)
            assertEquals(1, playerClicks)
            modal.value = false
        }
        tab.performTouchInput { click() }
        compose.runOnIdle { assertEquals(3, tabClicks) }
    }
}

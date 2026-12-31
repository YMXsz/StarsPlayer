package mx.starsplayer.music

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.glass.GlasmioBackdropHost
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class TopBarActionVisibilityTest {
    @get:Rule val compose = createComposeRule()

    @Test fun actionSurvivesAnExitThatReversesThenClearsAfterASettledExit() {
        val visible = mutableStateOf(false)
        val empty = StarsToolbarScene("home", StarsToolbarActions())
        val showing = StarsToolbarScene("home", StarsToolbarActions(trailing = StarsToolbarAction.Profile))
        compose.setContent {
            GlasmioTheme {
                GlasmioBackdropHost(Modifier.size(112.dp),
                    sampledContent = { Box(Modifier.fillMaxSize().background(Color.Gray)) },
                    overlayContent = {
                    Box(Modifier.size(112.dp), contentAlignment = Alignment.Center) {
                        StarsGlassToolbar(
                            target = if (visible.value) showing else empty,
                            route = "home", actionsEnabled = true,
                            buttonSize = 44.dp, titleTranslation = { 0 }, titleAlpha = { 1f }, titleBlur = { 0f },
                            onAction = {}, anchorFor = { null },
                        ) { _, _ -> Box(Modifier.size(24.dp).testTag("top-bar-action")) }
                    }
                    },
                )
            }
        }

        val action = compose.onNodeWithTag("top-bar-action", useUnmergedTree = true)
        action.assertDoesNotExist()
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { visible.value = true }
        compose.mainClock.advanceTimeBy(950)
        val original = action.fetchSemanticsNode().boundsInRoot
        compose.runOnIdle { visible.value = false }
        compose.mainClock.advanceTimeBy(96)
        action.assertExists()
        compose.runOnIdle { visible.value = true }
        compose.mainClock.advanceTimeBy(950)
        assertEquals(original, action.fetchSemanticsNode().boundsInRoot)
        compose.runOnIdle { visible.value = false }
        compose.mainClock.advanceTimeBy(950)
        action.assertDoesNotExist()
    }
}

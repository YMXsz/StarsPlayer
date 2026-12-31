package mx.starsplayer.music

import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.v2.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SearchFieldProgressTest {
    @get:Rule val compose = createComposeRule()

    @Test fun switchingTabsRestoresExpandedSceneWithoutMorphingAgain() {
        val active = mutableStateOf(false)
        val selected = mutableStateOf(true)
        lateinit var progress: State<Float>
        compose.setContent {
            val motion = rememberSearchFieldProgress(active.value, selected.value)
            SideEffect { progress = motion }
        }
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { active.value = true }
        compose.mainClock.advanceTimeBy(100)
        compose.runOnIdle { assertTrue(progress.value in 0.001f..0.999f) }
        // Even an interrupted entrance must restore the final pose on return.
        compose.runOnIdle { selected.value = false }
        compose.mainClock.advanceTimeByFrame()
        compose.runOnIdle { assertEquals(0f, progress.value, 0f) }
        compose.runOnIdle { selected.value = true }
        compose.mainClock.advanceTimeByFrame()
        compose.runOnIdle { assertEquals(1f, progress.value, 0f) }
        // Explicitly closing the field still uses its original tween.
        compose.runOnIdle { active.value = false }
        compose.mainClock.advanceTimeBy(100)
        compose.runOnIdle { assertTrue(progress.value in 0.001f..0.999f) }
        compose.mainClock.advanceTimeBy(300)
        compose.runOnIdle { assertEquals(0f, progress.value, 0f) }
    }
}
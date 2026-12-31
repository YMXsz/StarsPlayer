package mx.starsplayer.music

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.material3.LocalContentColor
import io.github.neoruaa.glasmio.core.LocalGlassAppearance
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.render.rememberGlassMaterialContext
import io.github.neoruaa.glasmio.glass.render.backdrops.emptyBackdrop
import io.github.neoruaa.glasmio.ui.GlasmioMenuHost
import mx.starsplayer.music.ui.theme.PlayerGlassMenuTheme
import mx.starsplayer.music.ui.theme.StarsGlassMenu
import mx.starsplayer.music.ui.theme.StarsPlayerTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class PlayerGlassMenuThemeTest {
    @get:Rule val compose = createComposeRule()

    @Test fun popupAndAnchorRetainDarkMaterialAcrossHostThemeChanges() {
        val hostDark = mutableStateOf(false)
        val expanded = mutableStateOf(false)
        val observations = java.util.concurrent.CopyOnWriteArrayList<Boolean>()
        val popupCount = java.util.concurrent.atomic.AtomicInteger()
        compose.setContent {
            StarsPlayerTheme(darkTheme = hostDark.value) {
                GlasmioMenuHost {
                    PlayerGlassMenuTheme {
                        val material = rememberGlassMaterialContext()
                        val sourceDark = material.isDark && material.environmentDark && !LocalGlassAppearance.current.adaptiveColorScheme
                        SideEffect { observations.add(sourceDark) }
                        StarsGlassMenu(expanded.value, { expanded.value = it }, 1, emptyBackdrop(),
                            anchor = { Box(Modifier.size(40.dp)) }) { _, _ ->
                            val context = rememberGlassMaterialContext()
                            val dark = context.isDark && context.environmentDark &&
                                LocalGlassColors.current.isDark && !LocalGlassAppearance.current.adaptiveColorScheme &&
                                LocalContentColor.current == LocalGlassColors.current.content
                            SideEffect { observations.add(dark); popupCount.incrementAndGet() }
                            Box(Modifier.size(40.dp))
                        }
                    }
                }
            }
        }
        compose.runOnIdle { expanded.value = true }
        compose.waitUntil(5000) { popupCount.get() > 0 }
        compose.runOnIdle { assertTrue(observations.all { it }); hostDark.value = true }
        compose.waitForIdle()
        compose.runOnIdle { expanded.value = false; hostDark.value = false }
        compose.waitForIdle()
        val beforeReopen = popupCount.get()
        compose.runOnIdle { expanded.value = true }
        compose.waitUntil(5000) { popupCount.get() > beforeReopen }
        compose.runOnIdle { assertTrue(observations.all { it }) }
    }
}
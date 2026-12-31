package mx.starsplayer.music

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Actual device rendering of every new template, with a sample title only. */
class HomeDynamicArtworkTest {
    @get:Rule val compose = createComposeRule()

    @Test fun everyTemplateAnimatesAndFreezesWhenInactive() {
        val active = mutableStateOf(false)
        val captions = listOf("海流", "斜切玻璃", "轨道", "花瓣", "沙丘",
            "色砖", "极光", "星座", "编织", "日月食")
        compose.mainClock.autoAdvance = false
        compose.setContent {
            BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xff161923))
                .padding(9.dp).testTag("template-sheet"), contentAlignment = Alignment.Center) {
                val cardWidth = minOf((maxWidth - 12.dp) / 3, (maxHeight - 40.dp) / 4 * HomeHeroRatio)
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Stars Player · 动态封面模板", color = Color.White, fontSize = 17.sp)
                    HomeMixStyle.entries.chunked(3).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            row.forEach { style ->
                                Box(Modifier.width(cardWidth).aspectRatio(HomeHeroRatio)
                                    .clip(RoundedCornerShape(8.dp)).background(style.ground)
                                    .testTag("cover-" + style.name)) {
                                    HomeMixColorField(Modifier.matchParentSize(), active.value, style)
                                    Text("Stars Player", Modifier.align(Alignment.TopEnd).padding(5.dp),
                                        color = Color.White, fontSize = 8.sp)
                                    Text(captions[style.ordinal], Modifier.align(Alignment.Center),
                                        color = Color.White, fontSize = 17.sp)
                                    Text("专属推荐", Modifier.align(Alignment.BottomStart).padding(6.dp),
                                        color = Color.White, fontSize = 9.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(100)
        fun frames() = HomeMixStyle.entries.map {
            compose.onNodeWithTag("cover-" + it.name).captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
        }
        val still = frames()
        compose.mainClock.advanceTimeBy(800)
        val stillAgain = frames()
        assertTrue(still.zip(stillAgain).all { (a,b) -> a.sameAs(b) })
        compose.runOnIdle { active.value = true }
        compose.mainClock.advanceTimeBy(1600)
        val moving = frames()
        still.zip(moving).forEachIndexed { index, (a,b) ->
            assertFalse(HomeMixStyle.entries[index].name + " did not move", a.sameAs(b))
        }
        val sheet = compose.onNodeWithTag("template-sheet").captureToImage().asAndroidBitmap()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        context.openFileOutput("home-artwork-preview.png", android.content.Context.MODE_PRIVATE).use {
            check(sheet.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
        compose.runOnIdle { active.value = false }
        compose.mainClock.advanceTimeBy(100)
        val stopped = frames()
        compose.mainClock.advanceTimeBy(1000)
        val stoppedAgain = frames()
        assertTrue(stopped.zip(stoppedAgain).all { (a,b) -> a.sameAs(b) })
    }
}

package mx.starsplayer.music

import androidx.compose.ui.unit.dp
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

class MenuIconProportionTest {
    @Test fun queueIconsUseTheSameOpticalSizeInBothMenuTypes() {
        for (id in listOf(R.drawable.icon_menu_album_play_next, R.drawable.icon_menu_album_play_later)) {
            assertEquals(20.dp, menuDrawableSize(id))
            assertEquals(20.dp, menuDrawableSize(id, 20.dp))
        }
    }

    @Test fun queueIconsDifferOnlyByVerticalReflection() {
        val root = listOf(File("src/main/res/drawable"), File("app/src/main/res/drawable"))
            .first { it.isDirectory }
        val next = File(root, "icon_menu_album_play_next.xml").readText().trim()
        val later = File(root, "icon_menu_album_play_later.xml").readText().trim()
        assertEquals(next.replace("android:scaleY=\"0.90\"", "android:scaleY=\"-0.90\""), later)
    }

    @Test fun sharedMenuIconsPreserveOpticalSizingAcrossSongAndDetailMenus() {
        for (id in listOf(R.drawable.icon_song_menu_playlist, R.drawable.icon_song_menu_station,
            R.drawable.icon_song_menu_artist, R.drawable.icon_song_menu_album,
            R.drawable.icon_song_menu_credits, R.drawable.icon_menu_delete_outline,
            R.drawable.icon_menu_pin_outline, R.drawable.icon_menu_unpin_outline)) {
            assertEquals(menuDrawableSize(id, 20.dp), menuDrawableSize(id))
        }
        assertEquals(15.dp, menuDrawableSize(R.drawable.icon_song_menu_remove_playlist))
        assertEquals(17.dp, menuDrawableSize(R.drawable.icon_menu_sort_outline))
    }
}

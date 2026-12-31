package mx.starsplayer.music

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class NavigationContentInsetTest {
    @Test fun clearanceTracksTheMiniPlayerAcrossExpandedAndCompactStates() {
        fun inset(offset: Int) = navigationContentBottomInset(56.dp, 44.dp, offset.dp, 8.dp)
        assertEquals(142.dp, inset(-56))
        assertEquals(112.dp, inset(-26))
        assertEquals(83.dp, inset(3))
    }
}

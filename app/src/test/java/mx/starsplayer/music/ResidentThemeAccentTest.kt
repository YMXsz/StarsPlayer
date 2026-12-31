package mx.starsplayer.music

import androidx.compose.ui.graphics.lerp
import mx.starsplayer.music.ui.theme.starsAccentFraction
import mx.starsplayer.music.ui.theme.starsNeutralGlassColors
import mx.starsplayer.music.ui.theme.withStarsAccent
import org.junit.Assert.assertEquals
import org.junit.Test

class ResidentThemeAccentTest {
    @Test fun uncoveredUsesExactThemeAccent() {
        for (dark in listOf(false, true)) {
            val raw = starsNeutralGlassColors(dark)
            assertEquals(raw, raw.withStarsAccent(1f))
        }
    }

    @Test fun coveredUsesNeutralInkOnlyForAccent() {
        for (dark in listOf(false, true)) {
            val raw = starsNeutralGlassColors(dark)
            val covered = raw.withStarsAccent(0f)
            assertEquals(raw.secondaryContent, covered.accent)
            assertEquals(raw, covered.copy(accent = raw.accent))
        }
    }

    @Test fun transitionMidpointAndReversibleNestedScopes() {
        val raw = starsNeutralGlassColors(false)
        val midway = raw.withStarsAccent(.5f)
        assertEquals(lerp(raw.secondaryContent, raw.accent, .5f), midway.accent)
        val combined = starsAccentFraction(.5f, .8f)
        assertEquals(.5f, combined, 0f)
        assertEquals(midway, midway.withStarsAccent(combined, raw.accent))
        assertEquals(raw, midway.withStarsAccent(1f, raw.accent))
    }

    @Test fun nestedForegroundCanUseOriginalAccentWithoutChangedColors() {
        val raw = starsNeutralGlassColors(true)
        assertEquals(0f, starsAccentFraction(0f, 1f), 0f)
        assertEquals(1f, starsAccentFraction(1f, 1f), 0f)
        assertEquals(raw, raw.withStarsAccent(starsAccentFraction(1f, 1f)))
    }
}
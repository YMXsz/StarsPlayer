package io.github.neoruaa.glasmio.icons

import org.junit.Assert.*
import androidx.compose.ui.graphics.vector.PathParser
import org.junit.Test

class LicensedIconPathsTest {
    @Test fun allFormerCoreGlyphsNamesAreCovered() {
        val names = setOf("house", "square.grid.2x2.fill", "square.grid.3x3", "music.note",
            "music.note.list", "mic", "square.stack", "magnifyingglass", "ellipsis",
            "chevron.left", "chevron.right", "play.fill", "pause.fill", "forward.end.fill",
            "backward.end.fill", "shuffle", "repeat", "repeat.1", "infinity", "line.3.horizontal",
            "star", "star.fill", "quote.bubble", "quote.bubble.fill", "list.bullet", "speaker.fill",
            "speaker.wave.3.fill", "airplay.audio", "headphones", "plus", "checkmark",
            "plus.circle.fill", "square.and.arrow.up", "text.badge.plus", "badge.plus.radiowaves.right",
            "info.circle", "hand.thumbsdown", "hand.thumbsdown.slash", "star.slash", "pencil",
            "chevron.down", "circle", "checkmark.circle.fill", "arrow.clockwise", "info")
        assertEquals(names, LicensedIconPaths.icons.keys)
        LicensedIconPaths.icons.values.forEach {
            assertTrue(it.pathData.startsWith("M") && it.pathData.length > 15)
            assertTrue(PathParser().parsePathString(it.pathData).toNodes().isNotEmpty())
            it.parts.forEach { part -> assertTrue(PathParser().parsePathString(part).toNodes().isNotEmpty()) }
            assertTrue(it.small > 0 && it.medium >= it.small && it.large >= it.medium)
        }
        assertEquals(4, LicensedIconPaths.icons.getValue("speaker.wave.3.fill").parts.size)
    }

    @Test fun explicitInkHeightAndSlotFit() {
        assertEquals(.44f, licensedGlyphScale(40f, 20f, 1f, 24f, 20f, null, true), .001f)
        assertEquals(.75f, licensedGlyphScale(40f, 20f, 1f, 24f, 20f, 15f, false), .001f)
        assertEquals(.6f, licensedGlyphScale(40f, 20f, 1f, 24f, 20f, null, false), .001f)
    }
}

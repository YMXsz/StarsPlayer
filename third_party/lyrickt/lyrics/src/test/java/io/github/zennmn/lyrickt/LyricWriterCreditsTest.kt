package io.github.zennmn.lyrickt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricWriterCreditsTest {
    @Test fun creditLineUsesReferenceLabelAndSeparatesNames() {
        assertEquals("创作者： 温菁、Ruby Qu", formatInlineWriterCredits(listOf(" 温菁 ", "", "Ruby Qu", "Ruby Qu")))
        assertEquals("", formatInlineWriterCredits(listOf("", " ")))
    }

    @Test fun focusedCreditStaysDimButHasHigherContrastThanBrowsing() {
        assertTrue(inlineWriterCreditAlpha(1f) in 48..65)
        assertTrue(inlineWriterCreditAlpha(0f) < inlineWriterCreditAlpha(1f))
        assertTrue(inlineWriterCreditAlpha(1f) < 77) // Foreground translation opacity.
    }
}


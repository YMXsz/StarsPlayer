package mx.starsplayer.music

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LandscapeQueueAndLyricsTest {
    @Test fun landscapeDropDoesNotUnnecessarilyScrollAnAlreadyVisibleTarget() {
        assertEquals(0, queueDropScroll(140, 48, 245, 40, revealHistory = false))
        assertEquals(40, queueDropScroll(140, 48, 245, 40, revealHistory = true))
        assertEquals(23, queueDropScroll(220, 48, 245, 0, revealHistory = false))
    }

    @Test fun dropStartsAtTheReleasedPositionEvenWhenTheMeasuredSlotMoves() {
        assertEquals(183f, queueDropPosition(183f, 82f, 0f), .001f)
        assertEquals(132.5f, queueDropPosition(183f, 82f, .5f), .001f)
        assertEquals(82f, queueDropPosition(183f, 82f, 1f), .001f)
    }

    @Test fun foldingExpandsOnlyTheLyricAreaTowardTheFixedPanelButtons() {
        val layout = PhoneLandscapePlayerLayout(800.dp, 360.dp, 0.dp, 0.dp, 12.dp)
        assertEquals(layout.panelBottom, layout.auxiliaryPanelBottom(0f))
        assertEquals(layout.foldedPanelBottom, layout.auxiliaryPanelBottom(1f))
        assertTrue(layout.foldedPanelBottom > layout.panelBottom)
        assertTrue(layout.togglesTop < layout.panelBottom)
    }

    @Test fun compactQueueOnlyAutoScrollsAtItsActualEdges() {
        assertEquals(0f, compactQueueEdgeDelta(200f, 100, 260, 48, .016f), .001f)
        assertTrue(compactQueueEdgeDelta(252f, 100, 260, 48, .016f) > 0f)
        assertTrue(compactQueueEdgeDelta(112f, 100, 260, 48, .016f) < 0f)
    }

    @Test fun auxiliaryPanelMustFinishFadingBeforePlaybackControlsBecomeVisible() {
        assertEquals(1f, playerAuxiliaryPaneAlpha(1f), .001f)
        assertEquals(1f, playerTransportEnterAlpha(0f), .001f)
        for (frame in 0..120) {
            val remaining = 1f - frame / 120f
            assertEquals(0f, playerAuxiliaryPaneAlpha(remaining) * playerTransportEnterAlpha(remaining), .001f)
        }
    }

    @Test fun portraitTitleHandoffUsesTwoNonOverlappingHalvesOfTheSameTravel() {
        assertEquals(1f, playerCoverTitleAlpha(0f), 0f)
        assertEquals(0f, playerCoverTitleAlpha(.5f), 0f)
        assertEquals(0f, playerCompactTitleAlpha(.5f), 0f)
        assertEquals(1f, playerCompactTitleAlpha(1f), 0f)
        assertTrue(playerCoverTitleAlpha(.49f) > 0f)
        assertTrue(playerCompactTitleAlpha(.51f) > 0f)

        for (frame in 0..120) {
            val travel = frame / 120f
            val compactAlpha = playerCompactTitleAlpha(travel)
            assertEquals(0f, playerCoverTitleAlpha(travel) * compactAlpha, 0f)
            assertTrue(compactAlpha <= travel)
            assertTrue(compactAlpha <= playerAuxiliaryPaneAlpha(travel))
        }
    }

    @Test fun returningControlsGrowSlightlyOnlyAsTheyFadeIn() {
        assertEquals(.94f, playerTransportEnterScale(.7f), .001f)
        assertTrue(playerTransportEnterScale(.25f) in .941f.. .999f)
        assertEquals(1f, playerTransportEnterScale(0f), .001f)
    }

    @Test fun switchingContentKeepsOnePanelOpenAndClosingRetainsItsContent() {
        val lyrics = PlayerPaneState().toggle(PlayerPane.Lyrics)
        val queue = lyrics.toggle(PlayerPane.Queue)
        assertEquals(PlayerPane.Queue, queue.open)
        assertEquals(PlayerPane.Queue, queue.displayed)
        val closed = queue.toggle(PlayerPane.Queue)
        assertEquals(null, closed.open)
        assertEquals(PlayerPane.Queue, closed.displayed)
        assertEquals(PlayerPane.Lyrics, lyrics.close().displayed)
    }

    @Test fun lyricSelectionSurvivesTracksWithoutLyricsUntilManuallyClosed() {
        val selected = PlayerPaneState().toggle(PlayerPane.Lyrics)
        assertTrue(selected.showsLyrics(hasTrack = true, hasLyrics = true))
        assertFalse(selected.showsLyrics(hasTrack = true, hasLyrics = false))
        assertEquals(PlayerPane.Lyrics, selected.open)
        assertFalse(selected.showsLyrics(hasTrack = false, hasLyrics = true))
        assertTrue(selected.showsLyrics(hasTrack = true, hasLyrics = true))
        val closed = selected.toggle(PlayerPane.Lyrics)
        assertFalse(closed.showsLyrics(hasTrack = true, hasLyrics = true))
    }

    @Test fun timedPlayerPronunciationUsesWordStartAlignment() {
        val typography = playerLyricTypography(true, 20.dp)
        assertEquals(io.github.zennmn.lyrickt.InlinePronunciationLayout.AMLL, typography.inlinePronunciationLayout)
        assertEquals(20f, typography.leftContentInsetDp!!, 0f)
        assertEquals(20f, typography.rightContentInsetDp!!, 0f)
    }
}
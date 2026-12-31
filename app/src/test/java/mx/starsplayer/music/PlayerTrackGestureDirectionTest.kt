package mx.starsplayer.music

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerTrackGestureDirectionTest {
    @Test fun subSlopMovementDoesNotStartDragging() {
        assertEquals(PlayerTrackGestureDirection.Undecided, playerTrackGestureDirection(4f, -8f, 8f))
        assertEquals(PlayerTrackGestureDirection.Undecided, playerTrackGestureDirection(-8f, 7f, 8f))
    }

    @Test fun horizontalMovementLocksInEitherDirectionDespiteVerticalJitter() {
        assertEquals(PlayerTrackGestureDirection.Horizontal, playerTrackGestureDirection(13f, 9f, 8f))
        assertEquals(PlayerTrackGestureDirection.Horizontal, playerTrackGestureDirection(-13f, -9f, 8f))
    }

    @Test fun verticalAndAmbiguousDiagonalMovementDoNotSeek() {
        assertEquals(PlayerTrackGestureDirection.Vertical, playerTrackGestureDirection(9f, 13f, 8f))
        assertEquals(PlayerTrackGestureDirection.Vertical, playerTrackGestureDirection(-9f, -13f, 8f))
        assertEquals(PlayerTrackGestureDirection.Vertical, playerTrackGestureDirection(13f, 13f, 8f))
    }
}
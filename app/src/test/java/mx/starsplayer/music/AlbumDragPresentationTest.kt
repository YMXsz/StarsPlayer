package mx.starsplayer.music

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AlbumDragPresentationTest {
    @Test fun aGestureStaysOnItsAxisAndShrinksGradually() {
        val side = albumDragPose(AlbumDragStage(.50f, 0f, false), 400f, 800f, 1f, true)
        val down = albumDragPose(AlbumDragStage(.45f, 0f, true), 400f, 800f, 1f, true)
        assertEquals(200f, side.offset.x, .001f)
        assertEquals(360f, down.offset.y, .001f)
        assertTrue(side.scale in .75f..1f && down.scale in .75f..1f)
        assertTrue(side.offset.y < side.offset.x && down.offset.x < down.offset.y)
    }

    @Test fun shadowBelongsToTheDraggedCardAndFadesOnClose() {
        fun pose(stage: AlbumDragStage?) = albumDragPose(stage, 400f, 800f, 1f, true)
        for (vertical in listOf(false, true)) {
            val tracking = pose(AlbumDragStage(.42f, 0f, vertical))
            val close = pose(AlbumDragStage(.42f, .65f, vertical))
            assertTrue(tracking.shadow > close.shadow && close.shadow > 0f)
            assertEquals(0f, pose(AlbumDragStage(.42f, 1f, vertical)).shadow, .001f)
        }
        assertEquals(0f, pose(null).shadow, .001f)
    }

    @Test fun anchoredReleaseTakesADirectPathFromFingerToThumbnailWithoutReversing() {
        for (vertical in listOf(false, true)) {
            for (pull in listOf(.12f, .42f, .85f)) {
                val cover = Offset(105f, 230f)
                val thumbnail = Offset(345f, 520f)
                val start = albumDragPose(AlbumDragStage(pull, 0f, vertical), 400f, 800f, 1f, true)
                val startPosition = cover * start.scale + start.offset
                for (step in 0..10) {
                    val finish = step / 10f
                    val pose = albumDragPose(AlbumDragStage(pull, finish, vertical), 400f, 800f, 1f, true)
                    val inner = albumAnchoredFlightProgress(finish, pose.scale)
                    val actual = (cover * inner + thumbnail * (1f - inner)) * pose.scale + pose.offset
                    val expected = startPosition * (1f - finish) + thumbnail * finish
                    assertEquals(expected.x, actual.x, .001f)
                    assertEquals(expected.y, actual.y, .001f)
                }
            }
        }
    }

    @Test fun directDragKeepsTheTouchedPointUnderTheFingerOnBothAxes() {
        val contact = AlbumDragContact(Offset(-73f, 280f), Offset(200f, 270f), .35f)
        val pose = albumDragPose(AlbumDragStage(contact.pull, 0f, true, contact), 400f, 800f, 1f, true)
        val point = contact.pivot * pose.scale + pose.offset
        assertEquals(contact.pivot.x + contact.travel.x, point.x, .001f)
        assertEquals(contact.pivot.y + contact.travel.y, point.y, .001f)
        assertTrue(pose.scale < .8f)
        val canceled = contact.scaled(0f)
        val rest = albumDragPose(AlbumDragStage(0f, 0f, true, canceled), 400f, 800f, 1f, true)
        assertEquals(1f, rest.scale, .001f)
        assertEquals(Offset.Zero, rest.offset)
    }

    @Test fun twoDimensionalCommitFliesDirectlyFromReleasedPoseToThumbnail() {
        for (vertical in listOf(true, false)) {
            val contact = AlbumDragContact(Offset(145f, 200f), Offset(150f, 120f), .4f)
            val cover = Offset(105f, 230f)
            val thumbnail = Offset(345f, 520f)
            val original = albumDragPose(AlbumDragStage(contact.pull, 0f, vertical, contact), 400f, 800f, 1f, true)
            val start = cover * original.scale + original.offset
            for (step in 0..10) {
                val finish = step / 10f
                val pose = albumDragPose(AlbumDragStage(contact.pull, finish, vertical, contact), 400f, 800f, 1f, true)
                val t = albumAnchoredFlightProgress(finish, pose.scale)
                val actual = (cover * t + thumbnail * (1f - t)) * pose.scale + pose.offset
                val expected = start * (1f - finish) + thumbnail * finish
                assertEquals(expected.x, actual.x, .001f)
                assertEquals(expected.y, actual.y, .001f)
            }
        }
    }

    @Test fun normalPullClosesOnlyBeyondOneQuarterAtRelease() {
        val viewport = 800f
        assertEquals(false, albumPullShouldClose(199f, viewport, 500f, 1000f))
        assertEquals(false, albumPullShouldClose(200f, viewport, 0f, 1000f))
        assertTrue(albumPullShouldClose(201f, viewport, -500f, 1000f))
        assertEquals(false, albumPullShouldClose(400f, viewport, null, 1000f))
    }

    @Test fun fastDownwardFlingCanCloseBeforeQuarterScreen() {
        assertTrue(albumPullShouldClose(50f, 800f, 1100f, 1000f))
        assertEquals(false, albumPullShouldClose(50f, 800f, -1100f, 1000f))
        assertEquals(false, albumPullShouldClose(0f, 800f, 1100f, 1000f))
    }
}
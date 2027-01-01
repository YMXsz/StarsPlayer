package mx.starsplayer.music

import androidx.compose.ui.unit.dp
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Test

class SearchAlbumCardMotionTest {
    @Test fun coverOriginOpeningHasTimeToLandBeforeHostRetires() {
        assertEquals(PairedPageMotionMillis, AlbumCardOpenMillis)
        assertEquals(PairedPageMotionMillis, AlbumCardCloseMillis)
        assertEquals(70, AlbumCardEnterHostMillis - AlbumCardOpenMillis)
    }
    @Test fun centeredCardIntentIsOneShotAndTabSpecific() {
        val motion = AlbumCardMotion()
        motion.requestCentered("hubGenre:rock")
        org.junit.Assert.assertTrue(motion.consumeCenteredRequest("hubGenre:rock"))
        org.junit.Assert.assertFalse(motion.consumeCenteredRequest("hubGenre:rock"))
        motion.setCentered("search", "hubGenre:rock", true)
        org.junit.Assert.assertTrue(motion.isCentered("search", "hubGenre:rock"))
        org.junit.Assert.assertFalse(motion.isCentered("browse", "hubGenre:rock"))
        motion.setCentered("browse", "hubGenre:rock", false)
        org.junit.Assert.assertTrue(motion.isCentered("search", "hubGenre:rock"))
        motion.setCentered("search", "hubGenre:rock", false)
        org.junit.Assert.assertFalse(motion.isCentered("search", "hubGenre:rock"))
    }
    @Test fun scrolledReturnStartsAtTheVisibleCoverNotTheDefaultHeader() {
        val resting = Rect(160f, 300f, 900f, 1040f)
        val anchor = Rect(60f, 550f, 180f, 670f)
        val scrolled = checkNotNull(albumScrolledReturnCover(resting, -420, -300, 2400f))
        assertEquals(Rect(160f, -120f, 900f, 620f), scrolled)
        assertEquals(scrolled, albumCoverFlightBounds(anchor, scrolled, 1f, returning = true))
        assertEquals(anchor, albumCoverFlightBounds(anchor, scrolled, 0f, returning = true))
        val landed = albumPageTransform(anchor, scrolled, 0f).map(scrolled.topLeft)
        assertEquals(anchor.left, landed.x, .001f)
        assertEquals(anchor.top, landed.y, .001f)
    }

    @Test fun offscreenCoverDoesNotReappearDuringDismissal() {
        val resting = Rect(160f, 300f, 900f, 1040f)
        assertEquals(null, albumScrolledReturnCover(resting, null, -300, 2400f))
        assertEquals(null, albumScrolledReturnCover(resting, -1040, -300, 2400f))
        assertEquals(resting, albumScrolledReturnCover(resting, 0, -300, 2400f))
        assertEquals(resting.translate(Offset(0f, 65f)),
            albumScrolledReturnCover(resting, 0, -300, 2400f, 65f))
    }
    @Test fun pageClipKeepsTheExactNativeRoundedOutline() {
        val viewport = Rect(63f, 92f, 850f, 1120f)
        val shape = AlbumPageClipShape(viewport, 17.5f)
        val outline = shape.createOutline(androidx.compose.ui.geometry.Size(1260f, 2800f),
            androidx.compose.ui.unit.LayoutDirection.Ltr, androidx.compose.ui.unit.Density(3f))
        assertEquals(androidx.compose.ui.graphics.Outline.Rounded(
            androidx.compose.ui.geometry.RoundRect(viewport, androidx.compose.ui.geometry.CornerRadius(17.5f))), outline)
    }
    @Test fun albumBodyStaysFixedInTheUniformPageTransform() {
        val from = Rect(63f, 540f, 183f, 660f)
        val cover = Rect(165f, 324f, 915f, 1074f)
        val caption = Offset(200f, 1125f)
        val start = albumPageTransform(from, cover, 0f)
        assertEquals(from.left, start.map(cover.topLeft).x, .001f)
        assertEquals(from.top, start.map(cover.topLeft).y, .001f)
        assertEquals(from.right, start.map(cover.bottomRight).x, .001f)
        for (t in listOf(.15f, .5f, .85f, 1f)) {
            val frame = albumPageTransform(from, cover, t)
            val distance = frame.map(caption) - frame.map(cover.topLeft)
            assertEquals((caption.y - cover.top) * frame.scale, distance.y, .001f)
            assertEquals((caption.x - cover.left) * frame.scale, distance.x, .001f)
        }
        assertEquals(caption, albumPageTransform(from, cover, 1f).map(caption))
    }

    @Test fun returnSlowsDownAndLandsOnTheMeasuredSlot() {
        val slot = Rect(58.5f, 506f, 179.5f, 626f)
        val detail = Rect(168f, 310f, 912f, 1054f)
        assertEquals(slot, albumCoverFlightBounds(slot, detail, albumReturnProgress(0f)))
        assertEquals(detail, albumCoverFlightBounds(slot, detail, albumReturnProgress(1f)))
        val before = albumReturnProgress(.15f)
        val next = albumReturnProgress(.10f)
        val last = albumReturnProgress(.05f)
        org.junit.Assert.assertTrue(before - next > next - last)
        org.junit.Assert.assertTrue(next - last > last)
        org.junit.Assert.assertTrue(albumCoverFlightBounds(slot, detail, next).width > slot.width)
    }

    @Test fun everyCornerFollowsOneStraightPathOnReturn() {
        // The right edge barely moves and the bottom edge should not move at
        // all. The old mix of translation and delayed scaling curved both.
        val slot = Rect(555f, 624f, 1025f, 1094f)
        val detail = Rect(165f, 350f, 909f, 1094f)
        fun corners(rect: Rect) = listOf(rect.left, rect.top, rect.right, rect.bottom)
        val start = corners(detail)
        val end = corners(slot)
        var previous = start
        for (frame in 1..100) {
            val t = albumReturnProgress(1f - frame / 100f)
            val next = corners(albumCoverFlightBounds(slot, detail, t, returning = true))
            for (i in next.indices) {
                assertEquals(end[i] + (start[i] - end[i]) * t, next[i], .001f)
                org.junit.Assert.assertTrue(kotlin.math.abs(next[i] - end[i]) <= kotlin.math.abs(previous[i] - end[i]) + .001f)
            }
            previous = next
        }
        assertEquals(end, previous)
    }

    @Test fun committedDragUsesTheSameEasingAsAnOrdinaryReturn() {
        for (pull in listOf(0f, .15f, .45f, .85f)) {
            assertEquals(0f, albumCommittedReleaseProgress(1f - pull, pull), .0001f)
            assertEquals(1f, albumCommittedReleaseProgress(0f, pull), .0001f)
            for (step in 0..20) {
                val elapsed = step / 20f
                assertEquals(1f - albumReturnProgress(1f - elapsed),
                    albumCommittedReleaseProgress((1f - pull) * (1f - elapsed), pull), .0001f)
            }
        }
    }

    @Test fun coverInterpolatesBetweenItsTwoRoundedShapes() {
        assertEquals(6.dp, albumCoverCornerDp(SearchResultCoverRadius, AlbumDetailCoverRadius, 0f))
        assertEquals(7.dp, albumCoverCornerDp(SearchResultCoverRadius, AlbumDetailCoverRadius, .5f))
        assertEquals(8.dp, albumCoverCornerDp(SearchResultCoverRadius, AlbumDetailCoverRadius, 1f))
        assertEquals(6.dp, albumCoverCornerDp(SearchResultCoverRadius, AlbumDetailCoverRadius, -.2f))
        assertEquals(8.dp, albumCoverCornerDp(SearchResultCoverRadius, AlbumDetailCoverRadius, 1.2f))
    }

    @Test fun searchEntryDoesNotCollideWithAlbumShelf() {
        val album = "hubAlbum:123"
        val search = albumCardRoute(album, "clicked-thumb")
        assertEquals(album, albumContentRoute(search))
        assertEquals(album, albumContentRoute(album))
        assertEquals("hubArtist:test", albumCardRoute("hubArtist:test", "clicked-thumb"))
        org.junit.Assert.assertNotEquals(album, search)
        org.junit.Assert.assertNotEquals(search, albumCardRoute(album, "other-thumb"))
    }

    @Test fun retainedAlbumDoesNotReuseTheThumbnailEntrance() {
        val motion = AlbumCardMotion()
        val route = albumCardRoute("hubAlbum:123", "recent-thumbnail-tap")
        val link = AlbumArtworkLink("recent:123")
        val bounds = Rect(15f, 30f, 55f, 70f)
        motion.arm(route, bounds, SearchResultCoverRadius, link)

        assertEquals(true, motion.canPlayEntrance(route))
        // The navigation host may be mounted after the synchronous push.
        // A fresh tap still starts at zero until explicitly consumed.
        assertEquals(true, motion.canPlayEntrance(route))
        assertEquals(true, motion.consumeEntrance(route))
        // Leaving the tab may cancel the in-flight clock before its first frame.
        assertEquals(false, motion.canPlayEntrance(route))
        assertEquals(false, motion.consumeEntrance(route))
        // The thumbnail origin is still available for returning to Recently Added.
        assertEquals(bounds, motion.source(route))
        val freshTap = albumCardRoute("hubAlbum:123", "second-recent-tap")
        motion.arm(freshTap, bounds, SearchResultCoverRadius, link)
        assertEquals(true, motion.canPlayEntrance(freshTap))
        // Leaving or restoring a tab explicitly settles a pending entrance.
        assertEquals(true, motion.consumeEntrance(freshTap))
        assertEquals(false, motion.canPlayEntrance(freshTap))
        assertEquals(false, motion.canPlayEntrance("hubAlbum:123"))
    }

    @Test fun albumChromeFollowsThePageClockInBothDirections() {
        assertEquals(.3f, albumChromeProgress(.3f, true), .001f)
        assertEquals(.7f, albumChromeProgress(.3f, false), .001f)
        assertEquals(0f, albumChromeProgress(1f, false), .001f)
        assertEquals(1f, albumChromeProgress(0f, false), .001f)
    }

    @Test fun theChosenArtworkHasOneOwnerAndReturnsToItsOwnSlot() {
        val firstCover = AlbumArtworkLink("search:chosen")
        val otherCover = AlbumArtworkLink("recent:same-album")
        assertEquals(true, firstCover.belongsToSource)
        assertEquals(false, firstCover.returnedToSource)
        assertEquals(true, firstCover.claim("detail:1"))
        assertEquals(false, firstCover.belongsToSource)
        assertEquals(true, firstCover.belongsTo("detail:1"))
        assertEquals(true, otherCover.belongsToSource)
        assertEquals(false, firstCover.release("unrelated"))
        assertEquals(true, firstCover.release("detail:1"))
        assertEquals(true, firstCover.belongsToSource)
        assertEquals(true, firstCover.returnedToSource)
        assertEquals(true, firstCover.claim("detail:2"))
        assertEquals(false, firstCover.returnedToSource)
    }
    @Test fun coverDoesNotReturnToThumbnailWhenOpeningOrReturningFromAChildPage() {
        assertEquals(false, albumReturnsToOrigin(true, false))
        assertEquals(true, albumReturnsToOrigin(true, true))
        assertEquals(true, albumReturnsToOrigin(false, false))
        val push = io.github.neoruaa.glasmio.scaffold.GlasmioNavigationOperation.Push
        val pop = io.github.neoruaa.glasmio.scaffold.GlasmioNavigationOperation.Pop
        assertEquals(false, anchoredAlbumNavigationEdge(push, true, false))
        assertEquals(false, anchoredAlbumNavigationEdge(pop, false, true))
        assertEquals(true, anchoredAlbumNavigationEdge(push, false, true))
        assertEquals(true, anchoredAlbumNavigationEdge(pop, true, false))
    }
}
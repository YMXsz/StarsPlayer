package mx.starsplayer.music

import androidx.compose.ui.geometry.Offset

internal data class AlbumDragContact(val travel: Offset, val pivot: Offset, val pull: Float) {
    fun scaled(fraction: Float) = copy(travel = travel * fraction, pull = pull * fraction)
}
internal data class AlbumDragStage(val pull: Float, val finish: Float, val vertical: Boolean, val contact: AlbumDragContact? = null)
internal data class AlbumDragPose(val scale: Float, val offset: Offset, val corner: Float, val alpha: Float, val shadow: Float)

/** Correct for the outer drag scale so the cover moves on a straight path to its slot. */
internal fun albumAnchoredFlightProgress(finish: Float, dragScale: Float): Float =
    (1f - finish / dragScale).coerceIn(0f, 1f)

internal fun albumDragPose(stage: AlbumDragStage?, width: Float, height: Float, side: Float, anchored: Boolean): AlbumDragPose {
    if (stage == null) return AlbumDragPose(1f, Offset.Zero, 0f, 1f, 0f)
    val follow = stage.pull.coerceIn(0f, 1f)
    val remainder = 1f - stage.finish
    // A direct pull is a two-dimensional gesture. Keep the original point on
    // the page under the finger as the whole page shrinks, then interpolate
    // that exact pose to the source thumbnail on a committed release.
    if (anchored && stage.contact != null) {
        val contact = stage.contact
        val shrink = (follow * if (stage.vertical) .72f else .60f).coerceAtMost(.43f)
        val scale = 1f - shrink * remainder
        val offset = (contact.travel + contact.pivot * shrink) * remainder
        return AlbumDragPose(scale, offset, (follow * 6f).coerceIn(0f, 1f) * remainder, 1f,
            (follow * 10f).coerceIn(0f, 1f) * remainder)
    }
    // In the reference the rounded album follows the drag axis first. Only
    // after committing does an anchored card turn back toward its thumbnail.
    val distance = if (anchored) follow * remainder else follow + (1f - follow) * stage.finish
    val shrink = if (anchored) follow.coerceAtMost(.78f) * remainder else distance.coerceAtMost(.78f)
    val scale = 1f - .38f * shrink
    val x = if (stage.vertical) width * (1f - scale) * .5f else side * width * distance
    val y = if (stage.vertical) height * distance else height * (1f - scale) * .40f
    return AlbumDragPose(scale, Offset(x, y), (distance * 6f).coerceIn(0f, 1f),
        if (anchored) 1f else ((1f - stage.finish) * 5f).coerceIn(0f, 1f),
        (follow * 10f).coerceIn(0f, 1f) * remainder)
}
/** A normal pull commits past one quarter; a fresh downward fling can commit sooner. */
internal fun albumPullShouldClose(
    distance: Float, viewportHeight: Float, releaseVelocity: Float?, flingVelocity: Float,
): Boolean = viewportHeight > 0f && distance > 0f && releaseVelocity != null &&
    (distance > viewportHeight * .25f || releaseVelocity > flingVelocity)
package mx.starsplayer.music

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.ui.Modifier
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset

internal const val TrackItemFadeInMillis = 180
internal const val TrackItemFadeOutMillis = 160

private val trackItemFadeIn = tween<Float>(TrackItemFadeInMillis)
private val trackItemFadeOut = tween<Float>(TrackItemFadeOutMillis)
private val trackItemPlacement = spring<IntOffset>(dampingRatio = 0.9f, stiffness = 560f)

@Composable
internal fun LazyItemScope.animateTrackItem(fadeIn: Boolean = true, move: Boolean = true): Modifier =
    (if (!LocalStarsPlacementAnimations.current) Modifier else Modifier.animateItem(
        fadeInSpec = trackItemFadeIn.takeIf { fadeIn },
        fadeOutSpec = trackItemFadeOut,
        placementSpec = trackItemPlacement.takeIf { move && LocalLibrarySearchLayout.current?.placementLocked != true },
    )).tabletCollectionMaskRow()

@Composable
internal fun LazyGridItemScope.animateTrackItem(fadeIn: Boolean = true, move: Boolean = true): Modifier =
    (if (!LocalStarsPlacementAnimations.current) Modifier else Modifier.animateItem(
        fadeInSpec = trackItemFadeIn.takeIf { fadeIn },
        fadeOutSpec = trackItemFadeOut,
        placementSpec = trackItemPlacement.takeIf { move && LocalLibrarySearchLayout.current?.placementLocked != true },
    )).tabletCollectionMaskRow()
/** Row-chunked grids retain the row key if an item is appended to that row.
 * Animate only newly inserted cards in an already measured row, not its
 * initial contents or lazy items returning after scrolling. */
@Composable
internal fun <K> rememberPreviouslyPresentedRowKeys(keys: List<K>): Set<K> {
    val previous = remember { arrayOf(keys.toSet()) }
    val presented = previous[0]
    SideEffect { if (presented.size != keys.size || !presented.containsAll(keys)) previous[0] = keys.toSet() }
    return presented
}

@Composable
internal fun Modifier.animateRowInsertion(inserted: Boolean): Modifier {
    val enabled = LocalStarsPlacementAnimations.current
    if (!remember { enabled && inserted }) return this
    val opacity = remember { Animatable(0f) }
    LaunchedEffect(enabled) {
        if (enabled) opacity.animateTo(1f, trackItemFadeIn) else opacity.snapTo(1f)
    }
    return graphicsLayer { alpha = opacity.value }
}
package mx.starsplayer.music

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import io.github.neoruaa.glasmio.ui.GlasmioMixedText as Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.icons.SfIcon

internal fun showMediaCatalogLoading(
    hasPermission: Boolean,
    catalogReady: Boolean,
    hasVisibleCatalog: Boolean,
): Boolean = hasPermission && !catalogReady && !hasVisibleCatalog

// Home and Browse also have independently prepared asynchronous feeds.
// Keep the catalog loader until the first real feed (and Browse discovery)
// is ready, but never obscure a usable older feed during reindexing.
internal fun showPageContentLoading(
    catalogLoading: Boolean,
    hasPermission: Boolean,
    hasCatalogSongs: Boolean,
    route: String,
    homeFeedReady: Boolean,
    browseFeedReady: Boolean,
    browseDiscoveryReady: Boolean,
    searchLandingReady: Boolean = true,
): Boolean = catalogLoading || (hasPermission && hasCatalogSongs && when (route) {
    "home" -> !homeFeedReady
    "browse" -> !browseFeedReady || !browseDiscoveryReady
    "search" -> !searchLandingReady
    else -> false
})
@Composable
internal fun RootTabLoadingContent(state: LazyListState, top: Dp, bottom: Dp) {
    LazyColumn(
        Modifier.fillMaxSize(), state, contentPadding = PaddingValues(top = top, bottom = bottom),
        userScrollEnabled = false,
    ) {
        // The regular root title remains pinned to the same list slot while loading.
        item(RootTabTitleSlot) { GlobalLoadingPage(Modifier.fillParentMaxSize()) }
    }
}

@Composable
internal fun GlobalLoadingPage(
    modifier: Modifier = Modifier.fillMaxSize(),
    label: Int? = R.string.hub_loading_music,
    tone: Color = GlasmioTheme.colors.secondaryContent,
) {
    Box(modifier.padding(pagePlaceholderPadding()), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val spin = rememberInfiniteTransition(label = "mediaLibraryLoading").animateFloat(
                initialValue = 0f, targetValue = 8f,
                animationSpec = infiniteRepeatable(tween(800, easing = LinearEasing)),
                label = "loadingSpoke",
            )
            // Use the existing eight-spoke Glasmio glyph, with a rotating
            // opacity trail so its shape stays stationary as each spoke lights up.
            SfIcon(
                "progress.indicator", contentDescription = null, tint = tone, size = 31.dp,
                modifier = Modifier.semantics {
                    progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
                }.graphicsLayer {
                    rotationZ = (spin.value.toInt() % 8) * 45f
                    compositingStrategy = CompositingStrategy.Offscreen
                }.drawWithCache {
                    val trail = Brush.sweepGradient(
                        0f to Color.White.copy(alpha = .38f),
                        .68f to Color.White.copy(alpha = .44f),
                        .86f to Color.White.copy(alpha = .87f),
                        .93f to Color.White.copy(alpha = .78f),
                        1f to Color.White.copy(alpha = .38f),
                    )
                    onDrawWithContent {
                        drawContent()
                        drawRect(trail, blendMode = BlendMode.DstIn)
                    }
                },
            )
            if (label != null) {
                Spacer(Modifier.height(3.dp))
                Text(stringResource(label), color = tone, fontSize = 13.sp, lineHeight = 17.sp)
            }
        }
    }
}

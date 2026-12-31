package mx.starsplayer.music

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.graphics.Color
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop
import io.github.neoruaa.glasmio.glass.NativeControlLensStyle
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.ui.GlasmioSegmentedControl
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.Dp
import io.github.neoruaa.glasmio.icons.GlasmioIconResolver
import io.github.neoruaa.glasmio.icons.LocalGlasmioIconResolver
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.scaffold.GlasmioNavigationBarWithTrailingItem
import io.github.neoruaa.glasmio.ui.LocalGlasmioHorizontalNavigationLabels
import io.github.neoruaa.glasmio.ui.GlasmioTabItem

/** The only app bottom Tab bar. Layout/gesture state comes from the navigation host. */
@Composable
internal fun StarsBottomTabs(
    modifier: Modifier,
    landscape: Boolean,
    selected: String,
    compactProgress: State<Float>,
    compactSize: Dp,
    onSelected: (String) -> Unit,
    onReselect: (String) -> Unit,
    onExpand: () -> Unit,
) {
    val homeIcon = ImageVector.vectorResource(R.drawable.tab_home)
    val browseIcon = ImageVector.vectorResource(R.drawable.tab_browse)
    val libraryIcon = ImageVector.vectorResource(R.drawable.tab_library)
    val searchIcon = ImageVector.vectorResource(R.drawable.tab_search)
    val resolver = remember(homeIcon, browseIcon, libraryIcon, searchIcon) {
        GlasmioIconResolver { name ->
            when (name) {
                "stars.tab.home" -> homeIcon
                "stars.tab.browse" -> browseIcon
                "stars.tab.library" -> libraryIcon
                "stars.tab.search" -> searchIcon
                else -> null
            }
        }
    }
    val home = stringResource(R.string.tab_home)
    val browse = stringResource(R.string.tab_browse)
    val library = stringResource(R.string.tab_library)
    val search = stringResource(R.string.tab_search)
    val items = remember(home, browse, library) {
        listOf(GlasmioTabItem("home", home, SfSymbol.StarsTabHome),
            GlasmioTabItem("browse", browse, SfSymbol.StarsTabBrowse),
            GlasmioTabItem("library", library, SfSymbol.StarsTabLibrary))
    }
    val trailing = remember(search) { GlasmioTabItem("search", search, SfSymbol.StarsTabSearch) }
    CompositionLocalProvider(
        LocalGlasmioIconResolver provides resolver,
        LocalGlasmioHorizontalNavigationLabels provides landscape,
    ) {
        GlasmioNavigationBarWithTrailingItem(
            modifier = modifier, items = items, trailingItem = trailing, detachTrailingItem = false,
            selectedKey = selected, onReselect = onReselect, onSelected = onSelected, onExpand = onExpand,
            compactProgress = compactProgress, compactSize = compactSize,
        )
    }
}

/** Shared two-option search Tab; custom rail optics are supplied by the owning glass backdrop. */
@Composable
internal fun StarsSearchScopeTabs(
    inLibrary: Boolean, onScope: (Boolean) -> Unit, height: Dp, enabled: Boolean,
    appLabel: Int, libraryLabel: Int, indicatorBackdrop: Backdrop? = null,
) {
    val all = stringResource(appLabel)
    val library = stringResource(libraryLabel)
    val items = remember(all, library) { listOf(false to all, true to library) }
    val optics = indicatorBackdrop != null
    GlasmioSegmentedControl(items, inLibrary, onScope, Modifier.fillMaxWidth(),
        backdrop = indicatorBackdrop ?: LocalGlassBackdrop.current,
        height = height, enabled = enabled,
        lensStyle = if (optics) NativeControlLensStyle.TabBarIndicator else NativeControlLensStyle.SegmentedIndicator,
        restingIndicatorColor = if (optics) GlasmioTheme.colors.content.copy(alpha = .085f) else Color.Unspecified,
        drawTrackFill = !optics,
    )
}

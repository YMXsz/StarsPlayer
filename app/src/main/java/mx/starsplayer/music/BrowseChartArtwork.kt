package mx.starsplayer.music

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.sin

internal data class BrowseChartActions(val share: () -> Unit, val play: (Boolean) -> Unit,
    val canAdd: Boolean, val add: () -> Unit)

/** Card and full-page hero share the same color family and tessellation.
 * Only the visible detail animates; the shelf has no per-frame work. */
internal fun browseChartPalette(shelf: HubShelf): PlaylistPagePalette = when (shelf) {
    HubShelf.FreshChart -> PlaylistPagePalette(Color(0xFF086EFF), Color(0xFF644AFF), Color(0xFF1544B5))
    HubShelf.RecentHot -> PlaylistPagePalette(Color(0xFFFF4E10), Color(0xFFFF9B20), Color(0xFFAD3514))
    HubShelf.WeekChart -> PlaylistPagePalette(Color(0xFF00A59C), Color(0xFF43D4CE), Color(0xFF006A70))
    HubShelf.MonthChart -> PlaylistPagePalette(Color(0xFF9635DE), Color(0xFFE16DF1), Color(0xFF622199))
    HubShelf.YearChart -> PlaylistPagePalette(Color(0xFFFF070B), Color(0xFFFF6F80), Color(0xFFBE1718))
    else -> PlaylistPagePalette(Color(0xFF275A82), Color(0xFF3B92AA), Color(0xFF1B354D))
}

internal fun browseChartPaletteForRoute(route: String): PlaylistPagePalette? =
    HubShelf.byRoute[route]?.takeIf { it in browseChartShelves }?.let(::browseChartPalette)

@Composable
internal fun BrowseChartField(shelf: HubShelf, modifier: Modifier, active: Boolean = false) {
    val palette = remember(shelf) { browseChartPalette(shelf) }
    val phase = remember(shelf) { mutableFloatStateOf(0f) }
    val base = remember(palette) { Brush.linearGradient(listOf(palette.left, palette.bottom)) }
    LaunchedEffect(shelf, active) {
        if (!active) return@LaunchedEffect
        var previous = 0L
        while (true) withFrameNanos { frame ->
            if (previous != 0L) phase.floatValue = (phase.floatValue + (frame - previous).coerceAtMost(50_000_000L) / 5_000_000_000f) % 1f
            previous = frame
        }
    }
    Canvas(modifier) {
        drawRect(base)
        val side = size.width / 6f
        val h = size.height / 6f
        for (y in 0..5) for (x in 0..5) {
            val motion = (.5f + .5f * sin((phase.floatValue * 6.283185f + x * .72f - y * .3f)))
            val edge = (x / 5f) * (1f - y / 7f)
            val opacity = (edge * (.20f + motion * .20f) + ((x * 3 + y * 5) % 4) * .022f).coerceIn(0f, .48f)
            drawRect(palette.right.copy(alpha = opacity), Offset(x * side,y * h), Size(side+.5f,h+.5f))
        }
    }
}

@Composable
internal fun BrowseChartCover(chart: BrowseChart, modifier: Modifier) {
    val title = stringResource(chart.shelf.label)
    val year = java.time.LocalDate.now().year
    BoxWithConstraints(modifier) {
        BrowseChartField(chart.shelf, Modifier.fillMaxSize())
        val width = maxWidth.value
        val topSize = (width * .092f).coerceIn(9f, 21f).dp
        val top100 = chart.capacity == 100
        Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(horizontal = 8.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(if (top100) R.drawable.ic_chart_top_100 else R.drawable.ic_chart_top_20),
                "Top ${chart.capacity}", Modifier.size(topSize * (if (top100) 3.3227f else 2.95165f), topSize))
            RecommendationBrandMark(Modifier, topSize * .68f, iconOnly = width < 100f)
        }
        Column(Modifier.align(Alignment.BottomStart).padding(start = 9.dp, end = 7.dp, bottom = 8.dp)) {
            if (chart.shelf == HubShelf.YearChart) {
                MixedMusicText(title, color = Color.White, fontSize = (width * .102f).sp,
                    fontWeight = FontWeight.SemiBold, maxLines = 1)
                MixedMusicText(year.toString(), color = Color.White, fontSize = (width * .32f).sp,
                    lineHeight = (width * .33f).sp, fontWeight = FontWeight.Medium, maxLines = 1)
            } else MixedMusicText(title, color = Color.White,
                fontSize = (width * .16f).coerceIn(16f, 35f).sp,
                lineHeight = (width * .175f).sp, fontWeight = FontWeight.Bold, maxLines = 2,
                overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Follow the editorial description format, but use this player's actual
 * calendar period instead of hard-coding the dates from the reference. */
@Composable
internal fun browseChartDescription(shelf: HubShelf, date: java.time.LocalDate): String {
    val start = browseChartPeriodStart(shelf, date)
    if (start == null) return stringResource(
        if (shelf == HubShelf.FreshChart) R.string.browse_chart_fresh_description else R.string.browse_chart_hot_description)
    val locale = LocalConfiguration.current.locales[0] ?: java.util.Locale.ROOT
    val chinese = locale.language == "zh"
    val full = java.time.format.DateTimeFormatter.ofPattern(
        if (chinese) "yyyy 年 M 月 d 日" else "MMMM d, yyyy", locale)
    val short = java.time.format.DateTimeFormatter.ofPattern(
        if (chinese) "M 月 d 日" else "MMMM d", locale)
    val title = when (shelf) {
        HubShelf.YearChart -> stringResource(R.string.browse_chart_year_description_title, date.year)
        HubShelf.MonthChart -> stringResource(R.string.browse_chart_month_description_title)
        else -> stringResource(R.string.browse_chart_week_description_title)
    }
    return stringResource(R.string.browse_chart_period_description,
        title, start.format(full), date.format(if (start.year == date.year) short else full))
}

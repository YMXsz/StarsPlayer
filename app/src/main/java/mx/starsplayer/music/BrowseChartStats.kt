package mx.starsplayer.music

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** Actual starts, aggregated per song. Periods follow the device's calendar;
 * the separate recent history stays bounded for Home and other UI. */
internal data class ChartTrackStats(
    val total: Long, val lastAtMs: Long, val week: Long, val month: Long, val year: Long,
    val hot: Long = 1L,
) {
    fun encode(): String = listOf(total, lastAtMs, week, month, year, hot).joinToString(":")
}

internal fun decodeChartTrackStats(raw: String?): ChartTrackStats? {
    val fields = raw?.split(':')?.map { it.toLongOrNull() ?: return null } ?: return null
    if (fields.size !in 5..6 || fields[0] <= 0 || fields[1] <= 0 ||
        fields.drop(2).any { it < 0 || it > fields[0] }) return null
    return ChartTrackStats(fields[0], fields[1], fields[2], fields[3], fields[4], fields.getOrNull(5) ?: 1L)
}

private fun localChartDate(atMs: Long, zone: ZoneId) = Instant.ofEpochMilli(atMs).atZone(zone).toLocalDate()
private fun chartWeek(date: LocalDate) = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
private fun nextCount(count: Long) = if (count == Long.MAX_VALUE) count else count + 1

internal const val ChartHotInactivityMs = 7L * 24 * 60 * 60 * 1000
internal const val ChartFreshCandidateLimit = 50
internal const val ChartMinimumTracks = 5

/** Old lifetime aggregates cannot establish a continuous hot streak. Recover
 * the provable streak from actual starts and the old last-week count. */
internal fun migrateLegacyChartHot(stats: ChartTrackStats, recorded: ChartTrackStats?): ChartTrackStats =
    stats.copy(hot = maxOf(1L, stats.week, if (recorded?.lastAtMs == stats.lastAtMs) recorded.hot else 0L).coerceAtMost(stats.total))

/** Refresh exactly when an active hot streak expires or the calendar rolls over. */
internal fun nextChartBoundary(now: Long, stats: Map<Long, ChartTrackStats>, zone: ZoneId = ZoneId.systemDefault()): Long {
    val midnight = localChartDate(now, zone).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    return stats.values.asSequence().filter { it.hot > 0 && it.lastAtMs <= now }
        .map { it.lastAtMs + ChartHotInactivityMs }.filter { it > now }.minOrNull()?.coerceAtMost(midnight) ?: midnight
}

internal fun recordChartStart(previous: ChartTrackStats?, now: Long, zone: ZoneId = ZoneId.systemDefault()): ChartTrackStats {
    if (previous == null) return ChartTrackStats(1, now, 1, 1, 1)
    val old = localChartDate(previous.lastAtMs, zone)
    val date = localChartDate(now, zone)
    return ChartTrackStats(nextCount(previous.total), now,
        if (chartWeek(old) == chartWeek(date)) nextCount(previous.week) else 1,
        if (YearMonth.from(old) == YearMonth.from(date)) nextCount(previous.month) else 1,
        if (old.year == date.year) nextCount(previous.year) else 1,
        if (now - previous.lastAtMs in 0 until ChartHotInactivityMs) nextCount(previous.hot) else 1)
}

internal fun chartStatsFromPlays(plays: List<BrowsePlay>, zone: ZoneId = ZoneId.systemDefault()): Map<Long, ChartTrackStats> =
    buildMap {
        plays.filter { it.id > 0 && it.atMs > 0 }.sortedBy(BrowsePlay::atMs).forEach { play ->
            put(play.id, recordChartStart(get(play.id), play.atMs, zone))
        }
    }

internal fun ChartTrackStats.countFor(shelf: HubShelf, now: Long, zone: ZoneId): Long {
    if (lastAtMs > now) return 0
    val last = localChartDate(lastAtMs, zone)
    val date = localChartDate(now, zone)
    return when (shelf) {
        HubShelf.FreshChart -> total
        HubShelf.RecentHot -> if (now - lastAtMs < ChartHotInactivityMs) hot else 0
        HubShelf.WeekChart -> if (chartWeek(last) == chartWeek(date)) week else 0
        HubShelf.MonthChart -> if (YearMonth.from(last) == YearMonth.from(date)) month else 0
        HubShelf.YearChart -> if (last.year == date.year) year else 0
        else -> 0
    }
}

internal val browseChartShelves = listOf(HubShelf.FreshChart, HubShelf.RecentHot,
    HubShelf.WeekChart, HubShelf.MonthChart, HubShelf.YearChart)

internal fun browseChartLimit(shelf: HubShelf): Int = when (shelf) {
    HubShelf.FreshChart, HubShelf.RecentHot -> 20
    HubShelf.WeekChart, HubShelf.MonthChart, HubShelf.YearChart -> 100
    else -> 20
}

internal fun browseChartPeriodStart(shelf: HubShelf, date: LocalDate): LocalDate? = when (shelf) {
    HubShelf.WeekChart -> chartWeek(date)
    HubShelf.MonthChart -> date.withDayOfMonth(1)
    HubShelf.YearChart -> date.withDayOfYear(1)
    else -> null
}

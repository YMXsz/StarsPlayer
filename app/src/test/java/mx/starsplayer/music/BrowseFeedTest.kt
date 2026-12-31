package mx.starsplayer.music

import org.junit.Assert.*
import org.junit.Test

class BrowseFeedTest {
    private val now = 2_000_000_000_000L
    private fun song(id: Long, album: Long, artist: String, year: Int = 2025, added: Long = id) =
        DeviceSong(id, "Track $id", listOf(artist), 1000, album, "Album $album", added, year = year)

    @Test fun rankUsesActualFrequencyBeforeRecencyAndExcludesExpiredOrMissing() {
        val a = song(1, 10, "A")
        val b = song(2, 20, "B")
        val c = song(3, 10, "A")
        val old = song(4, 40, "C")
        val catalog = HubCatalog(listOf(a,b,c,old))
        val plays = listOf(BrowsePlay(2, now), BrowsePlay(1, now-1), BrowsePlay(1, now-2),
            BrowsePlay(3, now-3), BrowsePlay(4, now-31L*24*60*60*1000), BrowsePlay(999, now))
        val feed = buildBrowseFeed(catalog, emptyList(), plays, now)
        assertEquals(R.string.browse_hot, feed.spotlightLabel)
        assertEquals(listOf(1L,2L,3L), feed.spotlight.map { it.id })
        assertEquals(listOf(10L,20L), feed.frequentAlbums.map { it.cover.albumId })
    }

    @Test fun noInventedListeningCountsAndFallbackUsesLocalDateAdded() {
        val a = song(1, 10, "A", 2024, 20)
        val b = song(2, 20, "B", 0, 30)
        val c = song(3, 30, "C", 2026, 10)
        val catalog = HubCatalog(listOf(a,b,c))
        val empty = buildBrowseFeed(catalog, emptyList(), emptyList(), now)
        assertEquals(R.string.browse_added_songs, empty.spotlightLabel)
        assertEquals(listOf(2L,1L,3L), empty.spotlight.map { it.id })
        assertTrue(empty.frequentAlbums.isEmpty())
        assertEquals(listOf(30L,10L), empty.releases.map { it.cover.albumId })
        val legacy = buildBrowseFeed(catalog, listOf(c,a), emptyList(), now)
        assertEquals(R.string.hub_recently_played, legacy.spotlightLabel)
        assertEquals(listOf(3L,1L), legacy.spotlight.map { it.id })
    }

    @Test fun recentPlayEventsBoundedAndRepeatPlaysRetained() {
        var plays = emptyList<BrowsePlay>()
        repeat(105) { plays = recordBrowsePlay(plays, 7L, now + it) }
        assertEquals(100, plays.size)
        assertEquals(now+104, plays.first().atMs)
        assertEquals(now+5, plays.last().atMs)
        assertEquals(plays, decodeBrowsePlays(encodeBrowsePlays(plays)))
    }
    @Test fun chartsRequireFivePositivePlayCountsAndRespectCalendarPeriods() {
        val zone = java.time.ZoneOffset.UTC
        fun at(s: String) = java.time.Instant.parse(s).toEpochMilli()
        val date = at("2026-12-27T12:00:00Z")
        val songs = (1L..8L).map { song(it, it, "Artist", year = 0) }
        val plays = (1L..5L).map { BrowsePlay(it, date - it) } +
            listOf(BrowsePlay(1, date - 1_000), BrowsePlay(6, at("2026-12-10T10:00:00Z")),
                BrowsePlay(7, at("2026-02-10T10:00:00Z")))
        val stats = chartStatsFromPlays(plays, zone)
        val feed = buildBrowseFeed(HubCatalog(songs), emptyList(), emptyList(), date, stats, zone)
        assertEquals(browseChartShelves, feed.charts.map { it.shelf })
        fun tracks(shelf: HubShelf) = feed.charts.first { it.shelf == shelf }.tracks.map { it.id }
        assertEquals(listOf(1L,2L,3L,4L,5L,6L,7L), tracks(HubShelf.FreshChart))
        assertEquals(listOf(1L,2L,3L,4L,5L), tracks(HubShelf.RecentHot))
        assertEquals(listOf(1L,2L,3L,4L,5L), tracks(HubShelf.WeekChart))
        assertEquals(listOf(1L,2L,3L,4L,5L,6L), tracks(HubShelf.MonthChart))
        assertEquals(listOf(1L,2L,3L,4L,5L,6L,7L), tracks(HubShelf.YearChart))
        val four = buildBrowseFeed(HubCatalog(songs.take(4)), emptyList(), emptyList(), date, stats, zone)
        assertTrue(four.charts.isEmpty())
        val sparse = buildBrowseFeed(HubCatalog(songs), emptyList(), emptyList(), date, stats.filterKeys { it in 1L..4L }, zone)
        assertTrue(sparse.charts.isEmpty())
        val empty = buildBrowseFeed(HubCatalog(songs), songs, emptyList(), date, zone = zone)
        assertTrue(empty.charts.isEmpty())
    }

    @Test fun freshChartRanksOnlyNewestFiftyMediaStoreEntriesThenTakesTwenty() {
        val songs = (1L..60L).map { song(it, it, "Artist", year = if (it <= 10) 2099 else 0, added = it) }
        val plays = buildList {
            // Old tracks are more popular but outside the newest 50.
            repeat(50) { add(BrowsePlay(10, now - it)) }
            for (id in 11L..35L) repeat((id - 10).toInt()) { add(BrowsePlay(id, now - it)) }
        }
        val feed = buildBrowseFeed(HubCatalog(songs), emptyList(), plays, now, chartStatsFromPlays(plays))
        val fresh = feed.charts.first { it.shelf == HubShelf.FreshChart }
        assertEquals((35L downTo 16L).toList(), fresh.tracks.map(DeviceSong::id))
        assertEquals(20, fresh.capacity)
        assertEquals(10L, feed.charts.first { it.shelf == HubShelf.RecentHot }.tracks.first().id)
    }

    @Test fun heatExpiresAtSevenDaysAndNewPlaybackStartsFreshWithoutResettingPeriodTotals() {
        val start = java.time.Instant.parse("2026-12-01T12:00:00Z").toEpochMilli()
        val zone = java.time.ZoneOffset.UTC
        val sixDays = ChartHotInactivityMs - 24L * 60 * 60 * 1000
        var stats = recordChartStart(null, start, zone)
        stats = recordChartStart(stats, start + sixDays, zone)
        stats = recordChartStart(stats, start + 2 * sixDays, zone)
        assertEquals(3L, stats.hot)
        val cutoff = stats.lastAtMs + ChartHotInactivityMs
        assertEquals(3L, stats.countFor(HubShelf.RecentHot, cutoff - 1, zone))
        assertEquals(0L, stats.countFor(HubShelf.RecentHot, cutoff, zone))
        assertEquals(3L, stats.countFor(HubShelf.MonthChart, cutoff, zone))
        assertEquals(cutoff, nextChartBoundary(cutoff - 1, mapOf(1L to stats), zone))
        stats = recordChartStart(stats, cutoff, zone)
        assertEquals(1L, stats.hot)
        assertEquals(4L, stats.total)
        assertEquals(4L, stats.month)
        assertEquals(4L, stats.year)
        assertEquals(1L, stats.countFor(HubShelf.RecentHot, cutoff, zone))
        assertEquals(stats, decodeChartTrackStats(stats.encode()))
    }

    @Test fun migrationUsesKnownRecentStreakRatherThanOldLifetimeCount() {
        val legacy = requireNotNull(decodeChartTrackStats("100:$now:6:20:80"))
        val recent = chartStatsFromPlays(listOf(BrowsePlay(1, now), BrowsePlay(1, now - 5),
            BrowsePlay(1, now - ChartHotInactivityMs - 100))).getValue(1)
        val migrated = migrateLegacyChartHot(legacy, recent)
        assertEquals(6L, migrated.hot)
        assertEquals(100L, migrated.total)
        assertEquals(6L, migrated.week)
        assertEquals(20L, migrated.month)
        assertEquals(80L, migrated.year)
        assertEquals(migrated, decodeChartTrackStats(migrated.encode()))
        assertEquals(6L, migrateLegacyChartHot(legacy, null).hot)
    }


    @Test fun countersSurviveMoreThanHundredStartsAndRollOverByCalendarPeriod() {
        val zone = java.time.ZoneOffset.UTC
        fun at(s: String) = java.time.Instant.parse(s).toEpochMilli()
        val dec = at("2026-12-31T15:00:00Z")
        val jan = at("2027-01-01T15:00:00Z")
        val nextWeek = at("2027-01-04T15:00:00Z")
        var stats = recordChartStart(null, dec, zone)
        repeat(150) { stats = recordChartStart(stats, dec, zone) }
        assertEquals(151L, stats.total)
        assertEquals(151L, stats.countFor(HubShelf.YearChart, dec, zone))
        assertEquals(stats, decodeChartTrackStats(stats.encode()))
        assertEquals(0L, stats.countFor(HubShelf.YearChart, jan, zone))
        assertEquals(151L, stats.countFor(HubShelf.WeekChart, jan, zone))
        stats = recordChartStart(stats, jan, zone)
        assertEquals(152L, stats.total)
        assertEquals(152L, stats.week)
        assertEquals(1L, stats.month)
        assertEquals(1L, stats.year)
        stats = recordChartStart(stats, nextWeek, zone)
        assertEquals(1L, stats.week)
        assertEquals(2L, stats.month)
        assertEquals(2L, stats.year)
    }


    @Test fun capacityIsFixedAndLargePeriodChartsActuallyReturnUpToHundredTracks() {
        val zone = java.time.ZoneOffset.UTC
        val date = java.time.Instant.parse("2026-12-27T12:00:00Z").toEpochMilli()
        val songs = (1L..130L).map { song(it, it, "Artist", 2026) }
        val stats = songs.associate { it.id to recordChartStart(null, date - it.id, zone) }
        val feed = buildBrowseFeed(HubCatalog(songs), emptyList(), emptyList(), date, stats, zone)
        assertEquals(listOf(20, 20, 100, 100, 100), feed.charts.map { it.capacity })
        assertEquals(listOf(20, 20, 100, 100, 100), feed.charts.map { it.tracks.size })
        val sparse = buildBrowseFeed(HubCatalog(songs.take(11)), emptyList(), emptyList(), date, stats, zone)
        assertEquals(listOf(20, 20, 100, 100, 100), sparse.charts.map { it.capacity })
        assertTrue(sparse.charts.all { it.tracks.size == 11 })
        val day = java.time.LocalDate.of(2026, 12, 27)
        assertEquals(java.time.LocalDate.of(2026, 12, 21), browseChartPeriodStart(HubShelf.WeekChart, day))
        assertEquals(java.time.LocalDate.of(2026, 12, 1), browseChartPeriodStart(HubShelf.MonthChart, day))
        assertEquals(java.time.LocalDate.of(2026, 1, 1), browseChartPeriodStart(HubShelf.YearChart, day))
    }

}

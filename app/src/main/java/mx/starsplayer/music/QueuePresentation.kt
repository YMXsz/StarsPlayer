package mx.starsplayer.music

/** A UI window only. It never shortens the playback order or the recommendation pool. */
internal const val MaxDisplayedUpcoming = 100
internal const val MaxPlaybackHistory = 100

internal data class QueuePresentation(
    val normalRows: List<DeviceSong>,
    val autoplayRows: List<DeviceSong>,
    val mergedNormalCount: Int,
) {
    val songs: List<DeviceSong> get() = normalRows + autoplayRows
    val displayedCount: Int get() = normalRows.size + autoplayRows.size + if (mergedNormalCount > 0) 1 else 0
}

internal fun PlaybackQueue.presentation(): QueuePresentation {
    val normal = upcoming
    val overflow = normal.size > MaxDisplayedUpcoming
    val normalRows = if (overflow) normal.take(MaxDisplayedUpcoming - 1) else normal
    val merged = if (overflow) normal.size - normalRows.size else 0
    val remaining = (MaxDisplayedUpcoming - normalRows.size - if (merged > 0) 1 else 0).coerceAtLeast(0)
    // Keep the user's autoplay switch and actual recommendations, but do not let
    // their presentation take slots away from manually queued tracks.
    val autoRows = if (!isRadio && autoplay && repeat == QueueRepeat.Off && remaining > 0)
        autoplayUpcoming.take(remaining) else emptyList()
    return QueuePresentation(normalRows, autoRows, merged)
}
// Retain a small number of departing *visual* slots in their original section.
// A mode change may move a surviving song across sections; never duplicate it.
// The 100-song data window remains unchanged; at most eight temporary outgoing
// rows may coexist while fading (not playable/reorderable queue entries).
internal data class QueueMotionSections(
    val manual: List<DeviceSong>, val normal: List<DeviceSong>, val auto: List<DeviceSong>,
) {
    val songs: List<DeviceSong> get() = manual + normal + auto
    fun withoutDepartures(remove: Set<Long>, latest: Set<Long>): QueueMotionSections {
        fun keep(rows: List<DeviceSong>) = rows.filter { it.id !in remove || it.id in latest }
        return QueueMotionSections(keep(manual), keep(normal), keep(auto))
    }
}

internal fun queueMotionSections(
    ordered: List<DeviceSong>, manualCount: Int, autoIds: Set<Long>,
): QueueMotionSections {
    val manual = ordered.take(manualCount.coerceIn(0, ordered.size))
    val remaining = ordered.drop(manual.size)
    return QueueMotionSections(manual, remaining.filterNot { it.id in autoIds }, remaining.filter { it.id in autoIds })
}

internal fun queueSectionsWithDepartures(previous: QueueMotionSections, live: QueueMotionSections): QueueMotionSections {
    val allLiveIds = live.songs.mapTo(hashSetOf(), DeviceSong::id)
    if (previous.songs.count { it.id !in allLiveIds } > 8) return live
    fun merge(old: List<DeviceSong>, current: List<DeviceSong>): List<DeviceSong> {
        val inSection = current.mapTo(hashSetOf(), DeviceSong::id)
        // A real song still present in another section is a move, not a departure.
        return queueRowsWithDepartures(old.filter { it.id !in allLiveIds || it.id in inSection }, current, inSection)
    }
    return QueueMotionSections(merge(previous.manual, live.manual), merge(previous.normal, live.normal), merge(previous.auto, live.auto))
}

package mx.starsplayer.music

import java.util.Base64

/** Store MediaStore IDs, not artwork or a live player. Restore only after a real media scan. */
internal data class StoredPlaybackSession(
    val order: List<Long>,
    val index: Int,
    val history: List<Long>,
    val removed: Set<Long>,
    val shuffle: Boolean,
    val repeat: QueueRepeat,
    val positionMs: Long,
    val passedHistoryThreshold: Boolean,
    val source: PlaybackQueueSource? = null,
    val autoplay: Boolean = false,
    val autoplayIds: List<Long> = emptyList(),
    val autoplayStarted: Boolean = false,
    val manualQueueIds: Set<Long> = emptySet(),
    val autoplayCleared: Boolean = false,
    val rowSourceKey: String? = null,
    val historyReplayId: Long? = null,
) {
    fun restore(library: List<DeviceSong>): PlaybackQueue? {
        val byId = library.associateBy(DeviceSong::id)
        val current = order.getOrNull(index)?.let(byId::get) ?: return null
        val earlier = order.take(index).mapNotNull(byId::get)
        return PlaybackQueue(
            order = earlier + current + order.drop(index + 1).mapNotNull(byId::get),
            index = earlier.size,
            history = history.takeLast(MaxPlaybackHistory).mapNotNull(byId::get),
            shuffle = shuffle,
            repeat = repeat,
            removedUpcomingIds = removed,
            source = source,
            autoplay = autoplay,
            autoplayUpcoming = if (autoplay && repeat == QueueRepeat.Off) autoplayIds.mapNotNull(byId::get) else emptyList(),
            autoplayStarted = autoplayStarted,
            manualQueueIds = manualQueueIds, autoplayCleared = autoplayCleared, rowSourceKey = rowSourceKey,
            historyReplay = historyReplayId?.let(byId::get),
        )
    }

    fun encode(): String = listOf(
        if (autoplay || autoplayStarted) "3" else if (source == null) "1" else "2", index, positionMs, shuffle, repeat.name, passedHistoryThreshold,
        order.joinToString(","), history.takeLast(MaxPlaybackHistory).joinToString(","), removed.joinToString(","),
    ).let { fields ->
        val origin = source
        val withSource = if (origin == null && fields[0] != "3") fields else fields + listOf(
            origin?.kind?.name.orEmpty(), Base64.getEncoder().encodeToString(origin?.title.orEmpty().toByteArray(Charsets.UTF_8)),
            origin?.originalTrackIds.orEmpty().joinToString(","),
        )
        val base = if (fields[0] == "3") withSource + listOf(autoplay, autoplayIds.joinToString(","), autoplayStarted) else withSource
        val extra = origin?.takeIf { it.radioArtistRoute != null || it.collectionRoute != null || it.libraryOrigin }?.let {
            listOf("v2", it.radioArtistRoute.orEmpty(), it.collectionRoute.orEmpty(), it.libraryOrigin.toString()).joinToString("\t")
        }
        if (extra == null) base else base + Base64.getEncoder().encodeToString(extra.toByteArray(Charsets.UTF_8))
    }.let { fields ->
        if (manualQueueIds.isEmpty() && !autoplayCleared) fields
        else fields + ("queue:" + manualQueueIds.joinToString(",") + ":" + autoplayCleared)
    }.let { fields ->
        if (rowSourceKey == null) fields else fields + ("row:" + Base64.getEncoder().encodeToString(rowSourceKey.toByteArray(Charsets.UTF_8)))
    }.let { fields ->
        if (historyReplayId == null) fields else fields + "replay:$historyReplayId"
    }.joinToString("|")

    companion object {
        fun capture(queue: PlaybackQueue, positionMs: Long, passedHistoryThreshold: Boolean) =
            StoredPlaybackSession(queue.order.map(DeviceSong::id), queue.index,
                queue.history.takeLast(MaxPlaybackHistory).map(DeviceSong::id), queue.removedUpcomingIds, queue.shuffle,
                queue.repeat, positionMs.coerceAtLeast(0L), passedHistoryThreshold, queue.source,
                queue.autoplay, queue.autoplayUpcoming.map(DeviceSong::id), queue.autoplayStarted, queue.manualQueueIds, queue.autoplayCleared, queue.rowSourceKey, queue.historyReplay?.id)

        fun decode(value: String?, progress: String? = null): StoredPlaybackSession? {
            val encodedFields = value?.split('|') ?: return null
            val replay = encodedFields.lastOrNull()?.takeIf { it.startsWith("replay:") }
            val allFields = if (replay == null) encodedFields else encodedFields.dropLast(1)
            val row = allFields.lastOrNull()?.takeIf { it.startsWith("row:") }
            val rawFields = if (row == null) allFields else allFields.dropLast(1)
            val manual = rawFields.lastOrNull()?.takeIf { it.startsWith("queue:") }?.split(':')
            val fields = if (manual == null) rawFields else rawFields.dropLast(1)
            if (!((fields.size == 9 && fields[0] == "1") || (fields.size in 12..13 && fields[0] == "2") || (fields.size in 15..16 && fields[0] == "3"))) return null
            fun ids(field: Int): List<Long>? {
                if (fields[field].isEmpty()) return emptyList()
                return fields[field].split(',').map { it.toLongOrNull() ?: return null }
            }
            val order = ids(6) ?: return null
            val index = fields[1].toIntOrNull()?.takeIf { it in order.indices } ?: return null
            val latest = PlaybackCheckpointProgress.decode(progress)
            val source = if (fields[0] != "1") runCatching {
                val kind = PlaybackSourceKind.valueOf(fields[9])
                val title = String(Base64.getDecoder().decode(fields[10]), Charsets.UTF_8)
                val original = ids(11) ?: error("Invalid source track IDs")
                val extraIndex = if (fields[0] == "3") 15 else 12
                val rawExtra = fields.getOrNull(extraIndex)?.let { String(Base64.getDecoder().decode(it), Charsets.UTF_8) }
                val parts = rawExtra?.split('\t')
                val v2 = parts?.takeIf { it.size == 4 && it[0] == "v2" }
                val station = v2?.get(1)?.takeIf(String::isNotBlank)
                    ?: rawExtra?.takeIf { v2 == null && kind == PlaybackSourceKind.Radio && it.isNotBlank() }
                PlaybackQueueSource(kind, title, original, station,
                    collectionRoute = v2?.get(2)?.takeIf(String::isNotBlank),
                    libraryOrigin = v2?.get(3) == "true").takeIf { title.isNotBlank() }
            }.getOrNull() else null
            return StoredPlaybackSession(
                order, index, ids(7)?.takeLast(MaxPlaybackHistory) ?: return null, ids(8)?.toSet() ?: return null,
                fields[3].toBooleanStrictOrNull() ?: return null,
                QueueRepeat.entries.firstOrNull { it.name == fields[4] } ?: return null,
                latest?.positionMs ?: (fields[2].toLongOrNull()?.takeIf { it >= 0 } ?: return null),
                latest?.passedHistoryThreshold ?: (fields[5].toBooleanStrictOrNull() ?: return null),
                source,
                if (fields[0] == "3") fields[12].toBooleanStrictOrNull() ?: false else false,
                if (fields[0] == "3") ids(13).orEmpty().take(AutoplayLimit) else emptyList(),
                if (fields[0] == "3") fields[14].toBooleanStrictOrNull() ?: false else false,
                manual?.getOrNull(1)?.split(',')?.mapNotNull(String::toLongOrNull)?.toSet().orEmpty(),
                manual?.getOrNull(2) == "true",
                row?.let { runCatching { String(Base64.getDecoder().decode(it.removePrefix("row:")), Charsets.UTF_8) }.getOrNull() },
                replay?.removePrefix("replay:")?.toLongOrNull(),
            )
        }
    }
}

private data class PlaybackCheckpointProgress(val positionMs: Long, val passedHistoryThreshold: Boolean) {
    fun encode() = "$positionMs|$passedHistoryThreshold"

    companion object {
        fun decode(value: String?): PlaybackCheckpointProgress? {
            val fields = value?.split('|', limit = 2) ?: return null
            if (fields.size != 2) return null
            val position = fields[0].toLongOrNull()?.takeIf { it >= 0L } ?: return null
            val passed = fields[1].toBooleanStrictOrNull() ?: return null
            return PlaybackCheckpointProgress(position, passed)
        }
    }
}

internal data class PlaybackCheckpointUpdate(val structure: String?, val progress: String)

/** Queue snapshots are immutable. A timer tick in the same queue needs only the tiny playhead record. */
internal class PlaybackCheckpointCache {
    private var lastQueue: PlaybackQueue? = null
    private var lastStructure: StoredPlaybackSession? = null
    private var lastProgress: PlaybackCheckpointProgress? = null

    fun update(queue: PlaybackQueue, positionMs: Long, passedHistoryThreshold: Boolean): PlaybackCheckpointUpdate? {
        val progress = PlaybackCheckpointProgress(positionMs.coerceAtLeast(0L), passedHistoryThreshold)
        var changedStructure: String? = null
        if (lastQueue !== queue) {
            // Keep the original session readable; it is also the fallback for an absent playhead.
            val structure = StoredPlaybackSession.capture(queue, 0L, false)
            if (lastStructure != structure) {
                lastStructure = structure
                changedStructure = structure.copy(positionMs = progress.positionMs, passedHistoryThreshold = progress.passedHistoryThreshold).encode()
            }
            lastQueue = queue
        }
        if (changedStructure == null && lastProgress == progress) return null
        lastProgress = progress
        return PlaybackCheckpointUpdate(changedStructure, progress.encode())
    }
}

package mx.starsplayer.music

internal enum class QueueRepeat { Off, All, One }

internal enum class QueueModeBadge { RepeatAll, RepeatOne, Shuffle, Autoplay }

/** The queue shortcut describes the current playback mode, not merely
 * the enabled preference for recommendations that may play much later. */
internal fun PlaybackQueue.modeBadge(queueOpen: Boolean): QueueModeBadge? = when {
    queueOpen || current == null || isRadio -> null
    isAutoplayContinuing || (autoplay && repeat == QueueRepeat.Off && autoplayStarted && current?.id !in manualQueueIds) -> QueueModeBadge.Autoplay
    repeat == QueueRepeat.One -> QueueModeBadge.RepeatOne
    repeat == QueueRepeat.All -> QueueModeBadge.RepeatAll
    shuffle -> QueueModeBadge.Shuffle
    else -> null
}

/** Explicit provenance of a collection playback, never guessed from track metadata. */
internal enum class PlaybackSourceKind { Playlist, Album, CuratedPlaylist, Radio, LibrarySong }
internal data class PlaybackQueueSource(
    val kind: PlaybackSourceKind,
    val title: String,
    val originalTrackIds: List<Long> = emptyList(),
    val radioArtistRoute: String? = null,
    val collectionRoute: String? = null,
    val libraryOrigin: Boolean = false,
)

/** New installations start with recommendations enabled; a saved choice wins. */
internal fun initialPlaybackQueue(previousAutoplay: Boolean?): PlaybackQueue =
    PlaybackQueue(autoplay = previousAutoplay ?: true)

internal data class PlaybackQueue(
    val order: List<DeviceSong> = emptyList(),
    val index: Int = 0,
    val history: List<DeviceSong> = emptyList(),
    val shuffle: Boolean = false,
    val repeat: QueueRepeat = QueueRepeat.Off,
    val removedUpcomingIds: Set<Long> = emptySet(),
    val source: PlaybackQueueSource? = null,
    val autoplay: Boolean = false,
    val autoplayUpcoming: List<DeviceSong> = emptyList(),
    val autoplayStarted: Boolean = false,
    val manualQueueIds: Set<Long> = emptySet(),
    val autoplayCleared: Boolean = false,
    val rowSourceKey: String? = null,
    // History replay replaces only the audible current track, not the collection slot.
    val historyReplay: DeviceSong? = null,
) {
    val isRadio get() = source?.kind == PlaybackSourceKind.Radio
    val current get() = historyReplay ?: order.getOrNull(index)

    fun replayHistory(song: DeviceSong): PlaybackQueue =
        if (current == null) this else copy(historyReplay = song)
    val upcoming get() = order.subList((index + 1).coerceAtMost(order.size), order.size)
    // Repeat the edited playback order, not the history or an unmodified library list.
    val displayUpcoming get() = upcoming + autoplayUpcoming
    val manualUpcoming get() = upcoming.takeWhile { it.id in manualQueueIds }
    val hasManualQueue get() = manualUpcoming.isNotEmpty()
    val canPlayLater get() = if (isRadio) hasManualQueue else upcoming.isNotEmpty()
    val continuedUpcoming get() = upcoming.drop(manualUpcoming.size)
    val isAutoplayContinuing get() = !isRadio && autoplay && repeat == QueueRepeat.Off && upcoming.isEmpty() && autoplayUpcoming.isNotEmpty()

    fun toggleAutoplay(): PlaybackQueue = if (isRadio) this else if (autoplay) copy(autoplay = false, autoplayUpcoming = emptyList())
        else copy(autoplay = true, repeat = QueueRepeat.Off, autoplayCleared = false)

    fun cycleRepeat(): PlaybackQueue {
        if (isRadio) return this
        val mode = QueueRepeat.entries[(repeat.ordinal + 1) % QueueRepeat.entries.size]
        return copy(repeat = mode, autoplayUpcoming = if (mode == QueueRepeat.Off) autoplayUpcoming else emptyList())
    }

    // Recommendations are not part of the manually selected collection or its repeat cycle.
    fun replenishAutoplay(library: List<DeviceSong>, reducedSongs: Set<Long> = emptySet()): PlaybackQueue {
        if (isRadio) return replenishRadio(library, reducedSongs)
        if (!autoplay || repeat != QueueRepeat.Off || current == null || autoplayCleared) {
            return if (autoplayUpcoming.isEmpty()) this else copy(autoplayUpcoming = emptyList())
        }
        val available = library.associateBy(DeviceSong::id)
        val occupied = upcoming.mapTo(hashSetOf(), DeviceSong::id).apply { add(current!!.id) }
        val pendingIds = upcoming.mapTo(hashSetOf(), DeviceSong::id)
        val retained = autoplayUpcoming.mapNotNull { available[it.id] }
            .filterNot { it.id in pendingIds || (historyReplay == null && it.id == current?.id) || it.id in removedUpcomingIds }.distinctBy(DeviceSong::id).take(AutoplayLimit)
        if (retained.size == AutoplayLimit) return if (retained == autoplayUpcoming) this else copy(autoplayUpcoming = retained)
        val excluded = occupied + retained.map(DeviceSong::id) + removedUpcomingIds
        val additions = recommendAutoplay(order, current!!, history, library, excluded, AutoplayLimit - retained.size, retained, reducedSongs)
        val next = retained + additions
        return if (next == autoplayUpcoming) this else copy(autoplayUpcoming = next)
    }

    fun rerankAutoplay(library: List<DeviceSong>, reducedSongs: Set<Long>): PlaybackQueue =
        copy(autoplayUpcoming = emptyList()).replenishAutoplay(library, reducedSongs)

    private fun enterAutoplay(position: Int): PlaybackQueue {
        val song = autoplayUpcoming[position]
        val earlier = order.take(index + 1).filterNot { it.id == song.id }.takeLast(200)
        return copy(order = earlier + song, index = earlier.size, source = source?.takeIf { it.kind == PlaybackSourceKind.Radio }, autoplayStarted = true,
            autoplayUpcoming = autoplayUpcoming.drop(position + 1), rowSourceKey = null, historyReplay = null)
    }

    val repeatCycleSize get() = if (repeat == QueueRepeat.All && current != null) order.size else 0

    fun select(song: DeviceSong, library: List<DeviceSong>, source: PlaybackQueueSource? = null): PlaybackQueue {
        val position = library.indexOfFirst { it.id == song.id }
        if (position < 0) return this
        val origin = source?.copy(originalTrackIds = library.map(DeviceSong::id))
        return if (shuffle) {
            copy(order = listOf(song) + library.filterNot { it.id == song.id }.shuffled(), index = 0, removedUpcomingIds = emptySet(), source = origin, autoplayUpcoming = emptyList(), autoplayStarted = false, manualQueueIds = emptySet(), autoplayCleared = false, rowSourceKey = null, historyReplay = null)
        } else copy(order = library, index = position, removedUpcomingIds = emptySet(), source = origin, autoplayUpcoming = emptyList(), autoplayStarted = false, manualQueueIds = emptySet(), autoplayCleared = false, rowSourceKey = null, historyReplay = null)
    }

    fun skipTo(song: DeviceSong): PlaybackQueue {
        val position = upcoming.indexOfFirst { it.id == song.id }
        if (position >= 0) return copy(index = index + 1 + position, historyReplay = null)
        val suggestion = autoplayUpcoming.indexOfFirst { it.id == song.id }
        return if (autoplay && repeat == QueueRepeat.Off && suggestion >= 0) enterAutoplay(suggestion) else this
    }

    fun next(automatic: Boolean): PlaybackQueue? {
        if (current == null) return null
        if (automatic && repeat == QueueRepeat.One) return this
        if (upcoming.isNotEmpty()) return copy(index = index + 1, historyReplay = null)
        if (autoplay && repeat == QueueRepeat.Off && autoplayUpcoming.isNotEmpty()) return enterAutoplay(0)
        if (isRadio || (automatic && repeat != QueueRepeat.All)) return null
        return copy(index = 0, historyReplay = null)
    }

    fun previous(positionMs: Long): PlaybackQueue {
        if (current == null || positionMs >= 5_000L) return this
        return copy(index = if (index > 0) index - 1 else if (isRadio) 0 else order.lastIndex, historyReplay = null)
    }

    fun insertNext(tracks: List<DeviceSong>): PlaybackQueue {
        val playing = current
        val inserted = tracks.distinctBy(DeviceSong::id).filterNot { it.id == playing?.id }
        if (inserted.isEmpty()) return this
        val insertedIds = inserted.mapTo(hashSetOf(), DeviceSong::id)
        if (playing == null) return copy(order = inserted, index = 0, removedUpcomingIds = emptySet(), manualQueueIds = insertedIds, autoplayCleared = false)
        return copy(order = order.take(index + 1) + inserted + upcoming.filterNot { it.id in insertedIds },
            removedUpcomingIds = removedUpcomingIds - insertedIds, autoplayUpcoming = autoplayUpcoming.filterNot { it.id in insertedIds },
            manualQueueIds = manualQueueIds + insertedIds, autoplayCleared = false)
    }

    /** Append after user-selected songs, before recommendations. Never offer this for an empty queue. */
    fun playLater(tracks: List<DeviceSong>): PlaybackQueue {
        if (!canPlayLater) return this
        val inserted = tracks.distinctBy(DeviceSong::id).filterNot { it.id == current?.id }
        if (inserted.isEmpty()) return this
        val ids = inserted.mapTo(hashSetOf(), DeviceSong::id)
        val existingManual = hasManualQueue || isRadio
        val queued = if (existingManual) manualUpcoming else upcoming
        val combined = queued.filterNot { it.id in ids } + inserted
        val continuation = if (existingManual) continuedUpcoming.filterNot { it.id in ids } else emptyList()
        return copy(order = order.take(index + 1) + combined + continuation,
            manualQueueIds = combined.mapTo(hashSetOf(), DeviceSong::id),
            removedUpcomingIds = removedUpcomingIds - ids,
            autoplayUpcoming = autoplayUpcoming.filterNot { it.id in ids }, autoplayCleared = false)
    }

    fun clearManualQueue(): PlaybackQueue {
        val ids = manualUpcoming.mapTo(hashSetOf(), DeviceSong::id)
        if (ids.isEmpty()) return this
        val continuing = continuedUpcoming
        val clearSuggestions = continuing.isEmpty() && !isRadio
        return copy(order = order.take(index + 1) + continuing, manualQueueIds = manualQueueIds - ids,
            removedUpcomingIds = removedUpcomingIds + ids + if (clearSuggestions) autoplayUpcoming.map(DeviceSong::id) else emptyList(),
            autoplayUpcoming = if (clearSuggestions) emptyList() else autoplayUpcoming,
            autoplayCleared = clearSuggestions)
    }

    fun move(fromId: Long, toId: Long): PlaybackQueue {
        val from = upcoming.indexOfFirst { it.id == fromId }.let { if (it < 0) -1 else it + index + 1 }
        val to = upcoming.indexOfFirst { it.id == toId }.let { if (it < 0) -1 else it + index + 1 }
        if (from <= index || to <= index) {
            val a = autoplayUpcoming.indexOfFirst { it.id == fromId }
            val b = autoplayUpcoming.indexOfFirst { it.id == toId }
            return if (a >= 0 && b >= 0 && a != b) copy(autoplayUpcoming = autoplayUpcoming.toMutableList().apply { add(b, removeAt(a)) }) else this
        }
        if (from == to) return this
        val updated = order.toMutableList().apply { add(to, removeAt(from)) }
        val manualCount = manualUpcoming.size
        return copy(order = updated, manualQueueIds = (manualQueueIds - upcoming.map(DeviceSong::id).toSet()) +
            updated.drop(index + 1).take(manualCount).map(DeviceSong::id))
    }

    fun removeUpcoming(id: Long): PlaybackQueue {
        val slot = upcoming.indexOfFirst { it.id == id }
        if (slot < 0) return if (autoplayUpcoming.any { it.id == id }) copy(
            autoplayUpcoming = autoplayUpcoming.filterNot { it.id == id }, removedUpcomingIds = removedUpcomingIds + id) else this
        return copy(
            order = order.toMutableList().apply { removeAt(index + 1 + slot) },
            removedUpcomingIds = removedUpcomingIds + id,
            manualQueueIds = manualQueueIds - id,
        )
    }

    fun toggleShuffle(library: List<DeviceSong>): PlaybackQueue {
        if (isRadio) return this
        val current = order.getOrNull(index) ?: return copy(shuffle = !shuffle)
        if (autoplayStarted) return copy(shuffle = !shuffle)
        // A named collection must not turn into the whole device library on unshuffle.
        // Keep manually inserted tracks too, but never resurrect removed or unavailable ones.
        if (shuffle && source != null) {
            val available = order.associateBy(DeviceSong::id)
            val originalIds = source.originalTrackIds.toHashSet()
            val restored = source.originalTrackIds.mapNotNull(available::get) +
                order.filterNot { it.id in originalIds }
            return copy(shuffle = false, order = restored, index = restored.indexOfFirst { it.id == current.id })
        }
        if (shuffle) return copy(shuffle = false)
            .select(current, library.filterNot { it.id in removedUpcomingIds && it.id != current.id })
            .copy(removedUpcomingIds = removedUpcomingIds, autoplayUpcoming = autoplayUpcoming, historyReplay = historyReplay)
        return copy(shuffle = true, order = listOf(current) + order.filterNot { it.id == current.id }.shuffled(), index = 0)
    }

    fun refresh(library: List<DeviceSong>, newMediaIds: Set<Long>? = null): PlaybackQueue {
        val playing = order.getOrNull(index) ?: return this
        val available = library.associateBy { it.id }
        // Allow the open track to finish even if its file was just removed.
        val before = order.take(index).mapNotNull { available[it.id] }
        val known = order.mapTo(hashSetOf()) { it.id }
        val after = upcoming.mapNotNull { available[it.id] } + library.filter {
            source == null && !autoplayStarted && (newMediaIds == null || it.id in newMediaIds) && it.id !in known && it.id !in removedUpcomingIds
        }
        return copy(order = before + (available[playing.id] ?: playing) + after,
            index = before.size, history = history.takeLast(MaxPlaybackHistory).mapNotNull { available[it.id] },
            historyReplay = historyReplay?.let { available[it.id] ?: it })
    }
}

internal fun requiresQueueReplacementConfirmation(current: PlaybackQueue, target: PlaybackQueue): Boolean =
    current.hasManualQueue && target.current != null && target != current && target.manualQueueIds.isEmpty()

internal fun PlaybackQueue.withCappedHistory(): PlaybackQueue =
    if (history.size <= MaxPlaybackHistory) this else copy(history = history.takeLast(MaxPlaybackHistory))

// Remember whether this playback ever passed the threshold, even after a seek back.
internal class PlaybackHistory {
    var passedThreshold = false
        private set

    fun restore(passed: Boolean) { passedThreshold = passed }

    fun observe(positionMs: Long) {
        if (positionMs > 5_000L) passedThreshold = true
    }

    fun transition(from: PlaybackQueue, to: PlaybackQueue, positionMs: Long): PlaybackQueue {
        val outgoing = from.current
        if (outgoing != null) observe(positionMs)
        if (outgoing?.id == to.current?.id) return to.withCappedHistory()
        val record = passedThreshold
        passedThreshold = false
        if (outgoing == null || !record) return to.withCappedHistory()
        return to.copy(history = (to.history + outgoing).takeLast(MaxPlaybackHistory))
    }
}

/** Remove the old localized separator between an artist name and the station
 * caption, not spaces that are part of the actual artist's name. */
internal fun PlaybackQueueSource.displayQueueTitle(): String = if (kind == PlaybackSourceKind.Radio)
    title.replace(Regex("[\\s\\u3000]+(?=[与和]类[似同]艺人)"), "") else title
internal fun librarySongSource() = PlaybackQueueSource(PlaybackSourceKind.LibrarySong, "library", libraryOrigin = true)

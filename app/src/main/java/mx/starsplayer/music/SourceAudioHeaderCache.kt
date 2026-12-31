package mx.starsplayer.music

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

// Album and player caches live in the process, including across activity recreation.
private val revisionSequence = AtomicInteger()
internal fun nextMediaSnapshotRevision(): Int = revisionSequence.incrementAndGet()

internal data class SourceAudioKey(val id: Long, val dateAdded: Long, val durationMs: Long, val revision: Int)
internal fun DeviceSong.sourceAudioKey(revision: Int) = SourceAudioKey(id, dateAdded, durationMs, revision)

// A readable but unsupported header is cached. A failed open/read must be retried.
internal data class CheckedSourceAudio(val format: SourceAudioFormat?)

internal class SourceAudioHeaderCache(private val capacity: Int = 256) {
    private val headers = LinkedHashMap<SourceAudioKey, CheckedSourceAudio>(capacity, .75f, true)
    private val locks = Array(32) { Mutex() }

    fun get(key: SourceAudioKey): CheckedSourceAudio? = synchronized(headers) { headers[key] }

    /** Called on an IO dispatcher; the loader may reuse the album's already-open descriptor. */
    suspend fun load(key: SourceAudioKey, read: () -> CheckedSourceAudio?): CheckedSourceAudio? {
        get(key)?.let { return it }
        val lock = locks[(key.hashCode() and Int.MAX_VALUE) % locks.size]
        return lock.withLock {
            get(key)?.let { return@withLock it }
            read()?.also { result ->
                synchronized(headers) {
                    headers[key] = result
                    if (headers.size > capacity) {
                        val iterator = headers.entries.iterator()
                        iterator.next()
                        iterator.remove()
                    }
                }
            }
        }
    }
}

internal val sourceAudioHeaders = SourceAudioHeaderCache()
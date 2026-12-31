package mx.starsplayer.music

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class SourceAudioHeaderCacheTest {
    private val key = SourceAudioKey(1L, 2L, 3000L, 1)
    private val readableUnsupported = CheckedSourceAudio(null)

    @Test fun concurrentReadersShareOneSuccessfulRead() = runBlocking {
        val cache = SourceAudioHeaderCache()
        val reads = AtomicInteger()
        val results = List(12) {
            async(Dispatchers.Default) {
                cache.load(key) {
                    reads.incrementAndGet()
                    readableUnsupported
                }
            }
        }.awaitAll()
        assertEquals(List(12) { readableUnsupported }, results)
        assertEquals(1, reads.get())
    }

    @Test fun failedReadsRetryAndUpdatedMediaUsesAFreshKey() = runBlocking {
        val cache = SourceAudioHeaderCache()
        assertNull(cache.load(key) { null })
        assertNull(cache.get(key))
        assertEquals(readableUnsupported, cache.load(key) { readableUnsupported })
        val changed = key.copy(revision = key.revision + 1)
        assertNull(cache.get(changed))
        assertNull(cache.load(changed) { null })
        assertEquals(readableUnsupported, cache.get(key))
    }

    @Test fun cacheEvictsLeastRecentlyUsedHeader() = runBlocking {
        val cache = SourceAudioHeaderCache(capacity = 2)
        val second = key.copy(id = 2L)
        cache.load(key) { readableUnsupported }
        cache.load(second) { readableUnsupported }
        assertEquals(readableUnsupported, cache.get(key))
        cache.load(key.copy(id = 3L)) { readableUnsupported }
        assertNull(cache.get(second))
        assertEquals(readableUnsupported, cache.get(key))
    }
}
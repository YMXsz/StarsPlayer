package mx.starsplayer.music

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class CatalogBackgroundWorkGateTest {
    @Test fun optionalWorkWaitsForCompleteQuietContentAndResumesAfterGesture() = runBlocking {
        val gate = CatalogBackgroundWorkGate()
        val first = async(start = CoroutineStart.UNDISPATCHED) {
            gate.step(CatalogBackgroundWork.Metadata) { 1 }
        }
        assertFalse(first.isCompleted)
        gate.setQuiet(true)
        assertEquals(1, first.await())
        gate.setQuiet(false)
        val second = async(start = CoroutineStart.UNDISPATCHED) {
            gate.step(CatalogBackgroundWork.Metadata) { 2 }
        }
        assertFalse(second.isCompleted)
        gate.setQuiet(true)
        assertEquals(2, second.await())
    }

    @Test fun foregroundLyricSearchBypassesQuietButNotOtherCacheWork() = runBlocking {
        val gate = CatalogBackgroundWorkGate()
        val metadata = async(start = CoroutineStart.UNDISPATCHED) {
            gate.step(CatalogBackgroundWork.Metadata) { "metadata" }
        }
        val lyrics = async(start = CoroutineStart.UNDISPATCHED) {
            gate.step(CatalogBackgroundWork.Lyrics) { "lyrics" }
        }
        assertFalse(metadata.isCompleted)
        assertFalse(lyrics.isCompleted)
        gate.setLyricsRequested(true)
        assertEquals("lyrics", lyrics.await())
        assertFalse(metadata.isCompleted)
        gate.setLyricsRequested(false)
        gate.setQuiet(true)
        assertEquals("metadata", metadata.await())
    }

    @Test fun queuedIoRechecksPermissionAndCancellationDoesNotRunStaleWork() = runBlocking {
        val gate = CatalogBackgroundWorkGate()
        gate.setQuiet(true)
        val release = CompletableDeferred<Unit>()
        val first = async(start = CoroutineStart.UNDISPATCHED) {
            gate.step(CatalogBackgroundWork.Metadata) { release.await() }
        }
        var ran = false
        val second = async(start = CoroutineStart.UNDISPATCHED) {
            gate.step(CatalogBackgroundWork.Lyrics) { ran = true }
        }
        gate.setQuiet(false)
        release.complete(Unit)
        first.await()
        assertFalse(ran)
        second.cancelAndJoin()
        gate.setQuiet(true)
        assertFalse(ran)
        assertEquals("new", gate.step(CatalogBackgroundWork.Metadata) { "new" })
    }
}

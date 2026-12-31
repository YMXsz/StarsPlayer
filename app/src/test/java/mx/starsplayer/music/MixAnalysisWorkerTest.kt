package mx.starsplayer.music

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class MixAnalysisWorkerTest {
    @Test fun timeoutReturnsWhileNativeLikeWorkIsBlockedAndAtMostTwoLeasesExist() = runBlocking<Unit> {
        val worker=BoundedMixAnalysisWorker<String,Int>(250L)
        val aEntered=CountDownLatch(1)
        val bEntered=CountDownLatch(1)
        val releaseA=CountDownLatch(1)
        val releaseB=CountDownLatch(1)
        try {
            val first=async { worker.run("a") { aEntered.countDown(); releaseA.await(); 1 } }
            withContext(Dispatchers.IO) { assertTrue(aEntered.await(2,TimeUnit.SECONDS)) }
            // The underlying operation has not returned, yet the caller must.
            assertEquals(MixAnalysisStatus.TimedOut,withTimeout(2_000) { first.await() }.status)
            assertEquals(1L,releaseA.count)
            val same=worker.run("a") { error("Duplicate blocked decoder must not start") }
            assertEquals(MixAnalysisStatus.Busy,same.status)

            val second=async { worker.run("b") { bEntered.countDown(); releaseB.await(); 2 } }
            withContext(Dispatchers.IO) { assertTrue(bEntered.await(2,TimeUnit.SECONDS)) }
            assertEquals(MixAnalysisStatus.TimedOut,withTimeout(2_000) { second.await() }.status)
            assertEquals(MixAnalysisStatus.Busy,worker.run("c") { error("No third lease/queue") }.status)

            // Only actual completion, not cancellation, permits another decode.
            releaseA.countDown()
            val recovered = withTimeout(2_000) {
                var attempt=worker.run("c") { 3 }
                while(attempt.status==MixAnalysisStatus.Busy) {
                    delay(10)
                    attempt=worker.run("c") { 3 }
                }
                attempt
            }
            assertEquals(MixAnalysisStatus.Completed,recovered.status)
            assertEquals(3,recovered.value)
            assertEquals(1L,releaseB.count)
        } finally {
            releaseA.countDown()
            releaseB.countDown()
        }
    }

    @Test fun callerCancellationDoesNotJoinBlockedWorkerNorReleaseItsLease() = runBlocking<Unit> {
        val worker=BoundedMixAnalysisWorker<Long,Int>(30_000L)
        val entered=CountDownLatch(1)
        val release=CountDownLatch(1)
        try {
            val caller=async { worker.run(1L) { entered.countDown(); release.await(); 1 } }
            withContext(Dispatchers.IO) { assertTrue(entered.await(2,TimeUnit.SECONDS)) }
            withTimeout(2_000) { caller.cancelAndJoin() }
            assertTrue(caller.isCancelled)
            assertEquals(1L,release.count)
            assertEquals(MixAnalysisStatus.Busy,worker.run(1L) { error("No duplicate after cancellation") }.status)
            // The second independent slot remains available.
            assertEquals(5,worker.run(2L) { 5 }.value)
        } finally {
            release.countDown()
        }
    }

    @Test fun normalAndEmptyResultsAreCompletedNotTimeouts() = runBlocking<Unit> {
        val worker=BoundedMixAnalysisWorker<Int,Int>(2_000L)
        assertEquals(MixAnalysisAttempt(MixAnalysisStatus.Completed,42),worker.run(1) { 42 })
        assertEquals(MixAnalysisAttempt<Int>(MixAnalysisStatus.Completed),worker.run(2) { null })
    }
}
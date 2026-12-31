package mx.starsplayer.music

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AmlbgRenderWakeTest {
    @Test fun changeBeforeWaitIsNotLost() {
        val wake = AmlbgRenderWake()
        val observed = wake.revision()
        wake.signal()
        val finished = CountDownLatch(1)
        val thread = Thread {
            wake.awaitChange(observed) { true }
            finished.countDown()
        }.apply { isDaemon = true; start() }
        try {
            assertTrue(finished.await(2, TimeUnit.SECONDS))
            assertEquals(observed + 1L, wake.revision())
        } finally { thread.interrupt() }
    }

    @Test fun cleanStandingWorkerRemainsAsleepUntilInputChanges() {
        val wake = AmlbgRenderWake()
        val observed = wake.revision()
        val entered = CountDownLatch(1)
        val finished = CountDownLatch(1)
        val alive = AtomicBoolean(true)
        val thread = Thread {
            entered.countDown()
            wake.awaitChange(observed) { alive.get() }
            finished.countDown()
        }.apply { isDaemon = true; start() }
        try {
            assertTrue(entered.await(2, TimeUnit.SECONDS))
            assertFalse(finished.await(120, TimeUnit.MILLISECONDS))
            wake.signal()
            assertTrue(finished.await(2, TimeUnit.SECONDS))
        } finally {
            alive.set(false)
            wake.signal()
            thread.join(2000)
        }
    }

    @Test fun shutdownWakesAStandingWorker() {
        val wake = AmlbgRenderWake()
        val alive = AtomicBoolean(true)
        val observed = wake.revision()
        val done = CountDownLatch(1)
        val thread = Thread {
            wake.awaitChange(observed) { alive.get() }
            done.countDown()
        }.apply { isDaemon = true; start() }
        try {
            alive.set(false)
            wake.signal()
            assertTrue(done.await(2, TimeUnit.SECONDS))
        } finally { thread.interrupt() }
    }
}
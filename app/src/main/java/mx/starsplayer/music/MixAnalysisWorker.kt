package mx.starsplayer.music

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeoutOrNull

internal enum class MixAnalysisStatus { Completed, Busy, TimedOut }

internal data class MixAnalysisAttempt<V>(val status: MixAnalysisStatus, val value: V? = null)

/**
 * A native decoder can block in JNI without ever reaching a cancellation
 * checkpoint. The caller must not be its structured parent or await cancellation
 * of that work. At most two independent leases are admitted without a queue.
 * A timed-out/cancelled lease is only removed after the actual job completes,
 * so a permanently stuck decoder cannot trigger unbounded replacement threads.
 */
internal class BoundedMixAnalysisWorker<K : Any,V : Any>(
    private val timeoutMs: Long = 28_000L,
    dispatcher: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(2),
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val lock = Any()
    private val active = mutableMapOf<K,Deferred<V?>>()

    suspend fun run(key: K, analyze: suspend () -> V?): MixAnalysisAttempt<V> {
        val task = synchronized(lock) {
            if (active.size >= 2 || key in active) return MixAnalysisAttempt(MixAnalysisStatus.Busy)
            val deferred = scope.async(start = CoroutineStart.LAZY) { analyze() }
            active[key] = deferred
            // invokeOnCompletion (not onCancelling) waits for the coroutine body
            // to leave native code, so cancelling a blocked job does NOT free a
            // lease or allow another decoder to compete with a hung one.
            deferred.invokeOnCompletion {
                synchronized(lock) {
                    if (active[key] === deferred) active.remove(key)
                }
            }
            deferred
        }
        task.start()
        return try {
            // The timeout only controls the caller's wait. The independent task
            // does not become a child of the timeout/caller.
            withTimeoutOrNull(timeoutMs) {
                MixAnalysisAttempt(MixAnalysisStatus.Completed,task.await())
            } ?: MixAnalysisAttempt(MixAnalysisStatus.TimedOut)
        } finally {
            // Non-suspending cancellation request; do not cancelAndJoin.
            if (!task.isCompleted) task.cancel()
        }
    }
}
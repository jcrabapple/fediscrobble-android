package app.fediscrobble.android.ui

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Coordinates latest-wins async reads across named request slots.
 *
 * Each slot tracks at most one active [Job] and a monotonic generation token:
 * - Launching a new request on a slot advances its generation and cancels any prior job first.
 * - Explicitly cancelling a slot advances its generation and cancels its active job so late
 *   completions or errors cannot commit stale state.
 * - [CancellationException] is always rethrown rather than surfaced to [onError].
 */
internal class LatestWinsRunner<Slot : Any>(
    private val scope: CoroutineScope,
) {
    private class SlotState(
        var generation: Long = 0L,
        var job: Job? = null,
    )

    private val lock = Any()
    private val slots = mutableMapOf<Slot, SlotState>()

    fun <T> launch(
        slot: Slot,
        block: suspend () -> T,
        onSuccess: (T) -> Unit,
        onError: (Throwable) -> Unit,
    ): Job {
        val (generation, previousJob) = synchronized(lock) {
            val state = slots.getOrPut(slot) { SlotState() }
            val nextGen = ++state.generation
            val prev = state.job
            state.job = null
            nextGen to prev
        }
        previousJob?.cancel()

        val newJob = scope.launch {
            try {
                val result = block()
                if (isCurrent(slot, generation)) {
                    onSuccess(result)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Throwable) {
                if (isCurrent(slot, generation)) {
                    onError(err)
                }
            }
        }

        var shouldCancelNewJob = false
        synchronized(lock) {
            val state = slots[slot]
            if (state != null && state.generation == generation) {
                state.job = newJob
            } else {
                shouldCancelNewJob = true
            }
        }
        if (shouldCancelNewJob) {
            newJob.cancel()
        }
        return newJob
    }

    fun cancel(slot: Slot) {
        val jobToCancel = synchronized(lock) {
            val state = slots.getOrPut(slot) { SlotState() }
            state.generation++
            val prev = state.job
            state.job = null
            prev
        }
        jobToCancel?.cancel()
    }

    fun cancelAll() {
        val jobsToCancel = synchronized(lock) {
            slots.values.mapNotNull { state ->
                state.generation++
                val prev = state.job
                state.job = null
                prev
            }
        }
        jobsToCancel.forEach { it.cancel() }
    }

    private fun isCurrent(slot: Slot, generation: Long): Boolean = synchronized(lock) {
        slots[slot]?.generation == generation
    }
}

internal inline fun <T> runCatchingCancellable(block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (ce: CancellationException) {
        throw ce
    } catch (err: Throwable) {
        Result.failure(err)
    }

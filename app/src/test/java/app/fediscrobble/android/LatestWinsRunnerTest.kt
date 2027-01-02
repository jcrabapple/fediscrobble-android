package app.fediscrobble.android

import app.fediscrobble.android.ui.LatestWinsRunner
import app.fediscrobble.android.ui.runCatchingCancellable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LatestWinsRunnerTest {

    private enum class TestSlot {
        PRIMARY,
        SECONDARY,
    }

    @Test
    fun `newer launch on same slot cancels prior job and discards stale result`() = runTest {
        val runner = LatestWinsRunner<TestSlot>(this)
        val firstGate = CompletableDeferred<String>()
        val secondGate = CompletableDeferred<String>()
        val results = mutableListOf<String>()
        val errors = mutableListOf<Throwable>()
        var firstCancelled = false

        val firstJob = runner.launch(
            slot = TestSlot.PRIMARY,
            block = {
                try {
                    firstGate.await()
                } catch (ce: CancellationException) {
                    firstCancelled = true
                    throw ce
                }
            },
            onSuccess = { results.add(it) },
            onError = { errors.add(it) },
        )
        advanceUntilIdle()

        runner.launch(
            slot = TestSlot.PRIMARY,
            block = { secondGate.await() },
            onSuccess = { results.add(it) },
            onError = { errors.add(it) },
        )
        advanceUntilIdle()

        assertTrue(firstJob.isCancelled)
        assertTrue(firstCancelled)

        firstGate.complete("stale")
        secondGate.complete("latest")
        advanceUntilIdle()

        assertEquals(listOf("latest"), results)
        assertTrue(errors.isEmpty())
    }

    @Test
    fun `explicit cancel advances generation and never triggers onError on CancellationException`() = runTest {
        val runner = LatestWinsRunner<TestSlot>(this)
        val gate = CompletableDeferred<String>()
        val results = mutableListOf<String>()
        val errors = mutableListOf<Throwable>()

        val job = runner.launch(
            slot = TestSlot.PRIMARY,
            block = { gate.await() },
            onSuccess = { results.add(it) },
            onError = { errors.add(it) },
        )
        advanceUntilIdle()

        runner.cancel(TestSlot.PRIMARY)
        advanceUntilIdle()

        assertTrue(job.isCancelled)
        assertTrue(results.isEmpty())
        assertTrue(errors.isEmpty())
    }

    @Test
    fun `independent slots run concurrently and cancelAll cancels every slot`() = runTest {
        val runner = LatestWinsRunner<TestSlot>(this)
        val gateA = CompletableDeferred<String>()
        val gateB = CompletableDeferred<String>()
        val results = mutableListOf<String>()
        val errors = mutableListOf<Throwable>()

        val jobA = runner.launch(
            slot = TestSlot.PRIMARY,
            block = { gateA.await() },
            onSuccess = { results.add(it) },
            onError = { errors.add(it) },
        )
        val jobB = runner.launch(
            slot = TestSlot.SECONDARY,
            block = { gateB.await() },
            onSuccess = { results.add(it) },
            onError = { errors.add(it) },
        )
        advanceUntilIdle()

        assertFalse(jobA.isCancelled)
        assertFalse(jobB.isCancelled)

        runner.cancelAll()
        advanceUntilIdle()

        assertTrue(jobA.isCancelled)
        assertTrue(jobB.isCancelled)
        assertTrue(results.isEmpty())
        assertTrue(errors.isEmpty())
    }

    @Test
    fun `cancellation exception thrown inside block is rethrown and not passed to onError`() = runTest {
        val runner = LatestWinsRunner<TestSlot>(this)
        val errors = mutableListOf<Throwable>()

        val job = runner.launch(
            slot = TestSlot.PRIMARY,
            block = { throw CancellationException("cancelled") },
            onSuccess = { fail("onSuccess must not run after CancellationException") },
            onError = { errors.add(it) },
        )
        advanceUntilIdle()

        assertTrue(job.isCancelled)
        assertTrue(errors.isEmpty())
    }

    @Test
    fun `runCatchingCancellable rethrows CancellationException and captures other errors`() {
        val captured = runCatchingCancellable { error("boom") }
        assertTrue(captured.isFailure)
        assertEquals("boom", captured.exceptionOrNull()?.message)

        try {
            runCatchingCancellable { throw CancellationException("stop") }
            fail("Expected CancellationException to be rethrown")
        } catch (expected: CancellationException) {
            assertEquals("stop", expected.message)
        }
    }
}

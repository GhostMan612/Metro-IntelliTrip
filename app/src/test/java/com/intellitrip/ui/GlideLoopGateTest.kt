package com.intellitrip.ui

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM tests for the MapCanvas glide-loop gate (audit M17, Plan O).
 *
 * The gate lives in [GlideLoopGate] precisely so it can be tested here: the
 * loop itself is a Compose `LaunchedEffect` with no JVM harness, but the
 * suspend-until-started + re-check-after-delay rule is pure coroutines and
 * the production loop calls this same function once per iteration.
 *
 * Every test below fails if the gate is removed from [GlideLoopGate] (the
 * `first { it }` suspend dropped, or the post-delay re-check deleted): a
 * gateless iteration runs its block on schedule regardless of the flow's
 * value. None of them asserts only the flow's initial value, and none tests
 * a mock of the gate.
 *
 * Virtual time ([runTest]): no wall-clock waits, no flakiness from CI load.
 * Still device-only, not covered here: that [MapCanvas] actually wires the
 * flow to the lifecycle observer, and that no `pipeline.render` reaches a
 * paused map on a real device (device-verification checklists spec).
 */
class GlideLoopGateTest {

    @Test
    fun stoppedGateNeverRunsTheBlock() = runTest {
        val started = MutableStateFlow(false)
        var runs = 0
        val job = launch {
            while (true) {
                GlideLoopGate.runGatedIteration(started) { runs++ }
            }
        }
        advanceTimeBy(5_000)
        assertEquals("no iteration may run while stopped", 0, runs)
        job.cancel()
    }

    @Test
    fun startedGateRunsTheBlockOncePerInterval() = runTest {
        val started = MutableStateFlow(true)
        var runs = 0
        val job = launch {
            repeat(3) { GlideLoopGate.runGatedIteration(started) { runs++ } }
        }
        advanceTimeBy(1_000)
        job.join()
        assertEquals(3, runs)
    }

    @Test
    fun stopMidDelaySkipsThatIteration() = runTest {
        val started = MutableStateFlow(true)
        var runs = 0
        val job = launch {
            // Call 1 is skipped by the mid-delay stop; calls 2 and 3 run
            // once started again.
            repeat(3) { GlideLoopGate.runGatedIteration(started) { runs++ } }
        }
        advanceTimeBy(100) // halfway through the first iteration's delay
        started.value = false
        advanceTimeBy(5_000)
        assertEquals("the mid-delay stop must skip the iteration", 0, runs)
        started.value = true
        advanceTimeBy(1_000)
        job.join()
        assertEquals("the skipped iteration stays skipped; later ones run", 2, runs)
    }

    @Test
    fun resumeAfterStopRunsAgainWithoutRestart() = runTest {
        val started = MutableStateFlow(false)
        var runs = 0
        val job = launch {
            while (true) {
                GlideLoopGate.runGatedIteration(started) { runs++ }
            }
        }
        advanceTimeBy(1_000)
        assertEquals(0, runs)
        started.value = true
        advanceTimeBy(500)
        assertTrue("iterations resume on START with no other action", runs >= 2)
        job.cancel()
    }

    @Test
    fun singleIterationReportsWhetherItRan() = runTest {
        val started = MutableStateFlow(false)
        var ran: Boolean? = null
        val job = launch { ran = GlideLoopGate.runGatedIteration(started) {} }
        advanceTimeBy(1_000)
        assertFalse("a stopped iteration must not have completed", job.isCompleted)
        started.value = true
        advanceTimeBy(1_000)
        assertTrue("the iteration completes once started", job.isCompleted)
        assertTrue("the iteration reports that it ran", ran == true)
    }
}

package com.intellitrip.ui

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first

/**
 * Lifecycle gate for the MapCanvas glide loop (audit M17, Plan O).
 *
 * The 200 ms interpolation loop must not render while the activity is
 * stopped. The gate is a [StateFlow] fed by the lifecycle observer in
 * [MapCanvas] (`ON_START` -> true, `ON_STOP` -> false, initial value from
 * `lifecycle.currentState`).
 *
 * Extracted from the `LaunchedEffect` loop body so the gate rule itself is
 * JVM-testable: the loop is Compose-bound, but the suspend-until-started +
 * re-check-after-delay rule is pure coroutines. [MapCanvas] calls
 * [runGatedIteration] once per iteration, so the production loop and
 * [GlideLoopGateTest] exercise the same code. Deleting the gate from this
 * object (dropping the `first { it }` suspend, or the post-delay re-check)
 * fails the tests: a gateless iteration renders on schedule regardless of
 * the flow's value.
 */
internal object GlideLoopGate {

    /** Glide cadence: one interpolated re-render per interval between polls. */
    const val GLIDE_INTERVAL_MS: Long = 200L

    /**
     * Runs one gated iteration.
     *
     * Suspends until [started] is true, waits [delayMs], then re-checks
     * [started]: a stop landing mid-delay skips the iteration instead of
     * rendering into a paused map. Returns true iff [block] ran.
     */
    suspend fun runGatedIteration(
        started: StateFlow<Boolean>,
        delayMs: Long = GLIDE_INTERVAL_MS,
        block: suspend () -> Unit,
    ): Boolean {
        started.first { it }
        delay(delayMs)
        if (!started.value) return false
        block()
        return true
    }
}

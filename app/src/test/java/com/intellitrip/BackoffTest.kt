package com.intellitrip

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Pins the failure-kind-split poll backoff (REA R5, OBA `nextPollDelayMs` via
 * Metro's 15 s interval): 0 failures → the interval; a transient failure retries
 * first after 1 s, then doubles; a 429 starts at the full interval, then doubles;
 * the cap is the interval × 8 = 120 s, unchanged from the old ladder's cap.
 */
class BackoffTest {

    @Test
    fun backoffReturnsIntervalWithNoFailures() {
        assertEquals(15_000L, IntelliTripViewModel.backoffMs(0))
        assertEquals(15_000L, IntelliTripViewModel.backoffMs(0, rateLimited = true))
    }

    @Test
    fun transientBackoffStartsAtOneSecondThenDoubles() {
        assertEquals(1_000L, IntelliTripViewModel.backoffMs(1))
        assertEquals(2_000L, IntelliTripViewModel.backoffMs(2))
        assertEquals(4_000L, IntelliTripViewModel.backoffMs(3))
    }

    @Test
    fun rateLimitedBackoffStartsAtTheIntervalThenDoubles() {
        // A 429 adds no load beyond healthy polling: the first retry waits the full
        // interval, then doubles — never the prompt 1 s transient retry.
        assertEquals(15_000L, IntelliTripViewModel.backoffMs(1, rateLimited = true))
        assertEquals(30_000L, IntelliTripViewModel.backoffMs(2, rateLimited = true))
        assertEquals(60_000L, IntelliTripViewModel.backoffMs(3, rateLimited = true))
    }

    @Test
    fun backoffCapsAt120Seconds() {
        // 1 s × 2^6 = 64 s at 7 failures — still under the 120 s cap; the cap binds
        // first at 8 failures (1 s × 2^7 = 128 s → 120 s).
        assertEquals(64_000L, IntelliTripViewModel.backoffMs(7))
        assertEquals(120_000L, IntelliTripViewModel.backoffMs(8))
        assertEquals(120_000L, IntelliTripViewModel.backoffMs(10))
        assertEquals(120_000L, IntelliTripViewModel.backoffMs(10, rateLimited = true))
        assertEquals(120_000L, IntelliTripViewModel.backoffMs(Int.MAX_VALUE))
    }

    @Test
    fun negativeFailuresBehaveAsNoFailures() {
        assertEquals(15_000L, IntelliTripViewModel.backoffMs(-1))
    }
}

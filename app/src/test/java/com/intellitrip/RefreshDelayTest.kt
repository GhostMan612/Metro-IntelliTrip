package com.intellitrip

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.time.Duration.Companion.seconds

/**
 * Pins the refresh cadence (REA R4, OBA `nextArrivalsPollDelay` with Metro's 15 s
 * interval): the wait is what's left of the interval (or of the early retry) after
 * the time since the last completed response, clamped into [0, interval].
 */
class RefreshDelayTest {

    @Test
    fun fullIntervalWhenNothingHasElapsed() {
        assertEquals(
            15.seconds,
            IntelliTripViewModel.nextRefreshDelay(0.seconds, null),
        )
    }

    @Test
    fun intervalShrinksByElapsedTime() {
        assertEquals(
            10.seconds,
            IntelliTripViewModel.nextRefreshDelay(5.seconds, null),
        )
    }

    @Test
    fun elapsedBeyondIntervalClampsToZero() {
        // A slow cycle must not go negative: the next poll runs immediately.
        assertEquals(
            0.seconds,
            IntelliTripViewModel.nextRefreshDelay(20.seconds, null),
        )
    }

    @Test
    fun negativeElapsedClampsToFullInterval() {
        assertEquals(
            15.seconds,
            IntelliTripViewModel.nextRefreshDelay((-5).seconds, null),
        )
    }

    @Test
    fun earlyRetryShortensTheWait() {
        // A rate-limited cycle earns one early retry at the provider's Retry-After.
        assertEquals(
            5.seconds,
            IntelliTripViewModel.nextRefreshDelay(0.seconds, 5.seconds),
        )
        assertEquals(
            2.seconds,
            IntelliTripViewModel.nextRefreshDelay(3.seconds, 5.seconds),
        )
    }

    @Test
    fun earlyRetryLongerThanIntervalClampsToInterval() {
        // An early retry is clamped into the same bound as the interval: a long
        // Retry-After never delays the board past its normal cadence.
        assertEquals(
            15.seconds,
            IntelliTripViewModel.nextRefreshDelay(0.seconds, 60.seconds),
        )
    }
}

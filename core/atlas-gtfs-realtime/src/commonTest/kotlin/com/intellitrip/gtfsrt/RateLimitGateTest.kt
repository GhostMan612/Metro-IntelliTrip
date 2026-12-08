package com.intellitrip.gtfsrt

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Pins the fail-fast 429 gate (REA R6, adapted from OneBusAway Android
 * `api/net/RateLimitGate.kt`, Apache-2.0, upstream HEAD `27c5818`, 2026-11-02):
 * a 429 closes the gate for the cooldown, measured from when the 429 was *sent*,
 * and a fast-fail refusal neither runs the block nor extends the gate.
 */
class RateLimitGateTest {

    @Test
    fun gateIsOpenInitially() = runTest {
        val gate = RateLimitGate { Duration.ZERO }
        var ran = false
        gate.pass("metro") { ran = true }
        assertTrue(ran)
        assertNull(gate.closedFor("metro"))
    }

    @Test
    fun rateLimitedClosesGateForCooldownFromSendTime() = runTest {
        var now = Duration.ZERO
        val gate = RateLimitGate { now }
        runCatching { gate.pass("metro") { throw RateLimitedException(null) } }
        assertEquals(10.seconds, gate.closedFor("metro"))
        now = 9.seconds
        assertEquals(1.seconds, gate.closedFor("metro"))
        now = 10.seconds
        assertNull(gate.closedFor("metro"))
    }

    @Test
    fun fastFailDoesNotRunBlockOrExtendGate() = runTest {
        var now = Duration.ZERO
        val gate = RateLimitGate { now }
        runCatching { gate.pass("metro") { throw RateLimitedException(null) } }
        var ran = false
        // Still closed at t=1 s: the block must not run, and the refusal must not push
        // the gate's close time out.
        now = 1.seconds
        val first = runCatching { gate.pass("metro") { ran = true } }
        assertTrue(first.isFailure)
        assertFalse(ran)
        assertEquals(9.seconds, gate.closedFor("metro"))
        // And at t=10 s the gate opens on its original schedule, not later.
        now = 10.seconds
        gate.pass("metro") { ran = true }
        assertTrue(ran)
    }

    @Test
    fun laterSent429HoldsGateLonger() = runTest {
        // The maxOf case only arises for requests already in flight when the gate closes:
        // A is sent at t=0 s and B at t=5 s, both still out; A returns 429 first (closes
        // until 10 s), then B returns 429 (sent at 5 s, so it holds until 15 s).
        var now = Duration.ZERO
        val gate = RateLimitGate { now }
        val releaseA = CompletableDeferred<Unit>()
        val releaseB = CompletableDeferred<Unit>()
        val jobA = async {
            runCatching {
                gate.pass("metro") {
                    releaseA.await()
                    throw RateLimitedException(null)
                }
            }
        }
        runCurrent()
        now = 5.seconds
        val jobB = async {
            runCatching {
                gate.pass("metro") {
                    releaseB.await()
                    throw RateLimitedException(null)
                }
            }
        }
        runCurrent()
        releaseA.complete(Unit)
        jobA.await()
        assertEquals(5.seconds, gate.closedFor("metro"))
        releaseB.complete(Unit)
        jobB.await()
        assertEquals(10.seconds, gate.closedFor("metro"))
        now = 14.seconds
        assertEquals(1.seconds, gate.closedFor("metro"))
        now = 15.seconds
        assertNull(gate.closedFor("metro"))
    }

    @Test
    fun non429FailureDoesNotCloseGate() = runTest {
        var now = Duration.ZERO
        val gate = RateLimitGate { now }
        // A non-429 failure inside the block leaves the gate open.
        runCatching { gate.pass("metro") { throw RuntimeException("offline") } }
        assertNull(gate.closedFor("metro"))
        var ran = false
        gate.pass("metro") { ran = true }
        assertTrue(ran)
    }

    @Test
    fun gatesArePerFeedKey() = runTest {
        var now = Duration.ZERO
        val gate = RateLimitGate { now }
        runCatching { gate.pass("feed-a") { throw RateLimitedException(null) } }
        assertEquals(10.seconds, gate.closedFor("feed-a"))
        assertNull(gate.closedFor("feed-b"))
    }

    @Test
    fun retryAfterParsingAcceptsDelaySecondsOnly() {
        assertEquals(30.seconds, parseRetryAfterSeconds("30"))
        assertEquals(30.seconds, parseRetryAfterSeconds(" 30 "))
        assertNull(parseRetryAfterSeconds("Wed, 21 Oct 2015 07:28:00 GMT"))
        assertNull(parseRetryAfterSeconds("-1"))
        assertNull(parseRetryAfterSeconds("soon"))
        assertNull(parseRetryAfterSeconds(null))
    }
}

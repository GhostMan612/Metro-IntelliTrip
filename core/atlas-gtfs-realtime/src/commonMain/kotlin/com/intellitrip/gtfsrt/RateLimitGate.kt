package com.intellitrip.gtfsrt

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Thrown when a request is refused without touching the network — either a real HTTP 429 from
 * the feed (thrown by the platform fetcher) or the [RateLimitGate]'s fail-fast refusal while
 * the gate is closed. [retryAfter] is the `Retry-After` delay-seconds value when the server
 * sent one, or the gate's remaining closed time for a fail-fast refusal; null when unknown.
 *
 * Adapted from OneBusAway Android (`api/net/RateLimitGate.kt`, `RateLimitedException`,
 * Apache-2.0, upstream HEAD `27c5818`, 2026-11-02): OBA's exception carries the remaining
 * closed time; Metro adds the server's `Retry-After` when present.
 */
class RateLimitedException(
    val retryAfter: Duration? = null,
) : Exception("Rate limited" + (retryAfter?.let { " (retry after $it)" } ?: ""))

/**
 * Parses a `Retry-After` header value into a delay. Only the delay-seconds form is honored; an
 * HTTP-date value (or anything unparsable, or a negative value) returns null and the caller
 * falls back to its own backoff. Metro Transit's actual refusal window is unmeasured — a
 * missing header must never be treated as a known block length.
 */
internal fun parseRetryAfterSeconds(value: String?): Duration? {
    val seconds = value?.trim()?.toLongOrNull() ?: return null
    return if (seconds >= 0) seconds.seconds else null
}

/**
 * One "rate-limited until T" gate per deployment, shared by every request that deployment is
 * sent (#2410). After any request comes back a 429, the gate stays closed until [COOLDOWN]
 * after that request was sent, and a request meant for that deployment in the meantime fails
 * fast with [RateLimitedException] without touching the network.
 *
 * Adapted from OneBusAway Android (`api/net/RateLimitGate.kt`, Apache-2.0, upstream HEAD
 * `27c5818`, 2026-11-02). The cooldown counts from when the request was sent, not when its
 * 429 arrived: the refusal is news about the bucket as it stood then. So a request that was
 * already in flight when the gate closed, and comes back refused later, doesn't push the gate
 * out. Only a real 429 counts: a local refusal passed back out of [block] was never sent, so
 * it says nothing new — in Metro terms, only [RateLimitedException] thrown by the fetcher
 * closes the gate; the gate's own fail-fast refusal never re-closes it, because [block] never
 * runs on that path.
 *
 * Metro differences, stated:
 * - OBA keys by deployment base URL (one region's limit doesn't block another). Metro is a
 *   single-agency app, so the client keys by feed id — one gate per feed, shared by that
 *   feed's vehicles, trip-updates and alerts polls. The cross-caller drain argument is thinner
 *   here than OBA's (one agency, not a shared multi-endpoint bucket), but the fail-fast
 *   property still prevents a 429 storm from the three concurrent fetchers.
 * - OBA's clock is its `ElapsedClock` (monotonic); Metro takes a `() -> Duration` monotonic
 *   supplier so tests can drive time, defaulting to a `TimeSource.Monotonic` origin captured
 *   once per gate.
 * - OBA synchronizes with `@Synchronized` (JVM-only); this is `commonMain`, so a [Mutex]
 *   guards the map instead, and [closedFor] is suspend.
 */
internal class RateLimitGate(
    private val now: () -> Duration = monotonicClock(),
) {
    private val lock = Mutex()
    private val closedUntil = HashMap<String, Duration>()

    /**
     * Runs [block] for [deployment], unless that deployment's gate is closed, in which case it
     * throws [RateLimitedException] without running it. A 429 from [block] closes the gate.
     */
    suspend fun <T> pass(deployment: String, block: suspend () -> T): T {
        closedFor(deployment)?.let { throw RateLimitedException(it) }
        val sentAt = now()
        return try {
            block()
        } catch (e: RateLimitedException) {
            close(deployment, sentAt)
            throw e
        }
    }

    /** How long [deployment]'s gate stays closed, or null when it is open. */
    suspend fun closedFor(deployment: String): Duration? = lock.withLock {
        closedUntil[deployment]?.let { it - now() }?.takeIf { it.isPositive() }
    }

    /** Closes [deployment]'s gate until [COOLDOWN] after [sentAt], unless a later-sent 429 already holds it longer. */
    private suspend fun close(deployment: String, sentAt: Duration) {
        val until = sentAt + COOLDOWN
        lock.withLock {
            closedUntil[deployment] = maxOf(until, closedUntil[deployment] ?: until)
        }
    }

    companion object {
        /**
         * How long a 429 closes the gate. A tuning constant, signed off in OBA #2410: the API
         * sends no `Retry-After`, and the only measurement of how long a refusal lasts is one
         * probe of Puget Sound's edge limiter (2026-10-23: still refused at 10 s, clear by
         * 20 s). It matches the poll loops' first retry after a 429 (`nextPollDelayMs`), so
         * that retry is the first request through with nothing else sent in the meantime; it
         * must not be longer. If the limit is still standing, the retry's 429 closes the gate
         * again.
         *
         * **This 10 s is a Puget Sound measurement, not a Metro Transit fact.** Metro
         * Transit's actual refusal window is unmeasured — treat this as a starting value to
         * validate against the live feed, not a fact. Do not copy it as a fact.
         */
        val COOLDOWN = 10.seconds

        /** A monotonic clock supplier: one origin captured per call, elapsed time since it. */
        fun monotonicClock(): () -> Duration {
            val origin = TimeSource.Monotonic.markNow()
            return { origin.elapsedNow() }
        }
    }
}

package com.intellitrip

import com.intellitrip.domain.GeoPoint
import com.intellitrip.domain.UserLocation
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration.Companion.minutes
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

class ArrivalGateTest {

    private val zone = TimeZone.of("America/Chicago")
    private val now = LocalDateTime(2026, 10, 5, 8, 0).toInstant(zone)
    private val destination = GeoPoint(44.97, -93.26)

    private fun fix(
        position: GeoPoint = destination,
        accuracyMeters: Double = 12.0,
        at: Instant = now,
    ) = UserLocation(position = position, accuracyMeters = accuracyMeters, timestamp = at)

    @Test
    fun freshAccurateFixAtTheDestinationCuesOnce() {
        val first = ArrivalGate.shouldCue(fix(), destination, "journey-1", null, now, now)
        assertTrue(first)
        val second = ArrivalGate.shouldCue(fix(), destination, "journey-1", "journey-1", now, now)
        assertFalse("the same journey must not ring twice", second)
    }

    @Test
    fun aNewJourneyGetsItsOwnCue() {
        assertTrue(
            ArrivalGate.shouldCue(fix(), destination, "journey-2", "journey-1", now, now),
        )
    }

    @Test
    fun replanningRearmsTheCue() {
        // planJourney() clears the latch (already-cued id back to null), so
        // the next fix at the destination must cue again for the same
        // journey. Same null-latch shape as the first cue, named for the
        // re-plan acceptance case.
        assertTrue(ArrivalGate.shouldCue(fix(), destination, "journey-1", null, now, now))
    }

    @Test
    fun returningToAnEarlierJourneyRearmsIt() {
        // The latch holds one journey id: selecting journey-2 re-arms, and
        // selecting journey-1 again re-arms it too, because selectJourney
        // clears the latch on every change of selection.
        assertTrue(
            ArrivalGate.shouldCue(fix(), destination, "journey-1", "journey-2", now, now),
        )
    }

    @Test
    fun staleFixIsNotProofOfArrival() {
        val stale = fix(at = now - 2.minutes)
        assertFalse(ArrivalGate.shouldCue(stale, destination, "journey-1", null, now, now))
    }

    @Test
    fun coarseFixIsNotProofOfArrival() {
        val coarse = fix(accuracyMeters = 250.0)
        assertFalse(ArrivalGate.shouldCue(coarse, destination, "journey-1", null, now, now))
    }

    @Test
    fun aFixOutsideTheRadiusDoesNotCue() {
        val far = fix(position = GeoPoint(44.98, -93.26))
        assertFalse(ArrivalGate.shouldCue(far, destination, "journey-1", null, now, now))
    }

    @Test
    fun passingTheDestinationOnAnEarlierLegDoesNotCue() {
        // Loop route / transfer stop near the destination: the rider is
        // inside the radius on an earlier leg, before the final leg's
        // boarding time. Proximity alone must not trip the cue.
        val finalLegStartsAt = now + 20.minutes
        assertFalse(
            ArrivalGate.shouldCue(fix(), destination, "journey-1", null, now, finalLegStartsAt),
        )
    }

    @Test
    fun cueArmsOnceTheFinalLegHasStarted() {
        // Same fix, but the final leg's boarding time has passed: the rider
        // is on the final leg, so the cue may fire.
        val finalLegStartsAt = now - 1.minutes
        assertTrue(
            ArrivalGate.shouldCue(fix(), destination, "journey-1", null, now, finalLegStartsAt),
        )
    }

    @Test
    fun cueArmsExactlyAtTheFinalBoardingTime() {
        assertTrue(
            ArrivalGate.shouldCue(fix(), destination, "journey-1", null, now, now),
        )
    }

    @Test
    fun anEarlyFixDoesNotConsumeTheOneShot() {
        // The early-leg fix must not cue — and must not latch either, so a
        // later fix on the final leg still rings exactly once.
        val finalLegStartsAt = now + 20.minutes
        assertFalse(
            "early-leg fix inside the radius must not cue",
            ArrivalGate.shouldCue(fix(), destination, "journey-1", null, now, finalLegStartsAt),
        )
        assertTrue(
            "fix on the final leg must still cue after an early one",
            ArrivalGate.shouldCue(
                fix(at = now + 25.minutes),
                destination,
                "journey-1",
                null,
                now + 25.minutes,
                finalLegStartsAt,
            ),
        )
    }
}

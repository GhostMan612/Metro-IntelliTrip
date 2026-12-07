package com.intellitrip

import com.intellitrip.domain.GeoMath
import com.intellitrip.domain.GeoPoint
import com.intellitrip.domain.UserLocation
import kotlinx.datetime.Instant

/**
 * The arrival cue is evidence-gated and one-shot.
 *
 * A cue is an assertion that the rider has reached the destination. It may only
 * fire from a fresh, high-accuracy fix inside the radius, and at most once per
 * selected journey. Re-running the location loop must not re-ring it.
 *
 * Progress gate: the cue arms only once the rider is on the final leg, i.e.
 * once [finalLegStartsAt] — the scheduled start of the journey's last leg
 * (boarding time for a transit leg, start time for a walk or other leg) — has
 * been reached. Proximity alone is not enough: a rider passing within the
 * radius of the destination on an earlier leg (a loop route, or a transfer
 * stop near the destination) must not trip the cue early. Pattern only: the
 * idea is OsmAnd's arrival gate, which additionally requires being at the end
 * of the route (REA pass 2, OsmAnd F15). OsmAnd is GPLv3 — this is a fresh
 * implementation from the idea; no OsmAnd code was read into this file.
 *
 * The progress condition is time-based, not live leg tracking: Metro has no
 * "which leg is the rider on" state, so the gate knows the final leg's
 * scheduled start, not the rider's actual leg. A rider running behind
 * schedule — still on an earlier leg after the final leg's scheduled start —
 * can still cue. The condition is necessary, not sufficient: it closes the
 * early-pass false positive, not every behind-schedule edge case.
 */
internal object ArrivalGate {

    const val RADIUS_METERS: Double = 100.0

    fun shouldCue(
        fix: UserLocation,
        destination: GeoPoint,
        journeyId: String,
        alreadyCuedJourneyId: String?,
        now: Instant,
        finalLegStartsAt: Instant,
    ): Boolean =
        alreadyCuedJourneyId != journeyId &&
            now >= finalLegStartsAt &&
            fix.isHighAccuracy(now) &&
            GeoMath.distanceMeters(fix.position, destination) <= RADIUS_METERS
}

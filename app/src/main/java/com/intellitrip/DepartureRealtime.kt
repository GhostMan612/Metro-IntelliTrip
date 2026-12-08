package com.intellitrip

import com.intellitrip.domain.ScheduleRelationship
import com.intellitrip.domain.StopTimeRelationship
import com.intellitrip.domain.TripUpdate
import com.intellitrip.domain.StopTimeUpdate
import com.intellitrip.ui.DepartureStatus
import kotlin.math.abs
import kotlin.time.Duration.Companion.seconds
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate

/**
 * Resolves a scheduled departure against GTFS-Realtime trip updates.
 *
 * This is deliberately pure and strict:
 *
 * - the update must match the trip, stop and service date;
 * - a frequency run must match the provider's start time;
 * - the provider timestamp must be fresh;
 * - a vehicle-position-only feed never produces a prediction;
 * - skipped/canceled stops are explicit states, not a fabricated ETA.
 * - a prediction earlier than scheduled by at least
 *   [EARLY_THRESHOLD_SECONDS] renders EARLY (audit T2-m2), so a rider
 *   does not miss a bus that left before the printed time.
 *
 * A stop the provider says nothing about inherits the delay carried
 * forward from earlier stops on the same trip (audit M9 / Plan I):
 * the delay of the latest earlier stop that carries one applies to
 * the silent stop's scheduled time, and the propagated prediction
 * renders LIVE per the book's `is_live` rule (D3, Plan I). An
 * explicit statement at the target stop — its own time/delay, SKIPPED,
 * or NO_DATA/UNSCHEDULED — always wins over propagation, and no
 * propagation ever crosses a trip boundary.
 *
 * Every rejection returns null, which the board renders as Schedule.
 */
internal object DepartureRealtime {

    /** Same freshness window as the vehicle-follow and live-badge rules. */
    const val MAX_PREDICTION_AGE_SECONDS: Long = 120L

    /** Guards against applying a prediction for a different occurrence. */
    private const val MAX_DEVIATION_SECONDS: Long = 6L * 60L * 60L

    /** Frequency start times are minute-granular in GTFS. */
    private const val FREQUENCY_START_TOLERANCE_SECONDS: Int = 60

    /**
     * Earliness that earns the EARLY status (audit T2-m2).
     *
     * A prediction earlier than scheduled by at least this much is
     * named early; anything less is LIVE. 60 s is a calibration
     * choice mirroring the ±60 s frequency-start tolerance above,
     * not a spec: a bus seconds early is on time, a minute early is
     * worth naming so a rider does not miss it.
     */
    const val EARLY_THRESHOLD_SECONDS: Long = 60L

    data class Prediction(
        val time: Instant,
        val reportedAt: Instant,
        val status: DepartureStatus,
    )

    /**
     * One static stop on the trip being resolved, in stop order.
     *
     * Deliberately a small local shape rather than a coupling to another
     * module's `StopTime`: the board only needs the stop identity, its
     * sequence, and its scheduled departure (for deriving a delay from
     * an upstream absolute time).
     */
    data class TripStop(
        val stopId: String,
        val stopSequence: Int?,
        val scheduledDeparture: Instant?,
    )

    /**
     * Resolves a scheduled departure against GTFS-Realtime trip updates.
     *
     * @param feedHeaderTimestamp `FeedMessage.header.timestamp` for this
     * poll, when the caller knows it. A TripUpdate without its own
     * timestamp takes its age from the feed, never from [fetchedAt]:
     * stamping the local fetch instant re-stamps frozen data as fresh
     * (audit M8 — only ~53% of live TripUpdates carry a timestamp). When
     * neither the update nor the feed carries a timestamp the update's
     * age is unknowable and it is rejected, mirroring the vehicle path's
     * `DISTANT_PAST` discipline.
     * @param fetchedAt retained so the existing call site compiles
     * unchanged; no longer consulted — the local fetch instant is not
     * provider time. Plan O (which owns the call site) should pass the
     * feed header timestamp and drop this parameter.
     * @param stopSequence Static `stop_sequence` of the boarded occurrence. When known and
     * the feed sends sequences, the update is joined by sequence first:
     * a loop/circulator trip serves one `stopId` twice, and the first
     * `stopId` match is the wrong occurrence's ETA.
     * @param tripStops The trip's ordered static stops, when the caller
     * holds them. A stop the provider says nothing about — no update at
     * all, or a SCHEDULED-but-empty one — inherits the delay carried
     * forward from earlier stops (audit M9); the propagated prediction
     * renders LIVE per the book's `is_live` rule (D3, Plan I). Null
     * disables propagation: the occurrence stays on the printed schedule.
     */
    fun resolve(
        updates: List<TripUpdate>,
        tripId: String,
        stopId: String,
        serviceDate: LocalDate,
        scheduled: Instant,
        now: Instant,
        fetchedAt: Instant?,
        feedHeaderTimestamp: Instant? = null,
        frequencyRunStartSeconds: Int? = null,
        stopSequence: Int? = null,
        tripStops: List<TripStop>? = null,
    ): Prediction? {
        // A propagated prediction is only a fallback: an explicit update
        // for this occurrence in a later TripUpdate for the same trip
        // still wins, so it is recorded here and returned after the loop.
        var propagated: Prediction? = null
        for (update in updates) {
            if (update.tripKey.tripId != tripId) continue
            // A provider that supplies a service date is authoritative. An
            // update for yesterday's run must never upgrade today's board.
            if (update.startDate != null && update.startDate != serviceDate) continue

            if (frequencyRunStartSeconds != null) {
                val start = update.startTime?.secondsSinceServiceDayStart ?: continue
                if (abs(start - frequencyRunStartSeconds) > FREQUENCY_START_TOLERANCE_SECONDS) continue
            }

            // M8: reportedAt must come from provider time — the update's
            // own timestamp, else the feed header timestamp. The local
            // fetch instant is never a substitute: a frozen feed re-fetched
            // every 15 s would otherwise re-stamp every timestamp-less
            // update as age ~0 forever.
            val reportedAt = update.timestamp ?: feedHeaderTimestamp ?: continue
            val age = (now - reportedAt).inWholeSeconds
            if (age !in 0..MAX_PREDICTION_AGE_SECONDS) continue

            if (update.scheduleRelationship == ScheduleRelationship.CANCELED) {
                return Prediction(scheduled, reportedAt, DepartureStatus.CANCELED)
            }

            // Only a scheduled trip earns a live prediction. An added,
            // duplicated, replacement or unscheduled trip has no static row
            // on this board, so an update matching a static trip_id here is
            // a duplicate listing, not a second departure to show as live.
            // Skip it rather than suppressing the trip: another update for
            // the same trip may still be the scheduled one.
            if (update.scheduleRelationship != ScheduleRelationship.SCHEDULED) continue

            // Join by stop_sequence first when both sides carry one. A
            // `stopId`-only match is the wrong occurrence on any trip that
            // serves this stop twice, so it is only a fallback for feeds
            // that omit the field entirely: when the feed sends sequences
            // for this trip but none matches this occurrence, the occurrence
            // has no update of its own.
            val stopUpdate = updateForStop(update, stopId, stopSequence)
            if (stopUpdate == null) {
                // No update for this occurrence: carry the delay forward
                // from earlier stops on the same trip (audit M9), recorded
                // as a fallback — an explicit update in a later TripUpdate
                // for this trip still wins.
                if (propagated == null) {
                    propagated = propagatedPrediction(
                        update, tripStops, stopId, stopSequence, scheduled, reportedAt,
                    )
                }
                continue
            }

            when (stopUpdate.scheduleRelationship) {
                StopTimeRelationship.SKIPPED ->
                    return Prediction(scheduled, reportedAt, DepartureStatus.SKIPPED)
                StopTimeRelationship.NO_DATA,
                StopTimeRelationship.UNSCHEDULED,
                -> continue

                StopTimeRelationship.SCHEDULED -> Unit
            }

            // Prefer the provider's absolute time; otherwise apply its delay to
            // this occurrence. Never use the vehicle timestamp as an ETA.
            val absolute = stopUpdate.departureTime ?: stopUpdate.arrivalTime
            val delay = stopUpdate.departureDelaySeconds ?: stopUpdate.arrivalDelaySeconds
            val predicted = absolute ?: delay?.let { scheduled + it.seconds }
            if (predicted == null) {
                // SCHEDULED but empty: the provider said nothing about this
                // occurrence, so a delay carried from upstream applies —
                // the same fallback as the no-update case.
                if (propagated == null) {
                    propagated = propagatedPrediction(
                        update, tripStops, stopId, stopSequence, scheduled, reportedAt,
                    )
                }
                continue
            }

            if (abs((predicted - scheduled).inWholeSeconds) > MAX_DEVIATION_SECONDS) continue

            return Prediction(predicted, reportedAt, statusFor(predicted, scheduled))
        }
        return propagated
    }

    /**
     * Status for a prediction against its scheduled time: EARLY when
     * the prediction is earlier than scheduled by at least
     * [EARLY_THRESHOLD_SECONDS], LIVE otherwise. A late prediction is
     * still LIVE — lateness is already visible in the displayed time.
     */
    private fun statusFor(predicted: Instant, scheduled: Instant): DepartureStatus =
        if ((scheduled - predicted).inWholeSeconds >= EARLY_THRESHOLD_SECONDS) {
            DepartureStatus.EARLY
        } else {
            DepartureStatus.LIVE
        }

    /**
     * Finds the update for one stop occurrence inside [update], joining by
     * stop_sequence first and falling back to stopId only when the feed
     * omits sequences entirely — the same rule [resolve] applies to its
     * target. Returns null when the occurrence has no update, including
     * the M6 case: the feed sends sequences but none matches.
     */
    private fun updateForStop(
        update: TripUpdate,
        stopId: String,
        stopSequence: Int?,
    ): StopTimeUpdate? {
        val bySequence = if (stopSequence != null) {
            update.stopTimeUpdates.firstOrNull { it.stopSequence == stopSequence }
        } else {
            null
        }
        return bySequence
            ?: if (stopSequence != null && update.stopTimeUpdates.any { it.stopSequence != null }) {
                null
            } else {
                update.stopTimeUpdates.firstOrNull { it.stopKey.stopId == stopId }
            }
    }

    /**
     * The delay one stop's update carries, in seconds, or null when it
     * carries none. Prefers the provider's absolute time — derived
     * against the stop's scheduled departure when known — over its
     * delay fields, mirroring the target path in [resolve].
     */
    private fun delayOf(update: StopTimeUpdate, scheduledDeparture: Instant?): Int? {
        val absolute = update.departureTime ?: update.arrivalTime
        if (absolute != null && scheduledDeparture != null) {
            return (absolute - scheduledDeparture).inWholeSeconds.toInt()
        }
        return update.departureDelaySeconds ?: update.arrivalDelaySeconds
    }

    /**
     * Carries the delay forward along the trip's static stop order up to
     * (excluding) the target occurrence (audit M9). Each earlier stop's
     * update — joined by sequence first, stopId fallback — overrides the
     * carried delay when it carries one; stops the provider says nothing
     * about, or marks SKIPPED/NO_DATA/UNSCHEDULED, leave it unchanged.
     * Never crosses a trip boundary: the walk runs inside the one
     * matched [update]. Returns null when the target is not in
     * [tripStops] or nothing upstream carries a delay.
     */
    private fun carriedDelay(
        update: TripUpdate,
        tripStops: List<TripStop>,
        stopId: String,
        stopSequence: Int?,
    ): Int? {
        val ordered = tripStops.sortedBy { it.stopSequence ?: Int.MAX_VALUE }
        val targetIndex = ordered.indexOfFirst { row ->
            if (stopSequence != null) row.stopSequence == stopSequence
            else row.stopId == stopId
        }
        if (targetIndex < 0) return null
        var carried: Int? = null
        for (row in ordered.subList(0, targetIndex)) {
            val stopUpdate = updateForStop(update, row.stopId, row.stopSequence) ?: continue
            if (stopUpdate.scheduleRelationship != StopTimeRelationship.SCHEDULED) continue
            delayOf(stopUpdate, row.scheduledDeparture)?.let { carried = it }
        }
        return carried
    }

    /**
     * The propagated prediction for the target occurrence, if any: the
     * delay carried forward from earlier stops on this trip, applied to
     * the target's scheduled time. Null when nothing upstream carries a
     * delay, or the carried delay would move the departure by more than
     * the deviation guard allows.
     */
    private fun propagatedPrediction(
        update: TripUpdate,
        tripStops: List<TripStop>?,
        stopId: String,
        stopSequence: Int?,
        scheduled: Instant,
        reportedAt: Instant,
    ): Prediction? {
        val carried = tripStops?.let { carriedDelay(update, it, stopId, stopSequence) } ?: return null
        val predicted = scheduled + carried.seconds
        if (abs((predicted - scheduled).inWholeSeconds) > MAX_DEVIATION_SECONDS) return null
        return Prediction(predicted, reportedAt, statusFor(predicted, scheduled))
    }
}

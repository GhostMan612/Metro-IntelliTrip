package com.intellitrip.routing

import com.intellitrip.domain.Leg
import com.intellitrip.domain.RealtimeStatus
import com.intellitrip.domain.ScheduleRelationship
import com.intellitrip.domain.Transfer
import com.intellitrip.domain.TransferConfidence
import com.intellitrip.domain.TransferConnection
import com.intellitrip.domain.TripUpdate
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/**
 * Scores a single [TransferConnection].
 *
 * Every outcome carries a rationale so the UI can explain itself. The scorer is
 * deliberately conservative: absent or stale realtime information yields
 * `UNKNOWN` rather than false reassurance.
 *
 * REA R7 / GraphHopper foot model (see `FootWalkModel` in
 * StaticNetworkPlanner.kt): the 5/2-minute comfortable/tight buffers
 * below used to be judged on connections whose walks were
 * straight-line radius estimates at a flat 1.35 m/s. The planner now
 * computes those walks with the GraphHopper calibration — steps
 * walks at 3 km/h against a 5 km/h mean, charged under the 1.4x
 * crow-flies safety factor — so a stairs transfer must clear a
 * longer walk before it is offered at all, and the connection that
 * arrives here carries the calibrated walk as
 * [TransferConnection.walkingDuration]. The thresholds themselves are
 * deliberately UNCHANGED: the realism lives in the durations feeding
 * the scorer, and scoring the same walk twice (once in the planner,
 * once here) would double-penalize it. The verdict therefore keys
 * off the buffer alone.
 */
class TransferConfidenceScorer(
    private val comfortableBuffer: Duration = 5.minutes,
    private val tightBuffer: Duration = 2.minutes,
    private val staleAfter: Duration = 10.minutes,
) {

    data class Inputs(
        val connection: TransferConnection,
        val arrivingUpdate: TripUpdate? = null,
        val departingUpdate: TripUpdate? = null,
        val transfer: Transfer? = null,
        val now: Instant = Clock.System.now(),
    )

    fun score(inputs: Inputs): TransferConnection {
        val scored = evaluate(inputs)
        return inputs.connection.copy(confidence = scored.confidence, rationale = scored.rationale)
    }

    private data class Verdict(val confidence: TransferConfidence, val rationale: String)

    private fun evaluate(inputs: Inputs): Verdict {
        val connection = inputs.connection
        val arriving = inputs.arrivingUpdate
        val departing = inputs.departingUpdate

        if (departing?.scheduleRelationship == ScheduleRelationship.CANCELED ||
            connection.departingLeg.realtimeStatus == RealtimeStatus.CANCELED
        ) {
            return Verdict(TransferConfidence.LOW, "Departing trip is canceled")
        }

        // Without usable realtime information we do not claim certainty.
        if (arriving == null || departing == null) {
            return Verdict(TransferConfidence.SCHEDULED_UNKNOWN, "No realtime information for this transfer")
        }
        val stale = isStale(arriving, inputs.now) || isStale(departing, inputs.now)
        if (stale) {
            return Verdict(TransferConfidence.SCHEDULED_UNKNOWN, "Realtime information is stale")
        }

        val minTransfer = inputs.transfer?.minTransferSeconds
        val buffer = connection.predictedBuffer ?: connection.scheduledBuffer

        if (buffer.isNegative()) {
            return Verdict(TransferConfidence.LOW, "Predicted arrival is after the connecting departure")
        }
        if (minTransfer != null && buffer.inWholeSeconds < minTransfer) {
            return Verdict(
                TransferConfidence.LOW,
                "Buffer ${buffer.inWholeSeconds}s is below the minimum transfer time of ${minTransfer}s",
            )
        }
        if (buffer < tightBuffer) {
            return Verdict(TransferConfidence.MEDIUM, "Tight transfer buffer of ${buffer.inWholeSeconds}s")
        }
        if (buffer >= comfortableBuffer) {
            return Verdict(TransferConfidence.HIGH, "Comfortable transfer buffer of ${buffer.inWholeSeconds}s")
        }
        return Verdict(TransferConfidence.MEDIUM, "Transfer buffer of ${buffer.inWholeSeconds}s")
    }

    private fun isStale(update: TripUpdate, now: Instant): Boolean {
        val timestamp = update.timestamp ?: return true
        val age = now - timestamp
        return age.isNegative() || age > staleAfter
    }
}

/** Worst confidence across a journey's connections; journeys without transfers are `null`. */
fun worstTransferConfidence(connections: List<TransferConnection>): TransferConfidence? =
    connections.minByOrNull { it.confidence.ordinal }?.confidence

fun Leg.Transit.isRealtimeKnown(): Boolean = realtimeStatus != RealtimeStatus.NO_DATA
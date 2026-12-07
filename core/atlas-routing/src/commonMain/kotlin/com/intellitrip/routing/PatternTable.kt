// As Above, So Below. As Within, So Without.
// The Future Dictates the Past and the Past is Always Present.
package com.intellitrip.routing

import com.intellitrip.domain.RouteKey
import com.intellitrip.domain.StopKey
import com.intellitrip.domain.StopTime
import com.intellitrip.domain.Trip
import com.intellitrip.domain.TripKey

/**
 * One distinct route pattern: a route and an ordered stop sequence.
 * Trips sharing a pattern stop at exactly the same stops in the same
 * order; they differ only in times. This is the grouping unit the
 * Phase B RAPTOR engine scans (see docs/decisions/ADR-008).
 */
internal class RoutePattern(
    val patternId: Int,
    val routeKey: RouteKey,
    /** Ordered stops of the pattern (ascending `stopSequence`). */
    val stopKeys: List<StopKey>,
)

/**
 * CSR-friendly pattern-grouped view of a feed's trips (D1/D5 Phase A
 * contract; ADR-008). Purely additive scaffolding: nothing routes on
 * this yet, and no public API changes.
 *
 * Layout mirrors the planned STIDX v5 sections:
 * - [stopDictionary]: every stop appearing in any grouped trip, sorted
 *   by stop id; index = stop ordinal.
 * - [patternStopOffsets] / [patternStopOrdinals]: pattern → stops CSR
 *   (offsets has `patterns.size + 1` entries).
 * - [stopPatternOffsets] / [stopPatterns]: stop → patterns reverse CSR
 *   (each pattern listed once per distinct stop it serves).
 * - [tripKeysByPattern]: trips per pattern, sorted by first-stop
 *   departure (nulls last, then trip id) — the order a RAPTOR route
 *   scan boards them.
 * - [patternIdByTrip]: trip → owning pattern.
 *
 * Deterministic: pattern ids are assigned in (route id, stop sequence)
 * lex order regardless of input trip order, so tests and Phase B can
 * rely on stable ids for a given feed. Trips with no stop times are
 * excluded (they serve no pattern).
 */
internal class PatternTable private constructor(
    val patterns: List<RoutePattern>,
    val stopDictionary: List<StopKey>,
    val patternStopOffsets: IntArray,
    val patternStopOrdinals: IntArray,
    val stopPatternOffsets: IntArray,
    val stopPatterns: IntArray,
    val tripKeysByPattern: List<List<TripKey>>,
    val patternIdByTrip: Map<TripKey, Int>,
) {

    /** Stop ordinal for [stopKey], or -1 when the stop serves no grouped trip. */
    fun stopOrdinal(stopKey: StopKey): Int = stopOrdinalByKey[stopKey] ?: -1

    private val stopOrdinalByKey: Map<StopKey, Int> =
        stopDictionary.withIndex().associate { (index, stopKey) -> stopKey to index }

    companion object {
        internal fun build(trips: List<Trip>, stopTimes: List<StopTime>): PatternTable {
            val timesByTrip = stopTimes.groupBy { it.tripKey }
            val tripsByRoute = trips.groupBy { it.routeKey }

            data class GroupKey(val routeKey: RouteKey, val stopKeys: List<StopKey>)

            // Group trips by (route, ordered stops). Trips without times
            // serve no pattern and are excluded.
            val groups = mutableMapOf<GroupKey, MutableList<Trip>>()
            for ((routeKey, routeTrips) in tripsByRoute) {
                for (trip in routeTrips) {
                    val rows = timesByTrip[trip.key]
                    if (rows.isNullOrEmpty()) continue
                    val orderedStops = rows.sortedBy { it.stopSequence }.map { it.stopKey }
                    groups.getOrPut(GroupKey(routeKey, orderedStops)) { mutableListOf() } += trip
                }
            }

            // Deterministic pattern ids: route id, then stop-id sequence.
            val sortedGroupKeys = groups.keys.sortedWith(
                compareBy<GroupKey> { it.routeKey.routeId }
                    .thenBy { group -> group.stopKeys.joinToString("|") { it.stopId } }
            )

            val stopDictionary = sortedGroupKeys
                .flatMap { it.stopKeys }
                .toSet()
                .sortedBy { it.stopId }
            val stopOrdinal = stopDictionary.withIndex().associate { (index, stopKey) -> stopKey to index }

            val patterns = sortedGroupKeys.mapIndexed { index, group ->
                RoutePattern(patternId = index, routeKey = group.routeKey, stopKeys = group.stopKeys)
            }

            val patternStopOffsets = IntArray(patterns.size + 1)
            val patternStopOrdinals = IntArray(patterns.sumOf { it.stopKeys.size })
            patterns.forEachIndexed { index, pattern ->
                patternStopOffsets[index + 1] = patternStopOffsets[index] + pattern.stopKeys.size
                pattern.stopKeys.forEachIndexed { position, stopKey ->
                    patternStopOrdinals[patternStopOffsets[index] + position] = stopOrdinal.getValue(stopKey)
                }
            }

            // Reverse CSR: stop -> distinct patterns serving it.
            val patternsByStop = List(stopDictionary.size) { mutableListOf<Int>() }
            for (pattern in patterns) {
                for (stopKey in pattern.stopKeys.toSet()) {
                    patternsByStop[stopOrdinal.getValue(stopKey)] += pattern.patternId
                }
            }
            val stopPatternOffsets = IntArray(stopDictionary.size + 1)
            val stopPatterns = IntArray(patternsByStop.sumOf { it.size })
            patternsByStop.forEachIndexed { ordinal, patternIds ->
                stopPatternOffsets[ordinal + 1] = stopPatternOffsets[ordinal] + patternIds.size
                patternIds.forEachIndexed { position, patternId ->
                    stopPatterns[stopPatternOffsets[ordinal] + position] = patternId
                }
            }

            // Trips per pattern sorted by first-stop departure (nulls last).
            val tripKeysByPattern = sortedGroupKeys.map { group ->
                groups.getValue(group).sortedWith(
                    compareBy<Trip> { trip ->
                        val firstRow = timesByTrip.getValue(trip.key).minByOrNull { it.stopSequence }
                        val seconds = (firstRow?.departureTime ?: firstRow?.arrivalTime)
                            ?.secondsSinceServiceDayStart
                        if (seconds == null) Int.MAX_VALUE else seconds
                    }.thenBy { it.key.tripId }
                ).map { it.key }
            }

            val patternIdByTrip = mutableMapOf<TripKey, Int>()
            tripKeysByPattern.forEachIndexed { patternId, tripKeys ->
                for (tripKey in tripKeys) patternIdByTrip[tripKey] = patternId
            }

            return PatternTable(
                patterns = patterns,
                stopDictionary = stopDictionary,
                patternStopOffsets = patternStopOffsets,
                patternStopOrdinals = patternStopOrdinals,
                stopPatternOffsets = stopPatternOffsets,
                stopPatterns = stopPatterns,
                tripKeysByPattern = tripKeysByPattern,
                patternIdByTrip = patternIdByTrip,
            )
        }
    }
}

package com.intellitrip.domain

/**
 * Dormant fare reference model — D6 (GTFS-Fares v2) NOT settled.
 *
 * Adapted from GraphHopper's `reader-gtfs` fare package
 * (`reader-gtfs/src/main/java/com/graphhopper/gtfs/fare/`, Apache License 2.0,
 * Copyright 2012–2026 GraphHopper GmbH), HEAD `4a0064b4` (2026-12-07).
 * Original classes: `Amount`, `Trip.Segment`, `SanitizedFareRule`,
 * `RouteRule`, `OriginDestinationRule`, `ZoneRule`.
 *
 * Changes from upstream (all stated, per Apache-2.0 §4):
 * - Java → Kotlin, as KMP `commonMain` value types. No behaviour change in
 *   the rule predicates; [ZoneFareRule] keeps upstream's exact semantics,
 *   including an empty rule zone set never applying and a segment with no
 *   zones matching any non-empty rule set (`containsAll` of the empty set).
 * - `Amount`'s `java.math.BigDecimal` cannot exist in `commonMain`
 *   (JVM-only). [FareAmount] stores the price in the currency's minor unit
 *   (e.g. cents for USD) as a [Long]; a GTFS decimal price converts at
 *   parse time using the currency exponent. Exactness is preserved; the
 *   representation is not the upstream one.
 * - Renamed for the Metro domain: `Trip.Segment` → [FareSegment] (Metro
 *   already models a planned trip as [JourneyOption]/[Leg]; upstream's
 *   `Trip` wrapper was only a `List<Segment>` holder, so it is a plain
 *   `List<FareSegment>` here, not a type), `SanitizedFareRule` → [FareRule]
 *   (there is no raw GTFS fare-rule type in Metro for "sanitized" to
 *   contrast with), `RouteRule` → [RouteFareRule],
 *   `OriginDestinationRule` → [OriginDestinationFareRule],
 *   `ZoneRule` → [ZoneFareRule]. `FareSegment.originId`/`destinationId`
 *   are nullable: a stop without a `zone_id` has no origin/destination
 *   zone, and upstream's `String.equals` comparison yields false for it,
 *   which `==` reproduces here.
 * - Upstream's fare *engine* is NOT ported: `Fares`, `FareAssignment`,
 *   `Ticket`, `TicketPurchase`, `TicketPurchaseScoreCalculator` all take
 *   `com.conveyal.gtfs.model.Fare`/`FareRule` (Conveyal gtfs-lib), a
 *   dependency Metro does not have, and Metro has no fare model, no fare
 *   parser, and no fare files in the live feed (feed version `1796316386`
 *   ships no `fare_attributes.txt` / `fare_rules.txt`). The engine also
 *   carries a GraphHopper-tuned magic constant (a 60.0 penalty per
 *   fareless segment in the ticket score) and a known multi-currency
 *   limitation (`cheapestFare` takes the first currency group). When D6
 *   defines Metro's fare model, the engine is reimplemented against it,
 *   and these rule types are the seam it plugs into: a fare applies to a
 *   segment when any of its rules applies
 *   (`rules.any { it.appliesTo(segment) }`, mirroring upstream
 *   `Fares.applies`).
 *
 * Dormant: nothing in the repo produces a [FareSegment] or consumes a
 * [FareRule] today, and no fare data is invented here. This file exists so
 * the D6 design starts from a proven rule shape instead of a blank page.
 */
data class FareAmount(
    /** Price in the currency's minor unit (e.g. cents for USD). */
    val amountMinorUnits: Long,
    /** ISO 4217 currency code, as in GTFS `fare_attributes.currency_type`. */
    val currencyType: String,
)

/**
 * One transit ride (one boarding) inside a planned trip, as seen by the
 * fare rules. Upstream `Trip.Segment`.
 *
 * @param startTimeSeconds boarding time, epoch seconds. Upstream compares
 *   this against `transfer_duration` (seconds) when reusing a ticket, so
 *   the unit is seconds, not milliseconds.
 * @param zones the `zone_id`s of the boarding and alighting stops (empty
 *   when the stops carry no zone).
 */
data class FareSegment(
    val feedId: String,
    val routeId: String,
    val startTimeSeconds: Long,
    val originId: String?,
    val destinationId: String?,
    val zones: Set<String> = emptySet(),
)

/** A sanitized GTFS fare rule: a pure predicate over a [FareSegment]. */
sealed interface FareRule {
    fun appliesTo(segment: FareSegment): Boolean
}

/** Applies when the segment rides this route. Upstream `RouteRule`. */
data class RouteFareRule(val routeId: String) : FareRule {
    override fun appliesTo(segment: FareSegment): Boolean = routeId == segment.routeId
}

/**
 * Applies when the segment runs from this origin zone to this destination
 * zone. Upstream `OriginDestinationRule`.
 */
data class OriginDestinationFareRule(val originId: String, val destinationId: String) : FareRule {
    override fun appliesTo(segment: FareSegment): Boolean =
        originId == segment.originId && destinationId == segment.destinationId
}

/**
 * Applies when every zone the segment touches is inside this rule's zone
 * set. Upstream `ZoneRule` — including its edge cases: an empty rule set
 * never applies, and a segment with no zones applies to any non-empty
 * rule set.
 */
data class ZoneFareRule(val zones: Set<String>) : FareRule {
    override fun appliesTo(segment: FareSegment): Boolean {
        if (zones.isEmpty()) return false
        return zones.containsAll(segment.zones)
    }
}

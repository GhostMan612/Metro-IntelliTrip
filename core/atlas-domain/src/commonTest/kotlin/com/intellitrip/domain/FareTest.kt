package com.intellitrip.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * Tests for the GraphHopper-adapted fare rule model ([Fare.kt]). Every
 * assertion mirrors an upstream predicate in
 * `reader-gtfs/.../gtfs/fare/` at HEAD `4a0064b4`; the zone edge cases
 * pin upstream's exact behaviour rather than the behaviour one might
 * expect.
 */
class FareTest {

    private fun segment(
        routeId: String = "10",
        originId: String? = "1",
        destinationId: String? = "2",
        zones: Set<String> = setOf("1", "2"),
    ) = FareSegment(
        feedId = "metro-transit",
        routeId = routeId,
        startTimeSeconds = 1_700_000_000L,
        originId = originId,
        destinationId = destinationId,
        zones = zones,
    )

    @Test
    fun routeRuleMatchesOnlyItsOwnRoute() {
        val rule = RouteFareRule("10")
        assertTrue(rule.appliesTo(segment(routeId = "10")))
        assertFalse(rule.appliesTo(segment(routeId = "21")))
    }

    @Test
    fun originDestinationRuleNeedsBothZonesToMatch() {
        val rule = OriginDestinationFareRule("1", "2")
        assertTrue(rule.appliesTo(segment(originId = "1", destinationId = "2")))
        assertFalse(rule.appliesTo(segment(originId = "1", destinationId = "3")))
        assertFalse(rule.appliesTo(segment(originId = "3", destinationId = "2")))
        // A segment with no origin zone never matches (upstream `equals`).
        assertFalse(rule.appliesTo(segment(originId = null, destinationId = "2")))
    }

    @Test
    fun zoneRuleAppliesWhenSegmentZonesAreInsideTheRuleSet() {
        val rule = ZoneFareRule(setOf("1", "2", "3"))
        assertTrue(rule.appliesTo(segment(zones = setOf("1", "2"))))
        assertFalse(rule.appliesTo(segment(zones = setOf("1", "4"))))
    }

    @Test
    fun zoneRuleWithNoZonesNeverApplies() {
        // Upstream `ZoneRule.appliesTo` returns false for an empty rule set.
        assertFalse(ZoneFareRule(emptySet()).appliesTo(segment(zones = setOf("1"))))
    }

    @Test
    fun zoneRuleAppliesToAZoneLessSegment() {
        // Upstream edge case, pinned: `containsAll` of the empty set is
        // true, so a segment with no zones matches any non-empty rule set.
        assertTrue(ZoneFareRule(setOf("1", "2")).appliesTo(segment(zones = emptySet())))
    }

    @Test
    fun fareAmountIsAValueWithCurrency() {
        assertEquals(FareAmount(250, "USD"), FareAmount(250, "USD"))
        assertNotEquals(FareAmount(250, "USD"), FareAmount(250, "EUR"))
        assertNotEquals(FareAmount(250, "USD"), FareAmount(275, "USD"))
    }

    @Test
    fun aFareAppliesWhenAnyOfItsRulesApplies() {
        // The consumption pattern upstream `Fares.applies` uses: a fare
        // with no rules applies outright; otherwise any matching rule
        // is enough.
        val rules = listOf(RouteFareRule("21"), ZoneFareRule(setOf("1", "2")))
        assertTrue(rules.any { it.appliesTo(segment(routeId = "10")) })
        assertFalse(rules.any { it.appliesTo(segment(routeId = "10", zones = setOf("9"))) })
    }
}

package com.intellitrip.domain

import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Unit tests for the alert active-window planning ported from OneBusAway
 * (`planActiveAlerts` / `activeAlertFor` / `severityOf`, Apache-2.0, upstream HEAD `27c5818`).
 * The filter-first, group-by-content-key shape and the unknown-severity rule are OBA's; the
 * window model is Metro's own `AlertActiveWindow`.
 */
class AlertPlanningTest {

    private val now = Instant.fromEpochSeconds(1_791_158_400L) // 2026-10-05T00:00:00Z

    private fun alert(
        id: String,
        headline: String = "Blue Line: buses replace trains",
        description: String? = "Use route 902",
        url: String? = "https://www.metrotransit.org/alerts",
        severity: AlertSeverity = AlertSeverity.WARNING,
        activePeriod: List<AlertActiveWindow> = emptyList(),
    ): ServiceAlert = ServiceAlert(
        id = id,
        headline = headline,
        severity = severity,
        affectedRoutes = setOf(RouteKey(FeedId("metro-transit-regional"), "901")),
        affectedStops = emptySet(),
        affectsAgency = null,
        description = description,
        url = url,
        activePeriod = activePeriod,
    )

    private fun window(
        startSeconds: Long?,
        endSeconds: Long?,
    ): AlertActiveWindow = AlertActiveWindow(
        start = startSeconds?.let { Instant.fromEpochSeconds(it) },
        end = endSeconds?.let { Instant.fromEpochSeconds(it) },
    )

    @Test
    fun alertWithNoWindowIsAlwaysActive() {
        assertTrue(isAlertActive(alert("a"), now))
    }

    @Test
    fun alertInsideItsWindowIsActive() {
        val active = alert(
            "a",
            activePeriod = listOf(window(1_791_154_800L, 1_791_162_000L)),
        )
        assertTrue(isAlertActive(active, now))
    }

    @Test
    fun expiredAlertIsInactive() {
        val expired = alert(
            "a",
            activePeriod = listOf(window(1_791_147_600L, 1_791_154_800L)),
        )
        assertTrue(!isAlertActive(expired, now))
    }

    @Test
    fun futureAlertIsInactive() {
        val future = alert(
            "a",
            activePeriod = listOf(window(1_791_162_000L, 1_791_169_200L)),
        )
        assertTrue(!isAlertActive(future, now))
    }

    @Test
    fun openEndedWindowIsActive() {
        val open = alert(
            "a",
            activePeriod = listOf(window(1_791_154_800L, null)),
        )
        assertTrue(isAlertActive(open, now))
    }

    @Test
    fun activeIfAnyWindowCoversNow() {
        val split = alert(
            "a",
            activePeriod = listOf(
                window(1_791_147_600L, 1_791_154_800L),
                window(1_791_154_800L, 1_791_162_000L),
            ),
        )
        assertTrue(isAlertActive(split, now))
    }

    @Test
    fun windowBoundsAreInclusive() {
        val startsNow = alert("a", activePeriod = listOf(window(1_791_158_400L, 1_791_162_000L)))
        assertTrue(isAlertActive(startsNow, now))
        val endsNow = alert("b", activePeriod = listOf(window(1_791_154_800L, 1_791_158_400L)))
        assertTrue(isAlertActive(endsNow, now))
    }

    @Test
    fun planActiveAlertsFiltersExpiredFirstThenGroupsByContent() {
        // An expired duplicate must not become the group's representative and suppress the
        // still-active one (OBA #1593): the active alert survives, the expired one does not.
        val expired = alert("old-id")
        val live = alert("new-id")
        val groups = planActiveAlerts(
            listOf(
                expired.copy(activePeriod = listOf(window(1_791_147_600L, 1_791_154_800L))),
                live,
            ),
            now,
        )
        assertEquals(1, groups.size)
        assertEquals("new-id", groups.single().representative.id)
        assertEquals(setOf("new-id"), groups.single().alertIds)
    }

    @Test
    fun planActiveAlertsGroupsRepublishedDuplicatesUnderOneContentKey() {
        // The same disruption republished under a fresh id reads as one row, carrying both ids
        // so hide state follows the content as the feed rotates ids.
        val first = alert("id-1")
        val republished = alert("id-2")
        val groups = planActiveAlerts(listOf(first, republished), now)
        assertEquals(1, groups.size)
        assertEquals("id-1", groups.single().representative.id)
        assertEquals(setOf("id-1", "id-2"), groups.single().alertIds)
    }

    @Test
    fun planActiveAlertsKeepsDistinctContentSeparate() {
        val a = alert("id-1", headline = "Blue Line: buses replace trains")
        val b = alert("id-2", headline = "Elevator out of service")
        assertEquals(2, planActiveAlerts(listOf(a, b), now).size)
    }

    @Test
    fun activeAlertForReturnsFirstActiveId() {
        assertEquals(
            "id-2",
            activeAlertFor(listOf("id-1", "id-2", "id-3"), setOf("id-2", "id-3")),
        )
        assertNull(activeAlertFor(listOf("id-1", "id-2"), setOf("id-3")))
        assertNull(activeAlertFor(emptyList(), setOf("id-1")))
    }

    @Test
    fun severityOfNeverDemotesUnknownToInfo() {
        // OBA `severityOf`: only an explicit INFO is INFO; unknown severity maps to WARNING.
        assertEquals(AlertSeverity.SEVERE, alertSeverityOf(4))
        assertEquals(AlertSeverity.WARNING, alertSeverityOf(3))
        assertEquals(AlertSeverity.INFO, alertSeverityOf(2))
        assertEquals(AlertSeverity.WARNING, alertSeverityOf(1))
        assertEquals(AlertSeverity.WARNING, alertSeverityOf(99))
    }

    @Test
    fun contentKeyDistinguishesHeadlineDescriptionUrlAndSeverity() {
        val base = alert("id-1")
        assertEquals(base.contentKey, alert("id-2").contentKey)
        assertTrue(base.contentKey != alert("id-2", headline = "Other").contentKey)
        assertTrue(base.contentKey != alert("id-2", description = "Other").contentKey)
        assertTrue(base.contentKey != alert("id-2", url = "https://example.invalid").contentKey)
        assertTrue(base.contentKey != alert("id-2", severity = AlertSeverity.SEVERE).contentKey)
    }
}

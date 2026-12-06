package com.intellitrip.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

class GtfsServiceTimeTest {
    @Test
    fun parsesOrdinaryTimes() {
        assertEquals(84600, GtfsServiceTime.parse("23:30:00").secondsSinceServiceDayStart)
        assertEquals(3600, GtfsServiceTime.parse("1:00:00").secondsSinceServiceDayStart)
    }

    @Test
    fun preservesTimesBeyondMidnight() {
        assertEquals(87300, GtfsServiceTime.parse("24:15:00").secondsSinceServiceDayStart)
        assertEquals(91800, GtfsServiceTime.parse("25:30:00").secondsSinceServiceDayStart)
        assertEquals(93900, GtfsServiceTime.parse("26:05:00").secondsSinceServiceDayStart)
    }

    @Test
    fun doesNotWrapAtMidnight() {
        val t = GtfsServiceTime.parse("26:05:00")
        assertEquals(26, t.hours)
        assertEquals(93900, t.secondsSinceServiceDayStart)
    }

    @Test
    fun formatsDeterministically() {
        assertEquals("25:30:00", GtfsServiceTime.parse("25:30:00").format())
        assertEquals("1:05:00", GtfsServiceTime.parse("1:05:00").format())
    }

    @Test
    fun rejectsMalformedValues() {
        assertFailsWith<IllegalArgumentException> { GtfsServiceTime.parse("12:60:00") }
        assertFailsWith<IllegalArgumentException> { GtfsServiceTime.parse("12:00:60") }
        assertFailsWith<IllegalArgumentException> { GtfsServiceTime.parse("12:00") }
        assertFailsWith<IllegalArgumentException> { GtfsServiceTime.parse("ab:cd:ef") }
        assertFailsWith<IllegalArgumentException> { GtfsServiceTime.parse("12:0:00") }
    }

    @Test
    fun rejectsNegativeSeconds() {
        assertFailsWith<IllegalArgumentException> { GtfsServiceTime.ofSeconds(-1) }
    }

    @Test
    fun differsFromServiceDayStart() {
        assertNotEquals(GtfsServiceTime.ofSeconds(0), GtfsServiceTime.parse("24:00:00"))
    }

    @Test
    fun instantOnAnchorsAtNoonMinusTwelveHoursOnSpringForward() {
        // Audit M1 / Plan A: on Sun 8 Mar 2026 clocks jump 02:00 CST -> 03:00 CDT.
        // A midnight + Duration anchor puts every post-transition departure one
        // hour late; noon is CDT (17:00 UTC), so noon minus 12h is 05:00 UTC.
        val zone = TimeZone.of("America/Chicago")
        val date = LocalDate(2026, 3, 8)
        assertEquals(Instant.parse("2026-03-08T15:00:00Z"), GtfsServiceTime.parse("10:00:00").instantOn(date, zone))
        assertEquals(Instant.parse("2026-03-09T06:30:00Z"), GtfsServiceTime.parse("25:30:00").instantOn(date, zone))
    }

    @Test
    fun instantOnAnchorsAtNoonMinusTwelveHoursOnFallBack() {
        // Sun 1 Nov 2026: clocks fall back 02:00 CDT -> 01:00 CST. Noon is CST
        // (18:00 UTC), so noon minus 12h is 06:00 UTC.
        val zone = TimeZone.of("America/Chicago")
        val date = LocalDate(2026, 11, 1)
        assertEquals(Instant.parse("2026-11-01T16:00:00Z"), GtfsServiceTime.parse("10:00:00").instantOn(date, zone))
        assertEquals(Instant.parse("2026-11-02T07:30:00Z"), GtfsServiceTime.parse("25:30:00").instantOn(date, zone))
    }

    @Test
    fun instantOnResolvesOrdinaryDays() {
        // The noon anchor agrees with the old midnight anchor on ordinary days;
        // it only differs where a DST transition falls between midnight and noon.
        val zone = TimeZone.of("America/Chicago")
        val date = LocalDate(2026, 10, 5)
        assertEquals(Instant.parse("2026-10-05T15:00:00Z"), GtfsServiceTime.parse("10:00:00").instantOn(date, zone))
        assertEquals(Instant.parse("2026-10-06T06:30:00Z"), GtfsServiceTime.parse("25:30:00").instantOn(date, zone))
    }

    @Test
    fun rawSecondsInstantOnAcceptsValuesBeyondTheGtfsRange() {
        // Frequency expansion can produce values above MAX_SECONDS; the
        // raw-seconds overload must not throw for them.
        val zone = TimeZone.of("America/Chicago")
        assertEquals(
            Instant.parse("2026-10-09T09:00:00Z"),
            GtfsServiceTime.instantOn(100 * 3600, LocalDate(2026, 10, 5), zone),
        )
    }
}
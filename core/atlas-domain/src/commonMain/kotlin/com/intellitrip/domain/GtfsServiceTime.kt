package com.intellitrip.domain

import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds

/**
 * GTFS schedule time expressed as a nonnegative offset in seconds from the
 * start of the transit service day. GTFS permits hours above 24, so values
 * beyond 23:59:59 are valid and must never be wrapped at midnight.
 */
data class GtfsServiceTime(val secondsSinceServiceDayStart: Int) {

    init {
        require(secondsSinceServiceDayStart in 0..MAX_SECONDS) {
            "GTFS service time out of valid range: $secondsSinceServiceDayStart"
        }
    }

    val hours: Int get() = secondsSinceServiceDayStart / 3600
    val minutes: Int get() = (secondsSinceServiceDayStart % 3600) / 60
    val seconds: Int get() = secondsSinceServiceDayStart % 60

    fun format(): String {
        fun pad(n: Int) = n.toString().padStart(2, '0')
        return "$hours:${pad(minutes)}:${pad(seconds)}"
    }

    /**
     * Resolves this service time to an absolute instant on [date] in [zone].
     *
     * Pack 1 rule (audit M1, Plan A): the service-day clock is anchored at
     * noon minus 12 hours, never at midnight plus an absolute duration. Noon
     * always exists — DST transitions happen at 2:00/3:00 AM, never noon — so
     * the conversion is unambiguous, and times after a DST transition land on
     * the correct instant instead of one hour off. Times past 24:00:00 land
     * on the following calendar day, as before.
     */
    fun instantOn(date: LocalDate, zone: TimeZone = TimeZone.of("America/Chicago")): Instant =
        instantOn(secondsSinceServiceDayStart, date, zone)

    override fun toString(): String = format()

    fun plusSeconds(delta: Int): GtfsServiceTime = ofSeconds(secondsSinceServiceDayStart + delta)

    companion object {
        const val MAX_SECONDS: Int = 99 * 3600 + 59 * 60 + 59

        fun ofSeconds(seconds: Int): GtfsServiceTime = GtfsServiceTime(seconds)

        /**
         * Raw-seconds form of [GtfsServiceTime.instantOn], for sites that hold
         * a computed offset rather than a [GtfsServiceTime]. Frequency
         * expansion can produce values above [MAX_SECONDS], so this takes the
         * raw value instead of going through [ofSeconds], which would throw
         * for a value the old midnight-anchored code accepted. Callers guard
         * negative values themselves, as before.
         *
         * This is the single implementation of the Pack 1 anchor: noon on the
         * service date, minus 12 hours, plus the offset.
         */
        fun instantOn(seconds: Int, date: LocalDate, zone: TimeZone): Instant {
            val noon = LocalDateTime(date.year, date.monthNumber, date.dayOfMonth, 12, 0).toInstant(zone)
            return noon - 12.hours + seconds.seconds
        }

        /**
         * Parses strict GTFS `H:MM:SS` / `HH:MM:SS` values. GTFS schedule times
         * do not use `java.time.LocalTime` because hours may exceed 24.
         */
        fun parse(value: String): GtfsServiceTime {
            val trimmed = value.trim()
            val parts = trimmed.split(':')
            require(parts.size == 3) { "Malformed GTFS time: $value" }
            require(parts[0].isNotEmpty() && parts[0].all { it.isDigit() }) {
                "Malformed GTFS hour in: $value"
            }
            require(parts[1].length == 2 && parts[1].all { it.isDigit() }) {
                "Malformed GTFS minute in: $value"
            }
            require(parts[2].length == 2 && parts[2].all { it.isDigit() }) {
                "Malformed GTFS second in: $value"
            }
            val hours = parts[0].toIntOrNull()
            // Audit T1-m7: a huge hour (10+ digits) passes the digit check
            // above but overflows Int, so `toInt()` threw
            // NumberFormatException instead of a malformed-time error.
            // Fail as a malformed time, and total in Long so a huge-but-
            // parseable hour cannot wrap past the range check.
            require(hours != null) { "Malformed GTFS hour in: $value" }
            val minutes = parts[1].toInt()
            val seconds = parts[2].toInt()
            require(minutes in 0..59) { "Malformed GTFS minute in: $value" }
            require(seconds in 0..59) { "Malformed GTFS second in: $value" }
            val totalSeconds = hours.toLong() * 3600 + minutes * 60 + seconds
            require(totalSeconds <= MAX_SECONDS) { "GTFS service time out of valid range: $value" }
            return ofSeconds(totalSeconds.toInt())
        }
    }
}
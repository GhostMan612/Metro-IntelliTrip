// As Above, So Below. As Within, So Without.
// The Future Dictates the Past and the Past is Always Present.
package com.intellitrip.routing

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Pins the R5 half-headway arithmetic ported in
 * [averageCaseFrequencyDepartureTime] against Conveyal R5
 * `FastRaptorWorker.java:852-873` (dev @ 5ee90b0b, 3 Dec 2026).
 *
 * Times are seconds since midnight. The fixture entry runs 01:05:00-02:00:00
 * at this stop (start 3900, end 7200) on a 600 s headway unless noted.
 */
class FrequencyBoardingTest {

    @Test
    fun entryNotYetStartedBoardsHalfHeadwayAfterEntryStart() {
        // earliest (3600) < start (3900): half headway (300) + start.
        assertEquals(
            4200,
            averageCaseFrequencyDepartureTime(
                earliestTime = 3600,
                frequencyStartTimeAtStop = 3900,
                frequencyEndTimeAtStop = 7200,
                headwaySeconds = 600,
            ),
        )
    }

    @Test
    fun entryRunningBoardsHalfHeadwayAfterEarliestTime() {
        // earliest (4000) inside the window: half headway (300) + earliest.
        assertEquals(
            4300,
            averageCaseFrequencyDepartureTime(
                earliestTime = 4000,
                frequencyStartTimeAtStop = 3900,
                frequencyEndTimeAtStop = 7200,
                headwaySeconds = 600,
            ),
        )
    }

    @Test
    fun entryEndedReturnsMinusOne() {
        // earliest (7201) past the entry's end at this stop (7200).
        assertEquals(
            -1,
            averageCaseFrequencyDepartureTime(
                earliestTime = 7201,
                frequencyStartTimeAtStop = 3900,
                frequencyEndTimeAtStop = 7200,
                headwaySeconds = 600,
            ),
        )
    }

    @Test
    fun endsExactlyAtEarliestTimeStillBoards() {
        // Boundary: R5 returns -1 only when `frequencyEndsAtThisStop <
        // earliestTime` (strict), so earliest == end still boards at
        // halfHeadway + earliest — NOT -1.
        assertEquals(
            7500,
            averageCaseFrequencyDepartureTime(
                earliestTime = 7200,
                frequencyStartTimeAtStop = 3900,
                frequencyEndTimeAtStop = 7200,
                headwaySeconds = 600,
            ),
        )
    }

    @Test
    fun oddHeadwayTruncatesHalfHeadway() {
        // Integer division, same as Java: 301 / 2 == 150, not 151.
        assertEquals(
            3750,
            averageCaseFrequencyDepartureTime(
                earliestTime = 3600,
                frequencyStartTimeAtStop = 3600,
                frequencyEndTimeAtStop = 7200,
                headwaySeconds = 301,
            ),
        )
    }
}

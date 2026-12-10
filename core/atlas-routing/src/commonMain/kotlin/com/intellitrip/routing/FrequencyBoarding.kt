// As Above, So Below. As Within, So Without.
// The Future Dictates the Past and the Past is Always Present.
package com.intellitrip.routing

/*
 * Adapted from Conveyal R5 (MIT, Copyright (c) 2020-2025 Conveyal LLC),
 * FastRaptorWorker.java getAverageCaseFrequencyDepartureTime, lines 852-873,
 * dev @ 5ee90b0b (3 Dec 2026).
 *
 * MIT License
 *
 * Copyright (c) 2020-2025 Conveyal LLC
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

/**
 * Half-headway (non-Monte-Carlo) boarding time for a frequency-based trip at
 * one stop, ported from R5's `getAverageCaseFrequencyDepartureTime`
 * (`FastRaptorWorker.java:852-873`).
 *
 * The departure time is assumed to be half a headway after the later
 * (maximum) of the passenger's earliest possible boarding time at the stop
 * or the frequency entry's earliest possible arrival at the stop.
 *
 * Standalone arithmetic over primitives: the caller supplies the
 * stop-offset-adjusted start/end times (R5 adds
 * `schedule.departures[stopPositionInPattern]` to the entry's raw
 * `startTimes`/`endTimes` itself; this function takes the adjusted values,
 * so it needs no `TripSchedule`).
 *
 * This approach assumes no trip for this frequency entry leaves the first
 * stop of the pattern after `end_time`, which is different from the
 * assumption in R5's worst-case approach. See discussion in R5 issue #122.
 *
 * TODO account for possible dwell time? (R5's own TODO, carried over.)
 *
 * @param earliestTime the time at or after which to find a departure time
 *   (i.e. when a passenger is ready to board), in seconds since midnight.
 * @param frequencyStartTimeAtStop the frequency entry's first departure at
 *   this stop (`startTimes[entry] + travelTimeFromStartOfTrip` in R5).
 * @param frequencyEndTimeAtStop the frequency entry's last departure at this
 *   stop (`endTimes[entry] + travelTimeFromStartOfTrip` in R5).
 * @param headwaySeconds the headway of the frequency entry, in seconds.
 * @return clock time at which a passenger boards this frequency entry at
 *   this stop, or -1 if the entry has already ended at this stop.
 *
 * Used by `RaptorPlanner`'s average-case mode
 * (`averageCaseFrequencyBoarding = true`) for expected-wait analysis; the
 * default engine mode boards the next timetabled run instead, because a
 * rider itinerary must name a real departure.
 */
fun averageCaseFrequencyDepartureTime(
    earliestTime: Int,
    frequencyStartTimeAtStop: Int,
    frequencyEndTimeAtStop: Int,
    headwaySeconds: Int,
): Int {
    // Ensure the schedule has not ceased at this stop. Strict `<`: when the
    // entry ends exactly at the earliest time, R5 still boards (see
    // FrequencyBoardingTest.endsExactlyAtEarliestTimeStillBoards).
    if (frequencyEndTimeAtStop < earliestTime) {
        return -1
    }
    val halfHeadway = headwaySeconds / 2 // integer division, same as Java
    return halfHeadway + maxOf(earliestTime, frequencyStartTimeAtStop)
}

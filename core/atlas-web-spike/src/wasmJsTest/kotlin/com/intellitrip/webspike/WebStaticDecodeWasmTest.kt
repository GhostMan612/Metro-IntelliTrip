// As Above, So Below. As Within, So Without.
// The Future Dictates the Past and the Past is Always Present.
package com.intellitrip.webspike

import com.intellitrip.domain.FeedId
import com.intellitrip.domain.FeedMetadata
import com.intellitrip.domain.GtfsServiceTime
import com.intellitrip.gtfs.GtfsArchive
import com.intellitrip.gtfs.GtfsStaticParser
import kotlinx.datetime.Clock
import kotlinx.datetime.LocalDate
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * W-03 static-decode proof in the real Chrome Wasm runtime: the shared
 * `GtfsStaticParser` decodes the canonical `mini_gtfs.zip` fixture bytes
 * (embedded in [MINI_GTFS_ZIP_BASE64]) with no JVM anywhere in the loop.
 */
@OptIn(ExperimentalEncodingApi::class)
class WebStaticDecodeWasmTest {

    @Test
    fun wasmStaticParserDecodesMiniFeedInBrowser() {
        installPlatformTimeZones()
        val bytes = Base64.decode(MINI_GTFS_ZIP_BASE64)
        assertTrue(GtfsArchive.isZip(bytes), "embedded fixture must be a ZIP archive")

        val feedId = FeedId("metro-transit-regional")
        val metadata = FeedMetadata(
            feedId, null, null, null, null, null, Clock.System.now(), null, null, null,
        )
        val feed = GtfsStaticParser.parse(
            feedId,
            GtfsArchive.read(bytes).toMutableMap(),
            metadata,
        )

        assertEquals(20, feed.stops.size)
        assertEquals(2, feed.routes.size)
        assertEquals(5, feed.trips.size)
        assertEquals(50, feed.stopTimes.size)
        assertEquals(LocalDate(2026, 1, 1), feed.feedInfoStartDate)
        assertEquals(LocalDate(2026, 12, 31), feed.feedInfoEndDate)
        assertTrue(feed.frequencies.isNotEmpty(), "fixture carries a frequency trip")
        assertTrue(
            feed.stopTimes.any {
                it.arrivalTime == GtfsServiceTime.parse("25:15:00")
            },
            "overnight 25:15 stop time must survive parsing",
        )
        assertNotNull(feed.stopTimesByTrip.values.firstOrNull { it.isNotEmpty() })
    }
}

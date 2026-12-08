package com.intellitrip.gtfsrt

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * Byte-for-byte parity between the generated Java bindings and the portable
 * wire decoder.
 *
 * This is the strongest check available without a second protobuf runtime:
 * official Java protobuf produces the bytes, both decoders consume them, and
 * the whole portable model must be equal. Differences in field numbers,
 * presence semantics or float handling fail here rather than on a browser.
 */
class DecoderParityTest {

    @Test
    fun vehiclePositionsMatchJavaBindings() {
        assertParity(RealtimeProtoFixtures.vehiclePositionsFeed())
    }

    @Test
    fun tripUpdatesMatchJavaBindings() {
        assertParity(RealtimeProtoFixtures.tripUpdatesFeed())
    }

    @Test
    fun loopTripUpdatesMatchJavaBindings() {
        // Same stop twice (sequences 1 and 9, distinct delays) on a
        // CANCELED trip: both new wire fields must agree between the
        // generated bindings and the portable decoder.
        assertParity(RealtimeProtoFixtures.loopTripUpdatesFeed())
    }

    @Test
    fun alertsMatchJavaBindings() {
        assertParity(RealtimeProtoFixtures.alertsFeed())
    }

    @Test
    fun accessibilityAlertsMatchJavaBindings() {
        // The effect field is the new wire field in this PR: both
        // decoders must agree it is ACCESSIBILITY_ISSUE (11), and
        // the whole-model equality also pins the severity and the
        // informed entity alongside it.
        assertParity(RealtimeProtoFixtures.accessibilityAlertsFeed())
    }

    @Test
    fun windowedAlertsMatchJavaBindings() {
        // The active_period / url / description fields are the new wire fields in this PR:
        // both decoders must agree on the window bounds, the URL and the description, and the
        // whole-model equality also pins the severity and the informed entity alongside them.
        assertParity(RealtimeProtoFixtures.windowedAlertsFeed())
    }

    @Test
    fun causeAlertsMatchJavaBindings() {
        // The cause field is the new wire field in this PR: both
        // decoders must agree it is WEATHER (8), and the
        // whole-model equality also pins the severity and the
        // informed entity alongside it.
        assertParity(RealtimeProtoFixtures.causeAlertsFeed())
    }

    @Test
    fun truncatedRealFeedIsRejectedByThePortableDecoder() {
        val bytes = RealtimeProtoFixtures.vehiclePositionsFeed()
        assertFailsWith<GtfsRealtimeException> {
            PortableFeedDecoder.decode(bytes.copyOf(bytes.size - 3))
        }
    }

    private fun assertParity(bytes: ByteArray) {
        val fromJavaBindings = platformFeedDecoder().decode(bytes)
        val fromPortable = PortableFeedDecoder.decode(bytes)
        assertEquals(fromJavaBindings, fromPortable)
    }
}

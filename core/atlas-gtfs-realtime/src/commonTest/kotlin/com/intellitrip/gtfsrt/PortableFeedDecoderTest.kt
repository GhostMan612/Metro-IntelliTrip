package com.intellitrip.gtfsrt

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Known-bytes test for the portable decoder.
 *
 * The hex fixture was produced by an independent protobuf encoder from the
 * official `gtfs-realtime.proto` field numbers. It covers a vehicle position,
 * an alert and a trip update in one feed, so a field-number mistake in any
 * branch fails here on both JVM and wasmJs. The JVM-only parity test compares
 * the same decoder against the generated Java bindings.
 */
class PortableFeedDecoderTest {

    private val fixture = bytes(
        "0a0b0a03322e301880f09dc70612560a0476702d31224e0a240a073130303532" +
            "3239120832353a31303a30301a0832303236313030352a033930313001420a" +
            "0a086275732d3432343212140d4b923342157465bac21d0000b4422d000038" +
            "412880f09dc70612540a07616c6572742d312a492a0912033930312a023334" +
            "52270a250a1f426c7565204c696e653a206275736573207265706c61636520" +
            "747261696e731202656e5a110a0f0a0d55736520726f757465203930327002" +
            "124f0a0474752d311a470a240a0731303035323239120832353a31303a3030" +
            "1a0832303236313030352a033930313001120d120208781a03089601220233" +
            "341a0a0a086275732d343234322080f09dc706",
    )

    @Test
    fun decodesEverySupportedEntityFromKnownBytes() {
        val feed = PortableFeedDecoder.decode(fixture)
        assertEquals(1_760_000_000L, feed.headerTimestamp)
        assertEquals(listOf("vp-1", "alert-1", "tu-1"), feed.entities.map { it.id })

        val vehicle = feed.entities[0].vehiclePosition!!
        assertEquals("1005229", vehicle.trip?.tripId)
        assertEquals("901", vehicle.trip?.routeId)
        assertEquals(1, vehicle.trip?.directionId)
        assertEquals("20261005", vehicle.trip?.startDate)
        assertEquals("25:10:00", vehicle.trip?.startTime)
        assertEquals("bus-4242", vehicle.vehicle?.id)
        assertEquals(44.892864, vehicle.position!!.latitude!!, 0.0001)
        assertEquals(-93.19815, vehicle.position!!.longitude!!, 0.0001)
        assertEquals(90.0, vehicle.position!!.bearing, 0.0001)
        assertEquals(11.5, vehicle.position!!.speed, 0.0001)
        assertEquals(1_760_000_000L, vehicle.timestamp)
        assertNull(feed.entities[0].alert)
        assertNull(feed.entities[0].tripUpdate)

        val alert = feed.entities[1].alert!!
        assertEquals(
            listOf("Blue Line: buses replace trains"),
            alert.headerText.translations,
        )
        assertEquals(listOf("Use route 902"), alert.descriptionText.translations)
        assertEquals(2, alert.severityLevelNumber)
        // No effect on the wire: the proto default UNKNOWN_EFFECT (8).
        assertEquals(8, alert.effectNumber)
        // No cause on the wire: the proto default UNKNOWN_CAUSE (1).
        assertEquals(1, alert.causeNumber)
        assertEquals(1, alert.informedEntities.size)
        assertEquals("901", alert.informedEntities.single().routeId)
        assertEquals("34", alert.informedEntities.single().stopId)

        val update = feed.entities[2].tripUpdate!!
        assertEquals("1005229", update.trip?.tripId)
        assertEquals("bus-4242", update.vehicle?.id)
        assertEquals(1_760_000_000L, update.timestamp)
        val stopUpdate = update.stopTimeUpdates.single()
        assertEquals("34", stopUpdate.stopId)
        assertEquals(120, stopUpdate.arrival?.delay)
        assertEquals(150, stopUpdate.departure?.delay)
    }

    @Test
    fun decodesStopSequenceAndTripScheduleRelationship() {
        // One trip, one stop served twice (sequences 1 and 9), trip
        // CANCELED: the loop-route shape the board joins on. Hand-built
        // from the official field numbers — StopTimeUpdate.stop_sequence
        // = 1, TripDescriptor.schedule_relationship = 4 — so a field-number
        // mistake in either branch fails here.
        val loop = bytes(
            "0a0b0a03322e301880f09dc70612360a0774752d6c6f6f701a2b0a0a0a025431" +
                "20032a025231120a08011202083c22025331120b0809120308dc0b22025331" +
                "2080f09dc706",
        )
        val feed = PortableFeedDecoder.decode(loop)
        val update = feed.entities.single().tripUpdate!!
        assertEquals("T1", update.trip?.tripId)
        // TripDescriptor.schedule_relationship CANCELED = 3.
        assertEquals(3, update.trip?.scheduleRelationship)
        assertEquals(2, update.stopTimeUpdates.size)
        val first = update.stopTimeUpdates[0]
        assertEquals("S1", first.stopId)
        assertEquals(1, first.stopSequence)
        assertEquals(60, first.arrival?.delay)
        val second = update.stopTimeUpdates[1]
        assertEquals("S1", second.stopId)
        assertEquals(9, second.stopSequence)
        assertEquals(1500, second.arrival?.delay)
    }

    @Test
    fun decodesAlertEffectAccessibilityIssue() {
        // Audit M12 / Plan L UI half: Alert.effect is wire field 7
        // (field 5 is informed_entity), and ACCESSIBILITY_ISSUE is
        // wire 11. Hand-built from the official field numbers, like
        // the main fixture above, and verified byte-by-byte when the
        // fixture was written. The JVM-only parity test proves the
        // same bytes through the generated Java bindings.
        val effect = bytes(
            "0a0b0a03322e301880f09dc706123c0a08616c6572742d66782a302a091203" +
                "3930312a023334380b521f0a1d0a17456c657661746f72206f7574206f" +
                "6620736572766963651202656e7003",
        )
        val feed = PortableFeedDecoder.decode(effect)
        val alert = feed.entities.single().alert!!
        assertEquals(11, alert.effectNumber)
        assertEquals(listOf("Elevator out of service"), alert.headerText.translations)
        assertEquals(3, alert.severityLevelNumber)
        assertEquals("901", alert.informedEntities.single().routeId)
        assertEquals("34", alert.informedEntities.single().stopId)
    }

    @Test
    fun decodesAlertCauseWeather() {
        // Audit T2-m5 remainder: Alert.cause is wire field 6, and
        // WEATHER is wire 8. Hand-built from the official field numbers,
        // like the effect fixture above, and verified byte-by-byte when
        // the fixture was written. The JVM-only parity test proves the
        // same bytes through the generated Java bindings.
        val cause = bytes(
            "0a0b0a03322e301880f09dc706123b0a0b616c6572742d63" +
                "617573652a2c2a0912033930312a0233343008521b0a190a" +
                "13536e6f772064656c61797320736572766963651202656e" +
                "7003",
        )
        val feed = PortableFeedDecoder.decode(cause)
        val alert = feed.entities.single().alert!!
        assertEquals(8, alert.causeNumber)
        assertEquals(listOf("Snow delays service"), alert.headerText.translations)
        assertEquals(3, alert.severityLevelNumber)
        assertEquals("901", alert.informedEntities.single().routeId)
        assertEquals("34", alert.informedEntities.single().stopId)
    }

    @Test
    fun decodesAlertActivePeriodAndUrl() {
        // REA R3: Alert.active_period is wire field 1 (repeated TimeRange: start = 1, end = 2)
        // and Alert.url is wire field 8. Hand-built from the official field numbers, like the
        // main fixture above; the JVM-only parity test proves the same bytes through the
        // generated Java bindings.
        val windowed = bytes(
            "0a0b0a03322e301880f09dc7061288010a08616c6572742d61702a7c0a0c08e0e297c70610a0fda3c70642270a250a2368747470733a2f2f7777772e6d6574726f7472616e7369742e6f72672f616c6572747352230a210a1f426c7565204c696e653a206275736573207265706c61636520747261696e735a110a0f0a0d55736520726f7574652039303270032a0912033930312a023334",
        )
        val feed = PortableFeedDecoder.decode(windowed)
        val alert = feed.entities.single().alert!!
        assertEquals(
            listOf(RtTimeRange(start = 1_759_900_000L, end = 1_760_100_000L)),
            alert.activePeriod,
        )
        assertEquals(
            listOf("https://www.metrotransit.org/alerts"),
            alert.url.translations,
        )
        assertEquals(listOf("Blue Line: buses replace trains"), alert.headerText.translations)
        assertEquals(listOf("Use route 902"), alert.descriptionText.translations)
        assertEquals(3, alert.severityLevelNumber)
        assertEquals("901", alert.informedEntities.single().routeId)
        assertEquals("34", alert.informedEntities.single().stopId)
    }

    @Test
    fun omittedStopSequenceDecodesAsNull() {
        // The pre-existing fixture's stop update carries no field 1: the
        // join must still be able to fall back to the stopId.
        val feed = PortableFeedDecoder.decode(fixture)
        val stopUpdate = feed.entities[2].tripUpdate!!.stopTimeUpdates.single()
        assertNull(stopUpdate.stopSequence)
        assertEquals(0, feed.entities[2].tripUpdate!!.trip?.scheduleRelationship)
    }

    @Test
    fun emptyPayloadIsMalformedNotAnEmptyFeed() {
        assertFailsWith<GtfsRealtimeException> { PortableFeedDecoder.decode(ByteArray(0)) }
    }

    @Test
    fun missingRequiredHeaderVersionIsMalformed() {
        // FeedMessage.header { timestamp = 1760000000 } with no version.
        val noVersion = bytes("0a061880f09dc706")
        assertFailsWith<GtfsRealtimeException> { PortableFeedDecoder.decode(noVersion) }
    }

    @Test
    fun truncatedLengthIsMalformed() {
        val truncated = bytes("0a0b0a03322e301880f09dc706")
        assertFailsWith<GtfsRealtimeException> {
            PortableFeedDecoder.decode(truncated.copyOf(truncated.size - 4))
        }
    }

    @Test
    fun invalidUtf8InAnEntityIdIsMalformed() {
        val header = "0a0b0a03322e301880f09dc706"
        // entity { id = 0xFF 0xFF 0xFF }
        val badEntity = "12050a03ffffff"
        assertFailsWith<GtfsRealtimeException> {
            PortableFeedDecoder.decode(bytes(header + badEntity))
        }
    }

    @Test
    fun unsupportedGroupWireTypeIsMalformed() {
        val header = "0a0b0a03322e301880f09dc706"
        assertFailsWith<GtfsRealtimeException> {
            // Field 1 with wire type 3 (start group): GTFS-Realtime does not
            // use groups, so this cannot be a legitimate extension.
            PortableFeedDecoder.decode(bytes(header + "0b"))
        }
    }

    @Test
    fun overlongVarintIsMalformed() {
        val header = "0a0b0a03322e301880f09dc706"
        // Unknown field 3, wire type 0, with eleven continuation bytes.
        assertFailsWith<GtfsRealtimeException> {
            PortableFeedDecoder.decode(bytes(header + "18" + "80".repeat(10)))
        }
    }

    @Test
    fun unknownFieldsAreSkippedWithoutLosingTheFeed() {
        val header = "0a0b0a03322e301880f09dc706"
        // Unknown field 4, varint 7.
        val feed = PortableFeedDecoder.decode(bytes(header + "2007"))
        assertEquals(1_760_000_000L, feed.headerTimestamp)
        assertTrue(feed.entities.isEmpty())
    }

    @Test
    fun platformDecoderIsThePortableOneOnWasmAndMatchesOnJvm() {
        // Common test runs on JVM and wasmJs. On wasmJs this is the portable
        // decoder; on JVM it is the Java-binding actual, which the parity test
        // separately proves equal for the same bytes.
        val feed = platformFeedDecoder().decode(fixture)
        assertEquals(listOf("vp-1", "alert-1", "tu-1"), feed.entities.map { it.id })
    }

    private fun bytes(hex: String): ByteArray {
        require(hex.length % 2 == 0) { "hex length must be even" }
        return ByteArray(hex.length / 2) { index ->
            hex.substring(index * 2, index * 2 + 2).toInt(16).toByte()
        }
    }
}

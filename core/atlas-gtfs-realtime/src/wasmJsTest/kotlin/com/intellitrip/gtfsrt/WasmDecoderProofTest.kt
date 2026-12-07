// As Above, So Below. As Within, So Without.
// The Future Dictates the Past and the Past is Always Present.
package com.intellitrip.gtfsrt

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/**
 * W-03 proof in the real Chrome Wasm runtime: the platform decoder
 * actual (`platformFeedDecoder()`) decodes the known-bytes GTFS-RT
 * fixture — vehicle position, alert, and trip update with a delayed
 * stop — with no JVM anywhere in the loop. The same bytes are asserted
 * on JVM by `PortableFeedDecoderTest`/`DecoderParityTest`.
 */
class WasmDecoderProofTest {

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
    fun platformDecoderParsesKnownBytesInBrowser() {
        val feed = platformFeedDecoder().decode(fixture)

        assertEquals(1_760_000_000L, feed.headerTimestamp)
        assertEquals(listOf("vp-1", "alert-1", "tu-1"), feed.entities.map { it.id })

        val vehicle = assertNotNull(feed.entities[0].vehiclePosition)
        assertEquals("1005229", vehicle.trip?.tripId)
        assertEquals("901", vehicle.trip?.routeId)
        assertEquals("bus-4242", vehicle.vehicle?.id)
        assertEquals(44.892864, vehicle.position!!.latitude!!, 0.0001)
        assertEquals(-93.19815, vehicle.position!!.longitude!!, 0.0001)

        val alert = assertNotNull(feed.entities[1].alert)
        assertEquals(listOf("Blue Line: buses replace trains"), alert.headerText.translations)
        assertEquals("901", alert.informedEntities.single().routeId)

        val update = assertNotNull(feed.entities[2].tripUpdate)
        assertEquals("1005229", update.trip?.tripId)
        val stopUpdate = update.stopTimeUpdates.single()
        assertEquals("34", stopUpdate.stopId)
        assertEquals(120, stopUpdate.arrival?.delay)
        assertEquals(150, stopUpdate.departure?.delay)
    }

    private fun bytes(hex: String): ByteArray {
        require(hex.length % 2 == 0) { "hex fixture must have even length" }
        return ByteArray(hex.length / 2) { i ->
            hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }
}

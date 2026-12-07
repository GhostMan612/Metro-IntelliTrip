package com.intellitrip.gtfs

import com.intellitrip.domain.FeedId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * HTTP Range resume for [GtfsFeedAcquirer].
 *
 * The fake transport answers from canned responses, so these tests prove the
 * acquirer's resume contract — Range sent, 206 concatenated, 200 fallback,
 * 416/mismatch rejected — without a network. The real transports
 * (JVM `HttpURLConnection`, wasmJs fetch) only carry the header; their
 * wiring is covered by the request the acquirer builds, asserted here.
 */
class GtfsFeedAcquirerTest {

    private val feedId = FeedId("metro-transit-regional")
    private val zip = GtfsFixtures.zipOf(GtfsFixtures.minimalFeed)
    private val url = "https://example.test/gtfs.zip"

    private fun acquirer(transport: GtfsFeedAcquirer.HttpTransport) =
        GtfsFeedAcquirer(transport = transport)

    @Test
    fun resumeConcatenatesPrefixAnd206Chunk() {
        val prefixSize = 10
        val prefix = zip.copyOfRange(0, prefixSize)
        val remainder = zip.copyOfRange(prefixSize, zip.size)
        var seenRange: String? = null
        val transport = GtfsFeedAcquirer.HttpTransport { request ->
            seenRange = request.rangeStart?.let { "bytes=$it-" }
            GtfsFeedAcquirer.HttpResponse(
                206,
                remainder,
                mapOf("Content-Range" to "bytes $prefixSize-${zip.size - 1}/${zip.size}"),
            )
        }

        val result = acquirer(transport).acquire(feedId, url, resumeFrom = prefix)

        assertEquals("bytes=$prefixSize-", seenRange, "no Range header was sent for the resume")
        val updated = assertIs<GtfsFeedAcquirer.AcquisitionResult.Updated>(result)
        assertTrue(zip.contentEquals(updated.payload), "resumed payload is not the full archive")
    }

    @Test
    fun serverIgnoringRangeFallsBackToFullBody() {
        val prefix = zip.copyOfRange(0, 10)
        val transport = GtfsFeedAcquirer.HttpTransport {
            GtfsFeedAcquirer.HttpResponse(200, zip, mapOf("ETag" to "v1"))
        }

        val result = acquirer(transport).acquire(feedId, url, resumeFrom = prefix)

        // The server ignored the Range: the 200 body is the whole archive,
        // so the stale prefix must be discarded, not prepended.
        val updated = assertIs<GtfsFeedAcquirer.AcquisitionResult.Updated>(result)
        assertTrue(zip.contentEquals(updated.payload))
        assertEquals("v1", updated.etag)
    }

    @Test
    fun resumedAtWrongOffsetIsRejected() {
        val prefix = zip.copyOfRange(0, 10)
        val transport = GtfsFeedAcquirer.HttpTransport {
            GtfsFeedAcquirer.HttpResponse(
                206,
                zip.copyOfRange(20, zip.size),
                mapOf("Content-Range" to "bytes 20-${zip.size - 1}/${zip.size}"),
            )
        }

        val result = acquirer(transport).acquire(feedId, url, resumeFrom = prefix)

        val failure = assertIs<GtfsFeedAcquirer.AcquisitionResult.Failure>(result)
        assertTrue(failure.message.contains("byte 10 was requested"), failure.message)
    }

    @Test
    fun missingContentRangeOn206IsRejected() {
        val prefix = zip.copyOfRange(0, 10)
        val transport = GtfsFeedAcquirer.HttpTransport {
            GtfsFeedAcquirer.HttpResponse(206, zip.copyOfRange(10, zip.size), emptyMap())
        }

        val result = acquirer(transport).acquire(feedId, url, resumeFrom = prefix)

        val failure = assertIs<GtfsFeedAcquirer.AcquisitionResult.Failure>(result)
        assertTrue(failure.message.contains("without a usable Content-Range"), failure.message)
    }

    @Test
    fun chunkShorterThanContentRangeIsRejected() {
        val prefix = zip.copyOfRange(0, 10)
        val transport = GtfsFeedAcquirer.HttpTransport {
            GtfsFeedAcquirer.HttpResponse(
                206,
                zip.copyOfRange(10, 20),
                mapOf("Content-Range" to "bytes 10-${zip.size - 1}/${zip.size}"),
            )
        }

        val result = acquirer(transport).acquire(feedId, url, resumeFrom = prefix)

        assertIs<GtfsFeedAcquirer.AcquisitionResult.Failure>(result)
    }

    @Test
    fun rangeNotSatisfiableIsRejectedWithRestartAdvice() {
        val prefix = zip.copyOfRange(0, 10)
        val transport = GtfsFeedAcquirer.HttpTransport {
            GtfsFeedAcquirer.HttpResponse(416, ByteArray(0), emptyMap())
        }

        val result = acquirer(transport).acquire(feedId, url, resumeFrom = prefix)

        val failure = assertIs<GtfsFeedAcquirer.AcquisitionResult.Failure>(result)
        assertTrue(failure.message.contains("restart the download"), failure.message)
    }

    @Test
    fun unsolicited206IsRejected() {
        val transport = GtfsFeedAcquirer.HttpTransport {
            GtfsFeedAcquirer.HttpResponse(
                206,
                zip,
                mapOf("Content-Range" to "bytes 0-${zip.size - 1}/${zip.size}"),
            )
        }

        val result = acquirer(transport).acquire(feedId, url)

        assertIs<GtfsFeedAcquirer.AcquisitionResult.Failure>(result)
    }

    @Test
    fun fullDownloadSendsNoRangeHeader() {
        var seenRange: Long? = null
        val transport = GtfsFeedAcquirer.HttpTransport { request ->
            seenRange = request.rangeStart
            GtfsFeedAcquirer.HttpResponse(200, zip, emptyMap())
        }

        val result = acquirer(transport).acquire(feedId, url)

        assertIs<GtfsFeedAcquirer.AcquisitionResult.Updated>(result)
        assertEquals(null, seenRange, "a full download must not send Range")
    }
}

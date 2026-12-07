package com.intellitrip.gtfs

import com.intellitrip.domain.FeedId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/**
 * Async resume path for [GtfsFeedAcquirer.acquireAsync] — the path the
 * refresher actually calls. Sync resume semantics live in
 * [GtfsFeedAcquirerTest]; this file proves the same contract over
 * `openAsync`.
 */
class GtfsFeedAcquirerAsyncTest {

    private val feedId = FeedId("metro-transit-regional")
    private val zip = GtfsFixtures.zipOf(GtfsFixtures.minimalFeed)
    private val url = "https://example.test/gtfs.zip"

    @Test
    fun acquireAsyncResumesFromPrefix() {
        val prefixSize = 10
        val prefix = zip.copyOfRange(0, prefixSize)
        val remainder = zip.copyOfRange(prefixSize, zip.size)
        var seenRange: Long? = null
        val transport = object : GtfsFeedAcquirer.HttpTransport {
            override fun open(request: GtfsFeedAcquirer.HttpRequest): GtfsFeedAcquirer.HttpResponse =
                throw UnsupportedOperationException("sync transport must not be used here")

            override suspend fun openAsync(
                request: GtfsFeedAcquirer.HttpRequest,
            ): GtfsFeedAcquirer.HttpResponse {
                seenRange = request.rangeStart
                return GtfsFeedAcquirer.HttpResponse(
                    206,
                    remainder,
                    mapOf("Content-Range" to "bytes $prefixSize-${zip.size - 1}/${zip.size}"),
                )
            }
        }

        val result = runBlocking {
            GtfsFeedAcquirer(transport = transport).acquireAsync(feedId, url, resumeFrom = prefix)
        }

        assertEquals(prefixSize.toLong(), seenRange)
        val updated = assertIs<GtfsFeedAcquirer.AcquisitionResult.Updated>(result)
        assertTrue(zip.contentEquals(updated.payload), "resumed payload is not the full archive")
    }
}

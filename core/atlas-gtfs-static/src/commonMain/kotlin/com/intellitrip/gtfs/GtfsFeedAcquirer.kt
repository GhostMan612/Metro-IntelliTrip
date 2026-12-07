package com.intellitrip.gtfs

import com.intellitrip.domain.FeedId

/**
 * Default transport for [GtfsFeedAcquirer]: the platform HTTP client.
 *
 * JVM actual: `HttpURLConnection`. wasmJs actual: none — web hosts inject a
 * transport (browser fetch later). A stub throwing here keeps the common
 * signature portable; injected transports behave identically everywhere.
 */
expect fun defaultHttpTransport(): GtfsFeedAcquirer.HttpTransport

/**
 * Explicit, testable static GTFS acquisition. No acquisition runs implicitly
 * at application startup; callers must request a refresh explicitly.
 *
 * Conditional refresh uses `If-Modified-Since` and `If-None-Match` when a
 * prior snapshot exists, honors `304 Not Modified`, validates `200 OK`
 * payloads, and keeps authentication support configurable for providers
 * that need it.
 *
 * Resumable download: a caller that already holds a prefix of the payload
 * (for example bytes saved before a dropped connection) may pass it as
 * [resumeFrom]; the request then carries `Range: bytes=<prefix>-` and a
 * `206 Partial Content` response is concatenated onto the prefix. A
 * server that answers `200 OK` to a ranged request ignored the Range, so
 * its full body is used as-is; a `416` means the prefix is no longer valid
 * for this resource and the download must restart from the beginning.
 * The acquirer holds prefixes in memory only — persisting a partial
 * download across attempts is the caller's job.
 */
class GtfsFeedAcquirer(
    private val connectTimeoutMillis: Int = 15_000,
    private val readTimeoutMillis: Int = 60_000,
    private val userAgent: String = "IntelliTrip/0.1 (+https://github.com/GhostMan612/Metro-IntelliTrip)",
    private val authHeaderProvider: () -> String? = { null },
    private val transport: HttpTransport = defaultHttpTransport(),
) {

    fun interface HttpTransport {
        fun open(request: HttpRequest): HttpResponse

        /**
         * Async variant (M4c): the default runs [open] on the caller's pool;
         * wasmJs injections override it with the browser fetch bridge.
         * Callers (the refresher) go through [acquireAsync].
         */
        suspend fun openAsync(request: HttpRequest): HttpResponse =
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { open(request) }
    }

    data class HttpRequest(
        val url: String,
        val userAgent: String,
        val ifModifiedSince: String?,
        val ifNoneMatch: String?,
        val authHeader: String?,
        val connectTimeoutMillis: Int,
        val readTimeoutMillis: Int,
        /**
         * First byte the caller already holds, or null for a full download.
         * Transports send `Range: bytes=<rangeStart>-` when this is set.
         */
        val rangeStart: Long? = null,
    )

    data class HttpResponse(val status: Int, val body: ByteArray, val headers: Map<String, String>)

    sealed interface AcquisitionResult {
        data class NotModified(
            val etag: String?,
            val lastModified: String?,
        ) : AcquisitionResult

        data class Updated(
            val feedId: FeedId,
            val payload: ByteArray,
            val etag: String?,
            val lastModified: String?,
        ) : AcquisitionResult

        data class Failure(val message: String) : AcquisitionResult
    }

    fun acquire(
        feedId: FeedId,
        url: String,
        currentEtag: String? = null,
        currentLastModified: String? = null,
        /**
         * Bytes of the payload the caller already holds. A non-empty prefix
         * turns this into a ranged request for the remainder; see the class
         * KDoc. Null or empty means a full download.
         */
        resumeFrom: ByteArray? = null,
    ): AcquisitionResult {
        val request = HttpRequest(
            url = url,
            userAgent = userAgent,
            ifModifiedSince = currentLastModified,
            ifNoneMatch = currentEtag,
            authHeader = authHeaderProvider(),
            connectTimeoutMillis = connectTimeoutMillis,
            readTimeoutMillis = readTimeoutMillis,
            rangeStart = resumeFrom?.takeIf { it.isNotEmpty() }?.size?.toLong(),
        )
        val response = try {
            transport.open(request)
        } catch (e: Exception) {
            // The old JVM code caught only IOException; in common code the
            // transport failure surface is `Exception`, so any transport
            // failure becomes a Failure (a transport already maps its own
            // outcomes onto HttpResponse).
            return AcquisitionResult.Failure("Network failure acquiring feed: ${e.message}")
        }

        return summarize(feedId, response, request.rangeStart, resumeFrom)
    }

    /**
     * Async acquisition: identical conditional-refresh semantics over
     * [HttpTransport.openAsync]. The refresher calls this so wasmJs hosts
     * get the browser fetch transport. The sync [acquire] stays for JVM
     * hosts that already invoke it off the main thread.
     */
    suspend fun acquireAsync(
        feedId: FeedId,
        url: String,
        currentEtag: String? = null,
        currentLastModified: String? = null,
        /** See [acquire]: a non-empty prefix turns this into a ranged request. */
        resumeFrom: ByteArray? = null,
    ): AcquisitionResult {
        val request = HttpRequest(
            url = url,
            userAgent = userAgent,
            ifModifiedSince = currentLastModified,
            ifNoneMatch = currentEtag,
            authHeader = authHeaderProvider(),
            connectTimeoutMillis = connectTimeoutMillis,
            readTimeoutMillis = readTimeoutMillis,
            rangeStart = resumeFrom?.takeIf { it.isNotEmpty() }?.size?.toLong(),
        )
        val response = try {
            transport.openAsync(request)
        } catch (e: Exception) {
            return AcquisitionResult.Failure("Network failure acquiring feed: ${e.message}")
        }
        return summarize(feedId, response, request.rangeStart, resumeFrom)
    }

    /**
     * Parsed `Content-Range: bytes <start>-<end>/<total>`; [total] is null
     * when the server sent `*` for an unknown length.
     */
    private data class ContentRange(val start: Long, val end: Long, val total: Long?)

    private fun parseContentRange(value: String): ContentRange? {
        // Strict shape: "bytes 0-1023/4096" or "bytes 0-1023/*".
        val match = CONTENT_RANGE_REGEX.matchEntire(value.trim()) ?: return null
        val start = match.groupValues[1].toLongOrNull() ?: return null
        val end = match.groupValues[2].toLongOrNull() ?: return null
        val total = match.groupValues[3].takeIf { it != "*" }?.toLongOrNull()
        if (start < 0L || end < start) return null
        if (total != null && end >= total) return null
        return ContentRange(start, end, total)
    }

    private fun summarize(
        feedId: FeedId,
        response: HttpResponse,
        rangeStart: Long? = null,
        resumeFrom: ByteArray? = null,
    ): AcquisitionResult {
        // HTTP header names are case-insensitive. The JVM transport preserves
        // the publisher's casing (`Etag`, `ETag`, ...), so normalize once
        // instead of hoping for one spelling.
        val headers = response.headers.entries.associate { (key, value) -> key.lowercase() to value }
        return when (response.status) {
            304 -> AcquisitionResult.NotModified(headers["etag"], headers["last-modified"])
            401, 403 -> AcquisitionResult.Failure("Authentication required for feed $feedId")
            429 -> AcquisitionResult.Failure("Rate limited while acquiring feed $feedId")
            416 -> AcquisitionResult.Failure(
                "Range not satisfiable for feed $feedId: the held prefix no longer " +
                    "matches this resource; restart the download from the beginning",
            )
            206 -> {
                // A 206 is only meaningful as the answer to a ranged request.
                if (rangeStart == null || resumeFrom == null) {
                    return AcquisitionResult.Failure(
                        "Unexpected HTTP 206 for feed $feedId without a ranged request",
                    )
                }
                val contentRange = headers["content-range"]?.let(::parseContentRange)
                    ?: return AcquisitionResult.Failure(
                        "Server returned 206 for feed $feedId without a usable Content-Range",
                    )
                if (contentRange.start != rangeStart) {
                    return AcquisitionResult.Failure(
                        "Server resumed feed $feedId at byte ${contentRange.start} " +
                            "but byte $rangeStart was requested; restart the download",
                    )
                }
                val expectedChunk = (contentRange.end - contentRange.start + 1)
                if (response.body.size.toLong() != expectedChunk) {
                    return AcquisitionResult.Failure(
                        "Server returned ${response.body.size} bytes for feed $feedId " +
                            "but Content-Range promises $expectedChunk; restart the download",
                    )
                }
                if (response.body.isEmpty()) {
                    return AcquisitionResult.Failure("Empty GTFS payload for feed $feedId")
                }
                val payload = resumeFrom + response.body
                if (!GtfsArchive.isZip(payload)) {
                    return AcquisitionResult.Failure("GTFS payload for feed $feedId is not a ZIP archive")
                }
                AcquisitionResult.Updated(
                    feedId = feedId,
                    payload = payload,
                    etag = headers["etag"],
                    lastModified = headers["last-modified"],
                )
            }
            in 200..299 -> {
                if (response.body.isEmpty()) {
                    AcquisitionResult.Failure("Empty GTFS payload for feed $feedId")
                } else if (!GtfsArchive.isZip(response.body)) {
                    AcquisitionResult.Failure("GTFS payload for feed $feedId is not a ZIP archive")
                } else {
                    // A 200 answer to a ranged request means the server
                    // ignored the Range: the body is the complete payload,
                    // so the held prefix is discarded, not prepended.
                    AcquisitionResult.Updated(
                        feedId = feedId,
                        payload = response.body,
                        etag = headers["etag"],
                        lastModified = headers["last-modified"],
                    )
                }
            }
            else -> AcquisitionResult.Failure("Unexpected HTTP ${response.status} for feed $feedId")
        }
    }

    companion object {
        fun sha256(bytes: ByteArray): String = Sha256.hex(bytes)

        private val CONTENT_RANGE_REGEX = Regex("""bytes (\d+)-(\d+)/(\d+|\*)""")
    }
}

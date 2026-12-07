package com.intellitrip.gtfsrt

/**
 * wasmJs HTTP actual.
 *
 * Browser `fetch` is asynchronous while [GtfsRealtimeFetcher.fetch] is a
 * synchronous call, so there is no honest synchronous implementation today
 * (a synchronous XHR would block the JS event loop). This stub fails loudly
 * as a network failure instead of returning fabricated bytes; making the
 * fetcher suspend is a later seam change.
 */
actual class UrlGtfsRealtimeFetcher actual constructor(
    connectTimeoutMillis: Int,
    readTimeoutMillis: Int,
    userAgent: String,
    authHeaderProvider: () -> String?,
) : GtfsRealtimeFetcher {

    // Stored as plain fields: the expect constructor params are not
    // properties, so the actual must not redeclare them as vals.
    private val connectTimeoutMillis: Int = connectTimeoutMillis
    private val readTimeoutMillis: Int = readTimeoutMillis
    private val userAgent: String = userAgent
    private val authHeaderProvider: () -> String? = authHeaderProvider

    actual override fun fetch(url: String): ByteArray {
        throw GtfsRealtimeException(
            "Synchronous HTTP fetching is not available on wasmJs; " +
                "the polling client now calls fetchAsync (browser fetch bridge).",
        )
    }

    override suspend fun fetchAsync(url: String): ByteArray {
        val headers = buildList {
            add("User-Agent" to userAgent)
            authHeaderProvider()?.let { add("Authorization" to it) }
        }.toMap()
        return try {
            com.intellitrip.contracts.platformFetch(url, headers)
        } catch (e: Exception) {
            throw GtfsRealtimeException("fetch failed: ${e.message}", e)
        }
    }

    /**
     * Conditional fetch (audit T2-m9) over the browser bridge's
     * status-aware response. `If-None-Match` is sent only when a validator
     * is stored; the bridge reads the response `ETag` via
     * `Headers.get('ETag')`, which returns null when CORS does not expose
     * the header — the result then carries no ETag and polling gracefully
     * stays on the unconditional path.
     */
    override suspend fun fetchConditional(
        url: String,
        ifNoneMatch: String?,
    ): ConditionalFetchResult {
        val headers = buildList {
            add("User-Agent" to userAgent)
            authHeaderProvider()?.let { add("Authorization" to it) }
            if (!ifNoneMatch.isNullOrBlank()) {
                add("If-None-Match" to ifNoneMatch)
            }
        }.toMap()
        val response = try {
            com.intellitrip.contracts.platformFetchResponse(url, headers)
        } catch (e: Exception) {
            throw GtfsRealtimeException("fetch failed: ${e.message}", e)
        }
        val etag = conditionalEtag(response.headers)
        return when (response.status) {
            304 -> ConditionalFetchResult.NotModified(etag)
            200 -> ConditionalFetchResult.Modified(response.body, etag)
            // REA R6: an HTTP 429 surfaces as RateLimitedException (not a plain
            // GtfsRealtimeException) so the polling client can close its shared 429 gate
            // and emit `ProviderResult.RateLimited`. A `Retry-After` delay-seconds value
            // is carried when the server sends one (and CORS exposes the header).
            429 -> throw RateLimitedException(
                parseRetryAfterSeconds(
                    response.headers.entries
                        .firstOrNull { it.key.equals("Retry-After", ignoreCase = true) }
                        ?.value,
                ),
            )
            else -> throw GtfsRealtimeException("Unexpected HTTP ${response.status} for $url")
        }
    }
}

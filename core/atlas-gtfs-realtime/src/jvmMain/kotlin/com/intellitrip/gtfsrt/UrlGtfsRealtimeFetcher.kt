package com.intellitrip.gtfsrt

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * JVM HTTP actual: synchronous `HttpURLConnection` GET. Non-200/304 surfaces
 * as [IOException] (as before); the polling client maps fetcher failures to
 * [com.intellitrip.contracts.ProviderResult.NetworkFailure]. Conditional
 * requests (audit T2-m9) send `If-None-Match` when a validator is supplied
 * and surface `304 Not Modified` as [ConditionalFetchResult.NotModified].
 *
 * REA R6: an HTTP 429 surfaces as [RateLimitedException] (not a plain
 * `IOException`) so the polling client can close its shared 429 gate and emit
 * `ProviderResult.RateLimited`. A `Retry-After` delay-seconds value is carried
 * when the server sends one; an HTTP-date value is not parsed (see
 * [parseRetryAfterSeconds]).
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

    actual override fun fetch(url: String): ByteArray =
        when (val result = execute(url, ifNoneMatch = null)) {
            is ConditionalFetchResult.Modified -> result.bytes
            is ConditionalFetchResult.NotModified ->
                throw IOException("Unexpected HTTP 304 for $url")
        }

    override suspend fun fetchConditional(
        url: String,
        ifNoneMatch: String?,
    ): ConditionalFetchResult = withContext(Dispatchers.IO) {
        execute(url, ifNoneMatch)
    }

    private fun execute(url: String, ifNoneMatch: String?): ConditionalFetchResult {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = connectTimeoutMillis
            connection.readTimeout = readTimeoutMillis
            connection.setRequestProperty("User-Agent", userAgent)
            authHeaderProvider()?.let { connection.setRequestProperty("Authorization", it) }
            if (!ifNoneMatch.isNullOrBlank()) {
                connection.setRequestProperty("If-None-Match", ifNoneMatch)
            }
            val status = connection.responseCode
            // getHeaderField lookup is case-insensitive: HTTP field names
            // are, regardless of the casing the server sent.
            val etag = connection.getHeaderField("ETag")?.takeIf { it.isNotBlank() }
            return when (status) {
                HttpURLConnection.HTTP_NOT_MODIFIED ->
                    ConditionalFetchResult.NotModified(etag)
                HttpURLConnection.HTTP_OK -> ConditionalFetchResult.Modified(
                    bytes = connection.inputStream.use { it.readBytes() },
                    etag = etag,
                )
                429 -> throw RateLimitedException(
                    parseRetryAfterSeconds(connection.getHeaderField("Retry-After")),
                )
                else -> throw IOException("Unexpected HTTP $status for $url")
            }
        } finally {
            connection.disconnect()
        }
    }
}

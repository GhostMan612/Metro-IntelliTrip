// As Above, So Below. As Within, So Without.
// The Future Dictates the Past and the Past is Always Present.
package com.intellitrip.gtfsrt

/**
 * Outcome of a conditional GTFS-Realtime fetch (audit T2-m9).
 *
 * [Modified] carries a freshly decoded-ready payload body plus the
 * response `ETag` when the server sent one. [NotModified] means the
 * server answered `304 Not Modified` for the `If-None-Match` value the
 * caller supplied: the caller's cached snapshot stays valid and its
 * freshness is reaffirmed at the poll instant. [etag] on a 304 may carry
 * a refreshed validator the server rotated; callers store it when
 * non-blank.
 */
sealed interface ConditionalFetchResult {

    /** HTTP 200 (or an unconditional fetch): new payload bytes arrived. */
    class Modified(
        val bytes: ByteArray,
        val etag: String?,
    ) : ConditionalFetchResult

    /** HTTP 304: the supplied validator is still current; no body. */
    class NotModified(
        val etag: String?,
    ) : ConditionalFetchResult
}

/**
 * Case-insensitive `ETag` lookup over response headers. HTTP field names
 * are case-insensitive, and header maps here preserve the casing each
 * platform bridge observed (JVM `HttpURLConnection`, browser `Headers`),
 * so a server sending `eTaG` must still be recognized. Null or blank
 * values degrade to null — on wasmJs a CORS-hidden `ETag` simply never
 * stores a validator and polling stays on the unconditional path.
 */
internal fun conditionalEtag(headers: Map<String, String>): String? =
    headers.entries
        .firstOrNull { it.key.equals("ETag", ignoreCase = true) }
        ?.value
        ?.takeIf { it.isNotBlank() }

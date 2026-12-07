package com.intellitrip.gtfsrt

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import java.io.IOException
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * JVM conditional-fetch behavior against a loopback JDK HTTP server
 * (audit T2-m9): validator round-trip, 304 handling, case-insensitive
 * ETag parsing, and preserved error behavior — no new dependencies.
 */
class UrlGtfsRealtimeFetcherConditionalTest {

    private class StubServer(
        @Volatile var status: Int = 200,
        @Volatile var etagHeaderName: String = "ETag",
        @Volatile var etagValue: String? = "\"v1\"",
        val body: ByteArray = "payload".encodeToByteArray(),
    ) {
        val seenIfNoneMatch = AtomicReference<String?>()
        private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)

        val url: String get() = "http://127.0.0.1:${server.address.port}/feed.pb"

        init {
            server.createContext("/feed.pb") { exchange ->
                seenIfNoneMatch.set(exchange.requestHeaders.getFirst("If-None-Match"))
                etagValue?.let { exchange.responseHeaders.set(etagHeaderName, it) }
                if (status == 304) {
                    exchange.sendResponseHeaders(304, -1)
                } else {
                    exchange.sendResponseHeaders(status, body.size.toLong())
                    exchange.responseBody.use { it.write(body) }
                }
                exchange.close()
            }
            server.start()
        }

        fun stop() = server.stop(0)
    }

    private fun fetcher() = UrlGtfsRealtimeFetcher()

    @Test
    fun modified200ReturnsBodyAndEtag() = runBlocking {
        val stub = StubServer(status = 200)
        try {
            val result = fetcher().fetchConditional(stub.url, ifNoneMatch = null)
            val modified = assertIs<ConditionalFetchResult.Modified>(result)
            assertEquals("payload", modified.bytes.decodeToString())
            assertEquals("\"v1\"", modified.etag)
            assertNull(stub.seenIfNoneMatch.get(), "no validator stored yet: nothing sent")
        } finally {
            stub.stop()
        }
    }

    @Test
    fun sendsValidatorAndReturnsNotModifiedOn304WithMixedCaseEtagHeader() = runBlocking {
        val stub = StubServer(status = 304, etagHeaderName = "eTaG")
        try {
            val result = fetcher().fetchConditional(stub.url, ifNoneMatch = "\"v1\"")
            val notModified = assertIs<ConditionalFetchResult.NotModified>(result)
            assertEquals("\"v1\"", stub.seenIfNoneMatch.get())
            assertEquals("\"v1\"", notModified.etag, "ETag lookup must be case-insensitive")
        } finally {
            stub.stop()
        }
    }

    @Test
    fun httpErrorStatusThrowsIOException() {
        val stub = StubServer(status = 500)
        try {
            assertFailsWith<IOException> {
                runBlocking { fetcher().fetchConditional(stub.url, ifNoneMatch = "\"v1\"") }
            }
        } finally {
            stub.stop()
        }
    }

    @Test
    fun legacyFetchStillReturnsBytes() {
        val stub = StubServer(status = 200)
        try {
            assertEquals("payload", fetcher().fetch(stub.url).decodeToString())
            assertTrue(stub.seenIfNoneMatch.get() == null)
        } finally {
            stub.stop()
        }
    }
}

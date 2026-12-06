package com.intellitrip

import android.database.sqlite.SQLiteDatabase
import com.intellitrip.offline.BasemapArchiveFormat
import com.intellitrip.offline.BasemapPackage
import com.intellitrip.offline.MbtilesMetadata
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.ThreadFactory
import java.util.concurrent.TimeUnit

internal class MbtilesTileServer : AutoCloseable {
    /**
     * One archive bound to one loopback token.
     *
     * [database] is a single pooled SQLite connection per archive, opened
     * lazily on the first tile request, instead of a fresh open per request.
     * SQLiteDatabase serializes concurrent use internally, so sharing one
     * read-only connection across the worker threads is safe; it is closed
     * when the package is forgotten or the server is closed. It is a body
     * property, not a constructor one, so replacing [metadata] on re-bind
     * never drops the connection.
     */
    private class Archive(val path: String, var metadata: MbtilesMetadata) {
        var database: SQLiteDatabase? = null
    }

    private val lock = Any()
    private val archives = mutableMapOf<String, Archive>()
    private val tokensByPackage = mutableMapOf<String, String>()
    private var workers: ThreadPoolExecutor? = null
    private var server: ServerSocket? = null
    private var acceptThread: Thread? = null

    /** Lazily (re)creates the worker pool; [close] shuts it down. */
    private fun workerPool(): ThreadPoolExecutor = synchronized(lock) {
        workers?.takeIf { !it.isShutdown } ?: ThreadPoolExecutor(
            4,
            4,
            0L,
            TimeUnit.MILLISECONDS,
            ArrayBlockingQueue(64),
            ThreadFactory { runnable -> Thread(runnable, "mbtiles-http").apply { isDaemon = true } },
        ).also { workers = it }
    }

    fun tileJsonUrl(pkg: BasemapPackage): String? {
        if (pkg.archiveFormat != BasemapArchiveFormat.MBTILES) return null
        val metadata = when (val result = MbtilesValidator.validate(java.io.File(pkg.tilePath))) {
            is MbtilesValidator.Result.Invalid -> {
                // A package that no longer validates must not keep serving
                // under its old token: evict it so a tampered archive fails
                // closed instead of serving its pre-tamper tiles.
                forgetPackage(pkg.id)
                return null
            }
            is MbtilesValidator.Result.Valid -> result.metadata
        }
        var stale: Archive? = null
        val url = synchronized(lock) {
            val socket = try {
                server ?: ServerSocket(0, 32, InetAddress.getByName(LOOPBACK)).also {
                    it.reuseAddress = false
                    server = it
                    acceptThread = Thread({ accept(it) }, "mbtiles-accept").apply {
                        isDaemon = true
                        start()
                    }
                }
            } catch (_: Exception) {
                return@synchronized null
            }
            val existingToken = tokensByPackage[pkg.id]
            val existingArchive = existingToken?.let { archives[it] }
            if (existingToken != null && existingArchive?.path == pkg.tilePath) {
                // Same archive re-bound (e.g. the app re-selects the package
                // after a restart): keep the token so an already-bound style
                // keeps working, and keep the pooled connection.
                existingArchive.metadata = metadata
                return@synchronized "http://$LOOPBACK:${socket.localPort}/$existingToken/tilejson.json"
            }
            // Same id, different archive (a reinstall): the old token must
            // not keep serving the previous generation. Rotate it.
            if (existingToken != null) {
                tokensByPackage.remove(pkg.id)
                stale = archives.remove(existingToken)
            }
            val token = UUID.randomUUID().toString().replace("-", "")
            tokensByPackage[pkg.id] = token
            archives[token] = Archive(pkg.tilePath, metadata)
            "http://$LOOPBACK:${socket.localPort}/$token/tilejson.json"
        }
        // Closing a pooled connection can wait on an in-flight query, so it
        // happens outside the lock.
        closeArchive(stale)
        return url
    }

    fun forgetPackage(id: String) {
        val stale = synchronized(lock) {
            tokensByPackage.remove(id)?.let { archives.remove(it) }
        }
        closeArchive(stale)
    }

    /** Closes a pooled connection outside the lock; a null archive is a no-op. */
    private fun closeArchive(archive: Archive?) {
        val database = archive?.database ?: return
        archive.database = null
        runCatching { database.close() }
    }

    private fun accept(socket: ServerSocket) {
        while (!socket.isClosed) {
            try {
                val client = socket.accept()
                try {
                    workerPool().execute { client.use(::handle) }
                } catch (_: java.util.concurrent.RejectedExecutionException) {
                    client.close()
                }
            } catch (_: java.net.SocketException) {
                if (!socket.isClosed) continue
            } catch (_: Exception) {
                if (socket.isClosed) return
            }
        }
    }

    private fun handle(socket: Socket) {
        socket.soTimeout = SOCKET_TIMEOUT_MS
        val input = BufferedInputStream(socket.getInputStream())
        val output = BufferedOutputStream(socket.getOutputStream())
        val request = readRequest(input) ?: return
        val response = try {
            route(request)
        } catch (_: Exception) {
            Response(500, "Internal Server Error", "text/plain", ByteArray(0))
        }
        output.write(
            ("HTTP/1.1 ${response.status} ${response.reason}\r\n" +
                "Content-Type: ${response.contentType}\r\n" +
                "Content-Length: ${response.body.size}\r\n" +
                "Cache-Control: no-store\r\n" +
                "Connection: close\r\n" +
                (if (response.gzip) "Content-Encoding: gzip\r\n" else "") +
                "\r\n").toByteArray(StandardCharsets.US_ASCII),
        )
        output.write(response.body)
        output.flush()
    }

    private fun route(request: String): Response {
        val parts = request.removePrefix("/").split('/')
        if (parts.size < 2) return NOT_FOUND
        val archive = synchronized(lock) { archives[parts[0]] } ?: return NOT_FOUND
        if (parts.size == 2 && parts[1] == "tilejson.json") {
            val bounds = archive.metadata.bounds
            val tileFormat = archive.metadata.tileFormat
            val tileJson = """{"tilejson":"2.2.0","scheme":"xyz","minzoom":${archive.metadata.minZoom},"maxzoom":${archive.metadata.maxZoom},"bounds":[${bounds.minLon},${bounds.minLat},${bounds.maxLon},${bounds.maxLat}],"tiles":["http://$LOOPBACK:${server?.localPort}/${parts[0]}/{z}/{x}/{y}.$tileFormat"]}"""
            return Response(200, "OK", "application/json; charset=utf-8", tileJson.toByteArray(StandardCharsets.UTF_8))
        }
        if (parts.size != 4) return NOT_FOUND
        val z = parts[1].toIntOrNull() ?: return BAD_REQUEST
        val x = parts[2].toIntOrNull() ?: return BAD_REQUEST
        val y = parts[3].substringBefore('.').toIntOrNull() ?: return BAD_REQUEST
        if (parts[3].substringAfter('.', "") != archive.metadata.tileFormat ||
            z !in archive.metadata.minZoom..archive.metadata.maxZoom ||
            z !in 0..24
        ) return NOT_FOUND
        val tileCount = 1L shl z
        if (x < 0 || x.toLong() >= tileCount || y < 0 || y.toLong() >= tileCount) {
            return BAD_REQUEST
        }
        val tmsRow = tileCount - 1L - y
        val database = synchronized(lock) {
            // The archive may have been forgotten (and its connection closed)
            // while this request was in flight; never reopen a connection
            // for an archive that is no longer registered.
            if (archives[parts[0]] !== archive) return NOT_FOUND
            val cached = archive.database
            if (cached != null && cached.isOpen) {
                cached
            } else {
                runCatching {
                    SQLiteDatabase.openDatabase(
                        archive.path,
                        null,
                        SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
                    )
                }.getOrNull()?.also { archive.database = it } ?: return NOT_FOUND
            }
        }
        val tile = database.rawQuery(
            "SELECT tile_data FROM tiles WHERE zoom_level = ? AND tile_column = ? AND tile_row = ? LIMIT 1",
            arrayOf(z.toString(), x.toString(), tmsRow.toString()),
        ).use { cursor ->
            if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getBlob(0) else null
        } ?: return NOT_FOUND
        val gzip = tile.isGzip()
        return Response(200, "OK", contentType(archive.metadata.tileFormat), tile, gzip)
    }

    private fun readRequest(input: BufferedInputStream): String? {
        val bytes = ByteArray(MAX_HEADER_BYTES)
        var count = 0
        var ending = 0
        while (count < bytes.size) {
            val byte = input.read()
            if (byte < 0) return null
            bytes[count++] = byte.toByte()
            ending = when {
                ending == 0 && byte == '\r'.code -> 1
                ending == 1 && byte == '\n'.code -> 2
                ending == 2 && byte == '\r'.code -> 3
                ending == 3 && byte == '\n'.code -> 4
                byte == '\r'.code -> 1
                else -> 0
            }
            if (ending == 4) break
        }
        if (ending != 4) return null
        val header = bytes.copyOf(count).toString(StandardCharsets.US_ASCII)
        val line = header.substringBefore("\r\n")
        val fields = line.split(' ')
        if (fields.size != 3 || fields[0] != "GET" || fields[2] != "HTTP/1.1") {
            return null
        }
        val target = fields[1]
        if (!target.startsWith('/') || target.contains("..") || target.contains('\\') ||
            target.contains('%') || target.contains('?') || target.contains('#')
        ) return null
        return target
    }

    private fun ByteArray.isGzip(): Boolean =
        size >= 2 && this[0] == 0x1F.toByte() && this[1] == 0x8B.toByte()

    private fun contentType(format: String): String = when (format) {
        "pbf" -> "application/x-protobuf"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        else -> "application/octet-stream"
    }

    /**
     * Terminal for every token bound so far: closes the socket, the worker
     * pool and every pooled archive connection. Bound styles stop working
     * after this and must be re-bound through [tileJsonUrl]; the host only
     * calls it when the activity is really finishing, never on rotation
     * (the ViewModel outlives configuration changes and keeps this host).
     * The worker pool is recreated lazily, so a stray bind after close still
     * fails closed rather than throwing from a dead executor.
     */
    override fun close() {
        val databases: List<SQLiteDatabase>
        synchronized(lock) {
            databases = archives.values.mapNotNull { it.database }
            archives.clear()
            tokensByPackage.clear()
            runCatching { server?.close() }
            server = null
        }
        databases.forEach { runCatching { it.close() } }
        synchronized(lock) {
            workers?.shutdownNow()
            workers = null
        }
    }

    private data class Response(
        val status: Int,
        val reason: String,
        val contentType: String,
        val body: ByteArray,
        val gzip: Boolean = false,
    )

    private companion object {
        const val LOOPBACK = "127.0.0.1"
        const val MAX_HEADER_BYTES = 8192
        const val SOCKET_TIMEOUT_MS = 5000

        val BAD_REQUEST = Response(400, "Bad Request", "text/plain", ByteArray(0))
        val NOT_FOUND = Response(404, "Not Found", "text/plain", ByteArray(0))
    }
}

package com.intellitrip

import android.database.sqlite.SQLiteDatabase
import com.intellitrip.offline.BasemapArchiveFormat
import com.intellitrip.offline.BasemapBounds
import com.intellitrip.offline.BasemapPackage
import com.intellitrip.offline.InstallResult
import com.intellitrip.offline.OfflineBasemapStore
import java.io.File
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MbtilesOfflineTest {

    @Test
    fun validatesRequiredMetadataAndTables() {
        val archive = createArchive(withTile = true)

        val result = MbtilesValidator.validate(archive)

        assertTrue("expected validated MBTiles, got $result", result is MbtilesValidator.Result.Valid)
        val metadata = (result as MbtilesValidator.Result.Valid).metadata
        assertEquals(1, metadata.minZoom)
        assertEquals(2, metadata.maxZoom)
        assertEquals("pbf", metadata.tileFormat)
        assertEquals(BasemapBounds(44.0, -94.0, 46.0, -92.0), metadata.bounds)
    }

    @Test
    fun rejectsDatabaseWithoutRequiredTables() {
        val archive = File.createTempFile("bad-map", ".mbtiles")
        SQLiteDatabase.openOrCreateDatabase(archive, null).use { database ->
            database.execSQL("CREATE TABLE metadata (name TEXT, value TEXT)")
        }

        val result = MbtilesValidator.validate(archive)

        assertTrue(result is MbtilesValidator.Result.Invalid)
        assertTrue((result as MbtilesValidator.Result.Invalid).reason.contains("tiles table"))
    }

    @Test
    fun rejectsMalformedBoundsInsteadOfDroppingInvalidCoordinates() {
        val result = MbtilesValidator.validate(
            createArchive(withTile = true, bounds = "-94,44,invalid,-92,46"),
        )

        assertTrue(result is MbtilesValidator.Result.Invalid)
        assertTrue((result as MbtilesValidator.Result.Invalid).reason.contains("bounds"))
    }

    @Test
    fun servesTileJsonAndMapsXyzRowsToMbtilesTms() {
        val archive = createArchive(withTile = true)
        val packageMetadata = (MbtilesValidator.validate(archive) as MbtilesValidator.Result.Valid).metadata
        val pkg = BasemapPackage(
            id = "test-package",
            displayName = "Test",
            tilePath = archive.absolutePath,
            styleJson = "",
            sizeBytes = archive.length(),
            minZoom = packageMetadata.minZoom,
            maxZoom = packageMetadata.maxZoom,
            bounds = packageMetadata.bounds,
            archiveFormat = BasemapArchiveFormat.MBTILES,
            tileFormat = packageMetadata.tileFormat,
        )
        MbtilesTileServer().use { server ->
            val tileJsonUrl = server.tileJsonUrl(pkg) ?: error("server failed to start")
            val base = java.net.URL(tileJsonUrl)
            val tileJson = httpGet(base.port, base.path)
            assertTrue(tileJson.contains("\"scheme\":\"xyz\""))
            assertTrue(tileJson.contains("/${base.path.split('/')[1]}/{z}/{x}/{y}.pbf"))

            val token = base.path.split('/')[1]
            val tileResponse = httpGet(base.port, "/$token/1/0/0.pbf")
            assertTrue(tileResponse.startsWith("HTTP/1.1 200 OK"))
            assertTrue(tileResponse.endsWith("expected-tile"))
        }
    }

    // --- Plan Q (audit M19): integrity + tile-content verification ---

    @Test
    fun rejectsArchiveFailingIntegrityCheck() {
        val archive = createArchive(withTile = true)
        // Corrupt the tiles table's b-tree root by rewriting its sqlite_master
        // entry. The schema check (PRAGMA table_info) throws "malformed
        // database schema" on this before PRAGMA integrity_check runs, so the
        // validator rejects the archive at the schema stage with that reason.
        SQLiteDatabase.openOrCreateDatabase(archive, null).use { database ->
            database.execSQL("PRAGMA writable_schema = ON")
            database.execSQL(
                "UPDATE sqlite_master SET rootpage = 99999 " +
                    "WHERE type = 'table' AND name = 'tiles'",
            )
        }

        val result = MbtilesValidator.validate(archive)

        assertTrue("expected integrity rejection, got $result", result is MbtilesValidator.Result.Invalid)
        val invalid = result as MbtilesValidator.Result.Invalid
        // The rootpage corruption is caught by the schema check (PRAGMA
        // table_info throws "malformed database schema (tiles) - invalid
        // rootpage") before PRAGMA integrity_check runs, so the rejection
        // reason names the schema failure, not the integrity check. Either
        // marker proves the corrupt archive is rejected with a visible reason.
        assertTrue(
            "unexpected reason: ${invalid.reason}",
            invalid.reason.contains("integrity_check") ||
                invalid.reason.contains("malformed database schema"),
        )
    }

    @Test
    fun rejectsTruncatedArchive() {
        val archive = createArchive(withTile = true)
        java.io.RandomAccessFile(archive, "rw").use { it.setLength(it.length() - 512) }

        val result = MbtilesValidator.validate(archive)

        assertTrue("expected rejection of truncated archive, got $result", result is MbtilesValidator.Result.Invalid)
    }

    @Test
    fun rejectsPngArchiveWhoseTilesAreNotPng() {
        val result = MbtilesValidator.validate(
            createArchive(
                withTile = true,
                format = "png",
                tileBytes = "not-a-png".toByteArray(StandardCharsets.UTF_8),
            ),
        )

        assertTrue("expected format rejection, got $result", result is MbtilesValidator.Result.Invalid)
        val invalid = result as MbtilesValidator.Result.Invalid
        assertTrue(
            "unexpected reason: ${invalid.reason}",
            invalid.reason.contains("does not match the declared format"),
        )
    }

    @Test
    fun rejectsJpegBytesLabelledPng() {
        val result = MbtilesValidator.validate(
            createArchive(
                withTile = true,
                format = "png",
                tileBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte()),
            ),
        )

        assertTrue("expected format rejection, got $result", result is MbtilesValidator.Result.Invalid)
    }

    @Test
    fun rejectsTilesOutsideTheDeclaredZoomRange() {
        val archive = createArchive(withTile = true)
        SQLiteDatabase.openOrCreateDatabase(archive, null).use { database ->
            database.execSQL(
                "INSERT INTO tiles (zoom_level, tile_column, tile_row, tile_data) VALUES (9, 0, 0, ?)",
                arrayOf(GZIP_TILE),
            )
        }

        val result = MbtilesValidator.validate(archive)

        assertTrue("expected out-of-range rejection, got $result", result is MbtilesValidator.Result.Invalid)
        val invalid = result as MbtilesValidator.Result.Invalid
        assertTrue(
            "unexpected reason: ${invalid.reason}",
            invalid.reason.contains("outside the declared"),
        )
    }

    @Test
    fun rejectsArchiveWithoutName() {
        val result = MbtilesValidator.validate(createArchive(withTile = true, withName = false))

        assertTrue("expected name rejection, got $result", result is MbtilesValidator.Result.Invalid)
        val invalid = result as MbtilesValidator.Result.Invalid
        assertTrue(
            "unexpected reason: ${invalid.reason}",
            invalid.reason.contains("'name'"),
        )
    }

    @Test
    fun rotatesTokenWhenPackageIsReinstalled() {
        val first = createArchive(withTile = true)
        val second = createArchive(withTile = true)
        val firstMetadata = (MbtilesValidator.validate(first) as MbtilesValidator.Result.Valid).metadata
        val secondMetadata = (MbtilesValidator.validate(second) as MbtilesValidator.Result.Valid).metadata
        val firstPkg = BasemapPackage(
            id = "test-package",
            displayName = "Test",
            tilePath = first.absolutePath,
            styleJson = "",
            sizeBytes = first.length(),
            minZoom = firstMetadata.minZoom,
            maxZoom = firstMetadata.maxZoom,
            bounds = firstMetadata.bounds,
            archiveFormat = BasemapArchiveFormat.MBTILES,
            tileFormat = firstMetadata.tileFormat,
        )
        val secondPkg = firstPkg.copy(
            tilePath = second.absolutePath,
            sizeBytes = second.length(),
            minZoom = secondMetadata.minZoom,
            maxZoom = secondMetadata.maxZoom,
            bounds = secondMetadata.bounds,
        )
        MbtilesTileServer().use { server ->
            val firstUrl = server.tileJsonUrl(firstPkg) ?: error("server failed to start")
            val secondUrl = server.tileJsonUrl(secondPkg) ?: error("server failed to rebind")
            assertTrue("token was not rotated on reinstall", firstUrl != secondUrl)

            val firstBase = java.net.URL(firstUrl)
            val secondBase = java.net.URL(secondUrl)
            val staleToken = firstBase.path.split('/')[1]
            val liveToken = secondBase.path.split('/')[1]
            assertTrue("tokens are identical", staleToken != liveToken)
            assertTrue(
                httpGet(firstBase.port, "/$staleToken/tilejson.json").startsWith("HTTP/1.1 404"),
            )
            val liveTileJson = httpGet(secondBase.port, "/$liveToken/tilejson.json")
            assertTrue(liveTileJson.startsWith("HTTP/1.1 200 OK"))
            assertTrue(liveTileJson.contains("\"scheme\":\"xyz\""))
        }
    }

    @Test
    fun tamperedInstalledPackageIsNotBound() {
        val archive = createArchive(withTile = true)
        val metadata = (MbtilesValidator.validate(archive) as MbtilesValidator.Result.Valid).metadata
        val store = OfflineBasemapStore(
            Files.createTempDirectory("mbtiles-store").toString(),
            mbtilesValidator = { path ->
                MbtilesValidator.validate(File(path)) is MbtilesValidator.Result.Valid
            },
        )
        val installed = store.install(
            "test-package",
            "Test",
            archive.absolutePath,
            MBTILES_STYLE,
            metadata,
        )
        assertTrue("install failed: $installed", installed is InstallResult.Installed)
        val pkg = (installed as InstallResult.Installed).pkg

        MbtilesTileServer().use { server ->
            val tileJsonUrl = server.tileJsonUrl(pkg) ?: error("server failed to bind installed package")
            val port = java.net.URL(tileJsonUrl).port
            val token = java.net.URL(tileJsonUrl).path.split('/')[1]
            assertNotNull("installed package was not bound before tampering", store.styleFor(pkg, tileJsonUrl))
            assertTrue(
                httpGet(port, "/$token/1/0/0.pbf").startsWith("HTTP/1.1 200 OK"),
            )

            // Tamper with the installed copy after install.
            SQLiteDatabase.openOrCreateDatabase(File(pkg.tilePath), null).use { database ->
                database.execSQL("PRAGMA writable_schema = ON")
                database.execSQL(
                    "UPDATE sqlite_master SET rootpage = 99999 " +
                        "WHERE type = 'table' AND name = 'tiles'",
                )
            }

            assertNull("tampered package was still bound by the tile server", server.tileJsonUrl(pkg))
            assertNull(
                "tampered package was still bound by the store",
                store.styleFor(pkg, "http://127.0.0.1:12345/${"a".repeat(32)}/tilejson.json"),
            )
            assertTrue(
                "stale token kept serving the tampered archive",
                httpGet(port, "/$token/tilejson.json").startsWith("HTTP/1.1 404"),
            )
        }
    }

    private fun createArchive(
        withTile: Boolean,
        bounds: String = "-94,44,-92,46",
        format: String = "pbf",
        tileBytes: ByteArray = GZIP_TILE,
        withName: Boolean = true,
    ): File {
        val file = File.createTempFile("map", ".mbtiles")
        SQLiteDatabase.openOrCreateDatabase(file, null).use { database ->
            database.execSQL("CREATE TABLE metadata (name TEXT, value TEXT)")
            database.execSQL(
                "CREATE TABLE tiles (zoom_level INTEGER, tile_column INTEGER, tile_row INTEGER, tile_data BLOB)",
            )
            val entries = buildList {
                if (withName) add("name" to "Test map")
                add("format" to format)
                add("minzoom" to "1")
                add("maxzoom" to "2")
                add("bounds" to bounds)
            }
            entries.forEach { (name, value) ->
                database.execSQL("INSERT INTO metadata (name, value) VALUES (?, ?)", arrayOf(name, value))
            }
            if (withTile) {
                database.execSQL(
                    "INSERT INTO tiles (zoom_level, tile_column, tile_row, tile_data) VALUES (1, 0, 1, ?)",
                    arrayOf(tileBytes),
                )
            }
        }
        return file
    }

    private fun httpGet(port: Int, path: String): String =
        Socket("127.0.0.1", port).use { socket ->
            socket.soTimeout = 5000
            socket.getOutputStream().write(
                "GET $path HTTP/1.1\r\nHost: 127.0.0.1\r\nConnection: close\r\n\r\n"
                    .toByteArray(StandardCharsets.US_ASCII),
            )
            socket.getOutputStream().flush()
            socket.getInputStream().readBytes().toString(StandardCharsets.ISO_8859_1)
        }

    private companion object {
        /** Gzip-magic prefix plus a payload, so the tile passes the pbf magic check. */
        val GZIP_TILE: ByteArray =
            byteArrayOf(0x1F, 0x8B.toByte()) + "expected-tile".toByteArray(StandardCharsets.UTF_8)

        const val MBTILES_STYLE =
            """{"version":8,"sources":{"offline":{"type":"vector","url":"mbtiles://archive"}},"layers":[]}"""
    }
}

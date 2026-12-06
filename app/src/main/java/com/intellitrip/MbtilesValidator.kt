package com.intellitrip

import android.database.sqlite.SQLiteDatabase
import com.intellitrip.offline.BasemapBounds
import com.intellitrip.offline.MbtilesMetadata
import java.io.File

internal object MbtilesValidator {

    sealed interface Result {
        data class Valid(val metadata: MbtilesMetadata) : Result
        data class Invalid(val reason: String) : Result
    }

    fun validate(file: File): Result = try {
        SQLiteDatabase.openDatabase(
            file.absolutePath,
            null,
            SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
        ).use { database ->
            val metadataColumns = columns(database, "metadata")
            require(metadataColumns.containsAll(setOf("name", "value"))) {
                "MBTiles metadata table must contain name and value columns"
            }
            val tileColumns = columns(database, "tiles")
            require(tileColumns.containsAll(setOf("zoom_level", "tile_column", "tile_row", "tile_data"))) {
                "MBTiles tiles table has an unsupported schema"
            }

            // The header and schema can look fine on a bit-corrupt database:
            // SQLite only touches the damaged pages when they are read. A full
            // integrity check is the only cheap way to catch that before the
            // archive is installed and served tile-by-tile. This is a whole-file
            // scan, so it runs at import/bind time on a background thread, never
            // per tile request.
            val integrityProblems: List<String> = try {
                val problems = database.rawQuery("PRAGMA integrity_check", null).use { cursor ->
                    buildList<String> {
                        while (cursor.moveToNext()) {
                            val row = cursor.getString(0)
                            if (row != "ok") add(row)
                        }
                    }
                }
                // A corrupt rootpage can pass integrity_check yet leave the tiles
                // b-tree unreadable; probe the table so the failure is reported here,
                // as an integrity failure, instead of surfacing later with a generic
                // "database disk image is malformed" reason.
                database.rawQuery("SELECT COUNT(*) FROM tiles", null).use { it.moveToFirst() }
                problems
            } catch (error: Exception) {
                throw IllegalStateException("MBTiles integrity_check failed: ${error.message}", error)
            }
            require(integrityProblems.isEmpty()) {
                "MBTiles integrity_check failed: ${integrityProblems.take(3).joinToString("; ")}"
            }

            val metadata = mutableMapOf<String, String>()
            database.rawQuery("SELECT name, value FROM metadata", null).use { cursor ->
                while (cursor.moveToNext()) {
                    val key = cursor.getString(0)
                    val value = cursor.getString(1)
                    require(metadata.put(key, value) == null) { "MBTiles metadata contains duplicate '$key'" }
                }
            }
            val name = metadata["name"]
            require(!name.isNullOrBlank()) { "MBTiles metadata is missing 'name'" }
            val format = metadata.required("format").lowercase()
            require(format in SUPPORTED_FORMATS) { "MBTiles format '$format' is not supported" }
            require(metadata["scheme"].isNullOrBlank() || metadata["scheme"].equals("tms", true)) {
                "MBTiles scheme must be TMS (the MBTiles default)"
            }
            val minZoom = metadata.required("minzoom").toIntOrNull()
                ?: throw IllegalArgumentException("MBTiles minzoom must be an integer")
            val maxZoom = metadata.required("maxzoom").toIntOrNull()
                ?: throw IllegalArgumentException("MBTiles maxzoom must be an integer")
            require(minZoom in 0..24 && maxZoom in minZoom..24) {
                "MBTiles zoom range must be between 0 and 24"
            }
            val boundsValues = metadata.required("bounds").split(',').map { value ->
                value.trim().toDoubleOrNull()
                    ?: throw IllegalArgumentException("MBTiles bounds must contain four finite numbers")
            }
            require(boundsValues.size == 4 && boundsValues.all(Double::isFinite)) {
                "MBTiles bounds must contain four finite numbers"
            }
            val (minLon, minLat, maxLon, maxLat) = boundsValues
            require(minLon in -180.0..180.0 && maxLon in -180.0..180.0 &&
                minLat in -90.0..90.0 && maxLat in -90.0..90.0 &&
                minLon <= maxLon && minLat <= maxLat
            ) { "MBTiles bounds are outside the valid lon/lat range or inverted" }

            // Every stored tile must sit on the declared zoom range and grid.
            // A single out-of-range row means the archive's own metadata lies
            // about its contents, so the whole archive is rejected rather than
            // serving 404s for the rows the renderer asks for.
            val outOfRangeTiles = database.rawQuery(
                "SELECT COUNT(*) FROM tiles WHERE zoom_level < ? OR zoom_level > ? " +
                    "OR tile_column < 0 OR tile_row < 0 " +
                    "OR tile_column >= (1 << zoom_level) OR tile_row >= (1 << zoom_level)",
                arrayOf(minZoom.toString(), maxZoom.toString()),
            ).use { cursor ->
                cursor.moveToFirst()
                cursor.getLong(0)
            }
            require(outOfRangeTiles == 0L) {
                "MBTiles tiles fall outside the declared zoom range or tile grid"
            }

            // The tile bytes must be what the declared format says they are,
            // or the renderer is handed e.g. JPEG bytes labelled image/png.
            // More than one tile is sampled (up to TILE_SAMPLE_LIMIT, spread
            // across the lowest zoom levels) because a single LIMIT 1 row can
            // be the one good tile in an otherwise mismatched archive.
            val sampledTiles = database.rawQuery(
                "SELECT tile_data FROM tiles ORDER BY zoom_level, tile_column, tile_row " +
                    "LIMIT $TILE_SAMPLE_LIMIT",
                null,
            ).use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        if (!cursor.isNull(0)) add(cursor.getBlob(0))
                    }
                }
            }
            require(sampledTiles.isNotEmpty()) { "MBTiles contains no tile data" }
            sampledTiles.forEach { tile ->
                require(tile.matchesDeclaredFormat(format)) {
                    "MBTiles tile data does not match the declared format '$format'"
                }
            }
            Result.Valid(
                MbtilesMetadata(
                    minZoom = minZoom,
                    maxZoom = maxZoom,
                    bounds = BasemapBounds(minLat, minLon, maxLat, maxLon),
                    tileFormat = format,
                ),
            )
        }
    } catch (error: Exception) {
        Result.Invalid(error.message ?: "could not validate the MBTiles database")
    }

    private fun columns(database: SQLiteDatabase, table: String): Set<String> =
        database.rawQuery("PRAGMA table_info('$table')", null).use { cursor ->
            buildSet {
                while (cursor.moveToNext()) add(cursor.getString(1))
            }
        }

    private fun Map<String, String>.required(key: String): String =
        get(key)?.takeIf(String::isNotBlank)
            ?: throw IllegalArgumentException("MBTiles metadata is missing '$key'")

    /**
     * True when the tile bytes start with the magic for the declared format.
     *
     * Vector tiles have no magic of their own: gzip-compressed pbf is the
     * common case (spec: tiles SHOULD be gzipped), and an uncompressed tile
     * must at least start with a plausible protobuf tag byte (field >= 1,
     * wire type varint or length-delimited). That is a sanity check, not a
     * protobuf parse — it rejects text or image bytes labelled pbf.
     */
    private fun ByteArray.matchesDeclaredFormat(format: String): Boolean = when (format) {
        "png" -> size >= PNG_MAGIC.size &&
            PNG_MAGIC.indices.all { this[it] == PNG_MAGIC[it] }
        "jpg", "jpeg" -> size >= JPEG_MAGIC.size &&
            JPEG_MAGIC.indices.all { this[it] == JPEG_MAGIC[it] }
        "webp" -> size >= WEBP_MIN_SIZE &&
            copyOfRange(0, 4).contentEquals(RIFF_MAGIC) &&
            copyOfRange(8, 12).contentEquals(WEBP_MAGIC)
        "pbf" -> isGzip() || isPlausibleProtobuf()
        else -> false
    }

    private fun ByteArray.isGzip(): Boolean =
        size >= 2 && this[0] == 0x1F.toByte() && this[1] == 0x8B.toByte()

    private fun ByteArray.isPlausibleProtobuf(): Boolean {
        if (isEmpty()) return false
        val tag = this[0].toInt() and 0xFF
        val wireType = tag and 0x07
        val fieldNumber = tag ushr 3
        return fieldNumber >= 1 && (wireType == 0 || wireType == 2)
    }

    private val SUPPORTED_FORMATS = setOf("pbf", "png", "jpg", "jpeg", "webp")

    private const val TILE_SAMPLE_LIMIT = 8
    private const val WEBP_MIN_SIZE = 12
    private val PNG_MAGIC = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
    )
    private val JPEG_MAGIC = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())
    private val RIFF_MAGIC = "RIFF".toByteArray(Charsets.US_ASCII)
    private val WEBP_MAGIC = "WEBP".toByteArray(Charsets.US_ASCII)
}

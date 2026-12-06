package com.intellitrip.gtfs

/**
 * Streaming CSV reader for GTFS tables.
 *
 * Rows are delivered one at a time and never retained, so parsing a table
 * costs one row's worth of memory rather than one copy of the whole file.
 * This keeps large tables such as `stop_times.txt` within a phone heap.
 *
 * Each table's raw bytes are decoded to text once, as UTF-8, before any
 * record is split: GTFS is UTF-8 by spec, and reading the bytes one at a
 * time corrupts every multi-byte character (é, ñ, —) and lets a BOM leak
 * into the first header name. Rows still stream row-by-row out of the
 * decoded text, and the text is released as soon as the table is consumed.
 */
internal object GtfsCsv {

    class Table(val header: List<String>, val rows: List<Map<String, String>>) {
        fun hasColumn(name: String): Boolean = name in header
    }

    /** Column index lookup used by the streaming parser to avoid per-row maps. */
    class Columns(val names: List<String>) {
        private val indexByName: Map<String, Int> =
            names.mapIndexed { position, name -> name to position }.toMap()

        fun indexOf(name: String): Int = indexByName[name] ?: -1
    }

    fun parse(content: String): Table {
        val records = splitRecords(content)
        if (records.isEmpty()) return Table(emptyList(), emptyList())
        val header = records.first().map { it.trim() }
        val rows = records.drop(1)
            .filter { it.isNotEmpty() }
            .map { record -> header.mapIndexed { i, name -> name to (record.getOrNull(i)?.trim() ?: "") }.toMap() }
        return Table(header, rows)
    }

    /**
     * Streams rows from raw table bytes. [onRow] receives the column lookup
     * and the field values; neither is retained after the callback returns.
     */
    fun forEachRow(
        bytes: ByteArray,
        onHeader: (Columns) -> Unit,
        onRow: (Columns, List<String>) -> Unit,
    ) {
        val records = CharRecordReader(decodeTable(bytes))
        var columns: Columns? = null
        while (true) {
            val record = records.nextRecord() ?: break
            if (record.isEmpty()) continue
            if (columns == null) {
                val header = record.map { it.trim() }
                columns = Columns(header)
                onHeader(columns)
            } else {
                onRow(columns, record)
            }
        }
    }

    fun value(values: List<String>, columns: Columns, name: String): String? {
        val index = columns.indexOf(name)
        if (index < 0) return null
        return values.getOrNull(index)?.trim()?.takeIf { it.isNotEmpty() }
    }

    fun int(values: List<String>, columns: Columns, name: String): Int? = value(values, columns, name)?.toIntOrNull()

    fun double(values: List<String>, columns: Columns, name: String): Double? =
        value(values, columns, name)?.toDoubleOrNull()

    private fun splitRecords(content: String): List<List<String>> {
        val records = mutableListOf<List<String>>()
        val reader = CharRecordReader(stripBom(content))
        while (true) {
            records += reader.nextRecord() ?: break
        }
        return records
    }

    /**
     * Decodes one table's raw bytes as UTF-8 and strips a single leading BOM
     * (U+FEFF). A BOM is legal in a UTF-8 GTFS file but must not leak into
     * the first header name: it used to turn `agency_name` into
     * `\uFEFFagency_name`, failing the whole feed as "missing agency_name".
     * Only one BOM is stripped; a second U+FEFF is data, not a marker.
     *
     * Fails closed on invalid UTF-8 instead of decoding it: plain
     * [ByteArray.decodeToString] silently replaces malformed sequences with
     * U+FFFD, which would turn a corrupt feed into mojibake that parses as
     * wrong data.
     */
    private fun decodeTable(bytes: ByteArray): String {
        requireValidUtf8(bytes)
        return stripBom(bytes.decodeToString())
    }

    /** Strips exactly one leading U+FEFF, if present. */
    private fun stripBom(text: String): String =
        if (text.startsWith('\uFEFF')) text.substring(1) else text

    /**
     * Strict UTF-8 validation (RFC 3629): rejects overlong forms, UTF-16
     * surrogates, code points above U+10FFFF, stray continuation bytes and
     * truncated sequences.
     */
    private fun requireValidUtf8(bytes: ByteArray) {
        var i = 0
        while (i < bytes.size) {
            val b0 = bytes[i].toInt() and 0xFF
            if (b0 < 0x80) {
                i++
                continue
            }
            val length = when (b0) {
                in 0xC2..0xDF -> 2
                in 0xE0..0xEF -> 3
                in 0xF0..0xF4 -> 4
                else -> throw IllegalArgumentException(
                    "GTFS CSV bytes are not valid UTF-8: invalid leading byte 0x${b0.toString(16)} at offset $i",
                )
            }
            if (i + length > bytes.size) {
                throw IllegalArgumentException(
                    "GTFS CSV bytes are not valid UTF-8: truncated sequence at offset $i",
                )
            }
            var codePoint = b0 and (0x7F shr length)
            for (j in 1 until length) {
                val continuation = bytes[i + j].toInt() and 0xFF
                if (continuation and 0xC0 != 0x80) {
                    throw IllegalArgumentException(
                        "GTFS CSV bytes are not valid UTF-8: invalid continuation byte " +
                            "0x${continuation.toString(16)} at offset ${i + j}",
                    )
                }
                codePoint = (codePoint shl 6) or (continuation and 0x3F)
            }
            val minForLength = when (length) {
                2 -> 0x80
                3 -> 0x800
                else -> 0x10000
            }
            if (codePoint < minForLength || codePoint > 0x10FFFF || codePoint in 0xD800..0xDFFF) {
                throw IllegalArgumentException(
                    "GTFS CSV bytes are not valid UTF-8: invalid code point " +
                        "U+${codePoint.toString(16)} at offset $i",
                )
            }
            i += length
        }
    }
}

/**
 * Reads CSV records from decoded text without materializing the whole
 * document as records. Handles quoted fields and embedded newlines inside
 * quotes.
 */
internal class CharRecordReader(private val text: String) {

    private var index = 0

    fun nextRecord(): List<String>? {
        if (index >= text.length) return null
        val fields = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var sawAny = false
        while (index < text.length) {
            val c = text[index]
            when {
                inQuotes && c == '"' && index + 1 < text.length &&
                    text[index + 1] == '"' -> {
                    field.append('"')
                    index++
                }

                c == '"' -> inQuotes = !inQuotes

                !inQuotes && c == ',' -> {
                    fields.add(field.toString())
                    field.setLength(0)
                    sawAny = true
                }

                !inQuotes && (c == '\n') -> {
                    fields.add(field.toString())
                    index++
                    return finish(fields, sawAny)
                }

                c != '\r' -> field.append(c)
            }
            sawAny = true
            index++
        }
        if (field.isNotEmpty() || fields.isNotEmpty()) {
            fields.add(field.toString())
            return finish(fields, sawAny)
        }
        return null
    }

    private fun finish(fields: List<String>, sawAny: Boolean): List<String> =
        if (!sawAny && fields.all { it.isBlank() }) emptyList() else fields
}

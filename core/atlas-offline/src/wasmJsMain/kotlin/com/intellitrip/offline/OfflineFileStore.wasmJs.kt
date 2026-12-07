// As Above, So Below. As Within, So Without.
// The Future Dictates the Past and the Past is Always Present.
package com.intellitrip.offline

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.js.JsAny

/**
 * Thrown (surfaced via [OfflineFileStore.awaitDurableWrites]) when an
 * IndexedDB write is rejected for quota reasons. Previously committed
 * files are untouched by the failed transaction.
 */
class OfflineStoreQuotaException(message: String) : IllegalStateException(message)

/**
 * wasmJs actual for [OfflineFileStore]: a synchronous in-memory write-through
 * cache over IndexedDB.
 *
 * The common contract is synchronous and IndexedDB has no synchronous API,
 * so durability is layered honestly around the cache:
 * - Reads and writes always hit the in-memory cache first, with the exact
 *   semantics (normalization, missing-file errors) the previous stub had.
 * - Every mutating call also launches a fire-and-forget IndexedDB write of
 *   the same change, tracked for [awaitDurableWrites].
 * - [open] hydrates the cache from IndexedDB (merging under anything
 *   already written this session). Hosts must `await open()` once at
 *   bootstrap before reads that must see a previous browser session's
 *   files; sync reads before `open()` see only this session's cache.
 * - [awaitDurableWrites] resolves only after every launched write's
 *   transaction has completed (`transaction.oncomplete`, never merely
 *   `request.onsuccess`) and surfaces the first failure — quota errors as
 *   [OfflineStoreQuotaException].
 * - Payloads are stored natively as `Uint8Array` values (hex is used only
 *   as the in-memory JS transfer encoding, as in `PlatformDurable`).
 * - If IndexedDB is unavailable or open/load fails, the store degrades to
 *   memory-only with a diagnostic log instead of throwing on startup.
 *
 * Corrupt records encountered during [open] (a stored value that is not
 * binary data) are skipped and counted in the log; reads for those keys
 * then fail closed as missing files.
 */
actual class OfflineFileStore actual constructor(rootDir: String) {

    // Per-instance write-through cache. Keys are normalized path strings,
    // exactly as the previous process-wide stub keyed them.
    private val files = mutableMapOf<String, ByteArray>()
    private val dirs = mutableSetOf<String>()

    /** Injectable database name (test isolation); production default below. */
    var databaseName: String = DEFAULT_DATABASE_NAME

    /** Test seam: force the memory-only fallback without touching IndexedDB. */
    internal var forceMemoryOnly: Boolean = false

    private var opened = false
    private var durable = true
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val pendingOps = mutableListOf<Deferred<Unit>>()

    /**
     * Hydrates the cache from IndexedDB. Idempotent; safe to call once at
     * bootstrap. Never throws for unavailable/blocked IndexedDB — it logs
     * and degrades to memory-only.
     */
    suspend fun open() {
        if (opened) return
        opened = true
        if (forceMemoryOnly || !idbAvailable()) {
            durable = false
            logIdb("IndexedDB unavailable; OfflineFileStore running memory-only (not durable)")
            return
        }
        try {
            val (loadedFiles, loadedDirs) = idbLoadAll(databaseName)
            for ((key, bytes) in loadedFiles) {
                if (key !in files) files[key] = bytes
            }
            dirs.addAll(loadedDirs)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            durable = false
            logIdb("IndexedDB open/load failed (${e.message}); running memory-only (not durable)")
        }
    }

    /**
     * Awaits every write launched since the last flush. Resolves only when
     * each IndexedDB transaction has completed; throws the first failure
     * (quota as [OfflineStoreQuotaException]) after all launched writes
     * settle. Writes launched afterwards start a new flush cycle.
     */
    suspend fun awaitDurableWrites() {
        val ops = pendingOps.toList()
        pendingOps.clear()
        var firstError: Throwable? = null
        for (op in ops) {
            try {
                op.await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (firstError == null) firstError = e
            }
        }
        firstError?.let { throw it }
    }

    private fun persist(block: suspend () -> Unit) {
        if (!durable) return
        pendingOps += scope.async { block() }
    }

    actual fun ensureDir(dir: String) {
        val normalized = normalizePath(dir)
        dirs.add(normalized)
        persist { idbPut(databaseName, DIRS_STORE, normalized, null) }
    }

    actual fun exists(path: String): Boolean =
        files.containsKey(normalizePath(path)) || dirs.contains(normalizePath(path))

    actual fun readLines(path: String): List<String> = readText(path).lines()

    actual fun readText(path: String): String {
        val bytes = files[normalizePath(path)]
            ?: throw IllegalArgumentException("no such file: $path")
        return bytes.decodeToString()
    }

    actual fun readBytes(path: String): ByteArray =
        files[normalizePath(path)] ?: throw IllegalArgumentException("no such file: $path")

    actual fun readRange(path: String, offset: Long, length: Int): ByteArray {
        require(offset >= 0L) { "offset must be non-negative" }
        require(length >= 0) { "length must be non-negative" }
        val bytes = readBytes(path)
        if (offset >= bytes.size || length == 0) return ByteArray(0)
        val end = minOf(bytes.size.toLong(), offset + length.toLong()).toInt()
        return bytes.copyOfRange(offset.toInt(), end)
    }

    actual fun writeText(path: String, text: String) {
        writeBytes(path, text.encodeToByteArray())
    }

    actual fun writeLines(path: String, lines: List<String>) {
        writeText(path, lines.joinToString("\n"))
    }

    actual fun writeBytes(path: String, bytes: ByteArray) {
        val key = normalizePath(path)
        files[key] = bytes
        persist { idbPut(databaseName, FILES_STORE, key, bytes) }
    }

    actual fun copy(source: String, dest: String) {
        val bytes = files[normalizePath(source)]
            ?: throw IllegalArgumentException("no such file: $source")
        val destKey = normalizePath(dest)
        files[destKey] = bytes
        persist { idbPut(databaseName, FILES_STORE, destKey, bytes) }
    }

    actual fun move(source: String, dest: String) {
        val from = normalizePath(source)
        val to = normalizePath(dest)
        val bytes = files.remove(from) ?: throw IllegalArgumentException("no such file: $source")
        files[to] = bytes
        persist {
            idbPut(databaseName, FILES_STORE, to, bytes)
            idbDelete(databaseName, FILES_STORE, from)
        }
    }

    /** The wasm store has no browser-addressable file URI (unchanged). */
    actual fun fileUri(path: String): String? = null

    actual fun size(path: String): Long =
        (files[normalizePath(path)] ?: throw IllegalArgumentException("no such file: $path")).size.toLong()

    /**
     * Unknown on wasmJs: the browser exposes no usable-space API, and the
     * IndexedDB quota is only learned at write time (see
     * [OfflineStoreQuotaException]). Callers skip the space gate on a
     * negative value, so an install is never rejected for a number the
     * platform cannot provide.
     */
    actual fun usableSpace(path: String): Long = -1L

    actual fun deleteIfExists(path: String) {
        val key = normalizePath(path)
        files.remove(key)
        dirs.remove(key)
        persist {
            idbDelete(databaseName, FILES_STORE, key)
            idbDelete(databaseName, DIRS_STORE, key)
        }
    }

    actual fun resolvePath(parent: String, child: String): String {
        val c = child.replace('\\', '/')
        if (c.startsWith("/")) return normalizePath(c)
        return normalizePath(normalizePath(parent) + "/" + c)
    }

    actual fun fileName(path: String): String? {
        val n = normalizePath(path)
        if (n.isEmpty() || n == "/") return null
        val name = n.substringAfterLast('/')
        return if (name.isEmpty()) null else name
    }

    actual fun normalizePath(path: String): String {
        val p = path.replace('\\', '/')
        val absolute = p.startsWith("/")
        val parts = mutableListOf<String>()
        for (seg in p.split('/')) {
            when (seg) {
                "", "." -> Unit
                ".." -> if (parts.isNotEmpty() && parts.last() != "..") parts.removeAt(parts.lastIndex)
                else -> parts.add(seg)
            }
        }
        val joined = parts.joinToString("/")
        return if (absolute) "/$joined" else joined
    }

    actual fun isContained(root: String, path: String): Boolean {
        val r = normalizePath(root)
        val p = normalizePath(path)
        return p == r || p.startsWith("$r/")
    }

    private companion object {
        const val DEFAULT_DATABASE_NAME = "atlas_offline_store"
        const val FILES_STORE = "files"
        const val DIRS_STORE = "dirs"
    }
}

// ---------------------------------------------------------------------------
// IndexedDB engine (wasmJs only). Operations resolve on transaction
// completion; payloads are stored as native Uint8Array values. Kotlin
// closures are passed into the JS snippets, so no JS globals are needed
// (library bundles do not promote @JsExport callbacks to globals).
// ---------------------------------------------------------------------------

internal fun offlineIdbError(errorName: String, message: String): Throwable {
    val detail = if (message.isBlank()) errorName else "$errorName: $message"
    return if (errorName == "QuotaExceededError" || errorName == "NS_ERROR_DOM_QUOTA_REACHED") {
        OfflineStoreQuotaException("IndexedDB quota exceeded ($detail)")
    } else {
        IllegalStateException("IndexedDB operation failed ($detail)")
    }
}

private fun getArrayLength(arr: JsAny): Int = js("""arr.length""")

private fun getArrayElement(arr: JsAny, index: Int): Double = js("""arr[index]""")

private fun idbAvailable(): Boolean = js("""typeof indexedDB !== 'undefined'""")

private fun logIdb(message: String) {
    js("""console.log('[OfflineFileStore] ' + message)""")
}

private fun bytesToHex(bytes: ByteArray): String = buildString(bytes.size * 2) {
    for (b in bytes) {
        val v = b.toInt() and 0xFF
        append("0123456789abcdef"[v shr 4])
        append("0123456789abcdef"[v and 0x0F])
    }
}

@JsFun(
    """(dbName, store, key, hex, isMarker, onDone, onError) => {
        const dbp = indexedDB.open(dbName, 1);
        dbp.onupgradeneeded = () => {
            const db = dbp.result;
            if (!db.objectStoreNames.contains('files')) db.createObjectStore('files');
            if (!db.objectStoreNames.contains('dirs')) db.createObjectStore('dirs');
        };
        dbp.onblocked = () => onError('BlockedError', 'indexedDB open blocked');
        dbp.onerror = () => onError(
            String(dbp.error && dbp.error.name ? dbp.error.name : 'OpenError'),
            String(dbp.error && dbp.error.message ? dbp.error.message : 'open failed'));
        dbp.onsuccess = () => {
            const db = dbp.result;
            const tx = db.transaction(store, 'readwrite');
            const arr = Uint8Array.from(hex.match(/.{1,2}/g) || [], h => parseInt(h, 16));
            tx.objectStore(store).put(isMarker ? true : arr, key);
            tx.oncomplete = () => { db.close(); onDone(); };
            tx.onabort = tx.onerror = () => {
                const e = tx.error;
                db.close();
                onError(
                    String(e && e.name ? e.name : 'TransactionError'),
                    String(e && e.message ? e.message : 'put failed'));
            };
        };
    }"""
)
private external fun idbPutJs(
    dbName: String,
    store: String,
    key: String,
    hex: String,
    isMarker: Boolean,
    onDone: () -> Unit,
    onError: (String, String) -> Unit,
)

@JsFun(
    """(dbName, store, key, onDone, onError) => {
        const dbp = indexedDB.open(dbName, 1);
        dbp.onupgradeneeded = () => {
            const db = dbp.result;
            if (!db.objectStoreNames.contains('files')) db.createObjectStore('files');
            if (!db.objectStoreNames.contains('dirs')) db.createObjectStore('dirs');
        };
        dbp.onblocked = () => onError('BlockedError', 'indexedDB open blocked');
        dbp.onerror = () => onError(
            String(dbp.error && dbp.error.name ? dbp.error.name : 'OpenError'),
            String(dbp.error && dbp.error.message ? dbp.error.message : 'open failed'));
        dbp.onsuccess = () => {
            const db = dbp.result;
            const tx = db.transaction(store, 'readwrite');
            tx.objectStore(store).delete(key);
            tx.oncomplete = () => { db.close(); onDone(); };
            tx.onabort = tx.onerror = () => {
                const e = tx.error;
                db.close();
                onError(
                    String(e && e.name ? e.name : 'TransactionError'),
                    String(e && e.message ? e.message : 'delete failed'));
            };
        };
    }"""
)
private external fun idbDeleteJs(
    dbName: String,
    store: String,
    key: String,
    onDone: () -> Unit,
    onError: (String, String) -> Unit,
)

@JsFun(
    """(dbName, onFile, onDir, onDone, onError) => {
        const dbp = indexedDB.open(dbName, 1);
        dbp.onupgradeneeded = () => {
            const db = dbp.result;
            if (!db.objectStoreNames.contains('files')) db.createObjectStore('files');
            if (!db.objectStoreNames.contains('dirs')) db.createObjectStore('dirs');
        };
        dbp.onblocked = () => onError('BlockedError', 'indexedDB open blocked');
        dbp.onerror = () => onError(
            String(dbp.error && dbp.error.name ? dbp.error.name : 'OpenError'),
            String(dbp.error && dbp.error.message ? dbp.error.message : 'open failed'));
        dbp.onsuccess = () => {
            const db = dbp.result;
            const tx = db.transaction(['files', 'dirs'], 'readonly');
            const fileReq = tx.objectStore('files').openCursor();
            fileReq.onsuccess = () => {
                const cursor = fileReq.result;
                if (cursor) {
                    const v = cursor.value;
                    if (v instanceof Uint8Array) {
                        onFile(String(cursor.key), Array.from(v));
                    } else {
                        onFile(String(cursor.key), null);
                    }
                    cursor.continue();
                }
            };
            const dirReq = tx.objectStore('dirs').getAllKeys();
            dirReq.onsuccess = () => {
                for (const k of dirReq.result) onDir(String(k));
            };
            tx.oncomplete = () => { db.close(); onDone(); };
            tx.onabort = tx.onerror = () => {
                const e = tx.error;
                db.close();
                onError(
                    String(e && e.name ? e.name : 'TransactionError'),
                    String(e && e.message ? e.message : 'load failed'));
            };
        };
    }"""
)
private external fun idbLoadJs(
    dbName: String,
    onFile: (String, JsAny?) -> Unit,
    onDir: (String) -> Unit,
    onDone: () -> Unit,
    onError: (String, String) -> Unit,
)

@JsFun(
    """(dbName, onDone, onError) => {
        const req = indexedDB.deleteDatabase(dbName);
        req.onsuccess = () => onDone();
        req.onerror = () => onError(
            String(req.error && req.error.name ? req.error.name : 'DeleteError'),
            String(req.error && req.error.message ? req.error.message : 'deleteDatabase failed'));
        req.onblocked = () => onError('BlockedError', 'deleteDatabase blocked');
    }"""
)
private external fun idbDeleteDatabaseJs(
    dbName: String,
    onDone: () -> Unit,
    onError: (String, String) -> Unit,
)

private suspend fun idbPut(dbName: String, store: String, key: String, bytes: ByteArray?) {
    suspendCancellableCoroutine<Unit> { cont ->
        try {
            idbPutJs(
                dbName,
                store,
                key,
                bytes?.let { bytesToHex(it) } ?: "",
                bytes == null,
                onDone = { if (cont.isActive) cont.resume(Unit) },
                onError = { name, message ->
                    if (cont.isActive) cont.resumeWithException(offlineIdbError(name, message))
                },
            )
        } catch (e: Throwable) {
            if (cont.isActive) cont.resumeWithException(e)
        }
    }
}

private suspend fun idbDelete(dbName: String, store: String, key: String) {
    suspendCancellableCoroutine<Unit> { cont ->
        try {
            idbDeleteJs(
                dbName,
                store,
                key,
                onDone = { if (cont.isActive) cont.resume(Unit) },
                onError = { name, message ->
                    if (cont.isActive) cont.resumeWithException(offlineIdbError(name, message))
                },
            )
        } catch (e: Throwable) {
            if (cont.isActive) cont.resumeWithException(e)
        }
    }
}

private suspend fun idbLoadAll(dbName: String): Pair<Map<String, ByteArray>, Set<String>> {
    val files = mutableMapOf<String, ByteArray>()
    val dirs = mutableSetOf<String>()
    var corruptRecords = 0
    suspendCancellableCoroutine<Unit> { cont ->
        try {
            idbLoadJs(
                dbName,
                onFile = { key, payload ->
                    if (payload == null) {
                        corruptRecords++
                        return@idbLoadJs
                    }
                    val size = getArrayLength(payload)
                    val bytes = ByteArray(size)
                    var valid = true
                    for (i in 0 until size) {
                        val v = getArrayElement(payload, i).toInt()
                        if (v !in 0..255) {
                            valid = false
                            break
                        }
                        bytes[i] = v.toByte()
                    }
                    if (valid) {
                        files[key] = bytes
                    } else {
                        corruptRecords++
                    }
                },
                onDir = { dirs.add(it) },
                onDone = {
                    if (cont.isActive) cont.resume(Unit)
                },
                onError = { name, message ->
                    if (cont.isActive) cont.resumeWithException(offlineIdbError(name, message))
                },
            )
        } catch (e: Throwable) {
            if (cont.isActive) cont.resumeWithException(e)
        }
    }
    if (corruptRecords > 0) {
        logIdb("skipped $corruptRecords corrupt IndexedDB record(s) during load")
    }
    return files to dirs
}

/** Deletes a whole IndexedDB database (test teardown / cache reset). */
internal suspend fun deleteOfflineStoreDatabase(dbName: String) {
    suspendCancellableCoroutine<Unit> { cont ->
        try {
            idbDeleteDatabaseJs(
                dbName,
                onDone = { if (cont.isActive) cont.resume(Unit) },
                onError = { name, message ->
                    if (cont.isActive) cont.resumeWithException(offlineIdbError(name, message))
                },
            )
        } catch (e: Throwable) {
            if (cont.isActive) cont.resumeWithException(e)
        }
    }
}

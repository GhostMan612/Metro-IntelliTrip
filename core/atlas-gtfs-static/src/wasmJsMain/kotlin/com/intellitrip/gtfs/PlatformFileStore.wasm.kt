// As Above, So Below. As Within, So Without.
// The Future Dictates the Past and the Past is Always Present.
package com.intellitrip.gtfs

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
 * wasmJs actual for [PlatformFileStore]: a synchronous in-memory cache with
 * IndexedDB write-through durability (same contract shape as the JVM actual's
 * filesystem: reads/writes are immediate, durability is asynchronous).
 *
 * - [open] hydrates the cache from IndexedDB; call it once at host bootstrap
 *   before code that must see a previous browser session's files.
 * - Every mutation is mirrored to IndexedDB and tracked; [awaitDurableWrites]
 *   resolves only after each transaction's `oncomplete` (never merely
 *   `request.onsuccess`) and surfaces the first failure.
 * - Payloads are stored as native `Uint8Array` values; directories are marker
 *   records in a second store so empty directories survive a reload.
 * - Corrupt stored records are skipped fail-closed at load (reads then treat
 *   them as missing); unavailable/blocked IndexedDB degrades to memory-only
 *   with a diagnostic instead of throwing at startup.
 *
 * The common [PlatformFileStore] contract is unchanged (0.4.x-safe): [open]
 * and [awaitDurableWrites] are wasmJs-only helpers on the actual.
 */
actual class PlatformFileStore actual constructor(rootPath: String) {
    actual val rootPath: String = rootPath

    private val files = HashMap<String, ByteArray>()
    private val dirs = HashSet<String>()

    /** Injectable database name (test isolation); production default below. */
    var databaseName: String = DEFAULT_DATABASE_NAME

    /** Test seam: force the memory-only fallback without touching IndexedDB. */
    var forceMemoryOnly: Boolean = false

    private var opened = false
    private var durable = true
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val pendingOps = mutableListOf<Deferred<Unit>>()

    /** Hydrates the cache from IndexedDB. Idempotent; never throws for IDB failure. */
    suspend fun open() {
        if (opened) return
        opened = true
        if (forceMemoryOnly || !idbAvailable()) {
            durable = false
            logIdb("IndexedDB unavailable; PlatformFileStore running memory-only (not durable)")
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

    /** Awaits every launched write; throws the first failure after all settle. */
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

    actual fun resolve(relative: String): String {
        val root = rootPath.trimEnd('/')
        if (relative.isEmpty()) return root
        val rel = relative.trimStart('/')
        return if (root.isEmpty()) rel else "$root/$rel"
    }

    actual fun exists(path: String): Boolean = files.containsKey(path) || isDirectory(path)

    actual fun isDirectory(path: String): Boolean {
        if (dirs.contains(path)) return true
        val prefix = "$path/"
        return files.keys.any { it.startsWith(prefix) } || dirs.any { it.startsWith(prefix) }
    }

    actual fun createDirectories(path: String) {
        if (path.isEmpty()) return
        var current = path
        while (current.isNotEmpty()) {
            if (dirs.add(current)) {
                persist { idbPut(databaseName, DIRS_STORE, current, null) }
            }
            val slash = current.lastIndexOf('/')
            if (slash <= 0) break
            current = current.substring(0, slash)
        }
    }

    actual fun writeBytes(path: String, bytes: ByteArray) {
        val parent = path.substringBeforeLast('/', "")
        if (parent.isNotEmpty()) createDirectories(parent)
        val copy = bytes.copyOf()
        files[path] = copy
        persist { idbPut(databaseName, FILES_STORE, path, copy) }
    }

    actual fun readBytes(path: String): ByteArray =
        files[path] ?: throw IllegalStateException("missing file: $path")

    actual fun deleteIfExists(path: String) {
        val prefix = "$path/"
        val removedFiles = files.keys.filter { it == path || it.startsWith(prefix) }
        val removedDirs = dirs.filter { it == path || it.startsWith(prefix) }
        removedFiles.forEach { files.remove(it) }
        removedDirs.forEach { dirs.remove(it) }
        persist {
            removedFiles.forEach { idbDelete(databaseName, FILES_STORE, it) }
            removedDirs.forEach { idbDelete(databaseName, DIRS_STORE, it) }
        }
    }

    actual fun move(sourcePath: String, targetPath: String, atomic: Boolean) {
        val data = files.remove(sourcePath)
            ?: throw IllegalStateException("missing move source: $sourcePath")
        val parent = targetPath.substringBeforeLast('/', "")
        if (parent.isNotEmpty()) createDirectories(parent)
        files[targetPath] = data
        persist {
            idbPut(databaseName, FILES_STORE, targetPath, data)
            idbDelete(databaseName, FILES_STORE, sourcePath)
        }
    }

    actual fun listNames(path: String): List<String> {
        val prefix = "$path/"
        val children = LinkedHashSet<String>()
        dirs.forEach { if (it.startsWith(prefix)) children += it.removePrefix(prefix).substringBefore('/') }
        files.keys.forEach { if (it.startsWith(prefix)) children += it.removePrefix(prefix).substringBefore('/') }
        return children.toList()
    }

    private companion object {
        const val DEFAULT_DATABASE_NAME = "atlas_gtfs_store"
        const val FILES_STORE = "files"
        const val DIRS_STORE = "dirs"
    }
}

// ---------------------------------------------------------------------------
// IndexedDB engine (wasmJs only). Kotlin closures are passed into the JS
// snippets; operations settle on transaction completion.
// ---------------------------------------------------------------------------

internal fun gtfsIdbError(errorName: String, message: String): Throwable {
    val detail = if (message.isBlank()) errorName else "$errorName: $message"
    return if (errorName == "QuotaExceededError" || errorName == "NS_ERROR_DOM_QUOTA_REACHED") {
        IllegalStateException("IndexedDB quota exceeded ($detail)")
    } else {
        IllegalStateException("IndexedDB operation failed ($detail)")
    }
}

private fun getArrayLength(arr: JsAny): Int = js("""arr.length""")

private fun getArrayElement(arr: JsAny, index: Int): Double = js("""arr[index]""")

private fun idbAvailable(): Boolean = js("""typeof indexedDB !== 'undefined'""")

private fun logIdb(message: String) {
    js("""console.log('[PlatformFileStore] ' + message)""")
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
                    if (cont.isActive) cont.resumeWithException(gtfsIdbError(name, message))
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
                    if (cont.isActive) cont.resumeWithException(gtfsIdbError(name, message))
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
                    if (valid) files[key] = bytes else corruptRecords++
                },
                onDir = { dirs.add(it) },
                onDone = { if (cont.isActive) cont.resume(Unit) },
                onError = { name, message ->
                    if (cont.isActive) cont.resumeWithException(gtfsIdbError(name, message))
                },
            )
        } catch (e: Throwable) {
            if (cont.isActive) cont.resumeWithException(e)
        }
    }
    if (corruptRecords > 0) logIdb("skipped $corruptRecords corrupt IndexedDB record(s) during load")
    return files to dirs
}

/** Deletes a whole IndexedDB database (test teardown / cache reset). */
internal suspend fun deletePlatformStoreDatabase(dbName: String) {
    suspendCancellableCoroutine<Unit> { cont ->
        try {
            idbDeleteDatabaseJs(
                dbName,
                onDone = { if (cont.isActive) cont.resume(Unit) },
                onError = { name, message ->
                    if (cont.isActive) cont.resumeWithException(gtfsIdbError(name, message))
                },
            )
        } catch (e: Throwable) {
            if (cont.isActive) cont.resumeWithException(e)
        }
    }
}

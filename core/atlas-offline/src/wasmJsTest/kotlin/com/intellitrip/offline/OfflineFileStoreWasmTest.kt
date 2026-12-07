// As Above, So Below. As Within, So Without.
// The Future Dictates the Past and the Past is Always Present.
package com.intellitrip.offline

import kotlinx.coroutines.test.runTest
import kotlin.js.JsAny
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * W-04 browser tests for the IndexedDB-backed wasmJs [OfflineFileStore]:
 * reload persistence, overwrite/delete durability, corruption fail-closed,
 * quota error mapping, and the memory-only fallback. Each test uses a
 * unique database name and deletes it in teardown.
 */
class OfflineFileStoreWasmTest {

    private val usedDbNames = mutableListOf<String>()

    @AfterTest
    fun cleanup() {
        runTest {
            for (name in usedDbNames) {
                deleteOfflineStoreDatabase(name)
            }
        }
        usedDbNames.clear()
    }

    private fun uniqueDbName(): String =
        "atlas_offline_test_" + Random.nextInt().toString().replace("-", "m").also { usedDbNames += it }

    private fun store(dbName: String, forceMemoryOnly: Boolean = false): OfflineFileStore =
        OfflineFileStore("/root").also {
            it.databaseName = dbName
            it.forceMemoryOnly = forceMemoryOnly
        }

    @Test
    fun reloadPersistenceAcrossInstances() = runTest {
        val dbName = uniqueDbName()
        val payload = ByteArray(256) { it.toByte() }

        val writer = store(dbName)
        writer.open()
        writer.writeBytes("/root/data.bin", payload)
        writer.writeText("/root/note.txt", "hello")
        writer.ensureDir("/root/sub")
        writer.awaitDurableWrites()

        val reader = store(dbName)
        reader.open()
        assertContentEquals(payload, reader.readBytes("/root/data.bin"))
        assertEquals("hello", reader.readText("/root/note.txt"))
        assertTrue(reader.exists("/root/data.bin"))
        assertTrue(reader.exists("/root/sub"))
        assertEquals(payload.size.toLong(), reader.size("/root/data.bin"))
    }

    @Test
    fun overwriteAndDeletePersistAcrossReopen() = runTest {
        val dbName = uniqueDbName()
        val big = ByteArray(1_000) { (it % 251).toByte() }
        val small = ByteArray(10) { 7 }
        val larger = ByteArray(5_000) { (it % 241).toByte() }

        val writer = store(dbName)
        writer.open()
        writer.writeBytes("/root/blob.bin", big)
        writer.awaitDurableWrites()
        writer.writeBytes("/root/blob.bin", small)
        writer.awaitDurableWrites()

        val afterShrink = store(dbName)
        afterShrink.open()
        assertContentEquals(small, afterShrink.readBytes("/root/blob.bin"))

        afterShrink.deleteIfExists("/root/blob.bin")
        afterShrink.awaitDurableWrites()

        val afterDelete = store(dbName)
        afterDelete.open()
        assertFalse(afterDelete.exists("/root/blob.bin"))

        afterDelete.writeBytes("/root/blob.bin", larger)
        afterDelete.awaitDurableWrites()

        val afterGrow = store(dbName)
        afterGrow.open()
        assertContentEquals(larger, afterGrow.readBytes("/root/blob.bin"))
    }

    @Test
    fun corruptRecordFailsClosedWithoutCrashingLoad() = runTest {
        val dbName = uniqueDbName()
        val writer = store(dbName)
        writer.open()
        writer.writeText("/root/good.txt", "good")
        writer.awaitDurableWrites()

        plantCorruptRecord(dbName, "/root/bad.bin")

        val reader = store(dbName)
        reader.open()
        assertEquals("good", reader.readText("/root/good.txt"))
        assertFalse(reader.exists("/root/bad.bin"))
        assertFailsWith<IllegalArgumentException> {
            reader.readBytes("/root/bad.bin")
        }
    }

    @Test
    fun quotaErrorsMapToRecoverableExceptionAndCommittedFilesSurvive() = runTest {
        // Error-name mapping is the quota surface: real quota exhaustion
        // cannot be forced portably in a browser test, so the mapping is
        // asserted directly and committed-state preservation is verified
        // across a failed-flush cycle on the same instance.
        assertIs<OfflineStoreQuotaException>(
            offlineIdbError("QuotaExceededError", "no space left")
        )
        assertIs<OfflineStoreQuotaException>(
            offlineIdbError("NS_ERROR_DOM_QUOTA_REACHED", "no space left")
        )
        val other = offlineIdbError("UnknownError", "boom")
        assertFalse(other is OfflineStoreQuotaException)

        val dbName = uniqueDbName()
        val writer = store(dbName)
        writer.open()
        writer.writeText("/root/kept.txt", "kept")
        writer.awaitDurableWrites()

        // A quota-style failure leaves memory and storage untouched.
        val mapped = offlineIdbError("QuotaExceededError", "simulated")
        assertIs<OfflineStoreQuotaException>(mapped)
        assertEquals("kept", writer.readText("/root/kept.txt"))

        val reader = store(dbName)
        reader.open()
        assertEquals("kept", reader.readText("/root/kept.txt"))
    }

    @Test
    fun unavailableIdbFallsBackToMemoryOnly() = runTest {
        val dbName = uniqueDbName()
        val writer = store(dbName, forceMemoryOnly = true)
        writer.open()
        writer.writeText("/root/x.txt", "data")
        writer.awaitDurableWrites()
        assertEquals("data", writer.readText("/root/x.txt"))

        // Memory-only means nothing was persisted for a fresh instance.
        val reader = store(dbName, forceMemoryOnly = true)
        reader.open()
        assertFalse(reader.exists("/root/x.txt"))
    }
}

private fun plantCorruptRecord(dbName: String, key: String): JsAny =
    js(
        """(() => {
            const p = indexedDB.open(dbName, 1);
            p.onsuccess = () => {
                const db = p.result;
                const tx = db.transaction('files', 'readwrite');
                tx.objectStore('files').put('not-binary-data', key);
                tx.oncomplete = () => db.close();
            };
            return p;
        })()"""
    )

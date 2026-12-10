// As Above, So Below. As Within, So Without.
// The Future Dictates the Past and the Past is Always Present.
package com.intellitrip.gtfs

import kotlinx.coroutines.test.runTest
import kotlin.js.JsAny
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * W-04 browser tests for the IndexedDB-backed wasmJs [PlatformFileStore]:
 * reload persistence, overwrite/delete durability, corruption fail-closed,
 * quota error mapping, and the memory-only fallback. Unique DB per test,
 * deleted in teardown.
 */
class PlatformFileStoreWasmTest {

    private val usedDbNames = mutableListOf<String>()

    @AfterTest
    fun cleanup() {
        runTest {
            for (name in usedDbNames) deletePlatformStoreDatabase(name)
        }
        usedDbNames.clear()
    }

    private fun uniqueDbName(): String =
        "atlas_gtfs_test_" + Random.nextInt().toString().replace("-", "m").also { usedDbNames += it }

    private fun store(dbName: String, forceMemoryOnly: Boolean = false): PlatformFileStore =
        PlatformFileStore("/gtfs").also {
            it.databaseName = dbName
            it.forceMemoryOnly = forceMemoryOnly
        }

    @Test
    fun reloadPersistenceAcrossInstances() = runTest {
        val dbName = uniqueDbName()
        val payload = ByteArray(512) { (it * 7 % 256).toByte() }

        val writer = store(dbName)
        writer.open()
        writer.createDirectories("/gtfs/snap")
        writer.writeBytes("/gtfs/snap/gtfs.zip", payload)
        writer.writeBytes("/gtfs/snap/stop-times.dat", "index".encodeToByteArray())
        writer.awaitDurableWrites()

        val reader = store(dbName)
        reader.open()
        assertContentEquals(payload, reader.readBytes("/gtfs/snap/gtfs.zip"))
        assertEquals("index", reader.readBytes("/gtfs/snap/stop-times.dat").decodeToString())
        assertTrue(reader.exists("/gtfs/snap/gtfs.zip"))
        assertTrue(reader.isDirectory("/gtfs/snap"))
        assertEquals(listOf("snap"), reader.listNames("/gtfs"))
    }

    @Test
    fun overwriteAndDeletePersistAcrossReopen() = runTest {
        val dbName = uniqueDbName()
        val big = ByteArray(2_000) { (it % 251).toByte() }
        val small = ByteArray(8) { 3 }
        val larger = ByteArray(9_000) { (it % 241).toByte() }

        val writer = store(dbName)
        writer.open()
        writer.writeBytes("/gtfs/a.bin", big)
        writer.awaitDurableWrites()
        writer.writeBytes("/gtfs/a.bin", small)
        writer.awaitDurableWrites()

        val afterShrink = store(dbName)
        afterShrink.open()
        assertContentEquals(small, afterShrink.readBytes("/gtfs/a.bin"))

        afterShrink.writeBytes("/gtfs/a.bin", larger)
        afterShrink.awaitDurableWrites()
        val afterGrow = store(dbName)
        afterGrow.open()
        assertContentEquals(larger, afterGrow.readBytes("/gtfs/a.bin"))

        afterGrow.deleteIfExists("/gtfs")
        afterGrow.awaitDurableWrites()
        val afterDelete = store(dbName)
        afterDelete.open()
        assertFalse(afterDelete.exists("/gtfs/a.bin"))
        assertFalse(afterDelete.isDirectory("/gtfs"))
    }

    @Test
    fun movePersistsAcrossReopen() = runTest {
        val dbName = uniqueDbName()
        val bytes = "generation-2".encodeToByteArray()
        val writer = store(dbName)
        writer.open()
        writer.writeBytes("/gtfs/staging/feed.zip", bytes)
        writer.move("/gtfs/staging/feed.zip", "/gtfs/active/feed.zip", atomic = true)
        writer.awaitDurableWrites()

        val reader = store(dbName)
        reader.open()
        assertContentEquals(bytes, reader.readBytes("/gtfs/active/feed.zip"))
        assertFalse(reader.exists("/gtfs/staging/feed.zip"))
    }

    @Test
    fun corruptRecordFailsClosedWithoutCrashingLoad() = runTest {
        val dbName = uniqueDbName()
        val writer = store(dbName)
        writer.open()
        writer.writeBytes("/gtfs/good.txt", "good".encodeToByteArray())
        writer.awaitDurableWrites()

        plantCorruptRecord(dbName, "/gtfs/bad.bin")

        val reader = store(dbName)
        reader.open()
        assertEquals("good", reader.readBytes("/gtfs/good.txt").decodeToString())
        assertFalse(reader.exists("/gtfs/bad.bin"))
        assertFailsWith<IllegalStateException> { reader.readBytes("/gtfs/bad.bin") }
    }

    @Test
    fun quotaErrorsMapToRecoverableException() = runTest {
        // Real quota exhaustion cannot be forced portably in a browser test;
        // the error-name mapping is asserted directly and committed files are
        // verified intact around it.
        assertTrue(gtfsIdbError("QuotaExceededError", "no space") is IllegalStateException)
        assertTrue(gtfsIdbError("NS_ERROR_DOM_QUOTA_REACHED", "no space").message!!.contains("quota"))

        val dbName = uniqueDbName()
        val writer = store(dbName)
        writer.open()
        writer.writeBytes("/gtfs/kept.txt", "kept".encodeToByteArray())
        writer.awaitDurableWrites()

        val reader = store(dbName)
        reader.open()
        assertEquals("kept", reader.readBytes("/gtfs/kept.txt").decodeToString())
    }

    @Test
    fun unavailableIdbFallsBackToMemoryOnly() = runTest {
        val dbName = uniqueDbName()
        val writer = store(dbName, forceMemoryOnly = true)
        writer.open()
        writer.writeBytes("/gtfs/x.txt", "data".encodeToByteArray())
        writer.awaitDurableWrites()
        assertEquals("data", writer.readBytes("/gtfs/x.txt").decodeToString())

        val reader = store(dbName, forceMemoryOnly = true)
        reader.open()
        assertFalse(reader.exists("/gtfs/x.txt"))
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

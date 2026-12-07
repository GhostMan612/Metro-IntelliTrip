// As Above, So Below. As Within, So Without.
// The Future Dictates the Past and the Past is Always Present.
package com.intellitrip.webspike

import kotlinx.coroutines.test.runTest
import kotlin.js.JsAny
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * W-09 host-bootstrap durability proof in real Chrome: the production
 * host's offline-store bootstrap (`open()` hydration +
 * `awaitDurableWrites()`) persists across a fresh instance against the
 * same IndexedDB database — the reload leg of the browser lifecycle.
 * Each test uses a unique database name and deletes it in teardown.
 */
class WebHostBootstrapWasmTest {

    @Test
    fun hostBootstrapPersistsManifestAndRehydratesAfterReload() = runTest {
        val dbName = uniqueDbName()
        try {
            val store = bootstrapOfflineStore(dbName)
            persistOfflineManifest(store, "stops=3")
            assertEquals("stops=3", store.readText("feed/manifest.txt"))

            val reopened = bootstrapOfflineStore(dbName)
            assertEquals("stops=3", reopened.readText("feed/manifest.txt"))
            assertTrue(reopened.exists("feed/manifest.txt"))
        } finally {
            deleteTestDatabase(dbName)
        }
    }

    private fun uniqueDbName(): String =
        "atlas_host_test_" + Random.nextInt().toString().replace("-", "m")
}

private fun deleteTestDatabase(dbName: String): JsAny =
    js("indexedDB.deleteDatabase(dbName)")

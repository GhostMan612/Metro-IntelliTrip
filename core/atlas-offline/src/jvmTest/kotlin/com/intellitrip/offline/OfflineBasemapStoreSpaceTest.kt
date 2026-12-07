package com.intellitrip.offline

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Pre-flight free-space check in [OfflineBasemapStore.install], computed as
 * a DELTA (new archive + style minus the replaced generation's pair).
 *
 * The usable-space probe is injected so tests can stage a nearly-full
 * device without filling a real disk; the production probe is the file
 * store's own `usableSpace`, which on JVM reads the filesystem and on
 * wasmJs reports unknown (-1, check skipped).
 */
class OfflineBasemapStoreSpaceTest {

    private fun store(
        usableSpaceBytes: (String) -> Long = { Long.MAX_VALUE },
    ): OfflineBasemapStore =
        OfflineBasemapStore(
            Files.createTempDirectory("basemap-space").toString(),
            usableSpaceBytes = usableSpaceBytes,
        )

    private fun staged(size: Int = 4096) =
        PmtilesFixture.write(Files.createTempFile("stage", ".pmtiles"), PmtilesFixture.bytes(size))

    private val style = PmtilesFixture.style()
    private val styleBytes = style.encodeToByteArray().size.toLong()

    @Test
    fun freshInstallIsRejectedWhenFreeSpaceIsBelowTheNeed() {
        val store = store(usableSpaceBytes = { 1_000L })

        val rejected = store.install("metro", "Twin Cities", staged().toString(), style)

        assertTrue(rejected is InstallResult.Rejected, "install succeeded on a full disk: $rejected")
        assertTrue(rejected.reason.contains("not enough free space"), rejected.reason)
        assertTrue(!store.hasPackage(), "a rejected install left a package behind")
    }

    @Test
    fun replacementIsJudgedOnTheDeltaNotTheGrossSize() {
        val store = store()
        val first = store.install("metro", "First", staged(4096).toString(), style)
        assertTrue(first is InstallResult.Installed)

        // Replacing 4096 bytes (+ style) with 8192 bytes (+ style) needs
        // only the 4096-byte delta. A gross-size check would demand 8192.
        val tight = OfflineBasemapStore(store.rootForTest(), usableSpaceBytes = { 4096L })
        val second = tight.install("metro", "Second", staged(8192).toString(), style)
        assertTrue(second is InstallResult.Installed, "delta-sized space was refused: $second")
        assertEquals(8192L, tight.packages().single().sizeBytes)
    }

    @Test
    fun replacementIsRejectedWhenFreeSpaceIsBelowTheDelta() {
        val store = store()
        val first = store.install("metro", "First", staged(4096).toString(), style)
        assertTrue(first is InstallResult.Installed)

        // One byte short of the 4096-byte delta: must refuse, and the old
        // generation must stay installed and usable.
        val tight = OfflineBasemapStore(store.rootForTest(), usableSpaceBytes = { 4095L })
        val rejected = tight.install("metro", "Second", staged(8192).toString(), style)
        assertTrue(rejected is InstallResult.Rejected, "install succeeded below the delta: $rejected")
        assertTrue(rejected.reason.contains("not enough free space"), rejected.reason)
        assertTrue(
            rejected.reason.contains("${4096L + styleBytes} bytes are freed by replacing"),
            "rejection must name the replaced bytes: ${rejected.reason}",
        )
        assertEquals(listOf("First"), tight.packages().map { it.displayName })
    }

    @Test
    fun smallerReplacementNeedsNoFreeSpace() {
        val store = store()
        val first = store.install("metro", "First", staged(8192).toString(), style)
        assertTrue(first is InstallResult.Installed)

        // Shrinking frees space; even a zero-byte disk must accept it.
        val full = OfflineBasemapStore(store.rootForTest(), usableSpaceBytes = { 0L })
        val second = full.install("metro", "Second", staged(4096).toString(), style)
        assertTrue(second is InstallResult.Installed, "shrinking install was refused: $second")
    }

    @Test
    fun unknownFreeSpaceSkipsTheCheckInsteadOfFailing() {
        val store = store(usableSpaceBytes = { -1L })

        val installed = store.install("metro", "Twin Cities", staged().toString(), style)
        assertTrue(installed is InstallResult.Installed, "unknown space must not block install: $installed")
    }

    @Test
    fun realFileStoreReportsPositiveUsableSpace() {
        val root = Files.createTempDirectory("basemap-space-probe").toString()
        val usable = OfflineFileStore(root).usableSpace(root)
        assertTrue(usable > 0L, "JVM usable-space probe returned $usable")
    }

    @Test
    fun rejectionNamesTheBytesNeededAndFree() {
        val store = store(usableSpaceBytes = { 1_000L })
        val rejected = store.install("metro", "Twin Cities", staged().toString(), style)
            as InstallResult.Rejected
        // 4096-byte archive + style bytes, nothing replaced.
        assertTrue(
            rejected.reason.contains("${4096L + styleBytes} more bytes"),
            "needed bytes missing from: ${rejected.reason}",
        )
        assertTrue(rejected.reason.contains("1000 bytes are free"), rejected.reason)
    }
}

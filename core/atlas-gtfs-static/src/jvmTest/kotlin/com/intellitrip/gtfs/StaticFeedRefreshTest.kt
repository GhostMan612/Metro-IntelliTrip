package com.intellitrip.gtfs

import com.intellitrip.domain.FeedId
import com.intellitrip.domain.FeedMetadata
import com.intellitrip.domain.StopKey
import com.intellitrip.domain.TripKey
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith
import kotlinx.coroutines.runBlocking

class StaticFeedRefreshTest {

    private val feedId = FeedId("metro-transit-regional")
    private val zip = GtfsFixtures.zipOf(GtfsFixtures.minimalFeed)

    private fun storeAt(root: Path) = StaticFeedSnapshotStore(PlatformFileStore(root.toString()))

    private fun acquirer(transport: GtfsFeedAcquirer.HttpTransport) =
        GtfsFeedAcquirer(transport = transport)

    @Test
    fun refreshActivatesValidatedSnapshot() {
        val root = createTempDirectory("gtfs-store")
        val transport = GtfsFeedAcquirer.HttpTransport { GtfsFeedAcquirer.HttpResponse(200, zip, mapOf("ETag" to "v1")) }
        val refresher = StaticFeedRefresher(
            feedId = feedId,
            sourceUrl = "https://svc.metrotransit.org/mtgtfs/gtfs.zip",
            acquirer = acquirer(transport),
            store = storeAt(root),
            clock = { Instant.parse("2026-10-07T00:00:00Z") },
        )

        val outcome = runBlocking { refresher.refresh() }
        assertIs<RefreshOutcome.Activated>(outcome)
        val store = storeAt(root)
        assertEquals(feedId, store.activeSnapshot(feedId)?.metadata?.feedId)
        assertTrue(zip.contentEquals(store.readPayload(feedId)))
    }

    @Test
    fun notModifiedWithoutSnapshotIsRejected() {
        val root = createTempDirectory("gtfs-store")
        val transport = GtfsFeedAcquirer.HttpTransport { GtfsFeedAcquirer.HttpResponse(304, ByteArray(0), emptyMap()) }
        val outcome = runBlocking {
            StaticFeedRefresher(
                feedId,
                "https://svc.metrotransit.org/mtgtfs/gtfs.zip",
                acquirer(transport),
                storeAt(root),
            ).refresh()
        }
        assertIs<RefreshOutcome.Rejected>(outcome)
        assertNull(storeAt(root).activeSnapshot(feedId))
    }

    @Test
    fun conditionalRefreshReturnsNotModifiedWhenASnapshotExists() {
        val root = createTempDirectory("gtfs-store")
        val store = storeAt(root)
        store.activate(
            feedId,
            zip,
            FeedMetadata(feedId, null, null, null, "v", "h", Instant.DISTANT_PAST, null, null, "src"),
        )
        val transport = GtfsFeedAcquirer.HttpTransport { GtfsFeedAcquirer.HttpResponse(304, ByteArray(0), emptyMap()) }
        val outcome = runBlocking {
            StaticFeedRefresher(feedId, "https://example/gtfs.zip", acquirer(transport), store).refresh()
        }
        assertIs<RefreshOutcome.NotModified>(outcome)
        assertEquals("h", store.activeSnapshot(feedId)?.metadata?.hash)
    }

    @Test
    fun refreshDerivesValidityFromTheNewPayloadInsteadOfInheritingTheOldFeed() {
        val root = createTempDirectory("gtfs-store")
        val store = storeAt(root)
        store.activate(
            feedId,
            zip,
            FeedMetadata(
                feedId = feedId,
                publisherName = null,
                publisherUrl = null,
                lang = null,
                version = "old-version",
                hash = "oldhash",
                fetchedAt = Instant.parse("2020-01-01T00:00:00Z"),
                validFrom = LocalDate(2020, 1, 1),
                validTo = LocalDate(2020, 12, 31),
                sourceUrl = "https://old.example/gtfs.zip",
            ),
        )
        val transport = GtfsFeedAcquirer.HttpTransport {
            GtfsFeedAcquirer.HttpResponse(
                200,
                zip,
                mapOf("ETag" to "\"new-etag\""),
            )
        }
        val outcome = runBlocking {
            StaticFeedRefresher(feedId, "https://example/gtfs.zip", acquirer(transport), store).refresh()
        }
        val activated = assertIs<RefreshOutcome.Activated>(outcome)
        assertEquals(null, activated.feed.metadata.version)
        assertEquals(LocalDate(2026, 1, 1), activated.feed.metadata.validFrom)
        assertEquals(LocalDate(2026, 12, 31), activated.feed.metadata.validTo)
        val active = store.activeSnapshot(feedId)!!.metadata
        assertEquals(LocalDate(2026, 1, 1), active.validFrom)
        assertEquals(LocalDate(2026, 12, 31), active.validTo)
    }

    @Test
    fun invalidPayloadDoesNotReplaceActiveSnapshot() {
        val root = createTempDirectory("gtfs-store")
        val store = storeAt(root)
        val metadata = FeedMetadata(feedId, null, null, null, "old", "oldhash", Instant.DISTANT_PAST, null, null, "src")
        store.activate(feedId, zip, metadata)

        val transport = GtfsFeedAcquirer.HttpTransport { GtfsFeedAcquirer.HttpResponse(200, "not-a-zip".toByteArray(), emptyMap()) }
        val outcome = runBlocking { StaticFeedRefresher(feedId, "https://example/gtfs.zip", acquirer(transport), store).refresh() }
        assertIs<RefreshOutcome.Rejected>(outcome)
        assertEquals("oldhash", store.activeSnapshot(feedId)?.metadata?.hash)
    }

    @Test
    fun conditionalHeadersAreSentWhenSnapshotExists() {
        val root = createTempDirectory("gtfs-store")
        val store = storeAt(root)
        val metadata = FeedMetadata(feedId, null, null, null, "v", "h", Instant.DISTANT_PAST, null, null, "src")
        store.activate(feedId, zip, metadata)

        var seen: GtfsFeedAcquirer.HttpRequest? = null
        val transport = GtfsFeedAcquirer.HttpTransport { request ->
            seen = request
            GtfsFeedAcquirer.HttpResponse(304, ByteArray(0), emptyMap())
        }
        runBlocking { StaticFeedRefresher(feedId, "https://example/gtfs.zip", acquirer(transport), store).refresh() }
        assertTrue(seen != null)
    }

    @Test
    fun snapshotStoreRoundTripsMetadata() {
        val root = createTempDirectory("gtfs-store")
        val store = storeAt(root)
        val metadata = FeedMetadata(
            feedId = feedId,
            publisherName = null,
            publisherUrl = null,
            lang = null,
            version = "42",
            hash = "abc",
            fetchedAt = Instant.parse("2026-10-07T00:00:00Z"),
            validFrom = LocalDate(2026, 1, 1),
            validTo = LocalDate(2026, 12, 31),
            sourceUrl = "https://example/gtfs.zip",
        )
        store.activate(feedId, zip, metadata)
        val read = store.activeSnapshot(feedId)!!.metadata
        assertEquals("42", read.version)
        assertEquals("abc", read.hash)
        assertEquals(metadata.validFrom, read.validFrom)
        assertEquals(metadata.sourceUrl, read.sourceUrl)
        assertTrue(Files.exists(root))
    }

    @Test
    fun hostileFeedIdsCannotEscapeSnapshotStorageRoot() {
        val root = createTempDirectory("gtfs-containment")
        val store = storeAt(root)
        val hostile = listOf("../escape", "..", ".", "nested/escape", "..\\escape", "bad\u0000name")
        hostile.forEach { value ->
            val id = FeedId(value)
            assertFailsWith<IllegalArgumentException>("accepted unsafe feed id: $value") {
                store.recordValidators(id, FeedValidators(etag = "attacker"))
            }
            assertFailsWith<IllegalArgumentException>("read escaped root: $value") {
                store.activeSnapshot(id)
            }
        }
        // A normal feed remains fully usable and receives its validators.
        store.recordValidators(feedId, FeedValidators(etag = "safe"))
        assertEquals("safe", store.validators(feedId).etag)
        assertFalse(Files.exists(root.parent.resolve("escape").resolve("validators.properties")))
    }

    @Test
    fun missingStopTimeIndexIsRebuiltFromTheStoredArchive() {
        val root = createTempDirectory("gtfs-store")
        val store = storeAt(root)
        val metadata = FeedMetadata(feedId, null, null, null, "v", "h", Instant.DISTANT_PAST, null, null, "src")
        store.activate(feedId, zip, metadata)
        // Activation here did not use a stop-time sink, so no index exists.
        assertNull(store.stopTimeReader(feedId))
        assertFalse(store.hasCurrentStopTimeIndex(feedId))

        assertTrue(store.reindexStopTimes(feedId))
        assertTrue(store.hasCurrentStopTimeIndex(feedId))

        val reader = store.stopTimeReader(feedId)!!
        assertTrue(reader.isCurrentFormat)
        val rows = reader.stopTimesFor(TripKey(feedId, "1001")) { id -> StopKey(feedId, id) }
        assertEquals(listOf(1, 2), rows.map { it.stopSequence })
        assertEquals(listOf("34", "39"), rows.map { it.stopKey.stopId })
    }

    @Test
    fun v3StopTimeIndexIsUpgradedInPlaceWithoutReparsingArchive() {
        val root = createTempDirectory("gtfs-v3-upgrade")
        val store = storeAt(root)
        val metadata = FeedMetadata(feedId, null, null, null, "v", "h", Instant.DISTANT_PAST, null, null, "src")
        // Build genuine STIDX004 data/index from minimalFeed, then rewrite index as legacy STIDX003.
        store.activate(feedId, zip, metadata)
        assertTrue(store.reindexStopTimes(feedId))
        val snapshotDir = Path.of(store.activeSnapshot(feedId)!!.snapshotDir)
        val pointerLines = Files.readAllLines(snapshotDir.resolve("stop-times.current")).filter { it.isNotBlank() }
        val v4Bytes = Files.readAllBytes(snapshotDir.resolve(pointerLines[1]))
        val cursor = ByteArrayCursor(v4Bytes, StopTimeIndexWriter.INDEX_MAGIC.size)
        val dataLength = cursor.readLong()
        val tripCount = cursor.readInt()
        val totalRows = cursor.readLong()
        val tripNames = ArrayList<ByteArray>(tripCount)
        val v3 = GrowableBytes()
        v3.writeBytes(StopTimeIndexWriter.INDEX_MAGIC_V3)
        v3.writeLong(dataLength)
        v3.writeInt(tripCount)
        v3.writeLong(totalRows)
        repeat(tripCount) {
            val nameLen = cursor.readShort()
            val nameBytes = cursor.readBytes(nameLen)
            tripNames += nameBytes
            val segCount = cursor.readInt()
            v3.writeShort(nameLen)
            v3.writeBytes(nameBytes)
            v3.writeInt(segCount)
            repeat(segCount) {
                v3.writeLong(cursor.readLong())
                v3.writeInt(cursor.readInt())
            }
        }
        val stopCount = cursor.readInt()
        v3.writeInt(stopCount)
        repeat(stopCount) {
            val stopLen = cursor.readShort()
            val stopBytes = cursor.readBytes(stopLen)
            val tripsInStop = cursor.readInt()
            v3.writeShort(stopLen)
            v3.writeBytes(stopBytes)
            v3.writeInt(tripsInStop)
            repeat(tripsInStop) {
                val nameBytes = tripNames[cursor.readInt()]
                v3.writeShort(nameBytes.size)
                v3.writeBytes(nameBytes)
            }
        }
        Files.write(snapshotDir.resolve(pointerLines[1]), v3.toByteArray())
        // Replace gtfs.zip with invalid bytes: proves reindexStopTimes does not touch the ZIP for STIDX003.
        Files.write(snapshotDir.resolve("gtfs.zip"), "not-parsed".toByteArray())

        val freshStore = storeAt(root)
        assertFalse(freshStore.hasCurrentStopTimeIndex(feedId))
        assertTrue(freshStore.reindexStopTimes(feedId))
        assertTrue(freshStore.hasCurrentStopTimeIndex(feedId))

        val reader = freshStore.stopTimeReader(feedId)!!
        assertTrue(reader.isCurrentFormat)
        assertEquals(setOf(TripKey(feedId, "1001")), reader.tripsServing(StopKey(feedId, "34")))
        val rows = reader.stopTimesFor(TripKey(feedId, "1001")) { id -> StopKey(feedId, id) }
        assertEquals(listOf(1, 2), rows.map { it.stopSequence })
        assertEquals(listOf("34", "39"), rows.map { it.stopKey.stopId })
    }

    @Test
    fun mismatchedV3DataLengthFallsBackToArchiveReparse() {
        val root = createTempDirectory("gtfs-v3-mismatch")
        val store = storeAt(root)
        val metadata = FeedMetadata(feedId, null, null, null, "v", "h", Instant.DISTANT_PAST, null, null, "src")
        store.activate(feedId, zip, metadata)
        assertTrue(store.reindexStopTimes(feedId))
        val snapshotDir = Path.of(store.activeSnapshot(feedId)!!.snapshotDir)
        val pointerLines = Files.readAllLines(snapshotDir.resolve("stop-times.current")).filter { it.isNotBlank() }
        val idxPath = snapshotDir.resolve(pointerLines[1])
        val v4Bytes = Files.readAllBytes(idxPath)
        // Corrupt magic to STIDX003 AND alter data length inside bytes [8..15] so transcode refuses .dat.
        val badV3 = v4Bytes.copyOf()
        "STIDX003".encodeToByteArray().copyInto(badV3, 0)
        badV3[15] = (badV3[15].toInt() xor 0x01).toByte()
        Files.write(idxPath, badV3)

        val freshStore = storeAt(root)
        assertFalse(freshStore.hasCurrentStopTimeIndex(feedId))
        assertTrue(freshStore.reindexStopTimes(feedId))
        assertTrue(freshStore.hasCurrentStopTimeIndex(feedId))
        val reader = freshStore.stopTimeReader(feedId)!!
        assertTrue(reader.isCurrentFormat)
        assertEquals(listOf("34", "39"), reader.stopTimesFor(TripKey(feedId, "1001")) { id -> StopKey(feedId, id) }.map { it.stopKey.stopId })
    }

    private fun refresherFor(payload: ByteArray, store: StaticFeedSnapshotStore, clock: Instant) =
        StaticFeedRefresher(
            feedId = feedId,
            sourceUrl = "https://example/gtfs.zip",
            acquirer = acquirer(GtfsFeedAcquirer.HttpTransport {
                GtfsFeedAcquirer.HttpResponse(200, payload, mapOf("ETag" to "v-next"))
            }),
            store = store,
            clock = { clock },
        )

    /** Minimal feed whose calendar and feed_info windows both ended in 2025. */
    private fun expiredFeedFiles(): Map<String, String> =
        GtfsFixtures.minimalFeed.toMutableMap().apply {
            this["calendar.txt"] = """
                service_id,monday,tuesday,wednesday,thursday,friday,saturday,sunday,start_date,end_date
                S1,1,1,1,1,1,0,0,20250101,20251231
            """.trimIndent() + "\n"
            this["calendar_dates.txt"] = """
                service_id,date,exception_type
                S1,20250704,2
            """.trimIndent() + "\n"
            this["feed_info.txt"] = """
                feed_publisher_name,feed_lang,feed_start_date,feed_end_date,feed_version
                Metro Transit,en,20250101,20251231,1
            """.trimIndent() + "\n"
        }

    @Test
    fun emptyTablesFeedIsRejectedAndPreviousSnapshotStaysActive() {
        val root = createTempDirectory("gtfs-store")
        val store = storeAt(root)
        val now = Instant.parse("2026-10-07T00:00:00Z")
        assertIs<RefreshOutcome.Activated>(runBlocking { refresherFor(zip, store, now).refresh() })
        val activeHash = store.activeSnapshot(feedId)?.metadata?.hash

        // Well-formed but content-free: every required table is header-only.
        val emptyFeed = GtfsFixtures.minimalFeed.toMutableMap().apply {
            this["routes.txt"] = "route_id,agency_id,route_short_name,route_long_name,route_type\n"
            this["stops.txt"] = "stop_id,stop_name,stop_lat,stop_lon\n"
            this["trips.txt"] = "route_id,service_id,trip_id,trip_headsign,direction_id,shape_id\n"
            this["stop_times.txt"] = "trip_id,arrival_time,departure_time,stop_id,stop_sequence\n"
        }
        val outcome = runBlocking { refresherFor(GtfsFixtures.zipOf(emptyFeed), store, now).refresh() }
        val rejected = assertIs<RefreshOutcome.Rejected>(outcome)
        assertTrue(rejected.reason.contains("no data rows"), "reason was: ${rejected.reason}")
        assertEquals(activeHash, store.activeSnapshot(feedId)?.metadata?.hash)
    }

    @Test
    fun expiredFeedIsRejectedAndPreviousSnapshotStaysActive() {
        val root = createTempDirectory("gtfs-store")
        val store = storeAt(root)
        val now = Instant.parse("2026-10-07T00:00:00Z")
        assertIs<RefreshOutcome.Activated>(runBlocking { refresherFor(zip, store, now).refresh() })
        val activeHash = store.activeSnapshot(feedId)?.metadata?.hash

        val outcome = runBlocking { refresherFor(GtfsFixtures.zipOf(expiredFeedFiles()), store, now).refresh() }
        val rejected = assertIs<RefreshOutcome.Rejected>(outcome)
        assertTrue(rejected.reason.contains("expired"), "reason was: ${rejected.reason}")
        assertEquals(activeHash, store.activeSnapshot(feedId)?.metadata?.hash)
    }

    @Test
    fun expiredFeedIsRejectedByBlockingRefresh() {
        val root = createTempDirectory("gtfs-store")
        val store = storeAt(root)
        val now = Instant.parse("2026-10-07T00:00:00Z")
        assertIs<RefreshOutcome.Activated>(runBlocking { refresherFor(zip, store, now).refresh() })
        val activeHash = store.activeSnapshot(feedId)?.metadata?.hash

        val outcome = refresherFor(GtfsFixtures.zipOf(expiredFeedFiles()), store, now).refreshBlocking()
        assertIs<RefreshOutcome.Rejected>(outcome)
        assertEquals(activeHash, store.activeSnapshot(feedId)?.metadata?.hash)
    }

    @Test
    fun feedInfoEndDateIsHonouredOverCalendarDates() {
        // Calendar runs to 2026-12-31, but feed_info ends 2026-06-30: the feed
        // is expired per the publisher's own window and must be rejected.
        val root = createTempDirectory("gtfs-store")
        val store = storeAt(root)
        val feed = GtfsFixtures.minimalFeed.toMutableMap().apply {
            this["feed_info.txt"] = """
                feed_publisher_name,feed_lang,feed_start_date,feed_end_date,feed_version
                Metro Transit,en,20260101,20260630,1
            """.trimIndent() + "\n"
        }
        val outcome = runBlocking {
            refresherFor(GtfsFixtures.zipOf(feed), store, Instant.parse("2026-10-07T00:00:00Z")).refresh()
        }
        assertIs<RefreshOutcome.Rejected>(outcome)
        assertNull(store.activeSnapshot(feedId))
    }

    @Test
    fun feedInfoEndDateExtendsValidityBeyondCalendarDates() {
        // Calendar ends 2026-06-30, but feed_info ends 2026-12-31: the
        // publisher's window wins and the feed activates with validTo from
        // feed_info rather than the calendar-derived 2026-07-04.
        val root = createTempDirectory("gtfs-store")
        val store = storeAt(root)
        val feed = GtfsFixtures.minimalFeed.toMutableMap().apply {
            this["calendar.txt"] = """
                service_id,monday,tuesday,wednesday,thursday,friday,saturday,sunday,start_date,end_date
                S1,1,1,1,1,1,0,0,20260101,20260630
            """.trimIndent() + "\n"
            this["feed_info.txt"] = """
                feed_publisher_name,feed_lang,feed_start_date,feed_end_date,feed_version
                Metro Transit,en,20260101,20261231,1
            """.trimIndent() + "\n"
        }
        val outcome = runBlocking {
            refresherFor(GtfsFixtures.zipOf(feed), store, Instant.parse("2026-10-07T00:00:00Z")).refresh()
        }
        val activated = assertIs<RefreshOutcome.Activated>(outcome)
        assertEquals(LocalDate(2026, 1, 1), activated.feed.metadata.validFrom)
        assertEquals(LocalDate(2026, 12, 31), activated.feed.metadata.validTo)
    }

    @Test
    fun overlappingRefreshStagesKeepPayloadAndStopTimeIndexPaired() {
        val root = createTempDirectory("gtfs-overlapping-stages")
        val firstStore = storeAt(root)
        val secondStore = storeAt(root)
        val firstPayload = GtfsFixtures.zipOf(GtfsFixtures.minimalFeed)
        val secondFeed = GtfsFixtures.minimalFeed.toMutableMap().apply {
            this["stop_times.txt"] = """
                trip_id,arrival_time,departure_time,stop_id,stop_sequence
                1001,23:45:00,23:50:00,39,1
                1001,25:10:00,25:15:00,34,2
            """.trimIndent() + "\n"
        }
        val secondPayload = GtfsFixtures.zipOf(secondFeed)
        val firstStage = firstStore.beginRefresh()
        val secondStage = secondStore.beginRefresh()
        val firstMetadata = FeedMetadata(
            feedId, null, null, null, "first", "first-hash",
            Instant.parse("2026-10-07T00:00:00Z"), null, null, "src",
        )
        val secondMetadata = firstMetadata.copy(
            version = "second",
            hash = "second-hash",
            fetchedAt = Instant.parse("2026-10-07T00:00:01Z"),
        )

        fun stage(
            store: StaticFeedSnapshotStore,
            refreshStage: StaticFeedSnapshotStore.RefreshStage,
            payload: ByteArray,
            metadata: FeedMetadata,
        ) {
            store.writeStagedPayload(payload, refreshStage)
            val sink = store.newStopTimeSink(refreshStage)
            try {
                GtfsStaticParser.parseFromZip(feedId, payload, metadata, sink)
            } finally {
                sink.close()
            }
        }

        stage(firstStore, firstStage, firstPayload, firstMetadata)
        stage(secondStore, secondStage, secondPayload, secondMetadata)

        secondStore.activateStaged(feedId, secondStage, secondMetadata)
        assertTrue(secondPayload.contentEquals(secondStore.readPayload(feedId)))
        assertEquals(
            listOf("39", "34"),
            secondStore.stopTimeReader(feedId)!!.stopTimesFor(TripKey(feedId, "1001")) { id ->
                StopKey(feedId, id)
            }.map { it.stopKey.stopId },
        )

        firstStore.activateStaged(feedId, firstStage, firstMetadata)
        assertTrue(firstPayload.contentEquals(firstStore.readPayload(feedId)))
        assertEquals(
            listOf("34", "39"),
            firstStore.stopTimeReader(feedId)!!.stopTimesFor(TripKey(feedId, "1001")) { id ->
                StopKey(feedId, id)
            }.map { it.stopKey.stopId },
        )
    }
}

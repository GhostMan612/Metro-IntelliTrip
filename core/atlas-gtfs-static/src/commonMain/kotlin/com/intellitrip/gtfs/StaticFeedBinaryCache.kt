package com.intellitrip.gtfs

import com.intellitrip.domain.Agency
import com.intellitrip.domain.AgencyId
import com.intellitrip.domain.Calendar
import com.intellitrip.domain.CalendarDate
import com.intellitrip.domain.FeedId
import com.intellitrip.domain.FeedMetadata
import com.intellitrip.domain.Frequency
import com.intellitrip.domain.GeoPoint
import com.intellitrip.domain.GtfsServiceTime
import com.intellitrip.domain.Level
import com.intellitrip.domain.Pathway
import com.intellitrip.domain.Route
import com.intellitrip.domain.RouteKey
import com.intellitrip.domain.ServiceExceptionType
import com.intellitrip.domain.ServiceKey
import com.intellitrip.domain.Shape
import com.intellitrip.domain.ShapeKey
import com.intellitrip.domain.Stop
import com.intellitrip.domain.StopKey
import com.intellitrip.domain.Transfer
import com.intellitrip.domain.TransferType
import com.intellitrip.domain.Trip
import com.intellitrip.domain.TripKey
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

/**
 * Binary cache for a parsed [StaticFeed] (stop_times excluded — those live in
 * the stop-time index). Cold start reads this in milliseconds instead of
 * re-parsing a 29 MB ZIP on a slow CPU.
 *
 * Version 2 writes `shapes` last so callers that only need routing/stops (such
 * as transit journey planning) can pass `includeShapes = false` and skip
 * deserializing hundreds of thousands of shape points altogether. Version 1
 * caches remain readable for backward compatibility. Version 3 adds
 * `Trip.bikesAllowed` (audit M14 / Plan N); version 2 caches remain
 * readable, with `bikesAllowed` read back as null (unknown). Version 4 adds
 * `Stop.wheelchairBoarding` (audit M12 / Plan L); version 3 caches remain
 * readable, with `wheelchairBoarding` read back as null (unknown).
 * Version 5 adds `pathways.txt`/`levels.txt` (audit M12 / Plan L UI half);
 * version 4 caches remain readable, with pathways and levels read back
 * empty. Pathways and levels sit between `transfers` and `shapes` so the
 * `includeShapes = false` tail-skip still stops exactly before the shape
 * bytes. Version 6 adds `Transfer.fromTripKey`/`toTripKey` (REA pass 2
 * stay-seated parser fix) and `Stop.platformCode` (REA pass 2 itinerary
 * leg timeline); version 5 caches remain readable, with the trip ids and
 * `platformCode` read back as null (unknown). Version 6 also corrects the
 * `wheelchairBoarding` read gate, which `version >= VERSION` had left
 * checking against the current version instead of v4 where the field was
 * introduced — v4 caches were silently dropped as unreadable.
 */
object StaticFeedBinaryCache {
    const val VERSION = 6
    const val LEGACY_VERSION_5 = 5
    const val LEGACY_VERSION_4 = 4
    const val LEGACY_VERSION_3 = 3
    const val LEGACY_VERSION_2 = 2
    const val LEGACY_VERSION_1 = 1
    const val CACHE_FILE = "static-feed.cache"

    /** Returns the binary cache format version, or null when [bytes] cannot carry one. */
    fun versionOf(bytes: ByteArray): Int? =
        if (bytes.size < Int.SIZE_BYTES) null else ByteArrayCursor(bytes).readInt()

    fun write(feed: StaticFeed): ByteArray {
        val out = GrowableBytes()
        out.writeInt(VERSION)
        out.writeUtf8String(feed.feedId.value)
        writeMetadata(out, feed.metadata)
        out.writeInt(feed.agencies.size)
        feed.agencies.forEach { writeAgency(out, it) }
        out.writeInt(feed.routes.size)
        feed.routes.forEach { writeRoute(out, it) }
        out.writeInt(feed.stops.size)
        feed.stops.forEach { writeStop(out, it) }
        out.writeInt(feed.trips.size)
        feed.trips.forEach { writeTrip(out, it) }
        out.writeInt(feed.calendars.size)
        feed.calendars.forEach { writeCalendar(out, it) }
        out.writeInt(feed.calendarDates.size)
        feed.calendarDates.forEach { writeCalendarDate(out, it) }
        out.writeInt(feed.frequencies.size)
        feed.frequencies.forEach { writeFrequency(out, it) }
        out.writeInt(feed.transfers.size)
        feed.transfers.forEach { writeTransfer(out, it) }
        // v5: pathways and levels sit between transfers and shapes, so the
        // includeShapes = false tail-skip still stops before the shape bytes.
        out.writeInt(feed.pathways.size)
        feed.pathways.forEach { writePathway(out, it) }
        out.writeInt(feed.levels.size)
        feed.levels.forEach { writeLevel(out, it) }
        // Shapes sit at the tail in v2 so readers with includeShapes = false stop before reading them.
        out.writeInt(feed.shapes.size)
        feed.shapes.forEach { writeShape(out, it) }
        return out.toByteArray()
    }

    fun read(bytes: ByteArray): StaticFeed? = read(bytes, includeShapes = true)

    fun read(bytes: ByteArray, includeShapes: Boolean): StaticFeed? {
        return try {
            val input = ByteArrayCursor(bytes)
            val version = input.readInt()
            if (version != VERSION && version != LEGACY_VERSION_5 && version != LEGACY_VERSION_4 && version != LEGACY_VERSION_3 && version != LEGACY_VERSION_2 && version != LEGACY_VERSION_1) {
                throw IllegalArgumentException("cache version $version")
            }
            val feedId = FeedId(input.readUtf8String())
            val metadata = readMetadata(input, feedId)
            val agencies = List(input.readInt()) { readAgency(input, feedId) }
            val routes = List(input.readInt()) { readRoute(input, feedId) }
            val stops = List(input.readInt()) { readStop(input, feedId, version) }
            val trips = List(input.readInt()) { readTrip(input, feedId, version) }
            val calendars = List(input.readInt()) { readCalendar(input, feedId) }
            val calendarDates = List(input.readInt()) { readCalendarDate(input, feedId) }
            val shapes: List<Shape>
            val frequencies: List<Frequency>
            val transfers: List<Transfer>
            val pathways: List<Pathway>
            val levels: List<Level>
            if (version == LEGACY_VERSION_1) {
                val parsedShapes = List(input.readInt()) { readShape(input, feedId) }
                shapes = if (includeShapes) parsedShapes else emptyList()
                frequencies = List(input.readInt()) { readFrequency(input, feedId) }
                transfers = List(input.readInt()) { readTransfer(input, feedId, version) }
                // v1 caches carry no pathway/level bytes.
                pathways = emptyList()
                levels = emptyList()
            } else {
                frequencies = List(input.readInt()) { readFrequency(input, feedId) }
                transfers = List(input.readInt()) { readTransfer(input, feedId, version) }
                // v5 added pathways and levels between transfers and
                // shapes; v2/v3/v4 caches carry no such bytes, so they
                // read back as no pathways and no levels.
                pathways = if (version >= LEGACY_VERSION_5) {
                    List(input.readInt()) { readPathway(input, feedId) }
                } else {
                    emptyList()
                }
                levels = if (version >= LEGACY_VERSION_5) {
                    List(input.readInt()) { readLevel(input) }
                } else {
                    emptyList()
                }
                shapes = if (includeShapes) {
                    List(input.readInt()) { readShape(input, feedId) }
                } else {
                    emptyList()
                }
            }
            StaticFeed(
                feedId = feedId,
                metadata = metadata,
                agencies = agencies,
                routes = routes,
                stops = stops,
                trips = trips,
                stopTimes = emptyList(),
                calendars = calendars,
                calendarDates = calendarDates,
                shapes = shapes,
                frequencies = frequencies,
                transfers = transfers,
                pathways = pathways,
                levels = levels,
            )
        } catch (e: Exception) {
            println("StaticFeedBinaryCache: cache unreadable: ${e.message}")
            return null
        }
    }

    // ---- helpers ----
    private fun GrowableBytes.writeOptStr(s: String?) { writeBoolean(s != null); if (s != null) writeUtf8String(s) }
    private fun ByteArrayCursor.readOptStr(): String? = if (readBoolean()) readUtf8String() else null
    private fun GrowableBytes.writeOptInt(v: Int?) { writeBoolean(v != null); if (v != null) writeInt(v) }
    private fun ByteArrayCursor.readOptInt(): Int? = if (readBoolean()) readInt() else null
    private fun GrowableBytes.writeOptDouble(v: Double?) { writeBoolean(v != null); if (v != null) writeDouble(v) }
    private fun ByteArrayCursor.readOptDouble(): Double? = if (readBoolean()) readDouble() else null
    private fun GrowableBytes.writeOptDate(d: LocalDate?) { writeBoolean(d != null); if (d != null) writeUtf8String(d.toString()) }
    private fun ByteArrayCursor.readOptDate(): LocalDate? = if (readBoolean()) LocalDate.parse(readUtf8String()) else null

    private fun writeMetadata(o: GrowableBytes, m: FeedMetadata) {
        o.writeOptStr(m.publisherName); o.writeOptStr(m.publisherUrl); o.writeOptStr(m.lang)
        o.writeOptStr(m.version); o.writeOptStr(m.hash); o.writeUtf8String(m.fetchedAt.toString())
        o.writeOptDate(m.validFrom); o.writeOptDate(m.validTo); o.writeOptStr(m.sourceUrl)
    }
    private fun readMetadata(i: ByteArrayCursor, feedId: FeedId): FeedMetadata = FeedMetadata(
        feedId = feedId,
        publisherName = i.readOptStr(), publisherUrl = i.readOptStr(), lang = i.readOptStr(),
        version = i.readOptStr(), hash = i.readOptStr(), fetchedAt = Instant.parse(i.readUtf8String()),
        validFrom = i.readOptDate(), validTo = i.readOptDate(), sourceUrl = i.readOptStr(),
    )

    private fun writeAgency(o: GrowableBytes, a: Agency) {
        o.writeUtf8String(a.id.value); o.writeUtf8String(a.name); o.writeOptStr(a.url)
        o.writeOptStr(a.timezone?.id); o.writeOptStr(a.lang); o.writeOptStr(a.phone)
        o.writeOptStr(a.fareUrl); o.writeOptStr(a.email)
    }
    private fun readAgency(i: ByteArrayCursor, feedId: FeedId): Agency = Agency(
        id = AgencyId(i.readUtf8String()), feedId = feedId, name = i.readUtf8String(), url = i.readOptStr(),
        timezone = i.readOptStr()?.let { runCatching { TimeZone.of(it) }.getOrNull() },
        lang = i.readOptStr(), phone = i.readOptStr(), fareUrl = i.readOptStr(), email = i.readOptStr(),
    )

    private fun writeRoute(o: GrowableBytes, r: Route) {
        o.writeUtf8String(r.key.routeId); o.writeOptStr(r.agencyId?.value)
        o.writeOptStr(r.shortName); o.writeOptStr(r.longName); o.writeOptStr(r.description)
        o.writeInt(r.routeType); o.writeOptStr(r.url); o.writeOptStr(r.color); o.writeOptStr(r.textColor)
        o.writeOptInt(r.sortOrder)
    }
    private fun readRoute(i: ByteArrayCursor, feedId: FeedId): Route = Route(
        key = RouteKey(feedId, i.readUtf8String()), agencyId = i.readOptStr()?.let { AgencyId(it) },
        shortName = i.readOptStr(), longName = i.readOptStr(), description = i.readOptStr(),
        routeType = i.readInt(), url = i.readOptStr(), color = i.readOptStr(), textColor = i.readOptStr(),
        sortOrder = i.readOptInt(),
    )

    private fun writeStop(o: GrowableBytes, s: Stop) {
        o.writeUtf8String(s.key.stopId); o.writeOptStr(s.code); o.writeUtf8String(s.name); o.writeOptStr(s.description)
        o.writeDouble(s.location.lat); o.writeDouble(s.location.lon); o.writeOptStr(s.url)
        o.writeOptInt(s.locationType); o.writeOptStr(s.parentStation?.stopId); o.writeOptStr(s.zoneId)
        o.writeOptInt(s.wheelchairBoarding)
        o.writeOptStr(s.platformCode)
    }
    private fun readStop(i: ByteArrayCursor, feedId: FeedId, version: Int): Stop = Stop(
        key = StopKey(feedId, i.readUtf8String()), code = i.readOptStr(), name = i.readUtf8String(), description = i.readOptStr(),
        location = GeoPoint(i.readDouble(), i.readDouble()), url = i.readOptStr(), locationType = i.readOptInt(),
        parentStation = i.readOptStr()?.let { StopKey(feedId, it) }, zoneId = i.readOptStr(),
        // v4 added wheelchair_boarding at the tail of the stop record;
        // v1/v2/v3 caches carry no such byte, so they read back as unknown.
        // (Checked against LEGACY_VERSION_4, not VERSION: a v4 cache
        // carries the field even though the current version is v6.)
        wheelchairBoarding = if (version >= LEGACY_VERSION_4) i.readOptInt() else null,
        // v6 added platform_code after wheelchair_boarding; v5 and
        // earlier caches carry no such byte, so they read back unknown.
        platformCode = if (version >= VERSION) i.readOptStr() else null,
    )

    private fun writeTrip(o: GrowableBytes, t: Trip) {
        o.writeUtf8String(t.key.tripId); o.writeUtf8String(t.routeKey.routeId); o.writeUtf8String(t.serviceKey.serviceId)
        o.writeOptStr(t.headsign); o.writeOptInt(t.directionId); o.writeOptStr(t.blockId)
        o.writeOptStr(t.shapeKey?.shapeId); o.writeOptInt(t.wheelchairAccessible)
        o.writeOptInt(t.bikesAllowed)
    }
    private fun readTrip(i: ByteArrayCursor, feedId: FeedId, version: Int): Trip = Trip(
        key = TripKey(feedId, i.readUtf8String()), routeKey = RouteKey(feedId, i.readUtf8String()),
        serviceKey = ServiceKey(feedId, i.readUtf8String()), headsign = i.readOptStr(), directionId = i.readOptInt(),
        blockId = i.readOptStr(), shapeKey = i.readOptStr()?.let { ShapeKey(feedId, it) },
        wheelchairAccessible = i.readOptInt(),
        // v3 added bikes_allowed at the tail of the trip record; v1/v2
        // caches carry no such byte, so they read back as unknown.
        // (Checked against LEGACY_VERSION_3, not VERSION: a v3 cache
        // carries the field even though the current version is v4.)
        bikesAllowed = if (version >= LEGACY_VERSION_3) i.readOptInt() else null,
    )

    private fun writeCalendar(o: GrowableBytes, c: Calendar) {
        o.writeInt(c.daysOfWeek.size)
        c.daysOfWeek.forEach { o.writeUtf8String(it.name) }
        o.writeUtf8String(c.serviceKey.serviceId)
        o.writeUtf8String(c.startDate.toString()); o.writeUtf8String(c.endDate.toString())
    }
    private fun readCalendar(i: ByteArrayCursor, feedId: FeedId): Calendar {
        val n = i.readInt()
        val days = (0 until n).map { DayOfWeek.valueOf(i.readUtf8String()) }.toSet()
        return Calendar(
            serviceKey = ServiceKey(feedId, i.readUtf8String()), daysOfWeek = days,
            startDate = LocalDate.parse(i.readUtf8String()), endDate = LocalDate.parse(i.readUtf8String()),
        )
    }

    private fun writeCalendarDate(o: GrowableBytes, c: CalendarDate) {
        o.writeUtf8String(c.serviceKey.serviceId); o.writeUtf8String(c.date.toString()); o.writeUtf8String(c.exceptionType.name)
    }
    private fun readCalendarDate(i: ByteArrayCursor, feedId: FeedId): CalendarDate = CalendarDate(
        serviceKey = ServiceKey(feedId, i.readUtf8String()), date = LocalDate.parse(i.readUtf8String()),
        exceptionType = ServiceExceptionType.valueOf(i.readUtf8String()),
    )

    private fun writeShape(o: GrowableBytes, s: Shape) {
        o.writeInt(s.points.size)
        s.points.forEach { o.writeDouble(it.lat); o.writeDouble(it.lon) }
        o.writeUtf8String(s.key.shapeId)
    }
    private fun readShape(i: ByteArrayCursor, feedId: FeedId): Shape {
        val n = i.readInt()
        val pts = List(n) { GeoPoint(i.readDouble(), i.readDouble()) }
        return Shape(key = ShapeKey(feedId, i.readUtf8String()), points = pts)
    }

    private fun writeFrequency(o: GrowableBytes, f: Frequency) {
        o.writeUtf8String(f.tripKey.tripId); o.writeInt(f.startTime.secondsSinceServiceDayStart)
        o.writeInt(f.endTime.secondsSinceServiceDayStart); o.writeInt(f.headwaySeconds); o.writeOptInt(f.exactTimes)
    }
    private fun readFrequency(i: ByteArrayCursor, feedId: FeedId): Frequency = Frequency(
        tripKey = TripKey(feedId, i.readUtf8String()), startTime = GtfsServiceTime.ofSeconds(i.readInt()),
        endTime = GtfsServiceTime.ofSeconds(i.readInt()), headwaySeconds = i.readInt(), exactTimes = i.readOptInt(),
    )

    private fun writeTransfer(o: GrowableBytes, t: Transfer) {
        o.writeUtf8String(t.fromStopKey.stopId); o.writeUtf8String(t.toStopKey.stopId); o.writeUtf8String(t.type.name); o.writeOptInt(t.minTransferSeconds)
        // v6: the trip pair that scopes the transfer (stay-seated rows).
        o.writeOptStr(t.fromTripKey?.tripId); o.writeOptStr(t.toTripKey?.tripId)
    }
    private fun readTransfer(i: ByteArrayCursor, feedId: FeedId, version: Int): Transfer = Transfer(
        fromStopKey = StopKey(feedId, i.readUtf8String()), toStopKey = StopKey(feedId, i.readUtf8String()),
        type = TransferType.valueOf(i.readUtf8String()), minTransferSeconds = i.readOptInt(),
        // v6 added the trip pair; older caches carry no such bytes.
        fromTripKey = if (version >= VERSION) i.readOptStr()?.let { TripKey(feedId, it) } else null,
        toTripKey = if (version >= VERSION) i.readOptStr()?.let { TripKey(feedId, it) } else null,
    )

    private fun writePathway(o: GrowableBytes, p: Pathway) {
        o.writeUtf8String(p.pathwayId); o.writeUtf8String(p.fromStopKey.stopId); o.writeUtf8String(p.toStopKey.stopId)
        o.writeOptInt(p.mode); o.writeBoolean(p.isBidirectional); o.writeOptInt(p.traversalTimeSeconds)
        o.writeOptInt(p.stairCount); o.writeOptDouble(p.maxSlope); o.writeOptDouble(p.minWidth)
        o.writeOptInt(p.wheelchairAccessible)
    }
    private fun readPathway(i: ByteArrayCursor, feedId: FeedId): Pathway = Pathway(
        pathwayId = i.readUtf8String(),
        fromStopKey = StopKey(feedId, i.readUtf8String()), toStopKey = StopKey(feedId, i.readUtf8String()),
        mode = i.readOptInt(), isBidirectional = i.readBoolean(), traversalTimeSeconds = i.readOptInt(),
        stairCount = i.readOptInt(), maxSlope = i.readOptDouble(), minWidth = i.readOptDouble(),
        wheelchairAccessible = i.readOptInt(),
    )

    private fun writeLevel(o: GrowableBytes, l: Level) {
        o.writeUtf8String(l.levelId); o.writeOptDouble(l.index); o.writeOptStr(l.name)
    }
    private fun readLevel(i: ByteArrayCursor): Level = Level(
        levelId = i.readUtf8String(), index = i.readOptDouble(), name = i.readOptStr(),
    )
}

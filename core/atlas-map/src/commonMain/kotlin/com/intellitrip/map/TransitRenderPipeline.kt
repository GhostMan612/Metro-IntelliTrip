package com.intellitrip.map

import com.intellitrip.domain.GeoPoint
import com.intellitrip.domain.ZoomBucket
import kotlinx.datetime.Instant
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.seconds

/**
 * Provider-neutral rendering policy.
 *
 * Pipeline: live snapshot -> spatial filtering -> viewport culling -> LOD /
 * clustering -> bulk renderer payload. System-wide views are handled by
 * bucketing and clustering rather than by capping the requested radius.
 */
class TransitRenderPipeline(
    private val maxRenderedVehicles: Int = 6_000,
    private val clusterCellDegrees: Double = 0.02,
    private val staleThresholdSeconds: Long = STALE_VEHICLE_THRESHOLD_SECONDS,
    private val clusterMaxZoom: Double = 13.0,
    private val individualMinZoom: Double = 14.0,
) {

    companion object {
        /** Upper bound on points emitted per rendered shape line. */
        const val MAX_SHAPE_POINTS = 2_000

        /**
         * The one stale-vehicle threshold (audit M18 / T4-m9).
         *
         * A vehicle whose own report is older than this dims on the map. The
         * book's value is 90 s; the pipeline previously used 60 s and the
         * departures board uses 120 s (`LIVE_VEHICLE_MAX_AGE_SECONDS` in
         * `IntelliTripViewModel`) for its own live-prediction window. The board
         * window is a different rule — whether a departure is upgraded to
         * "Live" — and lives in the ViewModel, which this change does not
         * touch; unifying the two numbers is a follow-up, not part of this fix.
         */
        const val STALE_VEHICLE_THRESHOLD_SECONDS = 90L
    }

    fun zoomBucket(zoom: Double): ZoomBucket = when {
        zoom < clusterMaxZoom -> ZoomBucket.CLUSTER
        zoom < individualMinZoom -> ZoomBucket.SIMPLIFIED
        else -> ZoomBucket.INDIVIDUAL
    }

    fun render(input: RenderInput): RenderSnapshot {
        val bucket = zoomBucket(input.camera.zoom)
        val visibleVehicles = input.vehicles.filter { input.camera.bounds.contains(it.position) }

        val stops = input.stops
            .filter { input.camera.bounds.contains(it.location) }
            .map { StopRender(it.key.stopId, it.key.feedId.value, it.name, it.location.lon, it.location.lat) }

        // Route colors by route id, for per-route shape/vehicle tinting.
        val colorByRouteId = input.routes.associate { it.key.routeId to it.color }
        // Route geometry is large (hundreds of thousands of points system-wide), so
        // shapes are culled to the viewport and dropped entirely when clustered.
        val shapeLines = when (bucket) {
            ZoomBucket.CLUSTER -> emptyList()
            else -> input.shapes.mapNotNull { shape ->
                val clipped = shape.points.filter { input.camera.bounds.contains(it) }
                if (clipped.size < 2) {
                    null
                } else {
                    // Shape->route mapping is feed-dependent; color is best-effort.
                    // When unknown, GeoJSON omits the property and the renderer
                    // falls back to its default blue.
                    ShapeLineRender(
                        id = shape.key.shapeId,
                        coordinates = simplify(clipped).map { listOf(it.lon, it.lat) },
                        routeColor = null,
                    )
                }
            }
        }

        val interpolated = interpolate(input.previousVehicles, visibleVehicles, input.snapshotAt)
            .takeIf { bucket == ZoomBucket.INDIVIDUAL }
            ?: visibleVehicles.map { it to false }

        val staleAfter = input.snapshotAt - staleThresholdSeconds.seconds
        // Feed-level staleness (audit M8): no fetch within the threshold
        // means the whole feed is frozen and every vehicle is stale.
        val feedStale = input.fetchedAt?.let { it < staleAfter } ?: false
        val vehicles = if (bucket == ZoomBucket.CLUSTER) emptyList() else interpolated
            .take(maxRenderedVehicles)
            .map { (vehicle, moved) ->
                VehicleRender(
                    id = vehicle.key.vehicleId,
                    lon = vehicle.position.lon,
                    lat = vehicle.position.lat,
                    bearing = vehicle.bearing,
                    vehicleType = vehicle.vehicleType,
                    routeColor = vehicle.routeKey?.let { colorByRouteId[it.routeId] },
                    // A vehicle is stale when its OWN report is older than the
                    // threshold, or when the feed itself is frozen. The fetch
                    // time must never rescue an old vehicle report: fetchedAt
                    // is refreshed every 15 s poll, so the old
                    // maxOf(fetchedAt, updatedAt) made `stale` ~never true
                    // while polling succeeded, and a 20-minute-old bus frozen
                    // at a stop rendered full-colour live (audit M18).
                    stale = feedStale || vehicle.updatedAt < staleAfter,
                    interpolated = moved,
                )
            }

        val clusters = when (bucket) {
            ZoomBucket.CLUSTER -> cluster(interpolated.map { it.first })
            ZoomBucket.SIMPLIFIED, ZoomBucket.INDIVIDUAL -> emptyList()
        }

        return RenderSnapshot(
            camera = input.camera,
            zoomBucket = bucket,
            vehicles = vehicles,
            clusters = clusters,
            stops = stops,
            shapeLines = shapeLines,
            truncatedVehicleCount = (interpolated.size - vehicles.size).coerceAtLeast(0),
        )
    }

    /**
     * Interpolates vehicles between two realtime snapshots so motion stays smooth
     * between polls. Vehicles without a usable prior position are not moved.
     */
    fun interpolate(
        previous: List<com.intellitrip.domain.Vehicle>,
        current: List<com.intellitrip.domain.Vehicle>,
        now: Instant,
        maxDeltaSeconds: Long = 30,
    ): List<Pair<com.intellitrip.domain.Vehicle, Boolean>> {
        val previousById = previous.associateBy { it.key }
        return current.map { vehicle ->
            val prior = previousById[vehicle.key]
            val delta = if (prior == null) 0 else (vehicle.updatedAt - prior.updatedAt).inWholeSeconds
            if (prior == null || delta <= 0 || delta > maxDeltaSeconds) {
                vehicle to false
            } else {
                val fraction = ((now - vehicle.updatedAt).inWholeSeconds.toDouble() / delta)
                    .coerceIn(0.0, 1.0)
                vehicle.copy(
                    position = GeoPoint(
                        lat = interpolateCoordinate(prior.position.lat, vehicle.position.lat, fraction),
                        lon = interpolateCoordinate(prior.position.lon, vehicle.position.lon, fraction),
                    ),
                ) to (fraction > 0.0)
            }
        }
    }

    private fun interpolateCoordinate(from: Double, to: Double, fraction: Double): Double {
        val delta = to - from
        if (abs(delta) > 180.0) {
            // dateline wrap: take the shorter path around the globe
            val adjusted = if (delta > 0) delta - 360.0 else delta + 360.0
            return normalizeLongitude(from + adjusted * fraction)
        }
        return from + delta * fraction
    }

    private fun normalizeLongitude(value: Double): Double {
        var lon = value
        while (lon > 180.0) lon -= 360.0
        while (lon < -180.0) lon += 360.0
        return lon
    }

    /**
     * Drops points that are visually indistinguishable at the current zoom so a
     * 320k-point feed does not become a multi-megabyte render payload.
     */
    private fun simplify(points: List<GeoPoint>): List<GeoPoint> {
        if (points.size <= MAX_SHAPE_POINTS) return points
        val step = (points.size / MAX_SHAPE_POINTS).coerceAtLeast(1)
        val reduced = ArrayList<GeoPoint>(MAX_SHAPE_POINTS + 1)
        var index = 0
        while (index < points.size) {
            reduced += points[index]
            index += step
        }
        if (reduced.last() !== points.last()) reduced += points.last()
        return reduced
    }

    /** Grid-based clustering keeps the renderer free of per-feature objects. */
    /**
     * Grid-clusters vehicles for the CLUSTER bucket.
     *
     * Every cell produces a cluster, including cells holding a single vehicle. The
     * CLUSTER bucket suppresses individual vehicle rendering, so dropping one-vehicle
     * cells would make those vehicles invisible — the layer would claim fewer
     * vehicles than it is actually showing. Singletons render as a radius-10 dot.
     */
    private fun cluster(vehicles: List<com.intellitrip.domain.Vehicle>): List<ClusterRender> {
        val cells = LinkedHashMap<String, MutableList<com.intellitrip.domain.Vehicle>>()
        vehicles.forEach { vehicle ->
            val cellLat = (vehicle.position.lat / clusterCellDegrees).roundToInt()
            val cellLon = (vehicle.position.lon / clusterCellDegrees).roundToInt()
            cells.getOrPut("$cellLat:$cellLon") { mutableListOf() }.add(vehicle)
        }
        return cells.entries.map { (cell, members) ->
            val lat = members.sumOf { it.position.lat } / members.size
            val lon = members.sumOf { normalizeLongitude(it.position.lon) } / members.size
            ClusterRender(id = "cluster-$cell", lon = lon, lat = lat, count = members.size)
        }
    }
}
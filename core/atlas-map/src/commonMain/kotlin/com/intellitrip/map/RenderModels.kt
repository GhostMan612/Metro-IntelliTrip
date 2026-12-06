package com.intellitrip.map

import com.intellitrip.domain.GeoPoint
import com.intellitrip.domain.LatLngBounds
import com.intellitrip.domain.Shape
import com.intellitrip.domain.Stop
import com.intellitrip.domain.StopKey
import com.intellitrip.domain.Vehicle
import com.intellitrip.domain.VehicleType
import com.intellitrip.domain.ZoomBucket
import kotlinx.datetime.Instant

/** Immutable render input: a transit snapshot plus the current camera. */
data class RenderInput(
    val camera: CameraView,
    val vehicles: List<Vehicle>,
    val stops: List<Stop>,
    val shapes: List<Shape>,
    val snapshotAt: Instant,
    val previousVehicles: List<Vehicle> = emptyList(),
    /** Route colors for vehicle/shape tinting. Empty = fallback colors. */
    val routes: List<com.intellitrip.domain.Route> = emptyList(),
    /**
     * When this data was last fetched from the provider.
     *
     * Feed-level freshness only: when the last fetch is older than the stale
     * threshold the whole feed is stale (frozen feed, audit M8). It is NOT a
     * per-vehicle freshness signal — a fresh fetch must never mask an old
     * vehicle report (audit M18), so each vehicle's own `updatedAt` decides
     * its staleness. Null means "not supplied", in which case only the
     * per-vehicle timestamps apply.
     */
    val fetchedAt: Instant? = null,
)

data class CameraView(
    val bounds: LatLngBounds,
    val zoom: Double,
)

/**
 * Immutable output of the render pipeline. Renderers consume this snapshot and
 * push it to a bulk source/layer; they never query providers directly and never
 * create one view object per feature.
 */
data class RenderSnapshot(
    val camera: CameraView,
    val zoomBucket: ZoomBucket,
    val vehicles: List<VehicleRender>,
    val clusters: List<ClusterRender>,
    val stops: List<StopRender>,
    val shapeLines: List<ShapeLineRender>,
    val truncatedVehicleCount: Int,
)

data class VehicleRender(
    val id: String,
    val lon: Double,
    val lat: Double,
    val bearing: Double?,
    val vehicleType: VehicleType,
    val stale: Boolean,
    val interpolated: Boolean,
    /** GTFS route_color as #RRGGBB, null when the feed has none. */
    val routeColor: String? = null,
)

data class ClusterRender(
    val id: String,
    val lon: Double,
    val lat: Double,
    val count: Int,
)

/**
 * A scheduled stop as drawn.
 *
 * [feedId] and [name] travel with the stop because stop ids are only unique within a
 * feed. Rendering a bare id and then resolving the selection by that id is what lets
 * two agencies' first stops collide into one entry.
 */
data class StopRender(
    val id: String,
    val feedId: String,
    val name: String,
    val lon: Double,
    val lat: Double,
) {
    /** Feed-qualified key used by hit testing and selection lookup. */
    val key: String get() = "$feedId/$id"
}

data class ShapeLineRender(
    val id: String,
    val coordinates: List<List<Double>>,
    /** GTFS route_color as #RRGGBB for the route owning this shape. */
    val routeColor: String? = null,
)

/**
 * A planned journey's transit geometry, drawn as its own layer above the network.
 *
 * Coordinates are `[lon, lat]` pairs, matching GeoJSON order rather than the
 * latitude-first order used by the domain's [com.intellitrip.domain.GeoPoint].
 */
data class RouteLine(
    val id: String,
    val coordinates: List<DoubleArray>,
    /** "walk", "transit", or "other" — walk legs render dashed. */
    val kind: String = "transit",
)

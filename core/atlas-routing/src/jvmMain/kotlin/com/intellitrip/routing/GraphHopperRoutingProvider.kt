package com.intellitrip.routing

import com.graphhopper.GHRequest
import com.graphhopper.GHResponse
import com.graphhopper.GraphHopper
import com.graphhopper.config.Profile
import com.graphhopper.util.GHUtility
import com.intellitrip.contracts.FreshnessMetadata
import com.intellitrip.contracts.ProviderError
import com.intellitrip.contracts.ProviderResult
import com.intellitrip.contracts.RoutingProvider
import com.intellitrip.domain.JourneyOption
import com.intellitrip.domain.Leg
import com.intellitrip.domain.TripPlanRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.Clock
import java.util.Locale
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * One street-routed walk from a routing engine: time in milliseconds, distance
 * in metres. Deliberately narrower than GraphHopper's [GHResponse]: the
 * provider only needs a walk's time and length (a [Leg.WalkLeg] carries no
 * geometry), and the narrow shape is what the tests fake.
 */
data class GraphHopperRoute(val timeMillis: Long, val distanceMeters: Double)

/**
 * Transport abstraction so the provider can be exercised without a real graph
 * on disk — the same seam [OpenTripPlannerRoutingProvider] gets from
 * [RoutingTransport]. Implementations are blocking; the provider moves them
 * onto [GraphHopperRoutingProvider]'s IO dispatcher.
 */
fun interface GraphHopperEngine {
    /**
     * Street-routed walk from ([fromLat], [fromLon]) to ([toLat], [toLon]),
     * or null when no route exists or the engine is unavailable. Throwing is
     * also allowed; the provider turns it into [ProviderResult.Unavailable].
     */
    fun route(fromLat: Double, fromLon: Double, toLat: Double, toLon: Double): GraphHopperRoute?
}

/**
 * GraphHopper as a second local routing engine, behind the [RoutingProvider]
 * seam (R8; source: GraphHopper, Apache-2.0, HEAD 4a0064b4 — see the PR body
 * for the pin).
 *
 * Walk-only: GraphHopper's core routes on the OSM street network, so one
 * request becomes one street-routed [Leg.WalkLeg] (`isStraightLine = false`,
 * unlike the static planner's radius walks). It is NEVER the primary — the
 * in-process `StaticNetworkPlanner` answers first and this provider is only
 * ever wired as [HybridRoutingProvider]'s fallback leg, before any remote.
 *
 * JVM/Android only. GraphHopper core is plain Java: it cannot run on WasmJs,
 * so this file lives in `jvmMain` and `commonMain`/WasmJs are untouched —
 * there is no GraphHopper provider on WasmJs, by design. The engine is also
 * the only place the GraphHopper classes are touched: everything else in the
 * module sees only the [RoutingProvider] contract.
 *
 * Untested on-device: graph-import cost and Twin Cities extract size are open
 * questions (REA pass 2, graphhopper.md §2). The engine loads lazily on first
 * use and a bad/missing graph degrades to [ProviderResult.Unavailable], never
 * a crash at startup. This does NOT settle RAPTOR D5.
 */
class GraphHopperRoutingProvider(
    private val engine: GraphHopperEngine,
    private val profile: String = RealGraphHopperEngine.DEFAULT_PROFILE,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.Default,
    override val providerId: String = "graphhopper",
) : RoutingProvider {

    override suspend fun plan(request: TripPlanRequest): ProviderResult<List<JourneyOption>> {
        // Walk-only fallback: departAt anchors the leg, or now when unset.
        // arriveBy is not honoured — a walk's duration is what it is — and
        // stepFree is not honoured either: the foot profile has no step-free
        // mode. Callers that need either must not route through this provider.
        val start = request.departAt ?: Clock.System.now()
        val route = try {
            withContext(ioDispatcher) {
                engine.route(
                    request.origin.lat, request.origin.lon,
                    request.destination.lat, request.destination.lon,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return ProviderResult.Unavailable(ProviderError("GraphHopper routing failed", e))
        } ?: return ProviderResult.Unavailable(ProviderError("GraphHopper found no route"))

        if (route.distanceMeters > request.maxWalkMeters) {
            return ProviderResult.Unavailable(
                ProviderError(
                    "GraphHopper walk ${"%.0f".format(route.distanceMeters)} m exceeds " +
                        "maxWalkMeters ${"%.0f".format(request.maxWalkMeters)}",
                ),
            )
        }

        val duration = route.timeMillis.milliseconds
        val leg = Leg.WalkLeg(
            from = request.origin,
            to = request.destination,
            start = start,
            duration = duration,
            meters = route.distanceMeters,
            // Street-routed, not crow-flies: the point of this provider.
            isStraightLine = false,
        )
        val journey = JourneyOption(
            id = "graphhopper-$profile-${start.toEpochMilliseconds()}",
            legs = listOf(leg),
            transfers = emptyList(),
            departure = start,
            arrival = start + duration,
        )
        val now = Clock.System.now()
        return ProviderResult.Success(
            listOf(journey),
            FreshnessMetadata(now, now, Duration.ZERO, providerId),
        )
    }
}

/**
 * The real engine: a [GraphHopper] instance over an OSM extract or a prebuilt
 * graph, using the foot profile from GraphHopper's own `foot.json` custom
 * model ([GHUtility.loadCustomModelFromJar]) — the same setup as upstream's
 * `RoutingExample` (`setOSMFile`, `setGraphHopperLocation`,
 * `setEncodedValuesString`, `setProfiles`, `importOrLoad` / `load`,
 * `route(GHRequest)`, `close`), verified against HEAD 4a0064b4, the published
 * 12.0-pre2 artifact, and the pinned 11.1 artifact (identical signatures in
 * all three; 11.1 is pinned because 12.x ships Java 25 bytecode D8 cannot
 * dex — see the atlas-routing build file).
 *
 * Loading is lazy and exactly once: construction is cheap (no import, no
 * disk access), the first [route] call imports (when [osmFile] is set) or
 * loads (prebuilt graph at [graphLocation]) and caches the instance, and a
 * failed load is remembered so a bad path costs one failure, not one per
 * request. Import can take minutes for a city extract — that cost is the
 * open question in the PR body, and it is paid on first use, never at
 * startup. Call [close] when the host goes away.
 */
class RealGraphHopperEngine(
    private val graphLocation: String,
    private val osmFile: String? = null,
    private val profileName: String = DEFAULT_PROFILE,
    private val encodedValues: String = FOOT_ENCODED_VALUES,
    private val customModelName: String = "foot.json",
) : GraphHopperEngine, AutoCloseable {

    @Volatile
    private var hopper: GraphHopper? = null

    @Volatile
    private var loadFailed: Throwable? = null

    private val lock = Any()

    private fun hopperOrNull(): GraphHopper? {
        hopper?.let { return it }
        loadFailed?.let { return null }
        synchronized(lock) {
            hopper?.let { return it }
            loadFailed?.let { return null }
            return try {
                val h = GraphHopper()
                    .setGraphHopperLocation(graphLocation)
                    .apply { if (osmFile != null) setOSMFile(osmFile) }
                    .setEncodedValuesString(encodedValues)
                    .setProfiles(
                        Profile(profileName)
                            .setCustomModel(GHUtility.loadCustomModelFromJar(customModelName)),
                    )
                // Prebuilt graph: load. OSM file: import-then-load. `load()`
                // returning false means "nothing usable at this location".
                val loaded = if (osmFile != null) {
                    h.importOrLoad()
                    true
                } else {
                    h.load()
                }
                if (!loaded) throw IllegalStateException("GraphHopper failed to load graph at $graphLocation")
                hopper = h
                h
            } catch (e: Exception) {
                loadFailed = e
                null
            }
        }
    }

    override fun route(fromLat: Double, fromLon: Double, toLat: Double, toLon: Double): GraphHopperRoute? {
        val h = hopperOrNull() ?: return null
        val response: GHResponse = h.route(
            GHRequest(fromLat, fromLon, toLat, toLon)
                .setProfile(profileName)
                .setLocale(Locale.US),
        )
        // `getBest()` throws on an empty list, so check errors and emptiness
        // first; either means "no route", not a crash.
        if (response.hasErrors()) return null
        val best = response.all.firstOrNull() ?: return null
        if (best.hasErrors()) return null
        return GraphHopperRoute(timeMillis = best.time, distanceMeters = best.distance)
    }

    override fun close() {
        synchronized(lock) {
            try {
                hopper?.close()
            } catch (_: Exception) {
                // Closing a half-loaded engine must not throw at the host.
            }
            hopper = null
        }
    }

    companion object {
        const val DEFAULT_PROFILE = "foot"

        /**
         * Encoded values `foot.json` needs, verbatim from that file's header
         * comment (`core/src/main/resources/com/graphhopper/custom_models/foot.json`,
         * tag 11.1 — the pinned artifact). 11.1's foot model is simpler than
         * HEAD's: no sidewalk rescue, no ferry rules, so no `sidewalk` /
         * `ferry_speed` here. `average_slope` reads 0 without an elevation
         * provider — noted, not fatal: the foot model still routes.
         */
        const val FOOT_ENCODED_VALUES =
            "foot_access, foot_priority, foot_average_speed, foot_road_access, " +
                "hike_rating, mtb_rating, average_slope, country, road_class"
    }
}

package com.intellitrip.engine

import com.intellitrip.contracts.ProviderResult
import com.intellitrip.contracts.RadarProvider
import com.intellitrip.contracts.RoutingProvider
import com.intellitrip.contracts.ServiceAlertProvider
import com.intellitrip.contracts.TransitRealtimeProvider
import com.intellitrip.contracts.TransitStaticProvider
import com.intellitrip.contracts.TripUpdateProvider
import com.intellitrip.contracts.WeatherAlertProvider
import com.intellitrip.domain.FeedId
import com.intellitrip.domain.Focus
import com.intellitrip.domain.JourneyOption
import com.intellitrip.domain.ScopeState
import com.intellitrip.domain.TripPlanRequest
import com.intellitrip.domain.Vehicle
import com.intellitrip.map.RenderInput
import com.intellitrip.map.RenderSnapshot
import com.intellitrip.map.TransitRenderPipeline
import com.intellitrip.routing.TransferIntelligenceService
import com.intellitrip.routing.TransferIntelligenceService.JourneyReport
import com.intellitrip.scope.ScopeEngine
import kotlin.coroutines.coroutineContext
import kotlin.time.Duration
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
// NOTE: the engine deliberately does NOT depend on `atlas-offline`
// (facade boundary, not platform: the offline module is KMP since M3c).
// Offline capability is a portable Boolean; detail (staleness, basemap) is
// queried from the host's `OfflineRegistry` directly — see
// OfflineRegistry.capabilities() and app
// `IntelliTripViewModel.offlineCapabilities()`.

/**
 * Providers supplied by the host application. Every field is optional so a host
 * can adopt Atlas incrementally and replace any adapter without touching the
 * engine.
 */
data class AtlasProviders(
    val transitStatic: TransitStaticProvider? = null,
    val transitRealtime: TransitRealtimeProvider? = null,
    val tripUpdates: TripUpdateProvider? = null,
    val transitAlerts: ServiceAlertProvider? = null,
    val routing: RoutingProvider? = null,
    val radar: RadarProvider? = null,
    val weatherAlerts: WeatherAlertProvider? = null,
)

data class AtlasCapabilities(
    val staticTransit: Boolean,
    val realtimeTransit: Boolean,
    val routing: Boolean,
    val radar: Boolean,
    val weatherAlerts: Boolean,
    val offline: Boolean,
)

/**
 * The public entry point of the Atlas engine.
 *
 * It is a plain Kotlin class (KMP: jvm + wasmJs): an Android app, a CLI, a
 * server-side component, a browser app or another product (Sovereign Atlas,
 * Recovery for All) can host it. All platform concerns live in the host.
 *
 * Offline detail is NOT queried here; [AtlasEngine.offlineAvailable] reports
 * only whether the host has offline data, and the host queries its own
 * registry for details.
 */
class AtlasEngine(
    val feedId: FeedId,
    providers: AtlasProviders = AtlasProviders(),
    private val offlineAvailable: Boolean = false,
    private val scopeEngine: ScopeEngine = ScopeEngine(),
    private val renderPipeline: TransitRenderPipeline = TransitRenderPipeline(),
    private val transferIntelligence: TransferIntelligenceService = TransferIntelligenceService(),
) {

    val providers: AtlasProviders = providers

    fun capabilities(): AtlasCapabilities = AtlasCapabilities(
        staticTransit = providers.transitStatic != null,
        realtimeTransit = providers.transitRealtime != null,
        routing = providers.routing != null,
        radar = providers.radar != null,
        weatherAlerts = providers.weatherAlerts != null,
        offline = offlineAvailable,
    )

    /** Resolves continuous scope for a focus. */
    fun scope(focus: Focus? = null): ScopeState = scopeEngine.currentScope(focus)

    /** Renders a transit snapshot. Renderer-agnostic; the host supplies the renderer. */
    fun render(input: RenderInput): RenderSnapshot = renderPipeline.render(input)

    /** Plans a journey and scores its transfers when planning succeeds. */
    suspend fun planJourney(
        request: TripPlanRequest,
        realtimeUpdates: List<com.intellitrip.domain.TripUpdate> = emptyList(),
    ): JourneyOutcome {
        coroutineContext.ensureActive()
        val provider = providers.routing
            ?: return JourneyOutcome.Unavailable("No routing provider configured")
        return when (val result = provider.plan(request)) {
            is ProviderResult.Success -> JourneyOutcome.Planned(
                transferIntelligence.evaluate(result.data, realtimeUpdates, staticTransfers()).map { it.journey }
            )

            is ProviderResult.PartialResult -> {
                if (result.data.isNotEmpty()) {
                    JourneyOutcome.Planned(
                        transferIntelligence.evaluate(result.data, realtimeUpdates, staticTransfers()).map { it.journey }
                    )
                } else {
                    JourneyOutcome.Unavailable(
                        reason = describePartial(result.missing),
                        missing = result.missing,
                    )
                }
            }

            else -> JourneyOutcome.Unavailable(
                reason = describe(result),
                missing = describeFallbackMissing(result),
            )
        }
    }

    /**
     * Plans a journey within [timeout], converting an elapsed local deadline into
     * an unavailable timeout outcome while still propagating caller cancellation.
     */
    suspend fun planJourney(
        request: TripPlanRequest,
        timeout: Duration,
        realtimeUpdates: List<com.intellitrip.domain.TripUpdate> = emptyList(),
    ): JourneyOutcome {
        coroutineContext.ensureActive()
        return try {
            withTimeout(timeout) {
                planJourney(request, realtimeUpdates)
            }
        } catch (e: TimeoutCancellationException) {
            coroutineContext.ensureActive()
            JourneyOutcome.Unavailable(
                reason = "Planning timed out after $timeout",
                missing = listOf("timeout"),
            )
        }
    }

    /** Transfers scored for a set of journeys, with warnings. */
    fun evaluateTransfers(
        journeys: List<JourneyOption>,
        realtimeUpdates: List<com.intellitrip.domain.TripUpdate> = emptyList(),
        transfers: List<com.intellitrip.domain.Transfer> = emptyList(),
    ): List<JourneyReport> = transferIntelligence.evaluate(journeys, realtimeUpdates, transfers)

    /**
     * The feed's static transfers for the scorer (audit T3-m3).
     *
     * The scorer's `min_transfer_time` guard was dead because
     * [planJourney] always passed `emptyList()` as the transfers arg.
     * The static provider already serves the feed's transfers
     * ([TransitStaticProvider.transfers], backed by
     * `InMemoryStaticTransitProvider` in the app), so the real list
     * is fetched here. A missing static provider, a non-success
     * result, or a throwing provider falls back to `emptyList()`:
     * scoring degrades to the old behaviour instead of failing the
     * journey. Cancellation still propagates.
     */
    private suspend fun staticTransfers(): List<com.intellitrip.domain.Transfer> {
        val provider = providers.transitStatic ?: return emptyList()
        return try {
            when (val result = provider.transfers()) {
                is ProviderResult.Success -> result.data
                else -> emptyList()
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun describe(result: ProviderResult<*>): String = when (result) {
        is ProviderResult.NetworkFailure -> result.error.message ?: "network failure"
        is ProviderResult.MalformedResponse -> result.error.message ?: "malformed response"
        is ProviderResult.Unavailable -> result.error.message ?: "provider unavailable"
        is ProviderResult.RateLimited -> "rate limited"
        is ProviderResult.AuthFailure -> result.error.message ?: "authentication failure"
        is ProviderResult.Timeout -> result.error.message ?: "timeout"
        is ProviderResult.PartialResult -> describePartial(result.missing)
        else -> "no result"
    }

    private fun describePartial(missing: List<String>): String = when {
        "stops-within-walk-limit" in missing -> "No transit stops within walk limit"
        "arrive-by-unachievable" in missing -> "No transit trip arrives by requested time"
        missing.isNotEmpty() -> missing.joinToString(", ")
        else -> "no result"
    }

    private fun describeFallbackMissing(result: ProviderResult<*>): List<String> = when (result) {
        is ProviderResult.Timeout -> listOf("timeout")
        is ProviderResult.RateLimited -> listOf("rate-limited")
        is ProviderResult.NetworkFailure -> listOf("network-failure")
        is ProviderResult.Unavailable -> listOf("provider-unavailable")
        is ProviderResult.MalformedResponse -> listOf("malformed-response")
        is ProviderResult.AuthFailure -> listOf("auth-failure")
        is ProviderResult.PartialResult -> result.missing
        else -> emptyList()
    }
}

sealed interface JourneyOutcome {
    data class Planned(val journeys: List<JourneyOption>) : JourneyOutcome

    data class Unavailable(
        val reason: String,
        val missing: List<String> = emptyList(),
    ) : JourneyOutcome
}

/** Convenience accessor for realtime vehicle snapshots from the configured feed. */
fun TransitRealtimeProvider.vehicles(): kotlinx.coroutines.flow.Flow<ProviderResult<List<Vehicle>>> =
    vehiclePositions(com.intellitrip.domain.DataScope.DEFAULT_FEED)
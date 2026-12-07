package com.intellitrip.routing

import com.intellitrip.contracts.ProviderResult
import com.intellitrip.contracts.RoutingProvider
import com.intellitrip.domain.GeoPoint
import com.intellitrip.domain.JourneyOption
import com.intellitrip.domain.TripPlanRequest
import kotlinx.datetime.Instant
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days

/**
 * Hybrid routing: local first, remote for what local cannot answer.
 *
 * The local [StaticNetworkPlanner] runs first because it is instant, works offline
 * and keeps the user's origin and destination on the device. The remote provider is
 * consulted only when the local planner has nothing to offer, which in practice means
 * cross-agency trips and fare-aware itineraries.
 *
 * Degradation is explicit. If the remote call fails, the local result is returned
 * with the failure recorded in `missing` rather than being presented as if it were
 * complete, and the reverse if local is unavailable. Callers can always tell which
 * answers came from where.
 *
 * An optional [localFallback] (R8: the GraphHopper provider, JVM/Android only)
 * sits between local and remote: a second on-device engine, tried after the
 * local planner and before anything leaves the device. It is never the
 * primary, and it stays available in strict offline mode — [remoteFallback]
 * gates the remote only.
 */
class HybridRoutingProvider(
    private val local: RoutingProvider,
    private val remote: RoutingProvider,
    private val remoteFallback: Boolean = true,
    private val localFallback: RoutingProvider? = null,
    override val providerId: String = "hybrid",
) : RoutingProvider {

    override suspend fun plan(request: TripPlanRequest): ProviderResult<List<JourneyOption>> {
        coroutineContext.ensureActive()
        val localResult = try {
            local.plan(request)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            ProviderResult.Unavailable(
                com.intellitrip.contracts.ProviderError("Local planner failed", e),
            )
        }
        coroutineContext.ensureActive()

        val localJourneys = localResult.dataOrEmpty()
        if (localJourneys.isNotEmpty()) {
            return localResult
        }

        // Second local engine before any remote: on-device, so it is tried
        // even in strict offline mode and no coordinates leave the device.
        // A throwing fallback degrades like a throwing remote — it must not
        // take the whole plan down.
        var fallbackGap: String? = null
        val fallback = localFallback
        val fallbackResult = fallback?.let {
            try {
                it.plan(request)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                ProviderResult.Unavailable(
                    com.intellitrip.contracts.ProviderError("Local fallback planner failed", e),
                )
            }
        }
        coroutineContext.ensureActive()
        if (fallbackResult != null && fallback != null) {
            if (fallbackResult.dataOrEmpty().isNotEmpty()) {
                return fallbackResult
            }
            fallbackGap = "${fallback.providerId}-no-result"
        }

        // Nothing local. Only reach for the remote when allowed, and when there is a
        // request that could plausibly be satisfied by it.
        if (!remoteFallback) {
            if (fallbackGap == null) return localResult
            return ProviderResult.PartialResult(
                data = emptyList<JourneyOption>(),
                missing = localResult.missingOrNull() + fallbackGap,
                freshness = localResult.freshnessOrNull() ?: UNKNOWN_FRESHNESS,
            )
        }

        val remoteResult = try {
            remote.plan(request)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            ProviderResult.NetworkFailure(
                com.intellitrip.contracts.ProviderError("Remote planner failed", e),
            )
        }

        val remoteJourneys = remoteResult.dataOrEmpty()
        if (remoteJourneys.isEmpty()) {
            // Both empty. Report the local gap, noting the remote was also tried. A
            // failure carries no freshness, so a null there becomes an unknown-age
            // value rather than being dropped or faked as fresh.
            return ProviderResult.PartialResult(
                data = emptyList<JourneyOption>(),
                missing = localResult.missingOrNull() + listOfNotNull(fallbackGap) + "remote-routing-no-result",
                freshness = localResult.freshnessOrNull() ?: UNKNOWN_FRESHNESS,
            )
        }

        return ProviderResult.Success(
            data = remoteJourneys,
            freshness = remoteResult.freshnessOrNull() ?: UNKNOWN_FRESHNESS,
        )
    }
}

/**
 * Data carried by a result, whether or not it is complete. Every failure variant
 * carries no data, so this returns empty rather than throwing, letting the hybrid
 * provider treat "failed" and "found nothing" alike.
 */
internal fun ProviderResult<out List<JourneyOption>>.dataOrEmpty(): List<JourneyOption> = when (this) {
    is ProviderResult.Success -> data
    is ProviderResult.StaleSuccess -> data
    is ProviderResult.PartialResult -> data
    else -> emptyList()
}

internal fun ProviderResult<*>.missingOrNull(): List<String> =
    (this as? ProviderResult.PartialResult)?.missing ?: emptyList()

internal fun <T> ProviderResult<T>.freshnessOrNull(): com.intellitrip.contracts.FreshnessMetadata? =
    when (this) {
        is ProviderResult.Success -> freshness
        is ProviderResult.StaleSuccess -> freshness
        is ProviderResult.PartialResult -> freshness
        else -> null
    }

/**
 * Age is unbounded rather than zero: a result with no known source time is not
 * fresh, and reporting it as fresh would let the UI present unknown-age data as
 * current. This intentionally sits outside `StalenessModel` (offline module):
 * hybrid freshness is the `FreshnessMetadata` contract triple (source/fetch/
 * age), while `StalenessModel.Freshness` classifies cached entries — related,
 * not identical, so this stays conservative rather than importing offline.
 */
private val UNKNOWN_FRESHNESS = com.intellitrip.contracts.FreshnessMetadata(
    sourceTimestamp = Instant.DISTANT_PAST,
    fetchedAt = Instant.DISTANT_PAST,
    age = 365.days,
    providerId = "unknown",
)
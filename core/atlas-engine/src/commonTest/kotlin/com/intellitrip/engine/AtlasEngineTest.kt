package com.intellitrip.engine

import com.intellitrip.domain.FeedId
import com.intellitrip.domain.Focus
import com.intellitrip.domain.GeoPoint
import com.intellitrip.domain.JourneyOption
import com.intellitrip.domain.Leg
import com.intellitrip.domain.Transfer
import com.intellitrip.domain.TripPlanRequest
import com.intellitrip.contracts.ProviderError
import com.intellitrip.contracts.ProviderResult
import com.intellitrip.contracts.RoutingProvider
import com.intellitrip.contracts.TransitStaticProvider
import com.intellitrip.domain.Agency
import com.intellitrip.domain.AgencyId
import com.intellitrip.domain.Calendar
import com.intellitrip.domain.CalendarDate
import com.intellitrip.domain.FeedMetadata
import com.intellitrip.domain.Frequency
import com.intellitrip.domain.RealtimeStatus
import com.intellitrip.domain.Route
import com.intellitrip.domain.RouteKey
import com.intellitrip.domain.ScheduleRelationship
import com.intellitrip.domain.ServiceKey
import com.intellitrip.domain.Shape
import com.intellitrip.domain.Stop
import com.intellitrip.domain.StopKey
import com.intellitrip.domain.StopTime
import com.intellitrip.domain.GtfsServiceTime
import com.intellitrip.domain.TransferConfidence
import com.intellitrip.domain.TransferConnection
import com.intellitrip.domain.TransferType
import com.intellitrip.domain.Trip
import com.intellitrip.domain.TripKey
import com.intellitrip.domain.TripUpdate
import com.intellitrip.routing.RoutingNetwork
import com.intellitrip.routing.StaticNetworkPlanner
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class AtlasEngineTest {

    private val feedId = FeedId("metro-transit-regional")

    private fun network(): RoutingNetwork {
        val zone = TimeZone.of("America/Chicago")
        val agency = com.intellitrip.domain.Agency(
            id = com.intellitrip.domain.AgencyId("metro-transit-regional/1"),
            feedId = feedId,
            name = "Metro Transit",
            url = null,
            timezone = zone,
            lang = null,
            phone = null,
            fareUrl = null,
            email = null,
        )
        val route = Route(RouteKey(feedId, "901"), agency.id, "A", "Blue Line", null, 0, null, null, null, null)
        val stops = listOf(
            Stop(StopKey(feedId, "S1"), "S1", "First", null, GeoPoint(44.9778, -93.2650), null, 0, null, null),
            Stop(StopKey(feedId, "S2"), "S2", "Second", null, GeoPoint(44.9900, -93.2650), null, 0, null, null),
        )
        val trip = Trip(
            key = TripKey(feedId, "T1"),
            routeKey = route.key,
            serviceKey = ServiceKey(feedId, "SVC"),
            headsign = null,
            directionId = 0,
            blockId = null,
            shapeKey = null,
            wheelchairAccessible = null,
        )
        val times = listOf(
            StopTime(TripKey(feedId, "T1"), StopKey(feedId, "S1"), 1, GtfsServiceTime.parse("08:00:00"), GtfsServiceTime.parse("08:00:00"), null, null, null, null),
            StopTime(TripKey(feedId, "T1"), StopKey(feedId, "S2"), 2, GtfsServiceTime.parse("08:10:00"), GtfsServiceTime.parse("08:10:00"), null, null, null, null),
        )
        return RoutingNetwork(
            feedId = feedId,
            metadata = com.intellitrip.domain.FeedMetadata(feedId, null, null, null, "1", "hash", Instant.DISTANT_PAST, null, null, null),
            routes = listOf(route),
            stops = stops,
            trips = listOf(trip),
            stopTimes = times,
        )
    }

    @Test
    fun engineWorksWithNoProviders() {
        val engine = AtlasEngine(feedId)
        val capabilities = engine.capabilities()
        assertTrue(!capabilities.staticTransit)
        assertTrue(!capabilities.realtimeTransit)
        assertTrue(!capabilities.routing)
    }

    @Test
    fun scopeIsAvailableWithoutAnyProvider() {
        val engine = AtlasEngine(feedId)
        val scope = engine.scope(Focus.Radius(GeoPoint(44.9778, -93.2650), 805.0))
        assertNotNull(scope.dataScope)
        assertTrue(scope.renderScope.maxRenderedVehicles > 0)
    }

    @Test
    fun routingIsUnavailableWithoutProvider() {
        val engine = AtlasEngine(feedId)
        val outcome = kotlinx.coroutines.runBlocking {
            engine.planJourney(
                TripPlanRequest(
                    origin = GeoPoint(44.9778, -93.2650),
                    destination = GeoPoint(44.99, -93.2650),
                    departAt = Clock.System.now(),
                    arriveBy = null,
                    maxTransfers = 0,
                )
            )
        }
        assertIs<JourneyOutcome.Unavailable>(outcome)
    }

    @Test
    fun injectedRoutingProviderIsUsed() {
        val planner = StaticNetworkPlanner(network())
        val engine = AtlasEngine(feedId, AtlasProviders(routing = planner))
        val outcome = kotlinx.coroutines.runBlocking {
            engine.planJourney(
                TripPlanRequest(
                    origin = GeoPoint(44.9778, -93.2650),
                    destination = GeoPoint(44.99, -93.2650),
                    departAt = LocalDateTime(2026, 10, 5, 7, 0).toInstant(TimeZone.of("America/Chicago")),
                    arriveBy = null,
                    maxTransfers = 0,
                )
            )
        }
        assertIs<JourneyOutcome.Planned>(outcome)
        assertTrue(outcome.journeys.isNotEmpty())
        val journey = outcome.journeys.first()
        assertTrue(journey.legs.any { it is Leg.Transit })
    }

    @Test
    fun routingProviderIsReplaceable() {
        val failing = object : RoutingProvider {
            override val providerId = "stub"
            override suspend fun plan(request: TripPlanRequest) =
                ProviderResult.Unavailable(com.intellitrip.contracts.ProviderError("no service"))
        }
        val engine = AtlasEngine(feedId, AtlasProviders(routing = failing))
        val outcome = kotlinx.coroutines.runBlocking {
            engine.planJourney(
                TripPlanRequest(GeoPoint(44.9, -93.2), GeoPoint(44.99, -93.26), null, null, 0)
            )
        }
        assertIs<JourneyOutcome.Unavailable>(outcome)
    }

    @Test
    fun renderIsRendererAgnostic() {
        val engine = AtlasEngine(feedId)
        val snapshot = engine.render(
            com.intellitrip.map.RenderInput(
                camera = com.intellitrip.map.CameraView(
                    bounds = com.intellitrip.domain.LatLngBounds(
                        GeoPoint(44.9, -93.3),
                        GeoPoint(45.0, -93.1),
                    ),
                    zoom = 15.0,
                ),
                vehicles = emptyList(),
                stops = emptyList(),
                shapes = emptyList(),
                snapshotAt = Instant.DISTANT_PAST,
            )
        )
        assertEquals(com.intellitrip.domain.ZoomBucket.INDIVIDUAL, snapshot.zoomBucket)
    }

    @Test
    fun transferEvaluationIsExposed() {
        val engine = AtlasEngine(feedId)
        val reports = engine.evaluateTransfers(emptyList<JourneyOption>(), emptyList<TripUpdate>())
        assertTrue(reports.isEmpty())
    }

    // ---- Audit T3-m3: the scorer gets the feed's real transfers ----

    /** One two-leg journey whose transfer buffer is 120 s at stop S2. */
    private fun tightTransferJourney(): JourneyOption {
        val zone = TimeZone.of("America/Chicago")
        val arriving = Leg.Transit(
            agencyId = AgencyId("metro-transit-regional/1"),
            routeKey = RouteKey(feedId, "901"),
            tripKey = TripKey(feedId, "T1"),
            serviceDate = null,
            fromStopKey = StopKey(feedId, "S1"),
            toStopKey = StopKey(feedId, "S2"),
            departure = LocalDateTime(2026, 10, 5, 8, 0).toInstant(zone),
            arrival = LocalDateTime(2026, 10, 5, 8, 10).toInstant(zone),
            vehicleKey = null,
            realtimeStatus = RealtimeStatus.SCHEDULED,
            delaySeconds = null,
            scheduledDeparture = LocalDateTime(2026, 10, 5, 8, 0).toInstant(zone),
            scheduledArrival = LocalDateTime(2026, 10, 5, 8, 10).toInstant(zone),
            duration = 10.minutes,
        )
        val departing = Leg.Transit(
            agencyId = AgencyId("metro-transit-regional/1"),
            routeKey = RouteKey(feedId, "5"),
            tripKey = TripKey(feedId, "T2"),
            serviceDate = null,
            fromStopKey = StopKey(feedId, "S2"),
            toStopKey = StopKey(feedId, "S3"),
            departure = LocalDateTime(2026, 10, 5, 8, 12).toInstant(zone),
            arrival = LocalDateTime(2026, 10, 5, 8, 22).toInstant(zone),
            vehicleKey = null,
            realtimeStatus = RealtimeStatus.SCHEDULED,
            delaySeconds = null,
            scheduledDeparture = LocalDateTime(2026, 10, 5, 8, 12).toInstant(zone),
            scheduledArrival = LocalDateTime(2026, 10, 5, 8, 22).toInstant(zone),
            duration = 10.minutes,
        )
        return JourneyOption(
            id = "tight",
            legs = listOf(arriving, departing),
            transfers = listOf(
                TransferConnection(
                    arrivingLeg = arriving,
                    departingLeg = departing,
                    transferStop = StopKey(feedId, "S2"),
                    scheduledBuffer = 120.seconds,
                    predictedBuffer = null,
                    walkingDuration = null,
                    confidence = TransferConfidence.SCHEDULED_UNKNOWN,
                    rationale = "test fixture",
                ),
            ),
            departure = LocalDateTime(2026, 10, 5, 8, 0).toInstant(zone),
            arrival = LocalDateTime(2026, 10, 5, 8, 22).toInstant(zone),
        )
    }

    private fun freshUpdate(tripId: String) = TripUpdate(
        tripKey = TripKey(feedId, tripId),
        routeKey = RouteKey(feedId, "R"),
        vehicleKey = null,
        directionId = null,
        startDate = null,
        startTime = null,
        timestamp = Clock.System.now() - 10.seconds,
        scheduleRelationship = ScheduleRelationship.SCHEDULED,
        stopTimeUpdates = emptyList(),
    )

    /** A static provider whose only real answer is [transfersResult]. */
    private fun staticProvider(
        transfersResult: ProviderResult<List<Transfer>>,
    ) = object : TransitStaticProvider {
        private fun <T> unavailable(): ProviderResult<T> =
            ProviderResult.Unavailable(ProviderError("no static data"))

        override suspend fun agencies(): ProviderResult<List<Agency>> = unavailable()
        override suspend fun routes(agencyId: AgencyId?): ProviderResult<List<Route>> = unavailable()
        override suspend fun stops(agencyId: AgencyId?): ProviderResult<List<Stop>> = unavailable()
        override suspend fun trips(routeKey: RouteKey?): ProviderResult<List<Trip>> = unavailable()
        override suspend fun stopTimes(tripKey: TripKey): ProviderResult<List<StopTime>> = unavailable()
        override suspend fun calendar(): ProviderResult<List<Calendar>> = unavailable()
        override suspend fun calendarDates(): ProviderResult<List<CalendarDate>> = unavailable()
        override suspend fun shapes(routeKey: RouteKey?): ProviderResult<List<Shape>> = unavailable()
        override suspend fun frequencies(): ProviderResult<List<Frequency>> = unavailable()
        override suspend fun transfers(): ProviderResult<List<Transfer>> = transfersResult
        override suspend fun feedMetadata(): ProviderResult<FeedMetadata> = unavailable()
    }

    private fun routingStub(journey: JourneyOption) = object : RoutingProvider {
        override val providerId = "stub"
        override suspend fun plan(request: TripPlanRequest): ProviderResult<List<JourneyOption>> =
            ProviderResult.Success(
                listOf(journey),
                com.intellitrip.contracts.FreshnessMetadata(
                    Clock.System.now(), Clock.System.now(), kotlin.time.Duration.ZERO, "stub",
                ),
            )
    }

    private fun planRequest() = TripPlanRequest(
        origin = GeoPoint(44.9778, -93.2650),
        destination = GeoPoint(44.99, -93.2650),
        departAt = Clock.System.now(),
        arriveBy = null,
        maxTransfers = 2,
    )

    @Test
    fun planJourneyScoresTransfersAgainstStaticMinTransferTime() = runTest {
        // The feed says S2 needs 300 s; the journey allows 120 s.
        // With the real transfers list the scorer's guard fires (LOW);
        // with the old emptyList() it could only say "tight" (MEDIUM).
        val transfers = ProviderResult.Success(
            listOf(
                Transfer(
                    fromStopKey = StopKey(feedId, "S2"),
                    toStopKey = StopKey(feedId, "S2"),
                    type = TransferType.TIMED,
                    minTransferSeconds = 300,
                ),
            ),
            com.intellitrip.contracts.FreshnessMetadata(
                Clock.System.now(), Clock.System.now(), kotlin.time.Duration.ZERO, "stub",
            ),
        )
        val engine = AtlasEngine(
            feedId,
            AtlasProviders(
                routing = routingStub(tightTransferJourney()),
                transitStatic = staticProvider(transfers),
            ),
        )
        val outcome = engine.planJourney(
            planRequest(),
            realtimeUpdates = listOf(freshUpdate("T1"), freshUpdate("T2")),
        )
        val journey = assertIs<JourneyOutcome.Planned>(outcome).journeys.single()
        val connection = journey.transfers.single()
        assertEquals(TransferConfidence.LOW, connection.confidence)
        assertTrue(
            connection.rationale?.contains("minimum transfer time") == true,
            "rationale was: ${connection.rationale}",
        )
    }

    @Test
    fun planJourneyStillPlansWhenStaticTransfersFail() = runTest {
        // A failing static provider degrades scoring to the old
        // behaviour (MEDIUM "tight") instead of failing the journey.
        val engine = AtlasEngine(
            feedId,
            AtlasProviders(
                routing = routingStub(tightTransferJourney()),
                transitStatic = staticProvider(
                    ProviderResult.Unavailable(ProviderError("static feed down")),
                ),
            ),
        )
        val outcome = engine.planJourney(
            planRequest(),
            realtimeUpdates = listOf(freshUpdate("T1"), freshUpdate("T2")),
        )
        val journey = assertIs<JourneyOutcome.Planned>(outcome).journeys.single()
        val connection = journey.transfers.single()
        assertEquals(TransferConfidence.MEDIUM, connection.confidence)
        assertTrue(
            // 120 s sits exactly on the scorer's 2-minute tight threshold
            // (buffer < tightBuffer is false), so the no-transfer fallback
            // reports the plain MEDIUM buffer rationale, not "Tight ...".
            connection.rationale?.contains("Transfer buffer of 120s") == true,
            "rationale was: ${connection.rationale}",
        )
    }

    @Test
    fun offlineIsAbsentWithoutFlag() {
        val engine = AtlasEngine(feedId)
        assertEquals(false, engine.capabilities().offline)
    }

    @Test
    fun offlineIsReportedWhenFlagSet() {
        val engine = AtlasEngine(feedId, offlineAvailable = true)
        assertEquals(true, engine.capabilities().offline)
    }

    @Test
    fun partialResultMissingStopsPreservedInUnavailableOutcome() = runTest {
        val planner = StaticNetworkPlanner(network())
        val engine = AtlasEngine(feedId, AtlasProviders(routing = planner))
        val outcome = engine.planJourney(
            TripPlanRequest(
                origin = GeoPoint(45.50, -94.00),
                destination = GeoPoint(44.99, -93.2650),
                departAt = LocalDateTime(2026, 10, 5, 7, 0).toInstant(TimeZone.of("America/Chicago")),
                arriveBy = null,
                maxTransfers = 0,
            )
        )
        val unavailable = assertIs<JourneyOutcome.Unavailable>(outcome)
        assertTrue(unavailable.missing.contains("stops-within-walk-limit"))
        assertTrue(unavailable.missing.contains("no-origin-stops-within-walk-limit"))
        assertTrue(unavailable.reason.contains("stops", ignoreCase = true))
    }

    @Test
    fun partialResultArriveByUnachievablePreservedInUnavailableOutcome() = runTest {
        val planner = StaticNetworkPlanner(network())
        val engine = AtlasEngine(feedId, AtlasProviders(routing = planner))
        val zone = TimeZone.of("America/Chicago")
        val outcome = engine.planJourney(
            TripPlanRequest(
                origin = GeoPoint(44.9778, -93.2650),
                destination = GeoPoint(44.9900, -93.2650),
                departAt = LocalDateTime(2026, 10, 5, 7, 0).toInstant(zone),
                arriveBy = LocalDateTime(2026, 10, 5, 7, 30).toInstant(zone),
                maxTransfers = 0,
            )
        )
        val unavailable = assertIs<JourneyOutcome.Unavailable>(outcome)
        assertTrue(unavailable.missing.contains("arrive-by-unachievable"))
        assertTrue(unavailable.reason.contains("arrives by", ignoreCase = true))
    }

    @Test
    fun timeoutOverloadReturnsUnavailableTimeoutWhileCallerCancellationPropagates() = runTest {
        val slowProvider = object : RoutingProvider {
            override val providerId = "slow"
            override suspend fun plan(request: TripPlanRequest): ProviderResult<List<JourneyOption>> {
                kotlinx.coroutines.delay(5.seconds)
                return ProviderResult.Success(
                    emptyList(),
                    com.intellitrip.contracts.FreshnessMetadata(
                        Instant.DISTANT_PAST, Instant.DISTANT_PAST, kotlin.time.Duration.ZERO, "slow",
                    ),
                )
            }
        }
        val engine = AtlasEngine(feedId, AtlasProviders(routing = slowProvider))
        val request = TripPlanRequest(GeoPoint(44.9778, -93.2650), GeoPoint(44.99, -93.2650), null, null, 0)

        val timedOut = engine.planJourney(request, timeout = 25.milliseconds)
        val unavailable = assertIs<JourneyOutcome.Unavailable>(timedOut)
        assertTrue(unavailable.missing.contains("timeout"))
        assertTrue(unavailable.reason.contains("timed out", ignoreCase = true))

        val started = CompletableDeferred<Unit>()
        val gatedProvider = object : RoutingProvider {
            override val providerId = "gated"
            override suspend fun plan(request: TripPlanRequest): ProviderResult<List<JourneyOption>> {
                started.complete(Unit)
                kotlinx.coroutines.awaitCancellation()
            }
        }
        val gatedEngine = AtlasEngine(feedId, AtlasProviders(routing = gatedProvider))
        var caughtCancellation: CancellationException? = null
        val job = launch {
            try {
                gatedEngine.planJourney(request, timeout = 5.seconds)
            } catch (e: CancellationException) {
                caughtCancellation = e
                throw e
            }
        }
        started.await()
        job.cancel()
        job.join()
        assertNotNull(caughtCancellation)
        assertFailsWith<CancellationException> { throw caughtCancellation!! }
    }

}
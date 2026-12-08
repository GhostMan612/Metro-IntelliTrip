package com.intellitrip

import android.Manifest
import android.app.Application
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import com.intellitrip.domain.GeoPoint
import com.intellitrip.domain.Leg
import com.intellitrip.gtfs.GtfsFeedAcquirer
import com.intellitrip.gtfs.RefreshOutcome
import com.intellitrip.gtfs.StaticFeedRefresher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/**
 * ViewModel-level wiring test for the arrival cue (audit T4-m1, Plan R).
 *
 * Plan R (#48) latched the cue to once per journey by making the location loop
 * call the already-tested pure gate [ArrivalGate.shouldCue] and setting
 * `arrivalCuedJourneyId` on first cue, but shipped with no test driving a real
 * planned journey + simulated GPS fixes through the ViewModel. This test is
 * that follow-up: it plans a real journey on the bundled debug feed and feeds
 * simulated fixes through the real `LocationManager` listener path, asserting
 * on the latch state via the ViewModel's internal [IntelliTripViewModel.cuedArrivalJourneyId]
 * probe (Plan O precedent).
 *
 * What is asserted here — the cue STATE / latch behaviour:
 * 1. the cue fires exactly once on first entry inside the radius with a fresh
 *    high-accuracy fix;
 * 2. subsequent fixes inside the radius do NOT re-fire;
 * 3. planning a new journey, and selecting a different journey, re-arm the cue;
 * 4. a fresh-but-coarse fix inside the radius does NOT cue (the gate's
 *    high-accuracy requirement, wired through the ViewModel).
 *
 * Not covered here, device-only: that the tone actually sounds and the device
 * actually vibrates ([com.intellitrip.ui.ArrivalCue.playIfAllowed] wraps both
 * in `runCatching`, and no JVM harness can hear a tone). The latch is set
 * before the cue plays, so a silent device still latches exactly once.
 *
 * Mechanics: the Main dispatcher is the paused Robolectric main looper, so
 * [idleMain] runs ViewModel jobs up to their first suspension, while the feed
 * load and the planner run on real IO/Default threads. [waitUntil] therefore
 * alternates idling the main looper with short sleeps until state settles.
 * Planning time is pinned to the same in-service instant the instrumented
 * rider test uses (`2026-10-05T12:00:00Z`), so the test does not depend on
 * the wall clock or on the debug feed's 2026 service calendar.
 */
@RunWith(RobolectricTestRunner::class)
class ArrivalCueWiringTest {

    private fun idleMain() = shadowOf(Looper.getMainLooper()).idle()

    /** Polls the paused main looper until [check] holds; fails loudly on timeout. */
    private fun waitUntil(what: String, timeoutMs: Long = 30_000, check: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (true) {
            idleMain()
            if (check()) return
            if (System.currentTimeMillis() >= deadline) fail("$what did not settle within ${timeoutMs}ms")
            Thread.sleep(100)
        }
    }

    private fun createModel(): IntelliTripViewModel {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val host = AtlasHost(context)
        seedDebugFeed(host)
        return IntelliTripViewModel(host)
    }

    /**
     * Seeds the bundled debug feed straight into [host]'s snapshot store,
     * before the ViewModel is constructed — the same [StaticFeedRefresher]
     * call, payload bytes and ETag that [AtlasHost.seedDebugFeedIfNeeded]
     * uses, minus its `FLAG_DEBUGGABLE` gate.
     *
     * The payload lives in test resources
     * (`app/src/test/resources/offline/debug-gtfs.zip`, byte-identical to
     * the debug-variant asset at
     * `app/src/debug/assets/offline/debug-gtfs.zip`) and is loaded through
     * the test classloader — NOT through `context.assets`. The release
     * `main` assets copy was deleted (it shipped dead in the release APK:
     * the production seed path is gated on `FLAG_DEBUGGABLE`, so release
     * never read it), and `app/src/test/assets` is not an option either:
     * PR #60 round 4 proved it is not merged into the variant assets
     * Robolectric reads. Test resources on the test classpath are the
     * mechanism that works for both debug and release unit-test variants.
     * The `sourceUrl` label `asset://offline/debug-gtfs.zip` is kept as
     * the traceability label for the payload's origin; only the loading
     * path moved.
     *
     * Why not the gate: the production seed path only runs for debuggable
     * apps, and release unit tests run against a non-debuggable application.
     * Round 2 flipped the flag on the test application before constructing
     * the ViewModel, but it had no effect — CI run 47754484704 (head
     * 351e4744, with the flip) failed exactly like the run before it: all
     * four tests timed out at waitUntil("debug feed load"), line 68. The
     * flip is therefore removed, not stacked: an ineffective mutation would
     * only mislead the next reader into thinking the gate is the mechanism.
     * Seeding here keeps the production gate untouched and the snapshot the
     * ViewModel loads identical; the ViewModel's own init block still runs
     * its (now no-op) seed check and loads the feed from the store, so the
     * wiring under test is unchanged. A seed failure fails fast here with
     * the outcome attached, instead of surfacing as a 30 s waitUntil
     * timeout per test.
     */
    private fun seedDebugFeed(host: AtlasHost) {
        if (host.snapshotStore.activeSnapshot(host.feedId) != null) return
        val payload = javaClass.classLoader
            ?.getResourceAsStream("offline/debug-gtfs.zip")
            ?.use { it.readBytes() }
            ?: error(
                "test resource offline/debug-gtfs.zip is missing from " +
                    "app/src/test/resources — the debug feed payload must be " +
                    "byte-identical to app/src/debug/assets/offline/debug-gtfs.zip",
            )
        val transport = GtfsFeedAcquirer.HttpTransport {
            GtfsFeedAcquirer.HttpResponse(200, payload, mapOf("ETag" to "debug"))
        }
        val refresher = StaticFeedRefresher(
            feedId = host.feedId,
            sourceUrl = "asset://offline/debug-gtfs.zip",
            acquirer = GtfsFeedAcquirer(transport = transport),
            store = host.snapshotStore,
        )
        val outcome = runBlocking(Dispatchers.IO) { refresher.refresh() }
        check(outcome is RefreshOutcome.Activated) { "debug feed seed failed: $outcome" }
    }

    /** Grants location permission and enables GPS, as [LifecycleGateTest] does. */
    private fun enableLocation() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        val manager = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        shadowOf(manager).setProviderEnabled(LocationManager.GPS_PROVIDER, true)
    }

    private fun locationManager(): LocationManager {
        val app = ApplicationProvider.getApplicationContext<Application>()
        return app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    }

    /** Creates a model and waits for the debug feed the init block seeds. */
    private fun createModelWithFeed(): IntelliTripViewModel {
        val model = createModel()
        waitUntil("debug feed load") { model.state.value.staticFeed != null }
        val feed = model.state.value.staticFeed!!
        assertEquals(
            "expected the bundled debug feed (2 stops: origin + destination)",
            2,
            feed.stops.size,
        )
        return model
    }

    /** Plans a real journey at the pinned in-service instant and waits for it. */
    private fun planJourney(model: IntelliTripViewModel) {
        model.setPlanningTime(Instant.parse("2026-10-05T12:00:00Z"))
        model.planJourney()
        waitUntil("planning") {
            !model.state.value.planning && model.state.value.journeys.isNotEmpty()
        }
        assertNotNull("a journey should be drawn", model.state.value.activeJourney())
    }

    /** Starts location following and waits until the collection job is running. */
    private fun startFollowing(model: IntelliTripViewModel) {
        model.onLocateMe(true)
        waitUntil("location collection") { model.isLocationActive }
    }

    /**
     * The destination the location loop cues for, resolved exactly the way the
     * loop does: the last leg's alight stop (transit) or its endpoint (walk).
     */
    private fun destinationOf(model: IntelliTripViewModel): GeoPoint {
        val state = model.state.value
        val journey = state.activeJourney() ?: error("no active journey to cue for")
        val last = journey.legs.lastOrNull() ?: error("journey has no legs")
        return when (last) {
            is Leg.Transit ->
                state.staticFeed?.stops?.firstOrNull { it.key == last.toStopKey }?.location
                    ?: error("alight stop ${last.toStopKey} not in feed")
            is Leg.WalkLeg -> last.to
            is Leg.Other -> error("cannot cue for an ${last.label} leg")
        }
    }

    private var nextElapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()

    /**
     * Delivers one simulated GPS fix to the registered `LocationManager`
     * listener and runs the main looper so the location loop collects it.
     *
     * The timestamp is "now" and the accuracy is the caller's, so the caller
     * controls exactly which side of the gate's fresh/high-accuracy lines the
     * fix falls on.
     *
     * Robolectric's `ShadowLocationManager` enforces the request's minTime /
     * minDistance (the provider requests 5 s / 5 m) in
     * `LocationTransport.invokeOnLocations`, using
     * `Location.elapsedRealtimeNanos` and the distance from the last delivered
     * fix — a fix that is too soon or too close is silently dropped (only a
     * `Log.w`). A `Location` built without `elapsedRealtimeNanos` reports 0,
     * so every fix after the first was dropped as "too fast" and the cue never
     * saw a second fix (CI run 47750164732: all four tests failed at the
     * first assertion expecting a cue). Each simulated fix therefore advances
     * the elapsed-realtime clock by 10 s, past the 5 s minTime; callers that
     * need a second fix delivered at the same stop use [near] for a point a
     * few metres away, past the 5 m minDistance.
     */
    private fun simulateFix(point: GeoPoint, accuracyMeters: Float) {
        nextElapsedRealtimeNanos += 10_000_000_000L // 10 s > the provider's 5 s minTime
        val location = Location(LocationManager.GPS_PROVIDER).apply {
            latitude = point.lat
            longitude = point.lon
            time = System.currentTimeMillis()
            elapsedRealtimeNanos = nextElapsedRealtimeNanos
            accuracy = accuracyMeters
        }
        shadowOf(locationManager()).simulateLocation(location)
        idleMain()
    }

    /**
     * A point ~11 m north of [point]: far enough from a previous fix at
     * [point] to be delivered past the provider's 5 m minDistance, still well
     * inside the 100 m cue radius.
     */
    private fun near(point: GeoPoint) = GeoPoint(point.lat + 0.0001, point.lon)

    @Test
    fun cueFiresOnceOnEntryAndNotAgainInsideRadius() {
        enableLocation()
        val model = createModelWithFeed()
        planJourney(model)
        startFollowing(model)
        val journey = model.state.value.activeJourney()!!
        val dest = destinationOf(model)

        // A fresh high-accuracy fix far from the destination must not cue.
        // The origin stop is ~8.6 km from the destination stop.
        simulateFix(GeoPoint(DEFAULT_LAT, DEFAULT_LON), 10f)
        assertNull("far fix must not cue", model.cuedArrivalJourneyId)

        // First entry inside the radius cues exactly once.
        simulateFix(dest, 10f)
        assertEquals("first fix inside radius should cue", journey.id, model.cuedArrivalJourneyId)

        // Standing inside the radius must not re-ring on every GPS fix. The
        // same-spot fix is dropped by the shadow's 5 m min-distance filter —
        // the real platform applies the same filter — so the 11 m fix is the
        // delivered in-radius fix that proves the latch held.
        simulateFix(dest, 10f)
        simulateFix(GeoPoint(dest.lat + 0.0001, dest.lon), 10f)
        assertEquals(
            "subsequent fixes inside the radius must not re-fire the cue",
            journey.id,
            model.cuedArrivalJourneyId,
        )
    }

    @Test
    fun replanningRearmsTheCue() {
        enableLocation()
        val model = createModelWithFeed()
        planJourney(model)
        startFollowing(model)
        val dest = destinationOf(model)

        simulateFix(dest, 10f)
        assertNotNull("first plan should cue", model.cuedArrivalJourneyId)

        // A new plan is a new arrival opportunity: the reset in planJourney is
        // synchronous, so the latch clears before the new plan even lands.
        model.planJourney()
        assertNull("re-planning must clear the latch", model.cuedArrivalJourneyId)
        waitUntil("re-planning") {
            !model.state.value.planning && model.state.value.journeys.isNotEmpty()
        }

        // A few metres from the first fix's destination so the shadow delivers
        // it (5 m min-distance); still inside the radius, so the re-planned
        // journey cues again.
        simulateFix(near(destinationOf(model)), 10f)
        assertEquals(
            "re-planned journey should cue again",
            model.state.value.activeJourney()!!.id,
            model.cuedArrivalJourneyId,
        )
    }

    @Test
    fun selectingADifferentJourneyReArmsTheCue() {
        enableLocation()
        val model = createModelWithFeed()
        planJourney(model)
        startFollowing(model)
        val dest = destinationOf(model)
        val firstId = model.state.value.activeJourney()!!.id

        simulateFix(dest, 10f)
        assertEquals(firstId, model.cuedArrivalJourneyId)

        val others = model.state.value.journeys.filter { it.id != firstId }
        if (others.isNotEmpty()) {
            val otherId = others.first().id
            model.selectJourney(otherId)
            assertNull("selecting a different journey must clear the latch", model.cuedArrivalJourneyId)
            simulateFix(near(destinationOf(model)), 10f)
            assertEquals(
                "the newly selected journey should cue",
                otherId,
                model.cuedArrivalJourneyId,
            )
        } else {
            // Single-journey plan: there is nothing else to select, so the
            // guard in selectJourney must leave the latch alone instead.
            model.selectJourney(firstId)
            assertEquals(
                "re-selecting the same journey must not clear the latch",
                firstId,
                model.cuedArrivalJourneyId,
            )
        }
    }

    @Test
    fun coarseFixInsideRadiusDoesNotCue() {
        enableLocation()
        val model = createModelWithFeed()
        planJourney(model)
        startFollowing(model)
        val dest = destinationOf(model)

        // Fresh but coarse (200 m): inside the radius, but not evidence of
        // arrival — the gate requires high accuracy (<= 50 m).
        simulateFix(dest, 200f)
        assertNull("coarse fix inside the radius must not cue", model.cuedArrivalJourneyId)

        // A tight fix a few metres from the coarse one (so the shadow delivers
        // it past the 5 m min-distance) then cues, proving the coarse fix
        // did not consume the one shot.
        simulateFix(near(dest), 10f)
        assertEquals(
            "tight fix should still cue after a coarse one",
            model.state.value.activeJourney()!!.id,
            model.cuedArrivalJourneyId,
        )
    }
}

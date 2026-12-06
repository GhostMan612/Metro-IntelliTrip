package com.intellitrip

import android.Manifest
import android.app.Application
import android.content.Context
import android.location.LocationManager
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/**
 * Lifecycle gate for background work (audit M15/M16, Plan O), exercised
 * against the real ViewModel under Robolectric.
 *
 * The Main dispatcher is the paused Robolectric main looper, so [idleMain]
 * runs a launched job up to its first suspension (the 15 s poll delay, or
 * the location flow's awaitClose) without advancing time far enough to fire
 * a real HTTP request or deliver a fix. Job activity is observed through the
 * ViewModel's internal [IntelliTripViewModel.isRefreshActive] /
 * [IntelliTripViewModel.isLocationActive] probes.
 *
 * Not covered here, device-only: that backgrounding actually stops RT HTTP
 * traffic and GPS updates on a real device, battery impact, and the MapCanvas
 * glide loop issuing no `pipeline.render` while stopped (Compose, no JVM
 * test harness in this module). See the device-verification checklists spec.
 */
@RunWith(RobolectricTestRunner::class)
class LifecycleGateTest {

    private fun idleMain() = shadowOf(Looper.getMainLooper()).idle()

    private fun createModel(): IntelliTripViewModel {
        val context = ApplicationProvider.getApplicationContext<Application>()
        return IntelliTripViewModel(AtlasHost(context))
    }

    @Test
    fun backgroundStopsAutoRefreshAndForegroundResumesIt() {
        val model = createModel()
        idleMain()
        model.toggleAutoRefresh()
        idleMain()

        assertTrue("refresh poll should be running after toggle-on", model.isRefreshActive)
        assertTrue(model.state.value.autoRefresh)

        model.onBackground()
        assertFalse("refresh poll should stop on background", model.isRefreshActive)
        assertTrue(
            "auto-refresh intent should survive backgrounding",
            model.state.value.autoRefresh,
        )

        model.onForeground()
        idleMain()
        assertTrue(
            "refresh poll should resume on foreground without user action",
            model.isRefreshActive,
        )
    }

    @Test
    fun toggleOnWhileBackgroundedStartsNothingUntilForeground() {
        val model = createModel()
        idleMain()
        model.onBackground()
        model.toggleAutoRefresh()
        idleMain()

        assertTrue(model.state.value.autoRefresh)
        assertFalse("no poll should run while backgrounded", model.isRefreshActive)

        model.onForeground()
        idleMain()
        assertTrue(model.isRefreshActive)
    }

    @Test
    fun backgroundStopsLocationFollowingAndForegroundDoesNotResumeIt() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        val manager = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        shadowOf(manager).setProviderEnabled(LocationManager.GPS_PROVIDER, true)

        val model = createModel()
        idleMain()
        model.onLocateMe(true)
        idleMain()
        assertTrue(
            "location collection should be running after Locate Me",
            model.isLocationActive,
        )

        model.onBackground()
        assertFalse("GPS updates should stop on background", model.isLocationActive)

        model.onForeground()
        idleMain()
        assertFalse(
            "following should not auto-resume on foreground; rider re-taps Locate Me",
            model.isLocationActive,
        )
    }
}

package com.intellitrip

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * QA-M14 rotation / config-change resilience (Testing & QA Masterbook, Pack 9 callout).
 *
 * Pattern the book prescribes: `ActivityScenario.recreate()` + `rememberSaveable`,
 * with zero duplicate collectors after recreation. The rider surface holds its
 * navigation state in `rememberSaveable` (`MainActivity.destination`,
 * `departuresOpen`, `advancedSheet`) and the peek sheets in `MapChrome.sheet`;
 * the `IntelliTripViewModel` itself is activity-scoped, so it is retained across
 * a configuration change and its `AppState` (including the auto-refresh intent)
 * survives with it.
 *
 * What this file proves, through the real `MainActivity` on a device:
 * - the selected destination (Saved / More) is still selected after `recreate()`;
 * - the Plan sheet opened from navigation is still open after `recreate()`;
 * - the Data sheet opened from More ("Data and layers") and from the Transit
 *   filter chip is still open after `recreate()` — these two fail without the
 *   `remember` -> `rememberSaveable` fixes in `MainActivity.advancedSheet` and
 *   `MapChrome.sheet` shipped with this change;
 * - the Plan O lifecycle gate does not double-start the realtime poll: the same
 *   ViewModel instance is retained, its refresh job is active after each
 *   recreation, stops on background, and restarts exactly once on foreground.
 *   (Job *count* is observed as the `isRefreshActive` probe plus instance
 *   identity; the single-start guard itself — `refreshJob == null` in
 *   `onForeground()` — is unit-covered by `LifecycleGateTest`.)
 *
 * Deliberately NOT covered here, with reasons:
 * - The nearby-departures sheet (`departuresOpen`) is `rememberSaveable` but has
 *   no reachable UI trigger: `MainActivity` passes `onToggleDepartures` to
 *   `MapChrome`, which declares the parameter and never calls it, so no rider
 *   action can open the sheet to set the state a recreation would have to
 *   preserve. That dead toggle is a product finding, not something a test can
 *   work around without changing production behaviour.
 * - Process death (`SavedStateHandle`): `AppState` lives in the ViewModel's
 *   `StateFlow`, which survives configuration change by retention, not by
 *   saved state. Nothing here asserts survival of a killed process; migrating
 *   `AppState` to `SavedStateHandle` is a separate, larger change.
 * - `StateRestorationTester` (the book's other API) applies to the same
 *   `rememberSaveable` mechanism, but the state holders are private composables
 *   inside `MainActivity` and cannot be hosted standalone, so the activity-level
 *   `recreate()` tests above are the correct harness for them.
 */
@RunWith(AndroidJUnit4::class)
class RotationStateInstrumentedTest {

    // NOTE: AndroidComposeTestRule exposes no `scenario` property in Compose 1.7.2
    // (BOM 2024.09.03); the ActivityScenario lives on the wrapped ActivityScenarioRule.
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    /**
     * The activity's retained ViewModel, read off its ViewModelStore.
     *
     * The lookup must go through `ViewModelProvider`, not a raw
     * `viewModelStore.get(...)`: `ViewModelProvider.get(Class)` stores the
     * instance under `"androidx.lifecycle.ViewModelProvider.DefaultKey:"` +
     * the canonical name, so the bare canonical name finds nothing and the
     * cast throws NPE. The provider returns the already-created instance
     * (the factory is only used on first creation), so this is still the
     * retained ViewModel across recreations.
     */
    private fun model(): IntelliTripViewModel {
        val holder = arrayOfNulls<IntelliTripViewModel>(1)
        compose.activityRule.scenario.onActivity { activity ->
            holder[0] = ViewModelProvider(activity)[IntelliTripViewModel::class.java]
        }
        return holder[0] ?: error("IntelliTripViewModel not in activity ViewModelStore")
    }

    private fun awaitModel(
        timeoutMs: Long = 5_000,
        what: String,
        condition: (IntelliTripViewModel) -> Boolean,
    ) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (true) {
            if (condition(model())) return
            if (System.currentTimeMillis() > deadline) fail("Timed out waiting for ViewModel: $what")
            Thread.sleep(100)
        }
    }

    private fun recreate() {
        compose.activityRule.scenario.recreate()
        compose.waitForIdle()
    }

    @Test
    fun savedDestinationSurvivesRecreation() {
        compose.onNodeWithContentDescription("Saved").performClick()
        compose.onNodeWithText("Nothing saved yet").assertIsDisplayed()

        recreate()

        // Still on Saved, not bounced back to the Explore map.
        compose.onNodeWithText("Nothing saved yet").assertIsDisplayed()
    }

    @Test
    fun moreDestinationSurvivesRecreation() {
        compose.onNodeWithContentDescription("More").performClick()
        compose.onNodeWithText("Precipitation radar").assertIsDisplayed()

        recreate()

        compose.onNodeWithText("Precipitation radar").assertIsDisplayed()
    }

    @Test
    fun planSheetSurvivesRecreation() {
        // Spoken name, not the label: the nav item announces "Plan a trip".
        compose.onNodeWithContentDescription("Plan a trip").performClick()
        compose.onNodeWithText("Plan a trip").assertIsDisplayed()

        recreate()

        compose.onNodeWithText("Plan a trip").assertIsDisplayed()
    }

    /**
     * Regression test for the `advancedSheet` fix: the sheet requested from More
     * was plain `remember`, so rotation dropped it and the rider landed back on
     * the bare map.
     */
    @Test
    fun dataSheetOpenedFromMoreSurvivesRecreation() {
        compose.onNodeWithContentDescription("More").performClick()
        // More is a LazyColumn; the Advanced section starts below the fold.
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Data and layers"))
        compose.onNodeWithText("Data and layers").performClick()
        // The Data sheet is the only surface with the "(15s)" toggle label.
        compose.onNodeWithText("Auto refresh (15s)").assertIsDisplayed()

        recreate()

        compose.onNodeWithText("Auto refresh (15s)").assertIsDisplayed()
    }

    /**
     * Regression test for the `MapChrome.sheet` fix: a sheet opened from a filter
     * chip was plain `remember`, so rotation closed it.
     */
    @Test
    fun dataSheetOpenedFromFilterChipSurvivesRecreation() {
        compose.onNodeWithText("Transit").performClick()
        compose.onNodeWithText("Auto refresh (15s)").assertIsDisplayed()

        recreate()

        compose.onNodeWithText("Auto refresh (15s)").assertIsDisplayed()
    }

    /**
     * Plan O lifecycle gate across rotation: the poll must survive recreation as
     * exactly one job — restarted by the new activity's ON_START, not duplicated
     * by the old activity's teardown — and must stop on background and restart
     * on foreground.
     */
    @Test
    fun autoRefreshPollSurvivesRecreationWithoutDuplicating() {
        compose.onNodeWithContentDescription("More").performClick()
        // ToggleRow merges its descendants: the text node carries the click.
        compose.onNodeWithText("Auto refresh").performClick()
        // The click must have toggled the intent before the poll is awaited:
        // if the row was not tappable this fails here, instead of timing out
        // below on the poll and hiding which half broke.
        assertTrue(model().state.value.autoRefresh)
        awaitModel(what = "refresh poll running after toggle-on") { it.isRefreshActive }
        assertTrue(model().state.value.autoRefresh)
        val retained = model()

        recreate()

        // Same ViewModel instance (retained, not recreated) with the intent intact
        // and the poll running again — ON_STOP cancelled it, ON_START restarted it.
        assertSame(retained, model())
        assertTrue(model().state.value.autoRefresh)
        awaitModel(what = "refresh poll running after first recreation") { it.isRefreshActive }

        recreate()

        assertSame(retained, model())
        assertTrue(model().state.value.autoRefresh)
        awaitModel(what = "refresh poll running after second recreation") { it.isRefreshActive }

        // Background stops the poll; foreground restarts it exactly once.
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        awaitModel(what = "refresh poll stopped on background") { !it.isRefreshActive }
        assertFalse(model().isRefreshActive)
        assertEquals(true, model().state.value.autoRefresh)

        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        awaitModel(what = "refresh poll restarted on foreground") { it.isRefreshActive }
        assertSame(retained, model())
    }
}

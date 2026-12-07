package com.intellitrip.contracts

import com.intellitrip.domain.UserLocation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LocationStateTest {

    @Test
    fun resolveDistinguishesAllThreeStates() {
        assertEquals(
            LocationState.DENIED,
            LocationState.resolve(permissionGranted = false, anyProviderEnabled = false),
        )
        assertEquals(
            LocationState.DENIED,
            LocationState.resolve(permissionGranted = false, anyProviderEnabled = true),
        )
        assertEquals(
            LocationState.DISABLED,
            LocationState.resolve(permissionGranted = true, anyProviderEnabled = false),
        )
        assertEquals(
            LocationState.ENABLED,
            LocationState.resolve(permissionGranted = true, anyProviderEnabled = true),
        )
    }

    @Test
    fun deniedWinsOverProviderState() {
        // Without permission, provider state is irrelevant — and unobservable.
        assertEquals(LocationState.DENIED, LocationState.resolve(false, true))
    }

    @Test
    fun permissionGrantedIsFalseOnlyForDenied() {
        assertFalse(LocationState.DENIED.permissionGranted)
        assertTrue(LocationState.DISABLED.permissionGranted)
        assertTrue(LocationState.ENABLED.permissionGranted)
    }

    @Test
    fun defaultLocationStateDerivesFromHasPermission() {
        // A provider that cannot observe provider state (the interface default)
        // reports ENABLED when permission is held and DENIED otherwise; it
        // never invents DISABLED.
        assertEquals(LocationState.ENABLED, PermissionOnlyProvider(granted = true).locationState())
        assertEquals(LocationState.DENIED, PermissionOnlyProvider(granted = false).locationState())
    }

    @Test
    fun exactlyThreeStatesInOrder() {
        assertEquals(
            listOf(LocationState.DENIED, LocationState.DISABLED, LocationState.ENABLED),
            LocationState.entries.toList(),
        )
    }

    /** Minimal LocationProvider: implements only hasPermission, uses the default locationState. */
    private class PermissionOnlyProvider(private val granted: Boolean) : LocationProvider {
        override fun positions(): Flow<UserLocation> = emptyFlow()
        override fun hasPermission(): Boolean = granted
    }
}

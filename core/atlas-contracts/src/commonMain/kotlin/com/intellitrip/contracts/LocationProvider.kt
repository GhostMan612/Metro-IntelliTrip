package com.intellitrip.contracts

import com.intellitrip.domain.UserLocation
import kotlinx.coroutines.flow.Flow

/**
 * Derived location readiness: what the map chrome may say about locating the
 * rider, in one value instead of a bare permission boolean.
 *
 * A permission boolean cannot tell "the rider said no" apart from "the rider
 * said yes but every location provider is switched off", and the two need
 * different words on screen: the first is a permission to re-request, the
 * second is a device setting to switch back on. The states are ordered by
 * what the rider must do next: grant permission, switch location on, or
 * nothing — just tap to locate.
 *
 * Fresh implementation of the three-state location idea (denied / providers
 * off / ready) as described in the REA pass-2 Transportr notes; no upstream
 * code was copied.
 */
enum class LocationState {
    /** Location permission is not held (denied, or never granted). */
    DENIED,

    /** Permission is held but no location provider (GPS or network) is enabled. */
    DISABLED,

    /** Permission is held and at least one provider is enabled. */
    ENABLED;

    /** True for every state except [DENIED]: the app may ask the device for a fix. */
    val permissionGranted: Boolean
        get() = this != DENIED

    companion object {
        /**
         * The single derivation from the two facts a platform can observe:
         * whether permission is held, and whether any provider is enabled.
         * Permission decides first: without it, provider state is irrelevant.
         */
        fun resolve(permissionGranted: Boolean, anyProviderEnabled: Boolean): LocationState =
            when {
                !permissionGranted -> DENIED
                !anyProviderEnabled -> DISABLED
                else -> ENABLED
            }
    }
}

/**
 * The user's own position.
 *
 * A contract rather than an Android type so the engine stays portable (ADR-004) and
 * a JVM host can substitute a fixed point. Silence from [positions] is legitimate:
 * it means permission was denied or no provider is enabled, and callers must not
 * treat it as an error. Callers that need to tell those two apart should read
 * [locationState] instead of [hasPermission].
 */
interface LocationProvider {

    /**
     * Emits the position when it changes, seeded with the best last-known fix so
     * the map has something to show before GPS warms up.
     */
    fun positions(): Flow<UserLocation>

    /** Whether location permission is currently held. */
    fun hasPermission(): Boolean

    /**
     * Derived readiness (see [LocationState]). The default answers from
     * [hasPermission] alone — ENABLED when permission is held, DENIED
     * otherwise — so a provider that cannot observe provider state keeps
     * working and never invents DISABLED. A platform provider that can see
     * its providers (see AndroidLocationProvider) overrides this with the
     * full three-state derivation.
     */
    fun locationState(): LocationState =
        if (hasPermission()) LocationState.ENABLED else LocationState.DENIED
}

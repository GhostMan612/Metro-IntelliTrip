package com.intellitrip.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The LCE grammar as a pure decision table ([lceTransition]).
 *
 * The point of the grammar is the fast path: Loading is never animated in,
 * and content already on screen just changes. Only arrivals — Content from
 * Loading or Error, and Error from anywhere — animate. These tests hold
 * that table; the [Lce] composable applies the same table per slot.
 */
class LceStateTest {

    private val loading: LceState<String> = LceState.Loading
    private val content: LceState<String> = LceState.Content("departures")
    private val otherContent: LceState<String> = LceState.Content("new departures")
    private val error: LceState<String> = LceState.Error("feed unavailable")

    @Test
    fun `loading is instant from anywhere`() {
        assertEquals(LceTransition.INSTANT, lceTransition(null, loading))
        assertEquals(LceTransition.INSTANT, lceTransition(content, loading))
        assertEquals(LceTransition.INSTANT, lceTransition(error, loading))
        assertEquals(LceTransition.INSTANT, lceTransition(loading, loading))
    }

    @Test
    fun `content arriving from loading animates`() {
        assertEquals(LceTransition.ANIMATED, lceTransition(loading, content))
    }

    @Test
    fun `content arriving from error animates`() {
        assertEquals(LceTransition.ANIMATED, lceTransition(error, content))
    }

    @Test
    fun `content arriving from nothing animates`() {
        assertEquals(LceTransition.ANIMATED, lceTransition(null, content))
    }

    @Test
    fun `content replacing content is instant`() {
        assertEquals(LceTransition.INSTANT, lceTransition(content, otherContent))
    }

    @Test
    fun `error animates from anywhere`() {
        assertEquals(LceTransition.ANIMATED, lceTransition(null, error))
        assertEquals(LceTransition.ANIMATED, lceTransition(loading, error))
        assertEquals(LceTransition.ANIMATED, lceTransition(content, error))
    }

    @Test
    fun `duration matches the original animator`() {
        // LceAnimator.DURATION is 750 ms; the Compose reimplementation
        // keeps the same span so the grammar, not just the states, transfers.
        assertEquals(750, LceDurationMillis)
    }
}

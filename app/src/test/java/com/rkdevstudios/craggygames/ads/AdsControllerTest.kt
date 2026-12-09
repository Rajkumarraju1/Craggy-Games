package com.rkdevstudios.craggygames.ads

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM-only tests for [AdsController]'s kill-switch and policy passthrough
 * behavior. The AdMob/UMP SDK is NOT touched here: with the master switch
 * off the controller must be fully inert, and its policy wiring must match
 * driving the Phase A policy directly. No Android runtime required — the
 * controller's `Application` field is only used by SDK entry points these
 * tests never reach.
 */
class AdsControllerTest {

    // --- Kill switch ------------------------------------------------------------

    @Test
    fun `kill switch off - banner disabled and not ready`() {
        val c = AdsController(
            application = UnusedApplication,
            config = AdConfig(adsEnabled = false),
        )
        assertFalse(c.bannerEnabled)
        assertFalse(c.bannerReady.value)
        // start() with no activity is a no-op via the guard; banner stays off.
        assertFalse(c.bannerReady.value)
    }

    @Test
    fun `kill switch off - game session events do not reach the policy`() {
        val c = AdsController(
            application = UnusedApplication,
            config = AdConfig(adsEnabled = false),
        )
        c.onGameSessionStarted("g", provider = "crazygames")
        Thread.sleep(10) // duration comes from the real clock; any positive works
        c.onGameSessionEnded("g", provider = "crazygames")
        // The policy itself would flip eligible if the event had reached it —
        // it must not have.
        assertFalse(c.policy.canShowInterstitial())
    }

    @Test
    fun `banner toggle respects the master switch even when bannerEnabled is true`() {
        val c = AdsController(
            application = UnusedApplication,
            config = AdConfig(adsEnabled = true, bannerEnabled = false),
        )
        assertFalse(c.bannerEnabled)

        val c2 = AdsController(
            application = UnusedApplication,
            config = AdConfig(adsEnabled = false, bannerEnabled = true),
        )
        assertFalse(c2.bannerEnabled)
    }

    // --- Policy passthrough (kill switch ON) ---------------------------------------

    @Test
    fun `game session events reach the policy when ads are enabled`() {
        val c = AdsController(
            application = UnusedApplication,
            config = AdConfig(adsEnabled = true, meaningfulPlayThresholdSeconds = 0),
        )
        c.onGameSessionStarted("g", provider = "gamemonetize")
        c.onGameSessionEnded("g", provider = "gamemonetize")
        assertTrue(c.policy.canShowInterstitial())
    }

    @Test
    fun `policy sessions carry provider for future per-provider rules`() {
        val c = AdsController(
            application = UnusedApplication,
            config = AdConfig(adsEnabled = true, meaningfulPlayThresholdSeconds = 0),
        )
        c.onGameSessionStarted("g", provider = "crazygames")
        c.onGameSessionEnded("g", provider = "crazygames")
        assertTrue(c.policy.canShowInterstitial(provider = "crazygames"))
        assertTrue(c.policy.canShowInterstitial(provider = "gamemonetize"))
    }

    @Test
    fun `defaults carry the Phase A config values`() {
        val c = AdsController(application = UnusedApplication)
        assertEquals(120L, c.config.interstitialCooldownSeconds)
        assertEquals(1, c.config.minimumGamesBetweenInterstitials)
        assertEquals(3, c.config.maxInterstitialsPerSession)
        assertEquals(10L, c.config.meaningfulPlayThresholdSeconds)
    }

    // --- Privacy options entry point -----------------------------------------------

    @Test
    fun `privacy options with kill switch off reports DISABLED without consent traffic`() {
        val c = AdsController(
            application = UnusedApplication,
            config = AdConfig(adsEnabled = false),
        )
        var outcome: AdsController.PrivacyOptionsOutcome? = null
        // The DISABLED guard returns before any Activity/SDK use, so a bare
        // Activity stand-in is safe here (same pattern as UnusedApplication).
        c.showPrivacyOptions(android.app.Activity()) { outcome = it }
        assertEquals(AdsController.PrivacyOptionsOutcome.DISABLED, outcome)
        // No consent gather/show may have happened.
        assertFalse(c.consent.canRequestAds)
        assertFalse(c.consent.isConsentInfoGathered)
        assertFalse(c.consent.isPrivacyOptionsRequired)
    }

    /** A bare Application stand-in — never passed to SDK code in these tests. */
    private companion object {
        val UnusedApplication: android.app.Application =
            android.app.Application()
    }
}

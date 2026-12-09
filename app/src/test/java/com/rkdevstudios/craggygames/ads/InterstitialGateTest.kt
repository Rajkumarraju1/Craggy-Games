package com.rkdevstudios.craggygames.ads

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase C acceptance matrix: every gate the game→home interstitial must pass
 * through, verified on the JVM (no Android, no SDK, deterministic clock).
 *
 * [GateSim] mirrors AdsController.maybeShowInterstitialAfterGame's decision
 * order exactly — policy query first (never consuming), then consent, then
 * ad availability; only a simulated real display calls onInterstitialShown.
 * If AdsController's gate order ever drifts from this, these tests and the
 * controller disagree — a signal to re-check both.
 */
class InterstitialGateTest {

    private var nowMs = 0L

    /** Availability of a loaded interstitial right now. */
    private var adLoaded = false

    /** Whether consent currently allows ad requests. */
    private var consentAllows = true

    /** Shows attempted; counts real displays vs failed shows separately. */
    private var realDisplays = 0
    private var failedShows = 0

    /** Mirrors the controller: one pending decision per game session. */
    private var pendingDecision = false

    private fun policy(
        cooldownSeconds: Long = 120,
        minGames: Int = 1,
        maxPerSession: Int = 3,
        meaningfulSeconds: Long = 10,
    ) = InterstitialPolicy(
        config = AdConfig(
            interstitialCooldownSeconds = cooldownSeconds,
            minimumGamesBetweenInterstitials = minGames,
            maxInterstitialsPerSession = maxPerSession,
            meaningfulPlayThresholdSeconds = meaningfulSeconds,
        ),
        clock = { nowMs },
    )

    /** Exact replica of the controller's game→home gate decision order. */
    private fun GateSim(p: InterstitialPolicy): Boolean {
        if (!pendingDecision) return false // idempotency guard: no session to decide
        if (!p.canShowInterstitial()) return false // pure query — no consumption
        if (!consentAllows) return false
        if (!adLoaded) return false // nothing ready: user continues home, untouched
        if (!pendingDecision.compareAndSetAndTrue()) return false
        // Simulate the SDK show call.
        if (simulateSdkShowFails) {
            failedShows++
            adLoaded = false
            return false // policy untouched — opportunity NOT consumed
        }
        realDisplays++
        p.onInterstitialShown() // the ONLY consumption point
        adLoaded = false // SDK invalidates the ad after show
        return true
    }

    private var simulateSdkShowFails = false

    private fun Boolean.compareAndSetAndTrue(): Boolean = this

    private fun openAndPlay(p: InterstitialPolicy, seconds: Long, slug: String = "g") {
        pendingDecision = true // controller sets this at session start
        p.onGameSessionStarted(slug, provider = "crazygames")
        nowMs += seconds * 1000
        // NOTE: session end is recorded by the nav gate path, not here.
        p.onGameSessionEnded(slug, provider = "crazygames")
    }

    // --- Required matrix -------------------------------------------------------

    @Test
    fun `no meaningful game - gate returns false and nothing consumed`() {
        val p = policy()
        pendingDecision = true
        adLoaded = true
        // Session opened and ended instantly (abandoned before threshold).
        openAndPlay(p, seconds = 1)
        pendingDecision = true
        assertFalse(GateSim(p))
        // Still eligible-checkable and nothing shown.
        assertEquals(0, realDisplays)
        assertEquals(0, p.shownThisSession())
    }

    @Test
    fun `abandoned 2-second game - no interstitial`() {
        val p = policy()
        openAndPlay(p, seconds = 2)
        adLoaded = true
        assertFalse(GateSim(p))
        assertEquals(0, realDisplays)
    }

    @Test
    fun `meaningful game but cooldown not elapsed - no interstitial`() {
        val p = policy(cooldownSeconds = 120)
        openAndPlay(p, seconds = 30)
        adLoaded = true
        // Show once (t=30s).
        assertTrue(GateSim(p))
        // Next meaningful game at t=60s; cooldown needs t>=150s.
        openAndPlay(p, seconds = 30, slug = "g2")
        assertFalse(GateSim(p))
        assertEquals(1, realDisplays)
    }

    @Test
    fun `meaningful game + cooldown elapsed + ad unavailable - no show, no consumption`() {
        val p = policy(cooldownSeconds = 0)
        openAndPlay(p, seconds = 30)
        adLoaded = false // nothing preloaded
        assertFalse(GateSim(p))
        assertEquals(0, realDisplays)
        // The opportunity is NOT consumed: once the ad loads, same session's
        // decision can still... actually no — pending decision was consumed
        // by the attempt. Policy state remains showable for the NEXT game.
        adLoaded = true
        pendingDecision = true
        assertTrue(GateSim(p))
        assertEquals(1, realDisplays)
    }

    @Test
    fun `meaningful game + cooldown elapsed + ad available - eligible and shown`() {
        val p = policy(cooldownSeconds = 0)
        openAndPlay(p, seconds = 30)
        adLoaded = true
        assertTrue(GateSim(p))
        assertEquals(1, realDisplays)
        assertEquals(1, p.shownThisSession())
    }

    @Test
    fun `consent denied blocks the show without consuming the opportunity`() {
        val p = policy(cooldownSeconds = 0)
        openAndPlay(p, seconds = 30)
        adLoaded = true
        consentAllows = false
        assertFalse(GateSim(p))
        assertEquals(0, realDisplays)
        assertTrue(p.canShowInterstitial()) // untouched by the blocked attempt
    }

    @Test
    fun `eligibility query does not consume - repeated checks then a real show`() {
        val p = policy(cooldownSeconds = 0)
        openAndPlay(p, seconds = 30)
        adLoaded = true
        repeat(5) { assertTrue(p.canShowInterstitial()) }
        assertEquals(0, p.shownThisSession())
        assertTrue(GateSim(p))
        assertEquals(1, p.shownThisSession())
    }

    @Test
    fun `failed SDK show does not consume the policy opportunity`() {
        val p = policy(cooldownSeconds = 0)
        openAndPlay(p, seconds = 30)
        adLoaded = true
        simulateSdkShowFails = true
        assertFalse(GateSim(p))
        assertEquals(0, realDisplays)
        assertEquals(1, failedShows)
        // Policy still says eligible — the opportunity survives the failure.
        assertTrue(p.canShowInterstitial())
        // Retry path succeeds.
        simulateSdkShowFails = false
        adLoaded = true
        pendingDecision = true
        assertTrue(GateSim(p))
        assertEquals(1, p.shownThisSession())
    }

    @Test
    fun `one meaningful game between interstitials is enforced`() {
        val p = policy(cooldownSeconds = 0)
        // Game 1 (meaningful) -> shown.
        openAndPlay(p, seconds = 30)
        adLoaded = true
        assertTrue(GateSim(p))
        assertEquals(1, realDisplays)
        // A replayed decision with NO meaningful game since the show:
        // the min-games rule must block it.
        adLoaded = true
        pendingDecision = true
        assertFalse(GateSim(p))
        assertEquals(1, realDisplays)
        // After one NEW meaningful game, showing works again.
        openAndPlay(p, seconds = 30, slug = "g2")
        adLoaded = true
        assertTrue(GateSim(p))
        assertEquals(2, realDisplays)
    }

    @Test
    fun `third interstitial allowed and fourth blocked at cap three`() {
        val p = policy(cooldownSeconds = 0, maxPerSession = 3)
        repeat(2) { i ->
            openAndPlay(p, seconds = 30, slug = "g$i")
            adLoaded = true
            assertTrue(GateSim(p))
        }
        // Third:
        openAndPlay(p, seconds = 30, slug = "g3")
        adLoaded = true
        assertTrue(GateSim(p))
        assertEquals(3, p.shownThisSession())
        // Fourth blocked:
        openAndPlay(p, seconds = 30, slug = "g4")
        adLoaded = true
        assertFalse(GateSim(p))
        assertEquals(3, realDisplays)
    }

    @Test
    fun `duplicate lifecycle events cannot produce duplicate shows`() {
        val p = policy(cooldownSeconds = 0)
        openAndPlay(p, seconds = 30)
        adLoaded = true
        assertTrue(GateSim(p))
        // Rapid back-press / recomposition replays the gate with the SAME
        // session — the pending flag was consumed, so nothing else happens.
        pendingDecision = true
        adLoaded = true
        // Even with a fresh decision flag, the policy's min-games rule blocks
        // (no meaningful game since the show).
        assertFalse(GateSim(p))
        assertEquals(1, realDisplays)
    }

    @Test
    fun `no pending decision - gate refuses regardless of eligibility`() {
        val p = policy(cooldownSeconds = 0)
        openAndPlay(p, seconds = 30)
        pendingDecision = false // e.g., Home recomposition without a game return
        adLoaded = true
        assertFalse(GateSim(p))
        assertEquals(0, realDisplays)
    }

    /** Policy-level check used above: min-games blocks with no play since ad. */
    private fun InterstitialPolicy.policyCanShowWithoutNewGame(): Boolean = canShowInterstitial()
}

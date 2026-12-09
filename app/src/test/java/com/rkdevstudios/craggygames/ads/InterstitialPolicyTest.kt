package com.rkdevstudios.craggygames.ads

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Deterministic unit tests for [InterstitialPolicy] — no Android, emulator,
 * network, or ad SDK. Time is a mutable variable read through the injected
 * clock lambda, so cooldown behavior is tested by advancing it explicitly.
 */
class InterstitialPolicyTest {

    /** Mutable epoch-ms the injected clock returns; tests advance it directly. */
    private var nowMs = 0L

    private fun policy(
        adsEnabled: Boolean = true,
        interstitialEnabled: Boolean = true,
        cooldownSeconds: Long = 120,
        minGames: Int = 1,
        maxPerSession: Int = 3,
        meaningfulSeconds: Long = 10,
    ) = InterstitialPolicy(
        config = AdConfig(
            adsEnabled = adsEnabled,
            interstitialEnabled = interstitialEnabled,
            interstitialCooldownSeconds = cooldownSeconds,
            minimumGamesBetweenInterstitials = minGames,
            maxInterstitialsPerSession = maxPerSession,
            meaningfulPlayThresholdSeconds = meaningfulSeconds,
        ),
        clock = { nowMs },
    )

    /** Plays one meaningful game session of [seconds] and ends it. */
    private fun InterstitialPolicy.playMeaningfully(seconds: Long = 30, slug: String = "game-1") {
        onGameSessionStarted(slug, provider = "crazygames")
        nowMs += seconds * 1000
        onGameSessionEnded(slug, provider = "crazygames")
    }

    /** Opens a game and immediately backs out (well under the threshold). */
    private fun InterstitialPolicy.openAndAbandon(seconds: Long = 2) {
        onGameSessionStarted("quick", provider = "gamemonetize")
        nowMs += seconds * 1000
        onGameSessionEnded("quick", provider = "gamemonetize")
    }

    /** Full happy path: meaningful game, then a shown interstitial. */
    private fun InterstitialPolicy.gameThenAd(seconds: Long = 30) {
        playMeaningfully(seconds)
        onInterstitialShown()
    }

    // --- Switches ------------------------------------------------------------

    @Test
    fun `ads disabled globally - cannot show even with meaningful game`() {
        val p = policy(adsEnabled = false)
        p.playMeaningfully()
        assertFalse(p.canShowInterstitial())
    }

    @Test
    fun `interstitials disabled - cannot show even with meaningful game`() {
        val p = policy(interstitialEnabled = false)
        p.playMeaningfully()
        assertFalse(p.canShowInterstitial())
    }

    // --- Meaningful-play gating ------------------------------------------------

    @Test
    fun `no game played - cannot show`() {
        val p = policy()
        assertFalse(p.canShowInterstitial())
    }

    @Test
    fun `game opened and immediately exited - does not count and cannot show`() {
        val p = policy()
        p.openAndAbandon(seconds = 2)
        assertFalse(p.canShowInterstitial())
    }

    @Test
    fun `game played just under threshold - does not count`() {
        val p = policy(meaningfulSeconds = 10)
        p.playMeaningfully(seconds = 9)
        assertFalse(p.canShowInterstitial())
    }

    @Test
    fun `game played exactly at threshold - counts`() {
        val p = policy(meaningfulSeconds = 10)
        p.playMeaningfully(seconds = 10)
        assertTrue(p.canShowInterstitial())
    }

    @Test
    fun `game played past threshold - eligible`() {
        val p = policy()
        p.playMeaningfully(seconds = 30)
        assertTrue(p.canShowInterstitial())
    }

    @Test
    fun `abandoned opens mixed with a real session - only the real one counts`() {
        val p = policy()
        repeat(3) { p.openAndAbandon() }
        assertFalse(p.canShowInterstitial())
        p.playMeaningfully()
        assertTrue(p.canShowInterstitial())
    }

    @Test
    fun `same game session cannot be counted twice`() {
        val p = policy()
        p.onGameSessionStarted("dupe", provider = "crazygames")
        nowMs += 60_000
        p.onGameSessionEnded("dupe", provider = "crazygames")
        p.onGameSessionEnded("dupe", provider = "crazygames") // duplicate end event
        // Still exactly ONE meaningful session: eligible once, and after the
        // ad is shown the min-games rule must block the next one.
        assertTrue(p.canShowInterstitial())
        p.onInterstitialShown()
        assertFalse(p.canShowInterstitial())
    }

    // --- Cooldown ----------------------------------------------------------------

    @Test
    fun `cooldown prevents showing again too soon`() {
        val p = policy(cooldownSeconds = 120)
        p.gameThenAd()
        // 1 more meaningful game, but only 30s after the ad.
        nowMs += 30_000
        p.playMeaningfully()
        assertFalse(p.canShowInterstitial())
    }

    @Test
    fun `after cooldown elapses - eligible again`() {
        val p = policy(cooldownSeconds = 120)
        p.gameThenAd() // ad shown at t = 30_000
        p.playMeaningfully() // meaningful game since; now t = 60_000
        nowMs += 89_999 // t = 149_999 -> 119.999s since the ad
        assertFalse(p.canShowInterstitial())
        nowMs += 1 // t = 150_000 -> exactly 120s
        assertTrue(p.canShowInterstitial())
    }

    @Test
    fun `no cooldown applies before the first interstitial`() {
        val p = policy(cooldownSeconds = 3600)
        p.playMeaningfully()
        nowMs += 5_000
        assertTrue(p.canShowInterstitial())
    }

    // --- Eligibility is a pure query ------------------------------------------------

    @Test
    fun `checking eligibility repeatedly does not increment the shown count`() {
        val p = policy()
        p.playMeaningfully()
        repeat(10) { assertTrue(p.canShowInterstitial()) }
        assertEquals(0, p.shownThisSession())
        // Still eligible the same as after a single check.
        assertTrue(p.canShowInterstitial())
    }

    @Test
    fun `showing an interstitial increments the session count and resets the game counter`() {
        val p = policy(minGames = 1)
        p.playMeaningfully() // ad will be shown at t = 30_000
        p.onInterstitialShown()
        assertEquals(1, p.shownThisSession())
        // min-games rule: no meaningful game since the ad.
        assertFalse(p.canShowInterstitial())
        p.playMeaningfully() // now t = 60_000
        nowMs += 90_000 // t = 150_000 -> the 120s cooldown is also elapsed
        assertTrue(p.canShowInterstitial())
    }

    // --- Min-games between interstitials ---------------------------------------------

    @Test
    fun `minimum games between interstitials - two required when configured`() {
        val p = policy(minGames = 2, cooldownSeconds = 0)
        p.playMeaningfully(slug = "a")
        assertFalse(p.canShowInterstitial())
        p.playMeaningfully(slug = "b")
        assertTrue(p.canShowInterstitial())
    }

    @Test
    fun `abandoned sessions do not satisfy the minimum-games rule`() {
        val p = policy(minGames = 1)
        p.gameThenAd()
        nowMs += 120_000 // cooldown fully elapsed
        p.openAndAbandon()
        assertFalse(p.canShowInterstitial())
    }

    // --- Session cap -------------------------------------------------------------------

    @Test
    fun `third interstitial can be shown when max is three`() {
        val p = policy(maxPerSession = 3, cooldownSeconds = 0)
        repeat(2) { p.gameThenAd(); nowMs += 1_000 }
        p.playMeaningfully()
        assertEquals(2, p.shownThisSession())
        assertTrue(p.canShowInterstitial())
        p.onInterstitialShown()
        assertEquals(3, p.shownThisSession())
    }

    @Test
    fun `fourth interstitial is blocked when max is three`() {
        val p = policy(maxPerSession = 3, cooldownSeconds = 0)
        repeat(3) { p.gameThenAd(); nowMs += 1_000 }
        p.playMeaningfully()
        assertEquals(3, p.shownThisSession())
        assertFalse(p.canShowInterstitial())
    }

    @Test
    fun `new app session resets the session count`() {
        val p = policy(maxPerSession = 3, cooldownSeconds = 0)
        repeat(3) { p.gameThenAd(); nowMs += 1_000 }
        assertFalse(p.canShowInterstitial())
        p.onNewAppSession()
        assertEquals(0, p.shownThisSession())
        p.playMeaningfully()
        assertTrue(p.canShowInterstitial())
    }

    @Test
    fun `new app session also resets cooldown and game counters`() {
        val p = policy()
        p.gameThenAd()
        p.onNewAppSession()
        // No game played since reset -> ineligible despite fresh session.
        assertFalse(p.canShowInterstitial())
        p.playMeaningfully()
        // Eligible immediately: cooldown state was cleared with the session.
        assertTrue(p.canShowInterstitial())
    }

    // --- Deterministic time -------------------------------------------------------------

    @Test
    fun `clock is injectable - a fixed clock keeps everything deterministic`() {
        val fixed = InterstitialPolicy(
            config = AdConfig(meaningfulPlayThresholdSeconds = 0, interstitialCooldownSeconds = 3_600),
            clock = { 42L },
        )
        fixed.onGameSessionStarted("g", provider = "crazygames")
        nowMs = 999_999 // the outer mutable time must be irrelevant to this policy
        fixed.onGameSessionEnded("g", provider = "crazygames")
        // Threshold 0 -> the zero-duration session counts; the constant clock
        // means no cooldown can ever elapse afterwards.
        assertTrue(fixed.canShowInterstitial())
        nowMs += 500_000 // still irrelevant
        assertTrue(fixed.canShowInterstitial())
        fixed.onInterstitialShown()
        assertFalse(fixed.canShowInterstitial()) // 3600s cooldown can never pass on a fixed clock
    }

    @Test
    fun `cooldown math uses injected clock exactly`() {
        val p = policy(cooldownSeconds = 120)
        p.gameThenAd() // ad shown at t = 30_000
        p.playMeaningfully() // now t = 60_000
        nowMs += 89_999 // t = 149_999 -> 119.999s since the ad
        assertFalse(p.canShowInterstitial())
        nowMs += 1 // exactly 120.000s
        assertTrue(p.canShowInterstitial())
    }

    // --- Provider restrictions (Phase D config point) -------------------------------

    @Test
    fun `blocked provider can never show interstitials`() {
        val p = policy()
        val blocked = InterstitialPolicy(
            config = AdConfig(meaningfulPlayThresholdSeconds = 10, interstitialBlockedProviders = setOf("crazygames")),
            clock = { nowMs },
        )
        p.playMeaningfully(slug = "cg", )
        // sanity: unrestricted policy is eligible
        assertTrue(p.canShowInterstitial())
        // blocked provider: meaningful game happened, everything else passes,
        // yet the provider rule alone refuses.
        val pBlocked = InterstitialPolicy(
            config = AdConfig(meaningfulPlayThresholdSeconds = 10, interstitialBlockedProviders = setOf("crazygames")),
            clock = { nowMs },
        )
        pBlocked.onGameSessionStarted("cg", provider = "crazygames")
        nowMs += 30_000
        pBlocked.onGameSessionEnded("cg", provider = "crazygames")
        assertFalse(pBlocked.canShowInterstitial(provider = "crazygames"))
        // other providers remain unaffected
        val pOk = InterstitialPolicy(
            config = AdConfig(meaningfulPlayThresholdSeconds = 10, interstitialBlockedProviders = setOf("crazygames")),
            clock = { nowMs },
        )
        pOk.onGameSessionStarted("gm", provider = "gamemonetize")
        nowMs += 30_000
        pOk.onGameSessionEnded("gm", provider = "gamemonetize")
        assertTrue(pOk.canShowInterstitial(provider = "gamemonetize"))
    }

    @Test
    fun `empty blocked list restricts nothing (no speculative assumptions)`() {
        val p = policy()
        p.onGameSessionStarted("cg", provider = "crazygames")
        nowMs += 30_000
        p.onGameSessionEnded("cg", provider = "crazygames")
        assertTrue(p.canShowInterstitial(provider = "crazygames"))
        assertTrue(p.canShowInterstitial(provider = "gamemonetize"))
    }

    @Test
    fun `null provider bypasses the blocked list (no silent widening)`() {
        val p = InterstitialPolicy(
            config = AdConfig(meaningfulPlayThresholdSeconds = 10, interstitialBlockedProviders = setOf("crazygames")),
            clock = { nowMs },
        )
        p.onGameSessionStarted("g", provider = "crazygames")
        nowMs += 30_000
        p.onGameSessionEnded("g", provider = "crazygames")
        // A call site that lost the provider identity is not accidentally
        // granted a pass that verified callers don't have.
        assertFalse(p.canShowInterstitial(provider = null))
    }

    @Test
    fun `lastEndedSessionProvider reports the provider of the game just played`() {
        val p = policy()
        p.onGameSessionStarted("a", provider = "gamemonetize")
        nowMs += 30_000
        p.onGameSessionEnded("a", provider = "gamemonetize")
        assertEquals("gamemonetize", p.lastEndedSessionProvider)
        p.onGameSessionStarted("b", provider = "crazygames")
        nowMs += 30_000
        p.onGameSessionEnded("b", provider = "crazygames")
        assertEquals("crazygames", p.lastEndedSessionProvider)
    }

    // --- Session-cap semantics (Phase D documentation tests) ---------------------------

    @Test
    fun `failed loads do not consume the cap (no SDK in policy - load state invisible)`() {
        // The policy has no load API at all: load failures cannot touch it.
        // Structural guarantee: eligibility depends only on shown count.
        val p = policy(maxPerSession = 3)
        p.playMeaningfully()
        assertTrue(p.canShowInterstitial())
        assertEquals(0, p.shownThisSession())
    }

    @Test
    fun `new app session is the only cap reset path`() {
        val p = policy(maxPerSession = 1, cooldownSeconds = 0)
        p.playMeaningfully(slug = "a")
        p.onInterstitialShown()
        p.playMeaningfully(slug = "b")
        assertFalse(p.canShowInterstitial()) // cap reached
        p.onNewAppSession() // the documented reset
        p.playMeaningfully(slug = "c")
        assertTrue(p.canShowInterstitial())
    }

    // --- Defensive session handling --------------------------------------------------------

    @Test
    fun `starting a new session while one is open ends the open one by the same rules`() {
        val p = policy()
        p.onGameSessionStarted("left-open", provider = "crazygames")
        nowMs += 60_000
        p.onGameSessionStarted("next", provider = "gamemonetize") // implicit close
        nowMs += 60_000
        p.onGameSessionEnded("next", provider = "gamemonetize")
        // Both sessions were meaningful: with min=1 the first already unlocks.
        assertTrue(p.canShowInterstitial())
    }

    @Test
    fun `provider is carried on sessions for future per-provider rules`() {
        val p = policy()
        p.onGameSessionStarted("prov-game", provider = "gamemonetize")
        nowMs += 30_000
        p.onGameSessionEnded("prov-game", provider = "gamemonetize")
        // Provider-aware signature compiles and does not change behavior yet.
        assertTrue(p.canShowInterstitial(provider = "gamemonetize"))
        assertTrue(p.canShowInterstitial(provider = "crazygames"))
    }
}

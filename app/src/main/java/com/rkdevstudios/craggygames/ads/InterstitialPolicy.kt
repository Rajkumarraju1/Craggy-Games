package com.rkdevstudios.craggygames.ads

/**
 * Pure-Kotlin interstitial ad policy — the entire "when may an interstitial
 * show" decision logic, with zero Android or ad-SDK dependencies and an
 * injectable clock for deterministic tests.
 *
 * Phase A only: this class decides; nothing displays yet. Phase B's
 * [AdsController] will feed it events from real game-screen lifecycles and
 * gate actual SDK show calls on [canShowInterstitial].
 *
 * ## Concepts
 *  - **Meaningful game session**: a game played for at least
 *    [AdConfig.meaningfulPlayThresholdSeconds]. An accidental open-and-back
 *    (1–2 s) never counts and must never make an interstitial eligible.
 *  - **Eligibility vs. consumption**: [canShowInterstitial] is a pure query
 *    — it never mutates state. Only [onInterstitialShown] records that an ad
 *    actually displayed. Checking eligibility repeatedly is free.
 *
 * ## Event lifecycle (driven by the game screen + nav transitions)
 *
 *     onGameSessionStarted(game, provider)   // game screen entered
 *         ↓ (meaningful play >= threshold)
 *     onGameSessionEnded(game, provider)     // counts ONLY if long enough,
 *         ↓                                  // and only once per session
 *     canShowInterstitial(provider) == true  // pure eligibility query
 *         ↓ (ad actually displayed)
 *     onInterstitialShown()                  // consumes: cooldown restarts,
 *                                            // count increments, play
 *                                            // counter resets
 */
class InterstitialPolicy(
    private val config: AdConfig = AdConfig(),
    /** Defaults to the production wall clock; tests inject a fixed/controlled one. */
    private val clock: () -> Long = System::currentTimeMillis,
) {

    /** Identifies which game/provider a session belongs to (future use). */
    data class GameSession(
        val slug: String,
        val provider: String,
    )

    // --- Session state (all mutated only through the event methods) --------

    private var meaningfulSessionsSinceLastInterstitial = 0
    private var interstitialsShownThisSession = 0
    private var lastInterstitialAtMs: Long? = null

    /** Currently open game session, if any. One open session per time. */
    private var openSession: GameSession? = null

    /** Epoch ms when the open session started (0 when clock is fixed). */
    private var openSessionStartedAtMs: Long = 0L

    /**
     * Whether the open session has already been counted as meaningful.
     * Guards against double-counting one session (e.g. synthetic end events
     * fired twice, or process-lifecycle callbacks racing the nav callback).
     */
    private var openSessionCounted = false

    // --- Game-session lifecycle events -------------------------------------

    /**
     * Records that a game screen was opened. Must be paired with exactly one
     * [onGameSessionEnded]. Starting a new session while one is open
     * implicitly ends the old one (defensive against lost end events; the
     * abandoned session still cannot count unless it met the threshold).
     */
    fun onGameSessionStarted(slug: String, provider: String) {
        openSession?.let { previous ->
            // Lost end event: close it under the same rules. Never crash.
            endSession(previous, atMs = clock())
        }
        openSession = GameSession(slug, provider)
        openSessionStartedAtMs = clock()
        openSessionCounted = false
    }

    /**
     * Records that the game screen was left. If the session lasted at least
     * [AdConfig.meaningfulPlayThresholdSeconds] and has not already been
     * counted, the meaningful-session counter increments — the ONLY path to
     * interstitial eligibility.
     */
    fun onGameSessionEnded(slug: String, provider: String) {
        val session = openSession ?: GameSession(slug, provider)
        endSession(session, atMs = clock())
    }

    /**
     * The provider of the game session whose end decision is still pending
     * (between [onGameSessionEnded] and the nav gate), so the controller's
     * gate can enforce [AdConfig.interstitialBlockedProviders] against the
     * game actually just played — not whichever slug happened last.
     */
    var lastEndedSessionProvider: String? = null
        private set

    private fun endSession(session: GameSession, atMs: Long) {
        val durationSec = (atMs - openSessionStartedAtMs) / 1000
        val countsAsMeaningful = session == openSession &&
            !openSessionCounted &&
            durationSec >= config.meaningfulPlayThresholdSeconds
        if (countsAsMeaningful) {
            meaningfulSessionsSinceLastInterstitial++
            openSessionCounted = true
        }
        lastEndedSessionProvider = session.provider
        openSession = null
        openSessionCounted = false
    }

    // --- Interstitial events -------------------------------------------------

    /**
     * Records that an interstitial was actually displayed. This is the ONLY
     * method that consumes the opportunity: it restarts the cooldown,
     * resets the meaningful-games counter and increments the session count.
     */
    fun onInterstitialShown() {
        interstitialsShownThisSession++
        lastInterstitialAtMs = clock()
        meaningfulSessionsSinceLastInterstitial = 0
    }

    // --- Eligibility -----------------------------------------------------------

    /**
     * Pure query: may an interstitial be shown right now? Never mutates
     * state, so eligibility can be checked any number of times without
     * consuming the opportunity.
     *
     * [provider] additionally enforces the
     * [AdConfig.interstitialBlockedProviders] restriction list — the
     * configuration point for future provider-terms outcomes. With a
     * non-empty list, an UNKNOWN provider (null) fails CLOSED: a call site
     * that lost the game's identity must never win an ad pass for a provider
     * we may have restricted. With the default empty list nothing is
     * restricted and null is simply unrestricted.
     */
    fun canShowInterstitial(provider: String? = null): Boolean {
        if (!config.adsEnabled) return false
        if (!config.interstitialEnabled) return false
        val blocked = config.interstitialBlockedProviders
        if (blocked.isNotEmpty() && (provider == null || provider in blocked)) return false
        if (meaningfulSessionsSinceLastInterstitial < config.minimumGamesBetweenInterstitials) return false
        if (interstitialsShownThisSession >= config.maxInterstitialsPerSession) return false
        val shownAt = lastInterstitialAtMs ?: return true // never shown: no cooldown applies
        val elapsedSec = (clock() - shownAt) / 1000
        return elapsedSec >= config.interstitialCooldownSeconds
    }

    /** How many interstitials have been shown this session (observability). */
    fun shownThisSession(): Int = interstitialsShownThisSession

    /**
     * Resets per-process session state. Call from Phase B when a genuinely
     * new app session begins (cold process start — the policy instance is
     * recreated then anyway — or an explicit session-restart requirement).
     */
    fun onNewAppSession() {
        interstitialsShownThisSession = 0
        meaningfulSessionsSinceLastInterstitial = 0
        lastInterstitialAtMs = null
        openSession = null
        openSessionStartedAtMs = 0L
        openSessionCounted = false
        lastEndedSessionProvider = null
    }
}

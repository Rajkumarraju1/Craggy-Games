package com.rkdevstudios.craggygames.ads

/**
 * Centralized ads configuration — the single place every ads tunable lives.
 *
 * Pure Kotlin: no Android or ad-SDK dependencies. The future [AdsController]
 * (Phase B) reads its behavior from here, and a future hosted
 * `ads_config.json` mirrors these fields so values can be retuned without an
 * app update. No production ad-unit IDs exist yet; when Phase B adds the SDK,
 * IDs belong here too (debug builds use Google's test IDs).
 *
 * Defaults target a typical ~15-minute casual session: roughly three
 * interstitial opportunities, each still gated by the per-game and cooldown
 * safeguards in [InterstitialPolicy].
 */
data class AdConfig(
    /**
     * Master kill switch for ALL advertising. When false, no ad code may
     * load, no eligibility check may pass, and the future banner slot must
     * render nothing. Allows disabling ads without an app update.
     */
    val adsEnabled: Boolean = true,

    /** Interstitial format switch (master switch still applies). */
    val interstitialEnabled: Boolean = true,

    /** Banner format switch (master switch still applies). */
    val bannerEnabled: Boolean = true,

    /**
     * Minimum seconds that must pass after an interstitial is shown before
     * the next one may become eligible.
     */
    val interstitialCooldownSeconds: Long = 120,

    /**
     * Minimum number of meaningful game sessions that must complete between
     * two consecutive interstitials.
     */
    val minimumGamesBetweenInterstitials: Int = 1,

    /**
     * Maximum interstitials across one app session (process lifetime).
     * Three targets a typical 15-minute session while the cooldown and
     * meaningful-play rules keep the real frequency lower for briefer play.
     */
    val maxInterstitialsPerSession: Int = 3,

    /**
     * Minimum playtime, in seconds, for a game session to count as
     * "meaningful play". Opening a game and backing out under this threshold
     * must never make an interstitial eligible. Centralized here so the
     * threshold can be tuned without touching policy code.
     */
    val meaningfulPlayThresholdSeconds: Long = 10,

    /**
     * Providers whose games must NEVER trigger app-level interstitials.
     *
     * CONFIGURATION POINT for future provider-terms verification (Phase C/D
     * standing decision): CrazyGames and GameMonetize monetize plays of their
     * games with their OWN in-game ads, and neither provider's current terms
     * have been verified to permit additional app-level ads around them. The
     * moment verification concludes, list a provider ID here (e.g.
     * `"crazygames"`, `"gamemonetize"` — values must match [Game.provider])
     * and the interstitial gate skips those games everywhere with no further
     * code changes. Empty by default: no speculative restrictions; the app
     * does not assume either provider forbids or allows app-level ads.
     */
    val interstitialBlockedProviders: Set<String> = emptySet(),
)

package com.rkdevstudios.craggygames.ads

import android.app.Activity
import android.app.Application
import android.util.Log
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The ads facade: sits above [InterstitialPolicy] (pure decisions, Phase A)
 * and the AdMob/UMP SDKs (mechanics) so the UI and MainActivity never touch
 * either directly. No AdMob types leak from this class.
 *
 * Phase C scope (added):
 *  - interstitial preloading after consent/SDK readiness (background, never
 *    blocking launch, rendering, or navigation)
 *  - [maybeShowInterstitialAfterGame]: the game→home transition gate that
 *    asks the Phase A policy, requires a loaded ad + consent, shows it, and
 *    reports success back to the policy — a failed show never consumes the
 *    opportunity, and eligibility checks never do either
 *  - bounded load retry (2 backoff attempts), then idle until the next
 *    natural trigger — the user never waits for an ad
 *  - full idempotency: duplicate lifecycle events, rapid backs, and
 *    recompositions cannot double-show or double-count (see guards below)
 *
 * The banner (Phase B) is unchanged and independent of the interstitial.
 */
class AdsController(
    private val application: Application,
    val config: AdConfig = AdConfig(),
) {

    /** Pure decision logic from Phase A — unchanged, driven via events. */
    val policy = InterstitialPolicy(config)

    /** UMP consent flow. */
    val consent = ConsentManager(application)

    private val _bannerReady = MutableStateFlow(false)
    private val started = AtomicBoolean(false)

    /** Whether the game session that just ended still owes an ad decision. */
    private val pendingGameEndDecision = AtomicBoolean(false)

    /** Navigation-facing: a game session ended and its ad decision is pending. */
    val hasPendingGameEndDecision: Boolean
        get() = pendingGameEndDecision.get()

    /** Guards the show path: only one interstitial can be in flight ever. */
    private val showInFlight = AtomicBoolean(false)

    /** SDK interstitial, set on successful load. Null = none ready. */
    private var interstitial: InterstitialAd? = null

    private var loadAttempts = 0

    private companion object {
        /** Max load attempts per cycle before idling until the next trigger. */
        const val MAX_LOAD_ATTEMPTS = 3

        /** Linear-ish backoff between load attempts (ms). */
        const val LOAD_RETRY_DELAY_MS = 5_000L
        const val TAG = "AdsController"
    }

    /**
     * True when an interstitial is loaded and showable right now. The SDK
     * invalidates the object after it is shown, so readiness must be re-read
     * after every display cycle.
     */
    @Volatile
    var isInterstitialReady: Boolean = false
        private set

    /**
     * Kick off the ads pipeline: consent first, SDK init only if/when consent
     * allows ad requests, then interstitial preload. Non-blocking, never
     * throws, safe to call repeatedly (subsequent calls are no-ops). With the
     * kill switch off this is a no-op.
     *
     * Called lazily from HomeScreen's first composition — after first frame,
     * NOT during Application.onCreate — so cold-start latency and catalog
     * loading are untouched. The UMP API needs an Activity; this app has
     * exactly one.
     */
    fun start(activity: Activity) {
        if (!config.adsEnabled) return
        if (started.getAndSet(true)) return
        consent.gather(activity) {
            if (consent.canRequestAds && !AdsSdk.isInitialized) {
                AdsSdk.initialize(application) { ok ->
                    _bannerReady.value = ok && consent.canRequestAds
                    if (ok && consent.canRequestAds && config.interstitialEnabled) {
                        loadInterstitial()
                    }
                }
            }
        }
    }

    /**
     * Outcome of a privacy-options request, for honest user feedback.
     */
    enum class PrivacyOptionsOutcome {
        /** The UMP form was presented (and has now been dismissed). */
        SHOWN,

        /** UMP has no privacy options for this device/region right now. */
        NOT_REQUIRED,

        /** The attempt failed (network/SDK); [ConsentManager.lastError] has detail. */
        FAILED,

        /** Ads are disabled — the whole pipeline, including consent, is off. */
        DISABLED,
    }

    /**
     * Privacy-options entry point (Settings > Privacy > Privacy Choices):
     * re-presents the UMP form so the user can change consent, then re-syncs
     * banner readiness — if the user revokes consent mid-session, the banner
     * stops being served on the next recomposition. Failures never crash and
     * never block the UI.
     *
     * [onDone] reports exactly what happened so the UI can give feedback:
     * UMP shows nothing by design when no form is required in the current
     * region — that case is reported as [PrivacyOptionsOutcome.NOT_REQUIRED],
     * never as silence. Honors the ads kill switch ([PrivacyOptionsOutcome]
     * .DISABLED) — no consent traffic happens with ads off.
     */
    fun showPrivacyOptions(activity: Activity, onDone: (PrivacyOptionsOutcome) -> Unit = {}) {
        if (!config.adsEnabled) {
            onDone(PrivacyOptionsOutcome.DISABLED)
            return
        }
        consent.showForm(activity) { error ->
            val outcome = when {
                error != null -> PrivacyOptionsOutcome.FAILED
                consent.isPrivacyOptionsRequired -> PrivacyOptionsOutcome.SHOWN
                else -> PrivacyOptionsOutcome.NOT_REQUIRED
            }
            if (!consent.canRequestAds) {
                _bannerReady.value = false
                interstitial = null
                isInterstitialReady = false
            } else if (AdsSdk.isInitialized) {
                _bannerReady.value = true
                loadInterstitial()
            }
            onDone(outcome)
        }
    }

    // --- Interstitial loading ------------------------------------------------

    // Lazy: constructing this requires an Android Looper, which plain JVM
    // unit tests don't have. Only the SDK code paths (never unit-tested)
    // touch it.
    private val mainLooper: android.os.Handler by lazy {
        android.os.Handler(application.mainLooper)
    }

    /**
     * Preloads an interstitial on Google's TEST unit. Never throws, never
     * blocks; failures back off and retry up to [MAX_LOAD_ATTEMPTS], then
     * idle. Public so other natural moments can re-trigger later.
     *
     * The GMA SDK requires all calls on the main UI thread, so the load is
     * always posted to the main looper (callers may be background threads,
     * e.g. the SDK-init callback).
     */
    fun loadInterstitial() {
        if (!config.adsEnabled || !config.interstitialEnabled) return
        if (!consent.canRequestAds || !AdsSdk.isInitialized) return
        if (isInterstitialReady) return
        if (loadAttempts >= MAX_LOAD_ATTEMPTS) return
        loadAttempts++
        mainLooper.post { performLoad() }
    }

    private fun performLoad() {
        runCatching {
            InterstitialAd.load(
                application,
                AdsSdk.INTERSTITIAL_AD_UNIT_ID,
                adRequestBuilder().build(),
                object : InterstitialAdLoadCallback() {
                    override fun onAdLoaded(ad: InterstitialAd) {
                        loadAttempts = 0
                        interstitial = ad
                        isInterstitialReady = true
                        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                            override fun onAdDismissedFullScreenContent() {
                                // Consumed by the SDK: clear + preload the next.
                                interstitial = null
                                isInterstitialReady = false
                                loadInterstitial()
                            }

                            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                                Log.w(TAG, "interstitial show failed: ${adError.message}")
                                interstitial = null
                                isInterstitialReady = false
                                loadInterstitial()
                            }
                        }
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        Log.w(TAG, "interstitial load failed (attempt $loadAttempts): ${error.message}")
                        interstitial = null
                        isInterstitialReady = false
                        if (loadAttempts < MAX_LOAD_ATTEMPTS) {
                            mainLooper.postDelayed(
                                { loadInterstitial() },
                                LOAD_RETRY_DELAY_MS,
                            )
                        }
                    }
                },
            )
        }.onFailure {
            Log.w(TAG, "interstitial load crashed safely", it)
            isInterstitialReady = false
        }
    }

    private fun adRequestBuilder() = com.google.android.gms.ads.AdRequest.Builder()

    // --- Game-session lifecycle events ----------------------------------------

    /**
     * Game screen entered. Feeds the Phase A policy; also marks that when
     * this session ends, the game→home decision must run exactly once.
     */
    fun onGameSessionStarted(slug: String, provider: String) {
        if (!config.adsEnabled) return
        pendingGameEndDecision.set(true)
        policy.onGameSessionStarted(slug, provider)
    }

    /**
     * Game screen left (the game→home transition). The Phase A policy alone
     * decides whether the session was meaningful — no second definition of
     * "meaningful play" exists anywhere.
     */
    fun onGameSessionEnded(slug: String, provider: String) {
        if (!config.adsEnabled) return
        policy.onGameSessionEnded(slug, provider)
    }

    /**
     * The game→home gate, called once per ended game session by navigation —
     * after Home is (re)composed and visible, never over the WebView.
     *
     * Order of operations (per Phase A contract):
     *  1. [InterstitialPolicy.canShowInterstitial] — a pure query; a false
     *     here (no meaningful game, cooldown, cap…) means no ad, no state
     *     change, and the user simply continues home.
     *  2. An ad must actually be loaded and consent must allow requests.
     *  3. The interstitial shows over [activity]; only [InterstitialPolicy.onInterstitialShown]
     *     on real display success consumes the opportunity. A failed show
     *     leaves policy state untouched.
     *
     * Idempotent per game session: [pendingGameEndDecision] ensures repeated
     * calls after one game end (rapid backs, recomposition) can only ever
     * reach the SDK once.
     */
    fun maybeShowInterstitialAfterGame(activity: Activity) {
        Log.d(TAG, "game-end gate: pending=${pendingGameEndDecision.get()} eligible=${policy.canShowInterstitial(policy.lastEndedSessionProvider)} consent=${consent.canRequestAds} ready=$isInterstitialReady provider=${policy.lastEndedSessionProvider}")
        if (!config.adsEnabled || !config.interstitialEnabled) return
        if (!pendingGameEndDecision.compareAndSet(true, false)) return
        // Provider restriction check: the blocked-provider list is evaluated
        // against the provider of the game ACTUALLY just played.
        if (policy.lastEndedSessionProvider in config.interstitialBlockedProviders) return
        if (!policy.canShowInterstitial(policy.lastEndedSessionProvider)) return
        if (!consent.canRequestAds) return
        val ad = interstitial
        if (ad == null || !isInterstitialReady || !showInFlight.compareAndSet(false, true)) return

        // Activity-liveness re-check at callback time: navigating elsewhere
        // or a finishing activity must never receive a fullscreen ad.
        if (activity.isFinishing || activity.isDestroyed) {
            showInFlight.set(false)
            return
        }
        runCatching {
            ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                override fun onAdShowedFullScreenContent() {
                    // REAL display: only now does the policy consume the
                    // opportunity (cooldown restart, counters).
                    policy.onInterstitialShown()
                }

                override fun onAdDismissedFullScreenContent() {
                    showInFlight.set(false)
                    interstitial = null
                    isInterstitialReady = false
                    loadInterstitial()
                }

                override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                    Log.w(TAG, "interstitial show failed: ${adError.message}")
                    // Policy untouched: the opportunity was NOT consumed.
                    showInFlight.set(false)
                    interstitial = null
                    isInterstitialReady = false
                    loadInterstitial()
                }
            }
            ad.show(activity)
        }.onFailure {
            Log.w(TAG, "interstitial show crashed safely", it)
            // Never consume the opportunity on failure.
            showInFlight.set(false)
            isInterstitialReady = false
            interstitial = null
            loadInterstitial()
        }
    }

    /**
     * Whether the banner slot should compose/attach at all.
     */
    val bannerEnabled: Boolean
        get() = config.adsEnabled && config.bannerEnabled

    /**
     * True once the SDK initialized AND consent permits ad requests — the
     * banner slot waits for this instead of polling. Starts false; stays
     * false forever when consent is denied/unavailable or the kill switch
     * is off, so no ad UI can compose.
     */
    val bannerReady: StateFlow<Boolean> = _bannerReady.asStateFlow()
}

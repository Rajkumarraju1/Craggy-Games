package com.rkdevstudios.craggygames.ads

import android.app.Application
import com.rkdevstudios.craggygames.BuildConfig

/**
 * SDK bootstrap for ads: build-variant identifiers and lazy Mobile Ads
 * SDK initialization.
 *
 * Debug builds use Google's official always-test ad-unit IDs; release builds
 * use the production IDs injected via BuildConfig from local.properties.
 */
object AdsSdk {

    /** Google's sample AdMob APPLICATION_ID (safe, test-only). */
    const val TEST_APP_ID: String = "ca-app-pub-3940256099942544~3347511713"

    /** Google's official TEST adaptive-banner unit. */
    const val TEST_BANNER_AD_UNIT_ID: String = "ca-app-pub-3940256099942544/6300978111"

    /** Google's official TEST interstitial unit. */
    const val TEST_INTERSTITIAL_AD_UNIT_ID: String = "ca-app-pub-3940256099942544/1033173712"

    /** Active adaptive-banner ad unit for the current build variant. */
    val BANNER_AD_UNIT_ID: String = BuildConfig.ADMOB_BANNER_AD_UNIT_ID

    /** Active interstitial ad unit for the current build variant. */
    val INTERSTITIAL_AD_UNIT_ID: String = BuildConfig.ADMOB_INTERSTITIAL_AD_UNIT_ID

    @Volatile
    private var initialized = false

    /**
     * Whether [initialize] has completed (async; does not imply readiness —
     * readiness is per-format once loads start succeeding).
     */
    val isInitialized: Boolean get() = initialized

    /**
     * Initializes the Google Mobile Ads SDK exactly once, on a background
     * thread per Google's recommendation, then invokes [onDone] on that
     * thread when the SDK is ready (or failed — this never throws).
     *
     * Called lazily from [AdsController.ensureReady] AFTER consent gathering,
     * and only when ads are enabled — never during app cold start, so the
     * SDK adds nothing to first-frame latency and is fully isolated from
     * catalog/provider code.
     */
    fun initialize(application: Application, onDone: (Boolean) -> Unit = {}) {
        if (initialized) {
            onDone(true)
            return
        }
        synchronized(this) {
            if (initialized) {
                onDone(true)
                return
            }
            // Background thread: MobileAds.initialize() may block briefly and
            // must never touch the main thread's first-frame work.
            Thread {
                val ok = runCatching {
                    com.google.android.gms.ads.MobileAds.initialize(application) { }
                }.isSuccess
                initialized = ok
                onDone(ok)
            }.start()
        }
    }
}

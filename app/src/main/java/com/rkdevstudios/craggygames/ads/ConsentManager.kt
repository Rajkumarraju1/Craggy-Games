package com.rkdevstudios.craggygames.ads

import android.app.Activity
import android.app.Application
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform

/**
 * UMP consent flow, fully isolated from game/catalog/WebView code.
 *
 * Gathers/refreshes Google consent information, presents the consent form
 * when required (EEA/UK/etc.), and exposes [canRequestAds]. Never throws on
 * network/form failures — ads simply stay unrequested until a later
 * successful pass. No assumptions are made about the user's consent status;
 * it is whatever Google's servers report for this device/region.
 *
 * Usage pattern (per Google's guide):
 *  1. [gather] on app start (when ads are enabled) — updates consent info.
 *  2. If privacy options are required (see [isPrivacyOptionsRequired]) ->
 *     [showForm] from an Activity.
 *  3. After consent settles, [canRequestAds] gates SDK init/ad requests.
 *  4. A settings entry point can call [showForm] again anytime ("privacy
 *     options") — the SDK re-renders only if applicable.
 */
class ConsentManager(private val application: Application) {

    /** Null until the first [gather] — UMP state cannot be read before that. */
    private var consentInformation: ConsentInformation? = null

    /** True once consent info has been gathered at least once. */
    @Volatile
    var isConsentInfoGathered: Boolean = false
        private set

    /**
     * Whether UMP currently has privacy options to present: a form is
     * available AND consent is REQUIRED for this device/region. False means
     * tapping a privacy-options entry point will (correctly) show no form —
     * the UI uses this to give honest feedback instead of silence.
     */
    @Volatile
    var isPrivacyOptionsRequired: Boolean = false
        private set

    /**
     * Whether ads may currently be requested: consent was either obtained,
     * or not required (e.g., outside regulated regions). Defaults to false
     * until the first gather completes — never assume consent.
     */
    @Volatile
    var canRequestAds: Boolean = false
        private set

    /** Latest error from gather/show, for observability/tests. Null = clean. */
    @Volatile
    var lastError: String? = null
        private set

    /**
     * Asynchronously updates consent information. Safe to call repeatedly;
     * [gatherAndThen] runs after every update with the fresh state. The UMP
     * API requires an Activity reference; the app is single-activity, so the
     * caller passes its one activity.
     */
    fun gather(activity: Activity, gatherAndThen: () -> Unit = {}) {
        runCatching {
            consentInformation = UserMessagingPlatform.getConsentInformation(application)
            val params = ConsentRequestParameters.Builder().build()
            consentInformation?.requestConsentInfoUpdate(
                activity,
                params,
                {
                    lastError = null
                    isConsentInfoGathered = true
                    refreshIsPrivacyOptionsRequired()
                    refreshCanRequestAds()
                    gatherAndThen()
                },
                { error ->
                    lastError = error.message
                    // Network/form-backend failure: keep prior state, don't
                    // block browsing. A later gather can succeed.
                    gatherAndThen()
                },
            )
        }.onFailure {
            lastError = it.message
            gatherAndThen()
        }
    }

    /**
     * Loads and presents the UMP consent form from [activity]. On success,
     * consent state refreshes and [onResult] runs with null error.
     *
     * IMPORTANT semantics: when no form is required for this device/region,
     * the SDK simply invokes the callback without showing anything — this is
     * NOT an error. [isPrivacyOptionsRequired] distinguishes the two cases so
     * callers can give the user honest feedback.
     */
    fun showForm(activity: Activity, onResult: (String?) -> Unit = {}) {
        runCatching {
            val ci = consentInformation
            val willShowForm =
                ci != null &&
                    ci.isConsentFormAvailable &&
                    ci.consentStatus == ConsentInformation.ConsentStatus.REQUIRED
            UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) {
                it?.let { e -> lastError = e.message }
                refreshCanRequestAds()
                // A required+available form that completed without error WAS
                // shown (the callback fires after dismissal); anything else
                // means no options apply right now.
                isPrivacyOptionsRequired = willShowForm && it == null
                onResult(lastError)
            }
        }.onFailure {
            lastError = it.message
            onResult(lastError)
        }
    }

    /** Re-evaluates [isPrivacyOptionsRequired] from the current consent status. */
    private fun refreshIsPrivacyOptionsRequired() {
        val ci = consentInformation
        isPrivacyOptionsRequired = ci != null &&
            ci.isConsentFormAvailable &&
            ci.consentStatus == ConsentInformation.ConsentStatus.REQUIRED
    }

    /** Re-evaluates [canRequestAds] from the current consent status. */
    private fun refreshCanRequestAds() {
        val ci = consentInformation ?: return
        canRequestAds = when (ci.consentStatus) {
            ConsentInformation.ConsentStatus.OBTAINED,
            ConsentInformation.ConsentStatus.NOT_REQUIRED,
            -> true
            else -> false // UNKNOWN or REQUIRED
        }
    }
}

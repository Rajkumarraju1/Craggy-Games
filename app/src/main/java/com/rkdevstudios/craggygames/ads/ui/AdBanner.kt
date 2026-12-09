package com.rkdevstudios.craggygames.ads.ui

import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.rkdevstudios.craggygames.ads.AdsController
import com.rkdevstudios.craggygames.ads.AdsSdk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Anchored adaptive banner slot — the ONLY ad UI in the app.
 *
 * Layout contract (Home and future browse screens):
 *
 *     content (LazyColumn)
 *         ↓
 *     [AdBanner]        ← anchored; never a grid item
 *         ↓
 *     Bottom navigation
 *
 * It never overlaps the nav bar, never appears in/over game cards or the
 * GameScreen WebView, and adds zero work to grid virtualization: while the
 * ad is unavailable the composable measures 0-height, so layout is identical
 * to the pre-ads app. When an ad loads, the AndroidView grows to the banner's
 * adaptive height (one-time relayout, no recomposition of content).
 *
 * The banner loads lazily — only after SDK init + consent allow requests —
 * and silently renders nothing otherwise.
 */
@Composable
fun AdBanner(controller: AdsController, modifier: Modifier = Modifier) {
    if (!controller.bannerEnabled) return

    // Readiness flows through a StateFlow so banner composition stays cheap
    // and re-checks only when ads state actually changes.
    val ready by controller.bannerReady.collectAsStateWithLifecycle()
    if (!ready) return

    AndroidView(
        modifier = modifier,
        factory = { context ->
            AdView(context).apply {
                setAdSize(AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(context, AdSize.FULL_WIDTH))
                adUnitId = AdsSdk.BANNER_AD_UNIT_ID
                // Adaptive banners need a container that wraps their height.
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
                loadAd(AdRequest.Builder().build())
            }
        },
        onRelease = { adView ->
            adView.destroy() // release the underlying WebView + listeners
        },
    )
}

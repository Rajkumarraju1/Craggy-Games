package com.rkdevstudios.craggygames.ui.game

import android.annotation.SuppressLint
import android.app.Activity
import android.content.pm.ActivityInfo
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.rkdevstudios.craggygames.data.Game
import com.rkdevstudios.craggygames.data.Orientation
import com.rkdevstudios.craggygames.data.ProviderConfigs

/**
 * Fullscreen WebView game screen.
 *
 * Preserves the functionality recovered from the old WebViewActivity:
 * JavaScript, DOM storage, tolerant mixed content, WebViewClient +
 * WebChromeClient, a loading indicator, in-game WebView back navigation,
 * and per-game orientation locking (the old REQUIRES_LANDSCAPE flag).
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun GameScreen(
    game: Game,
    onBack: () -> Unit,
    keepScreenOn: Boolean = false,
) {
    val activity = LocalActivity.current
    val context = LocalContext.current

    var isLoading by remember { mutableStateOf(true) }
    var progress by remember { mutableIntStateOf(0) }

    val webView = remember {
        createGameWebView(
            context = context,
            game = game,
            onLoaded = { isLoading = false },
            onProgress = { progress = it },
        )
    }

    LaunchedEffect(webView) {
        webView.loadUrl(game.gameUrl)
    }

    // Lock orientation per game while this screen is visible.
    DisposableEffect(game.orientation) {
        val original = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        activity?.requestedOrientation = when (game.orientation) {
            Orientation.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            Orientation.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            Orientation.UNSPECIFIED -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        onDispose {
            activity?.requestedOrientation = original
            // Stop game audio/video when leaving the screen.
            webView.onPause()
        }
    }

    // Optional "keep screen on while playing" (Settings > Gameplay, default
    // off). Applied only while this screen is composed; the flag is cleared
    // on exit so normal screen-timeout behavior is restored everywhere else.
    DisposableEffect(keepScreenOn) {
        val window = activity?.window
        if (keepScreenOn && window != null) {
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // Immersive fullscreen: hide status + nav bars while playing.
    DisposableEffect(Unit) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        controller?.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    // Back handling: first back press navigates the WebView back
    // (in-game menus/history), the next one leaves the game.
    BackHandler {
        if (webView.canGoBack()) {
            webView.goBack()
        } else {
            webView.stopLoading()
            webView.onPause()
            onBack()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        AndroidView(
            factory = { webView },
            modifier = Modifier.fillMaxSize(),
            // Full teardown: stop active JS/loads and detach clients before destroying
            // so WebView shutdown does not stall the UI thread or leak renderer state.
            onRelease = { view ->
                view.stopLoading()
                view.onPause()
                view.webChromeClient = null
                view.webViewClient = WebViewClient()
                (view.parent as? ViewGroup)?.removeView(view)
                view.removeAllViews()
                view.destroy()
            },
        )

        // Loading overlay — the modern version of the old centered ProgressBar.
        AnimatedVisibility(
            visible = isLoading,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center),
        ) {
            CircularProgressIndicator(
                color = Color.White,
                modifier = Modifier.size(52.dp),
            )
        }

        // Always-visible close button so players can leave even when the
        // game page intercepts gestures or the WebView history is long.
        IconButton(
            onClick = {
                webView.stopLoading()
                webView.onPause()
                onBack()
            },
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = 10.dp, start = 6.dp),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back to games",
                tint = Color.White.copy(alpha = 0.85f),
            )
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun createGameWebView(
    context: android.content.Context,
    game: Game,
    onLoaded: () -> Unit,
    onProgress: (Int) -> Unit,
): WebView = WebView(context).apply {
    layoutParams = ViewGroup.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT,
    )

    // What the old WebViewActivity enabled:
    settings.javaScriptEnabled = true
    settings.domStorageEnabled = true
    settings.mediaPlaybackRequiresUserGesture = false
    settings.loadWithOverviewMode = true
    settings.useWideViewPort = true
    settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
    settings.cacheMode = WebSettings.LOAD_DEFAULT
    settings.javaScriptCanOpenWindowsAutomatically = true

    setBackgroundColor(android.graphics.Color.BLACK)

    webViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(
            view: WebView,
            request: WebResourceRequest,
        ): Boolean {
            // Provider-aware allowlist (see ProviderConfig): keep the game
            // provider's own traffic inside the game screen; hand anything
            // else (external "more games" links, logins, top-level ad
            // navigations) to the browser. Unknown providers allow nothing.
            val allowed = ProviderConfigs.forGame(game)?.isHostAllowed(request.url.host) ?: false
            return !allowed
        }
    }
    webChromeClient = object : WebChromeClient() {
        override fun onProgressChanged(view: WebView?, newProgress: Int) {
            onProgress(newProgress)
            if (newProgress >= 85) onLoaded()
        }
    }
}

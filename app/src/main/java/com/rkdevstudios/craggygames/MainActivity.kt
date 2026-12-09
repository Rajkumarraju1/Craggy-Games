package com.rkdevstudios.craggygames

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.rkdevstudios.craggygames.ui.game.GameScreen
import com.rkdevstudios.craggygames.ui.home.HomeScreen
import com.rkdevstudios.craggygames.ui.home.HomeViewModel
import com.rkdevstudios.craggygames.ui.settings.SettingsScreen
import com.rkdevstudios.craggygames.ui.theme.CraggyGamesTheme

/**
 * Single-activity Compose app.
 *
 * Two destinations:
 *  - "home": the game catalog
 *  - "game/{slug}": fullscreen WebView play screen
 *
 * The catalog is refreshable: it starts as the bundled list and is replaced
 * by the hosted JSON catalog (see docs/catalog/) whenever that can be loaded,
 * so games can be added without an app update. The repository and library
 * are owned by [CraggyApplication], so they survive configuration changes.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CraggyGamesTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    CraggyNavHost()
                }
            }
        }
    }
}

@Composable
private fun CraggyNavHost() {
    val navController = rememberNavController()
    val activity = androidx.compose.ui.platform.LocalContext.current as ComponentActivity

    // Process singletons owned by the Application — stable across rotation.
    val repository = rememberCraggyApp().gameRepository
    val libraryStore = rememberCraggyApp().libraryStore
    val settingsStore = rememberCraggyApp().settingsStore
    val ads = rememberCraggyApp().adsController

    // The game most recently opened — identity for the session-end event.
    var lastGameSlug by remember { androidx.compose.runtime.mutableStateOf("") }
    var lastGameProvider by remember { androidx.compose.runtime.mutableStateOf("") }

    NavHost(navController = navController, startDestination = "home") {
        composable("home") {
            val viewModel: HomeViewModel = viewModel(
                factory = viewModelFactory {
                    initializer {
                        HomeViewModel(
                            repository = repository,
                            libraryStore = libraryStore,
                        )
                    }
                },
            )
            HomeScreen(
                onGameClick = { game ->
                    libraryStore.recordPlay(game.slug)
                    lastGameSlug = game.slug
                    lastGameProvider = game.provider
                    ads.onGameSessionStarted(game.slug, game.provider)
                    navController.navigate("game/${game.slug}")
                },
                onSettingsClick = { navController.navigate("settings") },
                viewModel = viewModel,
            )
            // Game→home transition gate: runs when this destination is the
            // current one AND the navigation back-stack changes (i.e., a game
            // destination popped). Home is already visible/composed here —
            // the ad never shows over the WebView. Idempotent per game
            // session via the controller's pending-decision guard.
            val currentDestination by navController.currentBackStackEntryFlow
                .collectAsState(initial = null)
            LaunchedEffect(currentDestination) {
                val route = currentDestination?.destination?.route
                if (route == "home" && ads.hasPendingGameEndDecision) {
                    ads.onGameSessionEnded(lastGameSlug, lastGameProvider)
                    ads.maybeShowInterstitialAfterGame(activity)
                }
            }
        }
        composable(
            route = "game/{slug}",
            arguments = listOf(navArgument("slug") { type = NavType.StringType }),
        ) { backStackEntry ->
            val slug = backStackEntry.arguments?.getString("slug").orEmpty()
            lastGameSlug = slug
            // Reactive lookup: a game opened right as the hosted catalog swaps
            // in still resolves, even if it wasn't in the bundled list.
            val games by repository.gamesFlow.collectAsState()
            val game = remember(slug, games) { games.firstOrNull { it.slug == slug } }
            if (game == null) {
                navController.popBackStack()
                return@composable
            }
            GameScreen(
                game = game,
                keepScreenOn = settingsStore.keepScreenOn.collectAsState().value,
                onBack = { navController.popBackStack() },
            )
        }
        composable("settings") {
            SettingsScreen(
                settingsStore = settingsStore,
                libraryStore = libraryStore,
                gameRepository = repository,
                adsController = ads,
                onBack = { navController.popBackStack() },
            )
        }
    }
}

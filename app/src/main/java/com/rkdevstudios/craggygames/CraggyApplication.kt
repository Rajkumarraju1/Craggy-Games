package com.rkdevstudios.craggygames

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.rkdevstudios.craggygames.ads.AdsController
import com.rkdevstudios.craggygames.data.CatalogRemoteSource
import com.rkdevstudios.craggygames.data.GameMonetizeRemoteSource
import com.rkdevstudios.craggygames.data.GameRepository
import com.rkdevstudios.craggygames.data.LibraryStore
import com.rkdevstudios.craggygames.data.SettingsStore

/**
 * Owns the app-singleton data layer.
 *
 * The repository and library store must outlive any single composition:
 * when they lived in `remember {}` inside MainActivity, every rotation
 * recreated the repository and re-triggered a hosted-catalog network
 * refresh. Registered as `android:name` in the manifest; retrieved in
 * composables via [rememberCraggyApp].
 */
class CraggyApplication : Application() {

    val gameRepository: GameRepository by lazy {
        GameRepository(
            remoteSource = CatalogRemoteSource(this),
            gamemonetizeSource = GameMonetizeRemoteSource(this),
        ).apply { startRefresh() }
    }

    val libraryStore: LibraryStore by lazy { LibraryStore(this) }

    /** App settings (currently: keep screen on while playing). */
    val settingsStore: SettingsStore by lazy { SettingsStore(this) }

    /**
     * Ads facade (Phase B). Lazy like the other singletons: constructing it
     * is free — the SDK/consent pipeline only starts when [AdsController.start]
     * is invoked from the UI after first frame, so cold-start latency and
     * catalog loading are untouched. With ads disabled it stays fully inert.
     */
    val adsController: AdsController by lazy { AdsController(this) }
}

/** The [CraggyApplication] instance from any composable. */
@Composable
fun rememberCraggyApp(): CraggyApplication =
    LocalContext.current.applicationContext as CraggyApplication

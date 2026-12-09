package com.rkdevstudios.craggygames.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Locally persisted app settings.
 *
 * Deliberately tiny and shaped like [LibraryStore]: SharedPreferences is
 * plenty for a handful of booleans, and the state is exposed as a StateFlow
 * so the UI observes changes live. Lives on [CraggyApplication] so the
 * values survive rotation and process-lifetime events like any other
 * data-layer singleton.
 *
 * Only settings backed by real functionality live here. Nothing account-,
 * profile-, or sync-related belongs in this app.
 */
class SettingsStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /**
     * Keep the screen on while a game is running. Default OFF: the user
     * opts in, and the flag is applied only while [com.rkdevstudios.craggygames.ui.game.GameScreen]
     * is active (normal system behavior is restored on exit there).
     */
    private val _keepScreenOn = MutableStateFlow(prefs.getBoolean(KEY_KEEP_SCREEN_ON, false))
    val keepScreenOn: StateFlow<Boolean> = _keepScreenOn.asStateFlow()

    fun setKeepScreenOn(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_KEEP_SCREEN_ON, enabled).apply()
        _keepScreenOn.value = enabled
    }

    private companion object {
        const val PREFS_NAME = "craggy_settings"
        const val KEY_KEEP_SCREEN_ON = "keep_screen_on"
    }
}

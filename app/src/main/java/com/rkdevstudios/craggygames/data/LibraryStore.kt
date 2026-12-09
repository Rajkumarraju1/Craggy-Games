package com.rkdevstudios.craggygames.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Locally persisted player library: favorited games and recently played games.
 *
 * SharedPreferences is enough here (a few slugs, no queries, no migrations)
 * and keeps the app free of a database dependency. State is exposed as
 * StateFlows so the UI updates live whenever it changes.
 */
class LibraryStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _favoriteSlugs = MutableStateFlow(readFavoriteSlugs())
    val favoriteSlugs: StateFlow<Set<String>> = _favoriteSlugs.asStateFlow()

    private val _recentlyPlayedSlugs = MutableStateFlow(readRecentlyPlayed())
    val recentlyPlayedSlugs: StateFlow<List<String>> = _recentlyPlayedSlugs.asStateFlow()

    fun isFavorite(slug: String): Boolean = slug in _favoriteSlugs.value

    /** Adds the game to favorites, or removes it if it was already there. */
    fun toggleFavorite(slug: String) {
        val updated = _favoriteSlugs.value.toMutableSet()
        if (slug in updated) updated.remove(slug) else updated.add(slug)
        prefs.edit().putStringSet(KEY_FAVORITES, updated).apply()
        _favoriteSlugs.value = updated
    }

    /** Called when a game is opened; moves it to the front of the recents list. */
    fun recordPlay(slug: String) {
        val updated = buildList {
            add(slug)
            addAll(_recentlyPlayedSlugs.value.filterNot { it == slug })
        }.take(RECENT_LIMIT)
        prefs.edit().putString(KEY_RECENT, updated.joinToString(SEPARATOR)).apply()
        _recentlyPlayedSlugs.value = updated
    }

    /** Removes every recently-played entry (Settings > Data). */
    fun clearRecentlyPlayed() {
        prefs.edit().remove(KEY_RECENT).apply()
        _recentlyPlayedSlugs.value = emptyList()
    }

    /** Removes every favorite (Settings > Data). */
    fun clearFavorites() {
        prefs.edit().remove(KEY_FAVORITES).apply()
        _favoriteSlugs.value = emptySet()
    }

    private fun readFavoriteSlugs(): Set<String> =
        prefs.getStringSet(KEY_FAVORITES, emptySet()).orEmpty()

    private fun readRecentlyPlayed(): List<String> =
        prefs.getString(KEY_RECENT, null)
            ?.split(SEPARATOR)
            ?.filter { it.isNotBlank() }
            .orEmpty()

    private companion object {
        const val PREFS_NAME = "craggy_library"
        const val KEY_FAVORITES = "favorite_slugs"
        const val KEY_RECENT = "recently_played"

        /** Slugs are URL-safe ([a-z0-9-]), so this control char is a safe separator. */
        const val SEPARATOR = "\u0001"
        const val RECENT_LIMIT = 10
    }
}

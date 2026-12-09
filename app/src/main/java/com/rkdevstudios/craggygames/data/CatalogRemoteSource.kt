package com.rkdevstudios.craggygames.data

import android.content.Context
import android.util.Log
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Loads the game catalog from a hosted JSON file over HTTPS.
 *
 * The JSON lives at [catalogUrl] (see docs/catalog/README.md for the schema
 * and hosting instructions) and is generated from the bundled catalog by
 * tools/export_catalog.py — add games to the hosted file and every installed
 * app picks them up on next launch, no app update needed.
 *
 * Resilience strategy:
 *  1. Try the network. On success, the response is validated and cached.
 *  2. On any failure (offline, bad response, malformed JSON), fall back to
 *     the last successfully cached copy.
 *  3. If neither works, [FetchResult.Unavailable] tells the repository to
 *     keep whatever it already has (the bundled list on first launch).
 *
 * Uses org.json (part of the Android SDK) instead of a serialization
 * library, so no extra dependency is introduced.
 */
class CatalogRemoteSource(private val context: Context) {

    /** Outcome of a load attempt. */
    sealed interface FetchResult {
        /** A usable catalog was produced. [fromCache] is true when offline fallback served it. */
        data class Success(val games: List<Game>, val fromCache: Boolean) : FetchResult

        /** Neither network nor cache produced a catalog. */
        data object Unavailable : FetchResult
    }

    /**
     * Hosted catalog location. Update this constant after uploading
     * docs/catalog/games.json to your host (must be HTTPS).
     */
    private val catalogUrl: String = "https://rkdevstudios.com/craggygames/games.json"

    suspend fun load(): FetchResult {
        return try {
            val games = withContext(Dispatchers.IO) { fetchFromNetwork() }
            withContext(Dispatchers.IO) { writeCache(games) }
            FetchResult.Success(games, fromCache = false)
        } catch (t: Throwable) {
            Log.w(TAG, "Remote catalog unavailable, falling back (${t.message})")
            val cached = withContext(Dispatchers.IO) { readCache() }
            if (cached.isNullOrEmpty()) FetchResult.Unavailable else FetchResult.Success(cached, fromCache = true)
        }
    }

    private fun fetchFromNetwork(): List<Game> {
        val connection = URL(catalogUrl).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.requestMethod = "GET"
            connection.instanceFollowRedirects = true
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("HTTP $code")
            val body = connection.inputStream.use { it.readBytes() }.toString(Charsets.UTF_8)
            return parseGames(body)
        } finally {
            connection.disconnect()
        }
    }

    /** Parses and validates the hosted JSON document. Throws on unusable input. */
    private fun parseGames(body: String): List<Game> {
        val root = JSONObject(body)
        val array = root.getJSONArray("games")
        val games = gamesFromJsonArray(array)
        if (games.isEmpty()) throw IOException("Hosted catalog contains no valid games")
        return games
    }

    private fun writeCache(games: List<Game>) {
        try {
            val array = JSONArray()
            games.forEach { game ->
                array.put(
                    JSONObject().apply {
                        put("title", game.title)
                        put("slug", game.slug)
                        put("thumbnailUrl", game.thumbnailUrl)
                        put("squareImageUrl", game.squareImageUrl)
                        put("gameUrl", game.gameUrl)
                        put("category", game.category)
                        put("tags", game.tags)
                        put("orientation", game.orientation.name)
                        put("provider", game.provider)
                    },
                )
            }
            cacheFile().writeText(array.toString())
        } catch (t: Throwable) {
            // Cache write failure must never break a successful fetch.
            Log.w(TAG, "Could not cache catalog: ${t.message}")
        }
    }

    private fun readCache(): List<Game>? = try {
        val file = cacheFile()
        if (!file.exists()) {
            null
        } else {
            gamesFromJsonArray(JSONArray(file.readText())).ifEmpty { null }
        }
    } catch (t: Throwable) {
        Log.w(TAG, "Cached catalog unreadable: ${t.message}")
        null
    }

    private fun cacheFile(): File =
        File(context.applicationContext.filesDir, CACHE_FILE_NAME)

    /**
     * Deletes the cached hosted catalog (Settings > Data > Clear cached
     * catalog). Only the CrazyGames hosted-JSON cache is removed — the
     * GameMonetize feed cache is owned by [GameMonetizeRemoteSource]. The
     * next refresh repopulates it; until then the bundled fallback serves.
     */
    fun clearCache() {
        try {
            cacheFile().delete()
        } catch (t: Throwable) {
            Log.w(TAG, "Could not clear catalog cache: ${t.message}")
        }
    }

    private companion object {
        const val TAG = "CatalogRemote"
        const val CACHE_FILE_NAME = "cached_games.json"
        const val CONNECT_TIMEOUT_MS = 10_000
        const val READ_TIMEOUT_MS = 10_000
    }
}

/**
 * Maps a JSON array of catalog entries to [Game]s, skipping invalid entries
 * instead of failing the whole catalog. Requires HTTPS URLs so the app never
 * loads game or image content over cleartext.
 *
 * The `provider` field is optional for backward compatibility: hosted JSON
 * files (and caches) written before the field existed are treated as
 * CrazyGames content, which is all they ever contained.
 */
internal fun gamesFromJsonArray(array: JSONArray): List<Game> {
    val games = ArrayList<Game>(array.length())
    for (i in 0 until array.length()) {
        try {
            val item = array.getJSONObject(i)
            val game = Game(
                title = item.getString("title"),
                slug = item.getString("slug"),
                thumbnailUrl = item.getString("thumbnailUrl"),
                squareImageUrl = item.optString("squareImageUrl", ""),
                gameUrl = item.getString("gameUrl"),
                category = item.optString("category", ""),
                tags = item.optString("tags", ""),
                orientation = runCatching {
                    Orientation.valueOf(item.optString("orientation", "UNSPECIFIED"))
                }.getOrDefault(Orientation.UNSPECIFIED),
                provider = item.optString("provider", "crazygames"),
            )
            val isValid = game.title.isNotBlank() &&
                game.slug.isNotBlank() &&
                game.thumbnailUrl.startsWith("https://") &&
                game.gameUrl.startsWith("https://")
            if (isValid) games.add(game)
        } catch (t: Throwable) {
            // Skip malformed entries; the rest of the catalog stays usable.
        }
    }
    return games
}

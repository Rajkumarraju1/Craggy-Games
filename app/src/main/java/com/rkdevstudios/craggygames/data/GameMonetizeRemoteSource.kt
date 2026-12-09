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
 * Loads the GameMonetize catalog from their publisher RSS/JSON feed.
 *
 * The feed (see https://gamemonetize.com/rss-builder) is a public JSON
 * array of game entries with id, title, description, instructions, url
 * (the direct playable embed URL), category, tags, thumbnail, width and
 * height. Entries are validated, normalized into our [Game] model
 * (provider = "gamemonetize", slug = "gamemonetize-{id}") and cached
 * separately from the CrazyGames hosted catalog.
 *
 * Resilience strategy (same shape as [CatalogRemoteSource]):
 *  1. Try the network. On success, the response is validated and cached.
 *  2. On any failure, fall back to the last successfully cached copy.
 *  3. If neither works, [FetchResult.Unavailable] tells the repository to
 *     keep the GameMonetize part of the catalog empty. A GameMonetize
 *     outage can never remove or block the CrazyGames games.
 *
 * The parsed description/instructions fields have no counterpart in the
 * current [Game] model (kept for CrazyGames API compatibility), so they
 * are validated implicitly but not stored.
 */
class GameMonetizeRemoteSource(private val context: Context) {

    /** Outcome of a load attempt. */
    sealed interface FetchResult {
        /** A usable catalog was produced. [fromCache] is true when offline fallback served it. */
        data class Success(val games: List<Game>, val fromCache: Boolean) : FetchResult

        /** Neither network nor cache produced a catalog. */
        data object Unavailable : FetchResult
    }

    /**
     * GameMonetize feed location — the single configuration point for this
     * provider (no publisher credentials are needed for the public feed;
     * if a publisher-account feed URL is ever required, it goes here and
     * nowhere else).
     *
     * This is the direct upstream feed host. The documented
     * gamemonetize.com/rss.php endpoint 301-redirects here but mangles
     * query params in the process (it ignores `num`), so the app hits
     * rss.gamemonetize.com directly. The upstream endpoint serves the full
     * catalog (~5000 games, ~4 MB) and ignores `num` as well — there is no
     * server-side paging — hence the [CACHE_TTL_MS] freshness window below:
     * the feed is fetched at most once a day per install, and the cached
     * copy is used otherwise.
     */
    private val feedUrl: String = "https://rss.gamemonetize.com/rssfeed.php?format=json"

    suspend fun load(): FetchResult {
        // Cache-first with a freshness window: a 4 MB feed is not worth
        // re-fetching on every app start when the catalog changes at most
        // daily. A fresh cache short-circuits the network entirely.
        val cached = withContext(Dispatchers.IO) { readCache() }
        if (!cached.isNullOrEmpty() && withContext(Dispatchers.IO) { isCacheFresh() }) {
            return FetchResult.Success(cached, fromCache = true)
        }
        return try {
            val games = withContext(Dispatchers.IO) { fetchFromNetwork() }
            withContext(Dispatchers.IO) { writeCache(games) }
            FetchResult.Success(games, fromCache = false)
        } catch (t: Throwable) {
            Log.w(TAG, "GameMonetize feed unavailable, falling back (${t.message})")
            if (cached.isNullOrEmpty()) FetchResult.Unavailable else FetchResult.Success(cached, fromCache = true)
        }
    }

    private fun fetchFromNetwork(): List<Game> {
        val connection = URL(feedUrl).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.requestMethod = "GET"
            connection.instanceFollowRedirects = true
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("HTTP $code")
            val body = connection.inputStream.use { it.readBytes() }.toString(Charsets.UTF_8)
            return parseFeed(body)
        } finally {
            connection.disconnect()
        }
    }

    /** Parses and validates the feed JSON. Throws on unusable input. */
    private fun parseFeed(body: String): List<Game> {
        val games = gameMonetizeGamesFromJsonArray(JSONArray(body))
        if (games.isEmpty()) throw IOException("GameMonetize feed contained no valid games")
        return games
    }

    /**
     * Cache uses the same field format as the hosted-catalog cache, so
     * [gamesFromJsonArray] reads it back (the entries always carry their
     * provider, so they are never mis-stamped as CrazyGames).
     */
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
            cacheTimestampFile().writeText(System.currentTimeMillis().toString())
        } catch (t: Throwable) {
            // Cache write failure must never break a successful fetch.
            Log.w(TAG, "Could not cache GameMonetize catalog: ${t.message}")
        }
    }

    /** True when the cache was written within [CACHE_TTL_MS]. */
    private fun isCacheFresh(): Boolean = try {
        val file = cacheTimestampFile()
        file.exists() &&
            System.currentTimeMillis() - file.readText().trim().toLong() < CACHE_TTL_MS
    } catch (t: Throwable) {
        false // unreadable timestamp = stale; refetch
    }

    private fun readCache(): List<Game>? = try {
        val file = cacheFile()
        if (!file.exists()) {
            null
        } else {
            gamesFromJsonArray(JSONArray(file.readText()))
                .filter { it.provider == ProviderConfigs.GAMEMONETIZE }
                .ifEmpty { null }
        }
    } catch (t: Throwable) {
        Log.w(TAG, "Cached GameMonetize catalog unreadable: ${t.message}")
        null
    }

    private fun cacheFile(): File =
        File(context.applicationContext.filesDir, CACHE_FILE_NAME)

    private fun cacheTimestampFile(): File =
        File(context.applicationContext.filesDir, CACHE_FILE_NAME + ".ts")

    /**
     * Deletes the cached GameMonetize feed and its freshness timestamp
     * (Settings > Data > Clear cached catalog). The next [load] refetches
     * from the network; until then the contribution is empty and only the
     * CrazyGames side (bundled/hosted) serves — by design.
     */
    fun clearCache() {
        try {
            cacheFile().delete()
            cacheTimestampFile().delete()
        } catch (t: Throwable) {
            Log.w(TAG, "Could not clear GameMonetize cache: ${t.message}")
        }
    }

    private companion object {
        const val TAG = "GameMonetizeSource"
        const val CACHE_FILE_NAME = "cached_games_gamemonetize.json"
        const val CONNECT_TIMEOUT_MS = 10_000
        const val READ_TIMEOUT_MS = 10_000

        /** Refetch the full ~4 MB feed at most once per day per install. */
        const val CACHE_TTL_MS = 24 * 60 * 60 * 1000L
    }
}

/**
 * Maps GameMonetize feed entries to [Game]s, skipping invalid entries
 * instead of failing the whole feed.
 *
 * Content-safety rules (mirrored by tools/fetch_gamemonetize.py):
 *  - must have an id and a non-blank title
 *  - `url` must be an HTTPS URL — this is the provider's direct playable
 *    embed URL (html5.gamemonetize.co/{id}/); the GameMonetize game-info
 *    page is never opened in the WebView
 *  - `thumb` must be an HTTPS URL (the feed's field is named `thumb`,
 *    with `thumbnail` accepted as an alias for robustness)
 *  - dimensions must be paired (both present or both absent); orientation
 *    is derived from them when usable, UNSPECIFIED otherwise
 */
internal fun gameMonetizeGamesFromJsonArray(array: JSONArray): List<Game> {
    val games = ArrayList<Game>(array.length())
    for (i in 0 until array.length()) {
        try {
            val item = array.getJSONObject(i)
            val id = item.optString("id").trim()
            val title = item.optString("title").trim()
            val playUrl = item.optString("url").trim()
            // The feed field is "thumb"; accept "thumbnail" as an alias.
            val thumbnail = item.optString("thumb").ifEmpty { item.optString("thumbnail") }.trim()
            if (id.isEmpty() || title.isEmpty()) continue
            if (!playUrl.startsWith("https://")) continue
            if (!thumbnail.startsWith("https://")) continue
            val width = item.optInt("width", 0)
            val height = item.optInt("height", 0)
            if ((width > 0) != (height > 0)) continue // half-specified dimensions

            games.add(
                Game(
                    title = title,
                    // Stable unique id from the provider's game id, never the
                    // title (titles collide and change).
                    slug = "gamemonetize-$id",
                    thumbnailUrl = thumbnail,
                    // The feed has no square art; featured cards fall back
                    // to the landscape thumbnail.
                    squareImageUrl = "",
                    gameUrl = playUrl,
                    category = item.optString("category").trim(),
                    tags = item.optString("tags").trim(),
                    orientation = orientationFromDimensions(width, height),
                    provider = ProviderConfigs.GAMEMONETIZE,
                ),
            )
        } catch (t: Throwable) {
            // Skip malformed entries; the rest of the feed stays usable.
        }
    }
    return games
}

/**
 * Derives [Orientation] from the feed's width/height metadata. Square or
 * missing dimensions leave the game unspecified (follow the system).
 */
internal fun orientationFromDimensions(width: Int, height: Int): Orientation =
    when {
        width <= 0 || height <= 0 -> Orientation.UNSPECIFIED
        width > height -> Orientation.LANDSCAPE
        height > width -> Orientation.PORTRAIT
        else -> Orientation.UNSPECIFIED
    }

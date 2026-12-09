package com.rkdevstudios.craggygames.data

/**
 * Per-provider configuration.
 *
 * Each game provider gets one entry here. Anything a provider needs to
 * customize — today the WebView URL allowlist, later things like ad
 * settings or metadata quirks — lives on its [ProviderConfig], keyed by
 * [Game.provider]. Adding a future provider means adding an entry here;
 * no UI or WebView code needs to change.
 */
data class ProviderConfig(
    /** Stable provider id, matching [Game.provider] (e.g. "crazygames"). */
    val id: String,

    /**
     * Host suffixes the in-game WebView may navigate within. Everything
     * else (logins, external "more games" links, ads that try to navigate
     * the top-level page) is handed to the external browser instead of
     * hijacking the game screen. Matched with [String.endsWith] on the
     * lowercase host, so "crazygames.com" also covers its subdomains.
     */
    val allowedWebHosts: Set<String>,
) {
    /**
     * True when the WebView should keep [host]'s traffic inside the game
     * screen. Unknown providers allow nothing (every navigation goes to
     * the browser) — the safe default.
     */
    fun isHostAllowed(host: String?): Boolean {
        if (host == null) return false
        val h = host.lowercase()
        return allowedWebHosts.any { h == it || h.endsWith(".$it") }
    }
}

/**
 * The provider registry. Games whose provider has no entry here get the
 * safe default behavior (nothing allowed inside the WebView).
 */
object ProviderConfigs {

    /** Provider id constants — keep in sync with the [configs] registry. */
    const val CRAZYGAMES = "crazygames"
    const val GAMEMONETIZE = "gamemonetize"

    private val configs = mapOf(
        // CrazyGames: the game page plus its game/image CDNs, which the
        // pages of our existing catalog navigate among.
        CRAZYGAMES to ProviderConfig(
            id = CRAZYGAMES,
            allowedWebHosts = setOf("crazygames.com"),
        ),

        // GameMonetize: only the two hosts the provider's own game embed
        // URLs live on (https://html5.gamemonetize.co/{gameId}/ and the
        // html5.gamemonetize.games variant). Deliberately NOT a broad
        // *.gamemonetize.com entry — the portal/site hosts must never be
        // navigable from inside the game WebView.
        GAMEMONETIZE to ProviderConfig(
            id = GAMEMONETIZE,
            allowedWebHosts = setOf(
                "html5.gamemonetize.co",
                "html5.gamemonetize.games",
            ),
        ),
    )

    fun byId(providerId: String): ProviderConfig? = configs[providerId]

    /** Provider config for a game, or null when the provider is unknown. */
    fun forGame(game: Game): ProviderConfig? = byId(game.provider)
}

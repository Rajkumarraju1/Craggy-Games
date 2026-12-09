package com.rkdevstudios.craggygames.data

/**
 * How a game wants its screen oriented.
 *
 * Mirrors the CrazyGames metadata and the REQUIRES_LANDSCAPE flag
 * recovered from the old APK.
 */
enum class Orientation {
    /** Game handles both orientations fine (or adapts itself). Follow the system. */
    UNSPECIFIED,

    /** Game is designed for portrait; lock the game screen to portrait. */
    PORTRAIT,

    /** Game is designed for landscape; lock the game screen to landscape. */
    LANDSCAPE,
}

/**
 * A single game in the catalog.
 *
 * Same three essentials as the old GameModel (title, imageUrl, gameUrl),
 * plus metadata that powers the modern UI (category, tags, orientation,
 * a square image for featured cards).
 *
 * @param provider which provider serves this game (e.g. "crazygames").
 *   Drives provider-specific behavior such as the WebView URL allowlist
 *   (see [ProviderConfigs]). Defaults to "crazygames" so bundled entries
 *   and older hosted JSON files (which predate the field) keep working.
 */
data class Game(
    val title: String,
    /** URL-safe identifier, e.g. "paint-the-flag". */
    val slug: String,
    /** Landscape (16:9) cover shown in the grid. */
    val thumbnailUrl: String,
    /** Square (1:1) image used for featured cards; may be empty. */
    val squareImageUrl: String = "",
    /** Page URL the WebView loads; the game itself runs inside it. */
    val gameUrl: String,
    /** Primary category, e.g. "Puzzle". */
    val category: String = "",
    /** Slash-separated category path, e.g. "Puzzle/Logic". */
    val tags: String = "",
    val orientation: Orientation = Orientation.UNSPECIFIED,
    val provider: String = "crazygames",
) {
    /** Secondary tag (last path segment) for a chip on the card, if any. */
    val subcategory: String
        get() = tags.substringAfter('/', "").ifEmpty { category }
}

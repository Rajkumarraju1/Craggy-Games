package com.rkdevstudios.craggygames.data

/**
 * Merges per-provider catalogs into one deduplicated list.
 *
 * CrazyGames entries always win collisions: they are the curated original
 * catalog — hand-recovered, live-verified thumbnails, and slugs already
 * stored in players' favorites/recents. A GameMonetize entry is dropped
 * only when it duplicates an already-kept game (same normalized title or
 * same slug); unique GameMonetize games always pass through.
 */
object CatalogMerger {

    /** Per-merge numbers, used for logging and diagnostics. */
    data class Stats(
        val crazygamesCount: Int,
        val gamemonetizeCount: Int,
        val deduplicatedCount: Int,
        val totalCount: Int,
    )

    data class Merged(val games: List<Game>, val stats: Stats)

    fun merge(crazygames: List<Game>, gamemonetize: List<Game>): Merged {
        val games = ArrayList<Game>(crazygames.size + gamemonetize.size)
        val seenSlugs = HashSet<String>(crazygames.size * 2)
        val seenTitles = HashSet<String>(crazygames.size * 2)
        var deduplicated = 0

        fun add(game: Game): Boolean {
            if (!seenSlugs.add(game.slug)) return false
            if (!seenTitles.add(normalizeTitle(game.title))) return false
            games.add(game)
            return true
        }

        crazygames.forEach { add(it) }
        gamemonetize.forEach { if (!add(it)) deduplicated++ }

        return Merged(
            games = games,
            stats = Stats(
                crazygamesCount = crazygames.size,
                gamemonetizeCount = gamemonetize.size - deduplicated,
                deduplicatedCount = deduplicated,
                totalCount = games.size,
            ),
        )
    }

    /**
     * Deterministic title normalization for duplicate detection: lowercase,
     * strip everything except letters and digits, collapse the rest to
     * single spaces. "8 Ball Billiards Classic" and "8-Ball Billiards
     *  classic!" normalize identically; "Bejeweled" and "Bejeweled 2"
     * stay distinct.
     */
    internal fun normalizeTitle(title: String): String =
        title.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()
}

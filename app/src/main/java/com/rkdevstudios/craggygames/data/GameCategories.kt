package com.rkdevstudios.craggygames.data

/**
 * Case- and whitespace-insensitive category normalization for the merged catalog.
 *
 * Different providers style the same category differently (.IO vs .io, " Action "
 * vs "Action", "Action" vs "ACTION"). Left alone, the home screen's category bar
 * shows each styling as a separate chip and - because chips filter via exact
 * string match - selecting one misses the games of the other stylings. This
 * object collapses them at the data layer, before the UI ever sees the catalog:
 *
 *  - [keyOf] maps any spelling to one canonical key (lowercase, whitespace
 *    collapsed and trimmed, then resolved through the [SYNONYMS] table);
 *  - [Canonicalizer] maps those keys to one clean display name each (the
 *    first variant seen wins, so already-shipped chips keep their labels).
 *
 * Category names only. Titles, tags, slugs, and provider IDs are untouched.
 */
object GameCategories {

    /**
     * Normalized identity of a category. Two categories with equal [key] are
     * the same category regardless of case or surrounding/inner whitespace;
     * [display] is the one clean name the UI shows for the whole group.
     */
    data class Normalized(val key: String, val display: String)

    /**
     * Config-driven synonym table: normalized category keys that different
     * providers spell differently but mean the same thing. The KEY is the
     * category as a provider ships it (already in [keyOf] output shape);
     * the VALUE is the canonical key the group resolves to (same shape).
     *
     * This is the extension point for future providers: to merge two
     * spellings of one category, add a single "their-spelling" to
     * "our-spelling" line here - no other file needs to change. Entries
     * must already be lowercase with single spaces (the [keyOf] output
     * shape); multi-step chains (a -> b -> c) are deliberately not
     * resolved - point every spelling directly at its canonical key.
     *
     * Only identity (the key) is mapped. The chip's display name is decided
     * separately by [Canonicalizer]: first variant seen, CrazyGames first,
     * so the curated spelling keeps labeling the whole group.
     */
    private val SYNONYMS: Map<String, String> = mapOf(
        // GameMonetize ships the plural "Puzzles"; CrazyGames uses "Puzzle".
        "puzzles" to "puzzle",
    )

    /**
     * The normalized key for a category name: trimmed, lowercased, every
     * run of whitespace collapsed to a single space, then resolved through
     * the [SYNONYMS] table. Null for blank input - blank categories carry
     * no normalization (the UI filters them from the chip bar).
     *
     *     ".IO" == ".Io" == ".io" == " .io "   ->  ".io"
     *     "  Action  " == "Action" == "ACTION" ->  "action"
     *     "Puzzles" == " PUZZLES " == "Puzzle" ->  "puzzle"  (synonym)
     */
    fun keyOf(category: String): String? {
        val base = category.trim()
            .takeIf { it.isNotEmpty() }
            ?.lowercase()
            ?.replace(WHITESPACE, " ")
            ?: return null
        return SYNONYMS[base] ?: base
    }

    /**
     * Collapse-into-one-batch state: maps each normalized key to the display
     * name chosen for it (first variant seen). Feed the categories of the
     * CrazyGames contribution through it before the GameMonetize contribution
     * so curated display names win, then use the same instance for both lists.
     *
     * Deliberately not thread-safe: used inside repository code that already
     * runs on a single coroutine.
     */
    class Canonicalizer {
        private val displayByKey = LinkedHashMap<String, String>()

        /**
         * Returns the normalized form of [category]: its [keyOf] key plus the
         * display name registered for that key (first variant wins). Null for
         * blank categories.
         */
        fun normalize(category: String): Normalized? {
            val key = keyOf(category) ?: return null
            displayByKey.putIfAbsent(key, category.trim())
            return Normalized(key, displayByKey.getValue(key))
        }

        /** All normalized categories registered so far, in first-appearance order. */
        val all: List<Normalized>
            get() = displayByKey.map { (key, display) -> Normalized(key, display) }
    }

    private val WHITESPACE = Regex("\\s+")
}

package com.rkdevstudios.craggygames.data

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Single source of truth for the game catalog.
 *
 * Two providers feed one merged, deduplicated list:
 *  1. CrazyGames via the hosted JSON catalog ([CatalogRemoteSource]), with
 *     the bundled list (allGames) as the offline / first-launch fallback.
 *  2. GameMonetize via their publisher feed ([GameMonetizeRemoteSource]),
 *     remote-only with its own separate disk cache.
 *
 * [CatalogMerger] combines the two deterministically (CrazyGames entries
 * win duplicates). The two sources fail independently: a GameMonetize
 * outage can never remove or block the CrazyGames games, and vice versa.
 * Everything the UI shows derives from [gamesFlow].
 *
 * Categories are normalized at this layer ([GameCategories]): providers
 * style the same category differently (.IO vs .io, " Action " vs "Action"),
 * and normalization here means the chip bar, filtering, and search all see
 * one category per identity with one clean display name.
 *
 * Slug and category lookups run against lazily built indices that are
 * invalidated by assigning [gamesFlow] — the single point every catalog
 * change goes through.
 *
 * Deliberately simple: no database, no DI framework. The repository seam
 * keeps that possible later without touching the UI.
 */
class GameRepository(
    private val remoteSource: CatalogRemoteSource? = null,
    private val gamemonetizeSource: GameMonetizeRemoteSource? = null,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    // Seeded with the normalized bundled list so the very first frames already
    // carry canonical categories; refresh() re-normalizes every contribution.
    private val _gamesFlow = MutableStateFlow(normalizeCategories(allGames))
    val gamesFlow: StateFlow<List<Game>> = _gamesFlow.asStateFlow()

    /** slug -> game index, built on first use and rebuilt when the catalog changes. */
    private var slugIndexField: Map<String, Game>? = null
    private val slugIndex: Map<String, Game>
        get() = slugIndexField ?: games.associateBy { it.slug }.also { slugIndexField = it }

    /**
     * category key -> games index, built on first use and rebuilt when the
     * catalog changes. Filtering a category is then O(group size) instead of
     * re-normalizing all 5,000+ categories on every call (every category tap
     * / combined search).
     */
    private var categoryIndexField: Map<String, List<Game>>? = null
    private val categoryIndex: Map<String, List<Game>>
        get() = categoryIndexField ?: run {
            val grouped = games.groupBy { GameCategories.keyOf(it.category) }
            val result = HashMap<String, List<Game>>(grouped.size)
            for ((key, group) in grouped) {
                if (key != null) result[key] = group
            }
            result.also { categoryIndexField = it }
        }

    /** Memoized normalized category list, built on first use; rebuilt when the catalog changes. */
    private var categoriesCacheField: List<String>? = null
    private val categoriesCache: List<String>
        get() = categoriesCacheField ?: run {
            val display = buildDisplayMap(games)
            games.asSequence()
                .map { it.category }
                .filter { it.isNotBlank() }
                .mapNotNull { GameCategories.keyOf(it) }
                .distinct()
                .map { display[it] ?: it }
                .sorted()
                .toList()
                .also { categoriesCacheField = it }
        }

    /** Current catalog snapshot for one-shot reads. */
    val games: List<Game> get() = _gamesFlow.value

    /**
     * The GameMonetize part of the current catalog (games whose provider is
     * gamemonetize), for diagnostics and tooling.
     */
    val mergedGameMonetize: List<Game>
        get() = games.filter { it.provider == ProviderConfigs.GAMEMONETIZE }

    /** Stats of the last merge that produced the current catalog. */
    val lastMergeStats: CatalogMerger.Stats? get() = _lastMergeStats
    private var _lastMergeStats: CatalogMerger.Stats? = null

    /**
     * Resolves favorite slugs to games (catalog order). Slugs whose games
     * left the catalog (dead entries, replaced hosted list) are skipped.
     * Called when the favorites set changes - O(catalog), not per frame.
     */
    fun favoriteGames(slugs: Set<String>): List<Game> =
        if (slugs.isEmpty()) emptyList() else games.filter { it.slug in slugs }

    /**
     * Per-category game counts (normalized keys resolved to display names),
     * largest first. For the Categories tab. Recomputed per call - callers
     * should invoke on catalog change only, like the other aggregations.
     */
    val categoryCounts: List<Pair<String, Int>>
        get() {
            val counts = HashMap<String, Int>()
            for (game in games) {
                val key = GameCategories.keyOf(game.category) ?: continue
                counts[key] = (counts[key] ?: 0) + 1
            }
            val display = buildDisplayMap(games)
            return counts.entries
                .map { (key, n) -> (display[key] ?: key) to n }
                .sortedByDescending { it.second }
        }

    /**
     * Every category in the current catalog, normalized: one entry per
     * category identity (case/whitespace-insensitive), with the canonical
     * display name. Sorted for a stable chip order. Memoized per catalog
     * snapshot — recomputed only when the catalog changes, never while the
     * chip bar recomposes during scrolling.
     */
    val categories: List<String>
        get() = categoriesCache

    /** Normalized key -> canonical display name (first variant seen wins). */
    private fun buildDisplayMap(games: List<Game>): Map<String, String> = buildMap {
        for (game in games) {
            val key = GameCategories.keyOf(game.category) ?: continue
            putIfAbsent(key, game.category.trim())
        }
    }

    val featuredGames: List<Game>
        get() = games.filter { it.squareImageUrl.isNotEmpty() }
            .filter { it.orientation == Orientation.LANDSCAPE }
            .take(8)
            .ifEmpty { games.take(8) }

    val popularGames: List<Game> get() = games.take(12)

    /**
     * Outcome of a manual refresh attempt, surfaced to the user as feedback.
     */
    enum class RefreshOutcome {
        /** At least one provider's catalog loaded and the shown list changed. */
        UPDATED,

        /** Every provider that loaded returned what was already shown. */
        UNCHANGED,

        /** No provider was reachable (or no source is configured). */
        UNAVAILABLE,
    }

    private val refreshMutex = Mutex()

    /**
     * Refreshes every configured provider source (in parallel), re-merges,
     * swaps the result into [gamesFlow] and reports what happened so callers
     * can give feedback. A failed provider keeps its previous contribution
     * (bundled for CrazyGames, disk cache for GameMonetize). Concurrent
     * callers are serialized (the second just observes the first's result).
     */
    suspend fun refresh(): RefreshOutcome {
        return refreshMutex.withLock {
            coroutineScope {
                // null sources resolve to empty lists: no contribution,
                // no failure — the other provider is unaffected.
                val crazygamesDeferred = remoteSource?.let { async { it.load() } }
                val gamemonetizeDeferred = gamemonetizeSource?.let { async { it.load() } }

                // CrazyGames side: hosted JSON, or the bundled list when
                // offline on first launch. An empty hosted file is ignored
                // in favor of the bundled fallback (never blank the app).
                val crazygames = when (val result = crazygamesDeferred?.await()) {
                    is CatalogRemoteSource.FetchResult.Success ->
                        result.games.ifEmpty { allGames }
                    null, CatalogRemoteSource.FetchResult.Unavailable -> allGames
                }

                // GameMonetize side: empty on failure — never deletes
                // anything from the CrazyGames contribution.
                val gamemonetize = when (val result = gamemonetizeDeferred?.await()) {
                    is GameMonetizeRemoteSource.FetchResult.Success -> result.games
                    null, GameMonetizeRemoteSource.FetchResult.Unavailable -> emptyList()
                }

                // Normalize categories across the whole batch: one Canonicalizer
                // per merge, CrazyGames first so curated display names (.io,
                // Puzzle, ...) win over provider spellings (.IO, Puzzles, ...).
                val canonicalizer = GameCategories.Canonicalizer()
                val crazygamesNormalized = normalizeCategories(crazygames, canonicalizer)
                val gamemonetizeNormalized = normalizeCategories(gamemonetize, canonicalizer)

                val merged = CatalogMerger.merge(crazygamesNormalized, gamemonetizeNormalized)
                _lastMergeStats = merged.stats
                Log.i(
                    TAG,
                    "Merged catalog: ${merged.stats.crazygamesCount} crazygames + " +
                        "${merged.stats.gamemonetizeCount} gamemonetize " +
                        "(${merged.stats.deduplicatedCount} deduplicated) = " +
                        "${merged.stats.totalCount} total",
                )

                val changed = merged.games != _gamesFlow.value
                if (changed) {
                    _gamesFlow.value = merged.games
                    invalidateIndices()
                }
                when {
                    crazygamesDeferred == null && gamemonetizeDeferred == null -> RefreshOutcome.UNAVAILABLE
                    changed -> RefreshOutcome.UPDATED
                    else -> RefreshOutcome.UNCHANGED
                }
            }
        }
    }

    /**
     * Kicks off a background refresh of all provider catalogs; the result
     * flows into [gamesFlow] when ready. Safe to call on every app start.
     */
    fun startRefresh() {
        scope.launch { refresh() }
    }

    /**
     * Deletes both provider disk caches (Settings > Data > Clear cached
     * catalog). Synchronous and cheap (two small file deletes). The in-memory
     * catalog is NOT touched — the shown games stay until the next refresh
     * rebuilds them, and the bundled CrazyGames list always remains available
     * as the offline fallback.
     */
    fun clearCatalogCache() {
        remoteSource?.clearCache()
        gamemonetizeSource?.clearCache()
    }

    /** Drops the memoized indices; called whenever the catalog changes. */
    private fun invalidateIndices() {
        slugIndexField = null
        categoryIndexField = null
        categoriesCacheField = null
    }

    fun bySlug(slug: String): Game? = slugIndex[slug]

    fun byCategory(category: String): List<Game> {
        val key = GameCategories.keyOf(category)
            ?: return games.filter { it.category.isBlank() }
        return categoryIndex[key].orEmpty()
    }

    fun search(query: String): List<Game> {
        val q = query.trim()
        val games = games
        if (q.isEmpty()) return games
        return games.filter {
            it.title.contains(q, ignoreCase = true) ||
                it.category.contains(q, ignoreCase = true) ||
                it.tags.contains(q, ignoreCase = true)
        }
    }

    private companion object {
        const val TAG = "GameRepository"

        /**
         * Rewrites every game's category to the canonical display name for
         * its normalized key. Only the category string changes; titles, tags,
         * slugs, providers, and URLs are untouched.
         */
        fun normalizeCategories(
            games: List<Game>,
            canonicalizer: GameCategories.Canonicalizer = GameCategories.Canonicalizer(),
        ): List<Game> = games.map { game ->
            val normalized = canonicalizer.normalize(game.category)
            if (normalized == null || normalized.display == game.category) {
                game
            } else {
                game.copy(category = normalized.display)
            }
        }
    }
}

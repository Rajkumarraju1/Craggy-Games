package com.rkdevstudios.craggygames.ui.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rkdevstudios.craggygames.data.Game
import com.rkdevstudios.craggygames.data.GameCategories
import com.rkdevstudios.craggygames.data.GameRepository
import com.rkdevstudios.craggygames.data.LibraryStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Everything the home screen renders. */
data class HomeUiState(
    val query: String = "",
    val selectedCategory: String? = null,
    val isSearching: Boolean = false,
    val results: List<Game> = emptyList(),
    val featuredGames: List<Game> = emptyList(),
    val popularGames: List<Game> = emptyList(),
    val categories: List<String> = emptyList(),
    /** Set of favorited game slugs, for the heart icons. */
    val favoriteSlugs: Set<String> = emptySet(),
    /** Recently played games, newest first. */
    val recentlyPlayedGames: List<Game> = emptyList(),
    /** Favorited games (resolved to catalog entries), catalog order. */
    val favoriteGames: List<Game> = emptyList(),
    /** Category display name -> game count, largest first. For the Categories tab. */
    val categoryCounts: List<Pair<String, Int>> = emptyList(),
    /** True while a pull-to-refresh catalog fetch is in flight. */
    val isRefreshing: Boolean = false,
)

class HomeViewModel(
    private val repository: GameRepository,
    private val libraryStore: LibraryStore,
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    /**
     * Outcome of the last manual refresh, or null once consumed. The UI shows
     * it as a toast and then calls [consumeRefreshOutcome]. A StateFlow (not a
     * channel) so the outcome survives rotation between refresh finishing and
     * the toast showing.
     */
    private val _refreshOutcome = MutableStateFlow<GameRepository.RefreshOutcome?>(null)

    /** Outcome of the last manual refresh, or null once consumed by the UI. */
    val refreshOutcome: StateFlow<GameRepository.RefreshOutcome?> = _refreshOutcome.asStateFlow()

    private val queryFlow = MutableStateFlow("")
    private val categoryFlow = MutableStateFlow<String?>(null)
    private val computeMutex = Mutex()

    private data class CatalogSnapshot(
        val results: List<Game>,
        val featuredGames: List<Game>,
        val popularGames: List<Game>,
        val categories: List<String>,
        val categoryCounts: List<Pair<String, Int>>,
        val favoriteGames: List<Game>,
        val recentlyPlayedGames: List<Game>,
    )

    init {
        // Rebuild every catalog-derived section off the main thread whenever the
        // catalog changes (bundled list first, then hosted/cached refresh swaps it in).
        viewModelScope.launch(Dispatchers.Default) {
            repository.gamesFlow.collectLatest { games ->
                val snapshot = computeMutex.withLock {
                    val state = _uiState.value
                    CatalogSnapshot(
                        results = filterGames(games, state.query, state.selectedCategory),
                        featuredGames = repository.featuredGames,
                        popularGames = repository.popularGames,
                        categories = repository.categories,
                        categoryCounts = repository.categoryCounts,
                        // Re-resolve favorites and recents too: the catalog swap may
                        // have added/removed the games the slugs point at.
                        favoriteGames = repository.favoriteGames(state.favoriteSlugs),
                        recentlyPlayedGames = libraryStore.recentlyPlayedSlugs.value
                            .mapNotNull(repository::bySlug),
                    )
                }
                _uiState.update { state ->
                    state.copy(
                        results = snapshot.results,
                        featuredGames = snapshot.featuredGames,
                        popularGames = snapshot.popularGames,
                        categories = snapshot.categories,
                        categoryCounts = snapshot.categoryCounts,
                        favoriteGames = snapshot.favoriteGames,
                        recentlyPlayedGames = snapshot.recentlyPlayedGames,
                    )
                }
            }
        }

        // Keep hearts and the Continue Playing row live without blocking main thread.
        viewModelScope.launch(Dispatchers.Default) {
            libraryStore.favoriteSlugs.collectLatest { slugs ->
                val favorites = computeMutex.withLock { repository.favoriteGames(slugs) }
                _uiState.update {
                    it.copy(
                        favoriteSlugs = slugs,
                        favoriteGames = favorites,
                    )
                }
            }
        }
        viewModelScope.launch(Dispatchers.Default) {
            libraryStore.recentlyPlayedSlugs.collectLatest { slugs ->
                val recent = computeMutex.withLock { slugs.mapNotNull(repository::bySlug) }
                _uiState.update { it.copy(recentlyPlayedGames = recent) }
            }
        }

        // Off-thread search and category filtering: 200ms debounce for non-empty
        // typing keeps input snappy while cancel-on-latest avoids redundant 5,000-game scans.
        viewModelScope.launch(Dispatchers.Default) {
            combine(
                queryFlow
                    .debounce { if (it.isEmpty()) 0L else 200L }
                    .distinctUntilChanged(),
                categoryFlow,
            ) { q, category -> q to category }
                .collectLatest { (q, category) ->
                    val filtered = computeMutex.withLock {
                        filterGames(repository.games, q, category)
                    }
                    _uiState.update { state ->
                        val settled = state.query == q && state.selectedCategory == category
                        state.copy(
                            results = filtered,
                            isSearching = if (settled) false else state.isSearching,
                        )
                    }
                }
        }
    }

    fun onQueryChange(query: String) {
        _uiState.update { it.copy(query = query, isSearching = true) }
        queryFlow.value = query
    }

    fun clearQuery() {
        onQueryChange("")
        _uiState.update { it.copy(isSearching = false) }
    }

    fun onToggleFavorite(slug: String) {
        libraryStore.toggleFavorite(slug)
    }

    /**
     * Manual refresh from the pull-to-refresh gesture. Runs in viewModelScope
     * so a rotation mid-fetch can't abort it; the gesture only observes.
     */
    fun refresh() {
        if (_uiState.value.isRefreshing) return
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshing = true) }
            val outcome = runCatching { repository.refresh() }
                .getOrDefault(GameRepository.RefreshOutcome.UNAVAILABLE)
            _uiState.update { it.copy(isRefreshing = false) }
            _refreshOutcome.value = outcome
        }
    }

    /** Called by the UI after showing a refresh toast. */
    fun consumeRefreshOutcome() {
        _refreshOutcome.value = null
    }

    fun onCategorySelect(category: String?) {
        _uiState.update { it.copy(selectedCategory = category, isSearching = true) }
        categoryFlow.value = category
    }

    private fun filterGames(games: List<Game>, query: String, category: String?): List<Game> {
        val base = when {
            query.isNotBlank() -> repository.search(query)
            category != null -> repository.byCategory(category)
            else -> games
        }
        return if (query.isNotBlank() && category != null) {
            // Same identity rule as repository.byCategory: normalized keys,
            // so synonyms (.IO/.io, Puzzle/Puzzles) match in combined mode too.
            val key = GameCategories.keyOf(category)
            base.filter { GameCategories.keyOf(it.category) == key }
        } else {
            base
        }
    }
}

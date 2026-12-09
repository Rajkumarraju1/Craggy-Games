package com.rkdevstudios.craggygames.ui.home

import android.app.Activity
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sin
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.rkdevstudios.craggygames.CraggyApplication
import com.rkdevstudios.craggygames.ads.ui.AdBanner
import com.rkdevstudios.craggygames.data.Game
import com.rkdevstudios.craggygames.data.GameRepository
import com.rkdevstudios.craggygames.rememberCraggyApp
import com.rkdevstudios.craggygames.ui.theme.Palette
import com.rkdevstudios.craggygames.ui.theme.chipSurface
import com.rkdevstudios.craggygames.ui.theme.gradientBorder
import com.rkdevstudios.craggygames.ui.theme.neonGlow
import com.rkdevstudios.craggygames.ui.theme.softGlow

/**
 * Home screen layout (reference design):
 *  - Fixed header: gamepad logo, gradient title, tagline, settings gear,
 *    over an atmospheric aurora/mountain backdrop. Ambient animation runs
 *    only while the list is at the top.
 *  - Glowing search bar is normal scroll content (scrolls away).
 *  - Continue Playing / Featured / Popular Now carousels, then the sticky
 *    category chip bar, then the full 2-column catalog grid.
 *  - Bottom navigation: Home / Categories / Favorites / Recent.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    onGameClick: (Game) -> Unit,
    viewModel: HomeViewModel,
    onGameLongClick: (Game) -> Unit = {},
    onSettingsClick: () -> Unit = {},
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val refreshOutcome by viewModel.refreshOutcome.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val adsController = rememberCraggyApp().adsController

    // Kick the ads pipeline (consent -> SDK init) once, after first frame.
    // Inert no-op when the adsEnabled kill switch is off.
    LaunchedEffect(adsController) {
        (context as? Activity)?.let(adsController::start)
    }

    // Subtle feedback for pull-to-refresh; consumed immediately so each
    // outcome surfaces at most once.
    LaunchedEffect(refreshOutcome) {
        when (refreshOutcome) {
            GameRepository.RefreshOutcome.UPDATED ->
                Toast.makeText(context, "Catalog updated", Toast.LENGTH_SHORT).show()
            GameRepository.RefreshOutcome.UNCHANGED ->
                Toast.makeText(context, "Catalog already up to date", Toast.LENGTH_SHORT).show()
            GameRepository.RefreshOutcome.UNAVAILABLE ->
                Toast.makeText(context, "Couldn't reach the catalog server", Toast.LENGTH_SHORT).show()
            null -> Unit
        }
        if (refreshOutcome != null) viewModel.consumeRefreshOutcome()
    }

    // Active bottom-navigation tab. Hoisted here so the bar and the content
    // agree; rememberSaveable so the tab survives process recreation.
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val tabSwitchScope = rememberCoroutineScope()

    // Expanded "See All" section (null = normal discover content).
    // rememberSaveable so it survives process recreation.
    var openSection by rememberSaveable { mutableStateOf<OpenSection?>(null) }

    // Search/category mode replaces the discover sections below the chips.
    val isFiltering = state.query.isNotBlank() || state.selectedCategory != null

    // When filtering starts, jump back to the top so the query and results
    // are visible together.
    LaunchedEffect(isFiltering) {
        if (isFiltering) listState.animateScrollToItem(index = 0)
    }

    // System back closes an expanded See All section before leaving the app.
    BackHandler(enabled = openSection != null) { openSection = null }
    // ...and pops the category drill-down on the Categories tab.
    BackHandler(
        enabled = selectedTab == TAB_CATEGORIES && state.selectedCategory != null && openSection == null,
    ) { viewModel.onCategorySelect(null) }

    // See All: show the section's full list as the Home tab content, from
    // the top. The data stays live - hearts/favorites keep working in place.
    val openSectionList: (OpenSection) -> Unit = { section ->
        openSection = section
        selectedTab = TAB_HOME
        tabSwitchScope.launch { listState.scrollToItem(0) }
    }

    Column(modifier = Modifier.fillMaxSize().background(Palette.Background)) {
        Header(onSettingsClick = onSettingsClick)

        PullToRefreshBox(
            isRefreshing = state.isRefreshing,
            onRefresh = viewModel::refresh,
            modifier = Modifier.fillMaxSize().weight(1f),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                // Generous tail padding: the last content must always be able
                // to scroll clear ABOVE the bottom navigation, never against it.
                contentPadding = PaddingValues(bottom = 72.dp),
            ) {
                when (selectedTab) {
                    TAB_CATEGORIES -> categoriesTab(
                        state = state,
                        onCategoryPicked = { name ->
                            viewModel.onCategorySelect(name)
                            // Land at the top of the drill-down list.
                            tabSwitchScope.launch { listState.scrollToItem(0) }
                        },
                        onGameClick = onGameClick,
                        onToggleFavorite = viewModel::onToggleFavorite,
                    )
                    TAB_FAVORITES -> favoritesTab(state, viewModel::onToggleFavorite, onGameClick)
                    TAB_RECENT -> recentTab(state, viewModel::onToggleFavorite, onGameClick)
                    else -> discoverTabContent(
                        state = state,
                        viewModel = viewModel,
                        onGameClick = onGameClick,
                        onCategoryPicked = viewModel::onCategorySelect,
                        openSection = openSection,
                        onOpenSection = openSectionList,
                        onCloseSection = { openSection = null },
                    )
                }
            }
        }

        // Anchored ad slot: sits between the scrollable content and the
        // bottom navigation, never inside the grid, never overlapping the
        // nav bar. Measures 0-height until an ad is ready, so with ads off
        // or not yet consented the layout is byte-identical to pre-ads.
        AdBanner(controller = adsController)

        BottomNavBar(
            selected = selectedTab,
            onSelect = { tab ->
                selectedTab = tab
                if (tab != TAB_HOME) {
                    // Leave non-home tabs at the top; instant (no animation)
                    // so the switch feels immediate.
                    tabSwitchScope.launch { listState.scrollToItem(0) }
                }
            },
        )
    }
}

private const val TAB_HOME = 0
private const val TAB_CATEGORIES = 1
private const val TAB_FAVORITES = 2
private const val TAB_RECENT = 3

/** Sections whose "See All" opens the full list. */
private enum class OpenSection { CONTINUE_PLAYING, FEATURED, POPULAR_NOW }

/** Discover tab (tab 0): the full reference-design home content. */
private fun LazyListScope.discoverTabContent(
    state: HomeUiState,
    viewModel: HomeViewModel,
    onGameClick: (Game) -> Unit,
    onCategoryPicked: (String) -> Unit,
    openSection: OpenSection?,
    onOpenSection: (OpenSection) -> Unit,
    onCloseSection: () -> Unit,
) {
    // Search/category mode replaces the discover sections below the chips.
    val isFiltering = state.query.isNotBlank() || state.selectedCategory != null

    // Glowing search bar: normal scroll content, scrolls away.
    item(key = "search") {
        Box(
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp),
        ) {
            SearchField(
                query = state.query,
                onQueryChange = viewModel::onQueryChange,
                onClearQuery = viewModel::clearQuery,
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
    }

    // Expanded See All view: the section's full list replaces the discover
    // content below the search bar. Early return keeps the normal content
    // path untouched.
    when (openSection) {
        OpenSection.CONTINUE_PLAYING -> {
            sectionList(
                games = state.recentlyPlayedGames,
                title = "Continue Playing",
                subtitle = "Your recent games",
                state = state,
                onGameClick = onGameClick,
                onToggleFavorite = viewModel::onToggleFavorite,
                onBack = onCloseSection,
            )
            return
        }
        OpenSection.FEATURED -> {
            sectionList(
                games = state.featuredGames,
                title = "Featured",
                subtitle = "Editor's picks",
                state = state,
                onGameClick = onGameClick,
                onToggleFavorite = viewModel::onToggleFavorite,
                onBack = onCloseSection,
            )
            return
        }
        OpenSection.POPULAR_NOW -> {
            sectionList(
                games = state.popularGames,
                title = "Popular Now",
                subtitle = "Most played right now",
                state = state,
                onGameClick = onGameClick,
                onToggleFavorite = viewModel::onToggleFavorite,
                onBack = onCloseSection,
            )
            return
        }
        null -> Unit
    }

    if (isFiltering) {
        stickyCategoryBar(
            categories = state.categories,
            selected = state.selectedCategory,
            onSelect = viewModel::onCategorySelect,
        )
        if (state.results.isEmpty()) {
            item(key = "empty") {
                Box(
                    modifier = Modifier
                        .fillParentMaxHeight()
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "No games found",
                        style = MaterialTheme.typography.bodyLarge,
                        color = Palette.TextSecondary,
                    )
                }
            }
        } else {
            item(key = "results-spacing") {
                Spacer(modifier = Modifier.height(6.dp))
            }
            gamesGridRows(
                games = state.results,
                favoriteSlugs = state.favoriteSlugs,
                onGameClick = onGameClick,
                onToggleFavorite = viewModel::onToggleFavorite,
            )
        }
    } else {
        if (state.recentlyPlayedGames.isNotEmpty()) {
            item(key = "recent-header") {
                SectionHeader(
                    icon = Icons.Filled.SportsEsports,
                    iconTint = Palette.PrimaryPurple,
                    title = "Continue Playing",
                    onSeeAll = { onOpenSection(OpenSection.CONTINUE_PLAYING) },
                )
            }
            item(key = "recent-row") {
                SmallGamesRow(
                    games = state.recentlyPlayedGames,
                    onGameClick = onGameClick,
                    favoriteSlugs = state.favoriteSlugs,
                    onToggleFavorite = viewModel::onToggleFavorite,
                )
            }
        }
        item(key = "featured-header") {
            SectionHeader(
                icon = Icons.Filled.Star,
                iconTint = Palette.StarAmber,
                title = "Featured",
                onSeeAll = { onOpenSection(OpenSection.FEATURED) },
            )
        }
        item(key = "featured-row") {
            FeaturedRow(
                games = state.featuredGames,
                onGameClick = onGameClick,
                favoriteSlugs = state.favoriteSlugs,
                onToggleFavorite = viewModel::onToggleFavorite,
            )
        }
        item(key = "popular-header") {
            SectionHeader(
                icon = Icons.Filled.LocalFireDepartment,
                iconTint = Palette.FireOrange,
                title = "Popular Now",
                onSeeAll = { onOpenSection(OpenSection.POPULAR_NOW) },
            )
        }
        item(key = "popular-row") {
            SmallGamesRow(
                games = state.popularGames,
                onGameClick = onGameClick,
                favoriteSlugs = state.favoriteSlugs,
                onToggleFavorite = viewModel::onToggleFavorite,
                showCategoryPill = true,
            )
        }
        // Breathing room between Popular Now and the pinned category bar.
        item(key = "pre-chips-spacing") {
            Spacer(modifier = Modifier.height(18.dp))
        }
        stickyCategoryBar(
            categories = state.categories,
            selected = state.selectedCategory,
            onSelect = viewModel::onCategorySelect,
        )
        item(key = "all-header") {
            Text(
                text = "All Games",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = Palette.TextPrimary,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 22.dp, bottom = 12.dp),
            )
        }
        gamesGridRows(
            games = state.results,
            favoriteSlugs = state.favoriteSlugs,
            onGameClick = onGameClick,
            onToggleFavorite = viewModel::onToggleFavorite,
        )
    }
}

/** Categories tab: every category as a tappable card that filters the grid. */
private fun LazyListScope.categoriesTab(
    state: HomeUiState,
    onCategoryPicked: (String?) -> Unit,
    onGameClick: (Game) -> Unit,
    onToggleFavorite: (String) -> Unit,
) {
    // Drill-down: a category is selected -> show its games IN PLACE, with a
    // back header, instead of jumping to the Home tab.
    val selected = state.selectedCategory
    if (selected != null) {
        item(key = "category-drilldown-header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onCategoryPicked(null) }
                    .padding(start = 6.dp, end = 16.dp, top = 10.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { onCategoryPicked(null) }, modifier = Modifier.size(40.dp)) {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = "Back to categories",
                        tint = Palette.TextPrimary,
                        modifier = Modifier.size(26.dp),
                    )
                }
                Text(
                    text = selected,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = Palette.TextPrimary,
                )
            }
        }
        item(key = "category-drilldown-count") {
            Text(
                text = "${state.results.size} game${if (state.results.size == 1) "" else "s"}",
                fontSize = 13.sp,
                color = Palette.TextSecondary,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
            )
        }
        if (state.results.isEmpty()) {
            item(key = "category-drilldown-empty") {
                Box(modifier = Modifier.fillParentMaxWidth().padding(vertical = 40.dp)) {
                    Text(
                        text = "No games in this category",
                        style = MaterialTheme.typography.bodyLarge,
                        color = Palette.TextSecondary,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
            }
        } else {
            gamesGridRows(
                games = state.results,
                favoriteSlugs = state.favoriteSlugs,
                onGameClick = onGameClick,
                onToggleFavorite = onToggleFavorite,
            )
        }
        return
    }
    val counts = state.categoryCounts
    item(key = "categories-title") {
        Text(
            text = "Categories",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = Palette.TextPrimary,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 12.dp),
        )
    }
    if (counts.isEmpty()) {
        item(key = "categories-empty") {
            Box(modifier = Modifier.fillParentMaxWidth().padding(vertical = 40.dp)) {
                Text(
                    text = "Loading categories...",
                    style = MaterialTheme.typography.bodyLarge,
                    color = Palette.TextSecondary,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
        }
    } else {
        item(key = "categories-hint") {
            Text(
                text = "Browse by category",
                fontSize = 13.sp,
                color = Palette.TextSecondary,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
            )
        }
        // Two-column rows of category cards, mirroring the game grid pattern:
        // allocation-free index math over the (category, count) pairs.
        items(
            count = (counts.size + 1) / 2,
            key = { i -> "cat-${counts[i * 2].first}" },
            contentType = { "category-card" },
        ) { i ->
            Row(
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val first = counts[i * 2]
                CategoryCard(first, Modifier.weight(1f)) {
                    onCategoryPicked(first.first)
                }
                val second = counts.getOrNull(i * 2 + 1)
                if (second != null) {
                    CategoryCard(second, Modifier.weight(1f)) {
                        onCategoryPicked(second.first)
                    }
                }
            }
        }
    }
}

/** Favorites tab: every favorited game in the standard 2-column grid. */
private fun LazyListScope.favoritesTab(
    state: HomeUiState,
    onToggleFavorite: (String) -> Unit,
    onGameClick: (Game) -> Unit,
) {
    val games = state.favoriteGames
    item(key = "favorites-title") {
        Text(
            text = "Favorites",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = Palette.TextPrimary,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 12.dp),
        )
    }
    if (games.isEmpty()) {
        item(key = "favorites-empty") {
            EmptyTabMessage(
                icon = Icons.Filled.FavoriteBorder,
                title = "No favorites yet",
                subtitle = "Tap the heart on any game to save it here.",
            )
        }
    } else {
        item(key = "favorites-count") {
            Text(
                text = "${games.size} game${if (games.size == 1) "" else "s"}",
                fontSize = 13.sp,
                color = Palette.TextSecondary,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
            )
        }
        gamesGridRows(
            games = games,
            favoriteSlugs = state.favoriteSlugs,
            onGameClick = onGameClick,
            onToggleFavorite = onToggleFavorite,
        )
    }
}

/** Recent tab: every recently played game, newest first. */
private fun LazyListScope.recentTab(
    state: HomeUiState,
    onToggleFavorite: (String) -> Unit,
    onGameClick: (Game) -> Unit,
) {
    val games = state.recentlyPlayedGames
    item(key = "recent-title") {
        Text(
            text = "Recently Played",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = Palette.TextPrimary,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 12.dp),
        )
    }
    if (games.isEmpty()) {
        item(key = "recent-empty") {
            EmptyTabMessage(
                icon = Icons.Filled.AccessTime,
                title = "Nothing here yet",
                subtitle = "Games you play will show up here.",
            )
        }
    } else {
        item(key = "recent-count") {
            Text(
                text = "${games.size} game${if (games.size == 1) "" else "s"}",
                fontSize = 13.sp,
                color = Palette.TextSecondary,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
            )
        }
        gamesGridRows(
            games = games,
            favoriteSlugs = state.favoriteSlugs,
            onGameClick = onGameClick,
            onToggleFavorite = onToggleFavorite,
        )
    }
}

/** Full-width tappable category entry: gradient icon square + name + count. */
@Composable
private fun CategoryCard(
    entry: Pair<String, Int>,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val (name, count) = entry
    PressableCard(
        onClick = onClick,
        cornerRadius = 16.dp,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier
                // Same 16dp rounded-square shape as the border below - the
                // old default pill surface (semicircular ends) showing
                // through under the squarer border read as two shapes.
                .chipSurface(16.dp)
                .gradientBorder(
                    cornerRadius = 16.dp,
                    colors = listOf(
                        Color.White.copy(alpha = 0.10f),
                        Color.White.copy(alpha = 0.05f),
                    ),
                )
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(Brush.linearGradient(Palette.categoryGradient(name)), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = name.take(1).uppercase(),
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = name,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Palette.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "$count game${if (count == 1) "" else "s"} ›",
                    fontSize = 11.sp,
                    color = Palette.TextSecondary,
                )
            }
        }
    }
}

/** Friendly empty state shared by the Favorites/Recent tabs. */
@Composable
private fun EmptyTabMessage(
    icon: ImageVector,
    title: String,
    subtitle: String,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 64.dp, horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Palette.TextSecondary.copy(alpha = 0.6f),
            modifier = Modifier.size(44.dp),
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = title,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = Palette.TextPrimary,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = subtitle,
            fontSize = 13.sp,
            color = Palette.TextSecondary,
        )
    }
}

/**
 * Full list behind a section's "See All": back header + count + the standard
 * two-column grid. Reads the live ViewModel lists, so heart taps reflect
 * everywhere immediately and catalog refreshes update the list in place.
 */
private fun LazyListScope.sectionList(
    games: List<Game>,
    title: String,
    subtitle: String,
    state: HomeUiState,
    onGameClick: (Game) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onBack: () -> Unit,
) {
    item(key = "section-back") {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onBack)
                .padding(start = 6.dp, end = 16.dp, top = 6.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(40.dp)) {
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = "Back",
                    tint = Palette.TextPrimary,
                    modifier = Modifier.size(26.dp),
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = Palette.TextPrimary,
            )
        }
    }
    item(key = "section-count") {
        Text(
            text = if (games.isEmpty()) "Nothing here yet" else "$subtitle · ${games.size} game${if (games.size == 1) "" else "s"}",
            fontSize = 13.sp,
            color = Palette.TextSecondary,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
        )
    }
    if (games.isEmpty()) {
        item(key = "section-empty") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 48.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Play something and it will show up here",
                    style = MaterialTheme.typography.bodyLarge,
                    color = Palette.TextSecondary,
                )
            }
        }
    } else {
        gamesGridRows(
            games = games,
            favoriteSlugs = state.favoriteSlugs,
            onGameClick = onGameClick,
            onToggleFavorite = onToggleFavorite,
        )
    }
}

/** The pinned category chip bar, shared by discover and filter modes. */
private fun LazyListScope.stickyCategoryBar(
    categories: List<String>,
    selected: String?,
    onSelect: (String?) -> Unit,
) {
    stickyHeader(key = "categories") {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Palette.Surface),
        ) {
            CategoryChips(
                categories = categories,
                selected = selected,
                onSelect = onSelect,
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Color.White.copy(alpha = 0.06f)),
            )
        }
    }
}

/**
 * The game grid, rendered as two-column rows inside the vertical scroll
 * container. Allocation-free per composition (index math, no chunked())
 * with stable slug keys and content types for recycling.
 */
private fun LazyListScope.gamesGridRows(
    games: List<Game>,
    favoriteSlugs: Set<String>,
    onGameClick: (Game) -> Unit,
    onToggleFavorite: (String) -> Unit,
) {
    val rowCount = (games.size + 1) / 2
    items(
        count = rowCount,
        key = { index -> games[index * 2].slug },
        contentType = { index -> if (index * 2 + 1 < games.size) "pair" else "odd" },
    ) { index ->
        val first = games[index * 2]
        val second = games.getOrNull(index * 2 + 1)
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(modifier = Modifier.weight(1f)) {
                GameCard(
                    game = first,
                    isFavorite = first.slug in favoriteSlugs,
                    onClick = { onGameClick(first) },
                    onToggleFavorite = { onToggleFavorite(first.slug) },
                )
            }
            if (second != null) {
                Box(modifier = Modifier.weight(1f)) {
                    GameCard(
                        game = second,
                        isFavorite = second.slug in favoriteSlugs,
                        onClick = { onGameClick(second) },
                        onToggleFavorite = { onToggleFavorite(second.slug) },
                    )
                }
            }
        }
    }
}

/**
 * Fixed header: gamepad logo, gradient title, spaced tagline, settings gear,
 * over a subtle STATIC blue/purple aurora + mountain-silhouette atmosphere
 * (drawn once per draw pass, no animation, no scroll gating).
 */
@Composable
private fun Header(onSettingsClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind { drawHeaderAtmosphere(size) }
            .statusBarsPadding()
            .padding(top = 8.dp, start = 18.dp, end = 10.dp, bottom = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            NeonLogo(modifier = Modifier.size(36.dp))
            Spacer(modifier = Modifier.width(11.dp))
            Column {
                Row {
                    Text(
                        text = "Craggy",
                        style = MaterialTheme.typography.headlineMedium,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = Palette.TextPrimary,
                        modifier = Modifier.alignByBaseline(),
                    )
                    Text(
                        text = " Games",
                        style = MaterialTheme.typography.headlineMedium.copy(
                            brush = Brush.linearGradient(Palette.TitleGradient),
                        ),
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.alignByBaseline(),
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "PLAY  DISCOVER  ENJOY",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 2.5.sp,
                    color = Palette.TextSecondary,
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            IconButton(onClick = onSettingsClick, modifier = Modifier.size(40.dp)) {
                Icon(
                    imageVector = Icons.Filled.Settings,
                    contentDescription = "Settings",
                    tint = Palette.TextSecondary,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

/**
 * Static atmospheric backdrop for the header area: noticeable blue/purple
 * aurora glows (blue behind the left/logo side, purple toward the right)
 * joined by a smooth blue→purple wash, fading into the base navy, with
 * layered mountain-ridge silhouettes on top. Deliberately non-animated —
 * it draws only when the header redraws.
 */
private fun DrawScope.drawHeaderAtmosphere(s: Size) {
    // Blue aurora glow behind the left of the header (logo/title side).
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Palette.PrimaryBlue.copy(alpha = 0.22f), Color.Transparent),
        ),
        radius = s.width * 0.65f,
        center = Offset(s.width * 0.15f, s.height * 0.05f),
    )
    // Purple aurora glow toward the right side.
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Palette.PrimaryPurple.copy(alpha = 0.20f), Color.Transparent),
        ),
        radius = s.width * 0.60f,
        center = Offset(s.width * 0.92f, s.height * 0.35f),
    )
    // Smooth blue → purple horizontal wash tying the two glows together.
    drawRect(
        brush = Brush.horizontalGradient(
            colors = listOf(
                Palette.PrimaryBlue.copy(alpha = 0.08f),
                Palette.PrimaryPurple.copy(alpha = 0.08f),
            ),
        ),
    )
    // Fade the atmosphere into the base color toward the bottom so it meets
    // the page background with no hard edge.
    drawRect(
        brush = Brush.verticalGradient(
            0f to Color.Transparent,
            0.55f to Color.Transparent,
            1f to Palette.Background,
        ),
    )
    // Organic mountain silhouettes: rounded soft hills (quadratic curves, no
    // straight segments or hard corners), back (faintest) to front.
    val hillColors = listOf(
        Palette.PrimaryPurple.copy(alpha = 0.08f),
        Palette.PrimaryBlue.copy(alpha = 0.055f),
        Palette.ChipDark.copy(alpha = 0.9f),
    )
    hillColors.forEachIndexed { i, color ->
        val path = Path().apply {
            val baseY = s.height * (0.82f + 0.05f * i)
            moveTo(0f, s.height)
            lineTo(0f, baseY)
            val segments = 4
            repeat(segments) { seg ->
                val x0 = s.width * seg / segments.toFloat()
                val x1 = s.width * (seg + 1) / segments.toFloat()
                // Deterministic pseudo-random hill heights per layer.
                val noise = fract(sin((i * 31 + seg * 17 + 7).toFloat() * 12.9898f) * 43758.5453f)
                val peakX = (x0 + x1) / 2f
                val peakY = baseY - s.height * (0.05f + 0.045f * noise)
                quadraticBezierTo(peakX, peakY * 2f - baseY, peakX, peakY)
                quadraticBezierTo(peakX, peakY * 2f - baseY, x1, baseY)
            }
            lineTo(s.width, s.height)
            close()
        }
        drawPath(path, color)
    }
}

private fun fract(x: Float): Float = x - floor(x)

/** App logo: gamepad icon inside a blue->purple gradient ring with a glow. */
@Composable
private fun NeonLogo(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .neonGlow(
                cornerRadius = 20.dp,
                intensity = 0.8f,
                strokeWidth = 2.dp,
                borderColors = Palette.BluePurple,
            )
            .background(Brush.linearGradient(Palette.BluePurple), CircleShape)
            .padding(2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Palette.Background, CircleShape),
            contentAlignment = Alignment.Center,
        ) {                    Icon(
                        imageVector = Icons.Filled.SportsEsports,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
        }
    }
}

/** The glowing pill search bar. The only search bar on the screen. */
@Composable
private fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onClearQuery: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .neonGlow(
                cornerRadius = 22.dp,
                intensity = 0.9f,
                spread = 14.dp,
                // Glow only: the text field's own cyan outline is the single
                // border. Drawing another here would double the edge.
                strokeWidth = 0.dp,
            ),
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier.fillMaxWidth(),
            placeholder = {
                Text("Search games...", color = Palette.TextSecondary, fontSize = 15.sp)
            },
            leadingIcon = {
                Icon(
                    Icons.Filled.Search,
                    contentDescription = null,
                    tint = Palette.PrimaryBlue,
                    modifier = Modifier.size(22.dp),
                )
            },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = onClearQuery) {
                        Icon(
                            Icons.Filled.Clear,
                            contentDescription = "Clear search",
                            tint = Palette.TextSecondary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(22.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onClearQuery() }),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = Palette.Surface.copy(alpha = 0.92f),
                unfocusedContainerColor = Palette.Surface.copy(alpha = 0.92f),
                focusedBorderColor = Palette.PrimaryBlue.copy(alpha = 0.95f),
                unfocusedBorderColor = Palette.PrimaryBlue.copy(alpha = 0.65f),
                cursorColor = Palette.PrimaryBlue,
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
            ),
        )
    }
}

/** Section title row: colored icon + white bold title + See All on the right. */
@Composable
private fun SectionHeader(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    onSeeAll: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = Palette.TextPrimary,
        )
        Spacer(modifier = Modifier.weight(1f))
        Row(
            modifier = Modifier.clickable(onClick = onSeeAll),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "See All",
                color = Palette.PrimaryBlue,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = Palette.PrimaryBlue,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

/**
 * Card container with a subtle press animation: scales down slightly while
 * pressed and springs back on release. Used by every tappable game card.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PressableCard(
    onClick: () -> Unit,
    cornerRadius: Dp,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = spring(
            dampingRatio = 0.7f,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "pressScale",
    )
    val clickableModifier = if (onLongClick != null) {
        Modifier.combinedClickable(
            interactionSource = interactionSource,
            indication = null,
            onClick = onClick,
            onLongClick = onLongClick,
        )
    } else {
        Modifier.clickable(
            interactionSource = interactionSource,
            indication = null,
            onClick = onClick,
        )
    }
    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(cornerRadius))
            .then(clickableModifier),
    ) {
        content()
    }
}

/**
 * Heart badge overlaid on a card thumbnail.
 */
@Composable
private fun FavoriteBadge(
    isFavorite: Boolean,
    modifier: Modifier = Modifier,
    onToggle: () -> Unit,
) {
    IconButton(
        onClick = onToggle,
        modifier = modifier.size(34.dp),
    ) {
        Icon(
            imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
            contentDescription = if (isFavorite) "Remove from favorites" else "Add to favorites",
            tint = if (isFavorite) Palette.AccentPink else Color.White,
            modifier = Modifier
                .size(20.dp)
                .graphicsLayer {
                    shadowElevation = 8f
                    shape = CircleShape
                    clip = true
                },
        )
    }
}

/** Small colored category pill under game titles (Popular Now, hero card). */
@Composable
private fun CategoryPill(category: String) {
    if (category.isBlank()) return
    Box(
        modifier = Modifier
            .background(
                Brush.horizontalGradient(Palette.categoryGradient(category)),
                RoundedCornerShape(50),
            )
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            text = category,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = Color.White,
        )
    }
}

/** Glowing "Play Now" button: blue->purple gradient pill with soft glow. */
@Composable
private fun PlayNowButton(onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .background(Brush.horizontalGradient(Palette.BluePurple), RoundedCornerShape(50))
            .softGlow(cornerRadius = 50.dp, color = Palette.PrimaryBlue, intensity = 0.85f, spread = 9.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Filled.PlayArrow,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = "Play Now",
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

/** Warm "EDITOR'S CHOICE" badge for the Featured hero card. */
@Composable
private fun EditorChoiceBadge(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .background(
                Brush.horizontalGradient(listOf(Palette.StarAmber, Color(0xFFFF8A00))),
                RoundedCornerShape(50),
            )
            .padding(horizontal = 9.dp, vertical = 4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Filled.WorkspacePremium,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(11.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = "EDITOR'S CHOICE",
                color = Color.White,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
            )
        }
    }
}

/**
 * Featured: big glowing hero cards. Single-glow rule: ONE soft cyan halo
 * behind the card + ONE cyan border at its edge, nothing else. Drawn in the
 * draw phase - cheap, static, no blur nodes.
 */
@Composable
private fun FeaturedRow(
    games: List<Game>,
    onGameClick: (Game) -> Unit,
    favoriteSlugs: Set<String>,
    onToggleFavorite: (String) -> Unit,
) {
    Column {
        // Seamless wrap: when games exist, one EXTRA page is appended - a
        // pixel-identical clone of card 0. Auto-advance from the last real
        // card therefore slides one page left into the clone (a normal,
        // smooth transition); the settle-watcher below then snaps instantly
        // back to the real page 0. The snap is invisible because the two
        // pages are identical - no jump, no duplicated-item flood.
        val pageCount = if (games.size > 1) games.size + 1 else games.size
        val pagerState = rememberPagerState { pageCount }

        // Clone -> real-0 snap: when the clone page settles (via
        // auto-advance or a manual swipe onto it), jump to page 0 without
        // animation. Nothing visibly moves - the pages are identical. The
        // pager is waited to be FULLY idle first, so the snap can never
        // cancel a still-running wrap animation (which would teleport the
        // cards mid-flight - visible as a jump).
        LaunchedEffect(pagerState, games.size) {
            if (games.size > 1) {
                snapshotFlow { pagerState.settledPage }.collect { settled ->
                    if (settled >= games.size) {
                        snapshotFlow { pagerState.isScrollInProgress }.first { !it }
                        pagerState.scrollToPage(0)
                    }
                }
            }
        }

        // Auto-slide dwell loop. Keyed on the SETTLED page, so:
        //  - the timer starts only when a page is actually visible
        //  - any manual swipe that settles restarts the full 3s dwell
        //  - while the finger is down (or the pager is dragging/settling)
        //    the timeout keeps restarting, so auto-advance never fights
        //    the gesture. Only while the pager is COMPLETELY idle does the
        //    3s window run to completion.
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        LaunchedEffect(pagerState, games.size) {
            while (games.size > 1) {
                // Suspend until the pager is fully at rest BEFORE the dwell
                // window. Every iteration is guaranteed at least one real
                // suspension, so a synchronous emission can never turn this
                // loop into a hot spin on the main thread (the ANR root
                // cause fixed here: a sub-epsilon offset residual made the
                // old "fraction != 0f" predicate true on every collection).
                snapshotFlow {
                    pagerState.isScrollInProgress ||
                        abs(pagerState.currentPageOffsetFraction) > 0.01f
                }.first { !it }

                // Dwell: wait for the FIRST disturbance (touch, drag,
                // scroll) or 3s of complete stillness, whichever comes
                // first. The offset check uses a tolerance so settle/snap
                // residuals (~1e-7) count as stillness instead of keeping
                // the window restarting forever.
                val disturbed = withTimeoutOrNull(3000) {
                    merge(
                        pagerState.interactionSource.interactions.map { true },
                        snapshotFlow {
                            pagerState.isScrollInProgress ||
                                abs(pagerState.currentPageOffsetFraction) > 0.01f
                        },
                    ).first { it }
                }
                if (disturbed == null) { // full 3s of stillness elapsed
                    // One page right, past the end onto the clone (seamless
                    // wrap); the snap-watcher returns it to page 0 on settle.
                    val next = (pagerState.currentPage + 1).coerceAtMost(games.size)
                    // Guard: RESUMED (no background ticking) and still idle
                    // (don't yank the pager mid-gesture). Touch-downs arrive
                    // as interaction events, which restart the dwell window
                    // before this point is reached.
                    if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
                        pagerState.currentPage == pagerState.targetPage
                    ) {
                        // Long, eased glide instead of the default stiff
                        // snap - reads as a calm store-carousel drift.
                        pagerState.animateScrollToPage(
                            page = next,
                            animationSpec = tween(durationMillis = 700, easing = FastOutSlowInEasing),
                        )
                    }
                }
                // If disturbed, loop: the dwell window restarts (after the
                // waitForIdle suspension at the top).
            }
        }

        HorizontalPager(
            state = pagerState,
            key = { page -> if (page < games.size) games[page].slug else "featured-clone" },
            pageSpacing = 12.dp,
            contentPadding = PaddingValues(horizontal = 16.dp),
        ) { page ->
                val game = games[page % games.size]
                // Subtle depth while swiping: the off-center card scales and
                // dims slightly, and its artwork parallaxes against the page
                // motion. Both effects read the pager offset INSIDE
                // graphicsLayer lambdas, so updates happen in the draw phase
                // only - zero recomposition while the user swipes.
                PressableCard(
                    onClick = { onGameClick(game) },
                    cornerRadius = 20.dp,
                    modifier = Modifier
                        .graphicsLayer {
                            val offset = (pagerState.currentPage - page +
                                pagerState.currentPageOffsetFraction).coerceIn(-1f, 1f)
                            val centered = 1f - abs(offset)
                            scaleX = 0.94f + 0.06f * centered
                            scaleY = 0.94f + 0.06f * centered
                            alpha = 0.6f + 0.4f * centered
                        }
                        .width(312.dp)
                        .neonGlow(cornerRadius = 20.dp, intensity = 1.15f, spread = 16.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 10f),
                    ) {
                        // Artwork is scaled up slightly (invisible at rest,
                        // ~12%) so the parallax shift never reveals edges.
                        GameImage(
                            url = game.squareImageUrl.ifEmpty { game.thumbnailUrl },
                            modifier = Modifier
                                .matchParentSize()
                                .graphicsLayer {
                                    val offset = (pagerState.currentPage - page +
                                        pagerState.currentPageOffsetFraction).coerceIn(-1f, 1f)
                                    scaleX = 1.12f
                                    scaleY = 1.12f
                                    translationX = 16.dp.toPx() * offset
                                },
                        )
                        // Dark gradient overlay where the content sits.
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .background(
                                    Brush.verticalGradient(
                                        0f to Color.Transparent,
                                        0.45f to Color.Black.copy(alpha = 0.10f),
                                        1f to Color.Black.copy(alpha = 0.72f),
                                    ),
                                ),
                        )
                        FavoriteBadge(
                            isFavorite = game.slug in favoriteSlugs,
                            onToggle = { onToggleFavorite(game.slug) },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(8.dp),
                        )
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(14.dp),
                        ) {
                            EditorChoiceBadge()
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = game.title,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.height(9.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                PlayNowButton(onClick = { onGameClick(game) })
                                Spacer(modifier = Modifier.weight(1f))
                                CategoryPill(game.category)
                            }
                        }
                    }
                }
            }
        Spacer(modifier = Modifier.height(8.dp))
        // Dots derive from the SETTLED page - the actually visible card.
        // They follow manual swipes (as soon as the new page settles) and
        // auto-advances alike; the timer never writes to them directly.
        if (games.size > 1) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
            ) {
                repeat(games.size) { i ->
                    // Modulo maps the clone page back onto dot 1, so the
                    // wrapped state shows exactly like a fresh start.
                    val selected = i == pagerState.settledPage % games.size
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 3.dp)
                            .animateContentSize()
                            .size(if (selected) 7.dp else 6.dp)
                            .background(
                                if (selected) Palette.AccentPink else Color.White.copy(alpha = 0.25f),
                                CircleShape,
                            ),
                    )
                }
            }
        }
    }
}

/** Compact tiles in a horizontally scrolling row (Continue Playing / Popular Now). */
@Composable
private fun SmallGamesRow(
    games: List<Game>,
    onGameClick: (Game) -> Unit,
    favoriteSlugs: Set<String>,
    onToggleFavorite: (String) -> Unit,
    showCategoryPill: Boolean = false,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {            items(games, key = { it.slug }, contentType = { "small" }) { game ->
            PressableCard(
                onClick = { onGameClick(game) },
                cornerRadius = 14.dp,
                modifier = Modifier.width(120.dp),
            ) {
                Column(modifier = Modifier.background(Palette.Surface)) {
                    Box {
                        GameImage(
                            url = game.thumbnailUrl,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 11f),
                        )
                        FavoriteBadge(
                            isFavorite = game.slug in favoriteSlugs,
                            onToggle = { onToggleFavorite(game.slug) },
                            modifier = Modifier.align(Alignment.TopEnd),
                        )
                    }
                    Spacer(modifier = Modifier.height(5.dp))
                    Text(
                        text = game.title,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = Palette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                    if (showCategoryPill && game.category.isNotBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Box(modifier = Modifier.padding(start = 8.dp, bottom = 7.dp)) {
                            CategoryPill(game.category)
                        }
                    } else {
                        Spacer(modifier = Modifier.height(7.dp))
                    }
                }
            }
        }
    }
}

/** Horizontally scrollable category chips. Selected: gradient + glow. */
@Composable
private fun CategoryChips(
    categories: List<String>,
    selected: String?,
    onSelect: (String?) -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "all") {
            Chip(
                label = "All",
                selected = selected == null,
                onClick = { onSelect(null) },
            )
        }
        items(categories, key = { it }) { category ->
            Chip(
                label = category,
                selected = selected == category,
                onClick = { onSelect(if (selected == category) null else category) },
            )
        }
    }
}

/** One category chip: gradient+glow when selected, dark subtle pill when not. */
@Composable
private fun Chip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(50)
    val modifier = if (selected) {
        Modifier
            .background(Brush.horizontalGradient(Palette.BluePurple), shape)
            .softGlow(cornerRadius = 50.dp, color = Palette.PrimaryBlue, intensity = 0.9f, spread = 8.dp)
    } else {
        Modifier
            .chipSurface()
            .gradientBorder(
                cornerRadius = 50.dp,
                colors = listOf(
                    Color.White.copy(alpha = 0.10f),
                    Color.White.copy(alpha = 0.05f),
                ),
            )
    }
    Box(
        modifier = modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 9.dp),
    ) {
        Text(
            text = label,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = if (selected) Color.White else Palette.TextSecondary,
        )
    }
}

/** Card in the All Games grid: thumbnail, heart, title. */
@Composable
private fun GameCard(
    game: Game,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    PressableCard(
        onClick = onClick,
        onLongClick = onToggleFavorite,
        cornerRadius = 16.dp,
    ) {
        Column(modifier = Modifier.background(Palette.Surface)) {
            Box {
                GameImage(
                    url = game.thumbnailUrl,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 10f),
                )
                if (game.subcategory.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .padding(8.dp)
                            .background(
                                Palette.PrimaryBlue.copy(alpha = 0.85f),
                                RoundedCornerShape(50),
                            )
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = game.subcategory,
                            fontSize = 10.sp,
                            color = Color(0xFF06202B),
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                FavoriteBadge(
                    isFavorite = isFavorite,
                    onToggle = onToggleFavorite,
                    modifier = Modifier.align(Alignment.TopEnd),
                )
            }
            Text(
                text = game.title,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = Palette.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            )
        }
    }
}

/**
 * Game thumbnail. AsyncImage (no subcomposition) with a color placeholder:
 * the cheapest possible cell for a lazy grid. Coil sizes requests to the
 * card and caches decodes, so scrolling reuses identical results.
 */
@Composable
private fun GameImage(url: String, modifier: Modifier = Modifier) {
    AsyncImage(
        model = ImageRequest.Builder(LocalContext.current)
            .data(url)
            .build(),
        contentDescription = null,
        modifier = modifier,
        contentScale = ContentScale.Crop,
        placeholder = ColorPainter(Palette.ChipDark),
        error = ColorPainter(Palette.ChipDark),
    )
}

/** Bottom navigation: Home / Categories / Favorites / Recent. */
@Composable
private fun BottomNavBar(selected: Int, onSelect: (Int) -> Unit) {
    val items = listOf(
        BottomNavItem("Home", Icons.Filled.Home, Palette.PrimaryBlue),
        BottomNavItem("Categories", Icons.Filled.SportsEsports, Palette.PrimaryPurple),
        BottomNavItem("Favorites", Icons.Filled.Favorite, Palette.AccentPink),
        BottomNavItem("Recent", Icons.Filled.AccessTime, Palette.PrimaryBlue),
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Palette.Surface)
            .navigationBarsPadding()
            .padding(top = 5.dp, bottom = 4.dp),
    ) {
        items.forEachIndexed { index, item ->
            val active = index == selected
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { onSelect(index) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(modifier = Modifier.size(33.dp), contentAlignment = Alignment.Center) {
                    if (active) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .softGlow(cornerRadius = 12.dp, color = item.accent, intensity = 0.8f, spread = 7.dp)
                                .background(item.accent.copy(alpha = 0.14f), RoundedCornerShape(12.dp)),
                        )
                    }
                    Icon(
                        imageVector = item.icon,
                        contentDescription = item.label,
                        tint = if (active) item.accent else Palette.TextSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = item.label,
                    fontSize = 10.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (active) item.accent else Palette.TextSecondary,
                )
            }
        }
    }
}

private data class BottomNavItem(
    val label: String,
    val icon: ImageVector,
    val accent: Color,
)

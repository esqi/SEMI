package id.aktiadi.semi.feature.recipes

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import id.aktiadi.semi.core.domain.CalculateRecipeMatchUseCase
import id.aktiadi.semi.core.domain.HouseholdRepository
import id.aktiadi.semi.core.domain.InventoryRepository
import id.aktiadi.semi.core.domain.RecipeMatchBucket
import id.aktiadi.semi.core.domain.RecipeMatchResult
import id.aktiadi.semi.core.domain.RecipeRepository
import id.aktiadi.semi.core.domain.SessionManager
import id.aktiadi.semi.core.model.FreshnessStatus
import id.aktiadi.semi.core.model.Household
import id.aktiadi.semi.core.model.MemberRole
import id.aktiadi.semi.core.model.RecipeId
import id.aktiadi.semi.core.model.todayLocalDate
import id.aktiadi.semi.core.ui.components.EmptyStateView
import id.aktiadi.semi.core.ui.components.ExpiryBadge
import id.aktiadi.semi.core.ui.mvi.MviViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

@Serializable
data object RecipesRoute

data class RecipesState(
    val searchQuery: String = "",
    val selectedBucket: RecipeMatchBucket? = null,
    val rankedMatches: List<RecipeMatchResult> = emptyList(),
    val leftoverCount: Int = 0,
    val readyCount: Int = 0,
    val almostReadyCount: Int = 0,
    val needMoreCount: Int = 0,
    val canEdit: Boolean = false,
    val isLoading: Boolean = true,
) {
    val visibleMatches: List<RecipeMatchResult>
        get() {
            val q = searchQuery.trim()
            return rankedMatches.filter { match ->
                val matchesBucket = selectedBucket == null || match.bucket == selectedBucket
                val matchesQuery = q.isEmpty() || match.recipe.title.contains(q, ignoreCase = true)
                matchesBucket && matchesQuery
            }
        }
}

sealed interface RecipesIntent {
    data class SearchChanged(val query: String) : RecipesIntent
    data class SelectBucket(val bucket: RecipeMatchBucket?) : RecipesIntent
    data object Refresh : RecipesIntent
}

sealed interface RecipesEffect

@OptIn(ExperimentalCoroutinesApi::class)
class RecipesViewModel(
    private val sessionManager: SessionManager,
    private val householdRepository: HouseholdRepository,
    private val recipeRepository: RecipeRepository,
    private val inventoryRepository: InventoryRepository,
    private val calculateRecipeMatch: CalculateRecipeMatchUseCase = CalculateRecipeMatchUseCase(),
    private val todayProvider: () -> LocalDate = { todayLocalDate() },
) : MviViewModel<RecipesState, RecipesIntent, RecipesEffect>(RecipesState()) {

    init {
        viewModelScope.launch {
            sessionManager.currentUserId
                .flatMapLatest { uid ->
                    if (uid == null) flowOf(null to emptyList<Household>())
                    else householdRepository.observeHouseholds(uid)
                        .catch { e ->
                            if (e is CancellationException) throw e
                            emit(emptyList())
                        }
                        .map { uid to it }
                }
                .combine(sessionManager.activeHouseholdId) { (uid, homes), activeId ->
                    val active = homes.firstOrNull { it.id == activeId } ?: homes.firstOrNull()
                    uid to active
                }
                .flatMapLatest { (uid, active) ->
                    if (uid == null || active == null) {
                        flowOf(LoadedRecipes(canEdit = false, matches = emptyList(), isLoading = false))
                    } else {
                        val recipesFlow = recipeRepository.observeRecipes(active.id)
                            .catch { e ->
                                if (e is CancellationException) throw e
                                emit(emptyList())
                            }
                        val ingredientsFlow = inventoryRepository.observeIngredients(active.id)
                            .catch { e ->
                                if (e is CancellationException) throw e
                                emit(emptyList())
                            }
                        val canEditFlow = householdRepository.observeMembers(active.id)
                            .catch { e ->
                                if (e is CancellationException) throw e
                                emit(emptyList())
                            }
                            .map { members ->
                                val role = members.firstOrNull { it.userId == uid }?.role
                                role == MemberRole.OWNER || role == MemberRole.MEMBER
                            }
                        combine(recipesFlow, ingredientsFlow, canEditFlow) { recipes, ingredients, canEdit ->
                            val byId = ingredients.associateBy { it.id }
                            val today = todayProvider()
                            val rawMatches = recipes.map { recipe ->
                                calculateRecipeMatch(
                                    recipe = recipe,
                                    ingredientsById = byId,
                                    today = today,
                                )
                            }
                            LoadedRecipes(
                                canEdit = canEdit,
                                matches = calculateRecipeMatch.rankMatches(rawMatches),
                                isLoading = false,
                            )
                        }
                    }
                }
                .collect { loaded ->
                    updateState {
                        it.copy(
                            rankedMatches = loaded.matches,
                            readyCount = loaded.matches.count { m -> m.bucket == RecipeMatchBucket.READY_TO_COOK },
                            almostReadyCount = loaded.matches.count { m -> m.bucket == RecipeMatchBucket.ALMOST_READY },
                            needMoreCount = loaded.matches.count { m -> m.bucket == RecipeMatchBucket.NEED_MORE },
                            canEdit = loaded.canEdit,
                            isLoading = loaded.isLoading,
                        )
                    }
                }
        }
    }

    private data class LoadedRecipes(
        val canEdit: Boolean,
        val matches: List<RecipeMatchResult>,
        val isLoading: Boolean,
    )

    override fun reduce(state: RecipesState, intent: RecipesIntent): RecipesState = when (intent) {
        is RecipesIntent.SearchChanged -> state.copy(searchQuery = intent.query)
        is RecipesIntent.SelectBucket -> state.copy(
            selectedBucket = if (state.selectedBucket == intent.bucket) null else intent.bucket,
        )
        RecipesIntent.Refresh -> state
    }
}

val recipesModule = module {
    viewModel {
        RecipesViewModel(
            sessionManager = get(),
            householdRepository = get(),
            recipeRepository = get(),
            inventoryRepository = get(),
            calculateRecipeMatch = get(),
        )
    }
    viewModel {
        RecipeDetailViewModel(
            sessionManager = get(),
            householdRepository = get(),
            recipeRepository = get(),
            inventoryRepository = get(),
            purchaseRepository = get(),
            calculateRecipeMatch = get(),
            analyticsTracker = get(),
            errorReporter = get(),
        )
    }
    viewModel {
        RecipeEditorViewModel(
            sessionManager = get(),
            householdRepository = get(),
            recipeRepository = get(),
            inventoryRepository = get(),
            analyticsTracker = get(),
            errorReporter = get(),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecipesScreen(
    onCreateRecipe: () -> Unit = {},
    onOpenRecipe: (RecipeId) -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: RecipesViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val visible = state.visibleMatches

    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
        floatingActionButton = {
            if (state.canEdit) {
                FloatingActionButton(onClick = onCreateRecipe) {
                    Icon(Icons.Filled.Add, contentDescription = "Create recipe")
                }
            }
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Spacer(Modifier.height(8.dp))
                Text("Recipes & Leftovers", style = MaterialTheme.typography.headlineSmall)
                Text(
                    text = "Eat First: ${state.leftoverCount}  •  Ready: ${state.readyCount}  •  Almost Ready: ${state.almostReadyCount}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            if (state.rankedMatches.isNotEmpty()) {
                item {
                    OutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = { viewModel.onIntent(RecipesIntent.SearchChanged(it)) },
                        label = { Text("Search recipes") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = state.selectedBucket == null,
                            onClick = { viewModel.onIntent(RecipesIntent.SelectBucket(null)) },
                            label = { Text("All (${state.rankedMatches.size})") },
                        )
                        FilterChip(
                            selected = state.selectedBucket == RecipeMatchBucket.READY_TO_COOK,
                            onClick = { viewModel.onIntent(RecipesIntent.SelectBucket(RecipeMatchBucket.READY_TO_COOK)) },
                            label = { Text("Ready (${state.readyCount})") },
                        )
                        FilterChip(
                            selected = state.selectedBucket == RecipeMatchBucket.ALMOST_READY,
                            onClick = { viewModel.onIntent(RecipesIntent.SelectBucket(RecipeMatchBucket.ALMOST_READY)) },
                            label = { Text("Almost (${state.almostReadyCount})") },
                        )
                        FilterChip(
                            selected = state.selectedBucket == RecipeMatchBucket.NEED_MORE,
                            onClick = { viewModel.onIntent(RecipesIntent.SelectBucket(RecipeMatchBucket.NEED_MORE)) },
                            label = { Text("Need More (${state.needMoreCount})") },
                        )
                    }
                }
            }

            when {
                state.rankedMatches.isEmpty() -> item {
                    EmptyStateView(
                        title = "No recipes saved yet",
                        subtitle = "Create recipes to match against your fridge, estimate cost & GGL per serving, and save leftovers for tomorrow.",
                    )
                }
                visible.isEmpty() -> item {
                    EmptyStateView(
                        title = "No matching recipes",
                        subtitle = "Try clearing your search or selecting a different match filter.",
                    )
                }
                else -> items(visible, key = { it.recipe.id.value }) { match ->
                    RecipeMatchCard(
                        match = match,
                        onClick = { onOpenRecipe(match.recipe.id) },
                    )
                }
            }

            item { Spacer(Modifier.height(72.dp)) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecipeMatchCard(
    match: RecipeMatchResult,
    onClick: () -> Unit,
) {
    val recipe = match.recipe
    val issueCount = match.issueCount
    val totalMinutes = listOfNotNull(recipe.prepMinutes, recipe.cookMinutes).takeIf { it.isNotEmpty() }?.sum()

    val (badgeLabel, badgeStatus) = when (match.bucket) {
        RecipeMatchBucket.READY_TO_COOK -> "Ready to Cook" to FreshnessStatus.SAFE
        RecipeMatchBucket.ALMOST_READY -> "Missing $issueCount" to FreshnessStatus.EAT_TODAY
        RecipeMatchBucket.NEED_MORE -> "Missing $issueCount" to FreshnessStatus.PAST_SAFE_WINDOW
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = recipe.title,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ExpiryBadge(label = badgeLabel, status = badgeStatus)
                if (match.usesExpiringSoonCount > 0) {
                    ExpiryBadge(
                        label = "Uses ${match.usesExpiringSoonCount} expiring",
                        status = FreshnessStatus.EAT_TODAY,
                    )
                }
            }
            Text(
                text = buildString {
                    append("${recipe.servings} servings")
                    append(" • ${recipe.ingredients.size} ingredients")
                    totalMinutes?.let { append(" • $it min") }
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

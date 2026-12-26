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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import id.aktiadi.semi.core.domain.AnalyticsTracker
import id.aktiadi.semi.core.domain.AppResult
import id.aktiadi.semi.core.domain.CalculateRecipeMatchUseCase
import id.aktiadi.semi.core.domain.ErrorReporter
import id.aktiadi.semi.core.domain.HouseholdRepository
import id.aktiadi.semi.core.domain.InventoryRepository
import id.aktiadi.semi.core.domain.NoOpAnalyticsTracker
import id.aktiadi.semi.core.domain.NoOpErrorReporter
import id.aktiadi.semi.core.domain.NoOpPreparedMealRepository
import id.aktiadi.semi.core.domain.PreparedMealRepository
import id.aktiadi.semi.core.domain.RecipeMatchBucket
import id.aktiadi.semi.core.domain.RecipeMatchResult
import id.aktiadi.semi.core.domain.RecipeRepository
import id.aktiadi.semi.core.domain.SessionManager
import id.aktiadi.semi.core.domain.reportIfUnexpected
import id.aktiadi.semi.core.model.CurrencySpec
import id.aktiadi.semi.core.model.FreshnessStatus
import id.aktiadi.semi.core.model.Household
import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.MemberRole
import id.aktiadi.semi.core.model.PreparedMeal
import id.aktiadi.semi.core.model.PreparedMealId
import id.aktiadi.semi.core.model.RecipeId
import id.aktiadi.semi.core.model.todayLocalDate
import id.aktiadi.semi.core.ui.components.CoachMarkEffect
import id.aktiadi.semi.core.ui.components.EmptyStateView
import id.aktiadi.semi.core.ui.components.ErrorBanner
import id.aktiadi.semi.core.ui.components.ExpiryBadge
import id.aktiadi.semi.core.ui.components.LeftoverMealCard
import id.aktiadi.semi.core.ui.components.coachMarkTarget
import id.aktiadi.semi.core.ui.mvi.MviViewModel
import id.aktiadi.semi.core.ui.platform.CoachMarkId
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
    val activeHouseholdId: HouseholdId? = null,
    val currencyCode: String = CurrencySpec.IDR.code,
    val searchQuery: String = "",
    val selectedBucket: RecipeMatchBucket? = null,
    val rankedMatches: List<RecipeMatchResult> = emptyList(),
    val leftovers: List<PreparedMeal> = emptyList(),
    val readyCount: Int = 0,
    val almostReadyCount: Int = 0,
    val needMoreCount: Int = 0,
    val canEdit: Boolean = false,
    val isLoading: Boolean = true,
    val isBusy: Boolean = false,
    val errorMessage: String? = null,
    val today: LocalDate = todayLocalDate(),
) {
    val leftoverCount: Int get() = leftovers.size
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
    data class EatOneLeftover(val mealId: PreparedMealId) : RecipesIntent
    data class DiscardLeftover(val mealId: PreparedMealId) : RecipesIntent
    data object ClearError : RecipesIntent
    data object Refresh : RecipesIntent
}

sealed interface RecipesEffect {
    data object LeftoverDiscarded : RecipesEffect
}

@OptIn(ExperimentalCoroutinesApi::class)
class RecipesViewModel(
    private val sessionManager: SessionManager,
    private val householdRepository: HouseholdRepository,
    private val recipeRepository: RecipeRepository,
    private val inventoryRepository: InventoryRepository,
    private val calculateRecipeMatch: CalculateRecipeMatchUseCase = CalculateRecipeMatchUseCase(),
    private val preparedMealRepository: PreparedMealRepository = NoOpPreparedMealRepository,
    private val analyticsTracker: AnalyticsTracker = NoOpAnalyticsTracker,
    private val errorReporter: ErrorReporter = NoOpErrorReporter,
    private val todayProvider: () -> LocalDate = { todayLocalDate() },
) : MviViewModel<RecipesState, RecipesIntent, RecipesEffect>(RecipesState(today = todayProvider())) {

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
                        flowOf(LoadedRecipes(null, CurrencySpec.IDR.code, false, emptyList(), emptyList(), isLoading = false))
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
                        val leftoversFlow = preparedMealRepository.observeAvailableMeals(active.id)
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
                        combine(recipesFlow, ingredientsFlow, leftoversFlow, canEditFlow) { recipes, ingredients, leftovers, canEdit ->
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
                                householdId = active.id,
                                currencyCode = active.currencyCode,
                                canEdit = canEdit,
                                matches = calculateRecipeMatch.rankMatches(rawMatches),
                                leftovers = leftovers,
                                isLoading = false,
                            )
                        }
                    }
                }
                .collect { loaded ->
                    updateState {
                        it.copy(
                            activeHouseholdId = loaded.householdId,
                            currencyCode = loaded.currencyCode,
                            rankedMatches = loaded.matches,
                            leftovers = loaded.leftovers,
                            readyCount = loaded.matches.count { m -> m.bucket == RecipeMatchBucket.READY_TO_COOK },
                            almostReadyCount = loaded.matches.count { m -> m.bucket == RecipeMatchBucket.ALMOST_READY },
                            needMoreCount = loaded.matches.count { m -> m.bucket == RecipeMatchBucket.NEED_MORE },
                            canEdit = loaded.canEdit,
                            isLoading = loaded.isLoading,
                            today = todayProvider(),
                        )
                    }
                }
        }
    }

    private data class LoadedRecipes(
        val householdId: HouseholdId?,
        val currencyCode: String,
        val canEdit: Boolean,
        val matches: List<RecipeMatchResult>,
        val leftovers: List<PreparedMeal>,
        val isLoading: Boolean,
    )

    override fun reduce(state: RecipesState, intent: RecipesIntent): RecipesState = when (intent) {
        is RecipesIntent.SearchChanged -> state.copy(searchQuery = intent.query)
        is RecipesIntent.SelectBucket -> state.copy(
            selectedBucket = if (state.selectedBucket == intent.bucket) null else intent.bucket,
        )
        RecipesIntent.ClearError -> state.copy(errorMessage = null)
        else -> state
    }

    override fun handleIntent(intent: RecipesIntent) {
        when (intent) {
            is RecipesIntent.EatOneLeftover -> eatOne(intent.mealId)
            is RecipesIntent.DiscardLeftover -> discard(intent.mealId)
            else -> Unit
        }
    }

    private fun eatOne(mealId: PreparedMealId) {
        val current = state.value
        val hid = current.activeHouseholdId ?: return
        if (!current.canEdit || current.isBusy) return
        updateState { it.copy(isBusy = true, errorMessage = null) }
        viewModelScope.launch {
            when (val res = preparedMealRepository.markEaten(hid, mealId, servings = 1)) {
                is AppResult.Success -> {
                    analyticsTracker.logEvent("leftover_eaten")
                    updateState { it.copy(isBusy = false) }
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "recipes_eat_leftover")
                    updateState { it.copy(isBusy = false, errorMessage = res.error.message) }
                }
            }
        }
    }

    private fun discard(mealId: PreparedMealId) {
        val current = state.value
        val hid = current.activeHouseholdId ?: return
        if (!current.canEdit || current.isBusy) return
        updateState { it.copy(isBusy = true, errorMessage = null) }
        viewModelScope.launch {
            when (val res = preparedMealRepository.discard(hid, mealId)) {
                is AppResult.Success -> {
                    analyticsTracker.logEvent("leftover_discarded")
                    updateState { it.copy(isBusy = false) }
                    emitEffect(RecipesEffect.LeftoverDiscarded)
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "recipes_discard_leftover")
                    updateState { it.copy(isBusy = false, errorMessage = res.error.message) }
                }
            }
        }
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
            preparedMealRepository = get(),
            analyticsTracker = get(),
            errorReporter = get(),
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
            preparedMealRepository = get(),
            computeNutrition = get(),
            shoppingListRepository = get(),
            shoppingPlanner = get(),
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
    var discardMealId by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            if (effect is RecipesEffect.LeftoverDiscarded) {
                discardMealId = null
            }
        }
    }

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
                state.errorMessage?.takeIf { discardMealId == null }?.let {
                    Spacer(Modifier.height(8.dp))
                    ErrorBanner(it)
                }
            }

            if (state.leftovers.isNotEmpty()) {
                item {
                    Text("Eat First (Leftovers)", style = MaterialTheme.typography.titleMedium)
                }
                items(state.leftovers, key = { "meal-${it.id.value}" }) { meal ->
                    LeftoverMealCard(
                        meal = meal,
                        currencyCode = state.currencyCode,
                        today = state.today,
                        canEdit = state.canEdit,
                        isBusy = state.isBusy,
                        onEatOne = { viewModel.onIntent(RecipesIntent.EatOneLeftover(meal.id)) },
                        onDiscard = {
                            viewModel.onIntent(RecipesIntent.ClearError)
                            discardMealId = meal.id.value
                        },
                    )
                }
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
                    CoachMarkEffect(id = CoachMarkId.RECIPES_MATCHER, condition = state.rankedMatches.isNotEmpty())
                    FlowRow(
                        modifier = Modifier.coachMarkTarget(CoachMarkId.RECIPES_MATCHER),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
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
                        actionLabel = if (state.canEdit) "Create First Recipe" else null,
                        onAction = if (state.canEdit) onCreateRecipe else null,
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

    discardMealId?.let { id ->
        AlertDialog(
            onDismissRequest = { if (!state.isBusy) discardMealId = null },
            title = { Text("Discard leftover?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Mark this prepared meal as discarded.")
                    state.errorMessage?.let { ErrorBanner(it) }
                }
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.onIntent(RecipesIntent.DiscardLeftover(PreparedMealId(id))) },
                    enabled = !state.isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) { Text("Discard") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        viewModel.onIntent(RecipesIntent.ClearError)
                        discardMealId = null
                    },
                    enabled = !state.isBusy,
                ) { Text("Cancel") }
            },
        )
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

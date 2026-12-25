package id.aktiadi.semi.feature.recipes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import id.aktiadi.semi.core.domain.ComputeRecipeNutritionUseCase
import id.aktiadi.semi.core.domain.CookRecipeInput
import id.aktiadi.semi.core.domain.CookRecipeResult
import id.aktiadi.semi.core.domain.ErrorReporter
import id.aktiadi.semi.core.domain.HouseholdRepository
import id.aktiadi.semi.core.domain.InventoryRepository
import id.aktiadi.semi.core.domain.NoOpAnalyticsTracker
import id.aktiadi.semi.core.domain.NoOpErrorReporter
import id.aktiadi.semi.core.domain.NoOpPreparedMealRepository
import id.aktiadi.semi.core.domain.NoOpShoppingListRepository
import id.aktiadi.semi.core.domain.PreparedMealRepository
import id.aktiadi.semi.core.domain.PreparedMealValidation
import id.aktiadi.semi.core.domain.PurchaseRepository
import id.aktiadi.semi.core.domain.RecipeDeficitEstimate
import id.aktiadi.semi.core.domain.RecipeMatchBucket
import id.aktiadi.semi.core.domain.RecipeMatchResult
import id.aktiadi.semi.core.domain.RecipeRepository
import id.aktiadi.semi.core.domain.RecipeValidation
import id.aktiadi.semi.core.domain.SessionManager
import id.aktiadi.semi.core.domain.ShoppingListPlannerUseCase
import id.aktiadi.semi.core.domain.ShoppingListRepository
import id.aktiadi.semi.core.domain.reportIfUnexpected
import id.aktiadi.semi.core.model.CurrencySpec
import id.aktiadi.semi.core.model.FoodCategory
import id.aktiadi.semi.core.model.FoodSafetyGuidelines
import id.aktiadi.semi.core.model.FreshnessStatus
import id.aktiadi.semi.core.model.Household
import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.Ingredient
import id.aktiadi.semi.core.model.IngredientId
import id.aktiadi.semi.core.model.MemberRole
import id.aktiadi.semi.core.model.Money
import id.aktiadi.semi.core.model.NutritionMetrics
import id.aktiadi.semi.core.model.PreparedMeal
import id.aktiadi.semi.core.model.PreparedMealId
import id.aktiadi.semi.core.model.QuantityFormatter
import id.aktiadi.semi.core.model.Recipe
import id.aktiadi.semi.core.model.RecipeId
import id.aktiadi.semi.core.model.ServingNutritionEstimate
import id.aktiadi.semi.core.model.StorageZone
import id.aktiadi.semi.core.model.Store
import id.aktiadi.semi.core.model.StoreId
import id.aktiadi.semi.core.model.TrackingMode
import id.aktiadi.semi.core.model.todayLocalDate
import id.aktiadi.semi.core.ui.components.EmptyStateView
import id.aktiadi.semi.core.ui.components.ErrorBanner
import id.aktiadi.semi.core.ui.components.ExpiryBadge
import id.aktiadi.semi.core.ui.components.MoneyText
import id.aktiadi.semi.core.ui.components.NutritionSummaryCard
import id.aktiadi.semi.core.ui.mvi.MviViewModel
import id.aktiadi.semi.core.ui.theme.SemiThemeTokens
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.serialization.Serializable
import org.koin.compose.viewmodel.koinViewModel
import kotlin.time.ExperimentalTime

@Serializable
data class RecipeDetailRoute(val recipeId: String)

data class RecipeDetailState(
    val activeHouseholdId: HouseholdId? = null,
    val currencyCode: String = CurrencySpec.IDR.code,
    val recipe: Recipe? = null,
    val ingredientsById: Map<IngredientId, Ingredient> = emptyMap(),
    val storesById: Map<StoreId, Store> = emptyMap(),
    val previewServings: Int = 1,
    val matchResult: RecipeMatchResult? = null,
    val deficitEstimates: List<RecipeDeficitEstimate> = emptyList(),
    val nutritionEstimate: ServingNutritionEstimate? = null,
    val lastCookResult: CookRecipeResult? = null,
    val canEdit: Boolean = false,
    val isLoading: Boolean = true,
    val isBusy: Boolean = false,
    val message: String? = null,
    val errorMessage: String? = null,
    val today: LocalDate = todayLocalDate(),
) {
    val servingMultiplier: Double
        get() {
            val base = recipe?.servings ?: 1
            return if (base > 0) previewServings.toDouble() / base.toDouble() else 1.0
        }
    val canCook: Boolean
        get() = canEdit && matchResult?.let {
            it.bucket == RecipeMatchBucket.READY_TO_COOK || it.bucket == RecipeMatchBucket.ALMOST_READY
        } == true
}

sealed interface RecipeDetailIntent {
    data class Load(val recipeId: RecipeId) : RecipeDetailIntent
    data class SetPreviewServings(val servings: Int) : RecipeDetailIntent
    data class CookRecipe(val servings: Int, val includedOptionalIds: Set<IngredientId>) : RecipeDetailIntent
    data class SaveLeftover(
        val title: String,
        val foodCategory: FoodCategory,
        val zone: StorageZone,
        val servings: Int,
        val recommendedEatByText: String,
        val costPerServingMinor: Long,
        val nutritionPerServing: NutritionMetrics?,
    ) : RecipeDetailIntent
    data object DismissCookResult : RecipeDetailIntent
    data object AddMissingToShopping : RecipeDetailIntent
    data object DeleteRecipe : RecipeDetailIntent
    data object ClearError : RecipeDetailIntent
}

sealed interface RecipeDetailEffect {
    data object Deleted : RecipeDetailEffect
    data class Cooked(val result: CookRecipeResult) : RecipeDetailEffect
    data object LeftoverSaved : RecipeDetailEffect
}

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalTime::class)
class RecipeDetailViewModel(
    private val sessionManager: SessionManager,
    private val householdRepository: HouseholdRepository,
    private val recipeRepository: RecipeRepository,
    private val inventoryRepository: InventoryRepository,
    private val purchaseRepository: PurchaseRepository,
    private val calculateRecipeMatch: CalculateRecipeMatchUseCase = CalculateRecipeMatchUseCase(),
    private val analyticsTracker: AnalyticsTracker = NoOpAnalyticsTracker,
    private val errorReporter: ErrorReporter = NoOpErrorReporter,
    private val preparedMealRepository: PreparedMealRepository = NoOpPreparedMealRepository,
    private val computeNutrition: ComputeRecipeNutritionUseCase = ComputeRecipeNutritionUseCase(),
    private val shoppingListRepository: ShoppingListRepository = NoOpShoppingListRepository,
    private val shoppingPlanner: ShoppingListPlannerUseCase = ShoppingListPlannerUseCase(),
    private val todayProvider: () -> LocalDate = { todayLocalDate() },
) : MviViewModel<RecipeDetailState, RecipeDetailIntent, RecipeDetailEffect>(
    RecipeDetailState(today = todayProvider()),
) {

    private val recipeIdFlow = MutableStateFlow<RecipeId?>(null)
    private var lastLoadedRecipeId: RecipeId? = null

    init {
        viewModelScope.launch {
            val ctxFlow = sessionManager.currentUserId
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

            combine(ctxFlow, recipeIdFlow) { (uid, active), rid ->
                Triple(uid, active, rid)
            }.flatMapLatest { (uid, active, rid) ->
                if (uid == null || active == null || rid == null) {
                    flowOf(LoadedDetail(isLoading = rid == null && uid != null))
                } else {
                    val recipeFlow = recipeRepository.observeRecipe(active.id, rid)
                        .catch { e ->
                            if (e is CancellationException) throw e
                            emit(null)
                        }
                    val ingredientsFlow = inventoryRepository.observeIngredients(active.id)
                        .catch { e ->
                            if (e is CancellationException) throw e
                            emit(emptyList())
                        }
                    val storesFlow = purchaseRepository.observeStores(active.id)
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
                    combine(recipeFlow, ingredientsFlow, storesFlow, canEditFlow) { recipe, ingredients, stores, canEdit ->
                        LoadedDetail(
                            householdId = active.id,
                            currencyCode = active.currencyCode,
                            recipe = recipe,
                            ingredientsById = ingredients.associateBy { it.id },
                            storesById = stores.associateBy { it.id },
                            canEdit = canEdit,
                            isLoading = false,
                        )
                    }
                }
            }.collect { loaded ->
                updateState { current ->
                    val recipe = loaded.recipe
                    val today = todayProvider()
                    val nextServings = when {
                        recipe == null -> current.previewServings
                        recipe.id != lastLoadedRecipeId -> {
                            lastLoadedRecipeId = recipe.id
                            recipe.servings.coerceIn(1, RecipeValidation.MAX_SERVINGS)
                        }
                        else -> current.previewServings.coerceIn(1, RecipeValidation.MAX_SERVINGS)
                    }
                    val multiplier = if (recipe != null && recipe.servings > 0) {
                        nextServings.toDouble() / recipe.servings.toDouble()
                    } else {
                        1.0
                    }
                    val match = recipe?.let {
                        calculateRecipeMatch(
                            recipe = it,
                            ingredientsById = loaded.ingredientsById,
                            today = today,
                            servingMultiplier = multiplier,
                        )
                    }
                    val deficits = match?.let {
                        calculateRecipeMatch.computeDeficitEstimates(it, loaded.ingredientsById, loaded.storesById)
                    }.orEmpty()
                    val nutrition = recipe?.let {
                        computeNutrition(it, loaded.ingredientsById, nextServings)
                    }
                    current.copy(
                        activeHouseholdId = loaded.householdId,
                        currencyCode = loaded.currencyCode,
                        recipe = recipe,
                        ingredientsById = loaded.ingredientsById,
                        storesById = loaded.storesById,
                        previewServings = nextServings,
                        matchResult = match,
                        deficitEstimates = deficits,
                        nutritionEstimate = nutrition,
                        canEdit = loaded.canEdit,
                        isLoading = loaded.isLoading,
                        today = today,
                    )
                }
            }
        }
    }

    private data class LoadedDetail(
        val householdId: HouseholdId? = null,
        val currencyCode: String = CurrencySpec.IDR.code,
        val recipe: Recipe? = null,
        val ingredientsById: Map<IngredientId, Ingredient> = emptyMap(),
        val storesById: Map<StoreId, Store> = emptyMap(),
        val canEdit: Boolean = false,
        val isLoading: Boolean = true,
    )

    override fun reduce(state: RecipeDetailState, intent: RecipeDetailIntent): RecipeDetailState = when (intent) {
        is RecipeDetailIntent.SetPreviewServings -> {
            val safe = intent.servings.coerceIn(1, RecipeValidation.MAX_SERVINGS)
            val recipe = state.recipe
            val multiplier = if (recipe != null && recipe.servings > 0) {
                safe.toDouble() / recipe.servings.toDouble()
            } else {
                1.0
            }
            val match = recipe?.let {
                calculateRecipeMatch(
                    recipe = it,
                    ingredientsById = state.ingredientsById,
                    today = todayProvider(),
                    servingMultiplier = multiplier,
                )
            }
            val deficits = match?.let {
                calculateRecipeMatch.computeDeficitEstimates(it, state.ingredientsById, state.storesById)
            }.orEmpty()
            val nutrition = recipe?.let {
                computeNutrition(it, state.ingredientsById, safe)
            }
            state.copy(
                previewServings = safe,
                matchResult = match,
                deficitEstimates = deficits,
                nutritionEstimate = nutrition,
            )
        }
        RecipeDetailIntent.DismissCookResult -> state.copy(lastCookResult = null, errorMessage = null)
        RecipeDetailIntent.ClearError -> state.copy(errorMessage = null)
        else -> state
    }

    override fun handleIntent(intent: RecipeDetailIntent) {
        when (intent) {
            is RecipeDetailIntent.Load -> recipeIdFlow.value = intent.recipeId
            is RecipeDetailIntent.CookRecipe -> cookRecipe(intent.servings, intent.includedOptionalIds)
            is RecipeDetailIntent.SaveLeftover -> saveLeftover(intent)
            RecipeDetailIntent.AddMissingToShopping -> addMissingToShopping()
            RecipeDetailIntent.DeleteRecipe -> deleteRecipe()
            else -> Unit
        }
    }

    private fun cookRecipe(servings: Int, includedOptionalIds: Set<IngredientId>) {
        val current = state.value
        val hid = current.activeHouseholdId ?: return
        val recipe = current.recipe ?: return
        if (!current.canEdit || current.isBusy) return
        RecipeValidation.validateServings(servings)?.let {
            updateState { s -> s.copy(errorMessage = it.message) }
            return
        }

        updateState { it.copy(isBusy = true, errorMessage = null, message = null) }
        viewModelScope.launch {
            val input = CookRecipeInput(
                recipe = recipe,
                servings = servings,
                includedOptionalIds = includedOptionalIds,
            )
            when (val res = inventoryRepository.cookRecipe(hid, input)) {
                is AppResult.Success -> {
                    analyticsTracker.logEvent(
                        "recipe_cooked",
                        mapOf(
                            "servings" to res.data.cookedServings.toString(),
                            "reconciled_count" to res.data.reconciledIngredientNames.size.toString(),
                        ),
                    )
                    updateState { it.copy(isBusy = false, lastCookResult = res.data, errorMessage = null) }
                    emitEffect(RecipeDetailEffect.Cooked(res.data))
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "recipe_detail_cook")
                    updateState { it.copy(isBusy = false, errorMessage = res.error.message) }
                }
            }
        }
    }

    private fun saveLeftover(intent: RecipeDetailIntent.SaveLeftover) {
        val current = state.value
        val hid = current.activeHouseholdId ?: return
        if (!current.canEdit || current.isBusy) return

        val eatByDate = try {
            LocalDate.parse(intent.recommendedEatByText.trim())
        } catch (_: Exception) {
            updateState { it.copy(errorMessage = "Use YYYY-MM-DD format for eat-by date.") }
            return
        }
        PreparedMealValidation.validateTitle(intent.title)?.let {
            updateState { s -> s.copy(errorMessage = it.message) }
            return
        }
        PreparedMealValidation.validateServings(intent.servings, intent.servings)?.let {
            updateState { s -> s.copy(errorMessage = it.message) }
            return
        }
        PreparedMealValidation.validateZone(intent.zone)?.let {
            updateState { s -> s.copy(errorMessage = it.message) }
            return
        }

        val cookedAtMillis = todayProvider().atStartOfDayIn(TimeZone.currentSystemDefault()).toEpochMilliseconds()
        val meal = PreparedMeal(
            id = PreparedMealId(""),
            recipeId = current.recipe?.id,
            title = intent.title.trim(),
            servingsInitial = intent.servings,
            servingsRemaining = intent.servings,
            zone = intent.zone,
            foodCategory = intent.foodCategory,
            cookedAtEpochMillis = cookedAtMillis,
            recommendedEatBy = eatByDate,
            costPerServingMinor = intent.costPerServingMinor,
            nutritionPerServing = intent.nutritionPerServing,
        )

        updateState { it.copy(isBusy = true, errorMessage = null) }
        viewModelScope.launch {
            when (val res = preparedMealRepository.saveLeftover(hid, meal)) {
                is AppResult.Success -> {
                    analyticsTracker.logEvent(
                        "leftover_saved",
                        mapOf(
                            "zone" to intent.zone.name,
                            "category" to intent.foodCategory.name,
                            "servings" to intent.servings.toString(),
                        ),
                    )
                    updateState {
                        it.copy(
                            isBusy = false,
                            lastCookResult = null,
                            message = "Saved ${intent.servings} leftover serving(s) to ${if (intent.zone == StorageZone.FREEZER) "Freezer" else "Fridge"}.",
                        )
                    }
                    emitEffect(RecipeDetailEffect.LeftoverSaved)
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "recipe_detail_save_leftover")
                    updateState { it.copy(isBusy = false, errorMessage = res.error.message) }
                }
            }
        }
    }

    private fun addMissingToShopping() {
        val current = state.value
        val hid = current.activeHouseholdId ?: return
        if (!current.canEdit || current.isBusy || current.deficitEstimates.isEmpty()) return

        updateState { it.copy(isBusy = true, errorMessage = null, message = null) }
        viewModelScope.launch {
            val existingItems = when (val itemsRes = shoppingListRepository.getItemsOnce(hid)) {
                is AppResult.Success -> itemsRes.data
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(itemsRes.error, "recipe_detail_read_shopping_items")
                    updateState { it.copy(isBusy = false, errorMessage = itemsRes.error.message) }
                    return@launch
                }
            }
            val config = when (val cfgRes = shoppingListRepository.getConfigOnce(hid)) {
                is AppResult.Success -> cfgRes.data
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(cfgRes.error, "recipe_detail_read_shopping_config")
                    id.aktiadi.semi.core.model.ShoppingListConfig()
                }
            }
            val upserts = shoppingPlanner.buildRecipeDeficitUpserts(
                estimates = current.deficitEstimates,
                ingredientsById = current.ingredientsById,
                existingItems = existingItems,
                priceMode = config.priceMode,
            )
            when (val res = shoppingListRepository.upsertItems(hid, upserts)) {
                is AppResult.Success -> {
                    analyticsTracker.logEvent(
                        "recipe_missing_added_to_shopping",
                        mapOf("count" to upserts.size.toString()),
                    )
                    updateState {
                        it.copy(
                            isBusy = false,
                            message = "Added ${upserts.size} missing item(s) to your shopping list.",
                        )
                    }
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "recipe_detail_add_shopping")
                    updateState { it.copy(isBusy = false, errorMessage = res.error.message) }
                }
            }
        }
    }

    private fun deleteRecipe() {
        val current = state.value
        val hid = current.activeHouseholdId ?: return
        val rid = current.recipe?.id ?: return
        if (!current.canEdit || current.isBusy) return

        updateState { it.copy(isBusy = true, errorMessage = null) }
        viewModelScope.launch {
            when (val res = recipeRepository.deleteRecipe(hid, rid)) {
                is AppResult.Success -> {
                    analyticsTracker.logEvent("recipe_deleted")
                    updateState { it.copy(isBusy = false) }
                    emitEffect(RecipeDetailEffect.Deleted)
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "recipe_detail_delete")
                    updateState { it.copy(isBusy = false, errorMessage = res.error.message) }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RecipeDetailScreen(
    recipeId: RecipeId,
    onBack: () -> Unit,
    onEdit: (RecipeId) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: RecipeDetailViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var showDeleteDialog by rememberSaveable { mutableStateOf(false) }
    var showCookSheet by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(recipeId) {
        viewModel.onIntent(RecipeDetailIntent.Load(recipeId))
    }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                RecipeDetailEffect.Deleted -> {
                    showDeleteDialog = false
                    onBack()
                }
                is RecipeDetailEffect.Cooked -> showCookSheet = false
                RecipeDetailEffect.LeftoverSaved -> Unit
            }
        }
    }

    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text("Recipe Detail") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (state.canEdit && state.recipe != null) {
                        IconButton(onClick = { onEdit(recipeId) }, enabled = !state.isBusy) {
                            Icon(Icons.Filled.Edit, contentDescription = "Edit recipe")
                        }
                        IconButton(onClick = { showDeleteDialog = true }, enabled = !state.isBusy) {
                            Icon(
                                Icons.Filled.Delete,
                                contentDescription = "Delete recipe",
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        val recipe = state.recipe
        val match = state.matchResult
        when {
            state.isLoading -> Box(
                modifier = Modifier.fillMaxSize().padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
            recipe == null -> Column(
                modifier = Modifier.fillMaxSize().padding(innerPadding),
            ) {
                EmptyStateView(
                    title = "Recipe not found",
                    subtitle = "This recipe may have been deleted.",
                )
            }
            else -> LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    state.message?.let { msg ->
                        ExpiryBadge(label = msg, status = FreshnessStatus.SAFE)
                        Spacer(Modifier.height(6.dp))
                    }
                    state.errorMessage?.takeIf { !showDeleteDialog && !showCookSheet && state.lastCookResult == null }?.let {
                        ErrorBanner(it)
                    }
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(recipe.title, style = MaterialTheme.typography.titleLarge)
                            val prep = recipe.prepMinutes
                            val cook = recipe.cookMinutes
                            if (prep != null || cook != null) {
                                Text(
                                    text = listOfNotNull(
                                        prep?.let { "Prep $it min" },
                                        cook?.let { "Cook $it min" },
                                    ).joinToString(" • "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (match != null) {
                                val issueCount = match.issueCount
                                val (label, status) = when (match.bucket) {
                                    RecipeMatchBucket.READY_TO_COOK -> "Ready to Cook" to FreshnessStatus.SAFE
                                    RecipeMatchBucket.ALMOST_READY -> "Missing $issueCount" to FreshnessStatus.EAT_TODAY
                                    RecipeMatchBucket.NEED_MORE -> "Missing $issueCount" to FreshnessStatus.PAST_SAFE_WINDOW
                                }
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    ExpiryBadge(label = label, status = status)
                                    if (match.usesExpiringSoonCount > 0) {
                                        ExpiryBadge(
                                            label = "Uses ${match.usesExpiringSoonCount} expiring",
                                            status = FreshnessStatus.EAT_TODAY,
                                        )
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Preview servings", style = MaterialTheme.typography.labelLarge)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    OutlinedIconButton(
                                        onClick = { viewModel.onIntent(RecipeDetailIntent.SetPreviewServings(state.previewServings - 1)) },
                                        enabled = state.previewServings > 1,
                                    ) {
                                        Text("−", style = MaterialTheme.typography.titleMedium)
                                    }
                                    Text("${state.previewServings}", style = MaterialTheme.typography.titleMedium)
                                    OutlinedIconButton(
                                        onClick = { viewModel.onIntent(RecipeDetailIntent.SetPreviewServings(state.previewServings + 1)) },
                                        enabled = state.previewServings < RecipeValidation.MAX_SERVINGS,
                                    ) {
                                        Icon(Icons.Filled.Add, contentDescription = "Increase servings")
                                    }
                                }
                            }
                            if (state.canCook) {
                                Button(
                                    onClick = {
                                        viewModel.onIntent(RecipeDetailIntent.ClearError)
                                        showCookSheet = true
                                    },
                                    enabled = !state.isBusy,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text("Cook This")
                                }
                            }
                        }
                    }
                }

                val nutrition = state.nutritionEstimate
                if (nutrition != null && nutrition.coveredIngredients > 0) {
                    item {
                        NutritionSummaryCard(estimate = nutrition)
                    }
                }

                item {
                    Text("Ingredients (${recipe.ingredients.size})", style = MaterialTheme.typography.titleMedium)
                }

                itemsIndexed(recipe.ingredients) { _, req ->
                    val linked = state.ingredientsById[req.ingredientId]
                    val scaledQty = req.quantity * state.servingMultiplier
                    val isIncompatible = match?.incompatibleIngredients?.contains(req.ingredientId) == true
                    val isMissing = !req.isOptional && (match?.missingDeficits?.containsKey(req.ingredientId) == true || isIncompatible)
                    val availText = when {
                        linked == null -> "Not in fridge"
                        linked.trackingMode == TrackingMode.LEVEL -> "Staple: ${linked.stapleLevel?.name?.lowercase() ?: "unknown"}"
                        else -> "Have ${QuantityFormatter.formatPretty(linked.cachedTotalQty, linked.baseUnit)}"
                    }
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (isMissing) Icons.Filled.Close else Icons.Filled.Check,
                                contentDescription = if (isMissing) "Missing" else "Available",
                                tint = if (isMissing) SemiThemeTokens.semantics.dangerRed else SemiThemeTokens.semantics.freshGreen,
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                val title = linked?.name ?: req.ingredientName.ifBlank { "Ingredient" }
                                Text(
                                    text = if (req.isOptional) "$title (optional)" else title,
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                Text(
                                    text = if (isIncompatible) {
                                        "Unit mismatch (${req.unit.label} vs ${linked?.baseUnit?.label ?: "?"})"
                                    } else {
                                        availText
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isMissing) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                text = "${QuantityFormatter.formatCompactNumber(scaledQty)} ${req.unit.label}",
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }

                if (state.deficitEstimates.isNotEmpty()) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text("Missing & Price Book Estimate", style = MaterialTheme.typography.titleMedium)
                                state.deficitEstimates.forEach { est ->
                                    val linked = state.ingredientsById[est.ingredientId]
                                    val baseUnit = linked?.baseUnit
                                        ?: recipe.ingredients.firstOrNull { it.ingredientId == est.ingredientId }?.unit?.baseUnit
                                    val deficitText = baseUnit?.let { QuantityFormatter.formatPretty(est.missingBaseQty, it) }
                                        ?: QuantityFormatter.formatCompactNumber(est.missingBaseQty)
                                    val pack = est.packSuggestion
                                    val packLine = if (pack != null && (pack.packCount > 1 || pack.packQty != est.missingBaseQty)) {
                                        "Buy ${pack.packCount} × ${QuantityFormatter.formatCompactNumber(pack.packQty)} ${pack.packUnit.label}"
                                    } else {
                                        null
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(est.ingredientName, style = MaterialTheme.typography.bodyMedium)
                                            Text(
                                                text = listOfNotNull(
                                                    "Need $deficitText",
                                                    packLine,
                                                    est.suggestedStoreName,
                                                ).joinToString(" • "),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        val estCost = est.estimatedCostMinor
                                        if (estCost != null) {
                                            MoneyText(Money(estCost, state.currencyCode))
                                        } else {
                                            Text("No price", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                                val totalEst = state.deficitEstimates.mapNotNull { it.estimatedCostMinor }
                                if (totalEst.isNotEmpty()) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text("Estimated total", style = MaterialTheme.typography.labelLarge)
                                        MoneyText(Money(totalEst.sum(), state.currencyCode))
                                    }
                                }
                                if (state.canEdit) {
                                    OutlinedButton(
                                        onClick = { viewModel.onIntent(RecipeDetailIntent.AddMissingToShopping) },
                                        enabled = !state.isBusy,
                                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                                    ) {
                                        Text("Add Missing to Shopping")
                                    }
                                }
                            }
                        }
                    }
                }

                if (recipe.steps.isNotEmpty()) {
                    item {
                        Text("Steps (${recipe.steps.size})", style = MaterialTheme.typography.titleMedium)
                    }
                    itemsIndexed(recipe.steps) { index, step ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(
                                    text = "${index + 1}.",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(step, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }

                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }

    val currentRecipe = state.recipe
    if (showCookSheet && currentRecipe != null) {
        CookConfirmationSheet(
            recipe = currentRecipe,
            initialServings = state.previewServings,
            ingredientsById = state.ingredientsById,
            isShortfall = state.matchResult?.bucket == RecipeMatchBucket.ALMOST_READY,
            isBusy = state.isBusy,
            errorMessage = state.errorMessage,
            onConfirm = { servings, includedOptionals ->
                viewModel.onIntent(RecipeDetailIntent.CookRecipe(servings, includedOptionals))
            },
            onDismiss = {
                viewModel.onIntent(RecipeDetailIntent.ClearError)
                showCookSheet = false
            },
        )
    }

    val cookResult = state.lastCookResult
    if (cookResult != null && currentRecipe != null) {
        SaveLeftoversSheet(
            recipeTitle = currentRecipe.title,
            cookResult = cookResult,
            currencyCode = state.currencyCode,
            today = state.today,
            isBusy = state.isBusy,
            errorMessage = state.errorMessage,
            onSaveLeftover = { title, category, zone, servings, eatByText ->
                viewModel.onIntent(
                    RecipeDetailIntent.SaveLeftover(
                        title = title,
                        foodCategory = category,
                        zone = zone,
                        servings = servings,
                        recommendedEatByText = eatByText,
                        costPerServingMinor = cookResult.costPerServingMinor,
                        nutritionPerServing = cookResult.nutritionPerServing,
                    ),
                )
            },
            onDismiss = { viewModel.onIntent(RecipeDetailIntent.DismissCookResult) },
        )
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = {
                if (!state.isBusy) {
                    viewModel.onIntent(RecipeDetailIntent.ClearError)
                    showDeleteDialog = false
                }
            },
            title = { Text("Delete recipe?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("This removes the recipe from your household catalog.")
                    state.errorMessage?.let { ErrorBanner(it) }
                }
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.onIntent(RecipeDetailIntent.DeleteRecipe) },
                    enabled = !state.isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        viewModel.onIntent(RecipeDetailIntent.ClearError)
                        showDeleteDialog = false
                    },
                    enabled = !state.isBusy,
                ) { Text("Cancel") }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CookConfirmationSheet(
    recipe: Recipe,
    initialServings: Int,
    ingredientsById: Map<IngredientId, Ingredient>,
    isShortfall: Boolean,
    isBusy: Boolean,
    errorMessage: String?,
    onConfirm: (Int, Set<IngredientId>) -> Unit,
    onDismiss: () -> Unit,
) {
    var servings by rememberSaveable(recipe.id.value) { mutableStateOf(initialServings.coerceIn(1, RecipeValidation.MAX_SERVINGS)) }
    val optionalIngredients = remember(recipe.ingredients) {
        recipe.ingredients.filter { it.isOptional }.distinctBy { it.ingredientId }
    }
    var includedOptionalCsv by rememberSaveable(recipe.id.value) { mutableStateOf("") }
    val includedOptionalIds = remember(includedOptionalCsv) {
        includedOptionalCsv.split('\n').filter { it.isNotBlank() }.map(::IngredientId).toSet()
    }
    val liveNutrition = remember(recipe, ingredientsById, servings, includedOptionalIds) {
        ComputeRecipeNutritionUseCase()(recipe, ingredientsById, servings, includedOptionalIds)
    }

    ModalBottomSheet(onDismissRequest = { if (!isBusy) onDismiss() }) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Cook ${recipe.title}", style = MaterialTheme.typography.titleLarge)
            if (isShortfall) {
                Text(
                    text = "Some ingredients are short. Available stock will be deducted via FEFO and short items will be flagged for reconciliation.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Servings cooked", style = MaterialTheme.typography.titleMedium)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedIconButton(
                        onClick = { if (servings > 1) servings-- },
                        enabled = !isBusy && servings > 1,
                    ) { Text("−") }
                    Text("$servings", style = MaterialTheme.typography.titleMedium)
                    OutlinedIconButton(
                        onClick = { if (servings < RecipeValidation.MAX_SERVINGS) servings++ },
                        enabled = !isBusy && servings < RecipeValidation.MAX_SERVINGS,
                    ) { Icon(Icons.Filled.Add, contentDescription = "Increase") }
                }
            }
            if (optionalIngredients.isNotEmpty()) {
                Text("Optional ingredients to deduct", style = MaterialTheme.typography.labelLarge)
                optionalIngredients.forEach { opt ->
                    val checked = opt.ingredientId in includedOptionalIds
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = checked,
                            enabled = !isBusy,
                            onCheckedChange = { next ->
                                val set = includedOptionalIds.map { it.value }.toMutableSet()
                                if (next) set.add(opt.ingredientId.value) else set.remove(opt.ingredientId.value)
                                includedOptionalCsv = set.joinToString("\n")
                            },
                        )
                        Text(
                            text = ingredientsById[opt.ingredientId]?.name ?: opt.ingredientName.ifBlank { "Optional item" },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
            if (liveNutrition.coveredIngredients > 0) {
                NutritionSummaryCard(estimate = liveNutrition, title = "Estimated Nutrition / Serving")
            }
            errorMessage?.let { ErrorBanner(it) }
            Button(
                onClick = { onConfirm(servings, includedOptionalIds) },
                enabled = !isBusy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (isBusy) {
                    CircularProgressIndicator(modifier = Modifier.height(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                } else {
                    Text("Confirm Cook & Deduct Stock")
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SaveLeftoversSheet(
    recipeTitle: String,
    cookResult: CookRecipeResult,
    currencyCode: String,
    today: LocalDate,
    isBusy: Boolean,
    errorMessage: String?,
    onSaveLeftover: (String, FoodCategory, StorageZone, Int, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var title by rememberSaveable {
        mutableStateOf(truncateUtf8(recipeTitle, PreparedMealValidation.MAX_TITLE_BYTES))
    }
    var zoneName by rememberSaveable { mutableStateOf(StorageZone.FRIDGE.name) }
    var categoryName by rememberSaveable { mutableStateOf(FoodCategory.GENERAL.name) }
    var leftoverServings by rememberSaveable { mutableStateOf(1.coerceAtMost(cookResult.cookedServings)) }
    val selectedZone = StorageZone.entries.firstOrNull { it.name == zoneName } ?: StorageZone.FRIDGE
    val selectedCategory = FoodCategory.entries.firstOrNull { it.name == categoryName } ?: FoodCategory.GENERAL
    var eatByText by rememberSaveable {
        mutableStateOf(FoodSafetyGuidelines.recommendedEatBy(today, selectedCategory, selectedZone).toString())
    }

    ModalBottomSheet(onDismissRequest = { if (!isBusy) onDismiss() }) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Cooked! Save Leftovers?", style = MaterialTheme.typography.titleLarge)
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Cost: ${Money(cookResult.costPerServingMinor, currencyCode).format()}/serving (${Money(cookResult.totalCostMinor, currencyCode).format()} total)",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (cookResult.reconciledIngredientNames.isNotEmpty()) {
                        Text(
                            text = "Flagged for reconciliation: ${cookResult.reconciledIngredientNames.joinToString(", ")}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Leftover label") },
                singleLine = true,
                enabled = !isBusy,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Leftover servings", style = MaterialTheme.typography.labelLarge)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedIconButton(
                        onClick = { if (leftoverServings > 1) leftoverServings-- },
                        enabled = !isBusy && leftoverServings > 1,
                    ) { Text("−") }
                    Text("$leftoverServings / ${cookResult.cookedServings}", style = MaterialTheme.typography.titleSmall)
                    OutlinedIconButton(
                        onClick = { if (leftoverServings < cookResult.cookedServings) leftoverServings++ },
                        enabled = !isBusy && leftoverServings < cookResult.cookedServings,
                    ) { Icon(Icons.Filled.Add, contentDescription = "Increase") }
                }
            }
            Text("Storage zone", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(StorageZone.FRIDGE, StorageZone.FREEZER).forEach { z ->
                    FilterChip(
                        selected = selectedZone == z,
                        onClick = {
                            zoneName = z.name
                            eatByText = FoodSafetyGuidelines.recommendedEatBy(today, selectedCategory, z).toString()
                        },
                        label = { Text(if (z == StorageZone.FREEZER) "Freezer" else "Fridge") },
                    )
                }
            }
            Text("Food category (sets safe window)", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FoodCategory.entries.forEach { c ->
                    FilterChip(
                        selected = selectedCategory == c,
                        onClick = {
                            categoryName = c.name
                            eatByText = FoodSafetyGuidelines.recommendedEatBy(today, c, selectedZone).toString()
                        },
                        label = { Text(c.displayName()) },
                    )
                }
            }
            OutlinedTextField(
                value = eatByText,
                onValueChange = { eatByText = it },
                label = { Text("Recommended eat-by (YYYY-MM-DD)") },
                singleLine = true,
                enabled = !isBusy,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = "Food safety: Cool cooked food within 2h (≤1h if >32°C) and reheat leftovers to 74°C before eating.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            errorMessage?.let { ErrorBanner(it) }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    enabled = !isBusy,
                    modifier = Modifier.weight(1f),
                ) { Text("All Eaten") }
                Button(
                    onClick = { onSaveLeftover(title, selectedCategory, selectedZone, leftoverServings, eatByText) },
                    enabled = !isBusy,
                    modifier = Modifier.weight(1f),
                ) { Text("Save Leftovers") }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

private fun FoodCategory.displayName(): String = when (this) {
    FoodCategory.GENERAL -> "General"
    FoodCategory.MEAT_POULTRY -> "Meat/Poultry"
    FoodCategory.SEAFOOD -> "Seafood"
    FoodCategory.RICE_PASTA -> "Rice/Pasta"
    FoodCategory.EGG_CREAMY_SANTAN -> "Egg/Santan"
    FoodCategory.SOUP_STEW -> "Soup/Stew"
}

private fun truncateUtf8(text: String, maxBytes: Int): String {
    if (text.encodeToByteArray().size <= maxBytes) return text
    val sb = StringBuilder()
    var bytes = 0
    for (ch in text) {
        val len = ch.toString().encodeToByteArray().size
        if (bytes + len > maxBytes) break
        sb.append(ch)
        bytes += len
    }
    return sb.toString()
}

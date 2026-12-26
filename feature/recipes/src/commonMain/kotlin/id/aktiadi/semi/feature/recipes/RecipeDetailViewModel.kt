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
import id.aktiadi.semi.core.model.truncateUtf8
import id.aktiadi.semi.core.ui.components.EmptyStateView
import id.aktiadi.semi.core.ui.components.ErrorBanner
import id.aktiadi.semi.core.ui.components.ExpiryBadge
import id.aktiadi.semi.core.ui.components.MoneyText
import id.aktiadi.semi.core.ui.components.NutritionSummaryCard
import id.aktiadi.semi.core.ui.mvi.MviViewModel
import id.aktiadi.semi.core.ui.platform.FtueController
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
                    FtueController.markMealCooked()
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
                    FtueController.markMealCooked()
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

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
import id.aktiadi.semi.core.model.RecipeGroupId
import id.aktiadi.semi.core.model.RecipeId
import id.aktiadi.semi.core.model.RecipeScope
import id.aktiadi.semi.core.model.ServingNutritionEstimate
import id.aktiadi.semi.core.model.StorageZone
import id.aktiadi.semi.core.model.Store
import id.aktiadi.semi.core.model.StoreId
import id.aktiadi.semi.core.model.TrackingMode
import id.aktiadi.semi.core.model.formatLevelStockSummary
import id.aktiadi.semi.core.model.todayLocalDate
import id.aktiadi.semi.core.model.truncateUtf8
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RecipeDetailScreen(
    recipeId: RecipeId,
    onBack: () -> Unit,
    onEdit: (RecipeId, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    isGlobal: Boolean = false,
    onForkVariant: (RecipeId, RecipeGroupId?) -> Unit = { _, _ -> },
    onOpenRecipe: (RecipeId, Boolean) -> Unit = { _, _ -> },
    viewModel: RecipeDetailViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var showDeleteDialog by rememberSaveable { mutableStateOf(false) }
    var showCookSheet by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(recipeId, isGlobal) {
        viewModel.onIntent(RecipeDetailIntent.Load(recipeId, isGlobal = isGlobal))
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
                is RecipeDetailEffect.PublishedGlobal -> onOpenRecipe(effect.recipeId, true)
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
                    val loaded = state.recipe
                    if (state.canModifyRecipe && loaded != null) {
                        IconButton(
                            onClick = { onEdit(loaded.id, loaded.scope == RecipeScope.GLOBAL) },
                            enabled = !state.isBusy,
                        ) {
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
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                ExpiryBadge(
                                    label = if (recipe.scope == RecipeScope.GLOBAL) "Global" else "Private (Household)",
                                    status = if (recipe.scope == RecipeScope.GLOBAL) FreshnessStatus.SAFE else FreshnessStatus.EAT_TODAY,
                                )
                                recipe.variantLabel?.takeIf { it.isNotBlank() }?.let { vl ->
                                    ExpiryBadge(label = vl, status = FreshnessStatus.SAFE)
                                }
                            }
                            if (state.groupVariants.size > 1) {
                                Text("Variants", style = MaterialTheme.typography.labelLarge)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    state.groupVariants.forEach { variant ->
                                        FilterChip(
                                            selected = variant.id == recipe.id,
                                            onClick = {
                                                viewModel.onIntent(RecipeDetailIntent.Load(variant.id, isGlobal = true))
                                            },
                                            label = { Text(variant.variantLabel?.ifBlank { null } ?: variant.title) },
                                        )
                                    }
                                }
                            }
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
                            if (state.canEdit) {
                                if (recipe.scope == RecipeScope.GLOBAL) {
                                    OutlinedButton(
                                        onClick = { onForkVariant(recipe.id, recipe.groupId) },
                                        enabled = !state.isBusy,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text("Fork as Variant")
                                    }
                                } else {
                                    OutlinedButton(
                                        onClick = { viewModel.onIntent(RecipeDetailIntent.PublishToGlobal()) },
                                        enabled = !state.isBusy,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text("Publish to Global")
                                    }
                                }
                            }
                        }
                    }
                }

                val nutrition = state.nutritionEstimate
                if (nutrition != null && nutrition.coveredIngredients > 0) {
                    item(contentType = "nutrition_card") {
                        NutritionSummaryCard(estimate = nutrition)
                    }
                }

                item(contentType = "section_header") {
                    Text("Ingredients (${recipe.ingredients.size})", style = MaterialTheme.typography.titleMedium)
                }

                itemsIndexed(
                    items = recipe.ingredients,
                    key = { index, req -> "${req.canonicalIngredientId?.value ?: req.ingredientId.value}-${req.form?.name.orEmpty()}-$index" },
                    contentType = { _, _ -> "recipe_ingredient" },
                ) { _, req ->
                    val linked = when {
                        req.canonicalIngredientId != null ->
                            state.ingredientsById.values.firstOrNull { it.canonicalIngredientId == req.canonicalIngredientId }
                        req.ingredientId.value.isNotBlank() -> state.ingredientsById[req.ingredientId]
                        else -> null
                    }
                    val matchKey = when {
                        linked != null -> linked.id
                        req.canonicalIngredientId != null -> IngredientId("canonical:${req.canonicalIngredientId!!.value}")
                        else -> req.ingredientId
                    }
                    val scaledQty = req.quantity * state.servingMultiplier
                    val isIncompatible = match?.incompatibleIngredients?.contains(matchKey) == true
                    val isMissing = !req.isOptional && (match?.missingDeficits?.containsKey(matchKey) == true || isIncompatible)
                    val availText = when {
                        linked == null -> "Not in fridge"
                        linked.trackingMode == TrackingMode.LEVEL ->
                            "Staple: ${formatLevelStockSummary(linked.stapleLevel, linked.cachedTotalQty, linked.baseUnit, linked.activeBatchCount)}"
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
                                val recipeName = req.ingredientName.ifBlank { "Ingredient" }
                                val title = when {
                                    linked != null && !linked.name.equals(recipeName, ignoreCase = true) && req.ingredientName.isNotBlank() ->
                                        "${linked.name} ($recipeName)"
                                    linked != null -> linked.name
                                    else -> recipeName
                                }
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
                    item(contentType = "deficit_card") {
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
                    item(contentType = "section_header") {
                        Text("Steps (${recipe.steps.size})", style = MaterialTheme.typography.titleMedium)
                    }
                    itemsIndexed(
                        items = recipe.steps,
                        key = { index, _ -> "step-$index" },
                        contentType = { _, _ -> "recipe_step" },
                    ) { index, step ->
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

                item(contentType = "spacer") { Spacer(Modifier.height(24.dp)) }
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

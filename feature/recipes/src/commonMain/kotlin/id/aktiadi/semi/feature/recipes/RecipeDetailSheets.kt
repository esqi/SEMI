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
import id.aktiadi.semi.core.ui.components.SemiDatePickerField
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CookConfirmationSheet(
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
        recipe.ingredients.filter { it.isOptional }.distinctBy { opt ->
            opt.ingredientId.takeIf { it.value.isNotBlank() }
                ?: opt.canonicalIngredientId?.let { IngredientId("canonical:${it.value}") }
                ?: opt.ingredientId
        }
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
                    val optKey = opt.canonicalIngredientId?.let { IngredientId("canonical:${it.value}") }
                        ?: opt.ingredientId
                    val linked = when {
                        opt.canonicalIngredientId != null ->
                            ingredientsById.values.firstOrNull { it.canonicalIngredientId == opt.canonicalIngredientId }
                        opt.ingredientId.value.isNotBlank() -> ingredientsById[opt.ingredientId]
                        else -> null
                    }
                    val checked = optKey in includedOptionalIds
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = checked,
                            enabled = !isBusy,
                            onCheckedChange = { next ->
                                val set = includedOptionalIds.map { it.value }.toMutableSet()
                                if (next) set.add(optKey.value) else set.remove(optKey.value)
                                includedOptionalCsv = set.joinToString("\n")
                            },
                        )
                        Text(
                            text = linked?.name ?: opt.ingredientName.ifBlank { "Optional item" },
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
internal fun SaveLeftoversSheet(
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
            SemiDatePickerField(
                value = eatByText,
                onValueChange = { eatByText = it },
                label = "Recommended eat-by",
                clearable = false,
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

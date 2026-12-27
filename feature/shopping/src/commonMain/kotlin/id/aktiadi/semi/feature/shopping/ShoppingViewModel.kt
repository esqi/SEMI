package id.aktiadi.semi.feature.shopping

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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import id.aktiadi.semi.core.domain.AnalyticsTracker
import id.aktiadi.semi.core.domain.AppResult
import id.aktiadi.semi.core.domain.BasketSummary
import id.aktiadi.semi.core.domain.ErrorReporter
import id.aktiadi.semi.core.domain.HouseholdRepository
import id.aktiadi.semi.core.domain.InventoryRepository
import id.aktiadi.semi.core.domain.NoOpAnalyticsTracker
import id.aktiadi.semi.core.domain.NoOpErrorReporter
import id.aktiadi.semi.core.domain.NoOpInventoryRepository
import id.aktiadi.semi.core.domain.NoOpPurchaseRepository
import id.aktiadi.semi.core.domain.NoOpShoppingListRepository
import id.aktiadi.semi.core.domain.PurchaseRepository
import id.aktiadi.semi.core.domain.ResolvedShoppingItem
import id.aktiadi.semi.core.domain.SessionManager
import id.aktiadi.semi.core.domain.ShoppingListPlannerUseCase
import id.aktiadi.semi.core.domain.ShoppingListRepository
import id.aktiadi.semi.core.domain.ShoppingValidation
import id.aktiadi.semi.core.domain.reportIfUnexpected
import id.aktiadi.semi.core.model.CurrencySpec
import id.aktiadi.semi.core.model.FreshnessStatus
import id.aktiadi.semi.core.model.Household
import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.Ingredient
import id.aktiadi.semi.core.model.MemberRole
import id.aktiadi.semi.core.model.Money
import id.aktiadi.semi.core.model.PackSizeCalculator
import id.aktiadi.semi.core.model.PriceMode
import id.aktiadi.semi.core.model.Purchase
import id.aktiadi.semi.core.model.PurchaseId
import id.aktiadi.semi.core.model.Quantity
import id.aktiadi.semi.core.model.QuantityFormatter
import id.aktiadi.semi.core.model.ShoppingGroupBy
import id.aktiadi.semi.core.model.ShoppingItemId
import id.aktiadi.semi.core.model.ShoppingListConfig
import id.aktiadi.semi.core.model.ShoppingListItem
import id.aktiadi.semi.core.model.ShoppingPriority
import id.aktiadi.semi.core.model.Store
import id.aktiadi.semi.core.model.UnitConverter
import id.aktiadi.semi.core.model.UnitPriceCalculator
import id.aktiadi.semi.core.model.displayLabel
import id.aktiadi.semi.core.model.formatEpochMillisDate
import id.aktiadi.semi.core.ui.components.EmptyStateView
import id.aktiadi.semi.core.ui.components.ErrorBanner
import id.aktiadi.semi.core.ui.components.ExpiryBadge
import id.aktiadi.semi.core.ui.components.MoneyText
import id.aktiadi.semi.core.ui.mvi.MviViewModel
import id.aktiadi.semi.core.ui.theme.SemiThemeTokens
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

@Serializable
data object ShoppingRoute

data class ShoppingState(
    val activeHouseholdId: HouseholdId? = null,
    val currencyCode: String = CurrencySpec.IDR.code,
    val config: ShoppingListConfig = ShoppingListConfig(),
    val resolvedItems: List<ResolvedShoppingItem> = emptyList(),
    val ingredients: List<Ingredient> = emptyList(),
    val stores: List<Store> = emptyList(),
    val basketSummary: BasketSummary = BasketSummary(0, 0, 0L, 0L, 0, 0, null, 0L),
    val fitToBudgetDeferrals: List<ResolvedShoppingItem> = emptyList(),
    val recentPurchases: List<Purchase> = emptyList(),
    val canEdit: Boolean = false,
    val isBusy: Boolean = false,
    val message: String? = null,
    val errorMessage: String? = null,
) {
    val priceMode: PriceMode get() = config.priceMode
    val groupBy: ShoppingGroupBy get() = config.groupBy
    val groupedItems: Map<String, List<ResolvedShoppingItem>>
        get() = resolvedItems.groupBy { entry ->
            when (config.groupBy) {
                ShoppingGroupBy.STORE -> entry.resolvedStoreName?.takeIf { it.isNotBlank() } ?: "Any Store"
                ShoppingGroupBy.CATEGORY -> entry.resolvedCategory
            }
        }
}

sealed interface ShoppingIntent {
    data class SetPriceMode(val mode: PriceMode) : ShoppingIntent
    data class SetGroupBy(val groupBy: ShoppingGroupBy) : ShoppingIntent
    data class UpdateBudgetCap(val rawAmountText: String) : ShoppingIntent
    data object SyncLowStock : ShoppingIntent
    data class AddManualItem(
        val ingredient: Ingredient?,
        val label: String,
        val priority: ShoppingPriority,
    ) : ShoppingIntent
    data class ToggleChecked(val itemId: ShoppingItemId, val checked: Boolean) : ShoppingIntent
    data class TogglePriority(val item: ShoppingListItem) : ShoppingIntent
    data class DeleteItem(val itemId: ShoppingItemId) : ShoppingIntent
    data object ApplyFitToBudget : ShoppingIntent
    data object ClearMessages : ShoppingIntent
}

sealed interface ShoppingEffect {
    data object ItemAdded : ShoppingEffect
    data object BudgetCapUpdated : ShoppingEffect
    data object FitToBudgetApplied : ShoppingEffect
}

@OptIn(ExperimentalCoroutinesApi::class)
class ShoppingViewModel(
    private val sessionManager: SessionManager? = null,
    private val householdRepository: HouseholdRepository? = null,
    private val purchaseRepository: PurchaseRepository = NoOpPurchaseRepository,
    private val shoppingListRepository: ShoppingListRepository = NoOpShoppingListRepository,
    private val inventoryRepository: InventoryRepository = NoOpInventoryRepository,
    private val planner: ShoppingListPlannerUseCase = ShoppingListPlannerUseCase(),
    private val analyticsTracker: AnalyticsTracker = NoOpAnalyticsTracker,
    private val errorReporter: ErrorReporter = NoOpErrorReporter,
) : MviViewModel<ShoppingState, ShoppingIntent, ShoppingEffect>(ShoppingState()) {

    init {
        if (sessionManager != null && householdRepository != null) {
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
                            flowOf(LoadedShopping())
                        } else {
                            val configFlow = shoppingListRepository.observeConfig(active.id)
                                .catch { e ->
                                    if (e is CancellationException) throw e
                                    emit(ShoppingListConfig())
                                }
                            val itemsFlow = shoppingListRepository.observeItems(active.id)
                                .catch { e ->
                                    if (e is CancellationException) throw e
                                    emit(emptyList())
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
                            val purchasesFlow = purchaseRepository.observePurchases(active.id)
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

                            val listDataFlow = combine(configFlow, itemsFlow, ingredientsFlow, storesFlow) { cfg, items, ings, stores ->
                                ListData(cfg, items, ings, stores)
                            }
                            combine(listDataFlow, purchasesFlow, canEditFlow) { listData, purchases, canEdit ->
                                LoadedShopping(
                                    householdId = active.id,
                                    currencyCode = active.currencyCode,
                                    canEdit = canEdit,
                                    config = listData.config,
                                    items = listData.items,
                                    ingredients = listData.ingredients.sortedBy { it.name.lowercase() },
                                    stores = listData.stores,
                                    purchases = purchases.take(10),
                                )
                            }
                        }
                    }
                    .collect { loaded ->
                        val ingById = loaded.ingredients.associateBy { it.id }
                        val storeById = loaded.stores.associateBy { it.id }
                        val resolved = planner.resolveItems(loaded.items, ingById, storeById, loaded.config.priceMode)
                        val basket = planner.evaluateBasket(resolved, loaded.config.budgetCapMinor)
                        val deferrals = planner.computeFitToBudgetDeferrals(resolved, loaded.config.budgetCapMinor)
                        updateState {
                            val switched = it.activeHouseholdId != null && loaded.householdId != it.activeHouseholdId
                            it.copy(
                                activeHouseholdId = loaded.householdId,
                                currencyCode = loaded.currencyCode,
                                config = loaded.config,
                                resolvedItems = resolved,
                                ingredients = loaded.ingredients,
                                stores = loaded.stores,
                                basketSummary = basket,
                                fitToBudgetDeferrals = deferrals,
                                recentPurchases = loaded.purchases,
                                canEdit = loaded.canEdit,
                                isBusy = if (switched) false else it.isBusy,
                                message = if (switched) null else it.message,
                                errorMessage = if (switched) null else it.errorMessage,
                            )
                        }
                    }
            }
        }
    }

    private data class ListData(
        val config: ShoppingListConfig,
        val items: List<ShoppingListItem>,
        val ingredients: List<Ingredient>,
        val stores: List<Store>,
    )

    private data class LoadedShopping(
        val householdId: HouseholdId? = null,
        val currencyCode: String = CurrencySpec.IDR.code,
        val canEdit: Boolean = false,
        val config: ShoppingListConfig = ShoppingListConfig(),
        val items: List<ShoppingListItem> = emptyList(),
        val ingredients: List<Ingredient> = emptyList(),
        val stores: List<Store> = emptyList(),
        val purchases: List<Purchase> = emptyList(),
    )

    override fun reduce(state: ShoppingState, intent: ShoppingIntent): ShoppingState = when (intent) {
        is ShoppingIntent.SetPriceMode -> state
        is ShoppingIntent.SetGroupBy -> state
        ShoppingIntent.ClearMessages -> state.copy(message = null, errorMessage = null)
        else -> state
    }

    override fun handleIntent(intent: ShoppingIntent) {
        when (intent) {
            is ShoppingIntent.SetPriceMode -> {
                val cur = state.value
                if (!cur.canEdit || cur.config.priceMode == intent.mode) return
                val prev = cur.config
                val next = prev.copy(priceMode = intent.mode)
                updateState { it.copy(config = next, errorMessage = null) }
                saveConfig(next, previousConfig = prev)
            }
            is ShoppingIntent.SetGroupBy -> {
                val cur = state.value
                if (!cur.canEdit || cur.config.groupBy == intent.groupBy) return
                val prev = cur.config
                val next = prev.copy(groupBy = intent.groupBy)
                updateState { it.copy(config = next, errorMessage = null) }
                saveConfig(next, previousConfig = prev)
            }
            is ShoppingIntent.UpdateBudgetCap -> updateBudgetCap(intent.rawAmountText)
            ShoppingIntent.SyncLowStock -> syncLowStock()
            is ShoppingIntent.AddManualItem -> addManualItem(intent.ingredient, intent.label, intent.priority)
            is ShoppingIntent.ToggleChecked -> toggleChecked(intent.itemId, intent.checked)
            is ShoppingIntent.TogglePriority -> togglePriority(intent.item)
            is ShoppingIntent.DeleteItem -> deleteItem(intent.itemId)
            ShoppingIntent.ApplyFitToBudget -> applyFitToBudget()
            ShoppingIntent.ClearMessages -> Unit
        }
    }

    private fun saveConfig(
        config: ShoppingListConfig,
        previousConfig: ShoppingListConfig,
        emitCapUpdated: Boolean = false,
    ) {
        val current = state.value
        val hid = current.activeHouseholdId ?: return
        if (!current.canEdit) return
        viewModelScope.launch {
            when (val res = shoppingListRepository.updateConfig(hid, config)) {
                is AppResult.Success -> {
                    if (emitCapUpdated) {
                        analyticsTracker.logEvent(
                            "shopping_budget_cap_updated",
                            mapOf("has_cap" to (config.budgetCapMinor != null).toString()),
                        )
                        updateState { it.copy(isBusy = false, errorMessage = null) }
                        emitEffect(ShoppingEffect.BudgetCapUpdated)
                    }
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "shopping_update_config")
                    updateState {
                        it.copy(
                            config = if (it.activeHouseholdId == hid) previousConfig else it.config,
                            isBusy = false,
                            errorMessage = res.error.message,
                        )
                    }
                }
            }
        }
    }

    private fun updateBudgetCap(rawAmountText: String) {
        val current = state.value
        if (!current.canEdit || current.isBusy) return
        val spec = CurrencySpec.fromCode(current.currencyCode)
        val capMinor = try {
            spec.parseMajorToMinor(rawAmountText)
        } catch (e: IllegalArgumentException) {
            updateState { it.copy(errorMessage = e.message) }
            return
        }
        ShoppingValidation.validateBudgetCap(capMinor)?.let {
            updateState { s -> s.copy(errorMessage = it.message) }
            return
        }
        val prevConfig = current.config
        val nextConfig = prevConfig.copy(budgetCapMinor = capMinor)
        updateState { it.copy(config = nextConfig, isBusy = true, errorMessage = null) }
        saveConfig(nextConfig, previousConfig = prevConfig, emitCapUpdated = true)
    }

    private fun syncLowStock() {
        val current = state.value
        val hid = current.activeHouseholdId ?: return
        if (!current.canEdit || current.isBusy) return

        val upserts = planner.buildLowStockUpserts(
            ingredients = current.ingredients,
            existingItems = current.resolvedItems.map { it.item },
            storesById = current.stores.associateBy { it.id },
            priceMode = current.config.priceMode,
        )
        if (upserts.isEmpty()) {
            updateState { it.copy(message = "All stocked items are above their low-stock thresholds.") }
            return
        }

        updateState { it.copy(isBusy = true, errorMessage = null, message = null) }
        viewModelScope.launch {
            when (val res = shoppingListRepository.upsertItems(hid, upserts)) {
                is AppResult.Success -> {
                    analyticsTracker.logEvent(
                        "shopping_low_stock_synced",
                        mapOf("count" to upserts.size.toString()),
                    )
                    updateState {
                        it.copy(
                            isBusy = false,
                            message = "Synced ${upserts.size} low-stock item(s) to your list.",
                        )
                    }
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "shopping_sync_low_stock")
                    updateState { it.copy(isBusy = false, errorMessage = res.error.message) }
                }
            }
        }
    }

    private fun addManualItem(ingredient: Ingredient?, rawLabel: String, priority: ShoppingPriority) {
        val current = state.value
        val hid = current.activeHouseholdId ?: return
        if (!current.canEdit || current.isBusy) return

        val label = (ingredient?.name ?: rawLabel).trim()
        ShoppingValidation.validateLabel(label)?.let {
            updateState { s -> s.copy(errorMessage = it.message) }
            return
        }

        val item = if (ingredient != null) {
            val existing = current.resolvedItems.firstOrNull { it.item.ingredientId == ingredient.id }?.item
            val defaultBase = ingredient.usualPackQty?.takeIf {
                it.isFinite() && it > 0.0 && UnitConverter.areCompatible(ingredient.usualPackUnit ?: ingredient.baseUnit, ingredient.baseUnit)
            }?.let {
                UnitConverter.toBase(Quantity(it, ingredient.usualPackUnit ?: ingredient.baseUnit))
            } ?: 1.0
            val pack = PackSizeCalculator.suggest(defaultBase, ingredient.usualPackQty, ingredient.usualPackUnit, ingredient.baseUnit)
            val packCount = existing?.suggestedPackCount ?: pack?.packCount ?: 1
            val packQty = existing?.suggestedPackQty ?: pack?.packQty ?: defaultBase
            val packUnit = existing?.unit ?: pack?.packUnit ?: ingredient.baseUnit
            val price = when (current.config.priceMode) {
                PriceMode.LOWEST -> ingredient.bestKnownUnitPriceMinor ?: ingredient.latestUnitPriceMinor
                PriceMode.RECENT -> ingredient.latestUnitPriceMinor ?: ingredient.bestKnownUnitPriceMinor
            }
            val estCost = if (price != null && UnitConverter.areCompatible(packUnit, ingredient.baseUnit)) {
                val totalBase = UnitConverter.toBase(Quantity(packQty * packCount, packUnit))
                UnitPriceCalculator.estimateCostMinor(totalBase, price, ingredient.baseUnit.family)
            } else {
                existing?.estCostMinor
            }
            val storeById = current.stores.associateBy { it.id }
            ShoppingListItem(
                id = existing?.id ?: ShoppingItemId(""),
                ingredientId = ingredient.id,
                label = ingredient.name,
                deficitQty = existing?.deficitQty ?: defaultBase,
                suggestedPackCount = packCount,
                suggestedPackQty = packQty,
                unit = packUnit,
                estCostMinor = estCost,
                suggestedStoreId = ingredient.bestKnownStoreId,
                suggestedStoreName = ingredient.bestKnownStoreId?.let { storeById[it]?.name },
                priority = priority,
                checked = existing?.checked ?: false,
                category = ingredient.category.displayLabel,
            )
        } else {
            ShoppingListItem(
                id = ShoppingItemId(""),
                label = label,
                priority = priority,
                checked = false,
                category = "Other",
            )
        }

        updateState { it.copy(isBusy = true, errorMessage = null) }
        viewModelScope.launch {
            when (val res = shoppingListRepository.upsertItem(hid, item)) {
                is AppResult.Success -> {
                    analyticsTracker.logEvent(
                        "shopping_item_added",
                        mapOf("linked" to (ingredient != null).toString()),
                    )
                    updateState { it.copy(isBusy = false, errorMessage = null) }
                    emitEffect(ShoppingEffect.ItemAdded)
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "shopping_add_item")
                    updateState { it.copy(isBusy = false, errorMessage = res.error.message) }
                }
            }
        }
    }

    private fun toggleChecked(itemId: ShoppingItemId, checked: Boolean) {
        val current = state.value
        val hid = current.activeHouseholdId ?: return
        if (!current.canEdit) return
        viewModelScope.launch {
            when (val res = shoppingListRepository.toggleChecked(hid, itemId, checked)) {
                is AppResult.Success -> Unit
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "shopping_toggle_checked")
                    updateState { it.copy(errorMessage = res.error.message) }
                }
            }
        }
    }

    private fun togglePriority(item: ShoppingListItem) {
        val current = state.value
        val hid = current.activeHouseholdId ?: return
        if (!current.canEdit) return
        val next = if (item.priority == ShoppingPriority.MUST_HAVE) {
            ShoppingPriority.NICE_TO_HAVE
        } else {
            ShoppingPriority.MUST_HAVE
        }
        viewModelScope.launch {
            when (val res = shoppingListRepository.updatePriority(hid, item.id, next)) {
                is AppResult.Success -> Unit
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "shopping_toggle_priority")
                    updateState { it.copy(errorMessage = res.error.message) }
                }
            }
        }
    }

    private fun deleteItem(itemId: ShoppingItemId) {
        val current = state.value
        val hid = current.activeHouseholdId ?: return
        if (!current.canEdit) return
        viewModelScope.launch {
            when (val res = shoppingListRepository.deleteItem(hid, itemId)) {
                is AppResult.Success -> Unit
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "shopping_delete_item")
                    updateState { it.copy(errorMessage = res.error.message) }
                }
            }
        }
    }

    private fun applyFitToBudget() {
        val current = state.value
        val hid = current.activeHouseholdId ?: return
        if (!current.canEdit || current.isBusy) return
        val deferrals = current.fitToBudgetDeferrals
        if (deferrals.isEmpty()) return

        updateState { it.copy(isBusy = true, errorMessage = null) }
        viewModelScope.launch {
            val ids = deferrals.map { it.item.id }
            when (val res = shoppingListRepository.uncheckItems(hid, ids)) {
                is AppResult.Success -> {
                    analyticsTracker.logEvent(
                        "shopping_fit_to_budget_applied",
                        mapOf("deferred_count" to ids.size.toString()),
                    )
                    updateState {
                        it.copy(
                            isBusy = false,
                            message = "Unchecked ${ids.size} nice-to-have item(s) to fit your cap.",
                        )
                    }
                    emitEffect(ShoppingEffect.FitToBudgetApplied)
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "shopping_fit_to_budget")
                    updateState { it.copy(isBusy = false, errorMessage = res.error.message) }
                }
            }
        }
    }
}

val shoppingModule = module {
    viewModel {
        ShoppingViewModel(
            sessionManager = get(),
            householdRepository = get(),
            purchaseRepository = get(),
            shoppingListRepository = get(),
            inventoryRepository = get(),
            planner = get(),
            analyticsTracker = get(),
            errorReporter = get(),
        )
    }
    viewModel {
        LogPurchaseViewModel(
            sessionManager = get(),
            householdRepository = get(),
            inventoryRepository = get(),
            purchaseRepository = get(),
            photoStorage = get(),
            analyticsTracker = get(),
            errorReporter = get(),
            shoppingListRepository = get(),
            canonicalIngredientRepository = get(),
        )
    }
    viewModel {
        PurchaseDetailViewModel(
            sessionManager = get(),
            householdRepository = get(),
            purchaseRepository = get(),
            analyticsTracker = get(),
            errorReporter = get(),
        )
    }
}

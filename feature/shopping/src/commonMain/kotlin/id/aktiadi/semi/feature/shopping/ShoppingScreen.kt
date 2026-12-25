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
                ShoppingGroupBy.CATEGORY -> entry.item.category?.takeIf { it.isNotBlank() } ?: "Other"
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
                category = ingredient.defaultZone.name.lowercase().replaceFirstChar(Char::uppercase),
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ShoppingScreen(
    onLogPurchase: () -> Unit = {},
    onOpenPurchase: (PurchaseId) -> Unit = {},
    onCompleteTrip: () -> Unit = onLogPurchase,
    modifier: Modifier = Modifier,
    viewModel: ShoppingViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var showAddSheet by rememberSaveable { mutableStateOf(false) }
    var showCapDialog by rememberSaveable { mutableStateOf(false) }
    var showFitDialog by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                ShoppingEffect.ItemAdded -> showAddSheet = false
                ShoppingEffect.BudgetCapUpdated -> showCapDialog = false
                ShoppingEffect.FitToBudgetApplied -> showFitDialog = false
            }
        }
    }

    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
        floatingActionButton = {
            if (state.canEdit) {
                FloatingActionButton(onClick = onLogPurchase) {
                    Icon(Icons.Filled.Add, contentDescription = "Log purchase")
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
                Text("Shopping List", style = MaterialTheme.typography.headlineSmall)
                state.message?.let { msg ->
                    Spacer(Modifier.height(6.dp))
                    ExpiryBadge(label = msg, status = FreshnessStatus.SAFE)
                }
                state.errorMessage?.takeIf { !showAddSheet && !showCapDialog && !showFitDialog }?.let {
                    Spacer(Modifier.height(6.dp))
                    ErrorBanner(it)
                }
            }

            // Live Basket Meter & Trip Budget Cap card
            item {
                val basket = state.basketSummary
                val cap = basket.budgetCapMinor
                Card(
                    modifier = Modifier.fillMaxWidth(),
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
                            Column {
                                Text("Trip Basket Estimate", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "${basket.checkedCount}/${basket.totalCount} checked • List total ${Money(basket.allEstimatedMinor, state.currencyCode).format()}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (state.canEdit) {
                                TextButton(onClick = {
                                    viewModel.onIntent(ShoppingIntent.ClearMessages)
                                    showCapDialog = true
                                }) {
                                    Text(
                                        if (cap != null) "Cap: ${Money(cap, state.currencyCode).format()}"
                                        else "Set Cap",
                                    )
                                }
                            }
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            MoneyText(Money(basket.checkedEstimatedMinor, state.currencyCode))
                            if (cap != null) {
                                Text(
                                    text = "of ${Money(cap, state.currencyCode).format()} cap",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (cap != null && cap > 0L) {
                            val ratio = basket.checkedEstimatedMinor.toFloat() / cap.toFloat()
                            val semantics = SemiThemeTokens.semantics
                            val barColor = when {
                                ratio > 1f -> semantics.dangerRed
                                ratio >= 0.8f -> semantics.warnAmber
                                else -> semantics.freshGreen
                            }
                            LinearProgressIndicator(
                                progress = { ratio.coerceIn(0f, 1f) },
                                color = barColor,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if (basket.checkedUnpricedCount > 0 || basket.allUnpricedCount > 0) {
                            val unpriced = if (basket.checkedCount > 0) basket.checkedUnpricedCount else basket.allUnpricedCount
                            if (unpriced > 0) {
                                Text(
                                    text = "Note: $unpriced unpriced item(s) excluded from estimate.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (basket.overBudgetMinor > 0L) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Over cap by ${Money(basket.overBudgetMinor, state.currencyCode).format()}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.error,
                                )
                                if (state.canEdit && state.fitToBudgetDeferrals.isNotEmpty()) {
                                    OutlinedButton(onClick = { showFitDialog = true }) {
                                        Text("Fit to Budget")
                                    }
                                }
                            }
                        }
                        if (state.canEdit && basket.checkedCount > 0) {
                            Button(
                                onClick = onCompleteTrip,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("Complete Trip (${basket.checkedCount} checked)")
                            }
                        }
                    }
                }
            }

            // Filter & Action chips
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterChip(
                        selected = state.priceMode == PriceMode.LOWEST,
                        onClick = { viewModel.onIntent(ShoppingIntent.SetPriceMode(PriceMode.LOWEST)) },
                        enabled = state.canEdit,
                        label = { Text("Lowest Price") },
                    )
                    FilterChip(
                        selected = state.priceMode == PriceMode.RECENT,
                        onClick = { viewModel.onIntent(ShoppingIntent.SetPriceMode(PriceMode.RECENT)) },
                        enabled = state.canEdit,
                        label = { Text("Most Recent") },
                    )
                    FilterChip(
                        selected = state.groupBy == ShoppingGroupBy.STORE,
                        onClick = { viewModel.onIntent(ShoppingIntent.SetGroupBy(ShoppingGroupBy.STORE)) },
                        enabled = state.canEdit,
                        label = { Text("By Store") },
                    )
                    FilterChip(
                        selected = state.groupBy == ShoppingGroupBy.CATEGORY,
                        onClick = { viewModel.onIntent(ShoppingIntent.SetGroupBy(ShoppingGroupBy.CATEGORY)) },
                        enabled = state.canEdit,
                        label = { Text("By Category") },
                    )
                }
                if (state.canEdit) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 8.dp),
                    ) {
                        OutlinedButton(
                            onClick = { viewModel.onIntent(ShoppingIntent.SyncLowStock) },
                            enabled = !state.isBusy,
                            modifier = Modifier.weight(1f),
                        ) { Text("Sync Low Stock") }
                        OutlinedButton(
                            onClick = {
                                viewModel.onIntent(ShoppingIntent.ClearMessages)
                                showAddSheet = true
                            },
                            enabled = !state.isBusy,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text(" Add Item")
                        }
                    }
                }
            }

            if (state.resolvedItems.isEmpty()) {
                item {
                    EmptyStateView(
                        title = "Your shopping list is empty",
                        subtitle = "Add missing items from recipes, tap Sync Low Stock, or add items manually.",
                    )
                }
            } else {
                state.groupedItems.forEach { (groupName, groupEntries) ->
                    item(key = "hdr-$groupName") {
                        Text(
                            text = "$groupName (${groupEntries.size})",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    items(groupEntries, key = { it.item.id.value }) { entry ->
                        ShoppingItemRow(
                            entry = entry,
                            currencyCode = state.currencyCode,
                            canEdit = state.canEdit,
                            onToggleChecked = { checked ->
                                viewModel.onIntent(ShoppingIntent.ToggleChecked(entry.item.id, checked))
                            },
                            onTogglePriority = {
                                viewModel.onIntent(ShoppingIntent.TogglePriority(entry.item))
                            },
                            onDelete = {
                                viewModel.onIntent(ShoppingIntent.DeleteItem(entry.item.id))
                            },
                        )
                    }
                }
            }

            if (state.recentPurchases.isNotEmpty()) {
                item {
                    Text(
                        text = "Recent Purchases",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                items(state.recentPurchases, key = { "pur-${it.id.value}" }) { purchase ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenPurchase(purchase.id) },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = purchase.storeName.ifBlank { "Grocery Trip" },
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                Text(
                                    text = "${formatEpochMillisDate(purchase.purchasedAtEpochMillis)} • ${purchase.lineItems.size} items",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            MoneyText(Money(purchase.totalMinor, purchase.currencyCode ?: state.currencyCode))
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(72.dp)) }
        }
    }

    if (showCapDialog) {
        val spec = CurrencySpec.fromCode(state.currencyCode)
        var capText by rememberSaveable {
            mutableStateOf(state.config.budgetCapMinor?.let { spec.formatMinorForInput(it) }.orEmpty())
        }
        AlertDialog(
            onDismissRequest = {
                if (!state.isBusy) {
                    viewModel.onIntent(ShoppingIntent.ClearMessages)
                    showCapDialog = false
                }
            },
            title = { Text("Trip Budget Cap") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = capText,
                        onValueChange = { capText = it },
                        label = { Text("Cap (${spec.symbol}, blank to clear)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        enabled = !state.isBusy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    state.errorMessage?.let { ErrorBanner(it) }
                }
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.onIntent(ShoppingIntent.UpdateBudgetCap(capText)) },
                    enabled = !state.isBusy,
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        viewModel.onIntent(ShoppingIntent.ClearMessages)
                        showCapDialog = false
                    },
                    enabled = !state.isBusy,
                ) { Text("Cancel") }
            },
        )
    }

    if (showFitDialog) {
        AlertDialog(
            onDismissRequest = { if (!state.isBusy) showFitDialog = false },
            title = { Text("Fit to Budget") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Uncheck these Nice-to-Have items to fit your trip budget cap:")
                    state.fitToBudgetDeferrals.forEach { entry ->
                        val priceStr = entry.resolvedEstCostMinor?.let { Money(it, state.currencyCode).format() } ?: "—"
                        Text("• ${entry.item.label} ($priceStr)", style = MaterialTheme.typography.bodyMedium)
                    }
                    state.errorMessage?.let { ErrorBanner(it) }
                }
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.onIntent(ShoppingIntent.ApplyFitToBudget) },
                    enabled = !state.isBusy,
                ) { Text("Uncheck Items") }
            },
            dismissButton = {
                TextButton(onClick = { showFitDialog = false }, enabled = !state.isBusy) { Text("Cancel") }
            },
        )
    }

    if (showAddSheet) {
        AddShoppingItemSheet(
            ingredients = state.ingredients,
            isBusy = state.isBusy,
            errorMessage = state.errorMessage,
            onClearError = { viewModel.onIntent(ShoppingIntent.ClearMessages) },
            onAdd = { ing, label, priority ->
                viewModel.onIntent(ShoppingIntent.AddManualItem(ing, label, priority))
            },
            onDismiss = {
                viewModel.onIntent(ShoppingIntent.ClearMessages)
                showAddSheet = false
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShoppingItemRow(
    entry: ResolvedShoppingItem,
    currencyCode: String,
    canEdit: Boolean,
    onToggleChecked: (Boolean) -> Unit,
    onTogglePriority: () -> Unit,
    onDelete: () -> Unit,
) {
    val item = entry.item
    val packQty = item.suggestedPackQty
    val unit = item.unit
    val deficit = item.deficitQty
    val subtitleParts = buildList {
        if (deficit != null && unit != null && deficit > 0.0) {
            add("Need ${QuantityFormatter.formatPretty(deficit, unit.baseUnit)}")
        }
        if (packQty != null && unit != null) {
            val count = item.suggestedPackCount ?: 1
            add("Buy $count × ${QuantityFormatter.formatCompactNumber(packQty)} ${unit.label}")
        }
        entry.resolvedStoreName?.takeIf { it.isNotBlank() }?.let { add(it) }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(
                checked = item.checked,
                onCheckedChange = onToggleChecked,
                enabled = canEdit,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(item.label, style = MaterialTheme.typography.bodyLarge)
                if (subtitleParts.isNotEmpty()) {
                    Text(
                        text = subtitleParts.joinToString(" • "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = item.priority == ShoppingPriority.MUST_HAVE,
                        onClick = onTogglePriority,
                        enabled = canEdit,
                        label = {
                            Text(
                                if (item.priority == ShoppingPriority.MUST_HAVE) "Must-Have" else "Nice-to-Have",
                                style = MaterialTheme.typography.labelSmall,
                            )
                        },
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                val est = entry.resolvedEstCostMinor
                if (est != null) {
                    MoneyText(Money(est, currencyCode))
                } else {
                    Text("No price", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (canEdit) {
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete item", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun AddShoppingItemSheet(
    ingredients: List<Ingredient>,
    isBusy: Boolean,
    errorMessage: String?,
    onClearError: () -> Unit,
    onAdd: (Ingredient?, String, ShoppingPriority) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by rememberSaveable { mutableStateOf("") }
    var priorityName by rememberSaveable { mutableStateOf(ShoppingPriority.MUST_HAVE.name) }
    val priority = ShoppingPriority.entries.firstOrNull { it.name == priorityName } ?: ShoppingPriority.MUST_HAVE

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Add Shopping Item", style = MaterialTheme.typography.titleLarge)
            errorMessage?.let { ErrorBanner(it) }
            OutlinedTextField(
                value = text,
                onValueChange = {
                    text = it
                    onClearError()
                },
                label = { Text("Item or search fridge catalog") },
                singleLine = true,
                enabled = !isBusy,
                modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = priority == ShoppingPriority.MUST_HAVE,
                    onClick = { priorityName = ShoppingPriority.MUST_HAVE.name },
                    label = { Text("Must-Have") },
                )
                FilterChip(
                    selected = priority == ShoppingPriority.NICE_TO_HAVE,
                    onClick = { priorityName = ShoppingPriority.NICE_TO_HAVE.name },
                    label = { Text("Nice-to-Have") },
                )
            }
            val matches = ingredients.filter {
                text.isBlank() || it.name.contains(text.trim(), ignoreCase = true)
            }.take(8)
            matches.forEach { ing ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !isBusy) { onAdd(ing, ing.name, priority) }
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(ing.name, style = MaterialTheme.typography.bodyLarge)
                    Text(ing.baseUnit.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                HorizontalDivider()
            }
            Button(
                onClick = { onAdd(null, text, priority) },
                enabled = !isBusy && text.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Add \"${text.trim().ifBlank { "Item" }}\"")
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

package id.aktiadi.semi.feature.inventory

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import id.aktiadi.semi.core.domain.AnalyticsTracker
import id.aktiadi.semi.core.domain.AppError
import id.aktiadi.semi.core.domain.AppResult
import id.aktiadi.semi.core.domain.BatchInput
import id.aktiadi.semi.core.domain.CanonicalIngredientRepository
import id.aktiadi.semi.core.domain.CreateCanonicalIngredientInput
import id.aktiadi.semi.core.domain.CreateIngredientInput
import id.aktiadi.semi.core.domain.ErrorReporter
import id.aktiadi.semi.core.domain.HouseholdRepository
import id.aktiadi.semi.core.domain.InventoryRepository
import id.aktiadi.semi.core.domain.InventoryValidation
import id.aktiadi.semi.core.domain.NoOpAnalyticsTracker
import id.aktiadi.semi.core.domain.NoOpCanonicalIngredientRepository
import id.aktiadi.semi.core.domain.NoOpErrorReporter
import id.aktiadi.semi.core.domain.NoOpWidgetSnapshotStore
import id.aktiadi.semi.core.domain.PhotoStorage
import id.aktiadi.semi.core.domain.PurchaseValidation
import id.aktiadi.semi.core.domain.SessionManager
import id.aktiadi.semi.core.domain.WidgetSnapshotStore
import id.aktiadi.semi.core.domain.reportIfUnexpected
import id.aktiadi.semi.core.model.CanonicalIngredient
import id.aktiadi.semi.core.model.CanonicalIngredientCatalog
import id.aktiadi.semi.core.model.CanonicalIngredientId
import id.aktiadi.semi.core.model.ExpiryEvaluator
import id.aktiadi.semi.core.model.ExpiryState
import id.aktiadi.semi.core.model.FreshnessStatus
import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.Ingredient
import id.aktiadi.semi.core.model.IngredientCategory
import id.aktiadi.semi.core.model.IngredientDuplicatePair
import id.aktiadi.semi.core.model.IngredientForm
import id.aktiadi.semi.core.model.IngredientId
import id.aktiadi.semi.core.model.IngredientMergeHelper
import id.aktiadi.semi.core.model.MemberRole
import id.aktiadi.semi.core.model.NutritionMetrics
import id.aktiadi.semi.core.model.PhotoId
import id.aktiadi.semi.core.model.PhotoOwnerType
import id.aktiadi.semi.core.model.QuantityFormatter
import id.aktiadi.semi.core.model.StapleLevel
import id.aktiadi.semi.core.model.StockEventType
import id.aktiadi.semi.core.model.StorageZone
import id.aktiadi.semi.core.model.TrackingMode
import id.aktiadi.semi.core.model.UnitType
import id.aktiadi.semi.core.model.isLowOrOut
import id.aktiadi.semi.core.model.todayLocalDate
import id.aktiadi.semi.core.ui.components.EmptyStateView
import id.aktiadi.semi.core.ui.components.ErrorBanner
import id.aktiadi.semi.core.ui.components.ExpiryBadge
import id.aktiadi.semi.core.ui.components.PhotoAttachmentRow
import id.aktiadi.semi.core.ui.mvi.MviViewModel
import id.aktiadi.semi.core.ui.platform.rememberPhotoPickerLauncher
import id.aktiadi.semi.core.ui.theme.SemiThemeTokens
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

@Serializable
data object FridgeRoute

enum class FridgeStatusFilter { PINNED, EXPIRING_SOON, LOW_OR_OUT, NEEDS_CHECK }

data class FridgeState(
    val activeHouseholdId: HouseholdId? = null,
    val ingredients: List<Ingredient> = emptyList(),
    val pinnedIngredientIds: Set<IngredientId> = emptySet(),
    val canonicalCatalog: List<CanonicalIngredient> = CanonicalIngredientCatalog.BUILT_IN_INGREDIENTS,
    val autoLinkCandidates: Map<IngredientId, Pair<CanonicalIngredientId, IngredientForm>> = emptyMap(),
    val duplicatePairs: List<IngredientDuplicatePair> = emptyList(),
    val dismissedDuplicateHint: Boolean = false,
    val searchQuery: String = "",
    val selectedZone: StorageZone? = null,
    val selectedCategory: IngredientCategory? = null,
    val statusFilter: FridgeStatusFilter? = null,
    val canEdit: Boolean = false,
    val isBusy: Boolean = false,
    val infoMessage: String? = null,
    val errorMessage: String? = null,
    val today: LocalDate = todayLocalDate(),
) {
    val autoLinkableCount: Int get() = autoLinkCandidates.size
    val visibleIngredients: List<Ingredient>
        get() {
            val query = searchQuery.trim().lowercase()
            return ingredients
                .asSequence()
                .filter { ing -> selectedZone == null || ing.defaultZone == selectedZone }
                .filter { ing -> selectedCategory == null || ing.category == selectedCategory }
                .filter { ing -> query.isEmpty() || ing.name.lowercase().contains(query) }
                .filter { ing ->
                    when (statusFilter) {
                        null -> true
                        FridgeStatusFilter.PINNED -> ing.id in pinnedIngredientIds
                        FridgeStatusFilter.EXPIRING_SOON -> ExpiryEvaluator.isExpiringOrExpired(ing.nearestExpiry, today)
                        FridgeStatusFilter.LOW_OR_OUT -> ing.isLowOrOut()
                        FridgeStatusFilter.NEEDS_CHECK -> ing.needsReconciliation
                    }
                }
                .sortedWith(
                    compareBy<Ingredient>(
                        { if (it.needsReconciliation) 0 else 1 },
                        {
                            when (ExpiryEvaluator.evaluate(it.nearestExpiry, today).state) {
                                ExpiryState.EXPIRED -> 0
                                ExpiryState.EXPIRING_SOON -> 1
                                ExpiryState.FRESH -> 2
                                ExpiryState.NO_EXPIRY -> 3
                            }
                        },
                        { it.nearestExpiry ?: LocalDate(9999, 12, 31) },
                        { if (it.isLowOrOut()) 0 else 1 },
                        { it.name.lowercase() },
                    ),
                )
                .toList()
        }
}

sealed interface FridgeIntent {
    data class SearchChanged(val query: String) : FridgeIntent
    data class SelectZone(val zone: StorageZone?) : FridgeIntent
    data class SelectCategory(val category: IngredientCategory?) : FridgeIntent
    data class ToggleStatusFilter(val filter: FridgeStatusFilter) : FridgeIntent
    data class QuickReduce(
        val ingredient: Ingredient,
        val amountBaseQty: Double? = null,
    ) : FridgeIntent
    data class CustomAdjust(
        val ingredient: Ingredient,
        val qtyText: String,
        val unit: UnitType,
        val isWaste: Boolean,
        val note: String,
    ) : FridgeIntent
    data class ClearAllStock(val ingredient: Ingredient) : FridgeIntent
    data class SetStapleLevel(val ingredient: Ingredient, val level: StapleLevel) : FridgeIntent
    data class ToggleWidgetPin(val ingredientId: IngredientId) : FridgeIntent
    data class CreateIngredient(
        val name: String,
        val defaultZone: StorageZone,
        val trackingMode: TrackingMode,
        val baseUnit: UnitType,
        val stapleLevel: StapleLevel,
        val lowStockThresholdText: String,
        val usualPackQtyText: String,
        val usualPackUnit: UnitType,
        val hasInitialBatch: Boolean,
        val initialQtyText: String,
        val initialUnit: UnitType,
        val initialExpiryText: String,
        val initialCountText: String = "1",
        val barcodePhotoBytes: ByteArray? = null,
        val expiryPhotoBytes: ByteArray? = null,
        val kcalText: String = "",
        val sugarText: String = "",
        val sodiumText: String = "",
        val fatText: String = "",
        val proteinText: String = "",
        val carbsText: String = "",
        val category: IngredientCategory = IngredientCategory.OTHER,
        val form: IngredientForm = IngredientForm.OTHER,
        val canonicalIngredientId: CanonicalIngredientId? = null,
    ) : FridgeIntent
    data object AutoLinkExistingIngredients : FridgeIntent
    data object DismissDuplicateHint : FridgeIntent
    data object ClearError : FridgeIntent
}

sealed interface FridgeEffect {
    data object IngredientCreated : FridgeEffect
    data object StockAdjusted : FridgeEffect
}

@OptIn(ExperimentalCoroutinesApi::class)
class FridgeViewModel(
    private val sessionManager: SessionManager,
    private val householdRepository: HouseholdRepository,
    private val inventoryRepository: InventoryRepository,
    private val photoStorage: PhotoStorage,
    private val analyticsTracker: AnalyticsTracker = NoOpAnalyticsTracker,
    private val errorReporter: ErrorReporter = NoOpErrorReporter,
    private val canonicalIngredientRepository: CanonicalIngredientRepository = NoOpCanonicalIngredientRepository,
    private val widgetSnapshotStore: WidgetSnapshotStore = NoOpWidgetSnapshotStore,
    private val todayProvider: () -> LocalDate = { todayLocalDate() },
) : MviViewModel<FridgeState, FridgeIntent, FridgeEffect>(FridgeState(today = todayProvider())) {

    init {
        viewModelScope.launch {
            canonicalIngredientRepository.observeCatalog()
                .catch { e ->
                    if (e is CancellationException) throw e
                    emit(CanonicalIngredientCatalog.BUILT_IN_INGREDIENTS)
                }
                .collect { catalog ->
                    updateState { current ->
                        current.copy(
                            canonicalCatalog = catalog,
                            autoLinkCandidates = computeAutoLinkCandidates(current.ingredients, catalog),
                        )
                    }
                }
        }
        viewModelScope.launch {
            combine(
                sessionManager.currentUserId,
                sessionManager.activeHouseholdId,
                widgetSnapshotStore.pinnedVersion,
            ) { uid, hid, _ -> uid to hid }
                .flatMapLatest { (uid, hid) ->
                    if (uid == null || hid == null) {
                        flowOf(Triple(null as HouseholdId?, emptyList<Ingredient>(), false))
                    } else {
                        val ingredientsFlow = inventoryRepository.observeIngredients(hid)
                            .catch { e ->
                                if (e is CancellationException) throw e
                                emit(emptyList())
                            }
                        val canEditFlow = householdRepository.observeMembers(hid)
                            .catch { e ->
                                if (e is CancellationException) throw e
                                emit(emptyList())
                            }
                            .combine(flowOf(uid)) { members, currentUid ->
                                val role = members.firstOrNull { it.userId == currentUid }?.role
                                role == MemberRole.OWNER || role == MemberRole.MEMBER
                            }
                        combine(ingredientsFlow, canEditFlow) { list, canEdit ->
                            Triple(hid, list, canEdit)
                        }
                    }
                }
                .collect { (hid, list, canEdit) ->
                    val pinned = hid?.let { widgetSnapshotStore.getPinnedIds(it) }.orEmpty()
                    updateState {
                        it.copy(
                            activeHouseholdId = hid,
                            ingredients = list,
                            pinnedIngredientIds = pinned,
                            autoLinkCandidates = computeAutoLinkCandidates(list, it.canonicalCatalog),
                            duplicatePairs = IngredientMergeHelper.findDuplicatePairs(list),
                            canEdit = canEdit,
                            today = todayProvider(),
                        )
                    }
                }
        }
    }

    private fun computeAutoLinkCandidates(
        ingredients: List<Ingredient>,
        catalog: List<CanonicalIngredient>,
    ): Map<IngredientId, Pair<CanonicalIngredientId, IngredientForm>> {
        val claimed = ingredients.mapNotNull { it.canonicalIngredientId }.toMutableSet()
        val result = linkedMapOf<IngredientId, Pair<CanonicalIngredientId, IngredientForm>>()
        for (ing in ingredients) {
            if (ing.canonicalIngredientId != null) continue
            val match = CanonicalIngredientCatalog.findBestAutoLink(
                name = ing.name,
                category = ing.category,
                form = ing.form,
                overlay = catalog,
            ) ?: continue
            if (claimed.add(match.id)) {
                result[ing.id] = match.id to match.form
            }
        }
        return result
    }

    override fun reduce(state: FridgeState, intent: FridgeIntent): FridgeState = when (intent) {
        is FridgeIntent.SearchChanged -> state.copy(searchQuery = intent.query)
        is FridgeIntent.SelectZone -> state.copy(selectedZone = intent.zone)
        is FridgeIntent.SelectCategory -> state.copy(selectedCategory = intent.category)
        is FridgeIntent.ToggleStatusFilter -> state.copy(
            statusFilter = if (state.statusFilter == intent.filter) null else intent.filter,
        )
        FridgeIntent.DismissDuplicateHint -> state.copy(dismissedDuplicateHint = true)
        FridgeIntent.ClearError -> state.copy(errorMessage = null, infoMessage = null)
        else -> state
    }

    override fun handleIntent(intent: FridgeIntent) {
        when (intent) {
            is FridgeIntent.QuickReduce -> quickReduce(intent.ingredient, intent.amountBaseQty)
            is FridgeIntent.CustomAdjust -> customAdjust(intent)
            is FridgeIntent.ClearAllStock -> clearAllStock(intent.ingredient)
            is FridgeIntent.SetStapleLevel -> setStapleLevel(intent.ingredient, intent.level)
            is FridgeIntent.ToggleWidgetPin -> toggleWidgetPin(intent.ingredientId)
            is FridgeIntent.CreateIngredient -> createIngredient(intent)
            FridgeIntent.AutoLinkExistingIngredients -> autoLinkExisting()
            else -> Unit
        }
    }

    private fun toggleWidgetPin(ingredientId: IngredientId) {
        val hid = state.value.activeHouseholdId ?: return
        val updated = widgetSnapshotStore.togglePin(hid, ingredientId)
        val pinned = ingredientId in updated
        analyticsTracker.logEvent("widget_pin_toggled", mapOf("pinned" to pinned.toString()))
        updateState { it.copy(pinnedIngredientIds = updated) }
    }

    private fun autoLinkExisting() {
        val current = state.value
        val hid = current.activeHouseholdId ?: return
        val candidates = current.autoLinkCandidates
        if (!current.canEdit || current.isBusy || candidates.isEmpty()) return
        updateState { it.copy(isBusy = true, errorMessage = null, infoMessage = null) }
        viewModelScope.launch {
            when (val res = inventoryRepository.bulkLinkCanonicalIngredients(hid, candidates)) {
                is AppResult.Success -> {
                    analyticsTracker.logEvent("ingredients_auto_linked", mapOf("count" to res.data.toString()))
                    updateState {
                        it.copy(
                            isBusy = false,
                            infoMessage = "Linked ${res.data} ingredient(s) to Global Catalog.",
                        )
                    }
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "fridge_auto_link")
                    updateState { it.copy(isBusy = false, errorMessage = res.error.message) }
                }
            }
        }
    }

    private fun quickReduce(ingredient: Ingredient, amountBaseQty: Double? = null) {
        val current = state.value
        val hid = current.activeHouseholdId ?: return
        if (!current.canEdit || ingredient.trackingMode != TrackingMode.EXACT || current.isBusy) return
        val step = amountBaseQty ?: ingredient.baseUnit.quickAdjustStepBaseQty
        if (!step.isFinite() || step <= 1e-9) return

        updateState { it.copy(isBusy = true, errorMessage = null) }
        viewModelScope.launch {
            when (
                val res = inventoryRepository.adjustStock(
                    householdId = hid,
                    ingredientId = ingredient.id,
                    batchId = null,
                    signedDeltaQty = -step,
                    unit = ingredient.baseUnit,
                    eventType = StockEventType.ADJUST,
                    note = "Quick -",
                )
            ) {
                is AppResult.Success -> {
                    analyticsTracker.logEvent(
                        "ingredient_quick_adjusted",
                        mapOf("direction" to "down", "mode" to ingredient.trackingMode.name),
                    )
                    updateState { it.copy(isBusy = false) }
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "fridge_quick_reduce")
                    updateState { it.copy(isBusy = false, errorMessage = res.error.message) }
                }
            }
        }
    }

    private fun customAdjust(intent: FridgeIntent.CustomAdjust) {
        val current = state.value
        val hid = current.activeHouseholdId ?: return
        if (!current.canEdit || current.isBusy) return

        val amount = when (val p = InventoryValidation.parseOptionalPositiveDouble(intent.qtyText, "deltaQty")) {
            is AppResult.Success -> p.data ?: 0.0
            is AppResult.Failure -> {
                updateState { s -> s.copy(errorMessage = p.error.message) }
                return
            }
        }
        InventoryValidation.validateDeltaQty(amount)?.let {
            updateState { s -> s.copy(errorMessage = it.message) }
            return
        }
        InventoryValidation.validateNote(intent.note)?.let {
            updateState { s -> s.copy(errorMessage = it.message) }
            return
        }

        val eventType = if (intent.isWaste) StockEventType.WASTE else StockEventType.ADJUST

        updateState { it.copy(isBusy = true, errorMessage = null, infoMessage = null) }
        viewModelScope.launch {
            when (
                val res = inventoryRepository.adjustStock(
                    householdId = hid,
                    ingredientId = intent.ingredient.id,
                    batchId = null,
                    signedDeltaQty = -amount,
                    unit = intent.unit,
                    eventType = eventType,
                    note = intent.note.trim().ifEmpty { null },
                )
            ) {
                is AppResult.Success -> {
                    analyticsTracker.logEvent(if (intent.isWaste) "stock_wasted" else "stock_adjusted")
                    updateState {
                        it.copy(
                            isBusy = false,
                            infoMessage = if (intent.isWaste) "Waste logged." else "Stock updated.",
                        )
                    }
                    emitEffect(FridgeEffect.StockAdjusted)
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "fridge_custom_adjust")
                    updateState { it.copy(isBusy = false, errorMessage = res.error.message) }
                }
            }
        }
    }

    private fun clearAllStock(ingredient: Ingredient) {
        val current = state.value
        val hid = current.activeHouseholdId ?: return
        if (!current.canEdit || current.isBusy) return
        updateState { it.copy(isBusy = true, errorMessage = null, infoMessage = null) }
        viewModelScope.launch {
            when (val res = inventoryRepository.clearAllStock(hid, ingredient.id)) {
                is AppResult.Success -> {
                    analyticsTracker.logEvent("stock_cleared", mapOf("mode" to ingredient.trackingMode.name))
                    updateState {
                        it.copy(
                            isBusy = false,
                            infoMessage = "Cleared all stock for ${ingredient.name}.",
                        )
                    }
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "fridge_clear_all_stock")
                    updateState { it.copy(isBusy = false, errorMessage = res.error.message) }
                }
            }
        }
    }

    private fun setStapleLevel(ingredient: Ingredient, level: StapleLevel) {
        val current = state.value
        val hid = current.activeHouseholdId ?: return
        if (!current.canEdit || ingredient.trackingMode != TrackingMode.LEVEL || current.isBusy) return

        updateState { it.copy(isBusy = true, errorMessage = null) }
        viewModelScope.launch {
            when (val res = inventoryRepository.setStapleLevel(hid, ingredient.id, level)) {
                is AppResult.Success -> {
                    val result = res.data
                    analyticsTracker.logEvent("staple_level_changed", mapOf("level" to result.appliedLevel.name))
                    val msg = if (result.openedNextBackup) {
                        val left = result.remainingBatchCount - 1
                        val tail = if (left <= 0) "last container" else "$left backup${if (left == 1) "" else "s"} left"
                        "Finished open ${ingredient.name} — opened next backup ($tail)."
                    } else {
                        null
                    }
                    updateState { it.copy(isBusy = false, infoMessage = msg) }
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "fridge_set_staple_level")
                    updateState { it.copy(isBusy = false, errorMessage = res.error.message) }
                }
            }
        }
    }

    private fun createIngredient(intent: FridgeIntent.CreateIngredient) {
        val current = state.value
        val hid = current.activeHouseholdId ?: return
        if (!current.canEdit || current.isBusy) return

        InventoryValidation.validateIngredientName(intent.name, current.ingredients.map { it.name }.toSet())?.let {
            updateState { s -> s.copy(errorMessage = it.message) }
            return
        }
        val threshold = when (val parsed = InventoryValidation.parseOptionalPositiveDouble(intent.lowStockThresholdText, "lowStockThreshold")) {
            is AppResult.Success -> parsed.data
            is AppResult.Failure -> {
                updateState { s -> s.copy(errorMessage = parsed.error.message) }
                return
            }
        }
        val packQty = when (val parsed = InventoryValidation.parseOptionalPositiveDouble(intent.usualPackQtyText, "usualPack")) {
            is AppResult.Success -> parsed.data
            is AppResult.Failure -> {
                updateState { s -> s.copy(errorMessage = parsed.error.message) }
                return
            }
        }
        val packUnit = if (packQty != null) intent.usualPackUnit else null
        InventoryValidation.validateUsualPack(packQty, packUnit, intent.baseUnit)?.let {
            updateState { s -> s.copy(errorMessage = it.message) }
            return
        }
        val nutrition = when (
            val parsed = InventoryValidation.parseOptionalNutrition(
                kcalText = intent.kcalText,
                sugarText = intent.sugarText,
                sodiumText = intent.sodiumText,
                fatText = intent.fatText,
                proteinText = intent.proteinText,
                carbsText = intent.carbsText,
            )
        ) {
            is AppResult.Success -> parsed.data
            is AppResult.Failure -> {
                updateState { s -> s.copy(errorMessage = parsed.error.message) }
                return
            }
        }

        val allowInitialBatch = intent.hasInitialBatch &&
            (intent.trackingMode == TrackingMode.EXACT || intent.stapleLevel != StapleLevel.OUT)
        val initialBatchSpec = if (allowInitialBatch) {
            val qty = when (val parsed = InventoryValidation.parseOptionalPositiveDouble(intent.initialQtyText, "qty")) {
                is AppResult.Success -> parsed.data ?: 0.0
                is AppResult.Failure -> {
                    updateState { s -> s.copy(errorMessage = parsed.error.message) }
                    return
                }
            }
            InventoryValidation.validateBatchQty(qty, allowZero = false)?.let {
                updateState { s -> s.copy(errorMessage = it.message) }
                return
            }
            InventoryValidation.validateUnitCompatible(intent.initialUnit, intent.baseUnit)?.let {
                updateState { s -> s.copy(errorMessage = it.message) }
                return
            }
            val count = intent.initialCountText.trim().ifEmpty { "1" }.toIntOrNull()
            if (count == null || count !in 1..PurchaseValidation.MAX_PACK_COUNT) {
                updateState { s ->
                    s.copy(errorMessage = "Container count must be between 1 and ${PurchaseValidation.MAX_PACK_COUNT}.")
                }
                return
            }
            val expiry = when (val parsed = InventoryValidation.parseOptionalLocalDate(intent.initialExpiryText)) {
                is AppResult.Success -> parsed.data
                is AppResult.Failure -> {
                    updateState { s -> s.copy(errorMessage = parsed.error.message) }
                    return
                }
            }
            InitialBatchSpec(qty = qty, unit = intent.initialUnit, expiry = expiry, count = count)
        } else {
            null
        }

        updateState { it.copy(isBusy = true, errorMessage = null) }
        viewModelScope.launch {
            val uploadedPhotoIds = mutableListOf<PhotoId>()
            var committed = false
            var barcodePhotoId: PhotoId? = null
            var expiryPhotoId: PhotoId? = null
            try {
                if (initialBatchSpec != null) {
                    val tempOwner = "pending_${intent.baseUnit.name.lowercase()}"
                    if (intent.barcodePhotoBytes != null) {
                        when (val up = photoStorage.savePhoto(hid, PhotoOwnerType.BATCH_BARCODE, tempOwner, "image/jpeg", intent.barcodePhotoBytes)) {
                            is AppResult.Success -> {
                                barcodePhotoId = up.data
                                uploadedPhotoIds.add(up.data)
                                analyticsTracker.logEvent("photo_attached", mapOf("kind" to "barcode"))
                            }
                            is AppResult.Failure -> {
                                errorReporter.reportIfUnexpected(up.error, "fridge_upload_barcode_photo")
                                updateState { it.copy(isBusy = false, errorMessage = up.error.message) }
                                return@launch
                            }
                        }
                    }
                    if (intent.expiryPhotoBytes != null) {
                        when (val up = photoStorage.savePhoto(hid, PhotoOwnerType.BATCH_EXPIRY, tempOwner, "image/jpeg", intent.expiryPhotoBytes)) {
                            is AppResult.Success -> {
                                expiryPhotoId = up.data
                                uploadedPhotoIds.add(up.data)
                                analyticsTracker.logEvent("photo_attached", mapOf("kind" to "expiry"))
                            }
                            is AppResult.Failure -> {
                                errorReporter.reportIfUnexpected(up.error, "fridge_upload_expiry_photo")
                                updateState { it.copy(isBusy = false, errorMessage = up.error.message) }
                                return@launch
                            }
                        }
                    }
                }

                var resolvedCanonicalId = intent.canonicalIngredientId
                var resolvedForm = intent.form
                if (resolvedCanonicalId == null && intent.name.isNotBlank()) {
                    val autoMatch = CanonicalIngredientCatalog.findBestAutoLink(
                        name = intent.name,
                        category = intent.category,
                        form = resolvedForm,
                        overlay = current.canonicalCatalog,
                    )
                    if (autoMatch != null) {
                        resolvedCanonicalId = autoMatch.id
                        if (resolvedForm == IngredientForm.OTHER) {
                            resolvedForm = autoMatch.form
                        }
                    }
                }

                // Prevent duplicate canonical links inside the same household before writing.
                resolvedCanonicalId?.let { cid ->
                    val conflict = current.ingredients.firstOrNull { it.canonicalIngredientId == cid }
                    if (conflict != null) {
                        updateState {
                            it.copy(
                                isBusy = false,
                                errorMessage = "Already linked to \"${conflict.name}\" in your fridge.",
                            )
                        }
                        return@launch
                    }
                }

                val input = CreateIngredientInput(
                    name = intent.name,
                    defaultZone = intent.defaultZone,
                    trackingMode = intent.trackingMode,
                    baseUnit = intent.baseUnit,
                    stapleLevel = if (intent.trackingMode == TrackingMode.LEVEL) intent.stapleLevel else null,
                    lowStockThreshold = threshold,
                    usualPackQty = packQty,
                    usualPackUnit = packUnit,
                    initialBatch = initialBatchSpec?.let { spec ->
                        BatchInput(
                            zone = intent.defaultZone,
                            qty = spec.qty,
                            unit = spec.unit,
                            expiryDate = spec.expiry,
                            barcodePhotoId = barcodePhotoId,
                            expiryPhotoId = expiryPhotoId,
                        )
                    },
                    initialBatchCount = initialBatchSpec?.count ?: 1,
                    nutritionPer100Unit = nutrition,
                    category = intent.category,
                    canonicalIngredientId = resolvedCanonicalId,
                    form = resolvedForm,
                )

                when (val res = inventoryRepository.createIngredient(hid, input)) {
                    is AppResult.Success -> {
                        committed = true
                        // Update global catalog only after the local write succeeds (never pollutes global catalog on failure).
                        val createdName = intent.name.trim()
                        if (createdName.isNotEmpty()) {
                            if (resolvedCanonicalId != null) {
                                val _ = canonicalIngredientRepository.appendAlias(resolvedCanonicalId, createdName)
                            } else {
                                val canonicalRes = canonicalIngredientRepository.createOrReuse(
                                    CreateCanonicalIngredientInput(
                                        canonicalName = createdName,
                                        baseConcept = CanonicalIngredientCatalog.slugifyConcept(createdName),
                                        form = resolvedForm,
                                        category = intent.category,
                                        defaultZone = intent.defaultZone,
                                        baseUnit = intent.baseUnit,
                                        nutritionPer100Unit = nutrition,
                                    ),
                                )
                                if (canonicalRes is AppResult.Success) {
                                    val linkRes = inventoryRepository.bulkLinkCanonicalIngredients(
                                        hid,
                                        mapOf(res.data.id to (canonicalRes.data.id to canonicalRes.data.form)),
                                    )
                                    if (linkRes is AppResult.Success) {
                                        resolvedCanonicalId = canonicalRes.data.id
                                    }
                                }
                            }
                        }
                        analyticsTracker.logEvent(
                            "ingredient_created",
                            mapOf(
                                "mode" to intent.trackingMode.name,
                                "zone" to intent.defaultZone.name,
                                "category" to intent.category.name,
                                "form" to resolvedForm.name,
                                "canonical_linked" to (resolvedCanonicalId != null),
                                "has_initial_batch" to (initialBatchSpec != null),
                                "has_photos" to uploadedPhotoIds.isNotEmpty(),
                            ),
                        )
                        updateState { it.copy(isBusy = false, errorMessage = null) }
                        emitEffect(FridgeEffect.IngredientCreated)
                    }
                    is AppResult.Failure -> {
                        errorReporter.reportIfUnexpected(res.error, "fridge_create_ingredient")
                        updateState { it.copy(isBusy = false, errorMessage = res.error.message) }
                    }
                }
            } finally {
                if (!committed && uploadedPhotoIds.isNotEmpty()) {
                    withContext(NonCancellable) {
                        uploadedPhotoIds.forEach {
                            val _ = photoStorage.deletePhoto(hid, it)
                        }
                    }
                }
            }
        }
    }

    private data class InitialBatchSpec(
        val qty: Double,
        val unit: UnitType,
        val expiry: LocalDate?,
        val count: Int,
    )
}

val inventoryModule = module {
    viewModel {
        FridgeViewModel(
            sessionManager = get(),
            householdRepository = get(),
            inventoryRepository = get(),
            photoStorage = get(),
            analyticsTracker = get(),
            errorReporter = get(),
            canonicalIngredientRepository = get(),
            widgetSnapshotStore = get(),
        )
    }
    viewModel {
        IngredientDetailViewModel(
            sessionManager = get(),
            householdRepository = get(),
            inventoryRepository = get(),
            photoStorage = get(),
            analyticsTracker = get(),
            errorReporter = get(),
            purchaseRepository = get(),
            canonicalIngredientRepository = get(),
            widgetSnapshotStore = get(),
        )
    }
}

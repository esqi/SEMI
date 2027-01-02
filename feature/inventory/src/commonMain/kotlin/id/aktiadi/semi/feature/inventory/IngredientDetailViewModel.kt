package id.aktiadi.semi.feature.inventory

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import id.aktiadi.semi.core.domain.AppResult
import id.aktiadi.semi.core.domain.BatchInput
import id.aktiadi.semi.core.domain.CanonicalIngredientRepository
import id.aktiadi.semi.core.domain.ErrorReporter
import id.aktiadi.semi.core.domain.HouseholdRepository
import id.aktiadi.semi.core.domain.InventoryRepository
import id.aktiadi.semi.core.domain.InventoryValidation
import id.aktiadi.semi.core.domain.NoOpAnalyticsTracker
import id.aktiadi.semi.core.domain.NoOpCanonicalIngredientRepository
import id.aktiadi.semi.core.domain.NoOpErrorReporter
import id.aktiadi.semi.core.domain.NoOpPurchaseRepository
import id.aktiadi.semi.core.domain.NoOpWidgetSnapshotStore
import id.aktiadi.semi.core.domain.PhotoStorage
import id.aktiadi.semi.core.domain.PurchaseRepository
import id.aktiadi.semi.core.domain.PurchaseValidation
import id.aktiadi.semi.core.domain.SessionManager
import id.aktiadi.semi.core.domain.UpdateIngredientInput
import id.aktiadi.semi.core.domain.WidgetSnapshotStore
import id.aktiadi.semi.core.domain.reportIfUnexpected
import id.aktiadi.semi.core.model.BatchId
import id.aktiadi.semi.core.model.CanonicalIngredient
import id.aktiadi.semi.core.model.CanonicalIngredientCatalog
import id.aktiadi.semi.core.model.CanonicalIngredientId
import id.aktiadi.semi.core.model.CurrencySpec
import id.aktiadi.semi.core.model.ExpiryEvaluator
import id.aktiadi.semi.core.model.FreshnessStatus
import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.Ingredient
import id.aktiadi.semi.core.model.IngredientCategory
import id.aktiadi.semi.core.model.IngredientForm
import id.aktiadi.semi.core.model.IngredientId
import id.aktiadi.semi.core.model.IngredientMergeHelper
import id.aktiadi.semi.core.model.MemberRole
import id.aktiadi.semi.core.model.MergeIngredientPreview
import id.aktiadi.semi.core.model.Money
import id.aktiadi.semi.core.model.PhotoId
import id.aktiadi.semi.core.model.PhotoOwnerType
import id.aktiadi.semi.core.model.PriceHistoryEntry
import id.aktiadi.semi.core.model.QuantityFormatter
import id.aktiadi.semi.core.model.StapleLevel
import id.aktiadi.semi.core.model.StockBatch
import id.aktiadi.semi.core.model.StockEventType
import id.aktiadi.semi.core.model.StorageZone
import id.aktiadi.semi.core.model.Store
import id.aktiadi.semi.core.model.StoreId
import id.aktiadi.semi.core.model.TrackingMode
import id.aktiadi.semi.core.model.UnitType
import id.aktiadi.semi.core.model.formatEpochMillisDate
import id.aktiadi.semi.core.model.todayLocalDate
import id.aktiadi.semi.core.ui.components.EmptyStateView
import id.aktiadi.semi.core.ui.components.ErrorBanner
import id.aktiadi.semi.core.ui.components.ExpiryBadge
import id.aktiadi.semi.core.ui.components.MoneyText
import id.aktiadi.semi.core.ui.components.PhotoAttachmentRow
import id.aktiadi.semi.core.ui.components.PhotoViewerDialog
import id.aktiadi.semi.core.ui.mvi.MviViewModel
import id.aktiadi.semi.core.ui.platform.rememberPhotoPickerLauncher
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
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@Serializable
data class IngredientDetailRoute(
    val ingredientId: String,
    val initialMergeTargetId: String? = null,
)

data class IngredientDetailState(
    val activeHouseholdId: HouseholdId? = null,
    val currencyCode: String = CurrencySpec.IDR.code,
    val ingredient: Ingredient? = null,
    val allIngredients: List<Ingredient> = emptyList(),
    val canonicalCatalog: List<CanonicalIngredient> = CanonicalIngredientCatalog.BUILT_IN_INGREDIENTS,
    val allIngredientNames: Set<String> = emptySet(),
    val batches: List<StockBatch> = emptyList(),
    val priceHistory: List<PriceHistoryEntry> = emptyList(),
    val storesById: Map<StoreId, Store> = emptyMap(),
    val mergePreview: MergeIngredientPreview? = null,
    val isLoadingMergePreview: Boolean = false,
    val canEdit: Boolean = false,
    val isPinnedForWidget: Boolean = false,
    val isLoading: Boolean = true,
    val isBusy: Boolean = false,
    val message: String? = null,
    val errorMessage: String? = null,
    val today: LocalDate = todayLocalDate(),
) {
    val mergeableIngredients: List<Ingredient>
        get() {
            val current = ingredient ?: return emptyList()
            return allIngredients
                .filter { IngredientMergeHelper.canMerge(current, it) }
                .sortedBy { it.name.lowercase() }
        }
}

sealed interface IngredientDetailIntent {
    data class Load(val ingredientId: IngredientId) : IngredientDetailIntent
    data class UpdateIngredient(
        val name: String,
        val defaultZone: StorageZone,
        val lowStockThresholdText: String,
        val usualPackQtyText: String,
        val usualPackUnit: UnitType,
        val kcalText: String = "",
        val sugarText: String = "",
        val sodiumText: String = "",
        val fatText: String = "",
        val proteinText: String = "",
        val carbsText: String = "",
        val category: IngredientCategory = IngredientCategory.OTHER,
        val form: IngredientForm = IngredientForm.OTHER,
        val canonicalIngredientId: CanonicalIngredientId? = null,
    ) : IngredientDetailIntent
    data class SetStapleLevel(val level: StapleLevel) : IngredientDetailIntent
    data object DeleteIngredient : IngredientDetailIntent
    data class SaveBatch(
        val editingBatch: StockBatch?,
        val zone: StorageZone,
        val qtyText: String,
        val unit: UnitType,
        val expiryText: String,
        val unitCostText: String,
        val keepBarcodePhotoId: PhotoId?,
        val keepExpiryPhotoId: PhotoId?,
        val newBarcodeBytes: ByteArray?,
        val newExpiryBytes: ByteArray?,
        val countText: String = "1",
    ) : IngredientDetailIntent
    data class SplitBatch(val batchId: BatchId, val partQuantities: List<Double>) : IngredientDetailIntent
    data class DeleteBatch(val batchId: BatchId) : IngredientDetailIntent
    data class AdjustBatch(
        val batchId: BatchId?,
        val qtyText: String,
        val unit: UnitType,
        val isIncrease: Boolean,
        val isWaste: Boolean,
        val note: String,
    ) : IngredientDetailIntent
    data class QuickReduce(val amountBaseQty: Double) : IngredientDetailIntent
    data object ClearAllStock : IngredientDetailIntent
    data class ReconcileStock(val confirmedTotalText: String) : IngredientDetailIntent
    data class PhotoViewed(val kind: String) : IngredientDetailIntent
    data class LoadMergePreview(val targetId: IngredientId, val sourceId: IngredientId) : IngredientDetailIntent
    data object ClearMergePreview : IngredientDetailIntent
    data class MergeIngredients(val targetId: IngredientId, val sourceId: IngredientId) : IngredientDetailIntent
    data object ToggleWidgetPin : IngredientDetailIntent
    data object ClearMessages : IngredientDetailIntent
}

sealed interface IngredientDetailEffect {
    data object NavigateBack : IngredientDetailEffect
    data class MergedIntoTarget(val targetId: IngredientId) : IngredientDetailEffect
    data object MergeCompletedInPlace : IngredientDetailEffect
    data object IngredientUpdated : IngredientDetailEffect
    data object BatchSaved : IngredientDetailEffect
    data object BatchSplit : IngredientDetailEffect
    data object StockAdjusted : IngredientDetailEffect
}

@OptIn(ExperimentalCoroutinesApi::class)
class IngredientDetailViewModel(
    private val sessionManager: SessionManager,
    private val householdRepository: HouseholdRepository,
    private val inventoryRepository: InventoryRepository,
    private val photoStorage: PhotoStorage,
    private val analyticsTracker: AnalyticsTracker = NoOpAnalyticsTracker,
    private val errorReporter: ErrorReporter = NoOpErrorReporter,
    private val purchaseRepository: PurchaseRepository = NoOpPurchaseRepository,
    private val canonicalIngredientRepository: CanonicalIngredientRepository = NoOpCanonicalIngredientRepository,
    private val widgetSnapshotStore: WidgetSnapshotStore = NoOpWidgetSnapshotStore,
    private val todayProvider: () -> LocalDate = { todayLocalDate() },
) : MviViewModel<IngredientDetailState, IngredientDetailIntent, IngredientDetailEffect>(
    IngredientDetailState(today = todayProvider()),
) {
    private val targetIngredientId = kotlinx.coroutines.flow.MutableStateFlow<IngredientId?>(null)
    private var mergePreviewJob: kotlinx.coroutines.Job? = null
    private var mergePreviewRequestId: Long = 0L

    init {
        viewModelScope.launch {
            canonicalIngredientRepository.observeCatalog()
                .catch { e ->
                    if (e is CancellationException) throw e
                    emit(CanonicalIngredientCatalog.BUILT_IN_INGREDIENTS)
                }
                .collect { catalog ->
                    updateState { it.copy(canonicalCatalog = catalog) }
                }
        }
        viewModelScope.launch {
            combine(
                sessionManager.currentUserId,
                sessionManager.activeHouseholdId,
                targetIngredientId,
                widgetSnapshotStore.pinnedVersion,
            ) { uid, hid, ingId, _ -> Triple(uid, hid, ingId) }
                .flatMapLatest { (uid, hid, ingId) ->
                    if (uid == null || hid == null || ingId == null) {
                        flowOf(DetailSnapshot(hid, CurrencySpec.IDR.code, null, emptyList(), emptySet(), emptyList(), emptyList(), emptyMap(), false, isLoading = true))
                    } else {
                        val ingredientsFlow = inventoryRepository.observeIngredients(hid)
                            .catch { e ->
                                if (e is CancellationException) throw e
                                emit(emptyList())
                            }
                        val batchesFlow = inventoryRepository.observeBatches(hid, ingId)
                            .catch { e ->
                                if (e is CancellationException) throw e
                                emit(emptyList())
                            }
                        val membersFlow = householdRepository.observeMembers(hid)
                            .catch { e ->
                                if (e is CancellationException) throw e
                                emit(emptyList())
                            }
                        val householdFlow = householdRepository.observeHouseholds(uid)
                            .catch { e ->
                                if (e is CancellationException) throw e
                                emit(emptyList())
                            }
                        val priceHistoryFlow = purchaseRepository.observePriceHistory(hid, ingId)
                            .catch { e ->
                                if (e is CancellationException) throw e
                                emit(emptyList())
                            }
                        val storesFlow = purchaseRepository.observeStores(hid)
                            .catch { e ->
                                if (e is CancellationException) throw e
                                emit(emptyList())
                            }
                        val baseFlow = combine(ingredientsFlow, batchesFlow, membersFlow, householdFlow) { ingredients, batches, members, homes ->
                            val ing = ingredients.firstOrNull { it.id == ingId }
                            val role = members.firstOrNull { it.userId == uid }?.role
                            val currency = homes.firstOrNull { it.id == hid }?.currencyCode ?: CurrencySpec.IDR.code
                            DetailSnapshot(
                                householdId = hid,
                                currencyCode = currency,
                                ingredient = ing,
                                allIngredients = ingredients,
                                allNames = ingredients.map { it.name }.toSet(),
                                batches = batches,
                                priceHistory = emptyList(),
                                storesById = emptyMap(),
                                canEdit = role == MemberRole.OWNER || role == MemberRole.MEMBER,
                                isLoading = false,
                            )
                        }
                        combine(baseFlow, priceHistoryFlow, storesFlow) { base, history, stores ->
                            base.copy(
                                priceHistory = history,
                                storesById = stores.associateBy { it.id },
                            )
                        }
                    }
                }
                .collect { snap ->
                    val pinned = snap.householdId != null && snap.ingredient != null &&
                        snap.ingredient.id in widgetSnapshotStore.getPinnedIds(snap.householdId)
                    updateState {
                        it.copy(
                            activeHouseholdId = snap.householdId,
                            currencyCode = snap.currencyCode,
                            ingredient = snap.ingredient,
                            allIngredients = snap.allIngredients,
                            allIngredientNames = snap.allNames,
                            batches = snap.batches,
                            priceHistory = snap.priceHistory,
                            storesById = snap.storesById,
                            canEdit = snap.canEdit,
                            isPinnedForWidget = pinned,
                            isLoading = snap.isLoading,
                            today = todayProvider(),
                        )
                    }
                }
        }
    }

    private data class DetailSnapshot(
        val householdId: HouseholdId?,
        val currencyCode: String,
        val ingredient: Ingredient?,
        val allIngredients: List<Ingredient>,
        val allNames: Set<String>,
        val batches: List<StockBatch>,
        val priceHistory: List<PriceHistoryEntry>,
        val storesById: Map<StoreId, Store>,
        val canEdit: Boolean,
        val isLoading: Boolean,
    )

    override fun reduce(state: IngredientDetailState, intent: IngredientDetailIntent): IngredientDetailState = when (intent) {
        IngredientDetailIntent.ClearMergePreview -> state.copy(mergePreview = null, isLoadingMergePreview = false)
        IngredientDetailIntent.ClearMessages -> state.copy(message = null, errorMessage = null)
        else -> state
    }

    override fun handleIntent(intent: IngredientDetailIntent) {
        when (intent) {
            is IngredientDetailIntent.Load -> targetIngredientId.value = intent.ingredientId
            is IngredientDetailIntent.UpdateIngredient -> updateIngredient(intent)
            is IngredientDetailIntent.SetStapleLevel -> setStapleLevel(intent.level)
            IngredientDetailIntent.DeleteIngredient -> deleteIngredient()
            is IngredientDetailIntent.SaveBatch -> saveBatch(intent)
            is IngredientDetailIntent.SplitBatch -> splitBatch(intent.batchId, intent.partQuantities)
            is IngredientDetailIntent.DeleteBatch -> deleteBatch(intent.batchId)
            is IngredientDetailIntent.AdjustBatch -> adjustBatch(intent)
            is IngredientDetailIntent.QuickReduce -> quickReduce(intent.amountBaseQty)
            IngredientDetailIntent.ClearAllStock -> clearAllStock()
            is IngredientDetailIntent.ReconcileStock -> reconcileStock(intent.confirmedTotalText)
            is IngredientDetailIntent.PhotoViewed -> analyticsTracker.logEvent("photo_viewed", mapOf("kind" to intent.kind))
            is IngredientDetailIntent.LoadMergePreview -> loadMergePreview(intent.targetId, intent.sourceId)
            IngredientDetailIntent.ClearMergePreview -> {
                mergePreviewRequestId++
                mergePreviewJob?.cancel()
                mergePreviewJob = null
            }
            is IngredientDetailIntent.MergeIngredients -> mergeIngredients(intent.targetId, intent.sourceId)
            IngredientDetailIntent.ToggleWidgetPin -> {
                val hid = state.value.activeHouseholdId ?: return
                val ingId = state.value.ingredient?.id ?: return
                val updated = widgetSnapshotStore.togglePin(hid, ingId)
                val pinned = ingId in updated
                analyticsTracker.logEvent("widget_pin_toggled", mapOf("pinned" to pinned.toString()))
                updateState { it.copy(isPinnedForWidget = pinned) }
            }
            IngredientDetailIntent.ClearMessages -> Unit
        }
    }

    private fun updateIngredient(intent: IngredientDetailIntent.UpdateIngredient) {
        val current = state.value
        val hid = current.activeHouseholdId ?: return
        val ing = current.ingredient ?: return
        if (!current.canEdit || current.isBusy) return

        InventoryValidation.validateIngredientName(
            intent.name,
            current.allIngredientNames,
            excludeNormalized = InventoryValidation.normalizeName(ing.name),
        )?.let {
            updateState { s -> s.copy(errorMessage = it.message) }
            return
        }
        val threshold = when (val p = InventoryValidation.parseOptionalPositiveDouble(intent.lowStockThresholdText, "lowStockThreshold")) {
            is AppResult.Success -> p.data
            is AppResult.Failure -> {
                updateState { s -> s.copy(errorMessage = p.error.message) }
                return
            }
        }
        val packQty = when (val p = InventoryValidation.parseOptionalPositiveDouble(intent.usualPackQtyText, "usualPack")) {
            is AppResult.Success -> p.data
            is AppResult.Failure -> {
                updateState { s -> s.copy(errorMessage = p.error.message) }
                return
            }
        }
        val packUnit = if (packQty != null) intent.usualPackUnit else null
        InventoryValidation.validateUsualPack(packQty, packUnit, ing.baseUnit)?.let {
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

        updateState { it.copy(isBusy = true, errorMessage = null, message = null) }
        viewModelScope.launch {
            when (
                val res = inventoryRepository.updateIngredient(
                    hid,
                    ing.id,
                    UpdateIngredientInput(
                        name = intent.name,
                        defaultZone = intent.defaultZone,
                        lowStockThreshold = threshold,
                        usualPackQty = packQty,
                        usualPackUnit = packUnit,
                        nutritionPer100Unit = nutrition,
                        category = intent.category,
                        canonicalIngredientId = intent.canonicalIngredientId,
                        form = intent.form,
                    ),
                )
            ) {
                is AppResult.Success -> {
                    if (intent.canonicalIngredientId != null && intent.name.isNotBlank()) {
                        val _ = canonicalIngredientRepository.appendAlias(intent.canonicalIngredientId, intent.name.trim())
                    }
                    updateState { it.copy(isBusy = false, message = "Ingredient updated.") }
                    emitEffect(IngredientDetailEffect.IngredientUpdated)
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "detail_update_ingredient")
                    updateState { it.copy(isBusy = false, errorMessage = res.error.message) }
                }
            }
        }
    }

    private fun setStapleLevel(level: StapleLevel) {
        val current = state.value
        val hid = current.activeHouseholdId ?: return
        val ing = current.ingredient ?: return
        if (!current.canEdit || current.isBusy) return
        updateState { it.copy(isBusy = true, errorMessage = null) }
        viewModelScope.launch {
            when (val res = inventoryRepository.setStapleLevel(hid, ing.id, level)) {
                is AppResult.Success -> {
                    val result = res.data
                    analyticsTracker.logEvent("staple_level_changed", mapOf("level" to result.appliedLevel.name))
                    val msg = if (result.openedNextBackup) {
                        val left = result.remainingBatchCount - 1
                        val tail = if (left <= 0) "last container" else "$left backup${if (left == 1) "" else "s"} left"
                        "Finished open container — opened next backup ($tail)."
                    } else {
                        null
                    }
                    updateState { it.copy(isBusy = false, message = msg) }
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "detail_set_staple_level")
                    updateState { it.copy(isBusy = false, errorMessage = res.error.message) }
                }
            }
        }
    }

    private fun deleteIngredient() {
        val current = state.value
        val hid = current.activeHouseholdId ?: return
        val ing = current.ingredient ?: return
        if (!current.canEdit || current.isBusy) return
        updateState { it.copy(isBusy = true, errorMessage = null) }
        viewModelScope.launch {
            when (val res = inventoryRepository.softDeleteIngredient(hid, ing.id)) {
                is AppResult.Success -> {
                    analyticsTracker.logEvent("ingredient_deleted")
                    updateState { it.copy(isBusy = false) }
                    emitEffect(IngredientDetailEffect.NavigateBack)
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "detail_delete_ingredient")
                    updateState { it.copy(isBusy = false, errorMessage = res.error.message) }
                }
            }
        }
    }

    private fun saveBatch(intent: IngredientDetailIntent.SaveBatch) {
        val current = state.value
        val hid = current.activeHouseholdId ?: return
        val ing = current.ingredient ?: return
        if (!current.canEdit || current.isBusy) return

        val qty = when (val p = InventoryValidation.parseOptionalPositiveDouble(intent.qtyText, "qty")) {
            is AppResult.Success -> p.data ?: -1.0
            is AppResult.Failure -> {
                updateState { s -> s.copy(errorMessage = p.error.message) }
                return
            }
        }
        InventoryValidation.validateBatchQty(qty, allowZero = intent.editingBatch != null)?.let {
            updateState { s -> s.copy(errorMessage = it.message) }
            return
        }
        val count = if (intent.editingBatch == null) {
            val parsed = intent.countText.trim().ifEmpty { "1" }.toIntOrNull()
            if (parsed == null || parsed !in 1..PurchaseValidation.MAX_PACK_COUNT) {
                updateState { s ->
                    s.copy(errorMessage = "Count must be between 1 and ${PurchaseValidation.MAX_PACK_COUNT}.")
                }
                return
            }
            parsed
        } else {
            1
        }
        InventoryValidation.validateUnitCompatible(intent.unit, ing.baseUnit)?.let {
            updateState { s -> s.copy(errorMessage = it.message) }
            return
        }
        val expiry = when (val p = InventoryValidation.parseOptionalLocalDate(intent.expiryText)) {
            is AppResult.Success -> p.data
            is AppResult.Failure -> {
                updateState { s -> s.copy(errorMessage = p.error.message) }
                return
            }
        }
        val spec = CurrencySpec.fromCode(current.currencyCode)
        val unitCostMinor = try {
            spec.parseMajorToMinor(intent.unitCostText) ?: 0L
        } catch (e: IllegalArgumentException) {
            updateState { s -> s.copy(errorMessage = e.message ?: "Invalid unit cost.") }
            return
        }

        updateState { it.copy(isBusy = true, errorMessage = null, message = null) }
        viewModelScope.launch {
            val uploadedPhotoIds = mutableListOf<PhotoId>()
            var committed = false
            var barcodeId = intent.keepBarcodePhotoId
            var expiryId = intent.keepExpiryPhotoId
            val ownerId = intent.editingBatch?.id?.value ?: ing.id.value
            try {
                if (intent.newBarcodeBytes != null) {
                    when (val up = photoStorage.savePhoto(hid, PhotoOwnerType.BATCH_BARCODE, ownerId, "image/jpeg", intent.newBarcodeBytes)) {
                        is AppResult.Success -> {
                            barcodeId = up.data
                            uploadedPhotoIds.add(up.data)
                            analyticsTracker.logEvent("photo_attached", mapOf("kind" to "barcode"))
                        }
                        is AppResult.Failure -> {
                            errorReporter.reportIfUnexpected(up.error, "detail_upload_barcode_photo")
                            updateState { it.copy(isBusy = false, errorMessage = up.error.message) }
                            return@launch
                        }
                    }
                }
                if (intent.newExpiryBytes != null) {
                    when (val up = photoStorage.savePhoto(hid, PhotoOwnerType.BATCH_EXPIRY, ownerId, "image/jpeg", intent.newExpiryBytes)) {
                        is AppResult.Success -> {
                            expiryId = up.data
                            uploadedPhotoIds.add(up.data)
                            analyticsTracker.logEvent("photo_attached", mapOf("kind" to "expiry"))
                        }
                        is AppResult.Failure -> {
                            errorReporter.reportIfUnexpected(up.error, "detail_upload_expiry_photo")
                            updateState { it.copy(isBusy = false, errorMessage = up.error.message) }
                            return@launch
                        }
                    }
                }

                val input = BatchInput(
                    zone = intent.zone,
                    qty = qty,
                    unit = intent.unit,
                    expiryDate = expiry,
                    unitCostMinor = unitCostMinor,
                    barcodePhotoId = barcodeId,
                    expiryPhotoId = expiryId,
                )

                val res = when {
                    intent.editingBatch != null -> inventoryRepository.updateBatch(hid, ing.id, intent.editingBatch.id, input)
                    count > 1 -> inventoryRepository.addBatches(hid, ing.id, input, count)
                    else -> inventoryRepository.addBatch(hid, ing.id, input)
                }

                when (res) {
                    is AppResult.Success -> {
                        committed = true
                        if (intent.editingBatch == null) {
                            analyticsTracker.logEvent("batch_added", mapOf("count" to count.toString()))
                        } else {
                            analyticsTracker.logEvent("batch_edited")
                        }
                        val okMsg = when {
                            intent.editingBatch != null -> "Batch updated."
                            count > 1 -> "Added $count containers."
                            ing.trackingMode == TrackingMode.LEVEL -> "Container added."
                            else -> "Batch added."
                        }
                        updateState { it.copy(isBusy = false, message = okMsg) }
                        emitEffect(IngredientDetailEffect.BatchSaved)
                    }
                    is AppResult.Failure -> {
                        errorReporter.reportIfUnexpected(res.error, "detail_save_batch")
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

    private fun splitBatch(batchId: BatchId, partQuantities: List<Double>) {
        val current = state.value
        val hid = current.activeHouseholdId ?: return
        val ing = current.ingredient ?: return
        if (!current.canEdit || current.isBusy) return
        updateState { it.copy(isBusy = true, errorMessage = null, message = null) }
        viewModelScope.launch {
            when (val res = inventoryRepository.splitBatch(hid, ing.id, batchId, partQuantities)) {
                is AppResult.Success -> {
                    analyticsTracker.logEvent("batch_split", mapOf("parts" to partQuantities.size.toString()))
                    updateState { it.copy(isBusy = false, message = "Split into ${partQuantities.size} containers.") }
                    emitEffect(IngredientDetailEffect.BatchSplit)
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "detail_split_batch")
                    updateState { it.copy(isBusy = false, errorMessage = res.error.message) }
                }
            }
        }
    }

    private fun deleteBatch(batchId: BatchId) {
        val current = state.value
        val hid = current.activeHouseholdId ?: return
        val ing = current.ingredient ?: return
        if (!current.canEdit || current.isBusy) return
        updateState { it.copy(isBusy = true, errorMessage = null) }
        viewModelScope.launch {
            when (val res = inventoryRepository.deleteBatch(hid, ing.id, batchId)) {
                is AppResult.Success -> {
                    analyticsTracker.logEvent("batch_deleted")
                    updateState { it.copy(isBusy = false, message = "Batch deleted.") }
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "detail_delete_batch")
                    updateState { it.copy(isBusy = false, errorMessage = res.error.message) }
                }
            }
        }
    }

    private fun adjustBatch(intent: IngredientDetailIntent.AdjustBatch) {
        val current = state.value
        val hid = current.activeHouseholdId ?: return
        val ing = current.ingredient ?: return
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

        val signedDelta = if (intent.isIncrease && !intent.isWaste) amount else -amount
        val eventType = if (intent.isWaste) StockEventType.WASTE else StockEventType.ADJUST

        updateState { it.copy(isBusy = true, errorMessage = null, message = null) }
        viewModelScope.launch {
            when (
                val res = inventoryRepository.adjustStock(
                    householdId = hid,
                    ingredientId = ing.id,
                    batchId = intent.batchId,
                    signedDeltaQty = signedDelta,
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
                            message = if (intent.isWaste) "Waste logged." else "Stock updated.",
                        )
                    }
                    emitEffect(IngredientDetailEffect.StockAdjusted)
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "detail_adjust_stock")
                    updateState { it.copy(isBusy = false, errorMessage = res.error.message) }
                }
            }
        }
    }

    private fun quickReduce(amountBaseQty: Double) {
        val current = state.value
        val hid = current.activeHouseholdId ?: return
        val ing = current.ingredient ?: return
        if (!current.canEdit || current.isBusy || !amountBaseQty.isFinite() || amountBaseQty <= 1e-9) return
        updateState { it.copy(isBusy = true, errorMessage = null, message = null) }
        viewModelScope.launch {
            when (
                val res = inventoryRepository.adjustStock(
                    householdId = hid,
                    ingredientId = ing.id,
                    batchId = null,
                    signedDeltaQty = -amountBaseQty,
                    unit = ing.baseUnit,
                    eventType = StockEventType.ADJUST,
                    note = "Quick -",
                )
            ) {
                is AppResult.Success -> {
                    analyticsTracker.logEvent(
                        "ingredient_quick_adjusted",
                        mapOf("direction" to "down", "mode" to ing.trackingMode.name),
                    )
                    updateState {
                        it.copy(
                            isBusy = false,
                            message = "Reduced ${QuantityFormatter.formatPretty(amountBaseQty, ing.baseUnit)}.",
                        )
                    }
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "detail_quick_reduce")
                    updateState { it.copy(isBusy = false, errorMessage = res.error.message) }
                }
            }
        }
    }

    private fun clearAllStock() {
        val current = state.value
        val hid = current.activeHouseholdId ?: return
        val ing = current.ingredient ?: return
        if (!current.canEdit || current.isBusy) return
        updateState { it.copy(isBusy = true, errorMessage = null, message = null) }
        viewModelScope.launch {
            when (val res = inventoryRepository.clearAllStock(hid, ing.id)) {
                is AppResult.Success -> {
                    analyticsTracker.logEvent("stock_cleared", mapOf("mode" to ing.trackingMode.name))
                    updateState { it.copy(isBusy = false, message = "Cleared all stock.") }
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "detail_clear_all_stock")
                    updateState { it.copy(isBusy = false, errorMessage = res.error.message) }
                }
            }
        }
    }

    private fun reconcileStock(confirmedText: String) {
        val current = state.value
        val hid = current.activeHouseholdId ?: return
        val ing = current.ingredient ?: return
        if (!current.canEdit || current.isBusy) return
        val confirmed = when (val p = InventoryValidation.parseOptionalPositiveDouble(confirmedText, "qty")) {
            is AppResult.Success -> p.data ?: -1.0
            is AppResult.Failure -> {
                updateState { s -> s.copy(errorMessage = p.error.message) }
                return
            }
        }
        InventoryValidation.validateBatchQty(confirmed, allowZero = true)?.let {
            updateState { s -> s.copy(errorMessage = it.message) }
            return
        }
        updateState { it.copy(isBusy = true, errorMessage = null) }
        viewModelScope.launch {
            when (val res = inventoryRepository.reconcileStock(hid, ing.id, confirmed)) {
                is AppResult.Success -> {
                    analyticsTracker.logEvent("stock_reconciled")
                    updateState { it.copy(isBusy = false, message = "Stock reconciled.") }
                    emitEffect(IngredientDetailEffect.StockAdjusted)
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "detail_reconcile_stock")
                    updateState { it.copy(isBusy = false, errorMessage = res.error.message) }
                }
            }
        }
    }

    private fun loadMergePreview(targetId: IngredientId, sourceId: IngredientId) {
        val hid = state.value.activeHouseholdId ?: return
        val requestId = ++mergePreviewRequestId
        mergePreviewJob?.cancel()
        updateState { it.copy(isLoadingMergePreview = true, mergePreview = null, errorMessage = null) }
        mergePreviewJob = viewModelScope.launch {
            val res = inventoryRepository.previewMergeIngredients(hid, targetId, sourceId)
            if (requestId != mergePreviewRequestId) return@launch
            when (res) {
                is AppResult.Success -> {
                    updateState { it.copy(isLoadingMergePreview = false, mergePreview = res.data) }
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "detail_merge_preview")
                    updateState { it.copy(isLoadingMergePreview = false, errorMessage = res.error.message) }
                }
            }
        }
    }

    private fun mergeIngredients(targetId: IngredientId, sourceId: IngredientId) {
        val current = state.value
        val hid = current.activeHouseholdId ?: return
        val currentIngId = current.ingredient?.id ?: return
        if (!current.canEdit || current.isBusy) return
        mergePreviewRequestId++
        mergePreviewJob?.cancel()
        mergePreviewJob = null
        val preview = current.mergePreview
        val targetName = preview?.target?.name ?: current.allIngredients.firstOrNull { it.id == targetId }?.name.orEmpty()
        val modeChanged = preview?.trackingModeChanged ?: false
        updateState { it.copy(isBusy = true, errorMessage = null, message = null) }
        viewModelScope.launch {
            when (val res = inventoryRepository.mergeIngredients(hid, targetId, sourceId)) {
                is AppResult.Success -> {
                    val merged = res.data
                    val pinned = widgetSnapshotStore.getPinnedIds(hid)
                    if (sourceId in pinned) {
                        val _ = widgetSnapshotStore.togglePin(hid, sourceId)
                        if (targetId !in pinned) {
                            val _ = widgetSnapshotStore.togglePin(hid, targetId)
                        }
                    }
                    analyticsTracker.logEvent(
                        "ingredient_merged",
                        mapOf(
                            "mode_changed" to modeChanged.toString(),
                            "batch_count" to merged.movedBatches.toString(),
                            "recipe_count" to merged.updatedRecipes.toString(),
                            "purchase_count" to merged.updatedPurchases.toString(),
                            "price_history_count" to merged.movedPriceHistory.toString(),
                            "shopping_count" to merged.mergedShoppingItems.toString(),
                        ),
                    )
                    updateState {
                        it.copy(
                            isBusy = false,
                            mergePreview = null,
                            isLoadingMergePreview = false,
                            message = if (targetName.isNotBlank()) "Merged into $targetName." else "Ingredients merged.",
                        )
                    }
                    if (targetId != currentIngId) {
                        emitEffect(IngredientDetailEffect.MergedIntoTarget(targetId))
                    } else {
                        emitEffect(IngredientDetailEffect.MergeCompletedInPlace)
                    }
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "detail_merge_ingredients")
                    updateState { it.copy(isBusy = false, errorMessage = res.error.message) }
                }
            }
        }
    }
}

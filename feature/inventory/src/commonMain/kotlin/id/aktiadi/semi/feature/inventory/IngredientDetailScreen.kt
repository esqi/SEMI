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
import id.aktiadi.semi.core.domain.ErrorReporter
import id.aktiadi.semi.core.domain.HouseholdRepository
import id.aktiadi.semi.core.domain.InventoryRepository
import id.aktiadi.semi.core.domain.InventoryValidation
import id.aktiadi.semi.core.domain.NoOpAnalyticsTracker
import id.aktiadi.semi.core.domain.NoOpErrorReporter
import id.aktiadi.semi.core.domain.NoOpPurchaseRepository
import id.aktiadi.semi.core.domain.PhotoStorage
import id.aktiadi.semi.core.domain.PurchaseRepository
import id.aktiadi.semi.core.domain.SessionManager
import id.aktiadi.semi.core.domain.UpdateIngredientInput
import id.aktiadi.semi.core.domain.reportIfUnexpected
import id.aktiadi.semi.core.model.BatchId
import id.aktiadi.semi.core.model.CurrencySpec
import id.aktiadi.semi.core.model.ExpiryEvaluator
import id.aktiadi.semi.core.model.FreshnessStatus
import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.Ingredient
import id.aktiadi.semi.core.model.IngredientId
import id.aktiadi.semi.core.model.MemberRole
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
data class IngredientDetailRoute(val ingredientId: String)

data class IngredientDetailState(
    val activeHouseholdId: HouseholdId? = null,
    val currencyCode: String = CurrencySpec.IDR.code,
    val ingredient: Ingredient? = null,
    val allIngredientNames: Set<String> = emptySet(),
    val batches: List<StockBatch> = emptyList(),
    val priceHistory: List<PriceHistoryEntry> = emptyList(),
    val storesById: Map<StoreId, Store> = emptyMap(),
    val canEdit: Boolean = false,
    val isLoading: Boolean = true,
    val isBusy: Boolean = false,
    val message: String? = null,
    val errorMessage: String? = null,
    val today: LocalDate = todayLocalDate(),
)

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
    ) : IngredientDetailIntent
    data class DeleteBatch(val batchId: BatchId) : IngredientDetailIntent
    data class AdjustBatch(
        val batchId: BatchId?,
        val qtyText: String,
        val unit: UnitType,
        val isIncrease: Boolean,
        val isWaste: Boolean,
        val note: String,
    ) : IngredientDetailIntent
    data class ReconcileStock(val confirmedTotalText: String) : IngredientDetailIntent
    data class PhotoViewed(val kind: String) : IngredientDetailIntent
    data object ClearMessages : IngredientDetailIntent
}

sealed interface IngredientDetailEffect {
    data object NavigateBack : IngredientDetailEffect
    data object IngredientUpdated : IngredientDetailEffect
    data object BatchSaved : IngredientDetailEffect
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
    private val todayProvider: () -> LocalDate = { todayLocalDate() },
) : MviViewModel<IngredientDetailState, IngredientDetailIntent, IngredientDetailEffect>(
    IngredientDetailState(today = todayProvider()),
) {
    private val targetIngredientId = kotlinx.coroutines.flow.MutableStateFlow<IngredientId?>(null)

    init {
        viewModelScope.launch {
            combine(
                sessionManager.currentUserId,
                sessionManager.activeHouseholdId,
                targetIngredientId,
            ) { uid, hid, ingId -> Triple(uid, hid, ingId) }
                .flatMapLatest { (uid, hid, ingId) ->
                    if (uid == null || hid == null || ingId == null) {
                        flowOf(DetailSnapshot(hid, CurrencySpec.IDR.code, null, emptySet(), emptyList(), emptyList(), emptyMap(), false, isLoading = true))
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
                    updateState {
                        it.copy(
                            activeHouseholdId = snap.householdId,
                            currencyCode = snap.currencyCode,
                            ingredient = snap.ingredient,
                            allIngredientNames = snap.allNames,
                            batches = snap.batches,
                            priceHistory = snap.priceHistory,
                            storesById = snap.storesById,
                            canEdit = snap.canEdit,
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
        val allNames: Set<String>,
        val batches: List<StockBatch>,
        val priceHistory: List<PriceHistoryEntry>,
        val storesById: Map<StoreId, Store>,
        val canEdit: Boolean,
        val isLoading: Boolean,
    )

    override fun reduce(state: IngredientDetailState, intent: IngredientDetailIntent): IngredientDetailState = when (intent) {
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
            is IngredientDetailIntent.DeleteBatch -> deleteBatch(intent.batchId)
            is IngredientDetailIntent.AdjustBatch -> adjustBatch(intent)
            is IngredientDetailIntent.ReconcileStock -> reconcileStock(intent.confirmedTotalText)
            is IngredientDetailIntent.PhotoViewed -> analyticsTracker.logEvent("photo_viewed", mapOf("kind" to intent.kind))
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
            val parsed = parseOptionalNutrition(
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
                    UpdateIngredientInput(intent.name, intent.defaultZone, threshold, packQty, packUnit, nutrition),
                )
            ) {
                is AppResult.Success -> {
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
                    analyticsTracker.logEvent("staple_level_changed", mapOf("level" to level.name))
                    updateState { it.copy(isBusy = false) }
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

                val res = if (intent.editingBatch == null) {
                    inventoryRepository.addBatch(hid, ing.id, input)
                } else {
                    inventoryRepository.updateBatch(hid, ing.id, intent.editingBatch.id, input)
                }

                when (res) {
                    is AppResult.Success -> {
                        committed = true
                        analyticsTracker.logEvent(if (intent.editingBatch == null) "batch_added" else "batch_edited")
                        updateState { it.copy(isBusy = false, message = if (intent.editingBatch == null) "Batch added." else "Batch updated.") }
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
                        uploadedPhotoIds.forEach { photoStorage.deletePhoto(hid, it) }
                    }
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
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun IngredientDetailScreen(
    ingredientId: IngredientId,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: IngredientDetailViewModel = koinViewModel(),
    photoStorage: PhotoStorage = koinInject(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val ingredient = state.ingredient

    var showEditIngredient by remember { mutableStateOf(false) }
    var showDeleteIngredient by remember { mutableStateOf(false) }
    var showBatchSheet by rememberSaveable { mutableStateOf(false) }
    var editingBatchId by rememberSaveable { mutableStateOf<String?>(null) }
    val editingBatch = editingBatchId?.let { id -> state.batches.firstOrNull { it.id.value == id } }
    var deleteBatchTarget by remember { mutableStateOf<StockBatch?>(null) }
    var adjustTarget by remember { mutableStateOf<Pair<StockBatch?, Boolean>?>(null) } // batch to isWaste
    var showReconcileDialog by remember { mutableStateOf(false) }
    var viewingPhoto by remember { mutableStateOf<Pair<String, PhotoId>?>(null) }

    LaunchedEffect(ingredientId) {
        viewModel.onIntent(IngredientDetailIntent.Load(ingredientId))
    }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                IngredientDetailEffect.NavigateBack -> onBack()
                IngredientDetailEffect.IngredientUpdated -> showEditIngredient = false
                IngredientDetailEffect.BatchSaved -> {
                    showBatchSheet = false
                    editingBatchId = null
                }
                IngredientDetailEffect.StockAdjusted -> {
                    adjustTarget = null
                    showReconcileDialog = false
                }
            }
        }
    }

    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
        topBar = {
            TopAppBar(
                title = { Text(ingredient?.name ?: "Ingredient") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (state.canEdit && ingredient != null) {
                        IconButton(onClick = { showEditIngredient = true }, enabled = !state.isBusy) {
                            Icon(Icons.Filled.Edit, contentDescription = "Edit ingredient")
                        }
                        IconButton(onClick = { showDeleteIngredient = true }, enabled = !state.isBusy) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete ingredient")
                        }
                    }
                },
                windowInsets = TopAppBarDefaults.windowInsets.union(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal),
                ),
            )
        },
        floatingActionButton = {
            if (state.canEdit && ingredient?.trackingMode == TrackingMode.EXACT) {
                FloatingActionButton(
                    onClick = {
                        editingBatchId = null
                        viewModel.onIntent(IngredientDetailIntent.ClearMessages)
                        showBatchSheet = true
                    },
                ) {
                    Icon(Icons.Filled.Add, contentDescription = "Add batch")
                }
            }
        },
    ) { innerPadding ->
        if (state.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }
        if (ingredient == null) {
            EmptyStateView(
                title = "Ingredient not found",
                subtitle = "This item may have been deleted or belongs to another home.",
                modifier = Modifier.padding(innerPadding),
            )
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                state.message?.let {
                    Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
                }
                state.errorMessage?.takeIf { !showBatchSheet && !showEditIngredient && adjustTarget == null && !showReconcileDialog }?.let {
                    ErrorBanner(it)
                }
            }

            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Default zone: ${ingredient.defaultZone.displayLabel()}", style = MaterialTheme.typography.bodyMedium)
                        if (ingredient.trackingMode == TrackingMode.EXACT) {
                            Text(
                                text = "Total: ${QuantityFormatter.formatPretty(ingredient.cachedTotalQty, ingredient.baseUnit)}",
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            ingredient.lowStockThreshold?.let { threshold ->
                                Text(
                                    text = "Low alert at ${QuantityFormatter.formatPretty(threshold, ingredient.baseUnit)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (ingredient.usualPackQty != null && ingredient.usualPackUnit != null) {
                                Text(
                                    text = "Usual pack: ${QuantityFormatter.formatCompactNumber(ingredient.usualPackQty!!)} ${ingredient.usualPackUnit!!.label}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                StapleLevel.entries.forEach { lvl ->
                                    FilterChip(
                                        selected = ingredient.stapleLevel == lvl,
                                        onClick = { if (state.canEdit) viewModel.onIntent(IngredientDetailIntent.SetStapleLevel(lvl)) },
                                        enabled = state.canEdit && !state.isBusy,
                                        label = { Text(lvl.name.lowercase().replaceFirstChar(Char::uppercase)) },
                                    )
                                }
                            }
                        }
                        val n = ingredient.nutritionPer100Unit
                        if (n != null && n.hasAnyMetric) {
                            val parts = listOfNotNull(
                                n.kcal?.let { "${QuantityFormatter.formatCompactNumber(it)} kcal" },
                                n.sugarGrams?.let { "Sugar ${QuantityFormatter.formatCompactNumber(it)}g" },
                                n.sodiumMg?.let { "Sodium ${QuantityFormatter.formatCompactNumber(it)}mg" },
                                n.fatGrams?.let { "Fat ${QuantityFormatter.formatCompactNumber(it)}g" },
                                n.proteinGrams?.let { "Protein ${QuantityFormatter.formatCompactNumber(it)}g" },
                                n.carbsGrams?.let { "Carbs ${QuantityFormatter.formatCompactNumber(it)}g" },
                            )
                            Text(
                                text = "Per 100 ${ingredient.baseUnit.label}: ${parts.joinToString(" • ")}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            if (ingredient.needsReconciliation) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Needs Stock Check", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Recent offline deductions exceeded recorded stock. Confirm the actual amount remaining.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            if (state.canEdit) {
                                Button(onClick = { showReconcileDialog = true }) {
                                    Text("Confirm Actual Stock")
                                }
                            }
                        }
                    }
                }
            }

            if (ingredient.trackingMode == TrackingMode.EXACT) {
                item {
                    Text(
                        text = "Batches (${state.batches.size}) — Earliest Expiry First",
                        style = MaterialTheme.typography.titleMedium,
                    )
                }

                if (state.batches.isEmpty()) {
                    item {
                        EmptyStateView(
                            title = "No active batches",
                            subtitle = "Tap + to add stock with an optional expiry date and barcode/expiry photos.",
                        )
                    }
                } else {
                    items(state.batches, key = { it.id.value }) { batch ->
                        BatchCard(
                            batch = batch,
                            currencyCode = state.currencyCode,
                            today = state.today,
                            canEdit = state.canEdit,
                            isBusy = state.isBusy,
                            onEdit = {
                                editingBatchId = batch.id.value
                                viewModel.onIntent(IngredientDetailIntent.ClearMessages)
                                showBatchSheet = true
                            },
                            onAdjust = {
                                viewModel.onIntent(IngredientDetailIntent.ClearMessages)
                                adjustTarget = batch to false
                            },
                            onWaste = {
                                viewModel.onIntent(IngredientDetailIntent.ClearMessages)
                                adjustTarget = batch to true
                            },
                            onDelete = { deleteBatchTarget = batch },
                            onViewPhoto = { title, photoId, kind ->
                                viewModel.onIntent(IngredientDetailIntent.PhotoViewed(kind))
                                viewingPhoto = title to photoId
                            },
                        )
                    }
                }
            }
            item {
                if (ingredient.bestKnownUnitPriceMinor != null || ingredient.latestUnitPriceMinor != null || state.priceHistory.isNotEmpty()) {
                    PriceBookCard(
                        ingredient = ingredient,
                        currencyCode = state.currencyCode,
                        priceHistory = state.priceHistory,
                        storesById = state.storesById,
                    )
                }
            }
            item { Spacer(Modifier.height(72.dp)) }
        }
    }

    if (showDeleteIngredient && ingredient != null) {
        AlertDialog(
            onDismissRequest = { showDeleteIngredient = false },
            title = { Text("Delete ${ingredient.name}?") },
            text = { Text("This hides the ingredient from your catalog and cleans up attached batch photos.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteIngredient = false
                        viewModel.onIntent(IngredientDetailIntent.DeleteIngredient)
                    },
                ) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteIngredient = false }) { Text("Cancel") }
            },
        )
    }

    if (showEditIngredient && ingredient != null) {
        EditIngredientDialog(
            ingredient = ingredient,
            isBusy = state.isBusy,
            errorMessage = state.errorMessage,
            onDismiss = { if (!state.isBusy) showEditIngredient = false },
            onSave = { viewModel.onIntent(it) },
        )
    }

    deleteBatchTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteBatchTarget = null },
            title = { Text("Delete this batch?") },
            text = {
                Text("This removes ${QuantityFormatter.formatPretty(target.remainingQty, target.unit)} and deletes any attached photos.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val id = target.id
                        deleteBatchTarget = null
                        viewModel.onIntent(IngredientDetailIntent.DeleteBatch(id))
                    },
                ) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleteBatchTarget = null }) { Text("Cancel") }
            },
        )
    }

    if (showBatchSheet && ingredient != null) {
        BatchEditorSheet(
            baseUnit = ingredient.baseUnit,
            defaultZone = ingredient.defaultZone,
            currencyCode = state.currencyCode,
            editing = editingBatch,
            isBusy = state.isBusy,
            errorMessage = state.errorMessage,
            onDismiss = {
                if (!state.isBusy) {
                    showBatchSheet = false
                    editingBatchId = null
                }
            },
            onViewPhoto = { title, photoId, kind ->
                viewModel.onIntent(IngredientDetailIntent.PhotoViewed(kind))
                viewingPhoto = title to photoId
            },
            onSave = { viewModel.onIntent(it) },
        )
    }

    adjustTarget?.let { (batch, isWaste) ->
        if (ingredient != null) {
            AdjustOrWasteDialog(
                baseUnit = ingredient.baseUnit,
                isWaste = isWaste,
                isBusy = state.isBusy,
                errorMessage = state.errorMessage,
                onDismiss = { if (!state.isBusy) adjustTarget = null },
                onConfirm = { qtyText, unit, isIncrease, note ->
                    viewModel.onIntent(
                        IngredientDetailIntent.AdjustBatch(batch?.id, qtyText, unit, isIncrease, isWaste, note),
                    )
                },
            )
        }
    }

    if (showReconcileDialog && ingredient != null) {
        var confirmedText by remember { mutableStateOf(QuantityFormatter.formatCompactNumber(ingredient.cachedTotalQty)) }
        AlertDialog(
            onDismissRequest = { if (!state.isBusy) showReconcileDialog = false },
            title = { Text("Confirm actual stock") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = confirmedText,
                        onValueChange = { confirmedText = it },
                        label = { Text("Total remaining (${ingredient.baseUnit.label})") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    state.errorMessage?.let { ErrorBanner(it) }
                }
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.onIntent(IngredientDetailIntent.ReconcileStock(confirmedText)) },
                    enabled = !state.isBusy,
                ) { Text("Confirm") }
            },
            dismissButton = {
                TextButton(onClick = { showReconcileDialog = false }, enabled = !state.isBusy) { Text("Cancel") }
            },
        )
    }

    viewingPhoto?.let { (title, photoId) ->
        state.activeHouseholdId?.let { hid ->
            PhotoViewerDialog(
                title = title,
                householdId = hid,
                photoId = photoId,
                photoStorage = photoStorage,
                onDismiss = { viewingPhoto = null },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BatchCard(
    batch: StockBatch,
    currencyCode: String,
    today: LocalDate,
    canEdit: Boolean,
    isBusy: Boolean,
    onEdit: () -> Unit,
    onAdjust: () -> Unit,
    onWaste: () -> Unit,
    onDelete: () -> Unit,
    onViewPhoto: (String, PhotoId, String) -> Unit,
) {
    val expiry = ExpiryEvaluator.evaluate(batch.expiryDate, today)
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = QuantityFormatter.formatPretty(batch.remainingQty, batch.unit),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = batch.zone.displayLabel(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (batch.unitCostMinor > 0L) {
                    MoneyText(Money(batch.unitCostMinor, currencyCode))
                }
            }

            expiry.badgeStatus?.let { badgeStatus ->
                ExpiryBadge(
                    label = "${expiry.label} (${batch.expiryDate})",
                    status = badgeStatus,
                )
            }

            if (batch.barcodePhotoId != null || batch.expiryPhotoId != null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    batch.barcodePhotoId?.let { id ->
                        OutlinedButton(onClick = { onViewPhoto("Barcode Photo", id, "barcode") }) {
                            Text("View Barcode")
                        }
                    }
                    batch.expiryPhotoId?.let { id ->
                        OutlinedButton(onClick = { onViewPhoto("Expiry Label Photo", id, "expiry") }) {
                            Text("View Expiry")
                        }
                    }
                }
            }

            if (canEdit) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = onAdjust, enabled = !isBusy) { Text("Adjust") }
                    TextButton(onClick = onWaste, enabled = !isBusy) { Text("Log Waste") }
                    TextButton(onClick = onEdit, enabled = !isBusy) { Text("Edit") }
                    TextButton(onClick = onDelete, enabled = !isBusy) {
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditIngredientDialog(
    ingredient: Ingredient,
    isBusy: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onSave: (IngredientDetailIntent.UpdateIngredient) -> Unit,
) {
    var name by remember { mutableStateOf(ingredient.name) }
    var zone by remember { mutableStateOf(ingredient.defaultZone) }
    var lowStockText by remember { mutableStateOf(ingredient.lowStockThreshold?.let { QuantityFormatter.formatCompactNumber(it) }.orEmpty()) }
    var packQtyText by remember { mutableStateOf(ingredient.usualPackQty?.let { QuantityFormatter.formatCompactNumber(it) }.orEmpty()) }
    var packUnit by remember { mutableStateOf(ingredient.usualPackUnit ?: ingredient.baseUnit) }
    val initN = ingredient.nutritionPer100Unit
    var kcalText by rememberSaveable(ingredient.id.value) { mutableStateOf(initN?.kcal?.let { QuantityFormatter.formatCompactNumber(it) }.orEmpty()) }
    var sugarText by rememberSaveable(ingredient.id.value) { mutableStateOf(initN?.sugarGrams?.let { QuantityFormatter.formatCompactNumber(it) }.orEmpty()) }
    var sodiumText by rememberSaveable(ingredient.id.value) { mutableStateOf(initN?.sodiumMg?.let { QuantityFormatter.formatCompactNumber(it) }.orEmpty()) }
    var fatText by rememberSaveable(ingredient.id.value) { mutableStateOf(initN?.fatGrams?.let { QuantityFormatter.formatCompactNumber(it) }.orEmpty()) }
    var proteinText by rememberSaveable(ingredient.id.value) { mutableStateOf(initN?.proteinGrams?.let { QuantityFormatter.formatCompactNumber(it) }.orEmpty()) }
    var carbsText by rememberSaveable(ingredient.id.value) { mutableStateOf(initN?.carbsGrams?.let { QuantityFormatter.formatCompactNumber(it) }.orEmpty()) }
    var showNutrition by rememberSaveable(ingredient.id.value) { mutableStateOf(initN?.hasAnyMetric == true) }
    val compatibleUnits = remember(ingredient.baseUnit) {
        UnitType.entries.filter { it.family == ingredient.baseUnit.family }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Ingredient") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    singleLine = true,
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StorageZone.entries.forEach { z ->
                        FilterChip(selected = zone == z, onClick = { zone = z }, label = { Text(z.displayLabel()) }, enabled = !isBusy)
                    }
                }
                if (ingredient.trackingMode == TrackingMode.EXACT) {
                    OutlinedTextField(
                        value = lowStockText,
                        onValueChange = { lowStockText = it },
                        label = { Text("Low-stock alert (${ingredient.baseUnit.label}, opt.)") },
                        singleLine = true,
                        enabled = !isBusy,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = packQtyText,
                        onValueChange = { packQtyText = it },
                        label = { Text("Usual pack qty (opt.)") },
                        singleLine = true,
                        enabled = !isBusy,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (packQtyText.isNotBlank()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            compatibleUnits.forEach { u ->
                                FilterChip(selected = packUnit == u, onClick = { packUnit = u }, label = { Text(u.label) }, enabled = !isBusy)
                            }
                        }
                    }
                }
                OptionalNutritionFields(
                    baseUnit = ingredient.baseUnit,
                    expanded = showNutrition,
                    onToggleExpanded = { showNutrition = !showNutrition },
                    kcalText = kcalText,
                    onKcalChange = { kcalText = it },
                    sugarText = sugarText,
                    onSugarChange = { sugarText = it },
                    sodiumText = sodiumText,
                    onSodiumChange = { sodiumText = it },
                    fatText = fatText,
                    onFatChange = { fatText = it },
                    proteinText = proteinText,
                    onProteinChange = { proteinText = it },
                    carbsText = carbsText,
                    onCarbsChange = { carbsText = it },
                    enabled = !isBusy,
                )
                errorMessage?.let { ErrorBanner(it) }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        IngredientDetailIntent.UpdateIngredient(
                            name = name,
                            defaultZone = zone,
                            lowStockThresholdText = lowStockText,
                            usualPackQtyText = packQtyText,
                            usualPackUnit = packUnit,
                            kcalText = kcalText,
                            sugarText = sugarText,
                            sodiumText = sodiumText,
                            fatText = fatText,
                            proteinText = proteinText,
                            carbsText = carbsText,
                        ),
                    )
                },
                enabled = !isBusy,
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isBusy) { Text("Cancel") }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun BatchEditorSheet(
    baseUnit: UnitType,
    defaultZone: StorageZone,
    currencyCode: String,
    editing: StockBatch?,
    isBusy: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onViewPhoto: (String, PhotoId, String) -> Unit,
    onSave: (IngredientDetailIntent.SaveBatch) -> Unit,
) {
    val spec = CurrencySpec.fromCode(currencyCode)
    var zone by remember(editing) { mutableStateOf(editing?.zone ?: defaultZone) }
    var qtyText by remember(editing) { mutableStateOf(editing?.remainingQty?.let { QuantityFormatter.formatCompactNumber(it) }.orEmpty()) }
    var unit by remember(editing) { mutableStateOf(editing?.unit ?: baseUnit) }
    var expiryText by remember(editing) { mutableStateOf(editing?.expiryDate?.toString().orEmpty()) }
    var costText by remember(editing) { mutableStateOf(editing?.unitCostMinor?.takeIf { it > 0L }?.let { spec.formatMinorForInput(it) }.orEmpty()) }
    var keepBarcodeId by remember(editing) { mutableStateOf(editing?.barcodePhotoId) }
    var keepExpiryId by remember(editing) { mutableStateOf(editing?.expiryPhotoId) }
    var newBarcodeBytes by remember(editing) { mutableStateOf<ByteArray?>(null) }
    var newExpiryBytes by remember(editing) { mutableStateOf<ByteArray?>(null) }
    var activePhotoTarget by rememberSaveable { mutableStateOf("barcode") }
    var localPhotoError by remember { mutableStateOf<String?>(null) }

    val compatibleUnits = remember(baseUnit) {
        UnitType.entries.filter { it.family == baseUnit.family }
    }
    val photoLauncher = rememberPhotoPickerLauncher(
        onPhotoSelected = { bytes ->
            localPhotoError = null
            if (activePhotoTarget == "barcode") newBarcodeBytes = bytes else newExpiryBytes = bytes
        },
        onError = { msg -> localPhotoError = msg },
    )

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(if (editing == null) "Add Batch" else "Edit Batch", style = MaterialTheme.typography.titleLarge)

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StorageZone.entries.forEach { z ->
                    FilterChip(selected = zone == z, onClick = { zone = z }, label = { Text(z.displayLabel()) }, enabled = !isBusy)
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = qtyText,
                    onValueChange = { qtyText = it },
                    label = { Text("Quantity") },
                    singleLine = true,
                    enabled = !isBusy,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = expiryText,
                    onValueChange = { expiryText = it },
                    label = { Text("Expiry YYYY-MM-DD") },
                    singleLine = true,
                    enabled = !isBusy,
                    modifier = Modifier.weight(1.3f),
                )
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                compatibleUnits.forEach { u ->
                    FilterChip(selected = unit == u, onClick = { unit = u }, label = { Text(u.label) }, enabled = !isBusy)
                }
            }

            OutlinedTextField(
                value = costText,
                onValueChange = { costText = it },
                label = { Text("Unit cost (${spec.symbol}, opt.)") },
                singleLine = true,
                enabled = !isBusy,
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (spec.minorDigits == 0) KeyboardType.Number else KeyboardType.Decimal,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            PhotoAttachmentRow(
                label = "Barcode photo (optional)",
                hasPhoto = newBarcodeBytes != null || keepBarcodeId != null,
                isBusy = isBusy,
                canEdit = true,
                onTakePhoto = {
                    activePhotoTarget = "barcode"
                    photoLauncher.launchCamera()
                },
                onPickGallery = {
                    activePhotoTarget = "barcode"
                    photoLauncher.launchGallery()
                },
                onViewPhoto = keepBarcodeId?.takeIf { newBarcodeBytes == null }?.let { id ->
                    { onViewPhoto("Barcode Photo", id, "barcode") }
                },
                onRemovePhoto = {
                    newBarcodeBytes = null
                    keepBarcodeId = null
                },
            )
            PhotoAttachmentRow(
                label = "Expiry label photo (optional)",
                hasPhoto = newExpiryBytes != null || keepExpiryId != null,
                isBusy = isBusy,
                canEdit = true,
                onTakePhoto = {
                    activePhotoTarget = "expiry"
                    photoLauncher.launchCamera()
                },
                onPickGallery = {
                    activePhotoTarget = "expiry"
                    photoLauncher.launchGallery()
                },
                onViewPhoto = keepExpiryId?.takeIf { newExpiryBytes == null }?.let { id ->
                    { onViewPhoto("Expiry Label Photo", id, "expiry") }
                },
                onRemovePhoto = {
                    newExpiryBytes = null
                    keepExpiryId = null
                },
            )

            (localPhotoError ?: errorMessage)?.let { ErrorBanner(it) }

            Button(
                onClick = {
                    onSave(
                        IngredientDetailIntent.SaveBatch(
                            editingBatch = editing,
                            zone = zone,
                            qtyText = qtyText,
                            unit = unit,
                            expiryText = expiryText,
                            unitCostText = costText,
                            keepBarcodePhotoId = keepBarcodeId,
                            keepExpiryPhotoId = keepExpiryId,
                            newBarcodeBytes = newBarcodeBytes,
                            newExpiryBytes = newExpiryBytes,
                        ),
                    )
                },
                enabled = !isBusy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (isBusy) "Saving..." else "Save Batch")
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AdjustOrWasteDialog(
    baseUnit: UnitType,
    isWaste: Boolean,
    isBusy: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onConfirm: (qtyText: String, unit: UnitType, isIncrease: Boolean, note: String) -> Unit,
) {
    var qtyText by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf(baseUnit) }
    var isIncrease by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    val compatibleUnits = remember(baseUnit) { UnitType.entries.filter { it.family == baseUnit.family } }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isWaste) "Log Waste" else "Adjust Stock") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!isWaste) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = !isIncrease, onClick = { isIncrease = false }, label = { Text("Remove (-)") }, enabled = !isBusy)
                        FilterChip(selected = isIncrease, onClick = { isIncrease = true }, label = { Text("Add (+)") }, enabled = !isBusy)
                    }
                }
                OutlinedTextField(
                    value = qtyText,
                    onValueChange = { qtyText = it },
                    label = { Text("Amount") },
                    singleLine = true,
                    enabled = !isBusy,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    compatibleUnits.forEach { u ->
                        FilterChip(selected = unit == u, onClick = { unit = u }, label = { Text(u.label) }, enabled = !isBusy)
                    }
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(if (isWaste) "Reason (e.g. Expired, optional)" else "Note (optional)") },
                    singleLine = true,
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth(),
                )
                errorMessage?.let { ErrorBanner(it) }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(qtyText, unit, isIncrease, note) },
                enabled = !isBusy,
            ) { Text(if (isWaste) "Log Waste" else "Apply") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isBusy) { Text("Cancel") }
        },
    )
}

@Composable
private fun PriceBookCard(
    ingredient: Ingredient,
    currencyCode: String,
    priceHistory: List<PriceHistoryEntry>,
    storesById: Map<StoreId, Store>,
) {
    val refLabel = ingredient.baseUnit.pricingReferenceUnit.label
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Price Book", style = MaterialTheme.typography.titleMedium)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Best Known",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val bestPrice = ingredient.bestKnownUnitPriceMinor
                    if (bestPrice != null) {
                        Text(
                            text = "${Money(bestPrice, currencyCode).format()} / $refLabel",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        val storeName = ingredient.bestKnownStoreId?.let { storesById[it]?.name }
                        if (!storeName.isNullOrBlank()) {
                            Text(
                                text = storeName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        Text("—", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "Latest",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val latestPrice = ingredient.latestUnitPriceMinor
                    if (latestPrice != null) {
                        Text(
                            text = "${Money(latestPrice, currencyCode).format()} / $refLabel",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        ingredient.lastPurchasedAtEpochMillis?.let { ts ->
                            Text(
                                text = formatEpochMillisDate(ts),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        Text("—", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            if (priceHistory.isNotEmpty()) {
                Text(
                    text = "Recent History",
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(top = 4.dp),
                )
                priceHistory.take(5).forEach { entry ->
                    val storeName = entry.storeId?.let { storesById[it]?.name } ?: "Store"
                    val entryPackQty = entry.packQty
                    val entryUnit = entry.unit
                    val packInfo = if (entryPackQty != null && entryUnit != null) {
                        " • ${QuantityFormatter.formatCompactNumber(entryPackQty)} ${entryUnit.label}"
                    } else {
                        ""
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${formatEpochMillisDate(entry.purchasedAtEpochMillis)} • $storeName$packInfo",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "${Money(entry.unitPriceMinor, currencyCode).format()} / $refLabel",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTime::class)
private fun formatEpochMillisDate(epochMillis: Long): String =
    Instant.fromEpochMilliseconds(epochMillis)
        .toLocalDateTime(TimeZone.currentSystemDefault())
        .date
        .toString()

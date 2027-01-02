package id.aktiadi.semi.feature.shopping

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import id.aktiadi.semi.core.domain.AnalyticsTracker
import id.aktiadi.semi.core.domain.AppResult
import id.aktiadi.semi.core.domain.CanonicalIngredientRepository
import id.aktiadi.semi.core.domain.CreateCanonicalIngredientInput
import id.aktiadi.semi.core.domain.CreateIngredientInput
import id.aktiadi.semi.core.domain.CreateStoreInput
import id.aktiadi.semi.core.domain.ErrorReporter
import id.aktiadi.semi.core.domain.HouseholdRepository
import id.aktiadi.semi.core.domain.InventoryRepository
import id.aktiadi.semi.core.domain.InventoryValidation
import id.aktiadi.semi.core.domain.LogPurchaseInput
import id.aktiadi.semi.core.domain.LogPurchaseLineInput
import id.aktiadi.semi.core.domain.NoOpAnalyticsTracker
import id.aktiadi.semi.core.domain.NoOpCanonicalIngredientRepository
import id.aktiadi.semi.core.domain.NoOpErrorReporter
import id.aktiadi.semi.core.domain.NoOpShoppingListRepository
import id.aktiadi.semi.core.domain.PhotoStorage
import id.aktiadi.semi.core.domain.PurchaseRepository
import id.aktiadi.semi.core.domain.PurchaseValidation
import id.aktiadi.semi.core.domain.SessionManager
import id.aktiadi.semi.core.domain.ShoppingListPlannerUseCase
import id.aktiadi.semi.core.domain.ShoppingListRepository
import id.aktiadi.semi.core.domain.reportIfUnexpected
import id.aktiadi.semi.core.model.CanonicalIngredient
import id.aktiadi.semi.core.model.CanonicalIngredientCatalog
import id.aktiadi.semi.core.model.CanonicalIngredientId
import id.aktiadi.semi.core.model.CurrencySpec
import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.Ingredient
import id.aktiadi.semi.core.model.IngredientCategory
import id.aktiadi.semi.core.model.IngredientForm
import id.aktiadi.semi.core.model.IngredientId
import id.aktiadi.semi.core.model.MemberRole
import id.aktiadi.semi.core.model.Money
import id.aktiadi.semi.core.model.PhotoId
import id.aktiadi.semi.core.model.PhotoOwnerType
import id.aktiadi.semi.core.model.PurchaseId
import id.aktiadi.semi.core.model.PurchaseTaxAllocation
import id.aktiadi.semi.core.model.PurchaseTaxCalculator
import id.aktiadi.semi.core.model.PurchaseTaxMode
import id.aktiadi.semi.core.model.Quantity
import id.aktiadi.semi.core.model.QuantityFormatter
import id.aktiadi.semi.core.model.ShoppingItemId
import id.aktiadi.semi.core.model.ShoppingListConfig
import id.aktiadi.semi.core.model.StapleLevel
import id.aktiadi.semi.core.model.StorageZone
import id.aktiadi.semi.core.model.Store
import id.aktiadi.semi.core.model.StoreId
import id.aktiadi.semi.core.model.TaxAllocationLineInput
import id.aktiadi.semi.core.model.TrackingMode
import id.aktiadi.semi.core.model.UnitConverter
import id.aktiadi.semi.core.model.UnitPriceCalculator
import id.aktiadi.semi.core.model.UnitType
import id.aktiadi.semi.core.model.formatEpochMillisDate
import id.aktiadi.semi.core.model.todayLocalDate
import id.aktiadi.semi.core.ui.components.ErrorBanner
import id.aktiadi.semi.core.ui.components.MoneyText
import id.aktiadi.semi.core.ui.mvi.MviViewModel
import id.aktiadi.semi.core.ui.platform.rememberPhotoPickerLauncher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import org.koin.compose.viewmodel.koinViewModel
import kotlin.random.Random
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@Serializable
data class LogPurchaseRoute(
    val fromShoppingTrip: Boolean = false,
    val editPurchaseId: String? = null,
)

data class DraftReceiptPhoto(
    val localId: Int,
    val bytes: ByteArray,
)

data class DraftLinePhotos(
    val barcodeBytes: ByteArray? = null,
    val expiryBytes: ByteArray? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DraftLinePhotos) return false
        val sameBarcode = if (barcodeBytes == null || other.barcodeBytes == null) {
            barcodeBytes == null && other.barcodeBytes == null
        } else {
            barcodeBytes.contentEquals(other.barcodeBytes)
        }
        val sameExpiry = if (expiryBytes == null || other.expiryBytes == null) {
            expiryBytes == null && other.expiryBytes == null
        } else {
            expiryBytes.contentEquals(other.expiryBytes)
        }
        return sameBarcode && sameExpiry
    }

    override fun hashCode(): Int {
        var result = barcodeBytes?.contentHashCode() ?: 0
        result = 31 * result + (expiryBytes?.contentHashCode() ?: 0)
        return result
    }
}

data class TaxCalculationPreview(
    val allocation: PurchaseTaxAllocation,
    val inputError: String? = null,
)

data class LogPurchaseState(
    val activeHouseholdId: HouseholdId? = null,
    val currencyCode: String = CurrencySpec.IDR.code,
    val canEdit: Boolean = false,
    val stores: List<Store> = emptyList(),
    val ingredients: List<Ingredient> = emptyList(),
    val canonicalCatalog: List<CanonicalIngredient> = CanonicalIngredientCatalog.BUILT_IN_INGREDIENTS,
    val selectedStore: Store? = null,
    val customStoreName: String = "",
    val purchaseDateText: String = todayLocalDate().toString(),
    val draftLines: List<LogPurchaseLineInput> = emptyList(),
    val draftLinePhotos: List<DraftLinePhotos> = emptyList(),
    val draftPhotos: List<DraftReceiptPhoto> = emptyList(),
    val existingReceiptPhotoIds: List<PhotoId> = emptyList(),
    val editingPurchaseId: PurchaseId? = null,
    val isLoadingPurchase: Boolean = false,
    val editLoadFailed: Boolean = false,
    val syncLinkedBatches: Boolean = false,
    val taxMode: PurchaseTaxMode = PurchaseTaxMode.NONE,
    val taxInputText: String = "",
    val completedShoppingItemIds: List<ShoppingItemId> = emptyList(),
    val isBusy: Boolean = false,
    val infoMessage: String? = null,
    val errorMessage: String? = null,
) {
    val taxCalculation: TaxCalculationPreview
        get() = computeTaxCalculation(draftLines, taxMode, taxInputText, currencyCode)

    val subtotalMinor: Long
        get() = taxCalculation.allocation.subtotalMinor

    val taxMinor: Long
        get() = taxCalculation.allocation.totalTaxMinor

    val totalMinor: Long
        get() = taxCalculation.allocation.grandTotalMinor

    val totalReceiptPhotoCount: Int
        get() = existingReceiptPhotoIds.size + draftPhotos.size

    fun photosForLine(index: Int): DraftLinePhotos =
        draftLinePhotos.getOrElse(index) { DraftLinePhotos() }
}

private fun computeTaxCalculation(
    draftLines: List<LogPurchaseLineInput>,
    taxMode: PurchaseTaxMode,
    taxInputText: String,
    currencyCode: String,
): TaxCalculationPreview {
    val inputs = draftLines.map {
        TaxAllocationLineInput(
            basePriceMinor = it.totalPriceMinor,
            isTaxExempt = it.isTaxExempt,
        )
    }
    return try {
        val allocation = when (taxMode) {
            PurchaseTaxMode.NONE -> PurchaseTaxCalculator.allocateNone(inputs)
            PurchaseTaxMode.PERCENTAGE -> {
                val rate = PurchaseTaxCalculator.parseTaxRatePercent(taxInputText) ?: 0.0
                PurchaseTaxCalculator.allocateByPercent(inputs, rate)
            }
            PurchaseTaxMode.FIXED_AMOUNT -> {
                val fixedMinor = CurrencySpec.fromCode(currencyCode).parseMajorToMinor(taxInputText) ?: 0L
                PurchaseTaxCalculator.allocateByFixedAmount(inputs, fixedMinor)
            }
        }
        val unallocatedError = if (allocation.hasUnallocatedTax && draftLines.isNotEmpty()) {
            "Mark at least one priced item as taxable to apply fixed tax."
        } else {
            null
        }
        TaxCalculationPreview(allocation = allocation, inputError = unallocatedError)
    } catch (e: IllegalArgumentException) {
        TaxCalculationPreview(
            allocation = PurchaseTaxCalculator.allocateNone(inputs),
            inputError = e.message ?: "Invalid tax value.",
        )
    }
}

sealed interface LogPurchaseIntent {
    data class SelectStore(val store: Store?) : LogPurchaseIntent
    data class CustomStoreNameChanged(val value: String) : LogPurchaseIntent
    data class PurchaseDateChanged(val value: String) : LogPurchaseIntent
    data class CreateStoreInline(val name: String, val address: String) : LogPurchaseIntent
    data class CreateIngredientInline(
        val name: String,
        val defaultZone: StorageZone,
        val baseUnit: UnitType,
        val trackingMode: TrackingMode,
        val category: IngredientCategory = IngredientCategory.OTHER,
        val lowStockThresholdText: String = "",
        val usualPackQtyText: String = "",
        val usualPackUnit: UnitType? = null,
        val kcalText: String = "",
        val sugarText: String = "",
        val sodiumText: String = "",
        val fatText: String = "",
        val proteinText: String = "",
        val carbsText: String = "",
        val form: IngredientForm = IngredientForm.OTHER,
        val canonicalIngredientId: CanonicalIngredientId? = null,
    ) : LogPurchaseIntent
    data class AddLineItem(
        val line: LogPurchaseLineInput,
        val barcodePhotoBytes: ByteArray? = null,
        val expiryPhotoBytes: ByteArray? = null,
    ) : LogPurchaseIntent
    data class UpdateLineItem(
        val index: Int,
        val line: LogPurchaseLineInput,
        val barcodePhotoBytes: ByteArray? = null,
        val expiryPhotoBytes: ByteArray? = null,
    ) : LogPurchaseIntent
    data class RemoveLineItem(val index: Int) : LogPurchaseIntent
    data class AddReceiptPhoto(val bytes: ByteArray) : LogPurchaseIntent
    data class RemoveReceiptPhoto(val localId: Int) : LogPurchaseIntent
    data class RemoveExistingReceiptPhoto(val photoId: PhotoId) : LogPurchaseIntent
    data class SetSyncLinkedBatches(val enabled: Boolean) : LogPurchaseIntent
    data class SetTaxMode(val mode: PurchaseTaxMode) : LogPurchaseIntent
    data class TaxInputChanged(val value: String) : LogPurchaseIntent
    data class SelectQuickTaxPercent(val percent: Int) : LogPurchaseIntent
    data class LoadForEdit(val purchaseId: PurchaseId) : LogPurchaseIntent
    data class PhotoPickerError(val message: String) : LogPurchaseIntent
    data object LoadFromShoppingTrip : LogPurchaseIntent
    data object ClearCheckedShoppingItemsOnly : LogPurchaseIntent
    data object SavePurchase : LogPurchaseIntent
    data object ClearError : LogPurchaseIntent
}

sealed interface LogPurchaseEffect {
    data class PurchaseSaved(val purchaseId: PurchaseId, val shoppingClearWarning: String? = null) : LogPurchaseEffect
    data object ShoppingItemsCleared : LogPurchaseEffect
    data class StoreCreated(val store: Store) : LogPurchaseEffect
    data class IngredientCreated(val ingredient: Ingredient) : LogPurchaseEffect
}

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalTime::class)
class LogPurchaseViewModel(
    private val sessionManager: SessionManager,
    private val householdRepository: HouseholdRepository,
    private val inventoryRepository: InventoryRepository,
    private val purchaseRepository: PurchaseRepository,
    private val photoStorage: PhotoStorage,
    private val analyticsTracker: AnalyticsTracker = NoOpAnalyticsTracker,
    private val errorReporter: ErrorReporter = NoOpErrorReporter,
    private val shoppingListRepository: ShoppingListRepository = NoOpShoppingListRepository,
    private val canonicalIngredientRepository: CanonicalIngredientRepository = NoOpCanonicalIngredientRepository,
    private val todayProvider: () -> LocalDate = { todayLocalDate() },
) : MviViewModel<LogPurchaseState, LogPurchaseIntent, LogPurchaseEffect>(
    LogPurchaseState(purchaseDateText = todayProvider().toString()),
) {
    private var nextPhotoLocalId = 1
    private var loadedTripHouseholdId: HouseholdId? = null
    private var loadingTripHouseholdId: HouseholdId? = null
    private var loadedEditKey: Pair<HouseholdId, PurchaseId>? = null
    private var loadingEditKey: Pair<HouseholdId, PurchaseId>? = null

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
            val contextFlow = sessionManager.currentUserId
                .flatMapLatest { uid ->
                    if (uid == null) flowOf(Pair(null, emptyList<id.aktiadi.semi.core.model.Household>()))
                    else householdRepository.observeHouseholds(uid)
                        .catch { e ->
                            if (e is CancellationException) throw e
                            emit(emptyList())
                        }
                        .flatMapLatest { homes -> flowOf(uid to homes) }
                }
                .combine(sessionManager.activeHouseholdId) { (uid, homes), activeId ->
                    val active = homes.firstOrNull { it.id == activeId } ?: homes.firstOrNull()
                    uid to active
                }

            contextFlow.flatMapLatest { (uid, active) ->
                if (uid == null || active == null) {
                    flowOf(LoadedPurchaseContext())
                } else {
                    val storesFlow = purchaseRepository.observeStores(active.id)
                        .catch { e ->
                            if (e is CancellationException) throw e
                            emit(emptyList())
                        }
                    val ingredientsFlow = inventoryRepository.observeIngredients(active.id)
                        .catch { e ->
                            if (e is CancellationException) throw e
                            emit(emptyList())
                        }
                    val canEditFlow = householdRepository.observeMembers(active.id)
                        .catch { e ->
                            if (e is CancellationException) throw e
                            emit(emptyList())
                        }
                        .combine(flowOf(uid)) { members, currentUid ->
                            val role = members.firstOrNull { it.userId == currentUid }?.role
                            role == MemberRole.OWNER || role == MemberRole.MEMBER
                        }
                    combine(storesFlow, ingredientsFlow, canEditFlow) { stores, ingredients, canEdit ->
                        LoadedPurchaseContext(
                            householdId = active.id,
                            currencyCode = active.currencyCode,
                            canEdit = canEdit,
                            stores = stores,
                            ingredients = ingredients.sortedBy { it.name.lowercase() },
                        )
                    }
                }
            }.collect { ctx ->
                updateState { state ->
                    val householdSwitched = state.activeHouseholdId != null &&
                        ctx.householdId != null &&
                        state.activeHouseholdId != ctx.householdId
                    val syncedStore = if (householdSwitched) {
                        null
                    } else {
                        state.selectedStore?.let { sel -> ctx.stores.firstOrNull { it.id == sel.id } }
                    }
                    if (householdSwitched) {
                        loadedTripHouseholdId = null
                        loadingTripHouseholdId = null
                        loadedEditKey = null
                        loadingEditKey = null
                    }
                    val keepEditingCurrency = state.editingPurchaseId != null && !householdSwitched
                    state.copy(
                        activeHouseholdId = ctx.householdId,
                        currencyCode = if (keepEditingCurrency) state.currencyCode else ctx.currencyCode,
                        canEdit = ctx.canEdit,
                        stores = ctx.stores,
                        ingredients = ctx.ingredients,
                        selectedStore = syncedStore,
                        customStoreName = if (householdSwitched) "" else state.customStoreName,
                        draftLines = if (householdSwitched) emptyList() else state.draftLines,
                        draftLinePhotos = if (householdSwitched) emptyList() else state.draftLinePhotos,
                        draftPhotos = if (householdSwitched) emptyList() else state.draftPhotos,
                        existingReceiptPhotoIds = if (householdSwitched) emptyList() else state.existingReceiptPhotoIds,
                        editingPurchaseId = if (householdSwitched) null else state.editingPurchaseId,
                        isLoadingPurchase = if (householdSwitched) false else state.isLoadingPurchase,
                        editLoadFailed = if (householdSwitched) false else state.editLoadFailed,
                        syncLinkedBatches = if (householdSwitched) false else state.syncLinkedBatches,
                        taxMode = if (householdSwitched) PurchaseTaxMode.NONE else state.taxMode,
                        taxInputText = if (householdSwitched) "" else state.taxInputText,
                        completedShoppingItemIds = if (householdSwitched) emptyList() else state.completedShoppingItemIds,
                        infoMessage = if (householdSwitched) null else state.infoMessage,
                        errorMessage = if (householdSwitched) null else state.errorMessage,
                    )
                }
            }
        }
    }

    private data class LoadedPurchaseContext(
        val householdId: HouseholdId? = null,
        val currencyCode: String = CurrencySpec.IDR.code,
        val canEdit: Boolean = false,
        val stores: List<Store> = emptyList(),
        val ingredients: List<Ingredient> = emptyList(),
    )

    override fun reduce(state: LogPurchaseState, intent: LogPurchaseIntent): LogPurchaseState = when (intent) {
        is LogPurchaseIntent.SelectStore -> state.copy(
            selectedStore = intent.store,
            customStoreName = intent.store?.name ?: state.customStoreName,
            errorMessage = null,
        )
        is LogPurchaseIntent.CustomStoreNameChanged -> state.copy(
            customStoreName = intent.value,
            selectedStore = if (state.selectedStore?.name == intent.value) state.selectedStore else null,
            errorMessage = null,
        )
        is LogPurchaseIntent.PurchaseDateChanged -> state.copy(purchaseDateText = intent.value, errorMessage = null)
        is LogPurchaseIntent.AddLineItem -> state.copy(
            draftLines = state.draftLines + intent.line,
            draftLinePhotos = state.draftLinePhotos + DraftLinePhotos(
                barcodeBytes = intent.barcodePhotoBytes,
                expiryBytes = intent.expiryPhotoBytes,
            ),
            errorMessage = null,
        )
        is LogPurchaseIntent.UpdateLineItem -> {
            if (intent.index !in state.draftLines.indices) {
                state
            } else {
                val updatedLines = state.draftLines.toMutableList().apply {
                    this[intent.index] = intent.line
                }
                val updatedPhotos = List(state.draftLines.size) { i ->
                    if (i == intent.index) {
                        DraftLinePhotos(
                            barcodeBytes = intent.barcodePhotoBytes,
                            expiryBytes = intent.expiryPhotoBytes,
                        )
                    } else {
                        state.photosForLine(i)
                    }
                }
                state.copy(
                    draftLines = updatedLines,
                    draftLinePhotos = updatedPhotos,
                    errorMessage = null,
                )
            }
        }
        is LogPurchaseIntent.RemoveLineItem -> state.copy(
            draftLines = state.draftLines.filterIndexed { i, _ -> i != intent.index },
            draftLinePhotos = state.draftLinePhotos.filterIndexed { i, _ -> i != intent.index },
        )
        is LogPurchaseIntent.AddReceiptPhoto -> {
            if (state.totalReceiptPhotoCount >= PurchaseValidation.MAX_RECEIPT_PHOTOS) {
                state.copy(errorMessage = "Attach at most ${PurchaseValidation.MAX_RECEIPT_PHOTOS} receipt photos.")
            } else {
                val id = nextPhotoLocalId++
                state.copy(
                    draftPhotos = state.draftPhotos + DraftReceiptPhoto(localId = id, bytes = intent.bytes),
                    errorMessage = null,
                )
            }
        }
        is LogPurchaseIntent.RemoveReceiptPhoto -> state.copy(
            draftPhotos = state.draftPhotos.filterNot { it.localId == intent.localId },
        )
        is LogPurchaseIntent.RemoveExistingReceiptPhoto -> state.copy(
            existingReceiptPhotoIds = state.existingReceiptPhotoIds.filterNot { it == intent.photoId },
        )
        is LogPurchaseIntent.SetSyncLinkedBatches -> state.copy(syncLinkedBatches = intent.enabled)
        is LogPurchaseIntent.SetTaxMode -> {
            if (intent.mode == state.taxMode) {
                state
            } else {
                state.copy(
                    taxMode = intent.mode,
                    taxInputText = "",
                    errorMessage = null,
                )
            }
        }
        is LogPurchaseIntent.TaxInputChanged -> state.copy(
            taxInputText = intent.value,
            errorMessage = null,
        )
        is LogPurchaseIntent.SelectQuickTaxPercent -> state.copy(
            taxMode = PurchaseTaxMode.PERCENTAGE,
            taxInputText = intent.percent.toString(),
            errorMessage = null,
        )
        is LogPurchaseIntent.PhotoPickerError -> state.copy(errorMessage = intent.message)
        LogPurchaseIntent.ClearError -> state.copy(errorMessage = null)
        else -> state
    }

    override fun handleIntent(intent: LogPurchaseIntent) {
        when (intent) {
            is LogPurchaseIntent.CreateStoreInline -> createStoreInline(intent.name, intent.address)
            is LogPurchaseIntent.CreateIngredientInline -> createIngredientInline(intent)
            is LogPurchaseIntent.LoadForEdit -> loadForEdit(intent.purchaseId)
            LogPurchaseIntent.LoadFromShoppingTrip -> loadFromShoppingTrip()
            LogPurchaseIntent.ClearCheckedShoppingItemsOnly -> clearCheckedShoppingItemsOnly()
            LogPurchaseIntent.SavePurchase -> savePurchase()
            else -> Unit
        }
    }

    private fun loadForEdit(purchaseId: PurchaseId) {
        viewModelScope.launch {
            val hid = state.value.activeHouseholdId ?: sessionManager.activeHouseholdId.first { it != null } ?: return@launch
            val key = hid to purchaseId
            if (loadedEditKey == key || loadingEditKey == key) return@launch
            loadingEditKey = key
            updateState {
                it.copy(
                    isLoadingPurchase = true,
                    editLoadFailed = false,
                    errorMessage = null,
                )
            }
            val purchase = try {
                purchaseRepository.observePurchase(hid, purchaseId).first()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            val storeList = try {
                purchaseRepository.observeStores(hid).first()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (state.value.activeHouseholdId == hid) state.value.stores else emptyList()
            }
            if (state.value.activeHouseholdId != hid) {
                if (loadingEditKey == key) loadingEditKey = null
                return@launch
            }
            loadingEditKey = null
            if (purchase == null) {
                updateState {
                    it.copy(
                        editingPurchaseId = null,
                        isLoadingPurchase = false,
                        editLoadFailed = true,
                        errorMessage = "Purchase not found.",
                    )
                }
                return@launch
            }
            loadedEditKey = key
            val mappedLines = purchase.lineItems.map { item ->
                val count = (item.packCount ?: 1).coerceIn(1, PurchaseValidation.MAX_PACK_COUNT)
                val qty = item.packQty ?: (if (count > 1) item.quantity / count else item.quantity)
                LogPurchaseLineInput(
                    ingredientId = item.ingredientId,
                    ingredientName = item.ingredientName.ifBlank { "Ingredient" },
                    totalPriceMinor = item.totalPriceMinor,
                    packQty = qty,
                    unit = item.unit,
                    packCount = count,
                    splitBatches = item.splitBatches,
                    expiryDate = item.expiryDate,
                    zone = item.zone,
                    barcodePhotoId = item.barcodePhotoId,
                    expiryPhotoId = item.expiryPhotoId,
                )
            }
            val matchedStore = purchase.storeId?.let { sid -> storeList.firstOrNull { it.id == sid } }
            updateState { s ->
                s.copy(
                    editingPurchaseId = purchase.id,
                    isLoadingPurchase = false,
                    editLoadFailed = false,
                    currencyCode = purchase.currencyCode ?: s.currencyCode,
                    selectedStore = matchedStore,
                    customStoreName = purchase.storeName.ifBlank { matchedStore?.name.orEmpty() },
                    purchaseDateText = formatEpochMillisDate(purchase.purchasedAtEpochMillis),
                    draftLines = mappedLines,
                    draftLinePhotos = List(mappedLines.size) { DraftLinePhotos() },
                    existingReceiptPhotoIds = purchase.receiptPhotoIds,
                    draftPhotos = emptyList(),
                    syncLinkedBatches = false,
                    taxMode = PurchaseTaxMode.NONE,
                    taxInputText = "",
                    errorMessage = null,
                )
            }
        }
    }

    private fun loadFromShoppingTrip() {
        viewModelScope.launch {
            val hid = state.value.activeHouseholdId ?: sessionManager.activeHouseholdId.first { it != null } ?: return@launch
            if (loadedTripHouseholdId == hid || loadingTripHouseholdId == hid) return@launch
            loadingTripHouseholdId = hid
            val items = when (val itemsRes = shoppingListRepository.getItemsOnce(hid)) {
                is AppResult.Success -> itemsRes.data
                is AppResult.Failure -> {
                    if (loadingTripHouseholdId == hid) loadingTripHouseholdId = null
                    errorReporter.reportIfUnexpected(itemsRes.error, "log_purchase_load_trip_items")
                    if (state.value.activeHouseholdId == hid) {
                        updateState { it.copy(errorMessage = itemsRes.error.message) }
                    }
                    return@launch
                }
            }
            val config = when (val cfgRes = shoppingListRepository.getConfigOnce(hid)) {
                is AppResult.Success -> cfgRes.data
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(cfgRes.error, "log_purchase_load_trip_config")
                    ShoppingListConfig()
                }
            }
            val checked = items.filter { it.checked }
            val ingList = try {
                inventoryRepository.observeIngredients(hid).first()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (state.value.activeHouseholdId == hid) state.value.ingredients else emptyList()
            }
            val storeList = try {
                purchaseRepository.observeStores(hid).first()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (state.value.activeHouseholdId == hid) state.value.stores else emptyList()
            }
            // Drop stale async load if the user switched households while awaiting.
            if (state.value.activeHouseholdId != hid) {
                if (loadingTripHouseholdId == hid) loadingTripHouseholdId = null
                return@launch
            }
            loadedTripHouseholdId = hid
            loadingTripHouseholdId = null
            if (checked.isEmpty()) return@launch

            val ingById = ingList.associateBy { it.id }
            val ingByCanonical = ingList.mapNotNull { ing ->
                ing.canonicalIngredientId?.let { cid -> cid to ing }
            }.toMap()
            val storeById = storeList.associateBy { it.id }
            val resolved = ShoppingListPlannerUseCase().resolveItems(checked, ingById, storeById, config.priceMode)

            val lines = resolved.mapNotNull { entry ->
                val item = entry.item
                val ing = item.ingredientId?.let { ingById[it] }
                    ?: item.canonicalIngredientId?.let { ingByCanonical[it] }
                val ingId = ing?.id ?: item.ingredientId ?: return@mapNotNull null
                val unit = item.unit ?: ing?.baseUnit ?: return@mapNotNull null
                LogPurchaseLineInput(
                    ingredientId = ingId,
                    ingredientName = ing?.name ?: item.label,
                    totalPriceMinor = entry.resolvedEstCostMinor ?: 0L,
                    packQty = item.suggestedPackQty ?: 1.0,
                    unit = unit,
                    packCount = (item.suggestedPackCount ?: 1).coerceIn(1, PurchaseValidation.MAX_PACK_COUNT),
                    splitBatches = false,
                    zone = ing?.defaultZone,
                )
            }
            val distinctStoreIds = resolved.mapNotNull { it.resolvedStoreId }.distinct()
            val sharedStore = if (distinctStoreIds.size == 1) storeById[distinctStoreIds.first()] else null
            val skippedCount = checked.size - lines.size
            val infoMsg = if (skippedCount > 0) {
                if (lines.isEmpty()) {
                    "$skippedCount checked item(s) aren't linked to fridge ingredients. Add an item below to log a purchase, or clear them from your shopping list."
                } else {
                    "$skippedCount unlinked/incompatible checked item(s) skipped from stock lines; they will still be cleared when you save."
                }
            } else {
                null
            }
            updateState { s ->
                s.copy(
                    draftLines = if (s.draftLines.isEmpty()) lines else s.draftLines,
                    draftLinePhotos = if (s.draftLines.isEmpty()) List(lines.size) { DraftLinePhotos() } else s.draftLinePhotos,
                    completedShoppingItemIds = checked.map { it.id },
                    selectedStore = s.selectedStore ?: sharedStore,
                    customStoreName = s.customStoreName.ifBlank { sharedStore?.name.orEmpty() },
                    infoMessage = infoMsg,
                )
            }
        }
    }

    private fun clearCheckedShoppingItemsOnly() {
        val current = state.value
        val hid = current.activeHouseholdId ?: return
        val ids = current.completedShoppingItemIds
        if (!current.canEdit || current.isBusy || ids.isEmpty()) return

        updateState { it.copy(isBusy = true, errorMessage = null) }
        viewModelScope.launch {
            when (val del = shoppingListRepository.deleteItems(hid, ids)) {
                is AppResult.Success -> {
                    analyticsTracker.logEvent(
                        "shopping_trip_completed",
                        mapOf("cleared_count" to ids.size.toString(), "freeform_only" to "true"),
                    )
                    updateState {
                        it.copy(
                            isBusy = false,
                            completedShoppingItemIds = emptyList(),
                            infoMessage = null,
                        )
                    }
                    emitEffect(LogPurchaseEffect.ShoppingItemsCleared)
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(del.error, "log_purchase_clear_freeform")
                    updateState { it.copy(isBusy = false, errorMessage = del.error.message) }
                }
            }
        }
    }

    private fun createStoreInline(name: String, address: String) {
        val current = state.value
        val hid = current.activeHouseholdId ?: return
        if (!current.canEdit || current.isBusy) return
        PurchaseValidation.validateStoreName(name, current.stores.map { it.name }.toSet())?.let {
            updateState { s -> s.copy(errorMessage = it.message) }
            return
        }
        PurchaseValidation.validateStoreAddress(address)?.let {
            updateState { s -> s.copy(errorMessage = it.message) }
            return
        }
        updateState { it.copy(isBusy = true, errorMessage = null) }
        viewModelScope.launch {
            when (val res = purchaseRepository.createStore(hid, CreateStoreInput(name, address.ifBlank { null }))) {
                is AppResult.Success -> {
                    analyticsTracker.logEvent("store_created")
                    updateState {
                        it.copy(
                            isBusy = false,
                            selectedStore = res.data,
                            customStoreName = res.data.name,
                            stores = (it.stores + res.data).sortedBy { s -> s.name.lowercase() },
                        )
                    }
                    emitEffect(LogPurchaseEffect.StoreCreated(res.data))
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "log_purchase_create_store")
                    updateState { it.copy(isBusy = false, errorMessage = res.error.message) }
                }
            }
        }
    }

    private fun createIngredientInline(intent: LogPurchaseIntent.CreateIngredientInline) {
        val current = state.value
        val hid = current.activeHouseholdId ?: return
        if (!current.canEdit || current.isBusy) return
        InventoryValidation.validateIngredientName(intent.name, current.ingredients.map { it.name }.toSet())?.let {
            updateState { s -> s.copy(errorMessage = it.message) }
            return
        }
        val baseUnit = intent.baseUnit.baseUnit
        val threshold = when (
            val parsed = InventoryValidation.parseOptionalPositiveDouble(intent.lowStockThresholdText, "lowStockThreshold")
        ) {
            is AppResult.Success -> parsed.data
            is AppResult.Failure -> {
                updateState { s -> s.copy(errorMessage = parsed.error.message) }
                return
            }
        }
        val packQty = when (
            val parsed = InventoryValidation.parseOptionalPositiveDouble(intent.usualPackQtyText, "usualPack")
        ) {
            is AppResult.Success -> parsed.data
            is AppResult.Failure -> {
                updateState { s -> s.copy(errorMessage = parsed.error.message) }
                return
            }
        }
        val packUnit = if (packQty != null) (intent.usualPackUnit ?: baseUnit) else null
        InventoryValidation.validateUsualPack(packQty, packUnit, baseUnit)?.let {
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
        updateState { it.copy(isBusy = true, errorMessage = null) }
        viewModelScope.launch {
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
                name = intent.name.trim(),
                defaultZone = intent.defaultZone,
                trackingMode = intent.trackingMode,
                baseUnit = baseUnit,
                stapleLevel = if (intent.trackingMode == TrackingMode.LEVEL) StapleLevel.FULL else null,
                lowStockThreshold = threshold,
                usualPackQty = packQty,
                usualPackUnit = packUnit,
                nutritionPer100Unit = nutrition,
                category = intent.category,
                canonicalIngredientId = resolvedCanonicalId,
                form = resolvedForm,
            )
            when (val res = inventoryRepository.createIngredient(hid, input)) {
                is AppResult.Success -> {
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
                                    baseUnit = baseUnit,
                                    nutritionPer100Unit = nutrition,
                                ),
                            )
                            if (canonicalRes is AppResult.Success) {
                                resolvedCanonicalId = canonicalRes.data.id
                                val _ = inventoryRepository.bulkLinkCanonicalIngredients(
                                    hid,
                                    mapOf(res.data.id to (canonicalRes.data.id to canonicalRes.data.form)),
                                )
                            }
                        }
                    }
                    analyticsTracker.logEvent(
                        "ingredient_created",
                        mapOf(
                            "source" to "purchase_logger",
                            "category" to intent.category.name,
                            "form" to resolvedForm.name,
                            "canonical_linked" to (resolvedCanonicalId != null),
                            "mode" to intent.trackingMode.name,
                            "zone" to intent.defaultZone.name,
                        ),
                    )
                    updateState {
                        it.copy(
                            isBusy = false,
                            ingredients = (it.ingredients + res.data).sortedBy { ing -> ing.name.lowercase() },
                        )
                    }
                    emitEffect(LogPurchaseEffect.IngredientCreated(res.data))
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "log_purchase_create_ingredient")
                    updateState { it.copy(isBusy = false, errorMessage = res.error.message) }
                }
            }
        }
    }

    private fun savePurchase() {
        val current = state.value
        val hid = current.activeHouseholdId ?: return
        if (!current.canEdit || current.isBusy) return

        val parsedDate = try {
            LocalDate.parse(current.purchaseDateText.trim())
        } catch (_: Exception) {
            updateState { it.copy(errorMessage = "Use YYYY-MM-DD format for purchase date.") }
            return
        }
        val storeName = current.selectedStore?.name ?: current.customStoreName.trim()
        if (storeName.isNotEmpty()) {
            PurchaseValidation.validateStoreName(storeName)?.let {
                updateState { s -> s.copy(errorMessage = it.message) }
                return
            }
        }
        if (current.draftLines.isEmpty()) {
            updateState { s -> s.copy(errorMessage = "Add at least one item before saving.") }
            return
        }
        val taxCalc = current.taxCalculation
        taxCalc.inputError?.let {
            updateState { s -> s.copy(errorMessage = it) }
            return
        }
        val allocation = taxCalc.allocation
        val taxAdjustedLines = current.draftLines.mapIndexed { index, line ->
            line.copy(totalPriceMinor = allocation.lines[index].finalPriceMinor)
        }
        PurchaseValidation.validatePurchaseLines(taxAdjustedLines)?.let {
            updateState { s -> s.copy(errorMessage = it.message) }
            return
        }
        if (current.totalReceiptPhotoCount > PurchaseValidation.MAX_RECEIPT_PHOTOS) {
            updateState { s ->
                s.copy(errorMessage = "Attach at most ${PurchaseValidation.MAX_RECEIPT_PHOTOS} receipt photos.")
            }
            return
        }

        val purchasedAtMillis = parsedDate.atStartOfDayIn(TimeZone.currentSystemDefault()).toEpochMilliseconds()
        // Unique owner key per upload attempt so same-day trips with identical item counts never collide.
        val uniqueSuffix = Random.nextLong().toULong().toString(16)
        val uploadOwnerKey = "receipt-upload-$purchasedAtMillis-$uniqueSuffix"

        updateState { it.copy(isBusy = true, errorMessage = null) }
        viewModelScope.launch {
            val uploadedPhotoIds = mutableListOf<PhotoId>()
            var committed = false
            try {
                val receiptPhotoIds = mutableListOf<PhotoId>()
                for (photo in current.draftPhotos) {
                    when (
                        val up = photoStorage.savePhoto(
                            householdId = hid,
                            ownerType = PhotoOwnerType.PURCHASE_RECEIPT,
                            ownerEntityId = uploadOwnerKey,
                            mimeType = "image/jpeg",
                            bytes = photo.bytes,
                        )
                    ) {
                        is AppResult.Success -> {
                            uploadedPhotoIds.add(up.data)
                            receiptPhotoIds.add(up.data)
                        }
                        is AppResult.Failure -> {
                            errorReporter.reportIfUnexpected(up.error, "log_purchase_upload_receipt")
                            updateState { it.copy(isBusy = false, errorMessage = up.error.message) }
                            return@launch
                        }
                    }
                }

                val enrichedLines = mutableListOf<LogPurchaseLineInput>()
                for ((index, line) in taxAdjustedLines.withIndex()) {
                    val linePhotos = current.photosForLine(index)
                    val lineOwnerKey = "$uploadOwnerKey-line-$index"
                    var barcodePhotoId = line.barcodePhotoId
                    var expiryPhotoId = line.expiryPhotoId

                    val barcodeBytes = linePhotos.barcodeBytes
                    if (barcodeBytes != null) {
                        when (
                            val up = photoStorage.savePhoto(
                                householdId = hid,
                                ownerType = PhotoOwnerType.BATCH_BARCODE,
                                ownerEntityId = lineOwnerKey,
                                mimeType = "image/jpeg",
                                bytes = barcodeBytes,
                            )
                        ) {
                            is AppResult.Success -> {
                                uploadedPhotoIds.add(up.data)
                                barcodePhotoId = up.data
                            }
                            is AppResult.Failure -> {
                                errorReporter.reportIfUnexpected(up.error, "log_purchase_upload_barcode")
                                updateState { it.copy(isBusy = false, errorMessage = up.error.message) }
                                return@launch
                            }
                        }
                    }

                    val expiryBytes = linePhotos.expiryBytes
                    if (expiryBytes != null) {
                        when (
                            val up = photoStorage.savePhoto(
                                householdId = hid,
                                ownerType = PhotoOwnerType.BATCH_EXPIRY,
                                ownerEntityId = lineOwnerKey,
                                mimeType = "image/jpeg",
                                bytes = expiryBytes,
                            )
                        ) {
                            is AppResult.Success -> {
                                uploadedPhotoIds.add(up.data)
                                expiryPhotoId = up.data
                            }
                            is AppResult.Failure -> {
                                errorReporter.reportIfUnexpected(up.error, "log_purchase_upload_expiry")
                                updateState { it.copy(isBusy = false, errorMessage = up.error.message) }
                                return@launch
                            }
                        }
                    }

                    enrichedLines.add(
                        line.copy(
                            barcodePhotoId = barcodePhotoId,
                            expiryPhotoId = expiryPhotoId,
                        ),
                    )
                }

                val allReceiptPhotoIds = current.existingReceiptPhotoIds + receiptPhotoIds
                val input = LogPurchaseInput(
                    storeId = current.selectedStore?.id,
                    storeName = storeName,
                    purchasedAtEpochMillis = purchasedAtMillis,
                    currencyCode = current.currencyCode,
                    lineItems = enrichedLines,
                    receiptPhotoIds = allReceiptPhotoIds,
                )
                val editId = current.editingPurchaseId
                val saveRes = if (editId != null) {
                    purchaseRepository.updatePurchase(hid, editId, input, current.syncLinkedBatches)
                } else {
                    purchaseRepository.logPurchase(hid, input)
                }
                when (saveRes) {
                    is AppResult.Success -> {
                        committed = true
                        val clearWarning = if (editId == null) {
                            clearCompletedShoppingItems(hid, current.completedShoppingItemIds)
                        } else {
                            null
                        }
                        if (editId == null) {
                            analyticsTracker.logEvent(
                                "purchase_logged",
                                mapOf(
                                    "item_count" to current.draftLines.size.toString(),
                                    "receipt_count" to allReceiptPhotoIds.size.toString(),
                                    "has_store" to (storeName.isNotEmpty()).toString(),
                                    "tax_mode" to current.taxMode.name,
                                    "has_tax" to (allocation.totalTaxMinor > 0L).toString(),
                                ),
                            )
                        } else {
                            analyticsTracker.logEvent(
                                "purchase_updated",
                                mapOf(
                                    "item_count" to current.draftLines.size.toString(),
                                    "receipt_count" to allReceiptPhotoIds.size.toString(),
                                    "sync_batches" to current.syncLinkedBatches.toString(),
                                    "has_store" to (storeName.isNotEmpty()).toString(),
                                    "tax_mode" to current.taxMode.name,
                                    "has_tax" to (allocation.totalTaxMinor > 0L).toString(),
                                ),
                            )
                        }
                        updateState {
                            it.copy(
                                isBusy = false,
                                draftLines = emptyList(),
                                draftLinePhotos = emptyList(),
                                draftPhotos = emptyList(),
                                existingReceiptPhotoIds = emptyList(),
                                completedShoppingItemIds = emptyList(),
                                taxMode = PurchaseTaxMode.NONE,
                                taxInputText = "",
                                infoMessage = null,
                                errorMessage = null,
                            )
                        }
                        emitEffect(LogPurchaseEffect.PurchaseSaved(saveRes.data.id, clearWarning))
                    }
                    is AppResult.Failure -> {
                        errorReporter.reportIfUnexpected(saveRes.error, if (editId != null) "log_purchase_update" else "log_purchase_save")
                        updateState { it.copy(isBusy = false, errorMessage = saveRes.error.message) }
                    }
                }
            } finally {
                if (!committed) {
                    rollbackPhotos(hid, uploadedPhotoIds)
                }
            }
        }
    }

    private suspend fun clearCompletedShoppingItems(
        householdId: HouseholdId,
        completedIds: List<ShoppingItemId>,
    ): String? {
        if (completedIds.isEmpty()) return null
        return withContext(NonCancellable) {
            when (val del = shoppingListRepository.deleteItems(householdId, completedIds)) {
                is AppResult.Success -> {
                    analyticsTracker.logEvent(
                        "shopping_trip_completed",
                        mapOf("cleared_count" to completedIds.size.toString()),
                    )
                    null
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(del.error, "log_purchase_clear_shopping")
                    "Purchase saved, but checked shopping list items could not be cleared. Please remove them manually."
                }
            }
        }
    }

    private suspend fun rollbackPhotos(householdId: HouseholdId, photoIds: List<PhotoId>) {
        if (photoIds.isEmpty()) return
        withContext(NonCancellable) {
            for (photoId in photoIds) {
                val _ = photoStorage.deletePhoto(householdId, photoId)
            }
        }
    }
}

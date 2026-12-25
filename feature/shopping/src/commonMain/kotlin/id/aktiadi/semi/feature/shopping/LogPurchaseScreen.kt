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
import id.aktiadi.semi.core.domain.CreateIngredientInput
import id.aktiadi.semi.core.domain.CreateStoreInput
import id.aktiadi.semi.core.domain.ErrorReporter
import id.aktiadi.semi.core.domain.HouseholdRepository
import id.aktiadi.semi.core.domain.InventoryRepository
import id.aktiadi.semi.core.domain.InventoryValidation
import id.aktiadi.semi.core.domain.LogPurchaseInput
import id.aktiadi.semi.core.domain.LogPurchaseLineInput
import id.aktiadi.semi.core.domain.NoOpAnalyticsTracker
import id.aktiadi.semi.core.domain.NoOpErrorReporter
import id.aktiadi.semi.core.domain.NoOpShoppingListRepository
import id.aktiadi.semi.core.domain.PhotoStorage
import id.aktiadi.semi.core.domain.PurchaseRepository
import id.aktiadi.semi.core.domain.PurchaseValidation
import id.aktiadi.semi.core.domain.SessionManager
import id.aktiadi.semi.core.domain.ShoppingListPlannerUseCase
import id.aktiadi.semi.core.domain.ShoppingListRepository
import id.aktiadi.semi.core.domain.reportIfUnexpected
import id.aktiadi.semi.core.model.CurrencySpec
import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.Ingredient
import id.aktiadi.semi.core.model.IngredientId
import id.aktiadi.semi.core.model.MemberRole
import id.aktiadi.semi.core.model.Money
import id.aktiadi.semi.core.model.PhotoId
import id.aktiadi.semi.core.model.PhotoOwnerType
import id.aktiadi.semi.core.model.PurchaseId
import id.aktiadi.semi.core.model.Quantity
import id.aktiadi.semi.core.model.QuantityFormatter
import id.aktiadi.semi.core.model.ShoppingItemId
import id.aktiadi.semi.core.model.ShoppingListConfig
import id.aktiadi.semi.core.model.StapleLevel
import id.aktiadi.semi.core.model.StorageZone
import id.aktiadi.semi.core.model.Store
import id.aktiadi.semi.core.model.StoreId
import id.aktiadi.semi.core.model.TrackingMode
import id.aktiadi.semi.core.model.UnitConverter
import id.aktiadi.semi.core.model.UnitPriceCalculator
import id.aktiadi.semi.core.model.UnitType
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
data class LogPurchaseRoute(val fromShoppingTrip: Boolean = false)

data class DraftReceiptPhoto(
    val localId: Int,
    val bytes: ByteArray,
)

data class LogPurchaseState(
    val activeHouseholdId: HouseholdId? = null,
    val currencyCode: String = CurrencySpec.IDR.code,
    val canEdit: Boolean = false,
    val stores: List<Store> = emptyList(),
    val ingredients: List<Ingredient> = emptyList(),
    val selectedStore: Store? = null,
    val customStoreName: String = "",
    val purchaseDateText: String = todayLocalDate().toString(),
    val draftLines: List<LogPurchaseLineInput> = emptyList(),
    val draftPhotos: List<DraftReceiptPhoto> = emptyList(),
    val completedShoppingItemIds: List<ShoppingItemId> = emptyList(),
    val isBusy: Boolean = false,
    val infoMessage: String? = null,
    val errorMessage: String? = null,
) {
    val totalMinor: Long
        get() = draftLines.fold(0L) { acc, item ->
            if (acc > Long.MAX_VALUE - item.totalPriceMinor) Long.MAX_VALUE else acc + item.totalPriceMinor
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
    ) : LogPurchaseIntent
    data class AddLineItem(val line: LogPurchaseLineInput) : LogPurchaseIntent
    data class RemoveLineItem(val index: Int) : LogPurchaseIntent
    data class AddReceiptPhoto(val bytes: ByteArray) : LogPurchaseIntent
    data class RemoveReceiptPhoto(val localId: Int) : LogPurchaseIntent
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
    private val todayProvider: () -> LocalDate = { todayLocalDate() },
) : MviViewModel<LogPurchaseState, LogPurchaseIntent, LogPurchaseEffect>(
    LogPurchaseState(purchaseDateText = todayProvider().toString()),
) {
    private var nextPhotoLocalId = 1
    private var loadedTripHouseholdId: HouseholdId? = null
    private var loadingTripHouseholdId: HouseholdId? = null

    init {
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
                    }
                    state.copy(
                        activeHouseholdId = ctx.householdId,
                        currencyCode = ctx.currencyCode,
                        canEdit = ctx.canEdit,
                        stores = ctx.stores,
                        ingredients = ctx.ingredients,
                        selectedStore = syncedStore,
                        customStoreName = if (householdSwitched) "" else state.customStoreName,
                        draftLines = if (householdSwitched) emptyList() else state.draftLines,
                        draftPhotos = if (householdSwitched) emptyList() else state.draftPhotos,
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
            errorMessage = null,
        )
        is LogPurchaseIntent.RemoveLineItem -> state.copy(
            draftLines = state.draftLines.filterIndexed { i, _ -> i != intent.index },
        )
        is LogPurchaseIntent.AddReceiptPhoto -> {
            if (state.draftPhotos.size >= PurchaseValidation.MAX_RECEIPT_PHOTOS) {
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
        is LogPurchaseIntent.PhotoPickerError -> state.copy(errorMessage = intent.message)
        LogPurchaseIntent.ClearError -> state.copy(errorMessage = null)
        else -> state
    }

    override fun handleIntent(intent: LogPurchaseIntent) {
        when (intent) {
            is LogPurchaseIntent.CreateStoreInline -> createStoreInline(intent.name, intent.address)
            is LogPurchaseIntent.CreateIngredientInline -> createIngredientInline(intent)
            LogPurchaseIntent.LoadFromShoppingTrip -> loadFromShoppingTrip()
            LogPurchaseIntent.ClearCheckedShoppingItemsOnly -> clearCheckedShoppingItemsOnly()
            LogPurchaseIntent.SavePurchase -> savePurchase()
            else -> Unit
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
            val storeById = storeList.associateBy { it.id }
            val resolved = ShoppingListPlannerUseCase().resolveItems(checked, ingById, storeById, config.priceMode)

            val lines = resolved.mapNotNull { entry ->
                val item = entry.item
                val ingId = item.ingredientId ?: return@mapNotNull null
                val ing = ingById[ingId]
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
        updateState { it.copy(isBusy = true, errorMessage = null) }
        viewModelScope.launch {
            val input = CreateIngredientInput(
                name = intent.name.trim(),
                defaultZone = intent.defaultZone,
                trackingMode = intent.trackingMode,
                baseUnit = intent.baseUnit.baseUnit,
                stapleLevel = if (intent.trackingMode == TrackingMode.LEVEL) StapleLevel.FULL else null,
            )
            when (val res = inventoryRepository.createIngredient(hid, input)) {
                is AppResult.Success -> {
                    analyticsTracker.logEvent("ingredient_created", mapOf("source" to "purchase_logger"))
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
        PurchaseValidation.validatePurchaseLines(current.draftLines)?.let {
            updateState { s -> s.copy(errorMessage = it.message) }
            return
        }
        if (current.draftPhotos.size > PurchaseValidation.MAX_RECEIPT_PHOTOS) {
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
                        is AppResult.Success -> uploadedPhotoIds.add(up.data)
                        is AppResult.Failure -> {
                            errorReporter.reportIfUnexpected(up.error, "log_purchase_upload_receipt")
                            updateState { it.copy(isBusy = false, errorMessage = up.error.message) }
                            return@launch
                        }
                    }
                }

                val input = LogPurchaseInput(
                    storeId = current.selectedStore?.id,
                    storeName = storeName,
                    purchasedAtEpochMillis = purchasedAtMillis,
                    currencyCode = current.currencyCode,
                    lineItems = current.draftLines,
                    receiptPhotoIds = uploadedPhotoIds,
                )
                when (val res = purchaseRepository.logPurchase(hid, input)) {
                    is AppResult.Success -> {
                        committed = true
                        val completedIds = current.completedShoppingItemIds
                        var clearWarning: String? = null
                        if (completedIds.isNotEmpty()) {
                            withContext(NonCancellable) {
                                when (val del = shoppingListRepository.deleteItems(hid, completedIds)) {
                                    is AppResult.Success -> analyticsTracker.logEvent(
                                        "shopping_trip_completed",
                                        mapOf("cleared_count" to completedIds.size.toString()),
                                    )
                                    is AppResult.Failure -> {
                                        errorReporter.reportIfUnexpected(del.error, "log_purchase_clear_shopping")
                                        clearWarning = "Purchase saved, but checked shopping list items could not be cleared. Please remove them manually."
                                    }
                                }
                            }
                        }
                        analyticsTracker.logEvent(
                            "purchase_logged",
                            mapOf(
                                "item_count" to current.draftLines.size.toString(),
                                "receipt_count" to uploadedPhotoIds.size.toString(),
                                "has_store" to (storeName.isNotEmpty()).toString(),
                            ),
                        )
                        updateState {
                            it.copy(
                                isBusy = false,
                                draftLines = emptyList(),
                                draftPhotos = emptyList(),
                                completedShoppingItemIds = emptyList(),
                                infoMessage = null,
                                errorMessage = null,
                            )
                        }
                        emitEffect(LogPurchaseEffect.PurchaseSaved(res.data.id, clearWarning))
                    }
                    is AppResult.Failure -> {
                        errorReporter.reportIfUnexpected(res.error, "log_purchase_save")
                        updateState { it.copy(isBusy = false, errorMessage = res.error.message) }
                    }
                }
            } finally {
                if (!committed) {
                    rollbackPhotos(hid, uploadedPhotoIds)
                }
            }
        }
    }

    private suspend fun rollbackPhotos(householdId: HouseholdId, photoIds: List<PhotoId>) {
        if (photoIds.isEmpty()) return
        withContext(NonCancellable) {
            for (photoId in photoIds) {
                photoStorage.deletePhoto(householdId, photoId)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LogPurchaseScreen(
    onBack: () -> Unit,
    onSaved: (PurchaseId) -> Unit,
    fromShoppingTrip: Boolean = false,
    modifier: Modifier = Modifier,
    viewModel: LogPurchaseViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var showStoreSheet by rememberSaveable { mutableStateOf(false) }
    var showNewStoreDialog by rememberSaveable { mutableStateOf(false) }
    var showAddItemSheet by rememberSaveable { mutableStateOf(false) }
    var pendingCreatedIngredientId by rememberSaveable { mutableStateOf<String?>(null) }
    var savedPurchaseIdPendingWarning by rememberSaveable { mutableStateOf<String?>(null) }
    var clearWarningText by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(fromShoppingTrip, state.activeHouseholdId) {
        if (fromShoppingTrip && state.activeHouseholdId != null) {
            viewModel.onIntent(LogPurchaseIntent.LoadFromShoppingTrip)
        }
    }

    val receiptPicker = rememberPhotoPickerLauncher(
        onPhotoSelected = { bytes -> viewModel.onIntent(LogPurchaseIntent.AddReceiptPhoto(bytes)) },
        onError = { msg -> viewModel.onIntent(LogPurchaseIntent.PhotoPickerError(msg)) },
    )

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is LogPurchaseEffect.PurchaseSaved -> {
                    val warn = effect.shoppingClearWarning
                    if (warn != null) {
                        clearWarningText = warn
                        savedPurchaseIdPendingWarning = effect.purchaseId.value
                    } else {
                        onSaved(effect.purchaseId)
                    }
                }
                LogPurchaseEffect.ShoppingItemsCleared -> onBack()
                is LogPurchaseEffect.StoreCreated -> {
                    showNewStoreDialog = false
                    showStoreSheet = false
                }
                is LogPurchaseEffect.IngredientCreated -> {
                    pendingCreatedIngredientId = effect.ingredient.id.value
                }
            }
        }
    }

    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text("Log Purchase") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Total (${state.draftLines.size} items)", style = MaterialTheme.typography.titleMedium)
                    MoneyText(Money(state.totalMinor, state.currencyCode))
                }
                Button(
                    onClick = { viewModel.onIntent(LogPurchaseIntent.SavePurchase) },
                    enabled = state.canEdit && !state.isBusy && state.draftLines.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (state.isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        Text("Save Purchase")
                    }
                }
            }
        },
    ) { innerPadding ->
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
                state.infoMessage?.let { msg ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                            if (state.canEdit && state.draftLines.isEmpty() && state.completedShoppingItemIds.isNotEmpty()) {
                                OutlinedButton(
                                    onClick = { viewModel.onIntent(LogPurchaseIntent.ClearCheckedShoppingItemsOnly) },
                                    enabled = !state.isBusy,
                                ) {
                                    Text("Clear Checked Items")
                                }
                            }
                        }
                    }
                }
                state.errorMessage?.let { ErrorBanner(it) }
                if (!state.canEdit) {
                    ErrorBanner("View-only members cannot log purchases.")
                }
            }

            // Store & Date card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("Trip Details", style = MaterialTheme.typography.titleMedium)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedButton(
                                onClick = { showStoreSheet = true },
                                enabled = state.canEdit && !state.isBusy,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text = state.selectedStore?.name
                                        ?: state.customStoreName.ifBlank { "Select store (optional)" },
                                    maxLines = 1,
                                )
                            }
                            TextButton(
                                onClick = { showNewStoreDialog = true },
                                enabled = state.canEdit && !state.isBusy,
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text("Store")
                            }
                        }
                        OutlinedTextField(
                            value = state.purchaseDateText,
                            onValueChange = { viewModel.onIntent(LogPurchaseIntent.PurchaseDateChanged(it)) },
                            label = { Text("Purchase date (YYYY-MM-DD)") },
                            singleLine = true,
                            enabled = state.canEdit && !state.isBusy,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            // Line items header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Items (${state.draftLines.size})", style = MaterialTheme.typography.titleMedium)
                    OutlinedButton(
                        onClick = { showAddItemSheet = true },
                        enabled = state.canEdit && !state.isBusy,
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(" Add Item")
                    }
                }
            }

            if (state.draftLines.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    ) {
                        Text(
                            text = "Tap \"Add Item\" to record ingredients, quantities, pack counts, and prices.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            } else {
                itemsIndexed(state.draftLines) { index, line ->
                    val totalQty = line.packQty * line.packCount
                    val totalBase = UnitConverter.toBase(Quantity(totalQty, line.unit))
                    val unitPrice = UnitPriceCalculator.computeUnitPriceMinor(
                        totalPriceMinor = line.totalPriceMinor,
                        totalBaseQty = totalBase,
                        family = line.unit.family,
                    )
                    val refLabel = line.unit.pricingReferenceUnit.label
                    val qtyText = if (line.packCount > 1) {
                        "${line.packCount} × ${QuantityFormatter.formatCompactNumber(line.packQty)} ${line.unit.label}" +
                            if (line.splitBatches) " (separate batches)" else " (combined)"
                    } else {
                        "${QuantityFormatter.formatCompactNumber(line.packQty)} ${line.unit.label}"
                    }
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(line.ingredientName, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    text = buildString {
                                        append(qtyText)
                                        line.expiryDate?.let { append(" • Exp $it") }
                                        line.zone?.let { append(" • ${it.name.lowercase().replaceFirstChar { c -> c.uppercase() }}") }
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = "${Money(unitPrice, state.currencyCode).format()} / $refLabel",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                MoneyText(Money(line.totalPriceMinor, state.currencyCode))
                                IconButton(
                                    onClick = { viewModel.onIntent(LogPurchaseIntent.RemoveLineItem(index)) },
                                    enabled = !state.isBusy,
                                ) {
                                    Icon(
                                        Icons.Filled.Delete,
                                        contentDescription = "Remove item",
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Receipt photos card
            item {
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
                            Text(
                                "Receipt Photos (${state.draftPhotos.size}/${PurchaseValidation.MAX_RECEIPT_PHOTOS})",
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                        if (state.canEdit && state.draftPhotos.size < PurchaseValidation.MAX_RECEIPT_PHOTOS) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { receiptPicker.launchCamera() },
                                    enabled = !state.isBusy,
                                ) { Text("Camera") }
                                OutlinedButton(
                                    onClick = { receiptPicker.launchGallery() },
                                    enabled = !state.isBusy,
                                ) { Text("Gallery") }
                            }
                        }
                        if (state.draftPhotos.isNotEmpty()) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                itemsIndexed(state.draftPhotos, key = { _, p -> p.localId }) { idx, photo ->
                                    FilterChip(
                                        selected = true,
                                        onClick = { viewModel.onIntent(LogPurchaseIntent.RemoveReceiptPhoto(photo.localId)) },
                                        label = { Text("Receipt ${idx + 1} (${photo.bytes.size / 1024} KB)") },
                                        trailingIcon = {
                                            Icon(Icons.Filled.Close, contentDescription = "Remove", modifier = Modifier.size(16.dp))
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (showStoreSheet) {
        ModalBottomSheet(onDismissRequest = { showStoreSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Select Store", style = MaterialTheme.typography.titleLarge)
                if (state.stores.isEmpty()) {
                    Text(
                        "No stores saved yet. Create your first store below.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    state.stores.forEach { store ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.onIntent(LogPurchaseIntent.SelectStore(store))
                                    showStoreSheet = false
                                }
                                .padding(vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column {
                                Text(store.name, style = MaterialTheme.typography.bodyLarge)
                                store.address?.let {
                                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                        HorizontalDivider()
                    }
                }
                TextButton(
                    onClick = {
                        showStoreSheet = false
                        showNewStoreDialog = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Text(" New Store")
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (showNewStoreDialog) {
        var storeName by rememberSaveable { mutableStateOf("") }
        var storeAddress by rememberSaveable { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = {
                if (!state.isBusy) {
                    viewModel.onIntent(LogPurchaseIntent.ClearError)
                    showNewStoreDialog = false
                }
            },
            title = { Text("New Store") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = storeName,
                        onValueChange = { storeName = it },
                        label = { Text("Store name") },
                        singleLine = true,
                        enabled = !state.isBusy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = storeAddress,
                        onValueChange = { storeAddress = it },
                        label = { Text("Address (optional)") },
                        singleLine = true,
                        enabled = !state.isBusy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    state.errorMessage?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.onIntent(LogPurchaseIntent.CreateStoreInline(storeName, storeAddress)) },
                    enabled = !state.isBusy,
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        viewModel.onIntent(LogPurchaseIntent.ClearError)
                        showNewStoreDialog = false
                    },
                    enabled = !state.isBusy,
                ) { Text("Cancel") }
            },
        )
    }

    if (showAddItemSheet) {
        AddPurchaseItemSheet(
            currencyCode = state.currencyCode,
            ingredients = state.ingredients,
            selectedCreatedId = pendingCreatedIngredientId,
            onConsumeCreatedId = { pendingCreatedIngredientId = null },
            isBusy = state.isBusy,
            errorMessage = state.errorMessage,
            onClearError = { viewModel.onIntent(LogPurchaseIntent.ClearError) },
            onCreateIngredient = { name, zone, unit, mode ->
                viewModel.onIntent(LogPurchaseIntent.CreateIngredientInline(name, zone, unit, mode))
            },
            onAddLine = { line ->
                viewModel.onIntent(LogPurchaseIntent.AddLineItem(line))
                showAddItemSheet = false
            },
            onDismiss = {
                viewModel.onIntent(LogPurchaseIntent.ClearError)
                showAddItemSheet = false
            },
        )
    }

    val pendingPurchaseId = savedPurchaseIdPendingWarning
    val warning = clearWarningText
    if (pendingPurchaseId != null && warning != null) {
        AlertDialog(
            onDismissRequest = {
                clearWarningText = null
                savedPurchaseIdPendingWarning = null
                onSaved(PurchaseId(pendingPurchaseId))
            },
            title = { Text("Purchase saved") },
            text = { Text(warning) },
            confirmButton = {
                Button(
                    onClick = {
                        clearWarningText = null
                        savedPurchaseIdPendingWarning = null
                        onSaved(PurchaseId(pendingPurchaseId))
                    },
                ) {
                    Text("View Purchase")
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun AddPurchaseItemSheet(
    currencyCode: String,
    ingredients: List<Ingredient>,
    selectedCreatedId: String?,
    onConsumeCreatedId: () -> Unit,
    isBusy: Boolean,
    errorMessage: String?,
    onClearError: () -> Unit,
    onCreateIngredient: (String, StorageZone, UnitType, TrackingMode) -> Unit,
    onAddLine: (LogPurchaseLineInput) -> Unit,
    onDismiss: () -> Unit,
) {
    val spec = CurrencySpec.fromCode(currencyCode)
    var search by rememberSaveable { mutableStateOf("") }
    var selectedIngredientId by rememberSaveable { mutableStateOf<String?>(null) }
    var showInlineCreate by rememberSaveable { mutableStateOf(false) }

    var newIngName by rememberSaveable { mutableStateOf("") }
    var newIngZoneName by rememberSaveable { mutableStateOf(StorageZone.FRIDGE.name) }
    var newIngUnitName by rememberSaveable { mutableStateOf(UnitType.GRAM.name) }
    var newIngModeName by rememberSaveable { mutableStateOf(TrackingMode.EXACT.name) }

    var priceText by rememberSaveable { mutableStateOf("") }
    var packQtyText by rememberSaveable { mutableStateOf("") }
    var unitName by rememberSaveable { mutableStateOf(UnitType.GRAM.name) }
    var packCountText by rememberSaveable { mutableStateOf("1") }
    var splitBatches by rememberSaveable { mutableStateOf(false) }
    var expiryText by rememberSaveable { mutableStateOf("") }
    var zoneName by rememberSaveable { mutableStateOf(StorageZone.FRIDGE.name) }
    var localError by rememberSaveable { mutableStateOf<String?>(null) }

    val selectedIngredient = ingredients.firstOrNull { it.id.value == selectedIngredientId }

    LaunchedEffect(selectedCreatedId, ingredients) {
        if (selectedCreatedId != null && ingredients.any { it.id.value == selectedCreatedId }) {
            val ing = ingredients.first { it.id.value == selectedCreatedId }
            selectedIngredientId = ing.id.value
            showInlineCreate = false
            zoneName = ing.defaultZone.name
            unitName = (ing.usualPackUnit ?: ing.baseUnit).name
            packQtyText = ing.usualPackQty?.let { QuantityFormatter.formatCompactNumber(it) } ?: ""
            priceText = ""
            packCountText = "1"
            splitBatches = false
            expiryText = ""
            localError = null
            onClearError()
            onConsumeCreatedId()
        }
    }

    val compatibleUnits = remember(selectedIngredient?.baseUnit) {
        val base = selectedIngredient?.baseUnit ?: UnitType.GRAM
        UnitType.entries.filter { it.family == base.family }
    }

    val previewText = remember(priceText, packQtyText, packCountText, unitName, selectedIngredient) {
        val priceMinor = try { spec.parseMajorToMinor(priceText) } catch (_: Exception) { null }
        val packQty = packQtyText.replace(',', '.').toDoubleOrNull()
        val packCount = packCountText.toIntOrNull() ?: 1
        val unit = UnitType.entries.firstOrNull { it.name == unitName }
        if (priceMinor != null && packQty != null && packQty > 0.0 && packCount in 1..20 && unit != null) {
            val totalBase = UnitConverter.toBase(Quantity(packQty * packCount, unit))
            val unitPrice = UnitPriceCalculator.computeUnitPriceMinor(priceMinor, totalBase, unit.family)
            "${Money(unitPrice, currencyCode).format()} / ${unit.pricingReferenceUnit.label}"
        } else {
            null
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(if (showInlineCreate) "New Ingredient" else "Add Purchase Item", style = MaterialTheme.typography.titleLarge)

            (localError ?: errorMessage)?.let { ErrorBanner(it) }

            if (showInlineCreate) {
                OutlinedTextField(
                    value = newIngName,
                    onValueChange = { newIngName = it },
                    label = { Text("Ingredient name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Default zone", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StorageZone.entries.forEach { z ->
                        FilterChip(
                            selected = newIngZoneName == z.name,
                            onClick = { newIngZoneName = z.name },
                            label = { Text(z.name.lowercase().replaceFirstChar { it.uppercase() }) },
                        )
                    }
                }
                Text("Base unit", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(UnitType.GRAM, UnitType.MILLILITER, UnitType.PIECE).forEach { u ->
                        FilterChip(
                            selected = newIngUnitName == u.name,
                            onClick = { newIngUnitName = u.name },
                            label = { Text(u.label) },
                        )
                    }
                }
                Text("Tracking mode", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = newIngModeName == TrackingMode.EXACT.name,
                        onClick = { newIngModeName = TrackingMode.EXACT.name },
                        label = { Text("Exact Qty") },
                    )
                    FilterChip(
                        selected = newIngModeName == TrackingMode.LEVEL.name,
                        onClick = { newIngModeName = TrackingMode.LEVEL.name },
                        label = { Text("Staple Level") },
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { showInlineCreate = false }) { Text("Back") }
                    Button(
                        enabled = !isBusy,
                        onClick = {
                            val zone = StorageZone.entries.firstOrNull { it.name == newIngZoneName } ?: StorageZone.FRIDGE
                            val unit = UnitType.entries.firstOrNull { it.name == newIngUnitName } ?: UnitType.GRAM
                            val mode = TrackingMode.entries.firstOrNull { it.name == newIngModeName } ?: TrackingMode.EXACT
                            onCreateIngredient(newIngName, zone, unit, mode)
                        },
                    ) { Text("Create & Select") }
                }
            } else if (selectedIngredient == null) {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    label = { Text("Search ingredients") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                val filtered = ingredients.filter {
                    search.isBlank() || it.name.contains(search.trim(), ignoreCase = true)
                }.take(12)
                filtered.forEach { ing ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                selectedIngredientId = ing.id.value
                                zoneName = ing.defaultZone.name
                                unitName = (ing.usualPackUnit ?: ing.baseUnit).name
                                packQtyText = ing.usualPackQty?.let { QuantityFormatter.formatCompactNumber(it) } ?: ""
                                priceText = ""
                                packCountText = "1"
                                splitBatches = false
                                expiryText = ""
                                localError = null
                                onClearError()
                            }
                            .padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(ing.name, style = MaterialTheme.typography.bodyLarge)
                        Text(ing.baseUnit.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    HorizontalDivider()
                }
                TextButton(
                    onClick = {
                        newIngName = search.trim()
                        showInlineCreate = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Text(" Create New Ingredient")
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(selectedIngredient.name, style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = { selectedIngredientId = null }) { Text("Change") }
                }
                OutlinedTextField(
                    value = priceText,
                    onValueChange = { priceText = it },
                    label = { Text("Total price paid (${spec.symbol})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = packQtyText,
                        onValueChange = { packQtyText = it },
                        label = { Text("Size / pack") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = packCountText,
                        onValueChange = { packCountText = it.filter(Char::isDigit).take(2) },
                        label = { Text("Packs") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(0.6f),
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    compatibleUnits.forEach { u ->
                        FilterChip(
                            selected = unitName == u.name,
                            onClick = { unitName = u.name },
                            label = { Text(u.label) },
                        )
                    }
                }
                val parsedCount = packCountText.toIntOrNull() ?: 1
                if (parsedCount > 1) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Create separate batches per pack", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = splitBatches, onCheckedChange = { splitBatches = it })
                    }
                }
                previewText?.let {
                    Text("Unit price: $it", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
                OutlinedTextField(
                    value = expiryText,
                    onValueChange = { expiryText = it },
                    label = { Text("Expiry date (YYYY-MM-DD, optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Storage zone", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StorageZone.entries.forEach { z ->
                        FilterChip(
                            selected = zoneName == z.name,
                            onClick = { zoneName = z.name },
                            label = { Text(z.name.lowercase().replaceFirstChar { it.uppercase() }) },
                        )
                    }
                }
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        val priceMinor = try {
                            spec.parseMajorToMinor(priceText)
                        } catch (e: IllegalArgumentException) {
                            localError = e.message
                            return@Button
                        } ?: run {
                            localError = "Enter the price paid (use 0 for free items)."
                            return@Button
                        }
                        val packQty = packQtyText.replace(',', '.').toDoubleOrNull()
                        if (packQty == null || !packQty.isFinite() || packQty <= 0.0) {
                            localError = "Enter a pack size greater than 0."
                            return@Button
                        }
                        val count = packCountText.toIntOrNull() ?: 0
                        if (count !in 1..PurchaseValidation.MAX_PACK_COUNT) {
                            localError = "Pack count must be between 1 and ${PurchaseValidation.MAX_PACK_COUNT}."
                            return@Button
                        }
                        val expiry = when (val res = InventoryValidation.parseOptionalLocalDate(expiryText)) {
                            is AppResult.Success -> res.data
                            is AppResult.Failure -> {
                                localError = res.error.message
                                return@Button
                            }
                        }
                        val unit = UnitType.entries.firstOrNull { it.name == unitName } ?: selectedIngredient.baseUnit
                        val zone = StorageZone.entries.firstOrNull { it.name == zoneName } ?: selectedIngredient.defaultZone
                        onAddLine(
                            LogPurchaseLineInput(
                                ingredientId = selectedIngredient.id,
                                ingredientName = selectedIngredient.name,
                                totalPriceMinor = priceMinor,
                                packQty = packQty,
                                unit = unit,
                                packCount = count,
                                splitBatches = splitBatches && count > 1,
                                expiryDate = expiry,
                                zone = zone,
                            ),
                        )
                    },
                ) {
                    Text("Add to Trip")
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@OptIn(ExperimentalTime::class)
internal fun formatEpochMillisDate(epochMillis: Long): String =
    Instant.fromEpochMilliseconds(epochMillis)
        .toLocalDateTime(TimeZone.currentSystemDefault())
        .date
        .toString()

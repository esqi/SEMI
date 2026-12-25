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
import id.aktiadi.semi.core.domain.CreateIngredientInput
import id.aktiadi.semi.core.domain.ErrorReporter
import id.aktiadi.semi.core.domain.HouseholdRepository
import id.aktiadi.semi.core.domain.InventoryRepository
import id.aktiadi.semi.core.domain.InventoryValidation
import id.aktiadi.semi.core.domain.NoOpAnalyticsTracker
import id.aktiadi.semi.core.domain.NoOpErrorReporter
import id.aktiadi.semi.core.domain.PhotoStorage
import id.aktiadi.semi.core.domain.SessionManager
import id.aktiadi.semi.core.domain.reportIfUnexpected
import id.aktiadi.semi.core.model.ExpiryEvaluator
import id.aktiadi.semi.core.model.ExpiryState
import id.aktiadi.semi.core.model.FreshnessStatus
import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.Ingredient
import id.aktiadi.semi.core.model.IngredientId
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

enum class FridgeStatusFilter { EXPIRING_SOON, LOW_OR_OUT, NEEDS_CHECK }

internal fun Ingredient.isLowOrOut(): Boolean = when (trackingMode) {
    TrackingMode.LEVEL -> stapleLevel == null || stapleLevel == StapleLevel.LOW || stapleLevel == StapleLevel.OUT
    TrackingMode.EXACT -> {
        val threshold = lowStockThreshold
        if (threshold != null) cachedTotalQty <= threshold else cachedTotalQty <= 1e-9
    }
}

data class FridgeState(
    val activeHouseholdId: HouseholdId? = null,
    val ingredients: List<Ingredient> = emptyList(),
    val searchQuery: String = "",
    val selectedZone: StorageZone? = null,
    val statusFilter: FridgeStatusFilter? = null,
    val canEdit: Boolean = false,
    val isBusy: Boolean = false,
    val errorMessage: String? = null,
    val today: LocalDate = todayLocalDate(),
) {
    val visibleIngredients: List<Ingredient>
        get() {
            val query = searchQuery.trim().lowercase()
            return ingredients
                .asSequence()
                .filter { ing -> selectedZone == null || ing.defaultZone == selectedZone }
                .filter { ing -> query.isEmpty() || ing.name.lowercase().contains(query) }
                .filter { ing ->
                    when (statusFilter) {
                        null -> true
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
    data class ToggleStatusFilter(val filter: FridgeStatusFilter) : FridgeIntent
    data class QuickAdjust(val ingredient: Ingredient, val isIncrease: Boolean) : FridgeIntent
    data class SetStapleLevel(val ingredient: Ingredient, val level: StapleLevel) : FridgeIntent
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
        val barcodePhotoBytes: ByteArray? = null,
        val expiryPhotoBytes: ByteArray? = null,
        val kcalText: String = "",
        val sugarText: String = "",
        val sodiumText: String = "",
        val fatText: String = "",
        val proteinText: String = "",
        val carbsText: String = "",
    ) : FridgeIntent
    data object ClearError : FridgeIntent
}

sealed interface FridgeEffect {
    data object IngredientCreated : FridgeEffect
}

@OptIn(ExperimentalCoroutinesApi::class)
class FridgeViewModel(
    private val sessionManager: SessionManager,
    private val householdRepository: HouseholdRepository,
    private val inventoryRepository: InventoryRepository,
    private val photoStorage: PhotoStorage,
    private val analyticsTracker: AnalyticsTracker = NoOpAnalyticsTracker,
    private val errorReporter: ErrorReporter = NoOpErrorReporter,
    private val todayProvider: () -> LocalDate = { todayLocalDate() },
) : MviViewModel<FridgeState, FridgeIntent, FridgeEffect>(FridgeState(today = todayProvider())) {

    init {
        viewModelScope.launch {
            combine(
                sessionManager.currentUserId,
                sessionManager.activeHouseholdId,
            ) { uid, hid -> uid to hid }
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
                    updateState {
                        it.copy(
                            activeHouseholdId = hid,
                            ingredients = list,
                            canEdit = canEdit,
                            today = todayProvider(),
                        )
                    }
                }
        }
    }

    override fun reduce(state: FridgeState, intent: FridgeIntent): FridgeState = when (intent) {
        is FridgeIntent.SearchChanged -> state.copy(searchQuery = intent.query)
        is FridgeIntent.SelectZone -> state.copy(selectedZone = intent.zone)
        is FridgeIntent.ToggleStatusFilter -> state.copy(
            statusFilter = if (state.statusFilter == intent.filter) null else intent.filter,
        )
        FridgeIntent.ClearError -> state.copy(errorMessage = null)
        else -> state
    }

    override fun handleIntent(intent: FridgeIntent) {
        when (intent) {
            is FridgeIntent.QuickAdjust -> quickAdjust(intent.ingredient, intent.isIncrease)
            is FridgeIntent.SetStapleLevel -> setStapleLevel(intent.ingredient, intent.level)
            is FridgeIntent.CreateIngredient -> createIngredient(intent)
            else -> Unit
        }
    }

    private fun quickAdjust(ingredient: Ingredient, isIncrease: Boolean) {
        val current = state.value
        val hid = current.activeHouseholdId ?: return
        if (!current.canEdit || ingredient.trackingMode != TrackingMode.EXACT || current.isBusy) return
        val step = ingredient.baseUnit.quickAdjustStepBaseQty
        val signedDelta = if (isIncrease) step else -step

        updateState { it.copy(isBusy = true, errorMessage = null) }
        viewModelScope.launch {
            when (
                val res = inventoryRepository.adjustStock(
                    householdId = hid,
                    ingredientId = ingredient.id,
                    batchId = null,
                    signedDeltaQty = signedDelta,
                    unit = ingredient.baseUnit,
                    eventType = StockEventType.ADJUST,
                    note = if (isIncrease) "Quick +" else "Quick -",
                )
            ) {
                is AppResult.Success -> {
                    analyticsTracker.logEvent(
                        "ingredient_quick_adjusted",
                        mapOf("direction" to if (isIncrease) "up" else "down", "mode" to ingredient.trackingMode.name),
                    )
                    updateState { it.copy(isBusy = false) }
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "fridge_quick_adjust")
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
                    analyticsTracker.logEvent("staple_level_changed", mapOf("level" to level.name))
                    updateState { it.copy(isBusy = false) }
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

        val initialBatchSpec = if (intent.trackingMode == TrackingMode.EXACT && intent.hasInitialBatch) {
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
            val expiry = when (val parsed = InventoryValidation.parseOptionalLocalDate(intent.initialExpiryText)) {
                is AppResult.Success -> parsed.data
                is AppResult.Failure -> {
                    updateState { s -> s.copy(errorMessage = parsed.error.message) }
                    return
                }
            }
            Triple(qty, intent.initialUnit, expiry)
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

                val input = CreateIngredientInput(
                    name = intent.name,
                    defaultZone = intent.defaultZone,
                    trackingMode = intent.trackingMode,
                    baseUnit = intent.baseUnit,
                    stapleLevel = if (intent.trackingMode == TrackingMode.LEVEL) intent.stapleLevel else null,
                    lowStockThreshold = threshold,
                    usualPackQty = packQty,
                    usualPackUnit = packUnit,
                    initialBatch = initialBatchSpec?.let { (qty, unit, expiry) ->
                        BatchInput(
                            zone = intent.defaultZone,
                            qty = qty,
                            unit = unit,
                            expiryDate = expiry,
                            barcodePhotoId = barcodePhotoId,
                            expiryPhotoId = expiryPhotoId,
                        )
                    },
                    nutritionPer100Unit = nutrition,
                )

                when (val res = inventoryRepository.createIngredient(hid, input)) {
                    is AppResult.Success -> {
                        committed = true
                        analyticsTracker.logEvent(
                            "ingredient_created",
                            mapOf(
                                "mode" to intent.trackingMode.name,
                                "zone" to intent.defaultZone.name,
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
                        uploadedPhotoIds.forEach { photoStorage.deletePhoto(hid, it) }
                    }
                }
            }
        }
    }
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
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FridgeScreen(
    onOpenIngredient: (IngredientId) -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: FridgeViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var showAddSheet by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                FridgeEffect.IngredientCreated -> showAddSheet = false
            }
        }
    }

    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
        topBar = {
            TopAppBar(
                title = { Text("Fridge & Pantry") },
                windowInsets = TopAppBarDefaults.windowInsets.union(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal),
                ),
            )
        },
        floatingActionButton = {
            if (state.canEdit) {
                FloatingActionButton(
                    onClick = {
                        viewModel.onIntent(FridgeIntent.ClearError)
                        showAddSheet = true
                    },
                ) {
                    Icon(Icons.Filled.Add, contentDescription = "Add ingredient")
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            state.errorMessage?.takeIf { !showAddSheet }?.let { ErrorBanner(it) }

            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = { viewModel.onIntent(FridgeIntent.SearchChanged(it)) },
                placeholder = { Text("Search ingredients...") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (state.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { viewModel.onIntent(FridgeIntent.SearchChanged("")) }) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = state.selectedZone == null,
                    onClick = { viewModel.onIntent(FridgeIntent.SelectZone(null)) },
                    label = { Text("All") },
                )
                StorageZone.entries.forEach { zone ->
                    FilterChip(
                        selected = state.selectedZone == zone,
                        onClick = { viewModel.onIntent(FridgeIntent.SelectZone(zone)) },
                        label = { Text(zone.displayLabel()) },
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = state.statusFilter == FridgeStatusFilter.EXPIRING_SOON,
                    onClick = { viewModel.onIntent(FridgeIntent.ToggleStatusFilter(FridgeStatusFilter.EXPIRING_SOON)) },
                    label = { Text("Expiring Soon") },
                )
                FilterChip(
                    selected = state.statusFilter == FridgeStatusFilter.LOW_OR_OUT,
                    onClick = { viewModel.onIntent(FridgeIntent.ToggleStatusFilter(FridgeStatusFilter.LOW_OR_OUT)) },
                    label = { Text("Low & Out") },
                )
                FilterChip(
                    selected = state.statusFilter == FridgeStatusFilter.NEEDS_CHECK,
                    onClick = { viewModel.onIntent(FridgeIntent.ToggleStatusFilter(FridgeStatusFilter.NEEDS_CHECK)) },
                    label = { Text("Needs Check") },
                )
            }

            val items = state.visibleIngredients
            if (items.isEmpty()) {
                val hasFilters = state.searchQuery.isNotBlank() || state.selectedZone != null || state.statusFilter != null
                EmptyStateView(
                    title = if (hasFilters) "No matching ingredients" else "No ingredients yet",
                    subtitle = if (hasFilters) {
                        "Try clearing your search or filter chips."
                    } else {
                        "Tap + to add fridge, freezer, or pantry items with expiry dates and barcode/expiry photos."
                    },
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(items, key = { it.id.value }) { ingredient ->
                        IngredientCard(
                            ingredient = ingredient,
                            today = state.today,
                            canEdit = state.canEdit,
                            isBusy = state.isBusy,
                            onClick = { onOpenIngredient(ingredient.id) },
                            onQuickAdjust = { up -> viewModel.onIntent(FridgeIntent.QuickAdjust(ingredient, up)) },
                            onSetLevel = { lvl -> viewModel.onIntent(FridgeIntent.SetStapleLevel(ingredient, lvl)) },
                        )
                    }
                    item { Spacer(Modifier.height(72.dp)) }
                }
            }
        }
    }

    if (showAddSheet) {
        AddIngredientSheet(
            isBusy = state.isBusy,
            errorMessage = state.errorMessage,
            onDismiss = {
                if (!state.isBusy) {
                    viewModel.onIntent(FridgeIntent.ClearError)
                    showAddSheet = false
                }
            },
            onSubmit = { intent -> viewModel.onIntent(intent) },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IngredientCard(
    ingredient: Ingredient,
    today: LocalDate,
    canEdit: Boolean,
    isBusy: Boolean,
    onClick: () -> Unit,
    onQuickAdjust: (Boolean) -> Unit,
    onSetLevel: (StapleLevel) -> Unit,
) {
    val expiry = ExpiryEvaluator.evaluate(ingredient.nearestExpiry, today)
    val stepLabel = QuantityFormatter.formatCompactNumber(ingredient.baseUnit.quickAdjustStepBaseQty) +
        " " + ingredient.baseUnit.label

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(ingredient.name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = ingredient.defaultZone.displayLabel(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (ingredient.trackingMode == TrackingMode.EXACT) {
                    Text(
                        text = QuantityFormatter.formatPretty(ingredient.cachedTotalQty, ingredient.baseUnit),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                expiry.badgeStatus?.let { badgeStatus ->
                    ExpiryBadge(label = expiry.label, status = badgeStatus)
                }
                if (ingredient.needsReconciliation) {
                    ExpiryBadge(label = "Needs Check", status = FreshnessStatus.EAT_TODAY)
                }
                if (ingredient.trackingMode == TrackingMode.EXACT && ingredient.isLowOrOut()) {
                    StatusPill(
                        label = if (ingredient.cachedTotalQty <= 1e-9) "Out of stock" else "Low stock",
                        isError = ingredient.cachedTotalQty <= 1e-9,
                    )
                }
            }

            if (ingredient.trackingMode == TrackingMode.EXACT && canEdit) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) {
                    OutlinedButton(
                        onClick = { onQuickAdjust(false) },
                        enabled = !isBusy,
                    ) {
                        Text("- $stepLabel")
                    }
                    OutlinedButton(
                        onClick = { onQuickAdjust(true) },
                        enabled = !isBusy,
                    ) {
                        Text("+ $stepLabel")
                    }
                }
            } else if (ingredient.trackingMode == TrackingMode.LEVEL) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StapleLevel.entries.forEach { level ->
                        FilterChip(
                            selected = ingredient.stapleLevel == level,
                            onClick = { if (canEdit) onSetLevel(level) },
                            enabled = canEdit && !isBusy,
                            label = { Text(level.name.lowercase().replaceFirstChar(Char::uppercase)) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusPill(label: String, isError: Boolean) {
    val color = if (isError) SemiThemeTokens.semantics.dangerRed else SemiThemeTokens.semantics.warnAmber
    Surface(
        shape = MaterialTheme.shapes.small,
        color = color.copy(alpha = 0.14f),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = color,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun AddIngredientSheet(
    isBusy: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onSubmit: (FridgeIntent.CreateIngredient) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var zone by remember { mutableStateOf(StorageZone.FRIDGE) }
    var mode by remember { mutableStateOf(TrackingMode.EXACT) }
    var baseUnit by remember { mutableStateOf(UnitType.GRAM) }
    var stapleLevel by remember { mutableStateOf(StapleLevel.FULL) }
    var lowStockText by remember { mutableStateOf("") }
    var packQtyText by remember { mutableStateOf("") }
    var packUnit by remember { mutableStateOf(UnitType.GRAM) }
    var addInitialBatch by remember { mutableStateOf(true) }
    var initialQtyText by remember { mutableStateOf("") }
    var initialUnit by remember { mutableStateOf(UnitType.GRAM) }
    var initialExpiryText by remember { mutableStateOf("") }
    var barcodeBytes by remember { mutableStateOf<ByteArray?>(null) }
    var expiryBytes by remember { mutableStateOf<ByteArray?>(null) }
    var kcalText by rememberSaveable { mutableStateOf("") }
    var sugarText by rememberSaveable { mutableStateOf("") }
    var sodiumText by rememberSaveable { mutableStateOf("") }
    var fatText by rememberSaveable { mutableStateOf("") }
    var proteinText by rememberSaveable { mutableStateOf("") }
    var carbsText by rememberSaveable { mutableStateOf("") }
    var showNutrition by rememberSaveable { mutableStateOf(false) }
    var localPhotoError by remember { mutableStateOf<String?>(null) }
    var activePhotoTarget by rememberSaveable { mutableStateOf("barcode") }

    val compatibleUnits = remember(baseUnit) {
        UnitType.entries.filter { it.family == baseUnit.family }
    }

    val photoLauncher = rememberPhotoPickerLauncher(
        onPhotoSelected = { bytes ->
            localPhotoError = null
            if (activePhotoTarget == "barcode") barcodeBytes = bytes else expiryBytes = bytes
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
            Text("Add Ingredient", style = MaterialTheme.typography.titleLarge)

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Ingredient name (e.g. Milk, Salt)") },
                singleLine = true,
                enabled = !isBusy,
                modifier = Modifier.fillMaxWidth(),
            )

            Text("Default storage zone", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StorageZone.entries.forEach { z ->
                    FilterChip(
                        selected = zone == z,
                        onClick = { zone = z },
                        label = { Text(z.displayLabel()) },
                        enabled = !isBusy,
                    )
                }
            }

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                TrackingMode.entries.forEachIndexed { idx, m ->
                    SegmentedButton(
                        shape = SegmentedButtonDefaults.itemShape(idx, TrackingMode.entries.size),
                        selected = mode == m,
                        enabled = !isBusy,
                        onClick = { mode = m },
                    ) {
                        Text(if (m == TrackingMode.EXACT) "Exact (Qty)" else "Level (Staple)")
                    }
                }
            }

            if (mode == TrackingMode.EXACT) {
                Text("Base unit", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(UnitType.GRAM, UnitType.MILLILITER, UnitType.PIECE).forEach { u ->
                        FilterChip(
                            selected = baseUnit == u,
                            onClick = {
                                baseUnit = u
                                packUnit = u
                                initialUnit = u
                            },
                            label = { Text(u.label) },
                            enabled = !isBusy,
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = lowStockText,
                        onValueChange = { lowStockText = it },
                        label = { Text("Low alert (${baseUnit.label}, opt.)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        enabled = !isBusy,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = packQtyText,
                        onValueChange = { packQtyText = it },
                        label = { Text("Usual pack (opt.)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        enabled = !isBusy,
                        modifier = Modifier.weight(1f),
                    )
                }

                if (packQtyText.isNotBlank()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        compatibleUnits.forEach { u ->
                            FilterChip(
                                selected = packUnit == u,
                                onClick = { packUnit = u },
                                label = { Text(u.label) },
                                enabled = !isBusy,
                            )
                        }
                    }
                }

                HorizontalDivider()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Add starting stock batch", style = MaterialTheme.typography.titleSmall)
                    FilterChip(
                        selected = addInitialBatch,
                        onClick = { addInitialBatch = !addInitialBatch },
                        label = { Text(if (addInitialBatch) "Yes" else "Skip") },
                        enabled = !isBusy,
                    )
                }

                if (addInitialBatch) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = initialQtyText,
                            onValueChange = { initialQtyText = it },
                            label = { Text("Qty") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            enabled = !isBusy,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = initialExpiryText,
                            onValueChange = { initialExpiryText = it },
                            label = { Text("Expiry YYYY-MM-DD") },
                            singleLine = true,
                            enabled = !isBusy,
                            modifier = Modifier.weight(1.3f),
                        )
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        compatibleUnits.forEach { u ->
                            FilterChip(
                                selected = initialUnit == u,
                                onClick = { initialUnit = u },
                                label = { Text(u.label) },
                                enabled = !isBusy,
                            )
                        }
                    }
                    PhotoAttachmentRow(
                        label = "Barcode photo (optional)",
                        hasPhoto = barcodeBytes != null,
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
                        onRemovePhoto = { barcodeBytes = null },
                    )
                    PhotoAttachmentRow(
                        label = "Expiry label photo (optional)",
                        hasPhoto = expiryBytes != null,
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
                        onRemovePhoto = { expiryBytes = null },
                    )
                }
            } else {
                Text("Initial staple level", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StapleLevel.entries.forEach { lvl ->
                        FilterChip(
                            selected = stapleLevel == lvl,
                            onClick = { stapleLevel = lvl },
                            label = { Text(lvl.name.lowercase().replaceFirstChar(Char::uppercase)) },
                            enabled = !isBusy,
                        )
                    }
                }
            }

            (localPhotoError ?: errorMessage)?.let { ErrorBanner(it) }

            OptionalNutritionFields(
                baseUnit = baseUnit,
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

            Button(
                onClick = {
                    onSubmit(
                        FridgeIntent.CreateIngredient(
                            name = name,
                            defaultZone = zone,
                            trackingMode = mode,
                            baseUnit = baseUnit,
                            stapleLevel = stapleLevel,
                            lowStockThresholdText = lowStockText,
                            usualPackQtyText = packQtyText,
                            usualPackUnit = packUnit,
                            hasInitialBatch = addInitialBatch,
                            initialQtyText = initialQtyText,
                            initialUnit = initialUnit,
                            initialExpiryText = initialExpiryText,
                            barcodePhotoBytes = barcodeBytes,
                            expiryPhotoBytes = expiryBytes,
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
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (isBusy) "Saving..." else "Save Ingredient")
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

internal fun StorageZone.displayLabel(): String =
    name.lowercase().replaceFirstChar(Char::uppercase)

internal fun parseOptionalNutrition(
    kcalText: String,
    sugarText: String,
    sodiumText: String,
    fatText: String,
    proteinText: String,
    carbsText: String,
): AppResult<NutritionMetrics?> {
    fun parse(raw: String, label: String): AppResult<Double?> =
        InventoryValidation.parseOptionalPositiveDouble(raw, label)

    val kcal = when (val r = parse(kcalText, "kcal")) {
        is AppResult.Success -> r.data
        is AppResult.Failure -> return r
    }
    val sugar = when (val r = parse(sugarText, "sugar")) {
        is AppResult.Success -> r.data
        is AppResult.Failure -> return r
    }
    val sodium = when (val r = parse(sodiumText, "sodium")) {
        is AppResult.Success -> r.data
        is AppResult.Failure -> return r
    }
    val fat = when (val r = parse(fatText, "fat")) {
        is AppResult.Success -> r.data
        is AppResult.Failure -> return r
    }
    val protein = when (val r = parse(proteinText, "protein")) {
        is AppResult.Success -> r.data
        is AppResult.Failure -> return r
    }
    val carbs = when (val r = parse(carbsText, "carbs")) {
        is AppResult.Success -> r.data
        is AppResult.Failure -> return r
    }
    val metrics = NutritionMetrics(
        kcal = kcal,
        sugarGrams = sugar,
        sodiumMg = sodium,
        fatGrams = fat,
        proteinGrams = protein,
        carbsGrams = carbs,
    )
    InventoryValidation.validateNutrition(metrics)?.let { return AppResult.Failure(it) }
    return AppResult.Success(metrics.takeIf { it.hasAnyMetric })
}

@Composable
internal fun OptionalNutritionFields(
    baseUnit: UnitType,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    kcalText: String,
    onKcalChange: (String) -> Unit,
    sugarText: String,
    onSugarChange: (String) -> Unit,
    sodiumText: String,
    onSodiumChange: (String) -> Unit,
    fatText: String,
    onFatChange: (String) -> Unit,
    proteinText: String,
    onProteinChange: (String) -> Unit,
    carbsText: String,
    onCarbsChange: (String) -> Unit,
    enabled: Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = onToggleExpanded, enabled = enabled) {
            Text(
                if (expanded) "Hide nutrition per 100 ${baseUnit.label}"
                else "+ Nutrition per 100 ${baseUnit.label} (optional)",
            )
        }
        if (expanded) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = kcalText,
                    onValueChange = onKcalChange,
                    label = { Text("kcal") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    enabled = enabled,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = sugarText,
                    onValueChange = onSugarChange,
                    label = { Text("Sugar (g)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    enabled = enabled,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = sodiumText,
                    onValueChange = onSodiumChange,
                    label = { Text("Sodium (mg)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    enabled = enabled,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = fatText,
                    onValueChange = onFatChange,
                    label = { Text("Fat (g)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    enabled = enabled,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = proteinText,
                    onValueChange = onProteinChange,
                    label = { Text("Protein (g)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    enabled = enabled,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = carbsText,
                    onValueChange = onCarbsChange,
                    label = { Text("Carbs (g)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    enabled = enabled,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

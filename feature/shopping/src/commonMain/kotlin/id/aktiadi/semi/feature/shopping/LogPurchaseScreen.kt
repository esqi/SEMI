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
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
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
import id.aktiadi.semi.core.model.TrackingMode
import id.aktiadi.semi.core.model.UnitConverter
import id.aktiadi.semi.core.model.UnitPriceCalculator
import id.aktiadi.semi.core.model.UnitType
import id.aktiadi.semi.core.model.todayLocalDate
import id.aktiadi.semi.core.ui.components.CoachMarkEffect
import id.aktiadi.semi.core.ui.components.EmptyStateView
import id.aktiadi.semi.core.ui.components.ErrorBanner
import id.aktiadi.semi.core.ui.components.MoneyText
import id.aktiadi.semi.core.ui.components.SemiDatePickerField
import id.aktiadi.semi.core.ui.components.coachMarkTarget
import id.aktiadi.semi.core.ui.mvi.MviViewModel
import id.aktiadi.semi.core.ui.platform.CoachMarkId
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LogPurchaseScreen(
    onBack: () -> Unit,
    onSaved: (PurchaseId) -> Unit,
    fromShoppingTrip: Boolean = false,
    editPurchaseId: PurchaseId? = null,
    modifier: Modifier = Modifier,
    viewModel: LogPurchaseViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val taxCalc = remember(state.draftLines, state.taxMode, state.taxInputText, state.currencyCode) {
        state.taxCalculation
    }
    val allocation = taxCalc.allocation
    val isEditMode = editPurchaseId != null || state.editingPurchaseId != null
    var showStoreSheet by rememberSaveable { mutableStateOf(false) }
    var showNewStoreDialog by rememberSaveable { mutableStateOf(false) }
    var showAddItemSheet by rememberSaveable { mutableStateOf(false) }
    var editingLineIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    var pendingCreatedIngredientId by rememberSaveable { mutableStateOf<String?>(null) }
    var savedPurchaseIdPendingWarning by rememberSaveable { mutableStateOf<String?>(null) }
    var clearWarningText by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(state.activeHouseholdId) {
        showAddItemSheet = false
        editingLineIndex = null
    }

    LaunchedEffect(editPurchaseId, fromShoppingTrip, state.activeHouseholdId) {
        if (state.activeHouseholdId == null) return@LaunchedEffect
        if (editPurchaseId != null) {
            viewModel.onIntent(LogPurchaseIntent.LoadForEdit(editPurchaseId))
        } else if (fromShoppingTrip) {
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
                title = { Text(if (isEditMode) "Edit Purchase" else "Log Purchase") },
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
                if (allocation.totalTaxMinor > 0L) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Subtotal ${Money(allocation.subtotalMinor, state.currencyCode).format()} + Tax ${Money(allocation.totalTaxMinor, state.currencyCode).format()}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Total (${state.draftLines.size} items)", style = MaterialTheme.typography.titleMedium)
                    MoneyText(Money(allocation.grandTotalMinor, state.currencyCode))
                }
                Button(
                    onClick = { viewModel.onIntent(LogPurchaseIntent.SavePurchase) },
                    enabled = state.canEdit && !state.isBusy && !state.isLoadingPurchase && !state.editLoadFailed && state.draftLines.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (state.isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        Text(if (isEditMode) "Save Changes" else "Save Purchase")
                    }
                }
            }
        },
    ) { innerPadding ->
        if (state.isLoadingPurchase) {
            Box(
                modifier = Modifier.fillMaxSize().padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }
        if (state.editLoadFailed) {
            Column(
                modifier = Modifier.fillMaxSize().padding(innerPadding),
            ) {
                EmptyStateView(
                    title = "Purchase not found",
                    subtitle = "This purchase may have been deleted or could not be loaded.",
                    actionLabel = "Go Back",
                    onAction = onBack,
                )
            }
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
                    ErrorBanner(if (isEditMode) "View-only members cannot edit purchases." else "View-only members cannot log purchases.")
                }
            }

            if (isEditMode) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = state.canEdit && !state.isBusy) {
                                    viewModel.onIntent(LogPurchaseIntent.SetSyncLinkedBatches(!state.syncLinkedBatches))
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = state.syncLinkedBatches,
                                onCheckedChange = {
                                    viewModel.onIntent(LogPurchaseIntent.SetSyncLinkedBatches(it))
                                },
                                enabled = state.canEdit && !state.isBusy,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "Replace linked fridge stock batches",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Text(
                                    "Off by default to keep current stock, consumed quantities, and batch photos intact. Turn on only to replace all linked batches.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            // Store & Date card
            item {
                CoachMarkEffect(id = CoachMarkId.PURCHASE_PACK_PHOTO, condition = state.canEdit)
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .coachMarkTarget(CoachMarkId.PURCHASE_PACK_PHOTO),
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
                        SemiDatePickerField(
                            value = state.purchaseDateText,
                            onValueChange = { viewModel.onIntent(LogPurchaseIntent.PurchaseDateChanged(it)) },
                            label = "Purchase date",
                            clearable = false,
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
                        onClick = {
                            editingLineIndex = null
                            showAddItemSheet = true
                        },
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
                itemsIndexed(
                    items = state.draftLines,
                    key = { index, line -> "${line.ingredientId.value}-${line.packQty}-${line.unit.name}-${line.totalPriceMinor}-$index" },
                    contentType = { _, _ -> "draft_line" },
                ) { index, line ->
                    val taxLine = allocation.lines.getOrNull(index)
                    val effectivePriceMinor = taxLine?.finalPriceMinor ?: line.totalPriceMinor
                    val totalQty = line.packQty * line.packCount
                    val totalBase = UnitConverter.toBase(Quantity(totalQty, line.unit))
                    val unitPrice = UnitPriceCalculator.computeUnitPriceMinor(
                        totalPriceMinor = effectivePriceMinor,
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
                    val linePhotos = state.photosForLine(index)
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = state.canEdit && !state.isBusy) {
                                editingLineIndex = index
                                showAddItemSheet = true
                            },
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
                                        if (state.taxMode != PurchaseTaxMode.NONE && line.isTaxExempt) append(" • Tax-exempt")
                                        if (linePhotos.barcodeBytes != null || line.barcodePhotoId != null) append(" • Barcode photo")
                                        if (linePhotos.expiryBytes != null || line.expiryPhotoId != null) append(" • Expiry photo")
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (state.taxMode != PurchaseTaxMode.NONE && !line.isTaxExempt && taxLine != null && taxLine.taxMinor > 0L) {
                                    Text(
                                        text = "Pre-tax ${Money(line.totalPriceMinor, state.currencyCode).format()} + ${Money(taxLine.taxMinor, state.currencyCode).format()} tax",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Text(
                                    text = "${Money(unitPrice, state.currencyCode).format()} / $refLabel",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                MoneyText(Money(effectivePriceMinor, state.currencyCode))
                                IconButton(
                                    onClick = {
                                        editingLineIndex = index
                                        showAddItemSheet = true
                                    },
                                    enabled = state.canEdit && !state.isBusy,
                                ) {
                                    Icon(
                                        Icons.Filled.Edit,
                                        contentDescription = "Edit item",
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        val currentEditIdx = editingLineIndex
                                        if (currentEditIdx != null) {
                                            if (currentEditIdx == index) editingLineIndex = null
                                            else if (currentEditIdx > index) editingLineIndex = currentEditIdx - 1
                                        }
                                        viewModel.onIntent(LogPurchaseIntent.RemoveLineItem(index))
                                    },
                                    enabled = state.canEdit && !state.isBusy,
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

            // Purchase-wide tax card
            item(contentType = "tax_card") {
                PurchaseTaxCard(
                    state = state,
                    taxCalc = taxCalc,
                    onSelectMode = { viewModel.onIntent(LogPurchaseIntent.SetTaxMode(it)) },
                    onSelectQuickPercent = { viewModel.onIntent(LogPurchaseIntent.SelectQuickTaxPercent(it)) },
                    onTaxInputChanged = { viewModel.onIntent(LogPurchaseIntent.TaxInputChanged(it)) },
                )
            }

            // Receipt photos card
            item(contentType = "receipt_photos") {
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
                                "Receipt Photos (${state.totalReceiptPhotoCount}/${PurchaseValidation.MAX_RECEIPT_PHOTOS})",
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                        if (state.canEdit && state.totalReceiptPhotoCount < PurchaseValidation.MAX_RECEIPT_PHOTOS) {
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
                        if (state.existingReceiptPhotoIds.isNotEmpty() || state.draftPhotos.isNotEmpty()) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                itemsIndexed(
                                    items = state.existingReceiptPhotoIds,
                                    key = { _, p -> "existing-${p.value}" },
                                    contentType = { _, _ -> "existing_photo" },
                                ) { idx, photoId ->
                                    FilterChip(
                                        selected = true,
                                        onClick = {
                                            if (state.canEdit && !state.isBusy) {
                                                viewModel.onIntent(LogPurchaseIntent.RemoveExistingReceiptPhoto(photoId))
                                            }
                                        },
                                        label = { Text("Saved Receipt ${idx + 1}") },
                                        trailingIcon = {
                                            Icon(Icons.Filled.Close, contentDescription = "Remove", modifier = Modifier.size(16.dp))
                                        },
                                    )
                                }
                                itemsIndexed(
                                    items = state.draftPhotos,
                                    key = { _, p -> "new-${p.localId}" },
                                    contentType = { _, _ -> "draft_photo" },
                                ) { idx, photo ->
                                    FilterChip(
                                        selected = true,
                                        onClick = { viewModel.onIntent(LogPurchaseIntent.RemoveReceiptPhoto(photo.localId)) },
                                        label = { Text("New Receipt ${idx + 1} (${photo.bytes.size / 1024} KB)") },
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
        val safeEditIndex = editingLineIndex?.takeIf { it in state.draftLines.indices }
        val editingLine = safeEditIndex?.let { state.draftLines[it] }
        val editingPhotos = safeEditIndex?.let { state.photosForLine(it) }
        AddPurchaseItemSheet(
            currencyCode = state.currencyCode,
            ingredients = state.ingredients,
            canonicalCatalog = state.canonicalCatalog,
            selectedCreatedId = pendingCreatedIngredientId,
            onConsumeCreatedId = { pendingCreatedIngredientId = null },
            isBusy = state.isBusy,
            errorMessage = state.errorMessage,
            onClearError = { viewModel.onIntent(LogPurchaseIntent.ClearError) },
            onCreateIngredient = { intent ->
                viewModel.onIntent(intent)
            },
            purchaseDateText = state.purchaseDateText,
            editingLine = editingLine,
            initialBarcodeBytes = editingPhotos?.barcodeBytes,
            initialExpiryBytes = editingPhotos?.expiryBytes,
            onSaveLine = { line, barcodeBytes, expiryBytes ->
                if (safeEditIndex != null) {
                    viewModel.onIntent(
                        LogPurchaseIntent.UpdateLineItem(
                            index = safeEditIndex,
                            line = line,
                            barcodePhotoBytes = barcodeBytes,
                            expiryPhotoBytes = expiryBytes,
                        ),
                    )
                } else {
                    viewModel.onIntent(
                        LogPurchaseIntent.AddLineItem(
                            line = line,
                            barcodePhotoBytes = barcodeBytes,
                            expiryPhotoBytes = expiryBytes,
                        ),
                    )
                }
                editingLineIndex = null
                showAddItemSheet = false
            },
            onDismiss = {
                viewModel.onIntent(LogPurchaseIntent.ClearError)
                editingLineIndex = null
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PurchaseTaxCard(
    state: LogPurchaseState,
    taxCalc: TaxCalculationPreview,
    onSelectMode: (PurchaseTaxMode) -> Unit,
    onSelectQuickPercent: (Int) -> Unit,
    onTaxInputChanged: (String) -> Unit,
) {
    val spec = CurrencySpec.fromCode(state.currencyCode)
    val enabled = state.canEdit && !state.isBusy

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Purchase-Wide Tax", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Apply tax across all taxable items. Item prices recalculate on save.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = state.taxMode == PurchaseTaxMode.NONE,
                    onClick = { onSelectMode(PurchaseTaxMode.NONE) },
                    enabled = enabled,
                    label = { Text("None") },
                )
                FilterChip(
                    selected = state.taxMode == PurchaseTaxMode.PERCENTAGE,
                    onClick = { onSelectMode(PurchaseTaxMode.PERCENTAGE) },
                    enabled = enabled,
                    label = { Text("% Rate") },
                )
                FilterChip(
                    selected = state.taxMode == PurchaseTaxMode.FIXED_AMOUNT,
                    onClick = { onSelectMode(PurchaseTaxMode.FIXED_AMOUNT) },
                    enabled = enabled,
                    label = { Text("Fixed Amount") },
                )
            }
            when (state.taxMode) {
                PurchaseTaxMode.NONE -> Unit
                PurchaseTaxMode.PERCENTAGE -> {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PurchaseTaxCalculator.QUICK_PERCENT_RATES.forEach { pct ->
                            FilterChip(
                                selected = state.taxInputText.trim().removeSuffix("%").trim() == pct.toString(),
                                onClick = { onSelectQuickPercent(pct) },
                                enabled = enabled,
                                label = { Text("$pct%") },
                            )
                        }
                    }
                    OutlinedTextField(
                        value = state.taxInputText,
                        onValueChange = onTaxInputChanged,
                        label = { Text("Tax rate (%)") },
                        suffix = { Text("%") },
                        singleLine = true,
                        enabled = enabled,
                        isError = taxCalc.inputError != null,
                        supportingText = {
                            val helper = taxCalc.inputError
                                ?: if (taxCalc.allocation.totalTaxMinor > 0L) {
                                    "Tax: ${Money(taxCalc.allocation.totalTaxMinor, state.currencyCode).format()}"
                                } else {
                                    "Enter custom rate or pick a quick preset"
                                }
                            Text(helper)
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                PurchaseTaxMode.FIXED_AMOUNT -> {
                    OutlinedTextField(
                        value = state.taxInputText,
                        onValueChange = onTaxInputChanged,
                        label = { Text("Tax amount (${spec.symbol})") },
                        singleLine = true,
                        enabled = enabled,
                        isError = taxCalc.inputError != null,
                        supportingText = {
                            val helper = taxCalc.inputError
                                ?: if (taxCalc.allocation.totalTaxMinor > 0L) {
                                    "Tax: ${Money(taxCalc.allocation.totalTaxMinor, state.currencyCode).format()} (distributed proportionally)"
                                } else {
                                    "Distributed proportionally across taxable items"
                                }
                            Text(helper)
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = if (spec.minorDigits == 0) KeyboardType.Number else KeyboardType.Decimal,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

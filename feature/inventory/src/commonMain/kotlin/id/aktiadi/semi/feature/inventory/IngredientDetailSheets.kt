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
import id.aktiadi.semi.core.model.IngredientCategory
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
import id.aktiadi.semi.core.model.formatEpochMillisDate
import id.aktiadi.semi.core.model.todayLocalDate
import id.aktiadi.semi.core.ui.components.EmptyStateView
import id.aktiadi.semi.core.ui.components.ErrorBanner
import id.aktiadi.semi.core.ui.components.ExpiryBadge
import id.aktiadi.semi.core.ui.components.IngredientCategoryPicker
import id.aktiadi.semi.core.ui.components.MoneyText
import id.aktiadi.semi.core.ui.components.OptionalNutritionFields
import id.aktiadi.semi.core.ui.components.PhotoAttachmentRow
import id.aktiadi.semi.core.ui.components.PhotoViewerDialog
import id.aktiadi.semi.core.ui.components.SemiDatePickerField
import id.aktiadi.semi.core.ui.components.SuggestedExpiryChip
import id.aktiadi.semi.core.ui.mvi.MviViewModel
import id.aktiadi.semi.core.ui.platform.rememberPhotoPickerLauncher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import id.aktiadi.semi.core.model.CanonicalIngredient
import id.aktiadi.semi.core.model.CanonicalIngredientCatalog
import id.aktiadi.semi.core.model.CanonicalIngredientId
import id.aktiadi.semi.core.model.IngredientForm
import id.aktiadi.semi.core.model.displayLabel
import id.aktiadi.semi.core.ui.components.CanonicalMatchSuggestions
import id.aktiadi.semi.core.ui.components.IngredientFormPicker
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EditIngredientDialog(
    ingredient: Ingredient,
    canonicalCatalog: List<CanonicalIngredient> = CanonicalIngredientCatalog.BUILT_IN_INGREDIENTS,
    isBusy: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onSave: (IngredientDetailIntent.UpdateIngredient) -> Unit,
) {
    var name by remember { mutableStateOf(ingredient.name) }
    var categoryName by rememberSaveable(ingredient.id.value) { mutableStateOf(ingredient.category.name) }
    val category = IngredientCategory.entries.firstOrNull { it.name == categoryName } ?: IngredientCategory.OTHER
    var formName by rememberSaveable(ingredient.id.value) { mutableStateOf(ingredient.form.name) }
    val form = IngredientForm.entries.firstOrNull { it.name == formName } ?: IngredientForm.OTHER
    var canonicalIdValue by rememberSaveable(ingredient.id.value) { mutableStateOf(ingredient.canonicalIngredientId?.value) }
    val canonicalId = canonicalIdValue?.let(::CanonicalIngredientId)
    val linkedCanonical = canonicalId?.let { cid ->
        CanonicalIngredientCatalog.findById(cid, canonicalCatalog)
    }
    val linkedLabel = when {
        linkedCanonical != null -> "${linkedCanonical.canonicalName} (${linkedCanonical.form.displayLabel})"
        canonicalId != null -> canonicalId.value
        else -> null
    }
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
                CanonicalMatchSuggestions(
                    query = name,
                    selectedForm = form,
                    linkedLabel = linkedLabel,
                    catalog = canonicalCatalog,
                    enabled = !isBusy,
                    onLink = { canonical ->
                        canonicalIdValue = canonical.id.value
                        formName = canonical.form.name
                        if (category == IngredientCategory.OTHER) {
                            categoryName = canonical.category.name
                        }
                    },
                    onUnlink = { canonicalIdValue = null },
                )
                IngredientCategoryPicker(
                    selected = category,
                    onSelect = { categoryName = it.name },
                    enabled = !isBusy,
                )
                IngredientFormPicker(
                    selected = form,
                    onSelect = { selectedForm ->
                        if (selectedForm != form) {
                            canonicalIdValue = null
                        }
                        formName = selectedForm.name
                    },
                    enabled = !isBusy,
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
                            category = category,
                            form = form,
                            canonicalIngredientId = canonicalId,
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
internal fun BatchEditorSheet(
    baseUnit: UnitType,
    defaultZone: StorageZone,
    category: IngredientCategory,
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

            OutlinedTextField(
                value = qtyText,
                onValueChange = { qtyText = it },
                label = { Text("Quantity") },
                singleLine = true,
                enabled = !isBusy,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
            )
            SemiDatePickerField(
                value = expiryText,
                onValueChange = { expiryText = it },
                label = "Expiry date (optional)",
                clearable = true,
                enabled = !isBusy,
                modifier = Modifier.fillMaxWidth(),
            )
            SuggestedExpiryChip(
                baseDate = todayLocalDate(),
                category = category,
                zone = zone,
                currentExpiryText = expiryText,
                enabled = !isBusy,
                onApply = { expiryText = it },
            )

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
internal fun AdjustOrWasteDialog(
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

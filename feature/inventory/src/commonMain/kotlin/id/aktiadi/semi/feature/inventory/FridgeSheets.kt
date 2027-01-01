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
import id.aktiadi.semi.core.domain.PurchaseValidation
import id.aktiadi.semi.core.domain.SessionManager
import id.aktiadi.semi.core.domain.reportIfUnexpected
import id.aktiadi.semi.core.model.CanonicalIngredient
import id.aktiadi.semi.core.model.CanonicalIngredientCatalog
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
import id.aktiadi.semi.core.model.isLowOrOut
import id.aktiadi.semi.core.model.todayLocalDate
import id.aktiadi.semi.core.ui.components.EmptyStateView
import id.aktiadi.semi.core.ui.components.ErrorBanner
import id.aktiadi.semi.core.ui.components.ExpiryBadge
import id.aktiadi.semi.core.ui.components.IngredientFormFields
import id.aktiadi.semi.core.ui.components.IngredientFormValues
import id.aktiadi.semi.core.ui.components.PhotoAttachmentRow
import id.aktiadi.semi.core.ui.components.SemiDatePickerField
import id.aktiadi.semi.core.ui.components.SuggestedExpiryChip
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun AddIngredientSheet(
    isBusy: Boolean,
    errorMessage: String?,
    canonicalCatalog: List<CanonicalIngredient> = CanonicalIngredientCatalog.BUILT_IN_INGREDIENTS,
    onDismiss: () -> Unit,
    onSubmit: (FridgeIntent.CreateIngredient) -> Unit,
) {
    var form by remember { mutableStateOf(IngredientFormValues()) }
    var stapleLevel by remember { mutableStateOf(StapleLevel.FULL) }
    var addInitialBatch by remember { mutableStateOf(true) }
    var initialQtyText by remember { mutableStateOf("") }
    var initialUnit by remember { mutableStateOf(UnitType.GRAM) }
    var initialCountText by remember { mutableStateOf("1") }
    var initialExpiryText by remember { mutableStateOf("") }
    var barcodeBytes by remember { mutableStateOf<ByteArray?>(null) }
    var expiryBytes by remember { mutableStateOf<ByteArray?>(null) }
    var localPhotoError by remember { mutableStateOf<String?>(null) }
    var activePhotoTarget by rememberSaveable { mutableStateOf("barcode") }

    val compatibleUnits = remember(form.baseUnit) {
        UnitType.entries.filter { it.family == form.baseUnit.family }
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

            IngredientFormFields(
                values = form,
                onValuesChange = { next ->
                    if (next.baseUnit != form.baseUnit) {
                        initialUnit = next.baseUnit
                    }
                    if (next.trackingMode != form.trackingMode) {
                        addInitialBatch = next.trackingMode == TrackingMode.EXACT
                    }
                    form = next
                },
                enabled = !isBusy,
                moreDetailsInitiallyExpanded = false,
                onBaseUnitSelected = { initialUnit = it },
                canonicalCatalog = canonicalCatalog,
            )

            if (form.trackingMode == TrackingMode.LEVEL) {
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

            if (form.trackingMode == TrackingMode.EXACT || stapleLevel != StapleLevel.OUT) {
                HorizontalDivider()
                val isLevel = form.trackingMode == TrackingMode.LEVEL
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (isLevel) "Record starting containers (optional)" else "Add starting stock batch",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    FilterChip(
                        selected = addInitialBatch,
                        onClick = { addInitialBatch = !addInitialBatch },
                        label = { Text(if (addInitialBatch) "Yes" else "Skip") },
                        enabled = !isBusy,
                    )
                }

                if (addInitialBatch) {
                    val parsedCount = initialCountText.trim().ifEmpty { "1" }.toIntOrNull()
                    val countInvalid = parsedCount == null || parsedCount !in 1..PurchaseValidation.MAX_PACK_COUNT
                    val parsedQty = initialQtyText.trim().replace(',', '.').toDoubleOrNull()
                    val countHelper = when {
                        countInvalid -> "Enter a number between 1 and ${PurchaseValidation.MAX_PACK_COUNT}"
                        parsedCount > 1 && parsedQty != null && parsedQty > 0.0 -> {
                            val label = if (isLevel) "containers" else "batches"
                            "Creates $parsedCount separate ${QuantityFormatter.formatPretty(parsedQty, initialUnit)} $label"
                        }
                        else -> null
                    }
                    OutlinedTextField(
                        value = initialQtyText,
                        onValueChange = { initialQtyText = it },
                        label = { Text(if (isLevel) "Qty per container" else "Qty") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        enabled = !isBusy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = initialCountText,
                        onValueChange = { initialCountText = it.filter(Char::isDigit).take(2) },
                        label = { Text(if (isLevel) "Containers (1–${PurchaseValidation.MAX_PACK_COUNT})" else "Batches (1–${PurchaseValidation.MAX_PACK_COUNT})") },
                        isError = countInvalid,
                        supportingText = countHelper?.let { msg -> { Text(msg) } },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        enabled = !isBusy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    SemiDatePickerField(
                        value = initialExpiryText,
                        onValueChange = { initialExpiryText = it },
                        label = "Expiry date (optional)",
                        clearable = true,
                        enabled = !isBusy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    SuggestedExpiryChip(
                        baseDate = todayLocalDate(),
                        category = form.category,
                        zone = form.defaultZone,
                        currentExpiryText = initialExpiryText,
                        enabled = !isBusy,
                        onApply = { initialExpiryText = it },
                    )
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
            }

            (localPhotoError ?: errorMessage)?.let { ErrorBanner(it) }

            Button(
                onClick = {
                    onSubmit(
                        FridgeIntent.CreateIngredient(
                            name = form.name,
                            defaultZone = form.defaultZone,
                            trackingMode = form.trackingMode,
                            baseUnit = form.baseUnit,
                            stapleLevel = stapleLevel,
                            lowStockThresholdText = form.lowStockThresholdText,
                            usualPackQtyText = form.usualPackQtyText,
                            usualPackUnit = form.usualPackUnit,
                            hasInitialBatch = addInitialBatch,
                            initialQtyText = initialQtyText,
                            initialUnit = initialUnit,
                            initialExpiryText = initialExpiryText,
                            initialCountText = initialCountText,
                            barcodePhotoBytes = barcodeBytes,
                            expiryPhotoBytes = expiryBytes,
                            kcalText = form.kcalText,
                            sugarText = form.sugarText,
                            sodiumText = form.sodiumText,
                            fatText = form.fatText,
                            proteinText = form.proteinText,
                            carbsText = form.carbsText,
                            category = form.category,
                            form = form.form,
                            canonicalIngredientId = form.canonicalIngredientId,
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

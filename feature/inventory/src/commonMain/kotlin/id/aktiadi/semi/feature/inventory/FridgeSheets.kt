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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun AddIngredientSheet(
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

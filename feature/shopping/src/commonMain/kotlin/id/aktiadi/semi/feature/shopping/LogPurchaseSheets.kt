package id.aktiadi.semi.feature.shopping

import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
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
import androidx.compose.material3.AssistChip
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
import id.aktiadi.semi.core.model.CanonicalIngredient
import id.aktiadi.semi.core.model.CanonicalIngredientCatalog
import id.aktiadi.semi.core.model.CurrencySpec
import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.Ingredient
import id.aktiadi.semi.core.model.IngredientCategory
import id.aktiadi.semi.core.model.IngredientId
import id.aktiadi.semi.core.model.MemberRole
import id.aktiadi.semi.core.model.Money
import id.aktiadi.semi.core.model.PhotoId
import id.aktiadi.semi.core.model.PhotoOwnerType
import id.aktiadi.semi.core.model.PriceExpressionEvaluator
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
import id.aktiadi.semi.core.ui.components.IngredientFormFields
import id.aktiadi.semi.core.ui.components.IngredientFormValues
import id.aktiadi.semi.core.ui.components.MoneyText
import id.aktiadi.semi.core.ui.components.PhotoAttachmentRow
import id.aktiadi.semi.core.ui.components.SemiDatePickerField
import id.aktiadi.semi.core.ui.components.SuggestedExpiryChip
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun AddPurchaseItemSheet(
    currencyCode: String,
    ingredients: List<Ingredient>,
    selectedCreatedId: String?,
    onConsumeCreatedId: () -> Unit,
    isBusy: Boolean,
    errorMessage: String?,
    onClearError: () -> Unit,
    onCreateIngredient: (LogPurchaseIntent.CreateIngredientInline) -> Unit,
    onSaveLine: (LogPurchaseLineInput, ByteArray?, ByteArray?) -> Unit,
    onDismiss: () -> Unit,
    purchaseDateText: String = "",
    editingLine: LogPurchaseLineInput? = null,
    initialBarcodeBytes: ByteArray? = null,
    initialExpiryBytes: ByteArray? = null,
    canonicalCatalog: List<CanonicalIngredient> = CanonicalIngredientCatalog.BUILT_IN_INGREDIENTS,
) {
    val isEditing = editingLine != null
    val spec = CurrencySpec.fromCode(currencyCode)
    val purchaseBaseDate = remember(purchaseDateText) {
        try {
            LocalDate.parse(purchaseDateText.trim())
        } catch (_: Exception) {
            todayLocalDate()
        }
    }
    var search by rememberSaveable { mutableStateOf("") }
    var selectedIngredientId by rememberSaveable(editingLine) {
        mutableStateOf(editingLine?.ingredientId?.value)
    }
    var showInlineCreate by rememberSaveable { mutableStateOf(false) }
    var newIngForm by remember { mutableStateOf(IngredientFormValues()) }

    var priceText by rememberSaveable(editingLine) {
        mutableStateOf(editingLine?.let { spec.formatMinorForInput(it.totalPriceMinor) }.orEmpty())
    }
    var packQtyText by rememberSaveable(editingLine) {
        mutableStateOf(editingLine?.let { QuantityFormatter.formatCompactNumber(it.packQty) }.orEmpty())
    }
    var unitName by rememberSaveable(editingLine) {
        mutableStateOf((editingLine?.unit ?: UnitType.GRAM).name)
    }
    var packCountText by rememberSaveable(editingLine) {
        mutableStateOf((editingLine?.packCount ?: 1).toString())
    }
    var splitBatches by rememberSaveable(editingLine) {
        mutableStateOf(editingLine?.splitBatches ?: false)
    }
    var isTaxExempt by rememberSaveable(editingLine) {
        mutableStateOf(editingLine?.isTaxExempt ?: false)
    }
    var expiryText by rememberSaveable(editingLine) {
        mutableStateOf(editingLine?.expiryDate?.toString().orEmpty())
    }
    var zoneName by rememberSaveable(editingLine) {
        mutableStateOf((editingLine?.zone ?: StorageZone.FRIDGE).name)
    }
    // Keep photo bytes in remember (not rememberSaveable) to avoid Android Bundle size limits.
    var barcodeBytes by remember(editingLine) { mutableStateOf(initialBarcodeBytes) }
    var expiryPhotoBytes by remember(editingLine) { mutableStateOf(initialExpiryBytes) }
    var keepBarcodePhotoIdValue by rememberSaveable(editingLine) { mutableStateOf(editingLine?.barcodePhotoId?.value) }
    var keepExpiryPhotoIdValue by rememberSaveable(editingLine) { mutableStateOf(editingLine?.expiryPhotoId?.value) }
    val keepBarcodePhotoId = keepBarcodePhotoIdValue?.let(::PhotoId)
    val keepExpiryPhotoId = keepExpiryPhotoIdValue?.let(::PhotoId)
    var activePhotoTarget by remember { mutableStateOf<String?>(null) }
    var localError by rememberSaveable { mutableStateOf<String?>(null) }

    val photoLauncher = rememberPhotoPickerLauncher(
        onPhotoSelected = { bytes ->
            when (activePhotoTarget) {
                "barcode" -> {
                    barcodeBytes = bytes
                    keepBarcodePhotoIdValue = null
                }
                "expiry" -> {
                    expiryPhotoBytes = bytes
                    keepExpiryPhotoIdValue = null
                }
            }
            activePhotoTarget = null
        },
        onError = { msg ->
            localError = msg
            activePhotoTarget = null
        },
    )

    val selectedIngredient = ingredients.firstOrNull { it.id.value == selectedIngredientId }
    val deletedEditingLine = editingLine?.takeIf {
        selectedIngredient == null && it.ingredientId.value == selectedIngredientId
    }
    val activeIngredientId = selectedIngredient?.id ?: deletedEditingLine?.ingredientId
    val activeDisplayName = selectedIngredient?.name
        ?: deletedEditingLine?.ingredientName?.ifBlank { "Deleted Ingredient" }
    val activeBaseUnit = selectedIngredient?.baseUnit ?: deletedEditingLine?.unit ?: UnitType.GRAM
    val activeDefaultZone = selectedIngredient?.defaultZone ?: deletedEditingLine?.zone ?: StorageZone.FRIDGE

    LaunchedEffect(selectedCreatedId, ingredients) {
        if (selectedCreatedId != null && ingredients.any { it.id.value == selectedCreatedId }) {
            val created = ingredients.first { it.id.value == selectedCreatedId }
            selectedIngredientId = created.id.value
            showInlineCreate = false
            zoneName = created.defaultZone.name
            unitName = (created.usualPackUnit ?: created.baseUnit).name
            packQtyText = created.usualPackQty?.let { QuantityFormatter.formatCompactNumber(it) } ?: ""
            priceText = ""
            packCountText = "1"
            splitBatches = false
            isTaxExempt = false
            expiryText = ""
            barcodeBytes = null
            expiryPhotoBytes = null
            keepBarcodePhotoIdValue = null
            keepExpiryPhotoIdValue = null
            localError = null
            onClearError()
            onConsumeCreatedId()
        }
    }

    val compatibleUnits = remember(activeBaseUnit) {
        UnitType.entries.filter { it.family == activeBaseUnit.family }
    }

    val priceEvalResult = remember(priceText, spec) {
        try {
            PriceExpressionEvaluator.evaluateToMinor(priceText, spec) to null
        } catch (e: IllegalArgumentException) {
            null to (e.message ?: "Invalid price calculation.")
        }
    }
    val evaluatedPriceMinor = priceEvalResult.first
    val priceEvalError = priceEvalResult.second
    val hasMathOperator = remember(priceText) { PriceExpressionEvaluator.hasOperator(priceText) }

    val previewText = remember(evaluatedPriceMinor, packQtyText, packCountText, unitName, currencyCode) {
        val priceMinor = evaluatedPriceMinor
        val packQty = packQtyText.replace(',', '.').toDoubleOrNull()
        val packCount = packCountText.toIntOrNull() ?: 1
        val unit = UnitType.entries.firstOrNull { it.name == unitName }
        if (priceMinor != null && packQty != null && packQty > 0.0 && packCount in 1..PurchaseValidation.MAX_PACK_COUNT && unit != null) {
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
            Text(
                when {
                    showInlineCreate -> "New Ingredient"
                    isEditing -> "Edit Purchase Item"
                    else -> "Add Purchase Item"
                },
                style = MaterialTheme.typography.titleLarge,
            )

            (localError ?: errorMessage)?.let { ErrorBanner(it) }

            if (showInlineCreate) {
                IngredientFormFields(
                    values = newIngForm,
                    onValuesChange = { newIngForm = it },
                    enabled = !isBusy,
                    moreDetailsInitiallyExpanded = false,
                    canonicalCatalog = canonicalCatalog,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = {
                            localError = null
                            onClearError()
                            showInlineCreate = false
                        },
                        enabled = !isBusy,
                    ) { Text("Back") }
                    Button(
                        enabled = !isBusy,
                        onClick = {
                            onCreateIngredient(
                                LogPurchaseIntent.CreateIngredientInline(
                                    name = newIngForm.name,
                                    defaultZone = newIngForm.defaultZone,
                                    baseUnit = newIngForm.baseUnit,
                                    trackingMode = newIngForm.trackingMode,
                                    category = newIngForm.category,
                                    lowStockThresholdText = newIngForm.lowStockThresholdText,
                                    usualPackQtyText = newIngForm.usualPackQtyText,
                                    usualPackUnit = newIngForm.usualPackUnit,
                                    kcalText = newIngForm.kcalText,
                                    sugarText = newIngForm.sugarText,
                                    sodiumText = newIngForm.sodiumText,
                                    fatText = newIngForm.fatText,
                                    proteinText = newIngForm.proteinText,
                                    carbsText = newIngForm.carbsText,
                                    form = newIngForm.form,
                                    canonicalIngredientId = newIngForm.canonicalIngredientId,
                                ),
                            )
                        },
                    ) { Text("Create & Select") }
                }
            } else if (activeIngredientId == null) {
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
                                isTaxExempt = false
                                expiryText = ""
                                barcodeBytes = null
                                expiryPhotoBytes = null
                                keepBarcodePhotoIdValue = null
                                keepExpiryPhotoIdValue = null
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
                        newIngForm = IngredientFormValues().withName(search.trim())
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
                    Text(activeDisplayName.orEmpty(), style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = { selectedIngredientId = null }) { Text("Change") }
                }
                OutlinedTextField(
                    value = priceText,
                    onValueChange = { priceText = it },
                    label = { Text("Total price paid (${spec.symbol})") },
                    isError = hasMathOperator && priceEvalError != null,
                    supportingText = {
                        val eval = evaluatedPriceMinor
                        val helper = when {
                            hasMathOperator && priceEvalError != null -> priceEvalError
                            hasMathOperator && eval != null -> "= ${Money(eval, currencyCode).format()}"
                            else -> "Supports math (e.g. 398*2-100)"
                        }
                        Text(helper)
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                    singleLine = true,
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(-10, -20, -30, -50, 8, 10).forEach { pct ->
                        val chipLabel = if (pct > 0) "+$pct%" else "$pct%"
                        AssistChip(
                            onClick = {
                                val current = evaluatedPriceMinor ?: return@AssistChip
                                val adjusted = PriceExpressionEvaluator.applyPercentAdjustment(current, pct)
                                priceText = spec.formatMinorForInput(adjusted)
                                localError = null
                            },
                            enabled = !isBusy && evaluatedPriceMinor != null && evaluatedPriceMinor > 0L,
                            label = { Text(chipLabel) },
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(
                            value = isTaxExempt,
                            enabled = !isBusy,
                            role = Role.Switch,
                            onValueChange = { isTaxExempt = it },
                        )
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Tax-exempt / tax included", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Exclude this item from purchase-wide tax",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = isTaxExempt,
                        onCheckedChange = null,
                        enabled = !isBusy,
                    )
                }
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
                val isLevelStaple = selectedIngredient?.trackingMode == TrackingMode.LEVEL
                if (parsedCount > 1) {
                    if (isLevelStaple) {
                        Text(
                            "Each pack is stored as a separate container (1 open + backups).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Create separate batches per pack", style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = splitBatches, onCheckedChange = { splitBatches = it })
                        }
                    }
                }
                previewText?.let {
                    Text("Unit price: $it", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
                SemiDatePickerField(
                    value = expiryText,
                    onValueChange = { expiryText = it },
                    label = "Expiry date (optional)",
                    clearable = true,
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth(),
                )
                SuggestedExpiryChip(
                    baseDate = purchaseBaseDate,
                    category = selectedIngredient?.category ?: IngredientCategory.OTHER,
                    zone = StorageZone.entries.firstOrNull { it.name == zoneName } ?: activeDefaultZone,
                    currentExpiryText = expiryText,
                    enabled = !isBusy,
                    onApply = { expiryText = it },
                )
                val hasBarcodePhoto = barcodeBytes != null || keepBarcodePhotoId != null
                PhotoAttachmentRow(
                    label = "Barcode photo (optional)",
                    hasPhoto = hasBarcodePhoto,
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
                    onRemovePhoto = if (hasBarcodePhoto) {
                        {
                            barcodeBytes = null
                            keepBarcodePhotoIdValue = null
                        }
                    } else {
                        null
                    },
                )
                val hasExpiryPhoto = expiryPhotoBytes != null || keepExpiryPhotoId != null
                PhotoAttachmentRow(
                    label = "Expiry photo (optional)",
                    hasPhoto = hasExpiryPhoto,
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
                    onRemovePhoto = if (hasExpiryPhoto) {
                        {
                            expiryPhotoBytes = null
                            keepExpiryPhotoIdValue = null
                        }
                    } else {
                        null
                    },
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
                    enabled = !isBusy,
                    onClick = {
                        val priceMinor = try {
                            PriceExpressionEvaluator.evaluateToMinor(priceText, spec)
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
                        val unit = UnitType.entries.firstOrNull { it.name == unitName } ?: activeBaseUnit
                        val zone = StorageZone.entries.firstOrNull { it.name == zoneName } ?: activeDefaultZone
                        onSaveLine(
                            LogPurchaseLineInput(
                                ingredientId = activeIngredientId,
                                ingredientName = activeDisplayName.orEmpty(),
                                totalPriceMinor = priceMinor,
                                packQty = packQty,
                                unit = unit,
                                packCount = count,
                                splitBatches = (splitBatches || isLevelStaple) && count > 1,
                                expiryDate = expiry,
                                zone = zone,
                                barcodePhotoId = if (barcodeBytes == null) keepBarcodePhotoId else null,
                                expiryPhotoId = if (expiryPhotoBytes == null) keepExpiryPhotoId else null,
                                isTaxExempt = isTaxExempt,
                            ),
                            barcodeBytes,
                            expiryPhotoBytes,
                        )
                    },
                ) {
                    Text(if (isEditing) "Save Changes" else "Add to Trip")
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

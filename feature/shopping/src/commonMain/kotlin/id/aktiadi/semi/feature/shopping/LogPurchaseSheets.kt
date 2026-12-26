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
import id.aktiadi.semi.core.ui.components.SemiDatePickerField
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
                SemiDatePickerField(
                    value = expiryText,
                    onValueChange = { expiryText = it },
                    label = "Expiry date (optional)",
                    clearable = true,
                    enabled = !isBusy,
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

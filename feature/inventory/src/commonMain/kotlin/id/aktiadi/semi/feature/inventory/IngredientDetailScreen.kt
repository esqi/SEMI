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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Star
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
import id.aktiadi.semi.core.model.CanonicalIngredientCatalog
import id.aktiadi.semi.core.model.ContainerSplitHelper
import id.aktiadi.semi.core.model.CurrencySpec
import id.aktiadi.semi.core.model.ExpiryEvaluator
import id.aktiadi.semi.core.model.FreshnessStatus
import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.Ingredient
import id.aktiadi.semi.core.model.IngredientForm
import id.aktiadi.semi.core.model.IngredientId
import id.aktiadi.semi.core.model.MemberRole
import id.aktiadi.semi.core.model.Money
import id.aktiadi.semi.core.model.PhotoId
import id.aktiadi.semi.core.model.PhotoOwnerType
import id.aktiadi.semi.core.model.PriceHistoryEntry
import id.aktiadi.semi.core.model.Quantity
import id.aktiadi.semi.core.model.QuantityFormatter
import id.aktiadi.semi.core.model.StapleLevel
import id.aktiadi.semi.core.model.StockBatch
import id.aktiadi.semi.core.model.StockEventType
import id.aktiadi.semi.core.model.StockReductionHelper
import id.aktiadi.semi.core.model.StorageZone
import id.aktiadi.semi.core.model.Store
import id.aktiadi.semi.core.model.StoreId
import id.aktiadi.semi.core.model.TrackingMode
import id.aktiadi.semi.core.model.UnitConverter
import id.aktiadi.semi.core.model.UnitType
import id.aktiadi.semi.core.model.displayLabel
import id.aktiadi.semi.core.model.formatEpochMillisDate
import id.aktiadi.semi.core.model.todayLocalDate
import id.aktiadi.semi.core.ui.components.EmptyStateView
import id.aktiadi.semi.core.ui.components.ErrorBanner
import id.aktiadi.semi.core.ui.components.ExpiryBadge
import id.aktiadi.semi.core.ui.components.MoneyText
import id.aktiadi.semi.core.ui.components.PhotoAttachmentRow
import id.aktiadi.semi.core.ui.components.PhotoViewerDialog
import id.aktiadi.semi.core.ui.components.SemiIcons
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun IngredientDetailScreen(
    ingredientId: IngredientId,
    onBack: () -> Unit,
    initialMergeTargetId: IngredientId? = null,
    onMergedInto: (IngredientId) -> Unit = { onBack() },
    modifier: Modifier = Modifier,
    viewModel: IngredientDetailViewModel = koinViewModel(),
    photoStorage: PhotoStorage = koinInject(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val ingredient = state.ingredient

    var showEditIngredient by remember { mutableStateOf(false) }
    var showDeleteIngredient by remember { mutableStateOf(false) }
    var showMergeSheet by rememberSaveable { mutableStateOf(false) }
    var mergeSheetInitialPartnerId by rememberSaveable(ingredientId.value) { mutableStateOf<String?>(null) }
    var consumedInitialMerge by rememberSaveable(ingredientId.value, initialMergeTargetId?.value) { mutableStateOf(false) }
    var showBatchSheet by rememberSaveable { mutableStateOf(false) }
    var editingBatchId by rememberSaveable { mutableStateOf<String?>(null) }
    val editingBatch = editingBatchId?.let { id -> state.batches.firstOrNull { it.id.value == id } }
    var deleteBatchTarget by remember { mutableStateOf<StockBatch?>(null) }
    var splitTarget by remember { mutableStateOf<StockBatch?>(null) }
    var confirmOutBatch by remember { mutableStateOf<Pair<StockBatch, Boolean>?>(null) } // batch to hasBackups
    var showClearAllDialog by remember { mutableStateOf(false) }
    var adjustTarget by remember { mutableStateOf<Pair<StockBatch?, Boolean>?>(null) } // batch to isWaste
    var showReconcileDialog by remember { mutableStateOf(false) }
    var viewingPhoto by remember { mutableStateOf<Pair<String, PhotoId>?>(null) }

    LaunchedEffect(ingredientId) {
        viewModel.onIntent(IngredientDetailIntent.Load(ingredientId))
    }

    LaunchedEffect(initialMergeTargetId, state.canEdit, ingredient?.id, state.mergeableIngredients.size) {
        if (!consumedInitialMerge && initialMergeTargetId != null && state.canEdit && ingredient != null &&
            state.mergeableIngredients.any { it.id == initialMergeTargetId }
        ) {
            consumedInitialMerge = true
            mergeSheetInitialPartnerId = initialMergeTargetId.value
            showMergeSheet = true
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                IngredientDetailEffect.NavigateBack -> onBack()
                is IngredientDetailEffect.MergedIntoTarget -> {
                    showMergeSheet = false
                    onMergedInto(effect.targetId)
                }
                IngredientDetailEffect.MergeCompletedInPlace -> showMergeSheet = false
                IngredientDetailEffect.IngredientUpdated -> showEditIngredient = false
                IngredientDetailEffect.BatchSaved -> {
                    showBatchSheet = false
                    editingBatchId = null
                }
                IngredientDetailEffect.BatchSplit -> splitTarget = null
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
                    if (ingredient != null) {
                        IconButton(onClick = { viewModel.onIntent(IngredientDetailIntent.ToggleWidgetPin) }) {
                            Icon(
                                imageVector = Icons.Filled.Star,
                                contentDescription = if (state.isPinnedForWidget) "Unpin from widget" else "Pin to widget",
                                tint = if (state.isPinnedForWidget) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                },
                            )
                        }
                    }
                    if (state.canEdit && ingredient != null) {
                        if (state.mergeableIngredients.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    viewModel.onIntent(IngredientDetailIntent.ClearMessages)
                                    viewModel.onIntent(IngredientDetailIntent.ClearMergePreview)
                                    mergeSheetInitialPartnerId = null
                                    showMergeSheet = true
                                },
                                enabled = !state.isBusy,
                            ) {
                                Icon(SemiIcons.Merge, contentDescription = "Merge ingredient")
                            }
                        }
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
            if (state.canEdit && ingredient != null) {
                FloatingActionButton(
                    onClick = {
                        editingBatchId = null
                        viewModel.onIntent(IngredientDetailIntent.ClearMessages)
                        showBatchSheet = true
                    },
                ) {
                    Icon(
                        Icons.Filled.Add,
                        contentDescription = if (ingredient.trackingMode == TrackingMode.LEVEL) "Add container" else "Add batch",
                    )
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

        val openRealBatchId = remember(state.batches) {
            state.batches.firstOrNull { it.remainingQty > 1e-9 && it.remainingQty.isFinite() }?.id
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
                        Text(
                            text = buildString {
                                append("Default zone: ${ingredient.defaultZone.displayLabel()} • Category: ${ingredient.category.displayLabel}")
                                if (ingredient.form != IngredientForm.OTHER) {
                                    append(" • Form: ${ingredient.form.displayLabel}")
                                }
                            },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        ingredient.canonicalIngredientId?.let { cid ->
                            val canonical = remember(cid, state.canonicalCatalog) {
                                CanonicalIngredientCatalog.findById(cid, state.canonicalCatalog)
                            }
                            Text(
                                text = "Global link: ${canonical?.canonicalName ?: cid.value} (${(canonical?.form ?: ingredient.form).displayLabel})",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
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
                            val pQty = ingredient.usualPackQty
                            val pUnit = ingredient.usualPackUnit
                            if (pQty != null && pUnit != null) {
                                Text(
                                    text = "Usual pack: ${QuantityFormatter.formatCompactNumber(pQty)} ${pUnit.label}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (state.canEdit && ingredient.cachedTotalQty > 1e-9) {
                                val quickSteps = remember(
                                    ingredient.cachedTotalQty,
                                    ingredient.baseUnit,
                                    ingredient.usualPackQty,
                                    ingredient.usualPackUnit,
                                ) {
                                    StockReductionHelper.quickReductionOptions(ingredient).take(2)
                                }
                                val baseStep = ingredient.baseUnit.quickAdjustStepBaseQty
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    if (baseStep < ingredient.cachedTotalQty - 1e-9) {
                                        OutlinedButton(
                                            onClick = { viewModel.onIntent(IngredientDetailIntent.QuickReduce(baseStep)) },
                                            enabled = !state.isBusy,
                                        ) {
                                            Text("- ${QuantityFormatter.formatPretty(baseStep, ingredient.baseUnit)}")
                                        }
                                    }
                                    quickSteps.forEach { option ->
                                        OutlinedButton(
                                            onClick = { viewModel.onIntent(IngredientDetailIntent.QuickReduce(option.amountBaseQty)) },
                                            enabled = !state.isBusy,
                                        ) {
                                            Text(option.label)
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            viewModel.onIntent(IngredientDetailIntent.ClearMessages)
                                            adjustTarget = null to false
                                        },
                                        enabled = !state.isBusy,
                                    ) {
                                        Text("Adjust…")
                                    }
                                    TextButton(
                                        onClick = { showClearAllDialog = true },
                                        enabled = !state.isBusy,
                                    ) {
                                        Text("Clear All", color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        } else {
                            val realBatches = remember(state.batches) {
                                state.batches.filter { it.remainingQty > 1e-9 && it.remainingQty.isFinite() }
                            }
                            if (ingredient.stapleLevel != StapleLevel.OUT && ingredient.cachedTotalQty > 1e-9) {
                                Text(
                                    text = "Total: ${QuantityFormatter.formatPretty(ingredient.cachedTotalQty, ingredient.baseUnit)}",
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            if (realBatches.isNotEmpty() && ingredient.stapleLevel != StapleLevel.OUT) {
                                val backups = realBatches.size - 1
                                val summaryText = if (backups > 0) {
                                    "1 open container • +$backups unopened ${if (backups == 1) "backup" else "backups"}"
                                } else {
                                    "1 open container"
                                }
                                Text(
                                    text = summaryText,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            val pQty = ingredient.usualPackQty
                            val pUnit = ingredient.usualPackUnit
                            if (pQty != null && pUnit != null) {
                                Text(
                                    text = "Usual pack: ${QuantityFormatter.formatCompactNumber(pQty)} ${pUnit.label}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                text = "Open container level",
                                style = MaterialTheme.typography.labelLarge,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                StapleLevel.entries.forEach { lvl ->
                                    FilterChip(
                                        selected = ingredient.stapleLevel == lvl,
                                        onClick = {
                                            if (state.canEdit) {
                                                val openBatch = realBatches.firstOrNull()
                                                if (lvl == StapleLevel.OUT && openBatch != null &&
                                                    ContainerSplitHelper.isOversizedContainer(openBatch, ingredient)
                                                ) {
                                                    confirmOutBatch = openBatch to (realBatches.size > 1)
                                                } else {
                                                    viewModel.onIntent(IngredientDetailIntent.SetStapleLevel(lvl))
                                                }
                                            }
                                        },
                                        enabled = state.canEdit && !state.isBusy,
                                        label = { Text(lvl.name.lowercase().replaceFirstChar(Char::uppercase)) },
                                    )
                                }
                            }
                            if (realBatches.size > 1 && ingredient.stapleLevel != StapleLevel.OUT) {
                                Text(
                                    text = "Marking Out finishes the open container and opens the next backup as Full.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (state.canEdit) {
                                    TextButton(
                                        onClick = { showClearAllDialog = true },
                                        enabled = !state.isBusy,
                                    ) {
                                        Text(
                                            "Clear All (${realBatches.size} containers)",
                                            color = MaterialTheme.colorScheme.error,
                                        )
                                    }
                                }
                            } else if (realBatches.size == 1 && ingredient.stapleLevel != StapleLevel.OUT) {
                                val singleBatch = realBatches.first()
                                if (ContainerSplitHelper.isOversizedContainer(singleBatch, ingredient)) {
                                    Card(
                                        modifier = Modifier.fillMaxWidth(),
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = "Open container (${QuantityFormatter.formatPretty(singleBatch.remainingQty, singleBatch.unit)}) is larger than your usual pack. Split it so Out finishes 1 pack?",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                modifier = Modifier.weight(1f),
                                            )
                                            if (state.canEdit) {
                                                TextButton(
                                                    onClick = {
                                                        viewModel.onIntent(IngredientDetailIntent.ClearMessages)
                                                        splitTarget = singleBatch
                                                    },
                                                    enabled = !state.isBusy,
                                                ) {
                                                    Text("Split")
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    Text(
                                        text = "Marking Out finishes the entire ${QuantityFormatter.formatPretty(singleBatch.remainingQty, singleBatch.unit)} container. Use Split or Adjust below if this is multiple packs.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                            val refAmount = if (ingredient.baseUnit == UnitType.PIECE) "1" else "100"
                            Text(
                                text = "Per $refAmount ${ingredient.baseUnit.label}: ${parts.joinToString(" • ")}",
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

            item {
                Text(
                    text = if (ingredient.trackingMode == TrackingMode.LEVEL) {
                        "Containers (${state.batches.size}) — Earliest Expiry First"
                    } else {
                        "Batches (${state.batches.size}) — Earliest Expiry First"
                    },
                    style = MaterialTheme.typography.titleMedium,
                )
            }

            if (state.batches.isEmpty()) {
                item(contentType = "empty") {
                    EmptyStateView(
                        title = if (ingredient.trackingMode == TrackingMode.LEVEL) "No containers recorded" else "No active batches",
                        subtitle = if (ingredient.trackingMode == TrackingMode.LEVEL) {
                            "Tap + to record a bottle or pack with size and expiry date."
                        } else {
                            "Tap + to add stock with an optional expiry date and barcode/expiry photos."
                        },
                    )
                }
            } else {
                itemsIndexed(
                    items = state.batches,
                    key = { _, b -> b.id.value },
                    contentType = { _, _ -> "batch" },
                ) { _, batch ->
                    val containerBadge = if (ingredient.trackingMode == TrackingMode.LEVEL) {
                        when {
                            batch.remainingQty <= 1e-9 || !batch.remainingQty.isFinite() -> "Empty"
                            ingredient.stapleLevel == StapleLevel.OUT -> "Unopened backup"
                            batch.id == openRealBatchId -> {
                                val levelLabel = ingredient.stapleLevel?.name?.lowercase()?.replaceFirstChar(Char::uppercase) ?: "Unknown"
                                "Open • $levelLabel"
                            }
                            else -> "Unopened backup"
                        }
                    } else {
                        null
                    }
                    BatchCard(
                        batch = batch,
                        currencyCode = state.currencyCode,
                        today = state.today,
                        canEdit = state.canEdit,
                        isBusy = state.isBusy,
                        containerBadge = containerBadge,
                        showQuantityAdjustActions = true,
                        onEdit = {
                            editingBatchId = batch.id.value
                            viewModel.onIntent(IngredientDetailIntent.ClearMessages)
                            showBatchSheet = true
                        },
                        onSplit = {
                            viewModel.onIntent(IngredientDetailIntent.ClearMessages)
                            splitTarget = batch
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

    if (showMergeSheet && ingredient != null) {
        MergeIngredientSheet(
            currentIngredient = ingredient,
            candidates = state.mergeableIngredients,
            initialPartnerId = mergeSheetInitialPartnerId?.let(::IngredientId),
            preview = state.mergePreview,
            isLoadingPreview = state.isLoadingMergePreview,
            isBusy = state.isBusy,
            errorMessage = state.errorMessage,
            onRequestPreview = { targetId, sourceId ->
                viewModel.onIntent(IngredientDetailIntent.LoadMergePreview(targetId, sourceId))
            },
            onClearPreview = {
                viewModel.onIntent(IngredientDetailIntent.ClearMessages)
                viewModel.onIntent(IngredientDetailIntent.ClearMergePreview)
            },
            onConfirmMerge = { targetId, sourceId ->
                viewModel.onIntent(IngredientDetailIntent.MergeIngredients(targetId, sourceId))
            },
            onDismiss = {
                if (!state.isBusy) {
                    viewModel.onIntent(IngredientDetailIntent.ClearMergePreview)
                    mergeSheetInitialPartnerId = null
                    showMergeSheet = false
                }
            },
        )
    }

    if (showEditIngredient && ingredient != null) {
        EditIngredientDialog(
            ingredient = ingredient,
            canonicalCatalog = state.canonicalCatalog,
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
            category = ingredient.category,
            currencyCode = state.currencyCode,
            editing = editingBatch,
            isBusy = state.isBusy,
            errorMessage = state.errorMessage,
            trackingMode = ingredient.trackingMode,
            usualPackQty = ingredient.usualPackQty,
            usualPackUnit = ingredient.usualPackUnit,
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

    splitTarget?.let { target ->
        if (ingredient != null) {
            SplitContainerDialog(
                batch = target,
                ingredient = ingredient,
                isBusy = state.isBusy,
                errorMessage = state.errorMessage,
                onDismiss = { if (!state.isBusy) splitTarget = null },
                onConfirm = { parts ->
                    viewModel.onIntent(IngredientDetailIntent.SplitBatch(target.id, parts))
                },
            )
        }
    }

    confirmOutBatch?.let { (target, hasBackups) ->
        AlertDialog(
            onDismissRequest = { confirmOutBatch = null },
            title = { Text("Finish entire ${QuantityFormatter.formatPretty(target.remainingQty, target.unit)} container?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        if (hasBackups) {
                            "This open container is larger than your usual pack. Split it first to finish just one pack, or finish the entire container (which opens the next backup as Full)."
                        } else {
                            "This container is larger than your usual pack. Split it first to finish just one pack, or mark the entire amount out."
                        },
                    )
                    OutlinedButton(
                        onClick = {
                            confirmOutBatch = null
                            viewModel.onIntent(IngredientDetailIntent.SetStapleLevel(StapleLevel.OUT))
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            if (hasBackups) "Finish Container" else "Mark All Out",
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmOutBatch = null
                        viewModel.onIntent(IngredientDetailIntent.ClearMessages)
                        splitTarget = target
                    },
                ) { Text("Split Container") }
            },
            dismissButton = {
                TextButton(onClick = { confirmOutBatch = null }) { Text("Cancel") }
            },
        )
    }

    adjustTarget?.let { (batch, isWaste) ->
        if (ingredient != null) {
            val stockBase = batch?.let { UnitConverter.toBase(Quantity(it.remainingQty, it.unit)) }
                ?: ingredient.cachedTotalQty
            AdjustOrWasteDialog(
                baseUnit = ingredient.baseUnit,
                isWaste = isWaste,
                isBusy = state.isBusy,
                errorMessage = state.errorMessage,
                currentStockBaseQty = stockBase,
                usualPackQty = ingredient.usualPackQty,
                usualPackUnit = ingredient.usualPackUnit,
                onDismiss = {
                    if (!state.isBusy) {
                        viewModel.onIntent(IngredientDetailIntent.ClearMessages)
                        adjustTarget = null
                    }
                },
                onConfirm = { qtyText, unit, isIncrease, note ->
                    viewModel.onIntent(
                        IngredientDetailIntent.AdjustBatch(batch?.id, qtyText, unit, isIncrease, isWaste, note),
                    )
                },
            )
        }
    }

    if (showClearAllDialog && ingredient != null) {
        val titleText = if (ingredient.trackingMode == TrackingMode.LEVEL) {
            "Clear all containers of ${ingredient.name}?"
        } else {
            "Clear all ${QuantityFormatter.formatPretty(ingredient.cachedTotalQty, ingredient.baseUnit)} of ${ingredient.name}?"
        }
        AlertDialog(
            onDismissRequest = { showClearAllDialog = false },
            title = { Text(titleText) },
            text = {
                Text("Sets stock to 0 and clears active batches. Your ingredient, recipes, and price history are kept.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearAllDialog = false
                        viewModel.onIntent(IngredientDetailIntent.ClearAllStock)
                    },
                ) { Text("Clear Stock") }
            },
            dismissButton = {
                TextButton(onClick = { showClearAllDialog = false }) { Text("Cancel") }
            },
        )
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
    containerBadge: String? = null,
    showQuantityAdjustActions: Boolean = true,
    onEdit: () -> Unit,
    onSplit: () -> Unit = {},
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
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = QuantityFormatter.formatPretty(batch.remainingQty, batch.unit),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = batch.zone.displayLabel(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    containerBadge?.let { badge ->
                        val isOpen = badge.startsWith("Open")
                        val badgeColor = if (isOpen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = badgeColor.copy(alpha = 0.14f),
                        ) {
                            Text(
                                text = badge,
                                style = MaterialTheme.typography.labelSmall,
                                color = badgeColor,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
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
                    if (showQuantityAdjustActions) {
                        TextButton(onClick = onAdjust, enabled = !isBusy) { Text("Adjust") }
                        TextButton(onClick = onWaste, enabled = !isBusy) { Text("Log Waste") }
                    }
                    if (batch.remainingQty > 1e-9 && batch.remainingQty.isFinite()) {
                        TextButton(onClick = onSplit, enabled = !isBusy) { Text("Split") }
                    }
                    TextButton(onClick = onEdit, enabled = !isBusy) { Text("Edit") }
                    TextButton(onClick = onDelete, enabled = !isBusy) {
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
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

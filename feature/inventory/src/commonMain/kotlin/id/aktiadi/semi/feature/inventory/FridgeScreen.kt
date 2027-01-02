package id.aktiadi.semi.feature.inventory

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import id.aktiadi.semi.core.model.ContainerSplitHelper
import id.aktiadi.semi.core.model.ExpiryEvaluator
import id.aktiadi.semi.core.model.ExpiryState
import id.aktiadi.semi.core.model.FreshnessStatus
import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.Ingredient
import id.aktiadi.semi.core.model.IngredientCategory
import id.aktiadi.semi.core.model.IngredientForm
import id.aktiadi.semi.core.model.IngredientId
import id.aktiadi.semi.core.model.MemberRole
import id.aktiadi.semi.core.model.NutritionMetrics
import id.aktiadi.semi.core.model.PhotoId
import id.aktiadi.semi.core.model.PhotoOwnerType
import id.aktiadi.semi.core.model.QuantityFormatter
import id.aktiadi.semi.core.model.StapleLevel
import id.aktiadi.semi.core.model.StockEventType
import id.aktiadi.semi.core.model.StockReductionHelper
import id.aktiadi.semi.core.model.StorageZone
import id.aktiadi.semi.core.model.TrackingMode
import id.aktiadi.semi.core.model.UnitType
import id.aktiadi.semi.core.model.displayLabel
import id.aktiadi.semi.core.model.isLowOrOut
import id.aktiadi.semi.core.model.todayLocalDate
import id.aktiadi.semi.core.model.unopenedBackupCount
import id.aktiadi.semi.core.ui.components.CoachMarkEffect
import id.aktiadi.semi.core.ui.components.EmptyStateView
import id.aktiadi.semi.core.ui.components.ErrorBanner
import id.aktiadi.semi.core.ui.components.ExpiryBadge
import id.aktiadi.semi.core.ui.components.PhotoAttachmentRow
import id.aktiadi.semi.core.ui.components.coachMarkTarget
import id.aktiadi.semi.core.ui.mvi.MviViewModel
import id.aktiadi.semi.core.ui.platform.CoachMarkId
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FridgeScreen(
    onOpenIngredient: (IngredientId) -> Unit = {},
    onOpenMerge: (IngredientId, IngredientId) -> Unit = { id, _ -> onOpenIngredient(id) },
    modifier: Modifier = Modifier,
    viewModel: FridgeViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var showAddSheet by rememberSaveable { mutableStateOf(false) }
    var confirmOutIngredient by remember { mutableStateOf<Ingredient?>(null) }
    var customAdjustTarget by remember { mutableStateOf<Ingredient?>(null) }
    var clearStockTarget by remember { mutableStateOf<Ingredient?>(null) }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                FridgeEffect.IngredientCreated -> showAddSheet = false
                FridgeEffect.StockAdjusted -> customAdjustTarget = null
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
                    modifier = Modifier.coachMarkTarget(CoachMarkId.FRIDGE_ADD_ITEM),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = "Add ingredient")
                }
            }
        },
    ) { innerPadding ->
        CoachMarkEffect(id = CoachMarkId.FRIDGE_ADD_ITEM, condition = state.canEdit)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            state.infoMessage?.takeIf { !showAddSheet }?.let { msg ->
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { viewModel.onIntent(FridgeIntent.ClearError) }) {
                            Text("Dismiss")
                        }
                    }
                }
            }

            if (state.canEdit && state.autoLinkableCount > 0) {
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
                            text = "Link ${state.autoLinkableCount} fridge item(s) to Global Catalog",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = { viewModel.onIntent(FridgeIntent.AutoLinkExistingIngredients) },
                            enabled = !state.isBusy,
                        ) {
                            Text("Auto-Link")
                        }
                    }
                }
            }

            val topDuplicate = state.duplicatePairs.firstOrNull()
            if (state.canEdit && !state.dismissedDuplicateHint && topDuplicate != null) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f),
                    ),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            val title = if (state.duplicatePairs.size == 1) {
                                "Possible duplicate"
                            } else {
                                "${state.duplicatePairs.size} possible duplicates"
                            }
                            Text(
                                text = title,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                            Text(
                                text = "${topDuplicate.first.name} & ${topDuplicate.second.name} • ${topDuplicate.reason}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                        }
                        TextButton(
                            onClick = { onOpenMerge(topDuplicate.second.id, topDuplicate.first.id) },
                            enabled = !state.isBusy,
                        ) {
                            Text("Review")
                        }
                        IconButton(
                            onClick = { viewModel.onIntent(FridgeIntent.DismissDuplicateHint) },
                        ) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = "Dismiss duplicate hint",
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                        }
                    }
                }
            }

            state.errorMessage?.takeIf { !showAddSheet && customAdjustTarget == null }?.let { ErrorBanner(it) }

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

            val presentCategories = remember(state.ingredients, state.selectedCategory) {
                val present = state.ingredients.map { it.category }.toSet()
                IngredientCategory.entries.filter { it in present || it == state.selectedCategory }
            }
            if (presentCategories.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = state.selectedCategory == null,
                        onClick = { viewModel.onIntent(FridgeIntent.SelectCategory(null)) },
                        label = { Text("All Types") },
                    )
                    presentCategories.forEach { cat ->
                        FilterChip(
                            selected = state.selectedCategory == cat,
                            onClick = {
                                viewModel.onIntent(
                                    FridgeIntent.SelectCategory(if (state.selectedCategory == cat) null else cat),
                                )
                            },
                            label = { Text(cat.displayLabel) },
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (state.pinnedIngredientIds.isNotEmpty() || state.statusFilter == FridgeStatusFilter.PINNED) {
                    FilterChip(
                        selected = state.statusFilter == FridgeStatusFilter.PINNED,
                        onClick = { viewModel.onIntent(FridgeIntent.ToggleStatusFilter(FridgeStatusFilter.PINNED)) },
                        label = { Text("Pinned") },
                    )
                }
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

            val items = remember(
                state.ingredients,
                state.searchQuery,
                state.selectedZone,
                state.selectedCategory,
                state.statusFilter,
                state.pinnedIngredientIds,
                state.today,
            ) { state.visibleIngredients }
            CoachMarkEffect(id = CoachMarkId.FRIDGE_QUICK_ADJUST, condition = items.isNotEmpty() && state.canEdit)
            if (items.isEmpty()) {
                val hasFilters = state.searchQuery.isNotBlank() ||
                    state.selectedZone != null ||
                    state.selectedCategory != null ||
                    state.statusFilter != null
                EmptyStateView(
                    title = if (hasFilters) "No matching ingredients" else "No ingredients yet",
                    subtitle = if (hasFilters) {
                        "Try clearing your search or filter chips."
                    } else {
                        "Tap + to add fridge, freezer, or pantry items with expiry dates and barcode/expiry photos."
                    },
                    actionLabel = if (!hasFilters && state.canEdit) "Add First Ingredient" else null,
                    onAction = if (!hasFilters && state.canEdit) {
                        {
                            viewModel.onIntent(FridgeIntent.ClearError)
                            showAddSheet = true
                        }
                    } else {
                        null
                    },
                )
            } else {
                val coachMarkIdx = remember(items) {
                    items.indexOfFirst { it.trackingMode == TrackingMode.LEVEL || it.cachedTotalQty > 1e-9 }
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(
                        count = items.size,
                        key = { idx -> items[idx].id.value },
                        contentType = { "ingredient" },
                    ) { idx ->
                        val ingredient = items[idx]
                        IngredientCard(
                            ingredient = ingredient,
                            today = state.today,
                            isPinned = ingredient.id in state.pinnedIngredientIds,
                            canEdit = state.canEdit,
                            isBusy = state.isBusy,
                            adjustModifier = if (idx == coachMarkIdx) Modifier.coachMarkTarget(CoachMarkId.FRIDGE_QUICK_ADJUST) else Modifier,
                            onClick = { onOpenIngredient(ingredient.id) },
                            onTogglePin = { viewModel.onIntent(FridgeIntent.ToggleWidgetPin(ingredient.id)) },
                            onQuickReduce = { amount -> viewModel.onIntent(FridgeIntent.QuickReduce(ingredient, amount)) },
                            onOpenCustomAdjust = {
                                viewModel.onIntent(FridgeIntent.ClearError)
                                customAdjustTarget = ingredient
                            },
                            onRequestClearStock = {
                                viewModel.onIntent(FridgeIntent.ClearError)
                                clearStockTarget = ingredient
                            },
                            onSetLevel = { lvl ->
                                if (lvl == StapleLevel.OUT && ContainerSplitHelper.isOversizedSingleContainer(ingredient)) {
                                    confirmOutIngredient = ingredient
                                } else {
                                    viewModel.onIntent(FridgeIntent.SetStapleLevel(ingredient, lvl))
                                }
                            },
                        )
                    }
                    item(contentType = "spacer") { Spacer(Modifier.height(72.dp)) }
                }
            }
        }
    }

    if (showAddSheet) {
        AddIngredientSheet(
            isBusy = state.isBusy,
            errorMessage = state.errorMessage,
            canonicalCatalog = state.canonicalCatalog,
            onDismiss = {
                if (!state.isBusy) {
                    viewModel.onIntent(FridgeIntent.ClearError)
                    showAddSheet = false
                }
            },
            onSubmit = { intent -> viewModel.onIntent(intent) },
        )
    }

    confirmOutIngredient?.let { target ->
        AlertDialog(
            onDismissRequest = { confirmOutIngredient = null },
            title = { Text("Finish entire ${QuantityFormatter.formatPretty(target.cachedTotalQty, target.baseUnit)} of ${target.name}?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("This item is stored as a single container larger than your usual pack. Open it to split or adjust first, or mark all of it out.")
                    OutlinedButton(
                        onClick = {
                            confirmOutIngredient = null
                            viewModel.onIntent(FridgeIntent.SetStapleLevel(target, StapleLevel.OUT))
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Mark All Out", color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmOutIngredient = null
                        onOpenIngredient(target.id)
                    },
                ) { Text("Open to Split / Adjust") }
            },
            dismissButton = {
                TextButton(onClick = { confirmOutIngredient = null }) { Text("Cancel") }
            },
        )
    }

    customAdjustTarget?.let { target ->
        AdjustOrWasteDialog(
            baseUnit = target.baseUnit,
            isWaste = false,
            isBusy = state.isBusy,
            errorMessage = state.errorMessage,
            currentStockBaseQty = target.cachedTotalQty,
            usualPackQty = target.usualPackQty,
            usualPackUnit = target.usualPackUnit,
            allowIncrease = false,
            onDismiss = {
                if (!state.isBusy) {
                    viewModel.onIntent(FridgeIntent.ClearError)
                    customAdjustTarget = null
                }
            },
            onConfirm = { qtyText, unit, _, note ->
                viewModel.onIntent(
                    FridgeIntent.CustomAdjust(target, qtyText, unit, isWaste = false, note = note),
                )
            },
        )
    }

    clearStockTarget?.let { target ->
        val titleText = if (target.trackingMode == TrackingMode.LEVEL) {
            "Clear all containers of ${target.name}?"
        } else {
            "Clear all ${QuantityFormatter.formatPretty(target.cachedTotalQty, target.baseUnit)} of ${target.name}?"
        }
        AlertDialog(
            onDismissRequest = { clearStockTarget = null },
            title = { Text(titleText) },
            text = {
                Text("Sets stock to 0 and clears active batches. Your ingredient, recipes, and price history are kept.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        clearStockTarget = null
                        viewModel.onIntent(FridgeIntent.ClearAllStock(target))
                    },
                ) { Text("Clear Stock") }
            },
            dismissButton = {
                TextButton(onClick = { clearStockTarget = null }) { Text("Cancel") }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IngredientCard(
    ingredient: Ingredient,
    today: LocalDate,
    isPinned: Boolean,
    canEdit: Boolean,
    isBusy: Boolean,
    adjustModifier: Modifier = Modifier,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
    onQuickReduce: (Double?) -> Unit,
    onOpenCustomAdjust: () -> Unit,
    onRequestClearStock: () -> Unit,
    onSetLevel: (StapleLevel) -> Unit,
) {
    val expiry = ExpiryEvaluator.evaluate(ingredient.nearestExpiry, today)
    val stepLabel = QuantityFormatter.formatPretty(ingredient.baseUnit.quickAdjustStepBaseQty, ingredient.baseUnit)
    var menuExpanded by remember { mutableStateOf(false) }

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
                    val subtitleText = buildString {
                        append(ingredient.defaultZone.displayLabel())
                        if (ingredient.category != IngredientCategory.OTHER) {
                            append(" • ${ingredient.category.displayLabel}")
                        }
                        if (ingredient.form != IngredientForm.OTHER) {
                            append(" • ${ingredient.form.displayLabel}")
                        }
                    }
                    Text(
                        text = subtitleText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val showQty = ingredient.trackingMode == TrackingMode.EXACT ||
                    (ingredient.stapleLevel != StapleLevel.OUT && ingredient.cachedTotalQty > 1e-9)
                if (showQty) {
                    Text(
                        text = QuantityFormatter.formatPretty(ingredient.cachedTotalQty, ingredient.baseUnit),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                IconButton(onClick = onTogglePin) {
                    Icon(
                        imageVector = Icons.Filled.Star,
                        contentDescription = if (isPinned) "Unpin from widget" else "Pin to widget",
                        tint = if (isPinned) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                        },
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
                if (ingredient.unopenedBackupCount > 0) {
                    val b = ingredient.unopenedBackupCount
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    ) {
                        Text(
                            text = "+$b ${if (b == 1) "backup" else "backups"}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            if (ingredient.trackingMode == TrackingMode.EXACT && canEdit && ingredient.cachedTotalQty > 1e-9) {
                val biggerOptions = remember(ingredient.cachedTotalQty, ingredient.baseUnit, ingredient.usualPackQty, ingredient.usualPackUnit) {
                    StockReductionHelper.quickReductionOptions(ingredient)
                }
                val promotedOption = biggerOptions.firstOrNull { it.isUsualPack } ?: biggerOptions.lastOrNull()
                val menuOptions = promotedOption?.let { p -> biggerOptions.filterNot { it == p } } ?: biggerOptions
                Row(
                    modifier = adjustModifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FlowRow(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        OutlinedButton(
                            onClick = { onQuickReduce(null) },
                            enabled = !isBusy,
                        ) {
                            Text("- $stepLabel")
                        }
                        promotedOption?.let { option ->
                            OutlinedButton(
                                onClick = { onQuickReduce(option.amountBaseQty) },
                                enabled = !isBusy,
                            ) {
                                Text(option.label)
                            }
                        }
                    }
                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            enabled = !isBusy,
                        ) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "More stock actions")
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                        ) {
                            menuOptions.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(option.label) },
                                    onClick = {
                                        menuExpanded = false
                                        onQuickReduce(option.amountBaseQty)
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Custom reduce…") },
                                onClick = {
                                    menuExpanded = false
                                    onOpenCustomAdjust()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Clear all stock (0)", color = MaterialTheme.colorScheme.error) },
                                onClick = {
                                    menuExpanded = false
                                    onRequestClearStock()
                                },
                            )
                        }
                    }
                }
            } else if (ingredient.trackingMode == TrackingMode.LEVEL) {
                val backupCount = ingredient.unopenedBackupCount
                val levelHint = when {
                    backupCount > 0 -> "Open container • tap Out to open next backup"
                    ingredient.activeBatchCount == 1 && ingredient.stapleLevel != StapleLevel.OUT -> "Open container"
                    else -> null
                }
                levelHint?.let { hint ->
                    Text(
                        text = hint,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(
                    modifier = adjustModifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FlowRow(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        StapleLevel.entries.forEach { level ->
                            FilterChip(
                                selected = ingredient.stapleLevel == level,
                                onClick = { if (canEdit) onSetLevel(level) },
                                enabled = canEdit && !isBusy,
                                label = { Text(level.name.lowercase().replaceFirstChar(Char::uppercase)) },
                            )
                        }
                    }
                    if (canEdit && backupCount > 0) {
                        Box {
                            IconButton(
                                onClick = { menuExpanded = true },
                                enabled = !isBusy,
                            ) {
                                Icon(Icons.Filled.MoreVert, contentDescription = "More container actions")
                            }
                            DropdownMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false },
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Clear all containers (Out)", color = MaterialTheme.colorScheme.error) },
                                    onClick = {
                                        menuExpanded = false
                                        onRequestClearStock()
                                    },
                                )
                            }
                        }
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

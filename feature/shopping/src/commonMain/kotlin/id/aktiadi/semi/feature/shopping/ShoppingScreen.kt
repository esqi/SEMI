package id.aktiadi.semi.feature.shopping

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import id.aktiadi.semi.core.domain.BasketSummary
import id.aktiadi.semi.core.domain.ErrorReporter
import id.aktiadi.semi.core.domain.HouseholdRepository
import id.aktiadi.semi.core.domain.InventoryRepository
import id.aktiadi.semi.core.domain.NoOpAnalyticsTracker
import id.aktiadi.semi.core.domain.NoOpErrorReporter
import id.aktiadi.semi.core.domain.NoOpInventoryRepository
import id.aktiadi.semi.core.domain.NoOpPurchaseRepository
import id.aktiadi.semi.core.domain.NoOpShoppingListRepository
import id.aktiadi.semi.core.domain.PurchaseRepository
import id.aktiadi.semi.core.domain.ResolvedShoppingItem
import id.aktiadi.semi.core.domain.SessionManager
import id.aktiadi.semi.core.domain.ShoppingListPlannerUseCase
import id.aktiadi.semi.core.domain.ShoppingListRepository
import id.aktiadi.semi.core.domain.ShoppingValidation
import id.aktiadi.semi.core.domain.reportIfUnexpected
import id.aktiadi.semi.core.model.CurrencySpec
import id.aktiadi.semi.core.model.FreshnessStatus
import id.aktiadi.semi.core.model.Household
import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.Ingredient
import id.aktiadi.semi.core.model.MemberRole
import id.aktiadi.semi.core.model.Money
import id.aktiadi.semi.core.model.PackSizeCalculator
import id.aktiadi.semi.core.model.PriceMode
import id.aktiadi.semi.core.model.Purchase
import id.aktiadi.semi.core.model.PurchaseId
import id.aktiadi.semi.core.model.Quantity
import id.aktiadi.semi.core.model.QuantityFormatter
import id.aktiadi.semi.core.model.ShoppingGroupBy
import id.aktiadi.semi.core.model.ShoppingItemId
import id.aktiadi.semi.core.model.ShoppingListConfig
import id.aktiadi.semi.core.model.ShoppingListItem
import id.aktiadi.semi.core.model.ShoppingPriority
import id.aktiadi.semi.core.model.Store
import id.aktiadi.semi.core.model.UnitConverter
import id.aktiadi.semi.core.model.UnitPriceCalculator
import id.aktiadi.semi.core.model.formatEpochMillisDate
import id.aktiadi.semi.core.ui.components.CoachMarkEffect
import id.aktiadi.semi.core.ui.components.EmptyStateView
import id.aktiadi.semi.core.ui.components.ErrorBanner
import id.aktiadi.semi.core.ui.components.ExpiryBadge
import id.aktiadi.semi.core.ui.components.MoneyText
import id.aktiadi.semi.core.ui.components.coachMarkTarget
import id.aktiadi.semi.core.ui.mvi.MviViewModel
import id.aktiadi.semi.core.ui.platform.CoachMarkId
import id.aktiadi.semi.core.ui.theme.SemiThemeTokens
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ShoppingScreen(
    onLogPurchase: () -> Unit = {},
    onOpenPurchase: (PurchaseId) -> Unit = {},
    onCompleteTrip: () -> Unit = onLogPurchase,
    modifier: Modifier = Modifier,
    viewModel: ShoppingViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val grouped = remember(state.resolvedItems, state.groupBy) { state.groupedItems }
    var showAddSheet by rememberSaveable { mutableStateOf(false) }
    var showCapDialog by rememberSaveable { mutableStateOf(false) }
    var showFitDialog by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                ShoppingEffect.ItemAdded -> showAddSheet = false
                ShoppingEffect.BudgetCapUpdated -> showCapDialog = false
                ShoppingEffect.FitToBudgetApplied -> showFitDialog = false
            }
        }
    }

    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
        floatingActionButton = {
            if (state.canEdit) {
                FloatingActionButton(onClick = onLogPurchase) {
                    Icon(Icons.Filled.Add, contentDescription = "Log purchase")
                }
            }
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(contentType = "header") {
                Spacer(Modifier.height(8.dp))
                Text("Shopping List", style = MaterialTheme.typography.headlineSmall)
                state.message?.let { msg ->
                    Spacer(Modifier.height(6.dp))
                    ExpiryBadge(label = msg, status = FreshnessStatus.SAFE)
                }
                state.errorMessage?.takeIf { !showAddSheet && !showCapDialog && !showFitDialog }?.let {
                    Spacer(Modifier.height(6.dp))
                    ErrorBanner(it)
                }
            }

            // Live Basket Meter & Trip Budget Cap card
            item(contentType = "basket_card") {
                CoachMarkEffect(id = CoachMarkId.SHOPPING_BUDGET_COMPLETE, condition = state.resolvedItems.isNotEmpty())
                val basket = state.basketSummary
                val cap = basket.budgetCapMinor
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .coachMarkTarget(CoachMarkId.SHOPPING_BUDGET_COMPLETE),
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
                            Column {
                                Text("Trip Basket Estimate", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "${basket.checkedCount}/${basket.totalCount} checked • List total ${Money(basket.allEstimatedMinor, state.currencyCode).format()}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (state.canEdit) {
                                TextButton(onClick = {
                                    viewModel.onIntent(ShoppingIntent.ClearMessages)
                                    showCapDialog = true
                                }) {
                                    Text(
                                        if (cap != null) "Cap: ${Money(cap, state.currencyCode).format()}"
                                        else "Set Cap",
                                    )
                                }
                            }
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            MoneyText(Money(basket.checkedEstimatedMinor, state.currencyCode))
                            if (cap != null) {
                                Text(
                                    text = "of ${Money(cap, state.currencyCode).format()} cap",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (cap != null && cap > 0L) {
                            val ratio = basket.checkedEstimatedMinor.toFloat() / cap.toFloat()
                            val semantics = SemiThemeTokens.semantics
                            val barColor = when {
                                ratio > 1f -> semantics.dangerRed
                                ratio >= 0.8f -> semantics.warnAmber
                                else -> semantics.freshGreen
                            }
                            LinearProgressIndicator(
                                progress = { ratio.coerceIn(0f, 1f) },
                                color = barColor,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if (basket.checkedUnpricedCount > 0 || basket.allUnpricedCount > 0) {
                            val unpriced = if (basket.checkedCount > 0) basket.checkedUnpricedCount else basket.allUnpricedCount
                            if (unpriced > 0) {
                                Text(
                                    text = "Note: $unpriced unpriced item(s) excluded from estimate.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (basket.overBudgetMinor > 0L) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Over cap by ${Money(basket.overBudgetMinor, state.currencyCode).format()}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.error,
                                )
                                if (state.canEdit && state.fitToBudgetDeferrals.isNotEmpty()) {
                                    OutlinedButton(onClick = { showFitDialog = true }) {
                                        Text("Fit to Budget")
                                    }
                                }
                            }
                        }
                        if (state.canEdit && basket.checkedCount > 0) {
                            Button(
                                onClick = onCompleteTrip,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("Complete Trip (${basket.checkedCount} checked)")
                            }
                        }
                    }
                }
            }

            // Filter & Action chips
            item(contentType = "filters") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterChip(
                        selected = state.priceMode == PriceMode.LOWEST,
                        onClick = { viewModel.onIntent(ShoppingIntent.SetPriceMode(PriceMode.LOWEST)) },
                        enabled = state.canEdit,
                        label = { Text("Lowest Price") },
                    )
                    FilterChip(
                        selected = state.priceMode == PriceMode.RECENT,
                        onClick = { viewModel.onIntent(ShoppingIntent.SetPriceMode(PriceMode.RECENT)) },
                        enabled = state.canEdit,
                        label = { Text("Most Recent") },
                    )
                    FilterChip(
                        selected = state.groupBy == ShoppingGroupBy.STORE,
                        onClick = { viewModel.onIntent(ShoppingIntent.SetGroupBy(ShoppingGroupBy.STORE)) },
                        enabled = state.canEdit,
                        label = { Text("By Store") },
                    )
                    FilterChip(
                        selected = state.groupBy == ShoppingGroupBy.CATEGORY,
                        onClick = { viewModel.onIntent(ShoppingIntent.SetGroupBy(ShoppingGroupBy.CATEGORY)) },
                        enabled = state.canEdit,
                        label = { Text("By Category") },
                    )
                }
                if (state.canEdit) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 8.dp),
                    ) {
                        OutlinedButton(
                            onClick = { viewModel.onIntent(ShoppingIntent.SyncLowStock) },
                            enabled = !state.isBusy,
                            modifier = Modifier.weight(1f),
                        ) { Text("Sync Low Stock") }
                        OutlinedButton(
                            onClick = {
                                viewModel.onIntent(ShoppingIntent.ClearMessages)
                                showAddSheet = true
                            },
                            enabled = !state.isBusy,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text(" Add Item")
                        }
                    }
                }
            }

            if (state.resolvedItems.isEmpty()) {
                item(contentType = "empty") {
                    EmptyStateView(
                        title = "Your shopping list is empty",
                        subtitle = "Add missing items from recipes, tap Sync Low Stock, or add items manually.",
                        actionLabel = if (state.canEdit) "Sync Low Stock" else null,
                        onAction = if (state.canEdit) {
                            { viewModel.onIntent(ShoppingIntent.SyncLowStock) }
                        } else {
                            null
                        },
                        secondaryActionLabel = if (state.canEdit) "Add Item" else null,
                        onSecondaryAction = if (state.canEdit) {
                            {
                                viewModel.onIntent(ShoppingIntent.ClearMessages)
                                showAddSheet = true
                            }
                        } else {
                            null
                        },
                    )
                }
            } else {
                grouped.forEach { (groupName, groupEntries) ->
                    item(key = "hdr-$groupName", contentType = "group_header") {
                        Text(
                            text = "$groupName (${groupEntries.size})",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    items(
                        items = groupEntries,
                        key = { it.item.id.value },
                        contentType = { "shopping_item" },
                    ) { entry ->
                        ShoppingItemRow(
                            entry = entry,
                            currencyCode = state.currencyCode,
                            canEdit = state.canEdit,
                            onToggleChecked = { checked ->
                                viewModel.onIntent(ShoppingIntent.ToggleChecked(entry.item.id, checked))
                            },
                            onTogglePriority = {
                                viewModel.onIntent(ShoppingIntent.TogglePriority(entry.item))
                            },
                            onDelete = {
                                viewModel.onIntent(ShoppingIntent.DeleteItem(entry.item.id))
                            },
                        )
                    }
                }
            }

            if (state.recentPurchases.isNotEmpty()) {
                item(contentType = "section_header") {
                    Text(
                        text = "Recent Purchases",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                items(
                    items = state.recentPurchases,
                    key = { "pur-${it.id.value}" },
                    contentType = { "purchase" },
                ) { purchase ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenPurchase(purchase.id) },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = purchase.storeName.ifBlank { "Grocery Trip" },
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                Text(
                                    text = "${formatEpochMillisDate(purchase.purchasedAtEpochMillis)} • ${purchase.lineItems.size} items",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            MoneyText(Money(purchase.totalMinor, purchase.currencyCode ?: state.currencyCode))
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(72.dp)) }
        }
    }

    if (showCapDialog) {
        val spec = CurrencySpec.fromCode(state.currencyCode)
        var capText by rememberSaveable {
            mutableStateOf(state.config.budgetCapMinor?.let { spec.formatMinorForInput(it) }.orEmpty())
        }
        AlertDialog(
            onDismissRequest = {
                if (!state.isBusy) {
                    viewModel.onIntent(ShoppingIntent.ClearMessages)
                    showCapDialog = false
                }
            },
            title = { Text("Trip Budget Cap") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = capText,
                        onValueChange = { capText = it },
                        label = { Text("Cap (${spec.symbol}, blank to clear)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        enabled = !state.isBusy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    state.errorMessage?.let { ErrorBanner(it) }
                }
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.onIntent(ShoppingIntent.UpdateBudgetCap(capText)) },
                    enabled = !state.isBusy,
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        viewModel.onIntent(ShoppingIntent.ClearMessages)
                        showCapDialog = false
                    },
                    enabled = !state.isBusy,
                ) { Text("Cancel") }
            },
        )
    }

    if (showFitDialog) {
        AlertDialog(
            onDismissRequest = { if (!state.isBusy) showFitDialog = false },
            title = { Text("Fit to Budget") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Uncheck these Nice-to-Have items to fit your trip budget cap:")
                    state.fitToBudgetDeferrals.forEach { entry ->
                        val priceStr = entry.resolvedEstCostMinor?.let { Money(it, state.currencyCode).format() } ?: "—"
                        Text("• ${entry.item.label} ($priceStr)", style = MaterialTheme.typography.bodyMedium)
                    }
                    state.errorMessage?.let { ErrorBanner(it) }
                }
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.onIntent(ShoppingIntent.ApplyFitToBudget) },
                    enabled = !state.isBusy,
                ) { Text("Uncheck Items") }
            },
            dismissButton = {
                TextButton(onClick = { showFitDialog = false }, enabled = !state.isBusy) { Text("Cancel") }
            },
        )
    }

    if (showAddSheet) {
        AddShoppingItemSheet(
            ingredients = state.ingredients,
            isBusy = state.isBusy,
            errorMessage = state.errorMessage,
            onClearError = { viewModel.onIntent(ShoppingIntent.ClearMessages) },
            onAdd = { ing, label, priority ->
                viewModel.onIntent(ShoppingIntent.AddManualItem(ing, label, priority))
            },
            onDismiss = {
                viewModel.onIntent(ShoppingIntent.ClearMessages)
                showAddSheet = false
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShoppingItemRow(
    entry: ResolvedShoppingItem,
    currencyCode: String,
    canEdit: Boolean,
    onToggleChecked: (Boolean) -> Unit,
    onTogglePriority: () -> Unit,
    onDelete: () -> Unit,
) {
    val item = entry.item
    val packQty = item.suggestedPackQty
    val unit = item.unit
    val deficit = item.deficitQty
    val subtitleParts = buildList {
        if (deficit != null && unit != null && deficit > 0.0) {
            add("Need ${QuantityFormatter.formatPretty(deficit, unit.baseUnit)}")
        }
        if (packQty != null && unit != null) {
            val count = item.suggestedPackCount ?: 1
            add("Buy $count × ${QuantityFormatter.formatCompactNumber(packQty)} ${unit.label}")
        }
        entry.resolvedStoreName?.takeIf { it.isNotBlank() }?.let { add(it) }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(
                checked = item.checked,
                onCheckedChange = onToggleChecked,
                enabled = canEdit,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(item.label, style = MaterialTheme.typography.bodyLarge)
                if (subtitleParts.isNotEmpty()) {
                    Text(
                        text = subtitleParts.joinToString(" • "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = item.priority == ShoppingPriority.MUST_HAVE,
                        onClick = onTogglePriority,
                        enabled = canEdit,
                        label = {
                            Text(
                                if (item.priority == ShoppingPriority.MUST_HAVE) "Must-Have" else "Nice-to-Have",
                                style = MaterialTheme.typography.labelSmall,
                            )
                        },
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                val est = entry.resolvedEstCostMinor
                if (est != null) {
                    MoneyText(Money(est, currencyCode))
                } else {
                    Text("No price", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (canEdit) {
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete item", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

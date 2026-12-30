package id.aktiadi.semi.wear

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.foundation.pager.HorizontalPager
import androidx.wear.compose.foundation.pager.rememberPagerState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CheckboxButton
import androidx.wear.compose.material3.CompactButton
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.HorizontalPageIndicator
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import id.aktiadi.semi.core.model.StapleLevel
import id.aktiadi.semi.core.model.TrackingMode
import id.aktiadi.semi.core.model.WatchShoppingItem
import id.aktiadi.semi.core.model.WidgetStockItem
import kotlinx.coroutines.delay

@Composable
fun SemiWearApp(
    state: WearUiState,
    onRefresh: () -> Unit,
    onSubtract: (String) -> Unit,
    onUndo: () -> Unit,
    onToggleShopping: (String, Boolean) -> Unit,
    onToggleHideChecked: () -> Unit,
    onClearStatus: () -> Unit,
) {
    LaunchedEffect(state.statusMessage) {
        if (state.statusMessage != null) {
            delay(3_000L)
            onClearStatus()
        }
    }

    MaterialTheme {
        val pagerState = rememberPagerState(pageCount = { 2 })
        AppScaffold {
            Box(modifier = Modifier.fillMaxSize()) {
                HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
                    when (page) {
                        0 -> WearStockScreen(
                            state = state,
                            onRefresh = onRefresh,
                            onSubtract = onSubtract,
                            onUndo = onUndo,
                        )
                        else -> WearShoppingScreen(
                            state = state,
                            onRefresh = onRefresh,
                            onToggleShopping = onToggleShopping,
                            onToggleHideChecked = onToggleHideChecked,
                        )
                    }
                }
                HorizontalPageIndicator(
                    pagerState = pagerState,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 4.dp),
                )
                state.statusMessage?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (state.isError) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 18.dp, start = 16.dp, end = 16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun WearStockScreen(
    state: WearUiState,
    onRefresh: () -> Unit,
    onSubtract: (String) -> Unit,
    onUndo: () -> Unit,
) {
    val listState = rememberScalingLazyListState()
    val snapshot = state.snapshot

    ScreenScaffold(scrollState = listState) {
        ScalingLazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 28.dp, bottom = 30.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item(key = "header") {
                ListHeader {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = if (snapshot?.householdId?.isNotBlank() == true) {
                                snapshot.householdName.takeIf { it.isNotBlank() } ?: "SEMI Stock"
                            } else {
                                "SEMI Stock"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (snapshot?.signedIn == true && snapshot.householdId.isNotBlank() && !snapshot.canEdit) {
                            Text(
                                text = "View only",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            if (snapshot == null || !snapshot.signedIn) {
                item(key = "empty_signed_out") {
                    EmptyWatchMessage(
                        title = if (snapshot == null) "Waiting for phone" else "Sign in on phone",
                        subtitle = "Open SEMI on your phone to sync your kitchen.",
                        isSyncing = state.isSyncing,
                        onRefresh = onRefresh,
                    )
                }
            } else if (snapshot.householdId.isBlank()) {
                item(key = "empty_no_home") {
                    EmptyWatchMessage(
                        title = "No home yet",
                        subtitle = "Open SEMI on your phone to create or join a home.",
                        isSyncing = state.isSyncing,
                        onRefresh = onRefresh,
                    )
                }
            } else {
                item(key = "actions_row") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CompactButton(onClick = onRefresh, enabled = !state.isSyncing) {
                            Text(if (state.isSyncing) "..." else "Sync")
                        }
                        if (snapshot.lastStockAction != null && snapshot.canEdit) {
                            Spacer(modifier = Modifier.width(6.dp))
                            CompactButton(onClick = onUndo, enabled = !state.isSyncing) {
                                Text("Undo")
                            }
                        }
                    }
                }

                if (snapshot.stockItems.isEmpty()) {
                    item(key = "no_stock") {
                        Text(
                            text = "No stock items yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        )
                    }
                } else {
                    items(items = snapshot.stockItems, key = { it.ingredientId }) { item ->
                        StockWatchRow(
                            item = item,
                            canEdit = snapshot.canEdit,
                            isSyncing = state.isSyncing,
                            onSubtract = { onSubtract(item.ingredientId) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StockWatchRow(
    item: WidgetStockItem,
    canEdit: Boolean,
    isSyncing: Boolean,
    onSubtract: () -> Unit,
) {
    val isOut = when (item.trackingMode) {
        TrackingMode.EXACT -> item.cachedTotalQty <= 1e-9
        TrackingMode.LEVEL -> item.stapleLevel == StapleLevel.OUT
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
            Text(
                text = item.name,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (item.isExpiringSoon) "${item.formattedQty} • Soon" else item.formattedQty,
                style = MaterialTheme.typography.labelSmall,
                color = if (item.isExpiringSoon) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        FilledTonalButton(
            onClick = onSubtract,
            enabled = canEdit && !isOut && !isSyncing,
            modifier = Modifier.height(38.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
        ) {
            Text("−")
        }
    }
}

@Composable
private fun WearShoppingScreen(
    state: WearUiState,
    onRefresh: () -> Unit,
    onToggleShopping: (String, Boolean) -> Unit,
    onToggleHideChecked: () -> Unit,
) {
    val listState = rememberScalingLazyListState()
    val snapshot = state.snapshot

    ScreenScaffold(scrollState = listState) {
        ScalingLazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 28.dp, bottom = 30.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item(key = "shopping_header") {
                ListHeader {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = if (snapshot?.signedIn == true && snapshot.householdId.isNotBlank()) {
                                "Shopping (${state.uncheckedCount})"
                            } else {
                                "Shopping"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (snapshot == null || !snapshot.signedIn) {
                item(key = "shopping_signed_out") {
                    EmptyWatchMessage(
                        title = if (snapshot == null) "Waiting for phone" else "Sign in on phone",
                        subtitle = "Open SEMI on your phone to sync your list.",
                        isSyncing = state.isSyncing,
                        onRefresh = onRefresh,
                    )
                }
            } else if (snapshot.householdId.isBlank()) {
                item(key = "shopping_no_home") {
                    EmptyWatchMessage(
                        title = "No home yet",
                        subtitle = "Open SEMI on your phone to create or join a home.",
                        isSyncing = state.isSyncing,
                        onRefresh = onRefresh,
                    )
                }
            } else {
                item(key = "shopping_controls") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        CompactButton(onClick = onToggleHideChecked) {
                            Text(if (state.hideChecked) "Show done" else "Hide done")
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        CompactButton(onClick = onRefresh, enabled = !state.isSyncing) {
                            Text(if (state.isSyncing) "..." else "Sync")
                        }
                    }
                }

                val visible = state.visibleShoppingItems
                if (visible.isEmpty()) {
                    item(key = "shopping_empty") {
                        Text(
                            text = if (snapshot.shoppingItems.isEmpty()) {
                                "Shopping list is empty."
                            } else {
                                "All items checked!"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        )
                    }
                } else {
                    items(items = visible, key = { it.itemId }) { item ->
                        ShoppingWatchRow(
                            item = item,
                            canEdit = snapshot.canEdit,
                            isSyncing = state.isSyncing,
                            onToggle = { checked -> onToggleShopping(item.itemId, checked) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ShoppingWatchRow(
    item: WatchShoppingItem,
    canEdit: Boolean,
    isSyncing: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    CheckboxButton(
        checked = item.checked,
        onCheckedChange = { if (canEdit && !isSyncing) onToggle(it) },
        enabled = canEdit && !isSyncing,
        modifier = Modifier.fillMaxWidth(),
        label = {
            Text(
                text = item.label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textDecoration = if (item.checked) TextDecoration.LineThrough else TextDecoration.None,
            )
        },
        secondaryLabel = item.subtitle?.let { sub ->
            {
                Text(
                    text = sub,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
    )
}

@Composable
private fun EmptyWatchMessage(
    title: String,
    subtitle: String,
    isSyncing: Boolean,
    onRefresh: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            textAlign = TextAlign.Center,
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Button(
            onClick = onRefresh,
            enabled = !isSyncing,
            colors = ButtonDefaults.buttonColors(),
        ) {
            Text(if (isSyncing) "..." else "Refresh")
        }
    }
}

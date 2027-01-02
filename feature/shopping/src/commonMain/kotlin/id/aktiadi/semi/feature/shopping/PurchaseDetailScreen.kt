package id.aktiadi.semi.feature.shopping

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import id.aktiadi.semi.core.domain.AnalyticsTracker
import id.aktiadi.semi.core.domain.AppResult
import id.aktiadi.semi.core.domain.ErrorReporter
import id.aktiadi.semi.core.domain.HouseholdRepository
import id.aktiadi.semi.core.domain.NoOpAnalyticsTracker
import id.aktiadi.semi.core.domain.NoOpErrorReporter
import id.aktiadi.semi.core.domain.PhotoStorage
import id.aktiadi.semi.core.domain.PurchaseRepository
import id.aktiadi.semi.core.domain.SessionManager
import id.aktiadi.semi.core.domain.reportIfUnexpected
import id.aktiadi.semi.core.model.CurrencySpec
import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.MemberRole
import id.aktiadi.semi.core.model.Money
import id.aktiadi.semi.core.model.PhotoId
import id.aktiadi.semi.core.model.Purchase
import id.aktiadi.semi.core.model.PurchaseId
import id.aktiadi.semi.core.model.QuantityFormatter
import id.aktiadi.semi.core.model.formatEpochMillisDate
import id.aktiadi.semi.core.ui.components.EmptyStateView
import id.aktiadi.semi.core.ui.components.ErrorBanner
import id.aktiadi.semi.core.ui.components.MoneyText
import id.aktiadi.semi.core.ui.components.PhotoViewerDialog
import id.aktiadi.semi.core.ui.mvi.MviViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

@Serializable
data class PurchaseDetailRoute(val purchaseId: String)

data class PurchaseDetailState(
    val activeHouseholdId: HouseholdId? = null,
    val currencyCode: String = CurrencySpec.IDR.code,
    val purchase: Purchase? = null,
    val canEdit: Boolean = false,
    val isLoading: Boolean = true,
    val isBusy: Boolean = false,
    val errorMessage: String? = null,
)

sealed interface PurchaseDetailIntent {
    data class Load(val purchaseId: PurchaseId) : PurchaseDetailIntent
    data class DeletePurchase(val removeLinkedBatches: Boolean) : PurchaseDetailIntent
    data object ClearError : PurchaseDetailIntent
}

sealed interface PurchaseDetailEffect {
    data object Deleted : PurchaseDetailEffect
}

@OptIn(ExperimentalCoroutinesApi::class)
class PurchaseDetailViewModel(
    private val sessionManager: SessionManager,
    private val householdRepository: HouseholdRepository,
    private val purchaseRepository: PurchaseRepository,
    private val analyticsTracker: AnalyticsTracker = NoOpAnalyticsTracker,
    private val errorReporter: ErrorReporter = NoOpErrorReporter,
) : MviViewModel<PurchaseDetailState, PurchaseDetailIntent, PurchaseDetailEffect>(PurchaseDetailState()) {

    private val purchaseIdFlow = MutableStateFlow<PurchaseId?>(null)

    init {
        viewModelScope.launch {
            val ctxFlow = sessionManager.currentUserId
                .flatMapLatest { uid ->
                    if (uid == null) flowOf(Pair(null, emptyList<id.aktiadi.semi.core.model.Household>()))
                    else householdRepository.observeHouseholds(uid)
                        .catch { e ->
                            if (e is CancellationException) throw e
                            emit(emptyList())
                        }
                        .flatMapLatest { homes -> flowOf(uid to homes) }
                }
                .combine(sessionManager.activeHouseholdId) { (uid, homes), activeId ->
                    val active = homes.firstOrNull { it.id == activeId } ?: homes.firstOrNull()
                    uid to active
                }

            combine(ctxFlow, purchaseIdFlow) { (uid, active), pid ->
                Triple(uid, active, pid)
            }.flatMapLatest { (uid, active, pid) ->
                if (uid == null || active == null || pid == null) {
                    flowOf(LoadedDetail(isLoading = pid == null || active == null))
                } else {
                    val purchaseFlow = purchaseRepository.observePurchase(active.id, pid)
                        .catch { e ->
                            if (e is CancellationException) throw e
                            emit(null)
                        }
                    val canEditFlow = householdRepository.observeMembers(active.id)
                        .catch { e ->
                            if (e is CancellationException) throw e
                            emit(emptyList())
                        }
                        .combine(flowOf(uid)) { members, currentUid ->
                            val role = members.firstOrNull { it.userId == currentUid }?.role
                            role == MemberRole.OWNER || role == MemberRole.MEMBER
                        }
                    combine(purchaseFlow, canEditFlow) { purchase, canEdit ->
                        LoadedDetail(
                            householdId = active.id,
                            currencyCode = purchase?.currencyCode ?: active.currencyCode,
                            purchase = purchase,
                            canEdit = canEdit,
                            isLoading = false,
                        )
                    }
                }
            }.collect { loaded ->
                updateState {
                    it.copy(
                        activeHouseholdId = loaded.householdId,
                        currencyCode = loaded.currencyCode,
                        purchase = loaded.purchase,
                        canEdit = loaded.canEdit,
                        isLoading = loaded.isLoading,
                    )
                }
            }
        }
    }

    private data class LoadedDetail(
        val householdId: HouseholdId? = null,
        val currencyCode: String = CurrencySpec.IDR.code,
        val purchase: Purchase? = null,
        val canEdit: Boolean = false,
        val isLoading: Boolean = true,
    )

    override fun reduce(state: PurchaseDetailState, intent: PurchaseDetailIntent): PurchaseDetailState = when (intent) {
        PurchaseDetailIntent.ClearError -> state.copy(errorMessage = null)
        else -> state
    }

    override fun handleIntent(intent: PurchaseDetailIntent) {
        when (intent) {
            is PurchaseDetailIntent.Load -> purchaseIdFlow.value = intent.purchaseId
            is PurchaseDetailIntent.DeletePurchase -> deletePurchase(intent.removeLinkedBatches)
            else -> Unit
        }
    }

    private fun deletePurchase(removeLinkedBatches: Boolean) {
        val current = state.value
        val hid = current.activeHouseholdId ?: return
        val pid = current.purchase?.id ?: return
        if (!current.canEdit || current.isBusy) return

        updateState { it.copy(isBusy = true, errorMessage = null) }
        viewModelScope.launch {
            when (val res = purchaseRepository.deletePurchase(hid, pid, removeLinkedBatches)) {
                is AppResult.Success -> {
                    analyticsTracker.logEvent(
                        "purchase_deleted",
                        mapOf("removed_batches" to removeLinkedBatches.toString()),
                    )
                    updateState { it.copy(isBusy = false) }
                    emitEffect(PurchaseDetailEffect.Deleted)
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "purchase_detail_delete")
                    updateState { it.copy(isBusy = false, errorMessage = res.error.message) }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PurchaseDetailScreen(
    purchaseId: PurchaseId,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onEdit: (PurchaseId) -> Unit = {},
    viewModel: PurchaseDetailViewModel = koinViewModel(),
    photoStorage: PhotoStorage = koinInject(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var showDeleteDialog by rememberSaveable { mutableStateOf(false) }
    var removeLinkedBatches by rememberSaveable { mutableStateOf(true) }
    var viewingPhotoIdValue by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(purchaseId) {
        viewModel.onIntent(PurchaseDetailIntent.Load(purchaseId))
    }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            if (effect is PurchaseDetailEffect.Deleted) {
                showDeleteDialog = false
                onBack()
            }
        }
    }

    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text("Purchase Detail") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (state.canEdit && state.purchase != null) {
                        IconButton(
                            onClick = { onEdit(purchaseId) },
                            enabled = !state.isBusy,
                        ) {
                            Icon(
                                Icons.Filled.Edit,
                                contentDescription = "Edit purchase",
                            )
                        }
                        IconButton(
                            onClick = { showDeleteDialog = true },
                            enabled = !state.isBusy,
                        ) {
                            Icon(
                                Icons.Filled.Delete,
                                contentDescription = "Delete purchase",
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        val purchase = state.purchase
        when {
            state.isLoading -> Box(
                modifier = Modifier.fillMaxSize().padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
            purchase == null -> Column(
                modifier = Modifier.fillMaxSize().padding(innerPadding),
            ) {
                EmptyStateView(
                    title = "Purchase not found",
                    subtitle = "This grocery trip may have been deleted.",
                )
            }
            else -> LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    state.errorMessage?.let { ErrorBanner(it) }
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = purchase.storeName.ifBlank { "Grocery Trip" },
                                style = MaterialTheme.typography.titleLarge,
                            )
                            Text(
                                text = formatEpochMillisDate(purchase.purchasedAtEpochMillis),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("${purchase.lineItems.size} items", style = MaterialTheme.typography.labelLarge)
                                MoneyText(Money(purchase.totalMinor, state.currencyCode))
                            }
                        }
                    }
                }

                item(contentType = "section_header") {
                    Text("Line Items", style = MaterialTheme.typography.titleMedium)
                }

                itemsIndexed(
                    items = purchase.lineItems,
                    key = { idx, line -> "${line.ingredientId.value}-$idx" },
                    contentType = { _, _ -> "purchase_line" },
                ) { _, line ->
                    val refLabel = line.unit.pricingReferenceUnit.label
                    val linePackQty = line.packQty
                    val qtySummary = if ((line.packCount ?: 1) > 1 && linePackQty != null) {
                        "${line.packCount} × ${QuantityFormatter.formatCompactNumber(linePackQty)} ${line.unit.label}"
                    } else {
                        "${QuantityFormatter.formatCompactNumber(line.quantity)} ${line.unit.label}"
                    }
                    Card(
                        modifier = Modifier.fillMaxWidth(),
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
                                Text(
                                    text = line.ingredientName.ifBlank { "Ingredient" },
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                Text(
                                    text = buildString {
                                        append(qtySummary)
                                        line.expiryDate?.let { append(" • Exp $it") }
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = "${Money(line.unitCostMinor, state.currencyCode).format()} / $refLabel",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            MoneyText(Money(line.totalPriceMinor, state.currencyCode))
                        }
                    }
                }

                if (purchase.receiptPhotoIds.isNotEmpty()) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text("Receipt Photos", style = MaterialTheme.typography.titleMedium)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    purchase.receiptPhotoIds.forEachIndexed { idx, photoId ->
                                        OutlinedButton(onClick = { viewingPhotoIdValue = photoId.value }) {
                                            Text("View Receipt ${idx + 1}")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { if (!state.isBusy) showDeleteDialog = false },
            title = { Text("Delete purchase?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("This removes the receipt photos and price history recorded by this trip.")
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Checkbox(
                            checked = removeLinkedBatches,
                            onCheckedChange = { removeLinkedBatches = it },
                            enabled = !state.isBusy,
                        )
                        Text(
                            text = "Also remove remaining stock from batches created by this purchase",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.onIntent(PurchaseDetailIntent.DeletePurchase(removeLinkedBatches)) },
                    enabled = !state.isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }, enabled = !state.isBusy) {
                    Text("Cancel")
                }
            },
        )
    }

    val hid = state.activeHouseholdId
    val photoToView = viewingPhotoIdValue?.let(::PhotoId)
    if (hid != null && photoToView != null) {
        PhotoViewerDialog(
            title = "Receipt Photo",
            householdId = hid,
            photoId = photoToView,
            photoStorage = photoStorage,
            onDismiss = { viewingPhotoIdValue = null },
        )
    }
}

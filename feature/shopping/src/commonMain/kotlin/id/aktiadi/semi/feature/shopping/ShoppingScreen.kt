package id.aktiadi.semi.feature.shopping

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import id.aktiadi.semi.core.domain.HouseholdRepository
import id.aktiadi.semi.core.domain.NoOpPurchaseRepository
import id.aktiadi.semi.core.domain.PurchaseRepository
import id.aktiadi.semi.core.domain.SessionManager
import id.aktiadi.semi.core.model.CurrencySpec
import id.aktiadi.semi.core.model.MemberRole
import id.aktiadi.semi.core.model.Money
import id.aktiadi.semi.core.model.PriceMode
import id.aktiadi.semi.core.model.Purchase
import id.aktiadi.semi.core.model.PurchaseId
import id.aktiadi.semi.core.ui.components.EmptyStateView
import id.aktiadi.semi.core.ui.components.MoneyText
import id.aktiadi.semi.core.ui.mvi.MviViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

@Serializable
data object ShoppingRoute

data class ShoppingState(
    val priceMode: PriceMode = PriceMode.LOWEST,
    val currencyCode: String = CurrencySpec.IDR.code,
    val canEdit: Boolean = false,
    val recentPurchases: List<Purchase> = emptyList(),
)

sealed interface ShoppingIntent {
    data class SetPriceMode(val mode: PriceMode) : ShoppingIntent
}

sealed interface ShoppingEffect

@OptIn(ExperimentalCoroutinesApi::class)
class ShoppingViewModel(
    private val sessionManager: SessionManager? = null,
    private val householdRepository: HouseholdRepository? = null,
    private val purchaseRepository: PurchaseRepository = NoOpPurchaseRepository,
) : MviViewModel<ShoppingState, ShoppingIntent, ShoppingEffect>(ShoppingState()) {

    init {
        if (sessionManager != null && householdRepository != null) {
            viewModelScope.launch {
                sessionManager.currentUserId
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
                    .flatMapLatest { (uid, active) ->
                        if (uid == null || active == null) {
                            flowOf(Triple(CurrencySpec.IDR.code, false, emptyList<Purchase>()))
                        } else {
                            val purchasesFlow = purchaseRepository.observePurchases(active.id)
                                .catch { e ->
                                    if (e is CancellationException) throw e
                                    emit(emptyList())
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
                            combine(purchasesFlow, canEditFlow) { purchases, canEdit ->
                                Triple(active.currencyCode, canEdit, purchases)
                            }
                        }
                    }
                    .collect { (currency, canEdit, purchases) ->
                        updateState {
                            it.copy(
                                currencyCode = currency,
                                canEdit = canEdit,
                                recentPurchases = purchases.take(15),
                            )
                        }
                    }
            }
        }
    }

    override fun reduce(state: ShoppingState, intent: ShoppingIntent): ShoppingState = when (intent) {
        is ShoppingIntent.SetPriceMode -> state.copy(priceMode = intent.mode)
    }
}

val shoppingModule = module {
    viewModel {
        ShoppingViewModel(
            sessionManager = get(),
            householdRepository = get(),
            purchaseRepository = get(),
        )
    }
    viewModel {
        LogPurchaseViewModel(
            sessionManager = get(),
            householdRepository = get(),
            inventoryRepository = get(),
            purchaseRepository = get(),
            photoStorage = get(),
            analyticsTracker = get(),
            errorReporter = get(),
        )
    }
    viewModel {
        PurchaseDetailViewModel(
            sessionManager = get(),
            householdRepository = get(),
            purchaseRepository = get(),
            analyticsTracker = get(),
            errorReporter = get(),
        )
    }
}

@Composable
fun ShoppingScreen(
    onLogPurchase: () -> Unit = {},
    onOpenPurchase: (PurchaseId) -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: ShoppingViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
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
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text("Shopping List", style = MaterialTheme.typography.headlineSmall)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 8.dp),
                ) {
                    FilterChip(
                        selected = state.priceMode == PriceMode.LOWEST,
                        onClick = { viewModel.onIntent(ShoppingIntent.SetPriceMode(PriceMode.LOWEST)) },
                        label = { Text("Lowest Price") },
                    )
                    FilterChip(
                        selected = state.priceMode == PriceMode.RECENT,
                        onClick = { viewModel.onIntent(ShoppingIntent.SetPriceMode(PriceMode.RECENT)) },
                        label = { Text("Most Recent") },
                    )
                }
            }
            item {
                EmptyStateView(
                    title = "Your shopping list is empty",
                    subtitle = "Missing recipe ingredients and low-stock items will appear here rounded up to your usual pack size.",
                )
            }
            if (state.recentPurchases.isNotEmpty()) {
                item {
                    Text("Recent Purchases", style = MaterialTheme.typography.titleMedium)
                }
                items(state.recentPurchases, key = { it.id.value }) { purchase ->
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
        }
    }
}

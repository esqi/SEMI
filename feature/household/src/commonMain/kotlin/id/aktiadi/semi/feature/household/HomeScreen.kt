package id.aktiadi.semi.feature.household

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import id.aktiadi.semi.core.domain.SessionManager
import id.aktiadi.semi.core.model.FreshnessStatus
import id.aktiadi.semi.core.model.Money
import id.aktiadi.semi.core.ui.components.EmptyStateView
import id.aktiadi.semi.core.ui.components.ExpiryBadge
import id.aktiadi.semi.core.ui.components.MoneyText
import id.aktiadi.semi.core.ui.mvi.MviViewModel
import kotlinx.serialization.Serializable
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

@Serializable
data object HomeRoute

data class HomeState(
    val householdName: String = "My Home",
    val monthlyBudget: Money = Money(0L, "IDR"),
    val monthlySpent: Money = Money(0L, "IDR"),
    val expiringSoonCount: Int = 0,
    val leftoverCount: Int = 0,
)

sealed interface HomeIntent {
    data object Refresh : HomeIntent
}

sealed interface HomeEffect

class HomeViewModel(
    private val sessionManager: SessionManager,
) : MviViewModel<HomeState, HomeIntent, HomeEffect>(HomeState()) {
    override fun reduce(state: HomeState, intent: HomeIntent): HomeState = when (intent) {
        HomeIntent.Refresh -> state
    }
}

val householdModule = module {
    viewModelOf(::HomeViewModel)
}

@Composable
fun HomeScreen(
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = state.householdName,
            style = MaterialTheme.typography.headlineSmall,
        )
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("Monthly Groceries Budget", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MoneyText(state.monthlySpent)
                    Text("spent", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                ExpiryBadge(
                    label = if (state.expiringSoonCount == 0) "No items expiring soon" else "${state.expiringSoonCount} expiring soon",
                    status = if (state.expiringSoonCount == 0) FreshnessStatus.SAFE else FreshnessStatus.EAT_TODAY,
                )
            }
        }
        EmptyStateView(
            title = "Welcome to SEMI",
            subtitle = "Log a grocery trip or add your first ingredient to unlock leftovers, recipe matches, and budget tracking.",
        )
    }
}

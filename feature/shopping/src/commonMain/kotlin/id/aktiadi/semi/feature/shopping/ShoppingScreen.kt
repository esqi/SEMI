package id.aktiadi.semi.feature.shopping

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import id.aktiadi.semi.core.model.PriceMode
import id.aktiadi.semi.core.ui.components.EmptyStateView
import id.aktiadi.semi.core.ui.mvi.MviViewModel
import kotlinx.serialization.Serializable
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

@Serializable
data object ShoppingRoute

data class ShoppingState(
    val priceMode: PriceMode = PriceMode.LOWEST,
)

sealed interface ShoppingIntent {
    data class SetPriceMode(val mode: PriceMode) : ShoppingIntent
}

sealed interface ShoppingEffect

class ShoppingViewModel : MviViewModel<ShoppingState, ShoppingIntent, ShoppingEffect>(ShoppingState()) {
    override fun reduce(state: ShoppingState, intent: ShoppingIntent): ShoppingState = when (intent) {
        is ShoppingIntent.SetPriceMode -> state.copy(priceMode = intent.mode)
    }
}

val shoppingModule = module {
    viewModelOf(::ShoppingViewModel)
}

@Composable
fun ShoppingScreen(
    modifier: Modifier = Modifier,
    viewModel: ShoppingViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Column(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Shopping List", style = MaterialTheme.typography.headlineSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
        EmptyStateView(
            title = "Your shopping list is empty",
            subtitle = "Missing recipe ingredients and low-stock items will appear here rounded up to your usual pack size.",
        )
    }
}

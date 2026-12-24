package id.aktiadi.semi.feature.inventory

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
import id.aktiadi.semi.core.model.StorageZone
import id.aktiadi.semi.core.ui.components.EmptyStateView
import id.aktiadi.semi.core.ui.mvi.MviViewModel
import kotlinx.serialization.Serializable
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

@Serializable
data object FridgeRoute

data class FridgeState(
    val selectedZone: StorageZone? = null,
)

sealed interface FridgeIntent {
    data class SelectZone(val zone: StorageZone?) : FridgeIntent
}

sealed interface FridgeEffect

class FridgeViewModel : MviViewModel<FridgeState, FridgeIntent, FridgeEffect>(FridgeState()) {
    override fun reduce(state: FridgeState, intent: FridgeIntent): FridgeState = when (intent) {
        is FridgeIntent.SelectZone -> state.copy(selectedZone = intent.zone)
    }
}

val inventoryModule = module {
    viewModelOf(::FridgeViewModel)
}

@Composable
fun FridgeScreen(
    modifier: Modifier = Modifier,
    viewModel: FridgeViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Column(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Fridge & Pantry", style = MaterialTheme.typography.headlineSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = state.selectedZone == null,
                onClick = { viewModel.onIntent(FridgeIntent.SelectZone(null)) },
                label = { Text("All") },
            )
            StorageZone.entries.forEach { zone ->
                FilterChip(
                    selected = state.selectedZone == zone,
                    onClick = { viewModel.onIntent(FridgeIntent.SelectZone(zone)) },
                    label = { Text(zone.name.lowercase().replaceFirstChar(Char::uppercase)) },
                )
            }
        }
        EmptyStateView(
            title = "No ingredients yet",
            subtitle = "Add fridge, freezer, or pantry items to track expiry dates, batches, and barcode/expiry photos.",
        )
    }
}

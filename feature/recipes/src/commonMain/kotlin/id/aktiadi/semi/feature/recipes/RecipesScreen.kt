package id.aktiadi.semi.feature.recipes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import id.aktiadi.semi.core.ui.components.EmptyStateView
import id.aktiadi.semi.core.ui.mvi.MviViewModel
import kotlinx.serialization.Serializable
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

@Serializable
data object RecipesRoute

data class RecipesState(
    val leftoverCount: Int = 0,
    val readyCount: Int = 0,
    val almostReadyCount: Int = 0,
)

sealed interface RecipesIntent {
    data object Refresh : RecipesIntent
}

sealed interface RecipesEffect

class RecipesViewModel : MviViewModel<RecipesState, RecipesIntent, RecipesEffect>(RecipesState()) {
    override fun reduce(state: RecipesState, intent: RecipesIntent): RecipesState = when (intent) {
        RecipesIntent.Refresh -> state
    }
}

val recipesModule = module {
    viewModelOf(::RecipesViewModel)
}

@Composable
fun RecipesScreen(
    modifier: Modifier = Modifier,
    viewModel: RecipesViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Column(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Recipes & Leftovers", style = MaterialTheme.typography.headlineSmall)
        Text(
            text = "Eat First: ${state.leftoverCount}  •  Ready: ${state.readyCount}  •  Almost Ready: ${state.almostReadyCount}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        EmptyStateView(
            title = "No recipes saved yet",
            subtitle = "Create recipes to match against your fridge, estimate cost & GGL per serving, and save leftovers for tomorrow.",
        )
    }
}

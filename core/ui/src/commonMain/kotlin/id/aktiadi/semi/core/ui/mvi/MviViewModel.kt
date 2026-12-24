package id.aktiadi.semi.core.ui.mvi

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update

/**
 * Strict MVI base class shared across all SEMI feature modules.
 * - [state]: single source of truth rendered by Compose.
 * - [reduce]: pure synchronous transition for UI state.
 * - [handleIntent]: optional side-effect launcher (coroutines / repositories).
 * - [effects]: buffered one-shot channel for navigation and snackbars.
 */
abstract class MviViewModel<State : Any, Intent : Any, Effect : Any>(
    initialState: State,
) : ViewModel() {
    private val _state = MutableStateFlow(initialState)
    val state: StateFlow<State> = _state.asStateFlow()

    private val _effects = Channel<Effect>(Channel.BUFFERED)
    val effects: Flow<Effect> = _effects.receiveAsFlow()

    protected abstract fun reduce(state: State, intent: Intent): State
    protected open fun handleIntent(intent: Intent) = Unit

    fun onIntent(intent: Intent) {
        _state.update { reduce(it, intent) }
        handleIntent(intent)
    }

    protected fun updateState(transform: (State) -> State) {
        _state.update(transform)
    }

    protected fun emitEffect(effect: Effect) {
        _effects.trySend(effect)
    }
}

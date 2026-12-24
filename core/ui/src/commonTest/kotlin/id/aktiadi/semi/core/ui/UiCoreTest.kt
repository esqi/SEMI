package id.aktiadi.semi.core.ui

import id.aktiadi.semi.core.ui.mvi.MviViewModel
import id.aktiadi.semi.core.ui.platform.DeepLinkHandler
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class UiCoreTest {
    private data class CounterState(val count: Int = 0)
    private sealed interface CounterIntent {
        data object Increment : CounterIntent
    }
    private sealed interface CounterEffect {
        data class Reached(val value: Int) : CounterEffect
    }

    private class CounterViewModel : MviViewModel<CounterState, CounterIntent, CounterEffect>(CounterState()) {
        override fun reduce(state: CounterState, intent: CounterIntent): CounterState = when (intent) {
            CounterIntent.Increment -> state.copy(count = state.count + 1)
        }

        override fun handleIntent(intent: CounterIntent) {
            if (intent is CounterIntent.Increment && state.value.count == 2) {
                emitEffect(CounterEffect.Reached(2))
            }
        }
    }

    @Test
    fun parsesSupportedInviteDeepLinks() {
        assertEquals("ABC123", DeepLinkHandler.parseInviteCode("semi://join/abc123"))
        assertEquals("XYZ789", DeepLinkHandler.parseInviteCode("https://semi.aktiadi.id/join/xyz789?ref=wa"))
        assertEquals("QWE456", DeepLinkHandler.parseInviteCode("https://semi.aktiadi.id/join/qwe456/#top"))
        assertEquals("JKL234", DeepLinkHandler.parseInviteCode("https://aktiadi.id/semi/join/jkl234"))
        assertNull(DeepLinkHandler.parseInviteCode("https://semi.aktiadi.id/join/ab"))
        assertNull(DeepLinkHandler.parseInviteCode("https://semi.aktiadi.id/join/ab-cd!"))
        assertNull(DeepLinkHandler.parseInviteCode("https://example.com/join/abc"))
        assertNull(DeepLinkHandler.parseInviteCode("semi://join/"))
    }

    @Test
    fun mviViewModelReducesStateAndEmitsEffect() = runTest {
        val vm = CounterViewModel()
        vm.onIntent(CounterIntent.Increment)
        assertEquals(1, vm.state.value.count)

        vm.onIntent(CounterIntent.Increment)
        assertEquals(2, vm.state.value.count)
        assertEquals(CounterEffect.Reached(2), vm.effects.first())
    }
}

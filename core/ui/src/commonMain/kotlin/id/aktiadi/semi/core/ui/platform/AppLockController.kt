package id.aktiadi.semi.core.ui.platform

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.time.TimeSource

/**
 * Platform-backed preference persistence for the opt-in Biometric App Lock toggle.
 */
expect object AppLockPreferences {
    fun isEnabled(): Boolean
    fun setEnabled(enabled: Boolean)
}

data class AppLockState(
    val isEnabled: Boolean = false,
    val isLocked: Boolean = false,
)

/**
 * Pure, unit-testable state machine controlling cold-launch and 60-second background relock.
 * Uses idempotent per-flow tokens so double-taps never leave background relock permanently suppressed.
 */
private val monotonicOrigin = TimeSource.Monotonic.markNow()

class AppLockStateMachine(
    initialEnabled: Boolean,
    private val gracePeriodMs: Long = DEFAULT_GRACE_PERIOD_MS,
    private val nowMillis: () -> Long = { monotonicOrigin.elapsedNow().inWholeMilliseconds },
) {
    private var enabled: Boolean = initialEnabled
    private var locked: Boolean = initialEnabled
    private var backgroundedAtMs: Long? = null
    private var isStopped: Boolean = false
    private val activeExternalFlows = mutableSetOf<String>()

    fun snapshot(): AppLockState = AppLockState(isEnabled = enabled, isLocked = locked)

    fun setEnabled(nextEnabled: Boolean): AppLockState {
        enabled = nextEnabled
        if (!nextEnabled) {
            locked = false
            backgroundedAtMs = null
        }
        return snapshot()
    }

    fun unlock(): AppLockState {
        locked = false
        backgroundedAtMs = null
        return snapshot()
    }

    fun beginExternalFlow(token: String = DEFAULT_FLOW_TOKEN) {
        activeExternalFlows += token
    }

    fun endExternalFlow(token: String = DEFAULT_FLOW_TOKEN) {
        activeExternalFlows.remove(token)
        // If the app moved to background while a prompt/picker was open and it closed while still stopped,
        // start the grace period now so returning >=60s later still relocks.
        if (enabled && isStopped && activeExternalFlows.isEmpty() && backgroundedAtMs == null) {
            backgroundedAtMs = nowMillis()
        }
    }

    fun onAppStopped(): AppLockState {
        isStopped = true
        if (enabled && activeExternalFlows.isEmpty() && backgroundedAtMs == null) {
            backgroundedAtMs = nowMillis()
        }
        return snapshot()
    }

    fun onAppStarted(): AppLockState {
        isStopped = false
        val bgAt = backgroundedAtMs
        backgroundedAtMs = null
        if (enabled && activeExternalFlows.isEmpty() && bgAt != null && (nowMillis() - bgAt) >= gracePeriodMs) {
            locked = true
        }
        return snapshot()
    }

    fun resetOnSignOut(): AppLockState {
        enabled = false
        locked = false
        backgroundedAtMs = null
        isStopped = false
        activeExternalFlows.clear()
        return snapshot()
    }

    companion object {
        const val DEFAULT_GRACE_PERIOD_MS = 60_000L
        const val DEFAULT_FLOW_TOKEN = "external"
    }
}

object AppLockController {
    private val machine by lazy { AppLockStateMachine(initialEnabled = AppLockPreferences.isEnabled()) }
    private val _state = MutableStateFlow(machine.snapshot())
    val state: StateFlow<AppLockState> = _state.asStateFlow()

    fun setEnabled(enabled: Boolean) {
        AppLockPreferences.setEnabled(enabled)
        _state.value = machine.setEnabled(enabled)
    }

    fun unlock() {
        _state.value = machine.unlock()
    }

    fun beginExternalFlow(token: String = AppLockStateMachine.DEFAULT_FLOW_TOKEN) {
        machine.beginExternalFlow(token)
    }

    fun endExternalFlow(token: String = AppLockStateMachine.DEFAULT_FLOW_TOKEN) {
        machine.endExternalFlow(token)
    }

    fun onAppStopped() {
        _state.value = machine.onAppStopped()
    }

    fun onAppStarted() {
        _state.value = machine.onAppStarted()
    }

    fun resetOnSignOut() {
        AppLockPreferences.setEnabled(false)
        _state.value = machine.resetOnSignOut()
    }
}

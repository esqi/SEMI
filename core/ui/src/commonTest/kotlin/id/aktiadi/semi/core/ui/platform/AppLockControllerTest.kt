package id.aktiadi.semi.core.ui.platform

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AppLockControllerTest {

    @Test
    fun coldLaunchRespectsInitialEnabledFlag() {
        val disabled = AppLockStateMachine(initialEnabled = false)
        assertFalse(disabled.snapshot().isEnabled)
        assertFalse(disabled.snapshot().isLocked)

        val enabled = AppLockStateMachine(initialEnabled = true)
        assertTrue(enabled.snapshot().isEnabled)
        assertTrue(enabled.snapshot().isLocked)
    }

    @Test
    fun gracePeriodLocksOnlyAtOrAfterSixtySeconds() {
        var now = 1_000L
        val machine = AppLockStateMachine(initialEnabled = true, gracePeriodMs = 60_000L, nowMillis = { now })
        machine.unlock()
        assertFalse(machine.snapshot().isLocked)

        machine.onAppStopped()
        now += 59_999L
        machine.onAppStarted()
        assertFalse(machine.snapshot().isLocked)

        machine.onAppStopped()
        now += 60_000L
        machine.onAppStarted()
        assertTrue(machine.snapshot().isLocked)
    }

    @Test
    fun externalFlowSuppressionIsIdempotentAndRestartsTimerIfClosedWhileStopped() {
        var now = 10_000L
        val machine = AppLockStateMachine(initialEnabled = true, gracePeriodMs = 60_000L, nowMillis = { now })
        machine.unlock()

        // Double-tap on same token must still clear on a single endExternalFlow().
        machine.beginExternalFlow("photo_camera")
        machine.beginExternalFlow("photo_camera")
        machine.onAppStopped()
        now += 120_000L
        machine.onAppStarted()
        machine.endExternalFlow("photo_camera")
        assertFalse(machine.snapshot().isLocked)

        // If the app stays stopped when the prompt closes, grace timer starts at endExternalFlow().
        machine.beginExternalFlow("biometric")
        machine.onAppStopped()
        machine.endExternalFlow("biometric")
        now += 60_000L
        machine.onAppStarted()
        assertTrue(machine.snapshot().isLocked)
    }

    @Test
    fun disableAndResetClearLockState() {
        val machine = AppLockStateMachine(initialEnabled = true)
        assertTrue(machine.snapshot().isLocked)

        machine.setEnabled(false)
        assertEquals(AppLockState(isEnabled = false, isLocked = false), machine.snapshot())

        machine.setEnabled(true)
        machine.onAppStopped()
        machine.resetOnSignOut()
        assertEquals(AppLockState(isEnabled = false, isLocked = false), machine.snapshot())
    }
}

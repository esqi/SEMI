package id.aktiadi.semi.core.ui.platform

import platform.Foundation.NSUserDefaults

private const val KEY_BIOMETRIC_LOCK_ENABLED = "biometric_lock_enabled"

actual object AppLockPreferences {
    actual fun isEnabled(): Boolean =
        NSUserDefaults.standardUserDefaults.boolForKey(KEY_BIOMETRIC_LOCK_ENABLED)

    actual fun setEnabled(enabled: Boolean) {
        NSUserDefaults.standardUserDefaults.setBool(enabled, forKey = KEY_BIOMETRIC_LOCK_ENABLED)
    }
}

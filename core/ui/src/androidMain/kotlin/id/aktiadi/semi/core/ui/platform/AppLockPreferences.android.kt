package id.aktiadi.semi.core.ui.platform

import android.content.Context
import android.content.SharedPreferences

private const val PREFS_NAME = "semi_security_prefs"
private const val KEY_BIOMETRIC_LOCK_ENABLED = "biometric_lock_enabled"

actual object AppLockPreferences {
    @Volatile
    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs == null) {
            synchronized(this) {
                if (prefs == null) {
                    prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                }
            }
        }
    }

    actual fun isEnabled(): Boolean = prefs?.getBoolean(KEY_BIOMETRIC_LOCK_ENABLED, false) ?: false

    actual fun setEnabled(enabled: Boolean) {
        prefs?.edit()?.putBoolean(KEY_BIOMETRIC_LOCK_ENABLED, enabled)?.apply()
    }
}

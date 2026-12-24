package id.aktiadi.semi.core.data.firebase

import android.content.pm.ApplicationInfo

private val initLock = Any()

internal actual fun withInitLock(block: () -> Unit) {
    synchronized(initLock) { block() }
}

actual object FirebaseEnvironment {
    @Volatile
    private var debugFlag: Boolean = true

    fun configure(applicationInfo: ApplicationInfo) {
        debugFlag = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    }

    actual val isDebugBuild: Boolean get() = debugFlag
    actual val emulatorHost: String = "10.0.2.2"
}

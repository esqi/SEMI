package id.aktiadi.semi.core.data.firebase

import platform.Foundation.NSRecursiveLock
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.Platform

private val initLock = NSRecursiveLock()

internal actual fun withInitLock(block: () -> Unit) {
    initLock.lock()
    try {
        block()
    } finally {
        initLock.unlock()
    }
}

actual object FirebaseEnvironment {
    @OptIn(ExperimentalNativeApi::class)
    actual val isDebugBuild: Boolean = Platform.isDebugBinary
    actual val emulatorHost: String = "127.0.0.1"
}

package id.aktiadi.semi.core.ui.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.Foundation.NSError
import platform.LocalAuthentication.LAContext
import platform.LocalAuthentication.LAErrorAppCancel
import platform.LocalAuthentication.LAErrorBiometryNotEnrolled
import platform.LocalAuthentication.LAErrorPasscodeNotSet
import platform.LocalAuthentication.LAErrorSystemCancel
import platform.LocalAuthentication.LAErrorUserCancel
import platform.LocalAuthentication.LAPolicyDeviceOwnerAuthentication
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

private const val BIOMETRIC_FLOW_TOKEN = "biometric"

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
@Composable
actual fun rememberBiometricAuthenticator(): BiometricAuthenticator = remember {
    object : BiometricAuthenticator {
        override fun availability(): BiometricAvailability {
            val context = LAContext()
            var canEvaluate = false
            var errorCode: Long? = null
            memScoped {
                val errPtr = alloc<kotlinx.cinterop.ObjCObjectVar<NSError?>>()
                canEvaluate = context.canEvaluatePolicy(LAPolicyDeviceOwnerAuthentication, error = errPtr.ptr)
                if (!canEvaluate) {
                    errorCode = errPtr.value?.code
                }
            }
            if (canEvaluate) return BiometricAvailability.AVAILABLE
            return when (errorCode) {
                LAErrorBiometryNotEnrolled, LAErrorPasscodeNotSet -> BiometricAvailability.NOT_ENROLLED
                else -> BiometricAvailability.UNAVAILABLE
            }
        }

        override fun authenticate(
            title: String,
            subtitle: String,
            onResult: (BiometricAuthResult) -> Unit,
        ) {
            val context = LAContext()
            val reason = if (subtitle.isNotBlank()) "$title — $subtitle" else title
            var completed = false
            fun finish(result: BiometricAuthResult) {
                if (completed) return
                completed = true
                AppLockController.endExternalFlow(BIOMETRIC_FLOW_TOKEN)
                onResult(result)
            }
            AppLockController.beginExternalFlow(BIOMETRIC_FLOW_TOKEN)
            context.evaluatePolicy(
                policy = LAPolicyDeviceOwnerAuthentication,
                localizedReason = reason,
            ) { success, err ->
                dispatch_async(dispatch_get_main_queue()) {
                    when {
                        success -> finish(BiometricAuthResult.Success)
                        err?.code == LAErrorUserCancel ||
                            err?.code == LAErrorSystemCancel ||
                            err?.code == LAErrorAppCancel -> finish(BiometricAuthResult.Cancelled)
                        else -> finish(BiometricAuthResult.Error(err?.localizedDescription ?: "Authentication failed."))
                    }
                }
            }
        }
    }
}

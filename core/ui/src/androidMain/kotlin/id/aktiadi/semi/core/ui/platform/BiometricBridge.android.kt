package id.aktiadi.semi.core.ui.platform

import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

private const val BIOMETRIC_FLOW_TOKEN = "biometric"

private fun allowedAuthenticators(): Int =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        BIOMETRIC_STRONG or DEVICE_CREDENTIAL
    } else {
        BIOMETRIC_WEAK
    }

@Composable
actual fun rememberBiometricAuthenticator(): BiometricAuthenticator {
    val context = LocalContext.current
    val latestContext by rememberUpdatedState(context)

    return remember {
        object : BiometricAuthenticator {
            override fun availability(): BiometricAvailability {
                val manager = BiometricManager.from(latestContext)
                return when (manager.canAuthenticate(allowedAuthenticators())) {
                    BiometricManager.BIOMETRIC_SUCCESS -> BiometricAvailability.AVAILABLE
                    BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> BiometricAvailability.NOT_ENROLLED
                    else -> BiometricAvailability.UNAVAILABLE
                }
            }

            override fun authenticate(
                title: String,
                subtitle: String,
                onResult: (BiometricAuthResult) -> Unit,
            ) {
                val activity = latestContext.findFragmentActivity()
                if (activity == null) {
                    onResult(BiometricAuthResult.Error("Biometric authentication requires an active screen."))
                    return
                }
                val executor = ContextCompat.getMainExecutor(activity)
                var completed = false
                fun finish(result: BiometricAuthResult) {
                    if (completed) return
                    completed = true
                    AppLockController.endExternalFlow(BIOMETRIC_FLOW_TOKEN)
                    onResult(result)
                }

                val callback = object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        finish(BiometricAuthResult.Success)
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        val isCancel = errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                            errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                            errorCode == BiometricPrompt.ERROR_CANCELED
                        if (isCancel) {
                            finish(BiometricAuthResult.Cancelled)
                        } else {
                            finish(BiometricAuthResult.Error(errString.toString()))
                        }
                    }
                }

                val promptBuilder = BiometricPrompt.PromptInfo.Builder()
                    .setTitle(title)
                    .setSubtitle(subtitle)
                    .setAllowedAuthenticators(allowedAuthenticators())
                // API 26-29 cannot combine DEVICE_CREDENTIAL with BIOMETRIC_*, so a negative button is required.
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                    promptBuilder.setNegativeButtonText("Cancel")
                }

                AppLockController.beginExternalFlow(BIOMETRIC_FLOW_TOKEN)
                try {
                    BiometricPrompt(activity, executor, callback).authenticate(promptBuilder.build())
                } catch (e: Exception) {
                    finish(BiometricAuthResult.Error(e.message ?: "Unable to start biometric authentication."))
                }
            }
        }
    }
}

private tailrec fun Context.findFragmentActivity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.findFragmentActivity()
    else -> null
}

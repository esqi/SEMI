package id.aktiadi.semi.core.ui.platform

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import id.aktiadi.semi.core.domain.AppError
import id.aktiadi.semi.core.domain.AppResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
actual fun rememberGoogleSignInLauncher(
    onResult: (AppResult<String>) -> Unit,
): (() -> Unit)? {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentOnResult by rememberUpdatedState(onResult)

    val serverClientId = remember(context) {
        val resId = context.resources.getIdentifier(
            "default_web_client_id",
            "string",
            context.packageName,
        )
        if (resId != 0) context.getString(resId).takeIf { it.isNotBlank() } else null
    } ?: return null

    return remember(context, scope, serverClientId) {
        {
            val activity = context.findActivity()
            if (activity == null) {
                currentOnResult(
                    AppResult.Failure(AppError.Unknown("Google Sign-In requires an active Activity.")),
                )
            } else {
                AppLockController.beginExternalFlow("google_sign_in")
                scope.launch {
                    val credentialManager = CredentialManager.create(activity)
                    val option = GetSignInWithGoogleOption.Builder(serverClientId).build()
                    val request = GetCredentialRequest.Builder()
                        .addCredentialOption(option)
                        .build()
                    try {
                        val response = credentialManager.getCredential(
                            request = request,
                            context = activity,
                        )
                        val credential = response.credential
                        if (credential is CustomCredential &&
                            credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
                        ) {
                            val googleToken = GoogleIdTokenCredential.createFrom(credential.data)
                            currentOnResult(AppResult.Success(googleToken.idToken))
                        } else {
                            currentOnResult(
                                AppResult.Failure(AppError.Unknown("Unexpected Google credential type.")),
                            )
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: GetCredentialCancellationException) {
                        currentOnResult(
                            AppResult.Failure(AppError.Validation("Google Sign-In was cancelled.")),
                        )
                    } catch (e: NoCredentialException) {
                        val rawMessage = e.message.orEmpty()
                        val isLikelyConfigError = rawMessage.contains("DEVELOPER_ERROR", ignoreCase = true) ||
                            rawMessage.contains("configuration", ignoreCase = true) ||
                            rawMessage.contains("SHA", ignoreCase = true) ||
                            rawMessage.contains("28444", ignoreCase = true) ||
                            rawMessage.contains("client id", ignoreCase = true)
                        if (isLikelyConfigError) {
                            currentOnResult(
                                AppResult.Failure(
                                    AppError.Unknown(
                                        "Google Sign-In is temporarily unavailable. Please use email sign-in.",
                                        e,
                                    ),
                                ),
                            )
                        } else {
                            currentOnResult(
                                AppResult.Failure(
                                    AppError.Validation(
                                        "No Google account available on this device. Add a Google account or sign in with email.",
                                    ),
                                ),
                            )
                        }
                    } catch (e: GetCredentialException) {
                        currentOnResult(
                            AppResult.Failure(AppError.Unknown(e.message ?: "Google Sign-In failed.", e)),
                        )
                    } catch (e: Exception) {
                        currentOnResult(
                            AppResult.Failure(AppError.Unknown(e.message ?: "Google Sign-In failed.", e)),
                        )
                    } finally {
                        AppLockController.endExternalFlow("google_sign_in")
                    }
                }
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

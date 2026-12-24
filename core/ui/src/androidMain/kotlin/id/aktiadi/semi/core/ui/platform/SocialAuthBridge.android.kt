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
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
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
                scope.launch {
                    val credentialManager = CredentialManager.create(activity)
                    val option = GetGoogleIdOption.Builder()
                        .setFilterByAuthorizedAccounts(false)
                        .setServerClientId(serverClientId)
                        .setAutoSelectEnabled(false)
                        .build()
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
                    } catch (_: NoCredentialException) {
                        currentOnResult(
                            AppResult.Failure(AppError.Validation("No Google account available on this device.")),
                        )
                    } catch (e: GetCredentialException) {
                        currentOnResult(
                            AppResult.Failure(AppError.Unknown(e.message ?: "Google Sign-In failed.", e)),
                        )
                    } catch (e: Exception) {
                        currentOnResult(
                            AppResult.Failure(AppError.Unknown(e.message ?: "Google Sign-In failed.", e)),
                        )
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

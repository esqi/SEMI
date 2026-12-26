package id.aktiadi.semi.feature.household

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.aktiadi.semi.core.domain.AccountDeletionPlan
import id.aktiadi.semi.core.domain.AppResult
import id.aktiadi.semi.core.domain.AuthProviderKind
import id.aktiadi.semi.core.ui.platform.AppLockController
import id.aktiadi.semi.core.ui.platform.BiometricAuthResult
import id.aktiadi.semi.core.ui.platform.rememberBiometricAuthenticator
import id.aktiadi.semi.core.ui.platform.rememberGoogleSignInLauncher

data class DeleteAccountDialogState(
    val isVisible: Boolean = false,
    val isInspecting: Boolean = false,
    val isDeleting: Boolean = false,
    val plan: AccountDeletionPlan? = null,
    val provider: AuthProviderKind = AuthProviderKind.OTHER,
    val passwordInput: String = "",
    val errorMessage: String? = null,
)

@Composable
fun DeleteAccountDialog(
    state: DeleteAccountDialogState,
    onDismiss: () -> Unit,
    onPasswordChanged: (String) -> Unit,
    onConfirmDelete: () -> Unit,
    onGoogleReauthResult: (AppResult<String>) -> Unit,
    onLocalError: (String) -> Unit,
) {
    if (!state.isVisible) return

    val biometricAuthenticator = rememberBiometricAuthenticator()
    val launchGoogleSignIn = rememberGoogleSignInLauncher(onResult = onGoogleReauthResult)
    val appLockState by AppLockController.state.collectAsStateWithLifecycle()
    val needsGoogleFallback = state.provider == AuthProviderKind.GOOGLE && launchGoogleSignIn == null

    fun runWithOptionalBiometric(action: () -> Unit) {
        if (!appLockState.isEnabled) {
            action()
            return
        }
        biometricAuthenticator.authenticate(
            title = "Confirm Account Deletion",
            subtitle = "Verify with biometrics or device PIN to continue",
        ) { result ->
            when (result) {
                BiometricAuthResult.Success -> action()
                BiometricAuthResult.Cancelled -> Unit
                is BiometricAuthResult.Error -> onLocalError(result.message)
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!state.isDeleting) onDismiss() },
        title = { Text("Delete account permanently?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when {
                    state.isInspecting -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text("Checking your homes…", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    state.plan != null && !state.plan.canProceed -> {
                        Text(
                            "You are the sole owner of the following shared home(s). Transfer ownership to another member or delete them first before deleting your account:",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        state.plan.blockingSharedOwnedHouseholds.forEach { home ->
                            Text(
                                "• ${home.name}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                    needsGoogleFallback -> {
                        Text(
                            "Google re-verification is not yet available on this platform. Please delete your account from the SEMI Android app or contact support.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    else -> {
                        Text(
                            "This permanently deletes your SEMI account and personal profile. This action cannot be undone.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        state.plan?.soloOwnedHouseholds?.takeIf { it.isNotEmpty() }?.let { solo ->
                            Text(
                                "Solo home(s) to be deleted: ${solo.joinToString(", ") { it.name }}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        state.plan?.nonSoleOwnerHouseholds?.takeIf { it.isNotEmpty() }?.let { shared ->
                            Text(
                                "Shared home(s) you will leave: ${shared.joinToString(", ") { it.name }}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (state.provider == AuthProviderKind.EMAIL_PASSWORD) {
                            OutlinedTextField(
                                value = state.passwordInput,
                                onValueChange = onPasswordChanged,
                                label = { Text("Confirm password") },
                                singleLine = true,
                                enabled = !state.isDeleting,
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else if (state.provider == AuthProviderKind.GOOGLE) {
                            Text(
                                "Verify your Google account below to complete permanent deletion.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                state.errorMessage?.let { msg ->
                    Text(
                        msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            if (!state.isInspecting && state.plan?.canProceed == true && !needsGoogleFallback) {
                when {
                    state.provider == AuthProviderKind.GOOGLE && launchGoogleSignIn != null -> {
                        Button(
                            onClick = { runWithOptionalBiometric { launchGoogleSignIn() } },
                            enabled = !state.isDeleting,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        ) {
                            if (state.isDeleting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onError,
                                )
                            } else {
                                Text("Verify & Delete")
                            }
                        }
                    }
                    else -> {
                        Button(
                            onClick = { runWithOptionalBiometric(onConfirmDelete) },
                            enabled = !state.isDeleting,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        ) {
                            if (state.isDeleting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onError,
                                )
                            } else {
                                Text("Delete Account")
                            }
                        }
                    }
                }
            }
        },
        dismissButton = {
            if (!state.isDeleting) {
                val blocked = (state.plan != null && !state.plan.canProceed) || needsGoogleFallback
                TextButton(onClick = onDismiss) { Text(if (blocked) "Close" else "Cancel") }
            } else {
                OutlinedButton(onClick = {}, enabled = false) { Text("Deleting…") }
            }
        },
    )
}

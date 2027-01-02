package id.aktiadi.semi.feature.household

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.platform.LocalAutofillManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import id.aktiadi.semi.core.domain.AnalyticsTracker
import id.aktiadi.semi.core.domain.AppResult
import id.aktiadi.semi.core.domain.AuthRepository
import id.aktiadi.semi.core.domain.ErrorReporter
import id.aktiadi.semi.core.domain.HouseholdValidation
import id.aktiadi.semi.core.domain.NoOpAnalyticsTracker
import id.aktiadi.semi.core.domain.NoOpErrorReporter
import id.aktiadi.semi.core.domain.analyticsType
import id.aktiadi.semi.core.domain.reportIfUnexpected
import id.aktiadi.semi.core.model.FeedbackArea
import id.aktiadi.semi.core.ui.components.SemiIcons
import id.aktiadi.semi.core.ui.mvi.MviViewModel
import id.aktiadi.semi.core.ui.platform.rememberGoogleSignInLauncher
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.koin.compose.viewmodel.koinViewModel

@Serializable
data object AuthRoute

enum class AuthMode { SIGN_IN, SIGN_UP }

data class AuthState(
    val mode: AuthMode = AuthMode.SIGN_IN,
    val displayName: String = "",
    val email: String = "",
    val password: String = "",
    val isPasswordVisible: Boolean = false,
    val isLoading: Boolean = false,
    val isEmailAuthInFlight: Boolean = false,
    val errorMessage: String? = null,
    val showResetDialog: Boolean = false,
    val resetEmail: String = "",
    val isResettingPassword: Boolean = false,
    val resetSuccessMessage: String? = null,
    val resetErrorMessage: String? = null,
)

sealed interface AuthIntent {
    data class ModeChanged(val mode: AuthMode) : AuthIntent
    data class DisplayNameChanged(val value: String) : AuthIntent
    data class EmailChanged(val value: String) : AuthIntent
    data class PasswordChanged(val value: String) : AuthIntent
    data object TogglePasswordVisibility : AuthIntent
    data object OpenResetDialog : AuthIntent
    data object DismissResetDialog : AuthIntent
    data class ResetEmailChanged(val value: String) : AuthIntent
    data object SubmitPasswordReset : AuthIntent
    data object Submit : AuthIntent
    data class GoogleTokenReceived(val result: AppResult<String>) : AuthIntent
    data object ClearError : AuthIntent
    data object ClearSensitiveFields : AuthIntent
    data class TrackFeedback(
        val channel: String,
        val category: String,
        val hasScreenshot: Boolean,
    ) : AuthIntent
}

sealed interface AuthEffect {
    data object CommitAutofill : AuthEffect
}

class AuthViewModel(
    private val authRepository: AuthRepository,
    private val analyticsTracker: AnalyticsTracker = NoOpAnalyticsTracker,
    private val errorReporter: ErrorReporter = NoOpErrorReporter,
) : MviViewModel<AuthState, AuthIntent, AuthEffect>(AuthState()) {

    override fun reduce(state: AuthState, intent: AuthIntent): AuthState = when (intent) {
        is AuthIntent.ModeChanged -> state.copy(mode = intent.mode, errorMessage = null)
        is AuthIntent.DisplayNameChanged -> state.copy(displayName = intent.value, errorMessage = null)
        is AuthIntent.EmailChanged -> state.copy(email = intent.value, errorMessage = null)
        is AuthIntent.PasswordChanged -> state.copy(password = intent.value, errorMessage = null)
        AuthIntent.TogglePasswordVisibility -> state.copy(isPasswordVisible = !state.isPasswordVisible)
        AuthIntent.OpenResetDialog -> state.copy(
            showResetDialog = true,
            resetEmail = state.email.trim(),
            resetSuccessMessage = null,
            resetErrorMessage = null,
        )
        AuthIntent.DismissResetDialog -> if (state.isResettingPassword) {
            state
        } else {
            state.copy(
                showResetDialog = false,
                resetSuccessMessage = null,
                resetErrorMessage = null,
            )
        }
        is AuthIntent.ResetEmailChanged -> state.copy(
            resetEmail = intent.value,
            resetSuccessMessage = null,
            resetErrorMessage = null,
        )
        AuthIntent.ClearError -> state.copy(errorMessage = null)
        AuthIntent.ClearSensitiveFields -> state.copy(password = "", isEmailAuthInFlight = false)
        AuthIntent.SubmitPasswordReset, AuthIntent.Submit -> state
        is AuthIntent.GoogleTokenReceived -> state
        is AuthIntent.TrackFeedback -> state
    }

    override fun handleIntent(intent: AuthIntent) {
        when (intent) {
            AuthIntent.Submit -> submitEmailAuth()
            AuthIntent.SubmitPasswordReset -> submitPasswordReset()
            is AuthIntent.GoogleTokenReceived -> handleGoogleToken(intent.result)
            is AuthIntent.TrackFeedback -> analyticsTracker.logEvent(
                "feedback_submitted",
                mapOf(
                    "screen" to "auth",
                    "channel" to intent.channel,
                    "category" to intent.category,
                    "has_screenshot" to intent.hasScreenshot,
                ),
            )
            else -> Unit
        }
    }

    private fun submitPasswordReset() {
        val current = state.value
        if (current.isResettingPassword) return
        val emailError = HouseholdValidation.validateEmail(current.resetEmail)
        if (emailError != null) {
            updateState { it.copy(resetErrorMessage = emailError.message, resetSuccessMessage = null) }
            return
        }
        updateState { it.copy(isResettingPassword = true, resetErrorMessage = null, resetSuccessMessage = null) }
        viewModelScope.launch {
            when (val result = authRepository.sendPasswordResetEmail(current.resetEmail)) {
                is AppResult.Success -> {
                    analyticsTracker.logEvent("auth_password_reset", mapOf("outcome" to "sent"))
                    updateState {
                        it.copy(
                            isResettingPassword = false,
                            resetErrorMessage = null,
                            resetSuccessMessage = "If an account exists for that email, a password reset link has been sent.",
                        )
                    }
                }
                is AppResult.Failure -> {
                    analyticsTracker.logEvent(
                        "auth_password_reset",
                        mapOf("outcome" to "error", "error_type" to result.error.analyticsType()),
                    )
                    errorReporter.reportIfUnexpected(result.error, "auth_password_reset")
                    updateState {
                        it.copy(
                            isResettingPassword = false,
                            resetErrorMessage = result.error.message,
                        )
                    }
                }
            }
        }
    }

    private fun submitEmailAuth() {
        val current = state.value
        if (current.isLoading) return

        val validationError = when (current.mode) {
            AuthMode.SIGN_IN -> HouseholdValidation.validateEmail(current.email)
                ?: HouseholdValidation.validatePassword(current.password)
            AuthMode.SIGN_UP -> HouseholdValidation.validateDisplayName(current.displayName)
                ?: HouseholdValidation.validateEmail(current.email)
                ?: HouseholdValidation.validatePassword(current.password)
        }
        if (validationError != null) {
            updateState { it.copy(errorMessage = validationError.message) }
            return
        }

        updateState { it.copy(isLoading = true, isEmailAuthInFlight = true, errorMessage = null) }
        viewModelScope.launch {
            val result = when (current.mode) {
                AuthMode.SIGN_IN -> authRepository.signInWithEmail(current.email, current.password)
                AuthMode.SIGN_UP -> authRepository.signUpWithEmail(current.email, current.password, current.displayName)
            }
            when (result) {
                is AppResult.Success -> {
                    val event = if (current.mode == AuthMode.SIGN_IN) "auth_sign_in" else "auth_sign_up"
                    analyticsTracker.logEvent(event, mapOf("method" to "email"))
                    // Keep password and isEmailAuthInFlight momentarily so App keeps AuthScreen mounted
                    // until LocalAutofillManager.commit() runs; ClearSensitiveFields resets both right after.
                    updateState { it.copy(isLoading = false, errorMessage = null) }
                    emitEffect(AuthEffect.CommitAutofill)
                }
                is AppResult.Failure -> {
                    val errorType = result.error.analyticsType()
                    analyticsTracker.logEvent("auth_error", mapOf("method" to "email", "error_type" to errorType))
                    errorReporter.reportIfUnexpected(result.error, "auth_email_${current.mode.name.lowercase()}")
                    updateState { it.copy(isLoading = false, isEmailAuthInFlight = false, errorMessage = result.error.message) }
                }
            }
        }
    }

    private fun handleGoogleToken(result: AppResult<String>) {
        when (result) {
            is AppResult.Failure -> {
                val errorType = result.error.analyticsType()
                analyticsTracker.logEvent("auth_error", mapOf("method" to "google", "error_type" to errorType))
                errorReporter.reportIfUnexpected(result.error, "auth_google_credential")
                updateState { it.copy(isLoading = false, errorMessage = result.error.message) }
            }
            is AppResult.Success -> {
                updateState { it.copy(isLoading = true, errorMessage = null) }
                viewModelScope.launch {
                    when (val authResult = authRepository.signInWithGoogleIdToken(result.data)) {
                        is AppResult.Success -> {
                            analyticsTracker.logEvent("auth_sign_in", mapOf("method" to "google"))
                            updateState { it.copy(password = "", isLoading = false, errorMessage = null) }
                        }
                        is AppResult.Failure -> {
                            val errorType = authResult.error.analyticsType()
                            analyticsTracker.logEvent("auth_error", mapOf("method" to "google", "error_type" to errorType))
                            errorReporter.reportIfUnexpected(authResult.error, "auth_google_signin")
                            updateState { it.copy(isLoading = false, errorMessage = authResult.error.message) }
                        }
                    }
                }
            }
        }
    }
    override fun onCleared() {
        updateState { it.copy(password = "", isEmailAuthInFlight = false) }
        super.onCleared()
    }
}

internal const val PRIVACY_POLICY_URL = "https://semi.aktiadi.id/privacy"

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AuthScreen(
    onEmailAuthInFlightChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: AuthViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current
    val autofillManager = LocalAutofillManager.current
    var showFeedbackSheet by rememberSaveable { mutableStateOf(false) }
    val launchGoogleSignIn = rememberGoogleSignInLauncher { result ->
        viewModel.onIntent(AuthIntent.GoogleTokenReceived(result))
    }

    val currentOnEmailAuthInFlightChanged by rememberUpdatedState(onEmailAuthInFlightChanged)

    SideEffect(state.isEmailAuthInFlight) {
        currentOnEmailAuthInFlightChanged(state.isEmailAuthInFlight)
    }

    LaunchedEffect(viewModel, autofillManager) {
        viewModel.effects.collect { effect ->
            if (effect is AuthEffect.CommitAutofill) {
                autofillManager?.commit()
                viewModel.onIntent(AuthIntent.ClearSensitiveFields)
                currentOnEmailAuthInFlightChanged(false)
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .systemBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "SEMI",
            style = MaterialTheme.typography.displaySmall,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = "Your shared kitchen, recipes & grocery ledger",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                ) {
                    AuthMode.entries.forEachIndexed { index, mode ->
                        SegmentedButton(
                            modifier = Modifier.fillMaxHeight(),
                            shape = SegmentedButtonDefaults.itemShape(index, AuthMode.entries.size),
                            selected = state.mode == mode,
                            enabled = !state.isLoading,
                            onClick = { viewModel.onIntent(AuthIntent.ModeChanged(mode)) },
                        ) {
                            Text(
                                text = if (mode == AuthMode.SIGN_IN) "Sign In" else "Sign Up",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                if (state.mode == AuthMode.SIGN_UP) {
                    OutlinedTextField(
                        value = state.displayName,
                        onValueChange = { viewModel.onIntent(AuthIntent.DisplayNameChanged(it)) },
                        label = { Text("Your name") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { contentType = ContentType.PersonFullName },
                        enabled = !state.isLoading,
                    )
                }

                OutlinedTextField(
                    value = state.email,
                    onValueChange = { viewModel.onIntent(AuthIntent.EmailChanged(it)) },
                    label = { Text("Email") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics {
                            contentType = if (state.mode == AuthMode.SIGN_IN) {
                                ContentType.EmailAddress + ContentType.Username
                            } else {
                                ContentType.EmailAddress + ContentType.NewUsername
                            }
                        },
                    enabled = !state.isLoading,
                )

                OutlinedTextField(
                    value = state.password,
                    onValueChange = { viewModel.onIntent(AuthIntent.PasswordChanged(it)) },
                    label = { Text("Password") },
                    singleLine = true,
                    visualTransformation = if (state.isPasswordVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        IconButton(
                            onClick = { viewModel.onIntent(AuthIntent.TogglePasswordVisibility) },
                            enabled = !state.isLoading,
                        ) {
                            Icon(
                                imageVector = if (state.isPasswordVisible) {
                                    SemiIcons.VisibilityOff
                                } else {
                                    SemiIcons.Visibility
                                },
                                contentDescription = if (state.isPasswordVisible) {
                                    "Hide password"
                                } else {
                                    "Show password"
                                },
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics {
                            contentType = if (state.mode == AuthMode.SIGN_IN) {
                                ContentType.Password
                            } else {
                                ContentType.NewPassword
                            }
                        },
                    enabled = !state.isLoading,
                )

                if (state.mode == AuthMode.SIGN_IN) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(
                            onClick = { viewModel.onIntent(AuthIntent.OpenResetDialog) },
                            enabled = !state.isLoading,
                        ) {
                            Text("Forgot password?")
                        }
                    }
                }

                state.errorMessage?.let { msg ->
                    Text(
                        text = msg,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                Button(
                    onClick = { viewModel.onIntent(AuthIntent.Submit) },
                    enabled = !state.isLoading,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (state.isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        Text(if (state.mode == AuthMode.SIGN_IN) "Sign In" else "Create Account")
                    }
                }

                if (launchGoogleSignIn != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        HorizontalDivider(modifier = Modifier.weight(1f))
                        Text("or", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        HorizontalDivider(modifier = Modifier.weight(1f))
                    }
                    OutlinedButton(
                        onClick = { launchGoogleSignIn() },
                        enabled = !state.isLoading,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Continue with Google")
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.Center,
        ) {
            TextButton(onClick = { showFeedbackSheet = true }) {
                Text(
                    text = "Send Feedback",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(
                onClick = {
                    try {
                        uriHandler.openUri(PRIVACY_POLICY_URL)
                    } catch (_: Exception) {
                        // No browser available to handle URL.
                    }
                },
            ) {
                Text(
                    text = "Privacy Policy",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (showFeedbackSheet) {
        FeedbackSheet(
            screenName = "Sign In",
            defaultArea = FeedbackArea.AUTH,
            onDismiss = { showFeedbackSheet = false },
            onFeedbackSent = { channel, category, hasScreenshot ->
                viewModel.onIntent(AuthIntent.TrackFeedback(channel, category.analyticsKey, hasScreenshot))
            },
        )
    }

    if (state.showResetDialog) {
        AlertDialog(
            onDismissRequest = { viewModel.onIntent(AuthIntent.DismissResetDialog) },
            title = { Text("Reset password") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Enter your account email and we will send a password reset link.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = state.resetEmail,
                        onValueChange = { viewModel.onIntent(AuthIntent.ResetEmailChanged(it)) },
                        label = { Text("Email") },
                        singleLine = true,
                        enabled = !state.isResettingPassword,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { contentType = ContentType.EmailAddress },
                    )
                    state.resetErrorMessage?.let { err ->
                        Text(
                            text = err,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    state.resetSuccessMessage?.let { ok ->
                        Text(
                            text = ok,
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            },
            confirmButton = {
                if (state.resetSuccessMessage == null) {
                    Button(
                        onClick = { viewModel.onIntent(AuthIntent.SubmitPasswordReset) },
                        enabled = !state.isResettingPassword,
                    ) {
                        if (state.isResettingPassword) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                        } else {
                            Text("Send link")
                        }
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { viewModel.onIntent(AuthIntent.DismissResetDialog) },
                    enabled = !state.isResettingPassword,
                ) {
                    Text(if (state.resetSuccessMessage != null) "Done" else "Cancel")
                }
            },
        )
    }
}

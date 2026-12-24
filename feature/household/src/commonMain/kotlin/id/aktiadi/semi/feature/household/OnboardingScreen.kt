package id.aktiadi.semi.feature.household

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import id.aktiadi.semi.core.domain.AnalyticsTracker
import id.aktiadi.semi.core.domain.AppResult
import id.aktiadi.semi.core.domain.AuthRepository
import id.aktiadi.semi.core.domain.ErrorReporter
import id.aktiadi.semi.core.domain.HouseholdRepository
import id.aktiadi.semi.core.domain.HouseholdValidation
import id.aktiadi.semi.core.domain.NoOpAnalyticsTracker
import id.aktiadi.semi.core.domain.NoOpErrorReporter
import id.aktiadi.semi.core.domain.SessionManager
import id.aktiadi.semi.core.domain.reportIfUnexpected
import id.aktiadi.semi.core.model.CurrencySpec
import id.aktiadi.semi.core.ui.mvi.MviViewModel
import id.aktiadi.semi.core.ui.platform.DeepLinkHandler
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.koin.compose.viewmodel.koinViewModel

@Serializable
data object OnboardingRoute

enum class OnboardingMode { CREATE, JOIN }

data class OnboardingState(
    val mode: OnboardingMode = OnboardingMode.CREATE,
    val homeName: String = "",
    val currencyCode: String = CurrencySpec.IDR.code,
    val cycleStartDayText: String = "1",
    val monthlyBudgetText: String = "",
    val inviteCode: String = "",
    val lastPrefilledInviteCode: String? = null,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
)

sealed interface OnboardingIntent {
    data class ModeChanged(val mode: OnboardingMode) : OnboardingIntent
    data class HomeNameChanged(val value: String) : OnboardingIntent
    data class CurrencyChanged(val code: String) : OnboardingIntent
    data class CycleDayChanged(val value: String) : OnboardingIntent
    data class MonthlyBudgetChanged(val value: String) : OnboardingIntent
    data class InviteCodeChanged(val value: String) : OnboardingIntent
    data class PrefillInvite(val code: String) : OnboardingIntent
    data object CreateHome : OnboardingIntent
    data object JoinHome : OnboardingIntent
    data object SignOut : OnboardingIntent
}

sealed interface OnboardingEffect

class OnboardingViewModel(
    private val authRepository: AuthRepository,
    private val householdRepository: HouseholdRepository,
    private val sessionManager: SessionManager,
    private val analyticsTracker: AnalyticsTracker = NoOpAnalyticsTracker,
    private val errorReporter: ErrorReporter = NoOpErrorReporter,
) : MviViewModel<OnboardingState, OnboardingIntent, OnboardingEffect>(OnboardingState()) {

    override fun reduce(state: OnboardingState, intent: OnboardingIntent): OnboardingState = when (intent) {
        is OnboardingIntent.ModeChanged -> state.copy(mode = intent.mode, errorMessage = null)
        is OnboardingIntent.HomeNameChanged -> state.copy(homeName = intent.value, errorMessage = null)
        is OnboardingIntent.CurrencyChanged -> {
            val prevDigits = CurrencySpec.fromCode(state.currencyCode).minorDigits
            val nextDigits = CurrencySpec.fromCode(intent.code).minorDigits
            val nextBudget = if (prevDigits != nextDigits) "" else state.monthlyBudgetText
            state.copy(currencyCode = intent.code, monthlyBudgetText = nextBudget, errorMessage = null)
        }
        is OnboardingIntent.CycleDayChanged -> state.copy(cycleStartDayText = intent.value.filter { it.isDigit() }.take(2), errorMessage = null)
        is OnboardingIntent.MonthlyBudgetChanged -> state.copy(
            monthlyBudgetText = intent.value.filter { it.isDigit() || it == '.' || it == ',' },
            errorMessage = null,
        )
        is OnboardingIntent.InviteCodeChanged -> state.copy(
            inviteCode = intent.value.uppercase().filter { it.isLetterOrDigit() }.take(32),
            errorMessage = null,
        )
        is OnboardingIntent.PrefillInvite -> {
            val normalized = intent.code.uppercase().filter { it.isLetterOrDigit() }.take(32)
            if (state.lastPrefilledInviteCode == normalized) {
                state
            } else {
                state.copy(
                    mode = OnboardingMode.JOIN,
                    inviteCode = normalized,
                    lastPrefilledInviteCode = normalized,
                    errorMessage = null,
                )
            }
        }
        OnboardingIntent.CreateHome, OnboardingIntent.JoinHome, OnboardingIntent.SignOut -> state
    }

    override fun handleIntent(intent: OnboardingIntent) {
        when (intent) {
            OnboardingIntent.CreateHome -> createHome()
            OnboardingIntent.JoinHome -> joinHome()
            OnboardingIntent.SignOut -> signOut()
            else -> Unit
        }
    }

    private fun createHome() {
        val current = state.value
        if (current.isLoading) return
        val cycleDay = current.cycleStartDayText.toIntOrNull() ?: 0
        val spec = CurrencySpec.fromCode(current.currencyCode)
        val budgetMinor = try {
            spec.parseMajorToMinor(current.monthlyBudgetText)
        } catch (e: IllegalArgumentException) {
            updateState { it.copy(errorMessage = e.message ?: "Invalid budget amount.") }
            return
        }

        val error = HouseholdValidation.validateHouseholdName(current.homeName)
            ?: HouseholdValidation.validateCurrencyCode(current.currencyCode)
            ?: HouseholdValidation.validateBudgetCycleStartDay(cycleDay)
            ?: HouseholdValidation.validateMonthlyBudget(budgetMinor)
        if (error != null) {
            updateState { it.copy(errorMessage = error.message) }
            return
        }

        updateState { it.copy(isLoading = true, errorMessage = null) }
        viewModelScope.launch {
            when (val result = householdRepository.createHousehold(
                name = current.homeName,
                currencyCode = current.currencyCode,
                budgetCycleStartDay = cycleDay,
                monthlyGroceryBudgetMinor = budgetMinor,
            )) {
                is AppResult.Success -> {
                    DeepLinkHandler.consume()
                    sessionManager.setActiveHousehold(result.data.id)
                    analyticsTracker.logEvent(
                        "household_created",
                        mapOf(
                            "source" to "onboarding",
                            "currency" to current.currencyCode,
                            "has_budget" to (budgetMinor != null),
                        ),
                    )
                    updateState { it.copy(isLoading = false) }
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(result.error, "onboarding_create_household")
                    updateState { it.copy(isLoading = false, errorMessage = result.error.message) }
                }
            }
        }
    }

    private fun joinHome() {
        val current = state.value
        if (current.isLoading) return

        val normalized = when (val v = HouseholdValidation.normalizeAndValidateInviteCode(current.inviteCode)) {
            is AppResult.Success -> v.data
            is AppResult.Failure -> {
                updateState { it.copy(errorMessage = v.error.message) }
                return
            }
        }

        updateState { it.copy(isLoading = true, errorMessage = null) }
        viewModelScope.launch {
            when (val result = householdRepository.redeemInviteByCode(normalized)) {
                is AppResult.Success -> {
                    DeepLinkHandler.consume()
                    sessionManager.setActiveHousehold(result.data)
                    analyticsTracker.logEvent("household_joined", mapOf("source" to "onboarding"))
                    updateState { it.copy(isLoading = false) }
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(result.error, "onboarding_join_household")
                    updateState { it.copy(isLoading = false, errorMessage = result.error.message) }
                }
            }
        }
    }

    private fun signOut() {
        if (state.value.isLoading) return
        updateState { it.copy(isLoading = true, errorMessage = null) }
        viewModelScope.launch {
            when (val res = authRepository.signOut()) {
                is AppResult.Success -> {
                    DeepLinkHandler.consume()
                    sessionManager.clearSession()
                    analyticsTracker.logEvent("auth_sign_out", mapOf("source" to "onboarding"))
                    updateState { it.copy(isLoading = false) }
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "onboarding_sign_out")
                    updateState { it.copy(isLoading = false, errorMessage = res.error.message) }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun OnboardingScreen(
    modifier: Modifier = Modifier,
    viewModel: OnboardingViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val pendingInvite by DeepLinkHandler.pendingInvite.collectAsStateWithLifecycle()
    val currencySpec = CurrencySpec.fromCode(state.currencyCode)

    LaunchedEffect(pendingInvite) {
        pendingInvite?.let { viewModel.onIntent(OnboardingIntent.PrefillInvite(it.code)) }
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text("Set up your Home") },
                actions = {
                    TextButton(
                        onClick = { viewModel.onIntent(OnboardingIntent.SignOut) },
                        enabled = !state.isLoading,
                    ) {
                        Text("Sign Out")
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = "Create a fresh kitchen space or join an existing one with an invite code.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                OnboardingMode.entries.forEachIndexed { index, mode ->
                    SegmentedButton(
                        shape = SegmentedButtonDefaults.itemShape(index, OnboardingMode.entries.size),
                        selected = state.mode == mode,
                        enabled = !state.isLoading,
                        onClick = { viewModel.onIntent(OnboardingIntent.ModeChanged(mode)) },
                    ) {
                        Text(if (mode == OnboardingMode.CREATE) "Create Home" else "Join with Code")
                    }
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (state.mode == OnboardingMode.CREATE) {
                        OutlinedTextField(
                            value = state.homeName,
                            onValueChange = { viewModel.onIntent(OnboardingIntent.HomeNameChanged(it)) },
                            label = { Text("Home name (e.g. Our Kitchen)") },
                            singleLine = true,
                            enabled = !state.isLoading,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        Text("Currency", style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CurrencySpec.supported.forEach { spec ->
                                FilterChip(
                                    selected = state.currencyCode == spec.code,
                                    onClick = { viewModel.onIntent(OnboardingIntent.CurrencyChanged(spec.code)) },
                                    label = { Text("${spec.code} (${spec.symbol})") },
                                    enabled = !state.isLoading,
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedTextField(
                                value = state.cycleStartDayText,
                                onValueChange = { viewModel.onIntent(OnboardingIntent.CycleDayChanged(it)) },
                                label = { Text("Cycle day (1–28)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                enabled = !state.isLoading,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = state.monthlyBudgetText,
                                onValueChange = { viewModel.onIntent(OnboardingIntent.MonthlyBudgetChanged(it)) },
                                label = { Text("Budget (${currencySpec.symbol}, opt.)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = if (currencySpec.minorDigits == 0) KeyboardType.Number else KeyboardType.Decimal,
                                ),
                                enabled = !state.isLoading,
                                modifier = Modifier.weight(1f),
                            )
                        }

                        state.errorMessage?.let { msg ->
                            Text(msg, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }

                        Button(
                            onClick = { viewModel.onIntent(OnboardingIntent.CreateHome) },
                            enabled = !state.isLoading,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            if (state.isLoading) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                            } else {
                                Text("Create Home")
                            }
                        }
                    } else {
                        OutlinedTextField(
                            value = state.inviteCode,
                            onValueChange = { viewModel.onIntent(OnboardingIntent.InviteCodeChanged(it)) },
                            label = { Text("6-character invite code") },
                            singleLine = true,
                            enabled = !state.isLoading,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        state.errorMessage?.let { msg ->
                            Text(msg, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }

                        Button(
                            onClick = { viewModel.onIntent(OnboardingIntent.JoinHome) },
                            enabled = !state.isLoading,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            if (state.isLoading) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                            } else {
                                Text("Join Home")
                            }
                        }
                    }
                }
            }
        }
    }
}

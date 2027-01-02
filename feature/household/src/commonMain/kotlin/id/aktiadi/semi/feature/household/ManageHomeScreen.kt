package id.aktiadi.semi.feature.household

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import id.aktiadi.semi.core.domain.AnalyticsTracker
import id.aktiadi.semi.core.domain.AppResult
import id.aktiadi.semi.core.domain.AuthProviderKind
import id.aktiadi.semi.core.domain.AuthRepository
import id.aktiadi.semi.core.domain.DeleteAccountUseCase
import id.aktiadi.semi.core.domain.ErrorReporter
import id.aktiadi.semi.core.domain.HouseholdRepository
import id.aktiadi.semi.core.domain.HouseholdValidation
import id.aktiadi.semi.core.domain.NoOpAnalyticsTracker
import id.aktiadi.semi.core.domain.NoOpErrorReporter
import id.aktiadi.semi.core.domain.ReauthCredential
import id.aktiadi.semi.core.domain.SessionManager
import id.aktiadi.semi.core.domain.reportIfUnexpected
import id.aktiadi.semi.core.model.CurrencySpec
import id.aktiadi.semi.core.model.FeedbackArea
import id.aktiadi.semi.core.model.Household
import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.HouseholdInvite
import id.aktiadi.semi.core.model.HouseholdMember
import id.aktiadi.semi.core.model.InviteCodeGenerator
import id.aktiadi.semi.core.model.MemberRole
import id.aktiadi.semi.core.model.ThemeMode
import id.aktiadi.semi.core.model.UserId
import id.aktiadi.semi.core.ui.mvi.MviViewModel
import id.aktiadi.semi.core.ui.platform.AppLockController
import id.aktiadi.semi.core.ui.platform.BiometricAuthResult
import id.aktiadi.semi.core.ui.platform.BiometricAvailability
import id.aktiadi.semi.core.ui.platform.DeepLinkHandler
import id.aktiadi.semi.core.ui.platform.FtueController
import id.aktiadi.semi.core.ui.platform.ThemeController
import id.aktiadi.semi.core.ui.platform.rememberBiometricAuthenticator
import id.aktiadi.semi.core.ui.platform.rememberShareTextAction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.koin.compose.viewmodel.koinViewModel

@Serializable
data object ManageHomeRoute

data class ManageHomeState(
    val household: Household? = null,
    val currentUserId: UserId? = null,
    val members: List<HouseholdMember> = emptyList(),
    val invites: List<HouseholdInvite> = emptyList(),
    val nameInput: String = "",
    val currencyCode: String = CurrencySpec.IDR.code,
    val cycleDayText: String = "1",
    val monthlyBudgetText: String = "",
    val inviteRole: MemberRole = MemberRole.MEMBER,
    val isBusy: Boolean = false,
    val message: String? = null,
    val errorMessage: String? = null,
    val settingsLoadedForId: HouseholdId? = null,
    val deleteAccount: DeleteAccountDialogState = DeleteAccountDialogState(),
) {
    val currentRole: MemberRole?
        get() = members.firstOrNull { it.userId == currentUserId }?.role

    val isOwner: Boolean
        get() = currentRole == MemberRole.OWNER

    val isSoleOwner: Boolean
        get() = isOwner && members.count { it.role == MemberRole.OWNER } <= 1
}

sealed interface ManageHomeIntent {
    data class NameChanged(val value: String) : ManageHomeIntent
    data class CurrencyChanged(val code: String) : ManageHomeIntent
    data class CycleDayChanged(val value: String) : ManageHomeIntent
    data class MonthlyBudgetChanged(val value: String) : ManageHomeIntent
    data class InviteRoleChanged(val role: MemberRole) : ManageHomeIntent
    data object SaveSettings : ManageHomeIntent
    data object CreateInvite : ManageHomeIntent
    data class RevokeInvite(val code: String) : ManageHomeIntent
    data class RemoveMember(val userId: UserId) : ManageHomeIntent
    data class TransferOwnership(val newOwnerId: UserId) : ManageHomeIntent
    data object LeaveHome : ManageHomeIntent
    data object DeleteHome : ManageHomeIntent
    data object SignOut : ManageHomeIntent
    data object RequestDeleteAccount : ManageHomeIntent
    data object DismissDeleteAccount : ManageHomeIntent
    data class DeleteAccountPasswordChanged(val value: String) : ManageHomeIntent
    data class DeleteAccountError(val message: String) : ManageHomeIntent
    data object ConfirmDeleteAccount : ManageHomeIntent
    data class ConfirmDeleteAccountWithGoogle(val result: AppResult<String>) : ManageHomeIntent
    data class BiometricLockToggled(val enabled: Boolean) : ManageHomeIntent
    data class ThemeModeChanged(val mode: ThemeMode) : ManageHomeIntent
    data object ReplayQuickGuide : ManageHomeIntent
    data class TrackFeedback(
        val channel: String,
        val category: String,
        val hasScreenshot: Boolean,
    ) : ManageHomeIntent
}

sealed interface ManageHomeEffect {
    data object NavigateBack : ManageHomeEffect
}

@OptIn(ExperimentalCoroutinesApi::class)
class ManageHomeViewModel(
    private val authRepository: AuthRepository,
    private val householdRepository: HouseholdRepository,
    private val sessionManager: SessionManager,
    private val deleteAccountUseCase: DeleteAccountUseCase,
    private val analyticsTracker: AnalyticsTracker = NoOpAnalyticsTracker,
    private val errorReporter: ErrorReporter = NoOpErrorReporter,
) : MviViewModel<ManageHomeState, ManageHomeIntent, ManageHomeEffect>(ManageHomeState()) {

    init {
        viewModelScope.launch {
            combine(
                sessionManager.currentUserId,
                sessionManager.activeHouseholdId,
            ) { uid, hid -> uid to hid }
                .flatMapLatest { (uid, hid) ->
                    if (uid == null || hid == null) {
                        flowOf(Triple(uid, null as Household?, emptyList<HouseholdMember>() to emptyList<HouseholdInvite>()))
                    } else {
                        val householdsFlow = householdRepository.observeHouseholds(uid)
                            .map { list -> list.firstOrNull { it.id == hid } }
                            .catch { e ->
                                if (e is CancellationException) throw e
                                emit(null)
                            }
                        val membersFlow = householdRepository.observeMembers(hid)
                            .catch { e ->
                                if (e is CancellationException) throw e
                                emit(emptyList())
                            }
                        // Gate invites listener strictly on OWNER role to avoid PERMISSION_DENIED for MEMBER/VIEWER.
                        val membersAndInvitesFlow = membersFlow.flatMapLatest { members ->
                            val isOwner = members.firstOrNull { it.userId == uid }?.role == MemberRole.OWNER
                            if (isOwner) {
                                householdRepository.observeInvites(hid)
                                    .catch { e ->
                                        if (e is CancellationException) throw e
                                        emit(emptyList())
                                    }
                                    .map { invites -> members to invites }
                            } else {
                                flowOf(members to emptyList())
                            }
                        }
                        combine(householdsFlow, membersAndInvitesFlow) { household, lists ->
                            Triple(uid, household, lists)
                        }
                    }
                }
                .collect { (uid, household, lists) ->
                    val (members, invites) = lists
                    updateState { prev ->
                        if (household == null) {
                            prev.copy(
                                currentUserId = uid,
                                household = null,
                                members = emptyList(),
                                invites = emptyList(),
                                nameInput = "",
                                currencyCode = CurrencySpec.IDR.code,
                                cycleDayText = "1",
                                monthlyBudgetText = "",
                                inviteRole = MemberRole.MEMBER,
                                isBusy = false,
                                message = null,
                                errorMessage = null,
                                settingsLoadedForId = null,
                            )
                        } else {
                            val shouldSeedFields = prev.settingsLoadedForId != household.id
                            val spec = CurrencySpec.fromCode(household.currencyCode)
                            prev.copy(
                                currentUserId = uid,
                                household = household,
                                members = members,
                                invites = invites,
                                nameInput = if (shouldSeedFields) household.name else prev.nameInput,
                                currencyCode = if (shouldSeedFields) household.currencyCode else prev.currencyCode,
                                cycleDayText = if (shouldSeedFields) household.budgetCycleStartDay.toString() else prev.cycleDayText,
                                monthlyBudgetText = if (shouldSeedFields) {
                                    household.monthlyGroceryBudgetMinor?.let { spec.formatMinorForInput(it) }.orEmpty()
                                } else {
                                    prev.monthlyBudgetText
                                },
                                message = if (shouldSeedFields) null else prev.message,
                                errorMessage = if (shouldSeedFields) null else prev.errorMessage,
                                settingsLoadedForId = if (shouldSeedFields) household.id else prev.settingsLoadedForId,
                            )
                        }
                    }
                }
        }
    }

    override fun reduce(state: ManageHomeState, intent: ManageHomeIntent): ManageHomeState = when (intent) {
        is ManageHomeIntent.NameChanged -> state.copy(nameInput = intent.value, message = null, errorMessage = null)
        is ManageHomeIntent.CurrencyChanged -> {
            val prevDigits = CurrencySpec.fromCode(state.currencyCode).minorDigits
            val nextDigits = CurrencySpec.fromCode(intent.code).minorDigits
            val nextBudget = if (prevDigits != nextDigits) "" else state.monthlyBudgetText
            state.copy(currencyCode = intent.code, monthlyBudgetText = nextBudget, message = null, errorMessage = null)
        }
        is ManageHomeIntent.CycleDayChanged -> state.copy(cycleDayText = intent.value.filter { it.isDigit() }.take(2), message = null, errorMessage = null)
        is ManageHomeIntent.MonthlyBudgetChanged -> state.copy(
            monthlyBudgetText = intent.value.filter { it.isDigit() || it == '.' || it == ',' },
            message = null,
            errorMessage = null,
        )
        is ManageHomeIntent.InviteRoleChanged -> state.copy(inviteRole = intent.role, message = null, errorMessage = null)
        ManageHomeIntent.DismissDeleteAccount -> state.copy(deleteAccount = DeleteAccountDialogState())
        is ManageHomeIntent.DeleteAccountPasswordChanged -> state.copy(
            deleteAccount = state.deleteAccount.copy(passwordInput = intent.value, errorMessage = null),
        )
        is ManageHomeIntent.DeleteAccountError -> state.copy(
            deleteAccount = state.deleteAccount.copy(errorMessage = intent.message),
        )
        else -> state
    }

    override fun handleIntent(intent: ManageHomeIntent) {
        when (intent) {
            ManageHomeIntent.SaveSettings -> saveSettings()
            ManageHomeIntent.CreateInvite -> createInvite()
            is ManageHomeIntent.RevokeInvite -> revokeInvite(intent.code)
            is ManageHomeIntent.RemoveMember -> removeMember(intent.userId)
            is ManageHomeIntent.TransferOwnership -> transferOwnership(intent.newOwnerId)
            ManageHomeIntent.LeaveHome -> leaveHome()
            ManageHomeIntent.DeleteHome -> deleteHome()
            ManageHomeIntent.SignOut -> signOut()
            ManageHomeIntent.RequestDeleteAccount -> requestDeleteAccount()
            ManageHomeIntent.ConfirmDeleteAccount -> confirmDeleteAccount()
            is ManageHomeIntent.ConfirmDeleteAccountWithGoogle -> confirmDeleteAccountWithGoogle(intent.result)
            is ManageHomeIntent.BiometricLockToggled -> analyticsTracker.logEvent(
                "biometric_lock_toggled",
                mapOf("enabled" to intent.enabled),
            )
            is ManageHomeIntent.ThemeModeChanged -> {
                if (ThemeController.themeMode.value == intent.mode) return
                ThemeController.setThemeMode(intent.mode)
                analyticsTracker.logEvent("theme_mode_changed", mapOf("mode" to intent.mode.name))
            }
            ManageHomeIntent.ReplayQuickGuide -> {
                FtueController.resetAll()
                analyticsTracker.logEvent("ftue_replayed")
                updateState { it.copy(message = "Quick guide & tips reset.", errorMessage = null) }
            }
            is ManageHomeIntent.TrackFeedback -> analyticsTracker.logEvent(
                "feedback_submitted",
                mapOf(
                    "screen" to "manage_home",
                    "channel" to intent.channel,
                    "category" to intent.category,
                    "has_screenshot" to intent.hasScreenshot,
                ),
            )
            else -> Unit
        }
    }

    private fun saveSettings() {
        val current = state.value
        if (current.isBusy) return
        val household = current.household ?: return
        val cycleDay = current.cycleDayText.toIntOrNull() ?: 0
        val spec = CurrencySpec.fromCode(current.currencyCode)
        val budget = try {
            spec.parseMajorToMinor(current.monthlyBudgetText)
        } catch (e: IllegalArgumentException) {
            updateState { it.copy(errorMessage = e.message ?: "Invalid budget amount.", message = null) }
            return
        }

        val error = HouseholdValidation.validateHouseholdName(current.nameInput)
            ?: HouseholdValidation.validateCurrencyCode(current.currencyCode)
            ?: HouseholdValidation.validateBudgetCycleStartDay(cycleDay)
            ?: HouseholdValidation.validateMonthlyBudget(budget)
        if (error != null) {
            updateState { it.copy(errorMessage = error.message, message = null) }
            return
        }

        updateState { it.copy(isBusy = true, errorMessage = null, message = null) }
        viewModelScope.launch {
            when (val res = householdRepository.updateHouseholdSettings(household.id, current.nameInput, current.currencyCode, cycleDay, budget)) {
                is AppResult.Success -> {
                    analyticsTracker.logEvent(
                        "household_settings_saved",
                        mapOf(
                            "currency" to current.currencyCode,
                            "has_budget" to (budget != null),
                        ),
                    )
                    updateState { it.copy(isBusy = false, message = "Settings saved.") }
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "manage_save_settings")
                    updateState { it.copy(isBusy = false, errorMessage = res.error.message) }
                }
            }
        }
    }

    private fun createInvite() {
        val current = state.value
        if (current.isBusy) return
        val household = current.household ?: return
        updateState { it.copy(isBusy = true, errorMessage = null, message = null) }
        viewModelScope.launch {
            when (val res = householdRepository.createInvite(household.id, current.inviteRole)) {
                is AppResult.Success -> {
                    analyticsTracker.logEvent("invite_created", mapOf("role" to current.inviteRole.name))
                    updateState { it.copy(isBusy = false, message = "Invite code ${res.data.code} created.") }
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "manage_create_invite")
                    updateState { it.copy(isBusy = false, errorMessage = res.error.message) }
                }
            }
        }
    }

    private fun revokeInvite(code: String) {
        if (state.value.isBusy) return
        val household = state.value.household ?: return
        updateState { it.copy(isBusy = true, errorMessage = null, message = null) }
        viewModelScope.launch {
            when (val res = householdRepository.revokeInvite(household.id, code)) {
                is AppResult.Success -> {
                    analyticsTracker.logEvent("invite_revoked")
                    updateState { it.copy(isBusy = false, message = "Invite $code revoked.") }
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "manage_revoke_invite")
                    updateState { it.copy(isBusy = false, errorMessage = res.error.message) }
                }
            }
        }
    }

    private fun removeMember(userId: UserId) {
        if (state.value.isBusy) return
        val household = state.value.household ?: return
        updateState { it.copy(isBusy = true, errorMessage = null, message = null) }
        viewModelScope.launch {
            when (val res = householdRepository.removeMember(household.id, userId)) {
                is AppResult.Success -> {
                    analyticsTracker.logEvent("member_removed")
                    updateState { it.copy(isBusy = false, message = "Member removed.") }
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "manage_remove_member")
                    updateState { it.copy(isBusy = false, errorMessage = res.error.message) }
                }
            }
        }
    }

    private fun transferOwnership(newOwnerId: UserId) {
        if (state.value.isBusy) return
        val household = state.value.household ?: return
        updateState { it.copy(isBusy = true, errorMessage = null, message = null) }
        viewModelScope.launch {
            when (val res = householdRepository.transferOwnership(household.id, newOwnerId)) {
                is AppResult.Success -> {
                    analyticsTracker.logEvent("ownership_transferred")
                    updateState { it.copy(isBusy = false, message = "Ownership transferred.") }
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "manage_transfer_ownership")
                    updateState { it.copy(isBusy = false, errorMessage = res.error.message) }
                }
            }
        }
    }

    private fun leaveHome() {
        val current = state.value
        if (current.isBusy) return
        val household = current.household ?: return
        val uid = current.currentUserId ?: return
        HouseholdValidation.canLeaveHousehold(uid, current.members)?.let { err ->
            updateState { it.copy(errorMessage = err.message, message = null) }
            return
        }
        updateState { it.copy(isBusy = true, errorMessage = null, message = null) }
        viewModelScope.launch {
            when (val res = householdRepository.leaveHousehold(household.id)) {
                is AppResult.Success -> {
                    sessionManager.setActiveHousehold(null)
                    analyticsTracker.logEvent("household_left")
                    updateState { it.copy(isBusy = false) }
                    emitEffect(ManageHomeEffect.NavigateBack)
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "manage_leave_household")
                    updateState { it.copy(isBusy = false, errorMessage = res.error.message) }
                }
            }
        }
    }

    private fun deleteHome() {
        if (state.value.isBusy) return
        val household = state.value.household ?: return
        updateState { it.copy(isBusy = true, errorMessage = null, message = null) }
        viewModelScope.launch {
            when (val res = householdRepository.deleteHousehold(household.id)) {
                is AppResult.Success -> {
                    sessionManager.setActiveHousehold(null)
                    analyticsTracker.logEvent("household_deleted")
                    updateState { it.copy(isBusy = false) }
                    emitEffect(ManageHomeEffect.NavigateBack)
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "manage_delete_household")
                    updateState { it.copy(isBusy = false, errorMessage = res.error.message) }
                }
            }
        }
    }

    private fun signOut() {
        if (state.value.isBusy) return
        updateState { it.copy(isBusy = true, errorMessage = null, message = null) }
        viewModelScope.launch {
            when (val res = authRepository.signOut()) {
                is AppResult.Success -> {
                    DeepLinkHandler.consume()
                    AppLockController.resetOnSignOut()
                    sessionManager.clearSession()
                    analyticsTracker.logEvent("auth_sign_out", mapOf("source" to "manage_home"))
                    updateState { it.copy(isBusy = false) }
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "manage_sign_out")
                    updateState { it.copy(isBusy = false, errorMessage = res.error.message) }
                }
            }
        }
    }

    private fun requestDeleteAccount() {
        if (state.value.isBusy) return
        val provider = deleteAccountUseCase.currentAuthProvider()
        updateState {
            it.copy(
                deleteAccount = DeleteAccountDialogState(
                    isVisible = true,
                    isInspecting = true,
                    provider = provider,
                ),
            )
        }
        viewModelScope.launch {
            when (val res = deleteAccountUseCase.inspect()) {
                is AppResult.Success -> updateState {
                    it.copy(
                        deleteAccount = it.deleteAccount.copy(
                            isInspecting = false,
                            plan = res.data,
                            errorMessage = null,
                        ),
                    )
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "manage_inspect_delete_account")
                    updateState {
                        it.copy(
                            deleteAccount = it.deleteAccount.copy(
                                isInspecting = false,
                                errorMessage = res.error.message,
                            ),
                        )
                    }
                }
            }
        }
    }

    private fun confirmDeleteAccount() {
        val dialog = state.value.deleteAccount
        if (dialog.isDeleting) return
        val credential = when (dialog.provider) {
            AuthProviderKind.EMAIL_PASSWORD -> ReauthCredential.EmailPassword(dialog.passwordInput)
            AuthProviderKind.GOOGLE, AuthProviderKind.OTHER -> ReauthCredential.None
        }
        executeAccountDeletion(credential)
    }

    private fun confirmDeleteAccountWithGoogle(result: AppResult<String>) {
        when (result) {
            is AppResult.Success -> executeAccountDeletion(ReauthCredential.GoogleIdToken(result.data))
            is AppResult.Failure -> updateState {
                it.copy(deleteAccount = it.deleteAccount.copy(errorMessage = result.error.message))
            }
        }
    }

    private fun executeAccountDeletion(credential: ReauthCredential) {
        if (state.value.deleteAccount.isDeleting) return
        updateState {
            it.copy(deleteAccount = it.deleteAccount.copy(isDeleting = true, errorMessage = null))
        }
        viewModelScope.launch {
            when (val res = deleteAccountUseCase.execute(credential)) {
                is AppResult.Success -> {
                    DeepLinkHandler.consume()
                    AppLockController.resetOnSignOut()
                    sessionManager.clearSession()
                    analyticsTracker.logEvent("account_deleted", mapOf("source" to "manage_home"))
                    updateState { it.copy(deleteAccount = DeleteAccountDialogState()) }
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "manage_delete_account")
                    updateState {
                        it.copy(
                            deleteAccount = it.deleteAccount.copy(
                                isDeleting = false,
                                errorMessage = res.error.message,
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Suppress("DEPRECATION")
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ManageHomeScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ManageHomeViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val shareText = rememberShareTextAction()
    val clipboard = LocalClipboardManager.current
    val uriHandler = LocalUriHandler.current
    val biometricAuthenticator = rememberBiometricAuthenticator()
    val appLockState by AppLockController.state.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    val currencySpec = CurrencySpec.fromCode(state.currencyCode)
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showLeaveConfirm by remember { mutableStateOf(false) }
    var removeTarget by remember { mutableStateOf<HouseholdMember?>(null) }
    var revokeInviteCode by remember { mutableStateOf<String?>(null) }
    var transferTarget by remember { mutableStateOf<HouseholdMember?>(null) }
    var showFeedbackSheet by rememberSaveable { mutableStateOf(false) }
    var biometricStatusMessage by remember { mutableStateOf<String?>(null) }
    var biometricAvailability by remember(biometricAuthenticator) {
        mutableStateOf(biometricAuthenticator.availability())
    }

    DisposableEffect(lifecycleOwner, biometricAuthenticator) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                biometricAvailability = biometricAuthenticator.availability()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                ManageHomeEffect.NavigateBack -> onBack()
            }
        }
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text("Manage Home") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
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
            state.message?.let {
                Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
            }
            state.errorMessage?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }

            // Settings card
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Home Settings", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = state.nameInput,
                        onValueChange = { viewModel.onIntent(ManageHomeIntent.NameChanged(it)) },
                        label = { Text("Home name") },
                        singleLine = true,
                        enabled = state.isOwner && !state.isBusy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CurrencySpec.supported.forEach { spec ->
                            FilterChip(
                                selected = state.currencyCode == spec.code,
                                onClick = { viewModel.onIntent(ManageHomeIntent.CurrencyChanged(spec.code)) },
                                label = { Text(spec.code) },
                                enabled = state.isOwner && !state.isBusy,
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = state.cycleDayText,
                            onValueChange = { viewModel.onIntent(ManageHomeIntent.CycleDayChanged(it)) },
                            label = { Text("Cycle day (1–28)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            enabled = state.isOwner && !state.isBusy,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = state.monthlyBudgetText,
                            onValueChange = { viewModel.onIntent(ManageHomeIntent.MonthlyBudgetChanged(it)) },
                            label = { Text("Budget (${currencySpec.symbol})") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = if (currencySpec.minorDigits == 0) KeyboardType.Number else KeyboardType.Decimal,
                            ),
                            enabled = state.isOwner && !state.isBusy,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (state.isOwner) {
                        Button(
                            onClick = { viewModel.onIntent(ManageHomeIntent.SaveSettings) },
                            enabled = !state.isBusy,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Save Settings")
                        }
                    } else {
                        Text(
                            "Only the home owner can update settings.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Invites card (OWNER only)
            if (state.isOwner) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Invites", style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(MemberRole.MEMBER, MemberRole.VIEWER).forEach { role ->
                                FilterChip(
                                    selected = state.inviteRole == role,
                                    onClick = { viewModel.onIntent(ManageHomeIntent.InviteRoleChanged(role)) },
                                    label = { Text(role.name) },
                                    enabled = !state.isBusy,
                                )
                            }
                        }
                        Button(
                            onClick = { viewModel.onIntent(ManageHomeIntent.CreateInvite) },
                            enabled = !state.isBusy,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Generate 7-Day Invite Code")
                        }

                        state.invites.forEach { invite ->
                            val homeName = state.household?.name ?: "Home"
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column {
                                    Text(invite.code, style = MaterialTheme.typography.titleSmall)
                                    Text(invite.role.name, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    TextButton(onClick = { clipboard.setText(AnnotatedString(invite.code)) }) { Text("Copy") }
                                    TextButton(onClick = { shareText(InviteCodeGenerator.buildShareMessage(homeName, invite.code)) }) { Text("Share") }
                                    TextButton(
                                        onClick = { revokeInviteCode = invite.code },
                                        enabled = !state.isBusy,
                                    ) {
                                        Text("Revoke", color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Members card
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Members (${state.members.size})", style = MaterialTheme.typography.titleMedium)
                    state.members.forEach { member ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                val label = member.displayName?.takeIf { it.isNotBlank() } ?: member.userId.value.take(8)
                                Text(
                                    text = if (member.userId == state.currentUserId) "$label (You)" else label,
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                Text(
                                    text = member.role.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (state.isOwner && member.userId != state.currentUserId) {
                                Row {
                                    TextButton(
                                        onClick = { transferTarget = member },
                                        enabled = !state.isBusy,
                                    ) { Text("Make Owner") }
                                    TextButton(
                                        onClick = { removeTarget = member },
                                        enabled = !state.isBusy,
                                    ) {
                                        Text("Remove", color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Appearance (Auto / Light / Dark)
            val themeMode by ThemeController.themeMode.collectAsStateWithLifecycle()
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Appearance", style = MaterialTheme.typography.titleMedium)
                    SingleChoiceSegmentedButtonRow(
                        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                    ) {
                        ThemeMode.entries.forEachIndexed { index, mode ->
                            SegmentedButton(
                                modifier = Modifier.fillMaxHeight(),
                                selected = themeMode == mode,
                                onClick = { viewModel.onIntent(ManageHomeIntent.ThemeModeChanged(mode)) },
                                shape = SegmentedButtonDefaults.itemShape(index = index, count = ThemeMode.entries.size),
                                label = {
                                    Text(
                                        text = mode.displayLabel,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                            )
                        }
                    }
                }
            }

            // Account & Danger Zone
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Account", style = MaterialTheme.typography.titleMedium)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Biometric App Lock", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                text = when (biometricAvailability) {
                                    BiometricAvailability.AVAILABLE -> "Lock on launch and after 60s in background"
                                    BiometricAvailability.NOT_ENROLLED -> "Set up Face ID, fingerprint, or device PIN in system settings"
                                    BiometricAvailability.UNAVAILABLE -> "Biometric or device PIN lock is unavailable on this device"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = appLockState.isEnabled,
                            enabled = !state.isBusy && biometricAvailability == BiometricAvailability.AVAILABLE,
                            onCheckedChange = { targetEnabled ->
                                biometricStatusMessage = null
                                biometricAuthenticator.authenticate(
                                    title = if (targetEnabled) "Enable App Lock" else "Disable App Lock",
                                    subtitle = "Confirm with biometrics or device PIN",
                                ) { result ->
                                    when (result) {
                                        BiometricAuthResult.Success -> {
                                            AppLockController.setEnabled(targetEnabled)
                                            viewModel.onIntent(ManageHomeIntent.BiometricLockToggled(targetEnabled))
                                        }
                                        BiometricAuthResult.Cancelled -> Unit
                                        is BiometricAuthResult.Error -> biometricStatusMessage = result.message
                                    }
                                }
                            },
                        )
                    }
                    biometricStatusMessage?.let { msg ->
                        Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    OutlinedButton(
                        onClick = { viewModel.onIntent(ManageHomeIntent.ReplayQuickGuide) },
                        enabled = !state.isBusy,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Replay Quick Guide")
                    }
                    OutlinedButton(
                        onClick = { showFeedbackSheet = true },
                        enabled = !state.isBusy,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Send Feedback / Report a Bug")
                    }
                    OutlinedButton(
                        onClick = {
                            try {
                                uriHandler.openUri(PRIVACY_POLICY_URL)
                            } catch (_: Exception) {
                                // No browser available to handle URL.
                            }
                        },
                        enabled = !state.isBusy,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Privacy Policy")
                    }
                    OutlinedButton(
                        onClick = { viewModel.onIntent(ManageHomeIntent.SignOut) },
                        enabled = !state.isBusy,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Sign Out")
                    }
                    when {
                        state.currentRole == null -> Unit
                        !state.isSoleOwner -> {
                            OutlinedButton(
                                onClick = { showLeaveConfirm = true },
                                enabled = !state.isBusy,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("Leave Home", color = MaterialTheme.colorScheme.error)
                            }
                        }
                        else -> {
                            Text(
                                "As the sole owner, transfer ownership to another member before leaving, or delete this home.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (state.isOwner) {
                        Button(
                            onClick = { showDeleteConfirm = true },
                            enabled = !state.isBusy,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Delete Home")
                        }
                    }
                    OutlinedButton(
                        onClick = { viewModel.onIntent(ManageHomeIntent.RequestDeleteAccount) },
                        enabled = !state.isBusy,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Delete Account", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }

    if (showDeleteConfirm && state.isOwner && state.household != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete this home?") },
            text = { Text("This permanently deletes \"${state.household?.name ?: "Home"}\" and removes your access.") },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    if (appLockState.isEnabled) {
                        biometricAuthenticator.authenticate(
                            title = "Confirm Home Deletion",
                            subtitle = "Verify with biometrics or device PIN to delete this home",
                        ) { result ->
                            when (result) {
                                BiometricAuthResult.Success -> viewModel.onIntent(ManageHomeIntent.DeleteHome)
                                BiometricAuthResult.Cancelled -> Unit
                                is BiometricAuthResult.Error -> biometricStatusMessage = result.message
                            }
                        }
                    } else {
                        viewModel.onIntent(ManageHomeIntent.DeleteHome)
                    }
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            },
        )
    }

    DeleteAccountDialog(
        state = state.deleteAccount,
        onDismiss = { viewModel.onIntent(ManageHomeIntent.DismissDeleteAccount) },
        onPasswordChanged = { viewModel.onIntent(ManageHomeIntent.DeleteAccountPasswordChanged(it)) },
        onConfirmDelete = { viewModel.onIntent(ManageHomeIntent.ConfirmDeleteAccount) },
        onGoogleReauthResult = { viewModel.onIntent(ManageHomeIntent.ConfirmDeleteAccountWithGoogle(it)) },
        onLocalError = { viewModel.onIntent(ManageHomeIntent.DeleteAccountError(it)) },
    )

    transferTarget?.takeIf { t -> state.isOwner && state.members.any { it.userId == t.userId } }?.let { target ->
        AlertDialog(
            onDismissRequest = { transferTarget = null },
            title = { Text("Transfer ownership?") },
            text = { Text("Make ${target.displayName ?: target.userId.value.take(8)} the Owner? You will become a Member.") },
            confirmButton = {
                TextButton(onClick = {
                    val uid = target.userId
                    transferTarget = null
                    viewModel.onIntent(ManageHomeIntent.TransferOwnership(uid))
                }) { Text("Transfer") }
            },
            dismissButton = {
                TextButton(onClick = { transferTarget = null }) { Text("Cancel") }
            },
        )
    }

    removeTarget?.takeIf { t -> state.isOwner && state.members.any { it.userId == t.userId } }?.let { target ->
        AlertDialog(
            onDismissRequest = { removeTarget = null },
            title = { Text("Remove member?") },
            text = {
                Text(
                    "Remove ${target.displayName?.takeIf { it.isNotBlank() } ?: target.userId.value.take(8)} from \"${state.household?.name ?: "this home"}\"? They will lose access immediately.",
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !state.isBusy,
                    onClick = {
                        val uid = target.userId
                        removeTarget = null
                        viewModel.onIntent(ManageHomeIntent.RemoveMember(uid))
                    },
                ) { Text("Remove", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { removeTarget = null }) { Text("Cancel") }
            },
        )
    }

    revokeInviteCode?.takeIf { code -> state.isOwner && state.invites.any { it.code == code } }?.let { code ->
        AlertDialog(
            onDismissRequest = { revokeInviteCode = null },
            title = { Text("Revoke invite code?") },
            text = { Text("Code $code will stop working immediately for anyone who tries to join with it.") },
            confirmButton = {
                TextButton(
                    enabled = !state.isBusy,
                    onClick = {
                        revokeInviteCode = null
                        viewModel.onIntent(ManageHomeIntent.RevokeInvite(code))
                    },
                ) { Text("Revoke", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { revokeInviteCode = null }) { Text("Cancel") }
            },
        )
    }

    if (showLeaveConfirm && state.currentRole != null && !state.isSoleOwner) {
        AlertDialog(
            onDismissRequest = { showLeaveConfirm = false },
            title = { Text("Leave this home?") },
            text = {
                Text(
                    "You will lose access to \"${state.household?.name ?: "this home"}\" until someone invites you again.",
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !state.isBusy,
                    onClick = {
                        showLeaveConfirm = false
                        viewModel.onIntent(ManageHomeIntent.LeaveHome)
                    },
                ) { Text("Leave", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showLeaveConfirm = false }) { Text("Cancel") }
            },
        )
    }

    if (showFeedbackSheet) {
        FeedbackSheet(
            screenName = "Manage Home",
            defaultArea = FeedbackArea.FRIDGE,
            onDismiss = { showFeedbackSheet = false },
            onFeedbackSent = { channel, category, hasScreenshot ->
                viewModel.onIntent(ManageHomeIntent.TrackFeedback(channel, category.analyticsKey, hasScreenshot))
            },
        )
    }
}

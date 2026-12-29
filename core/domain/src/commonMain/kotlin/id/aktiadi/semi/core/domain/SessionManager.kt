package id.aktiadi.semi.core.domain

import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.UserId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface AuthState {
    data object Loading : AuthState
    data object Unauthenticated : AuthState
    data class Authenticated(val userId: UserId) : AuthState
}

private val EmptyHouseholdIdFlow: StateFlow<HouseholdId?> = MutableStateFlow<HouseholdId?>(null).asStateFlow()

interface SessionManager {
    val authState: StateFlow<AuthState>
    val currentUserId: StateFlow<UserId?>
    val activeHouseholdId: StateFlow<HouseholdId?>
    val pendingHouseholdId: StateFlow<HouseholdId?> get() = EmptyHouseholdIdFlow

    suspend fun setActiveHousehold(id: HouseholdId?)
    fun acknowledgeHouseholdSeen(id: HouseholdId) {}
    suspend fun clearSession()
}

class InMemorySessionManager(
    initialUserId: UserId? = null,
    initialHouseholdId: HouseholdId? = null,
    initialAuthState: AuthState = if (initialUserId != null) AuthState.Authenticated(initialUserId) else AuthState.Unauthenticated,
) : SessionManager {
    private val _authState = MutableStateFlow(initialAuthState)
    override val authState: StateFlow<AuthState> = _authState.asStateFlow()

    private val _currentUserId = MutableStateFlow(initialUserId)
    override val currentUserId: StateFlow<UserId?> = _currentUserId.asStateFlow()

    private val _activeHouseholdId = MutableStateFlow(initialHouseholdId)
    override val activeHouseholdId: StateFlow<HouseholdId?> = _activeHouseholdId.asStateFlow()

    fun setCurrentUser(id: UserId?) {
        _currentUserId.value = id
        _authState.value = if (id != null) AuthState.Authenticated(id) else AuthState.Unauthenticated
    }

    fun setAuthState(state: AuthState) {
        _authState.value = state
        _currentUserId.value = (state as? AuthState.Authenticated)?.userId
    }

    override suspend fun setActiveHousehold(id: HouseholdId?) {
        _activeHouseholdId.value = id
    }

    override suspend fun clearSession() {
        _activeHouseholdId.value = null
        _currentUserId.value = null
        _authState.value = AuthState.Unauthenticated
    }
}

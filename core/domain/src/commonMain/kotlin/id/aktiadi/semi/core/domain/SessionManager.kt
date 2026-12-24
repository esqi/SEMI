package id.aktiadi.semi.core.domain

import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.UserId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

interface SessionManager {
    val currentUserId: StateFlow<UserId?>
    val activeHouseholdId: StateFlow<HouseholdId?>

    suspend fun setActiveHousehold(id: HouseholdId?)
    suspend fun clearSession()
}

class InMemorySessionManager(
    initialUserId: UserId? = null,
    initialHouseholdId: HouseholdId? = null,
) : SessionManager {
    private val _currentUserId = MutableStateFlow(initialUserId)
    override val currentUserId: StateFlow<UserId?> = _currentUserId.asStateFlow()

    private val _activeHouseholdId = MutableStateFlow(initialHouseholdId)
    override val activeHouseholdId: StateFlow<HouseholdId?> = _activeHouseholdId.asStateFlow()

    fun setCurrentUser(id: UserId?) {
        _currentUserId.value = id
    }

    override suspend fun setActiveHousehold(id: HouseholdId?) {
        _activeHouseholdId.value = id
    }

    override suspend fun clearSession() {
        _activeHouseholdId.value = null
        _currentUserId.value = null
    }
}

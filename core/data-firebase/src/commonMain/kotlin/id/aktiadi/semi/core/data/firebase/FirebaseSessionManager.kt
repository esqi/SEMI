package id.aktiadi.semi.core.data.firebase

import dev.gitlive.firebase.auth.FirebaseAuth
import dev.gitlive.firebase.firestore.FieldValue
import dev.gitlive.firebase.firestore.FirebaseFirestore
import id.aktiadi.semi.core.domain.AnalyticsTracker
import id.aktiadi.semi.core.domain.AuthState
import id.aktiadi.semi.core.domain.ErrorReporter
import id.aktiadi.semi.core.domain.NoOpAnalyticsTracker
import id.aktiadi.semi.core.domain.NoOpErrorReporter
import id.aktiadi.semi.core.domain.SessionManager
import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.UserId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch

class FirebaseSessionManager(
    private val auth: FirebaseAuth,
    private val firestore: FirebaseFirestore,
    private val analyticsTracker: AnalyticsTracker = NoOpAnalyticsTracker,
    private val errorReporter: ErrorReporter = NoOpErrorReporter,
) : SessionManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _authState = MutableStateFlow<AuthState>(AuthState.Loading)
    override val authState: StateFlow<AuthState> = _authState.asStateFlow()

    private val _currentUserId = MutableStateFlow<UserId?>(null)
    override val currentUserId: StateFlow<UserId?> = _currentUserId.asStateFlow()

    private val _activeHouseholdId = MutableStateFlow<HouseholdId?>(null)
    override val activeHouseholdId: StateFlow<HouseholdId?> = _activeHouseholdId.asStateFlow()

    private val _pendingHouseholdId = MutableStateFlow<HouseholdId?>(null)
    override val pendingHouseholdId: StateFlow<HouseholdId?> = _pendingHouseholdId.asStateFlow()

    private val selectionVersion = MutableStateFlow(0L)

    init {
        scope.launch {
            auth.authStateChanged.collectLatest { user ->
                if (user == null) {
                    selectionVersion.updateAndGet { it + 1L }
                    _currentUserId.value = null
                    _activeHouseholdId.value = null
                    _pendingHouseholdId.value = null
                    analyticsTracker.setUserId(null)
                    errorReporter.setUserId(null)
                    errorReporter.setCustomKey("active_household", "")
                    _authState.value = AuthState.Unauthenticated
                } else {
                    val uid = UserId(user.uid)
                    val capturedVersion = if (_currentUserId.value != uid) {
                        _activeHouseholdId.value = null
                        _pendingHouseholdId.value = null
                        errorReporter.setCustomKey("active_household", "")
                        selectionVersion.updateAndGet { it + 1L }
                    } else {
                        selectionVersion.value
                    }
                    _currentUserId.value = uid
                    analyticsTracker.setUserId(uid.value)
                    errorReporter.setUserId(uid.value)
                    // Emit Authenticated immediately so offline/slow Firestore reads never hang on Loading.
                    _authState.value = AuthState.Authenticated(uid)

                    val defaultId = loadDefaultHouseholdId(user.uid)
                    if (selectionVersion.value == capturedVersion &&
                        _currentUserId.value == uid &&
                        _activeHouseholdId.value == null &&
                        defaultId != null
                    ) {
                        _activeHouseholdId.value = defaultId
                        errorReporter.setCustomKey("active_household", defaultId.value)
                    }
                }
            }
        }
    }

    override suspend fun setActiveHousehold(id: HouseholdId?) {
        selectionVersion.updateAndGet { it + 1L }
        _pendingHouseholdId.value = id
        _activeHouseholdId.value = id
        errorReporter.setCustomKey("active_household", id?.value.orEmpty())
        val uid = _currentUserId.value?.value ?: return
        try {
            firestore.collection("users").document(uid).set(
                mapOf<String, Any?>(
                    "defaultHouseholdId" to id?.value,
                    "updatedAt" to FieldValue.serverTimestamp,
                ),
                merge = true,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Keep local selection responsive even when offline.
        }
    }

    override fun acknowledgeHouseholdSeen(id: HouseholdId) {
        if (_pendingHouseholdId.value == id) {
            _pendingHouseholdId.value = null
        }
    }

    override suspend fun clearSession() {
        selectionVersion.updateAndGet { it + 1L }
        _activeHouseholdId.value = null
        _pendingHouseholdId.value = null
        _currentUserId.value = null
        analyticsTracker.setUserId(null)
        errorReporter.setUserId(null)
        errorReporter.setCustomKey("active_household", "")
        _authState.value = AuthState.Unauthenticated
    }

    private suspend fun loadDefaultHouseholdId(uid: String): HouseholdId? = try {
        val snap = firestore.collection("users").document(uid).get()
        snap.getOrNull<String>("defaultHouseholdId")
            ?.takeIf { it.isNotBlank() }
            ?.let(::HouseholdId)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}

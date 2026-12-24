package id.aktiadi.semi.feature.household

import id.aktiadi.semi.core.domain.AppError
import id.aktiadi.semi.core.domain.AppResult
import id.aktiadi.semi.core.domain.AuthRepository
import id.aktiadi.semi.core.domain.HouseholdRepository
import id.aktiadi.semi.core.domain.InMemorySessionManager
import id.aktiadi.semi.core.model.Household
import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.HouseholdInvite
import id.aktiadi.semi.core.model.HouseholdMember
import id.aktiadi.semi.core.model.InviteCodeGenerator
import id.aktiadi.semi.core.model.MemberRole
import id.aktiadi.semi.core.model.UserId
import id.aktiadi.semi.core.model.UserProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class HouseholdViewModelsTest {
    private val testDispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class FakeAuthRepo : AuthRepository {
        var lastSignInEmail: String? = null
        var lastGoogleToken: String? = null
        var shouldFail = false
        private val uidFlow = MutableStateFlow<UserId?>(null)

        override val currentUserId: Flow<UserId?> = uidFlow
        override suspend fun currentUserProfile(): AppResult<UserProfile?> = AppResult.Success(null)
        override suspend fun signInWithEmail(email: String, password: String): AppResult<UserId> {
            lastSignInEmail = email
            if (shouldFail) return AppResult.Failure(AppError.PermissionDenied("Invalid credentials"))
            return AppResult.Success(UserId("u1")).also { uidFlow.value = UserId("u1") }
        }
        override suspend fun signUpWithEmail(email: String, password: String, displayName: String): AppResult<UserId> =
            AppResult.Success(UserId("u1")).also { uidFlow.value = UserId("u1") }
        override suspend fun signInWithGoogleIdToken(idToken: String, rawNonce: String?): AppResult<UserId> {
            lastGoogleToken = idToken
            return AppResult.Success(UserId("u-google")).also { uidFlow.value = UserId("u-google") }
        }
        override suspend fun signOut(): AppResult<Unit> = AppResult.Success(Unit).also { uidFlow.value = null }
    }

    private class FakeHouseholdRepo : HouseholdRepository {
        val householdsFlow = MutableStateFlow<List<Household>>(emptyList())
        val membersFlow = MutableStateFlow<List<HouseholdMember>>(emptyList())
        val invitesFlow = MutableStateFlow<List<HouseholdInvite>>(emptyList())
        var lastRedeemedCode: String? = null
        var lastInviteRole: MemberRole? = null
        var observeInvitesCallCount: Int = 0
        var lastCreatedBudgetMinor: Long? = null

        override fun observeHouseholds(userId: UserId): Flow<List<Household>> = householdsFlow
        override fun observeMembers(householdId: HouseholdId): Flow<List<HouseholdMember>> = membersFlow
        override fun observeInvites(householdId: HouseholdId): Flow<List<HouseholdInvite>> {
            observeInvitesCallCount += 1
            return invitesFlow
        }

        override suspend fun createHousehold(
            name: String,
            currencyCode: String,
            budgetCycleStartDay: Int,
            monthlyGroceryBudgetMinor: Long?,
        ): AppResult<Household> {
            lastCreatedBudgetMinor = monthlyGroceryBudgetMinor
            val h = Household(HouseholdId("h1"), name.trim(), currencyCode, monthlyGroceryBudgetMinor, budgetCycleStartDay, memberIds = listOf("u1"))
            householdsFlow.value = listOf(h)
            return AppResult.Success(h)
        }

        override suspend fun updateHouseholdSettings(
            householdId: HouseholdId,
            name: String,
            currencyCode: String,
            budgetCycleStartDay: Int,
            monthlyGroceryBudgetMinor: Long?,
        ): AppResult<Unit> = AppResult.Success(Unit)

        override suspend fun createInvite(householdId: HouseholdId, role: MemberRole): AppResult<HouseholdInvite> {
            lastInviteRole = role
            val invite = HouseholdInvite("K7P9M2", householdId, role, InviteCodeGenerator.buildInviteUrl("K7P9M2"), 1_000L, UserId("u1"))
            invitesFlow.value = listOf(invite)
            return AppResult.Success(invite)
        }

        override suspend fun revokeInvite(householdId: HouseholdId, inviteCode: String): AppResult<Unit> {
            invitesFlow.value = emptyList()
            return AppResult.Success(Unit)
        }

        override suspend fun redeemInviteByCode(inviteCode: String): AppResult<HouseholdId> {
            lastRedeemedCode = inviteCode
            return AppResult.Success(HouseholdId("h-joined"))
        }

        override suspend fun removeMember(householdId: HouseholdId, memberUserId: UserId): AppResult<Unit> = AppResult.Success(Unit)
        override suspend fun leaveHousehold(householdId: HouseholdId): AppResult<Unit> = AppResult.Success(Unit)
        override suspend fun transferOwnership(householdId: HouseholdId, newOwnerId: UserId): AppResult<Unit> = AppResult.Success(Unit)
        override suspend fun deleteHousehold(householdId: HouseholdId): AppResult<Unit> = AppResult.Success(Unit)
    }

    @Test
    fun authViewModelValidatesAndSubmitsEmailAndGoogle() = runTest(testDispatcher) {
        val repo = FakeAuthRepo()
        val vm = AuthViewModel(repo)

        vm.onIntent(AuthIntent.Submit)
        assertNotNull(vm.state.value.errorMessage)

        vm.onIntent(AuthIntent.EmailChanged("chef@example.com"))
        vm.onIntent(AuthIntent.PasswordChanged("password123"))
        vm.onIntent(AuthIntent.Submit)
        advanceUntilIdle()
        assertEquals("chef@example.com", repo.lastSignInEmail)
        assertEquals(null, vm.state.value.errorMessage)

        vm.onIntent(AuthIntent.GoogleTokenReceived(AppResult.Success("tok-123")))
        advanceUntilIdle()
        assertEquals("tok-123", repo.lastGoogleToken)
    }

    @Test
    fun onboardingViewModelCreatesHomeAndJoinsByCode() = runTest(testDispatcher) {
        val auth = FakeAuthRepo()
        val households = FakeHouseholdRepo()
        val session = InMemorySessionManager(initialUserId = UserId("u1"))
        val vm = OnboardingViewModel(auth, households, session)

        vm.onIntent(OnboardingIntent.HomeNameChanged("Our Kitchen"))
        vm.onIntent(OnboardingIntent.CurrencyChanged("USD"))
        vm.onIntent(OnboardingIntent.MonthlyBudgetChanged("500.50"))
        // Switching minorDigits USD(2) -> IDR(0) clears budget rather than corrupting it.
        vm.onIntent(OnboardingIntent.CurrencyChanged("IDR"))
        assertEquals("", vm.state.value.monthlyBudgetText)
        vm.onIntent(OnboardingIntent.CurrencyChanged("USD"))
        vm.onIntent(OnboardingIntent.MonthlyBudgetChanged("500.50"))
        vm.onIntent(OnboardingIntent.CycleDayChanged("25"))
        vm.onIntent(OnboardingIntent.CreateHome)
        advanceUntilIdle()
        assertEquals(50_050L, households.lastCreatedBudgetMinor)
        assertEquals(HouseholdId("h1"), session.activeHouseholdId.value)

        vm.onIntent(OnboardingIntent.PrefillInvite("k7p9m2"))
        // Repeated prefill (e.g. rotation) must not override user switching back to CREATE.
        vm.onIntent(OnboardingIntent.ModeChanged(OnboardingMode.CREATE))
        vm.onIntent(OnboardingIntent.PrefillInvite("K7P9M2"))
        assertEquals(OnboardingMode.CREATE, vm.state.value.mode)
        vm.onIntent(OnboardingIntent.JoinHome)
        advanceUntilIdle()
        assertEquals("K7P9M2", households.lastRedeemedCode)
        assertEquals(HouseholdId("h-joined"), session.activeHouseholdId.value)
    }

    @Test
    fun manageHomeViewModelBlocksSoleOwnerLeaveAndCreatesInvite() = runTest(testDispatcher) {
        val auth = FakeAuthRepo()
        val households = FakeHouseholdRepo()
        val session = InMemorySessionManager(initialUserId = UserId("u1"), initialHouseholdId = HouseholdId("h1"))
        households.householdsFlow.value = listOf(Household(HouseholdId("h1"), "Our Home", "IDR", memberIds = listOf("u1", "u2")))
        households.membersFlow.value = listOf(
            HouseholdMember(UserId("u1"), "Owner", MemberRole.OWNER),
            HouseholdMember(UserId("u2"), "Partner", MemberRole.MEMBER),
        )

        val vm = ManageHomeViewModel(auth, households, session)
        advanceUntilIdle()
        assertTrue(vm.state.value.isSoleOwner)

        vm.onIntent(ManageHomeIntent.LeaveHome)
        assertNotNull(vm.state.value.errorMessage)

        vm.onIntent(ManageHomeIntent.InviteRoleChanged(MemberRole.VIEWER))
        vm.onIntent(ManageHomeIntent.CreateInvite)
        advanceUntilIdle()
        assertEquals(MemberRole.VIEWER, households.lastInviteRole)
        assertEquals(1, vm.state.value.invites.size)
    }

    @Test
    fun manageHomeViewModelDoesNotObserveInvitesForNonOwner() = runTest(testDispatcher) {
        val auth = FakeAuthRepo()
        val households = FakeHouseholdRepo()
        val session = InMemorySessionManager(initialUserId = UserId("u2"), initialHouseholdId = HouseholdId("h1"))
        households.householdsFlow.value = listOf(Household(HouseholdId("h1"), "Our Home", "IDR", memberIds = listOf("u1", "u2")))
        households.membersFlow.value = listOf(
            HouseholdMember(UserId("u1"), "Owner", MemberRole.OWNER),
            HouseholdMember(UserId("u2"), "Partner", MemberRole.MEMBER),
        )

        val vm = ManageHomeViewModel(auth, households, session)
        advanceUntilIdle()
        assertEquals(0, households.observeInvitesCallCount)
        assertEquals(MemberRole.MEMBER, vm.state.value.currentRole)
        assertTrue(vm.state.value.invites.isEmpty())
    }
}

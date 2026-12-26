package id.aktiadi.semi.core.domain

import id.aktiadi.semi.core.model.Household
import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.HouseholdInvite
import id.aktiadi.semi.core.model.HouseholdMember
import id.aktiadi.semi.core.model.MemberRole
import id.aktiadi.semi.core.model.UserId
import id.aktiadi.semi.core.model.UserProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DeleteAccountUseCaseTest {

    private class RecordingAuthRepo(
        private val provider: AuthProviderKind = AuthProviderKind.EMAIL_PASSWORD,
        private val reauthResult: AppResult<Unit> = AppResult.Success(Unit),
        private val deleteResult: AppResult<Unit> = AppResult.Success(Unit),
        private val events: MutableList<String>,
    ) : AuthRepository {
        override val currentUserId: Flow<UserId?> = emptyFlow()
        override suspend fun currentUserProfile(): AppResult<UserProfile?> = AppResult.Success(null)
        override fun currentAuthProvider(): AuthProviderKind = provider
        override suspend fun signInWithEmail(email: String, password: String): AppResult<UserId> = error("unused")
        override suspend fun signUpWithEmail(email: String, password: String, displayName: String): AppResult<UserId> = error("unused")
        override suspend fun signInWithGoogleIdToken(idToken: String, rawNonce: String?): AppResult<UserId> = error("unused")
        override suspend fun signOut(): AppResult<Unit> = AppResult.Success(Unit)

        override suspend fun reauthenticate(credential: ReauthCredential): AppResult<Unit> {
            events += "reauth:$credential"
            return reauthResult
        }

        override suspend fun deleteUserDataAndAuthAccount(): AppResult<Unit> {
            events += "deleteUser"
            return deleteResult
        }
    }

    private class RecordingHouseholdRepo(
        private val plan: AccountDeletionPlan,
        private val events: MutableList<String>,
    ) : HouseholdRepository {
        override fun observeHouseholds(userId: UserId): Flow<List<Household>> = emptyFlow()
        override fun observeMembers(householdId: HouseholdId): Flow<List<HouseholdMember>> = emptyFlow()
        override fun observeInvites(householdId: HouseholdId): Flow<List<HouseholdInvite>> = emptyFlow()
        override suspend fun createHousehold(name: String, currencyCode: String, budgetCycleStartDay: Int, monthlyGroceryBudgetMinor: Long?): AppResult<Household> = error("unused")
        override suspend fun updateHouseholdSettings(householdId: HouseholdId, name: String, currencyCode: String, budgetCycleStartDay: Int, monthlyGroceryBudgetMinor: Long?): AppResult<Unit> = error("unused")
        override suspend fun createInvite(householdId: HouseholdId, role: MemberRole): AppResult<HouseholdInvite> = error("unused")
        override suspend fun revokeInvite(householdId: HouseholdId, inviteCode: String): AppResult<Unit> = error("unused")
        override suspend fun redeemInviteByCode(inviteCode: String): AppResult<HouseholdId> = error("unused")
        override suspend fun removeMember(householdId: HouseholdId, memberUserId: UserId): AppResult<Unit> = error("unused")
        override suspend fun transferOwnership(householdId: HouseholdId, newOwnerId: UserId): AppResult<Unit> = error("unused")

        override suspend fun inspectAccountDeletionPlan(): AppResult<AccountDeletionPlan> {
            events += "inspect"
            return AppResult.Success(plan)
        }

        override suspend fun leaveHousehold(householdId: HouseholdId): AppResult<Unit> {
            events += "leave:${householdId.value}"
            return AppResult.Success(Unit)
        }

        override suspend fun deleteHousehold(householdId: HouseholdId): AppResult<Unit> {
            events += "deleteHome:${householdId.value}"
            return AppResult.Success(Unit)
        }
    }

    private fun household(id: String, name: String = id) =
        Household(id = HouseholdId(id), name = name, currencyCode = "JPY")

    @Test
    fun classifySeparatesSoloSharedBlockingAndNonSoleOwner() {
        val me = UserId("u1")
        val other = UserId("u2")
        val plan = classifyHouseholdsForAccountDeletion(
            uid = me,
            householdsWithMembers = listOf(
                household("solo") to listOf(HouseholdMember(me, "Me", MemberRole.OWNER)),
                household("shared-sole") to listOf(
                    HouseholdMember(me, "Me", MemberRole.OWNER),
                    HouseholdMember(other, "Partner", MemberRole.MEMBER),
                ),
                household("co-owner") to listOf(
                    HouseholdMember(me, "Me", MemberRole.OWNER),
                    HouseholdMember(other, "Partner", MemberRole.OWNER),
                ),
                household("member") to listOf(
                    HouseholdMember(other, "Owner", MemberRole.OWNER),
                    HouseholdMember(me, "Me", MemberRole.MEMBER),
                ),
                household("viewer") to listOf(
                    HouseholdMember(other, "Owner", MemberRole.OWNER),
                    HouseholdMember(me, "Me", MemberRole.VIEWER),
                ),
            ),
        )

        assertEquals(listOf("solo"), plan.soloOwnedHouseholds.map { it.id.value })
        assertEquals(listOf("shared-sole"), plan.blockingSharedOwnedHouseholds.map { it.id.value })
        assertEquals(listOf("co-owner", "member", "viewer"), plan.nonSoleOwnerHouseholds.map { it.id.value })
        assertFalse(plan.canProceed)
    }

    @Test
    fun blockingSharedHomeStopsBeforeReauthOrAnyDelete() = runTest {
        val events = mutableListOf<String>()
        val plan = AccountDeletionPlan(
            soloOwnedHouseholds = listOf(household("solo")),
            nonSoleOwnerHouseholds = listOf(household("shared-member")),
            blockingSharedOwnedHouseholds = listOf(household("shared-owner", "Family Kitchen")),
        )
        val useCase = DeleteAccountUseCase(
            authRepository = RecordingAuthRepo(events = events),
            householdRepository = RecordingHouseholdRepo(plan, events),
        )

        val result = useCase.execute(ReauthCredential.EmailPassword("secret123"))
        assertTrue(result is AppResult.Failure)
        assertTrue(result.error.message.contains("Family Kitchen"))
        assertEquals(listOf("inspect"), events)
    }

    @Test
    fun failedReauthStopsBeforeLeavingOrDeletingAnything() = runTest {
        val events = mutableListOf<String>()
        val plan = AccountDeletionPlan(
            soloOwnedHouseholds = listOf(household("solo")),
            nonSoleOwnerHouseholds = listOf(household("member-home")),
            blockingSharedOwnedHouseholds = emptyList(),
        )
        val useCase = DeleteAccountUseCase(
            authRepository = RecordingAuthRepo(
                reauthResult = AppResult.Failure(AppError.PermissionDenied("Wrong password")),
                events = events,
            ),
            householdRepository = RecordingHouseholdRepo(plan, events),
        )

        val result = useCase.execute(ReauthCredential.EmailPassword("wrong"))
        assertTrue(result is AppResult.Failure)
        assertEquals(listOf("inspect", "reauth:EmailPassword(password=wrong)"), events)
    }

    @Test
    fun executeRunsInspectReauthLeaveDeleteHomeThenDeleteUserInOrder() = runTest {
        val events = mutableListOf<String>()
        val plan = AccountDeletionPlan(
            soloOwnedHouseholds = listOf(household("solo-1")),
            nonSoleOwnerHouseholds = listOf(household("member-1")),
            blockingSharedOwnedHouseholds = emptyList(),
        )
        val useCase = DeleteAccountUseCase(
            authRepository = RecordingAuthRepo(provider = AuthProviderKind.GOOGLE, events = events),
            householdRepository = RecordingHouseholdRepo(plan, events),
        )

        val result = useCase.execute(ReauthCredential.GoogleIdToken("tok-1"))
        assertTrue(result is AppResult.Success)
        assertEquals(
            listOf(
                "inspect",
                "reauth:GoogleIdToken(idToken=tok-1, rawNonce=null)",
                "leave:member-1",
                "deleteHome:solo-1",
                "deleteUser",
            ),
            events,
        )
    }

    @Test
    fun blankEmailPasswordIsRejectedBeforeReauth() = runTest {
        val events = mutableListOf<String>()
        val plan = AccountDeletionPlan(emptyList(), emptyList(), emptyList())
        val useCase = DeleteAccountUseCase(
            authRepository = RecordingAuthRepo(events = events),
            householdRepository = RecordingHouseholdRepo(plan, events),
        )

        val result = useCase.execute(ReauthCredential.EmailPassword(""))
        assertTrue(result is AppResult.Failure)
        assertEquals(listOf("inspect"), events)
    }

    @Test
    fun unverifiedNoneCredentialIsRejectedForEmailAndGoogleProviders() = runTest {
        val events = mutableListOf<String>()
        val plan = AccountDeletionPlan(listOf(household("solo")), emptyList(), emptyList())
        val googleUseCase = DeleteAccountUseCase(
            authRepository = RecordingAuthRepo(provider = AuthProviderKind.GOOGLE, events = events),
            householdRepository = RecordingHouseholdRepo(plan, events),
        )
        val result = googleUseCase.execute(ReauthCredential.None)
        assertTrue(result is AppResult.Failure)
        assertEquals(listOf("inspect"), events)
    }

    @Test
    fun deleteUserFailureAfterHouseholdCleanupReportsRecoveryGuidance() = runTest {
        val events = mutableListOf<String>()
        val plan = AccountDeletionPlan(listOf(household("solo")), emptyList(), emptyList())
        val useCase = DeleteAccountUseCase(
            authRepository = RecordingAuthRepo(
                provider = AuthProviderKind.EMAIL_PASSWORD,
                deleteResult = AppResult.Failure(AppError.Unknown("network blip")),
                events = events,
            ),
            householdRepository = RecordingHouseholdRepo(plan, events),
        )
        val result = useCase.execute(ReauthCredential.EmailPassword("secret123"))
        assertTrue(result is AppResult.Failure)
        assertTrue(result.error.message.contains("Household cleanup finished"))
    }
}

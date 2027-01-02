package id.aktiadi.semi.feature.household

import id.aktiadi.semi.core.domain.AccountDeletionPlan
import id.aktiadi.semi.core.domain.AnalyticsTracker
import id.aktiadi.semi.core.domain.AppError
import id.aktiadi.semi.core.domain.AppResult
import id.aktiadi.semi.core.domain.AuthProviderKind
import id.aktiadi.semi.core.domain.AuthRepository
import id.aktiadi.semi.core.domain.DeleteAccountUseCase
import id.aktiadi.semi.core.domain.ErrorReporter
import id.aktiadi.semi.core.domain.HouseholdRepository
import id.aktiadi.semi.core.domain.InMemorySessionManager
import id.aktiadi.semi.core.domain.InventoryRepository
import id.aktiadi.semi.core.domain.NoOpInventoryRepository
import id.aktiadi.semi.core.domain.NoOpPreparedMealRepository
import id.aktiadi.semi.core.domain.NoOpPurchaseRepository
import id.aktiadi.semi.core.domain.NoOpRecipeRepository
import id.aktiadi.semi.core.domain.PreparedMealRepository
import id.aktiadi.semi.core.domain.PurchaseRepository
import id.aktiadi.semi.core.domain.ReauthCredential
import id.aktiadi.semi.core.domain.RecipeRepository
import id.aktiadi.semi.core.domain.SessionManager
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
import kotlinx.coroutines.launch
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
        var lastPasswordResetEmail: String? = null
        var passwordResetResult: AppResult<Unit> = AppResult.Success(Unit)
        var authProvider: AuthProviderKind = AuthProviderKind.EMAIL_PASSWORD
        var reauthResult: AppResult<Unit> = AppResult.Success(Unit)
        var lastReauthCredential: ReauthCredential? = null
        var deletedAccount: Boolean = false
        private val uidFlow = MutableStateFlow<UserId?>(null)

        override val currentUserId: Flow<UserId?> = uidFlow
        override suspend fun currentUserProfile(): AppResult<UserProfile?> = AppResult.Success(null)
        override fun currentAuthProvider(): AuthProviderKind = authProvider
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
        override suspend fun sendPasswordResetEmail(email: String): AppResult<Unit> {
            lastPasswordResetEmail = email
            return passwordResetResult
        }
        override suspend fun reauthenticate(credential: ReauthCredential): AppResult<Unit> {
            lastReauthCredential = credential
            return reauthResult
        }
        override suspend fun deleteUserDataAndAuthAccount(): AppResult<Unit> {
            deletedAccount = true
            uidFlow.value = null
            return AppResult.Success(Unit)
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
        var lastRemovedMemberId: UserId? = null
        var lastTransferredOwnerId: UserId? = null
        var leftHouseholdId: HouseholdId? = null
        var deletionPlan: AccountDeletionPlan = AccountDeletionPlan(emptyList(), emptyList(), emptyList())

        override suspend fun inspectAccountDeletionPlan(): AppResult<AccountDeletionPlan> =
            AppResult.Success(deletionPlan)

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

        override suspend fun removeMember(householdId: HouseholdId, memberUserId: UserId): AppResult<Unit> {
            lastRemovedMemberId = memberUserId
            return AppResult.Success(Unit)
        }
        override suspend fun leaveHousehold(householdId: HouseholdId): AppResult<Unit> {
            leftHouseholdId = householdId
            return AppResult.Success(Unit)
        }
        override suspend fun transferOwnership(householdId: HouseholdId, newOwnerId: UserId): AppResult<Unit> {
            lastTransferredOwnerId = newOwnerId
            membersFlow.value = membersFlow.value.map {
                when (it.userId) {
                    newOwnerId -> it.copy(role = MemberRole.OWNER)
                    UserId("u1") -> it.copy(role = MemberRole.MEMBER)
                    else -> it
                }
            }
            return AppResult.Success(Unit)
        }
        override suspend fun deleteHousehold(householdId: HouseholdId): AppResult<Unit> = AppResult.Success(Unit)
    }

    private class FakeAnalyticsTracker : AnalyticsTracker {
        val events = mutableListOf<Pair<String, Map<String, Any>>>()
        val screens = mutableListOf<String>()
        var lastUserId: String? = null

        override fun logEvent(name: String, params: Map<String, Any>) {
            events.add(name to params)
        }

        override fun logScreenView(screenName: String) {
            screens.add(screenName)
        }

        override fun setUserId(userId: String?) {
            this.lastUserId = userId
        }

        override fun setUserProperty(name: String, value: String?) = Unit
    }

    private class FakeErrorReporter : ErrorReporter {
        val nonFatals = mutableListOf<Pair<Throwable, Map<String, String>>>()
        var lastUserId: String? = null
        val customKeys = mutableMapOf<String, String>()

        override fun setUserId(userId: String?) {
            this.lastUserId = userId
        }

        override fun setCustomKey(key: String, value: String) {
            customKeys[key] = value
        }

        override fun log(message: String) = Unit

        override fun recordNonFatal(throwable: Throwable, context: Map<String, String>) {
            nonFatals.add(throwable to context)
        }
    }

    @Test
    fun authViewModelValidatesAndSubmitsEmailAndGoogle() = runTest(testDispatcher) {
        val repo = FakeAuthRepo()
        val analytics = FakeAnalyticsTracker()
        val errors = FakeErrorReporter()
        val vm = AuthViewModel(repo, analytics, errors)

        vm.onIntent(AuthIntent.Submit)
        assertNotNull(vm.state.value.errorMessage)

        vm.onIntent(AuthIntent.EmailChanged("chef@example.com"))
        vm.onIntent(AuthIntent.PasswordChanged("password123"))
        vm.onIntent(AuthIntent.Submit)
        advanceUntilIdle()
        assertEquals("chef@example.com", repo.lastSignInEmail)
        assertEquals(null, vm.state.value.errorMessage)
        assertEquals("auth_sign_in" to mapOf<String, Any>("method" to "email"), analytics.events.last())

        vm.onIntent(AuthIntent.GoogleTokenReceived(AppResult.Success("tok-123")))
        advanceUntilIdle()
        assertEquals("tok-123", repo.lastGoogleToken)
        assertEquals("auth_sign_in" to mapOf<String, Any>("method" to "google"), analytics.events.last())
        assertTrue(analytics.events.none { (_, params) -> params.values.any { it.toString().contains("chef@example.com") } })
    }

    @Test
    fun onboardingViewModelCreatesHomeAndJoinsByCode() = runTest(testDispatcher) {
        val auth = FakeAuthRepo()
        val households = FakeHouseholdRepo()
        val session = InMemorySessionManager(initialUserId = UserId("u1"))
        val analytics = FakeAnalyticsTracker()
        val vm = OnboardingViewModel(auth, households, session, DeleteAccountUseCase(auth, households), analytics)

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
        assertTrue(analytics.events.any { it.first == "household_created" })
        assertTrue(analytics.events.none { (_, params) -> params.values.any { it.toString().contains("Our Kitchen") } })

        vm.onIntent(OnboardingIntent.PrefillInvite("k7p9m2"))
        // Repeated prefill (e.g. rotation) must not override user switching back to CREATE.
        vm.onIntent(OnboardingIntent.ModeChanged(OnboardingMode.CREATE))
        vm.onIntent(OnboardingIntent.PrefillInvite("K7P9M2"))
        assertEquals(OnboardingMode.CREATE, vm.state.value.mode)
        vm.onIntent(OnboardingIntent.JoinHome)
        advanceUntilIdle()
        assertEquals("K7P9M2", households.lastRedeemedCode)
        assertEquals(HouseholdId("h-joined"), session.activeHouseholdId.value)
        assertTrue(analytics.events.any { it.first == "household_joined" })
        assertTrue(analytics.events.none { (_, params) -> params.values.any { it.toString().contains("K7P9M2") } })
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

        val analytics = FakeAnalyticsTracker()
        val vm = ManageHomeViewModel(auth, households, session, DeleteAccountUseCase(auth, households), analytics)
        advanceUntilIdle()
        assertTrue(vm.state.value.isSoleOwner)

        vm.onIntent(ManageHomeIntent.LeaveHome)
        assertNotNull(vm.state.value.errorMessage)

        vm.onIntent(ManageHomeIntent.InviteRoleChanged(MemberRole.VIEWER))
        vm.onIntent(ManageHomeIntent.CreateInvite)
        advanceUntilIdle()
        assertEquals(MemberRole.VIEWER, households.lastInviteRole)
        assertEquals(1, vm.state.value.invites.size)
        assertEquals("invite_created" to mapOf<String, Any>("role" to "VIEWER"), analytics.events.last())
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

        val vm = ManageHomeViewModel(auth, households, session, DeleteAccountUseCase(auth, households))
        advanceUntilIdle()
        assertEquals(0, households.observeInvitesCallCount)
        assertEquals(MemberRole.MEMBER, vm.state.value.currentRole)
        assertTrue(vm.state.value.invites.isEmpty())
    }

    @Test
    fun authViewModelLogsStableErrorTypeAndReportsUnexpectedNonFatals() = runTest(testDispatcher) {
        val repo = FakeAuthRepo().apply { shouldFail = true }
        val analytics = FakeAnalyticsTracker()
        val errors = FakeErrorReporter()
        val vm = AuthViewModel(repo, analytics, errors)

        vm.onIntent(AuthIntent.EmailChanged("chef@example.com"))
        vm.onIntent(AuthIntent.PasswordChanged("password123"))
        vm.onIntent(AuthIntent.Submit)
        advanceUntilIdle()
        assertEquals(
            "auth_error" to mapOf<String, Any>("method" to "email", "error_type" to "permission_denied"),
            analytics.events.last(),
        )
        assertTrue(errors.nonFatals.isEmpty())

        val boom = IllegalStateException("play services boom")
        vm.onIntent(AuthIntent.GoogleTokenReceived(AppResult.Failure(AppError.Unknown("Google failed", boom))))
        assertEquals(
            "auth_error" to mapOf<String, Any>("method" to "google", "error_type" to "unknown"),
            analytics.events.last(),
        )
        assertEquals(1, errors.nonFatals.size)
        assertEquals(boom, errors.nonFatals.first().first)
        assertEquals("auth_google_credential", errors.nonFatals.first().second["operation"])
    }

    @Test
    fun homeAndManageHomeLogPrivacySafeEvents() = runTest(testDispatcher) {
        val auth = FakeAuthRepo()
        val households = FakeHouseholdRepo()
        val session = InMemorySessionManager(initialUserId = UserId("u1"), initialHouseholdId = HouseholdId("h1"))
        val analytics = FakeAnalyticsTracker()
        val errors = FakeErrorReporter()
        households.householdsFlow.value = listOf(Household(HouseholdId("h1"), "Secret Home", "IDR", memberIds = listOf("u1")))
        households.membersFlow.value = listOf(HouseholdMember(UserId("u1"), "Owner", MemberRole.OWNER))

        val homeVm = HomeViewModel(session, households, analytics, errors)
        advanceUntilIdle()
        homeVm.onIntent(HomeIntent.SwitchHousehold(HouseholdId("h2")))
        homeVm.onIntent(HomeIntent.CreateHousehold("Beach House", "USD"))
        advanceUntilIdle()
        homeVm.onIntent(HomeIntent.JoinByCode("K7P9M2"))
        advanceUntilIdle()

        assertTrue(analytics.events.any { it.first == "household_switched" })
        assertTrue(analytics.events.any { it.first == "household_created" && it.second["source"] == "home" })
        assertTrue(analytics.events.any { it.first == "household_joined" && it.second["source"] == "home" })

        session.setActiveHousehold(HouseholdId("h1"))
        val manageVm = ManageHomeViewModel(auth, households, session, DeleteAccountUseCase(auth, households), analytics, errors)
        advanceUntilIdle()
        manageVm.onIntent(ManageHomeIntent.DeleteHome)
        advanceUntilIdle()
        manageVm.onIntent(ManageHomeIntent.SignOut)
        advanceUntilIdle()
        assertTrue(analytics.events.any { it.first == "household_deleted" })
        assertTrue(analytics.events.any { it.first == "auth_sign_out" && it.second["source"] == "manage_home" })
        assertTrue(analytics.events.none { (_, params) ->
            params.values.any { v ->
                val s = v.toString()
                s.contains("Secret Home") || s.contains("Beach House") || s.contains("K7P9M2")
            }
        })
    }

    @Test
    fun homeViewModelComputesLiveExpiringSoonCount() = runTest(testDispatcher) {
        val households = FakeHouseholdRepo()
        val session = InMemorySessionManager(initialUserId = UserId("u1"), initialHouseholdId = HouseholdId("h1"))
        households.householdsFlow.value = listOf(Household(HouseholdId("h1"), "Kitchen", "JPY", memberIds = listOf("u1")))
        val today = id.aktiadi.semi.core.model.todayLocalDate()
        val invFlow = MutableStateFlow(
            listOf(
                id.aktiadi.semi.core.model.Ingredient(
                    id = id.aktiadi.semi.core.model.IngredientId("i1"),
                    name = "Milk",
                    defaultZone = id.aktiadi.semi.core.model.StorageZone.FRIDGE,
                    trackingMode = id.aktiadi.semi.core.model.TrackingMode.EXACT,
                    baseUnit = id.aktiadi.semi.core.model.UnitType.MILLILITER,
                    nearestExpiry = today,
                ),
                id.aktiadi.semi.core.model.Ingredient(
                    id = id.aktiadi.semi.core.model.IngredientId("i2"),
                    name = "Rice",
                    defaultZone = id.aktiadi.semi.core.model.StorageZone.PANTRY,
                    trackingMode = id.aktiadi.semi.core.model.TrackingMode.EXACT,
                    baseUnit = id.aktiadi.semi.core.model.UnitType.GRAM,
                    nearestExpiry = kotlinx.datetime.LocalDate(today.year + 1, 6, 1),
                ),
            ),
        )
        val fakeInv = object : id.aktiadi.semi.core.domain.InventoryRepository by id.aktiadi.semi.core.domain.NoOpInventoryRepository {
            override fun observeIngredients(householdId: HouseholdId): Flow<List<id.aktiadi.semi.core.model.Ingredient>> = invFlow
        }
        val vm = HomeViewModel(session, households, inventoryRepository = fakeInv)
        advanceUntilIdle()
        assertEquals(1, vm.state.value.expiringSoonCount)
    }

    @Test
    fun homeViewModelComputesLiveCycleSpendAndRecentPurchases() = runTest(testDispatcher) {
        val households = FakeHouseholdRepo()
        val session = InMemorySessionManager(initialUserId = UserId("u1"), initialHouseholdId = HouseholdId("h1"))
        households.householdsFlow.value = listOf(
            Household(HouseholdId("h1"), "Kitchen", "JPY", monthlyGroceryBudgetMinor = 90_000L, budgetCycleStartDay = 25, memberIds = listOf("u1")),
        )
        households.membersFlow.value = listOf(HouseholdMember(UserId("u1"), "Owner", MemberRole.OWNER))
        val today = kotlinx.datetime.LocalDate(2026, 12, 26)
        val inCycleMillis = kotlinx.datetime.LocalDate(2026, 12, 25)
            .let { d -> (d.toEpochDays() * 86_400_000L) + 43_200_000L }
        val prevCycleMillis = kotlinx.datetime.LocalDate(2026, 11, 24)
            .let { d -> (d.toEpochDays() * 86_400_000L) + 43_200_000L }
        val purchasesFlow = MutableStateFlow(
            listOf(
                id.aktiadi.semi.core.model.Purchase(id.aktiadi.semi.core.model.PurchaseId("p1"), storeName = "Gyomu", purchasedAtEpochMillis = inCycleMillis, totalMinor = 3_200L, currencyCode = "JPY"),
                id.aktiadi.semi.core.model.Purchase(id.aktiadi.semi.core.model.PurchaseId("p2"), storeName = "Old", purchasedAtEpochMillis = prevCycleMillis, totalMinor = 9_999L, currencyCode = "JPY"),
            ),
        )
        val fakePurchases = object : id.aktiadi.semi.core.domain.PurchaseRepository by id.aktiadi.semi.core.domain.NoOpPurchaseRepository {
            override fun observePurchases(householdId: HouseholdId): Flow<List<id.aktiadi.semi.core.model.Purchase>> = purchasesFlow
        }
        val vm = HomeViewModel(session, households, purchaseRepository = fakePurchases, todayProvider = { today })
        advanceUntilIdle()
        assertEquals(3_200L, vm.state.value.monthlySpent.amountMinor)
        assertEquals(2, vm.state.value.recentPurchases.size)
        assertTrue(vm.state.value.canEdit)
    }

    @Test
    fun householdModuleResolvesAllViewModelsViaKoin() = runTest(testDispatcher) {
        val koinApp = org.koin.dsl.koinApplication {
            modules(
                org.koin.dsl.module {
                    single<AuthRepository> { FakeAuthRepo() }
                    single<HouseholdRepository> { FakeHouseholdRepo() }
                    single<SessionManager> { InMemorySessionManager(UserId("u1"), HouseholdId("h1")) }
                    factory { DeleteAccountUseCase(get(), get()) }
                    single<InventoryRepository> { NoOpInventoryRepository }
                    single<PurchaseRepository> { NoOpPurchaseRepository }
                    single<PreparedMealRepository> { NoOpPreparedMealRepository }
                    single<RecipeRepository> { NoOpRecipeRepository }
                    single<AnalyticsTracker> { FakeAnalyticsTracker() }
                    single<ErrorReporter> { FakeErrorReporter() }
                },
                householdModule,
            )
        }
        try {
            assertNotNull(koinApp.koin.get<AuthViewModel>())
            assertNotNull(koinApp.koin.get<OnboardingViewModel>())
            assertNotNull(koinApp.koin.get<HomeViewModel>())
            assertNotNull(koinApp.koin.get<ManageHomeViewModel>())
        } finally {
            koinApp.close()
        }
    }

    @Test
    fun homeViewModelSurfacesLeftoversAndMarksEatenOrDiscarded() = runTest(testDispatcher) {
        val households = FakeHouseholdRepo()
        val session = InMemorySessionManager(initialUserId = UserId("u1"), initialHouseholdId = HouseholdId("h1"))
        households.householdsFlow.value = listOf(Household(HouseholdId("h1"), "Kitchen", "JPY", memberIds = listOf("u1")))
        households.membersFlow.value = listOf(HouseholdMember(UserId("u1"), "Owner", MemberRole.OWNER))
        var eatenId: id.aktiadi.semi.core.model.PreparedMealId? = null
        var discardedId: id.aktiadi.semi.core.model.PreparedMealId? = null
        val meal = id.aktiadi.semi.core.model.PreparedMeal(
            id = id.aktiadi.semi.core.model.PreparedMealId("pm-1"),
            title = "Fried Rice",
            servingsInitial = 2,
            servingsRemaining = 2,
            zone = id.aktiadi.semi.core.model.StorageZone.FRIDGE,
            foodCategory = id.aktiadi.semi.core.model.FoodCategory.RICE_PASTA,
            cookedAtEpochMillis = 1_700_000_000_000L,
            recommendedEatBy = kotlinx.datetime.LocalDate(2026, 12, 27),
        )
        val fakeMeals = object : PreparedMealRepository by NoOpPreparedMealRepository {
            override fun observeAvailableMeals(householdId: HouseholdId) = MutableStateFlow(listOf(meal))
            override suspend fun markEaten(householdId: HouseholdId, mealId: id.aktiadi.semi.core.model.PreparedMealId, servings: Int): AppResult<Unit> {
                eatenId = mealId
                return AppResult.Success(Unit)
            }
            override suspend fun discard(householdId: HouseholdId, mealId: id.aktiadi.semi.core.model.PreparedMealId): AppResult<Unit> {
                discardedId = mealId
                return AppResult.Success(Unit)
            }
        }
        val vm = HomeViewModel(session, households, preparedMealRepository = fakeMeals)
        advanceUntilIdle()
        assertEquals(1, vm.state.value.leftoverCount)
        vm.onIntent(HomeIntent.EatOneLeftover(meal.id))
        advanceUntilIdle()
        assertEquals(meal.id, eatenId)
        vm.onIntent(HomeIntent.DiscardLeftover(meal.id))
        advanceUntilIdle()
        assertEquals(meal.id, discardedId)
    }

    @Test
    fun manageHomeAndHomeViewModelsCoverSettingsInvitesMembersAndValidation() = runTest(testDispatcher) {
        val auth = FakeAuthRepo()
        val households = FakeHouseholdRepo()
        val session = InMemorySessionManager(initialUserId = UserId("u1"), initialHouseholdId = HouseholdId("h1"))
        val analytics = FakeAnalyticsTracker()
        val errors = FakeErrorReporter()
        households.householdsFlow.value = listOf(
            Household(HouseholdId("h1"), "Kitchen", "JPY", monthlyGroceryBudgetMinor = 50_000L, budgetCycleStartDay = 1, memberIds = listOf("u1", "u2")),
        )
        households.membersFlow.value = listOf(
            HouseholdMember(UserId("u1"), "Owner", MemberRole.OWNER),
            HouseholdMember(UserId("u2"), "Partner", MemberRole.MEMBER),
        )

        val manageVm = ManageHomeViewModel(auth, households, session, DeleteAccountUseCase(auth, households), analytics, errors)
        advanceUntilIdle()

        // Invalid settings: blank name, bad cycle day
        manageVm.onIntent(ManageHomeIntent.NameChanged(""))
        manageVm.onIntent(ManageHomeIntent.SaveSettings)
        assertNotNull(manageVm.state.value.errorMessage)

        manageVm.onIntent(ManageHomeIntent.NameChanged("Updated Kitchen")) // clears errorMessage
        assertEquals(null, manageVm.state.value.errorMessage)
        manageVm.onIntent(ManageHomeIntent.CycleDayChanged("99"))
        manageVm.onIntent(ManageHomeIntent.SaveSettings)
        assertNotNull(manageVm.state.value.errorMessage)

        manageVm.onIntent(ManageHomeIntent.CycleDayChanged("25")) // clears errorMessage
        assertEquals(null, manageVm.state.value.errorMessage)
        manageVm.onIntent(ManageHomeIntent.CurrencyChanged("USD"))
        manageVm.onIntent(ManageHomeIntent.MonthlyBudgetChanged("600"))
        manageVm.onIntent(ManageHomeIntent.SaveSettings)
        advanceUntilIdle()
        assertEquals("Settings saved.", manageVm.state.value.message)

        // Invites & member actions
        manageVm.onIntent(ManageHomeIntent.InviteRoleChanged(MemberRole.VIEWER))
        manageVm.onIntent(ManageHomeIntent.CreateInvite)
        advanceUntilIdle()
        assertEquals(MemberRole.VIEWER, households.lastInviteRole)

        manageVm.onIntent(ManageHomeIntent.RevokeInvite("K7P9M2"))
        advanceUntilIdle()
        assertTrue(households.invitesFlow.value.isEmpty())

        manageVm.onIntent(ManageHomeIntent.RemoveMember(UserId("u2")))
        advanceUntilIdle()
        assertEquals(UserId("u2"), households.lastRemovedMemberId)
        manageVm.onIntent(ManageHomeIntent.TransferOwnership(UserId("u2")))
        advanceUntilIdle()
        assertEquals(UserId("u2"), households.lastTransferredOwnerId)
        manageVm.onIntent(ManageHomeIntent.LeaveHome)
        advanceUntilIdle()
        assertEquals(HouseholdId("h1"), households.leftHouseholdId)

        // HomeViewModel validation errors
        val homeVm = HomeViewModel(session, households, analytics, errors)
        advanceUntilIdle()
        homeVm.onIntent(HomeIntent.CreateHousehold("", "JPY"))
        assertNotNull(homeVm.state.value.errorMessage)
        homeVm.onIntent(HomeIntent.ClearError)
        assertEquals(null, homeVm.state.value.errorMessage)
        homeVm.onIntent(HomeIntent.JoinByCode("1"))
        assertNotNull(homeVm.state.value.errorMessage)
        homeVm.onIntent(HomeIntent.Refresh)
        assertEquals("Kitchen", homeVm.state.value.householdName)
    }

    @Test
    fun manageHomeAndOnboardingHandleDeleteAccountFlows() = runTest(testDispatcher) {
        val auth = FakeAuthRepo()
        val households = FakeHouseholdRepo()
        val session = InMemorySessionManager(initialUserId = UserId("u1"), initialHouseholdId = HouseholdId("h1"))
        val analytics = FakeAnalyticsTracker()
        val sharedHome = Household(HouseholdId("h-shared"), "Family Home", "JPY", memberIds = listOf("u1", "u2"))

        // Blocked shared sole-owner home prevents deletion
        households.deletionPlan = AccountDeletionPlan(
            soloOwnedHouseholds = emptyList(),
            nonSoleOwnerHouseholds = emptyList(),
            blockingSharedOwnedHouseholds = listOf(sharedHome),
        )
        val manageVm = ManageHomeViewModel(auth, households, session, DeleteAccountUseCase(auth, households), analytics)
        manageVm.onIntent(ManageHomeIntent.RequestDeleteAccount)
        advanceUntilIdle()
        assertEquals(false, manageVm.state.value.deleteAccount.plan?.canProceed)
        manageVm.onIntent(ManageHomeIntent.DismissDeleteAccount)
        assertEquals(false, manageVm.state.value.deleteAccount.isVisible)

        // Onboarding 0-home Email/Password user: blank password rejected, valid password deletes account
        households.deletionPlan = AccountDeletionPlan(emptyList(), emptyList(), emptyList())
        val onboardingVm = OnboardingViewModel(auth, households, session, DeleteAccountUseCase(auth, households), analytics)
        onboardingVm.onIntent(OnboardingIntent.RequestDeleteAccount)
        advanceUntilIdle()
        assertEquals(true, onboardingVm.state.value.deleteAccount.plan?.canProceed)
        onboardingVm.onIntent(OnboardingIntent.ConfirmDeleteAccount)
        advanceUntilIdle()
        assertNotNull(onboardingVm.state.value.deleteAccount.errorMessage)
        assertEquals(false, auth.deletedAccount)

        onboardingVm.onIntent(OnboardingIntent.DeleteAccountPasswordChanged("secret123"))
        onboardingVm.onIntent(OnboardingIntent.ConfirmDeleteAccount)
        advanceUntilIdle()
        assertTrue(auth.deletedAccount)
        assertEquals(null, session.activeHouseholdId.value)
        assertTrue(analytics.events.any { it.first == "account_deleted" && it.second["source"] == "onboarding" })
    }

    @Test
    fun homeViewModelTracksFtueChecklistCompletionFlags() = runTest(testDispatcher) {
        val households = FakeHouseholdRepo()
        val session = InMemorySessionManager(initialUserId = UserId("u1"), initialHouseholdId = HouseholdId("h1"))
        households.householdsFlow.value = listOf(
            Household(HouseholdId("h1"), "Kitchen", "JPY", memberIds = listOf("u1", "u2")),
        )
        val fakeRecipes = object : RecipeRepository by NoOpRecipeRepository {
            override fun observeRecipes(householdId: HouseholdId) = MutableStateFlow(
                listOf(
                    id.aktiadi.semi.core.model.Recipe(
                        id = id.aktiadi.semi.core.model.RecipeId("r1"),
                        title = "Omelette",
                        servings = 1,
                    ),
                ),
            )
        }
        val fakeInventory = object : InventoryRepository by NoOpInventoryRepository {
            override fun observeIngredients(householdId: HouseholdId) = MutableStateFlow(
                listOf(
                    id.aktiadi.semi.core.model.Ingredient(
                        id = id.aktiadi.semi.core.model.IngredientId("i1"),
                        name = "Eggs",
                        baseUnit = id.aktiadi.semi.core.model.UnitType.PIECE,
                        trackingMode = id.aktiadi.semi.core.model.TrackingMode.EXACT,
                        defaultZone = id.aktiadi.semi.core.model.StorageZone.FRIDGE,
                    ),
                ),
            )
        }

        val vm = HomeViewModel(
            sessionManager = session,
            householdRepository = households,
            inventoryRepository = fakeInventory,
            recipeRepository = fakeRecipes,
        )
        advanceUntilIdle()

        assertTrue(vm.state.value.hasStockedKitchen)
        assertTrue(vm.state.value.hasSavedRecipe)
        assertTrue(vm.state.value.hasMultipleMembers)
    }

    @Test
    fun manageHomeThemeModeChangedUpdatesControllerAndLogsZeroPii() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val auth = FakeAuthRepo()
        val households = FakeHouseholdRepo()
        val analytics = FakeAnalyticsTracker()
        val vm = ManageHomeViewModel(
            authRepository = auth,
            householdRepository = households,
            sessionManager = session,
            deleteAccountUseCase = DeleteAccountUseCase(auth, households),
            analyticsTracker = analytics,
        )
        advanceUntilIdle()

        try {
            vm.onIntent(ManageHomeIntent.ThemeModeChanged(id.aktiadi.semi.core.model.ThemeMode.DARK))
            assertEquals(id.aktiadi.semi.core.model.ThemeMode.DARK, id.aktiadi.semi.core.ui.platform.ThemeController.themeMode.value)
            assertTrue(analytics.events.any { it.first == "theme_mode_changed" && it.second["mode"] == "DARK" })

            val countAfterDark = analytics.events.size
            vm.onIntent(ManageHomeIntent.ThemeModeChanged(id.aktiadi.semi.core.model.ThemeMode.DARK))
            assertEquals(countAfterDark, analytics.events.size)

            vm.onIntent(ManageHomeIntent.ThemeModeChanged(id.aktiadi.semi.core.model.ThemeMode.LIGHT))
            assertEquals(id.aktiadi.semi.core.model.ThemeMode.LIGHT, id.aktiadi.semi.core.ui.platform.ThemeController.themeMode.value)
            assertTrue(analytics.events.any { it.first == "theme_mode_changed" && it.second["mode"] == "LIGHT" })
        } finally {
            vm.onIntent(ManageHomeIntent.ThemeModeChanged(id.aktiadi.semi.core.model.ThemeMode.AUTO))
            assertEquals(id.aktiadi.semi.core.model.ThemeMode.AUTO, id.aktiadi.semi.core.ui.platform.ThemeController.themeMode.value)
        }
    }

    @Test
    fun authPasswordResetValidatesEmailSendsAndHandlesFailure() = runTest(testDispatcher) {
        val auth = FakeAuthRepo()
        val analytics = FakeAnalyticsTracker()
        val vm = AuthViewModel(authRepository = auth, analyticsTracker = analytics)

        vm.onIntent(AuthIntent.EmailChanged("  user@example.com "))
        vm.onIntent(AuthIntent.OpenResetDialog)
        assertEquals("user@example.com", vm.state.value.resetEmail)

        vm.onIntent(AuthIntent.ResetEmailChanged("not-an-email"))
        vm.onIntent(AuthIntent.SubmitPasswordReset)
        advanceUntilIdle()
        assertNotNull(vm.state.value.resetErrorMessage)
        assertEquals(null, auth.lastPasswordResetEmail)

        vm.onIntent(AuthIntent.ResetEmailChanged("user@example.com"))
        vm.onIntent(AuthIntent.SubmitPasswordReset)
        advanceUntilIdle()
        assertEquals("user@example.com", auth.lastPasswordResetEmail)
        assertNotNull(vm.state.value.resetSuccessMessage)
        assertTrue(analytics.events.any { it.first == "auth_password_reset" && it.second["outcome"] == "sent" && "email" !in it.second })

        auth.passwordResetResult = AppResult.Failure(AppError.OfflineRequired("Offline"))
        vm.onIntent(AuthIntent.SubmitPasswordReset)
        advanceUntilIdle()
        assertEquals("Offline", vm.state.value.resetErrorMessage)
        assertTrue(analytics.events.any { it.first == "auth_password_reset" && it.second["outcome"] == "error" })
    }

    @Test
    fun authViewModelEmitsCommitAutofillOnEmailSuccessOnlyAndClearsPassword() = runTest(testDispatcher) {
        val repo = FakeAuthRepo()
        val vm = AuthViewModel(repo, FakeAnalyticsTracker(), FakeErrorReporter())
        val effects = mutableListOf<AuthEffect>()
        val collectJob = launch { vm.effects.collect { effects.add(it) } }

        // Validation failure must not emit CommitAutofill.
        vm.onIntent(AuthIntent.Submit)
        advanceUntilIdle()
        assertTrue(effects.isEmpty())
        assertEquals(false, vm.state.value.isEmailAuthInFlight)

        // Email sign-in success emits CommitAutofill before clearing password.
        vm.onIntent(AuthIntent.EmailChanged("chef@example.com"))
        vm.onIntent(AuthIntent.PasswordChanged("secret123"))
        vm.onIntent(AuthIntent.Submit)
        advanceUntilIdle()
        assertEquals(listOf<AuthEffect>(AuthEffect.CommitAutofill), effects)
        assertEquals("secret123", vm.state.value.password)
        assertEquals(true, vm.state.value.isEmailAuthInFlight)

        vm.onIntent(AuthIntent.ClearSensitiveFields)
        assertEquals("", vm.state.value.password)
        assertEquals(false, vm.state.value.isEmailAuthInFlight)

        // Email sign-up success also emits CommitAutofill.
        vm.onIntent(AuthIntent.ModeChanged(AuthMode.SIGN_UP))
        vm.onIntent(AuthIntent.DisplayNameChanged("Chef"))
        vm.onIntent(AuthIntent.PasswordChanged("newpass123"))
        vm.onIntent(AuthIntent.Submit)
        advanceUntilIdle()
        assertEquals(2, effects.size)
        assertEquals(AuthEffect.CommitAutofill, effects.last())
        assertEquals("newpass123", vm.state.value.password)
        assertEquals(true, vm.state.value.isEmailAuthInFlight)

        vm.onIntent(AuthIntent.ClearSensitiveFields)
        assertEquals("", vm.state.value.password)
        assertEquals(false, vm.state.value.isEmailAuthInFlight)
        collectJob.cancel()
    }

    @Test
    fun feedbackSubmittedLogsZeroPiiAnalyticsOnAuthAndManageHome() = runTest(testDispatcher) {
        val analytics = FakeAnalyticsTracker()
        val authVm = AuthViewModel(FakeAuthRepo(), analytics, FakeErrorReporter())
        authVm.onIntent(AuthIntent.TrackFeedback(channel = "email", category = "bug", hasScreenshot = true))
        assertEquals(
            "feedback_submitted" to mapOf<String, Any>(
                "screen" to "auth",
                "channel" to "email",
                "category" to "bug",
                "has_screenshot" to true,
            ),
            analytics.events.last(),
        )

        val manageVm = ManageHomeViewModel(
            authRepository = FakeAuthRepo(),
            householdRepository = FakeHouseholdRepo(),
            sessionManager = InMemorySessionManager(initialUserId = UserId("u1")),
            deleteAccountUseCase = DeleteAccountUseCase(FakeAuthRepo(), FakeHouseholdRepo()),
            analyticsTracker = analytics,
            errorReporter = FakeErrorReporter(),
        )
        manageVm.onIntent(ManageHomeIntent.TrackFeedback(channel = "github", category = "idea", hasScreenshot = false))
        assertEquals(
            "feedback_submitted" to mapOf<String, Any>(
                "screen" to "manage_home",
                "channel" to "github",
                "category" to "idea",
                "has_screenshot" to false,
            ),
            analytics.events.last(),
        )
    }
}

package id.aktiadi.semi

import id.aktiadi.semi.core.domain.AppError
import id.aktiadi.semi.core.domain.AppResult
import id.aktiadi.semi.core.domain.AuthRepository
import id.aktiadi.semi.core.domain.HouseholdRepository
import id.aktiadi.semi.core.domain.NoOpInventoryRepository
import id.aktiadi.semi.core.domain.NoOpPurchaseRepository
import id.aktiadi.semi.core.domain.NoOpShoppingListRepository
import id.aktiadi.semi.core.domain.NoOpWatchSnapshotStore
import id.aktiadi.semi.core.domain.NoOpWidgetSnapshotStore
import id.aktiadi.semi.core.domain.WatchActionRunner
import id.aktiadi.semi.core.domain.WidgetStockActionRunner
import id.aktiadi.semi.core.model.Household
import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.HouseholdInvite
import id.aktiadi.semi.core.model.HouseholdMember
import id.aktiadi.semi.core.model.MemberRole
import id.aktiadi.semi.core.model.UserId
import id.aktiadi.semi.core.model.UserProfile
import id.aktiadi.semi.core.model.WatchCommand
import id.aktiadi.semi.core.model.WatchCommandType
import id.aktiadi.semi.core.model.WatchSyncCodec
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CompanionActionsTest {

    private class StubAuthRepo : AuthRepository {
        override val currentUserId: Flow<UserId?> = MutableStateFlow(null)
        override suspend fun currentUserProfile(): AppResult<UserProfile?> = AppResult.Success(null)
        override suspend fun signInWithEmail(email: String, password: String) = AppResult.Failure(AppError.Unknown("unused"))
        override suspend fun signUpWithEmail(email: String, password: String, displayName: String) = AppResult.Failure(AppError.Unknown("unused"))
        override suspend fun signInWithGoogleIdToken(idToken: String, rawNonce: String?) = AppResult.Failure(AppError.Unknown("unused"))
        override suspend fun signOut() = AppResult.Success(Unit)
    }

    private class StubHouseholdRepo : HouseholdRepository {
        override fun observeHouseholds(userId: UserId): Flow<List<Household>> = MutableStateFlow(emptyList())
        override fun observeMembers(householdId: HouseholdId): Flow<List<HouseholdMember>> = MutableStateFlow(emptyList())
        override fun observeInvites(householdId: HouseholdId): Flow<List<HouseholdInvite>> = MutableStateFlow(emptyList())
        override suspend fun createHousehold(name: String, currencyCode: String, budgetCycleStartDay: Int, monthlyGroceryBudgetMinor: Long?) =
            AppResult.Failure(AppError.Unknown("unused"))
        override suspend fun updateHouseholdSettings(householdId: HouseholdId, name: String, currencyCode: String, budgetCycleStartDay: Int, monthlyGroceryBudgetMinor: Long?) =
            AppResult.Success(Unit)
        override suspend fun createInvite(householdId: HouseholdId, role: MemberRole) = AppResult.Failure(AppError.Unknown("unused"))
        override suspend fun revokeInvite(householdId: HouseholdId, inviteCode: String) = AppResult.Success(Unit)
        override suspend fun redeemInviteByCode(inviteCode: String) = AppResult.Failure(AppError.Unknown("unused"))
        override suspend fun removeMember(householdId: HouseholdId, memberUserId: UserId) = AppResult.Success(Unit)
        override suspend fun leaveHousehold(householdId: HouseholdId) = AppResult.Success(Unit)
        override suspend fun transferOwnership(householdId: HouseholdId, newOwnerId: UserId) = AppResult.Success(Unit)
        override suspend fun deleteHousehold(householdId: HouseholdId) = AppResult.Success(Unit)
    }

    @Test
    fun watchAndWidgetActionsHandleUninitializedKoinAndInvalidJson() = runTest {
        stopKoin()

        val invalidAck = WatchSyncCodec.decodeAck(WatchSyncActions.handleCommandJson("{not-json", "wear_os"))
        assertFalse(invalidAck?.success ?: true)
        assertEquals("Invalid watch command.", invalidAck?.message)

        val validCmd = WatchSyncCodec.encodeCommand(WatchCommand("req-1", WatchCommandType.REQUEST_REFRESH))
        val uninitWatchAck = WatchSyncCodec.decodeAck(WatchSyncActions.handleCommandJson(validCmd, "wear_os"))
        assertFalse(uninitWatchAck?.success ?: true)
        assertEquals("req-1", uninitWatchAck?.requestId)

        val subtractOutcome = WidgetStockActions.subtract("ing-1", "android_widget")
        assertFalse(subtractOutcome.success)
        val undoOutcome = WidgetStockActions.undoLast("android_widget")
        assertFalse(undoOutcome.success)
        assertNull(WidgetStockActions.refresh())

        // Must never throw when Koin is absent.
        WidgetStockActions.reportError(IllegalStateException("boom"), "test_uninit")
    }

    @Test
    fun watchAndWidgetActionsDelegateToKoinRunnersWhenInitialized() = runTest {
        stopKoin()
        val authRepo = StubAuthRepo()
        val householdRepo = StubHouseholdRepo()
        startKoin {
            modules(
                module {
                    single {
                        WatchActionRunner(
                            authRepository = authRepo,
                            householdRepository = householdRepo,
                            inventoryRepository = NoOpInventoryRepository,
                            shoppingListRepository = NoOpShoppingListRepository,
                            purchaseRepository = NoOpPurchaseRepository,
                            widgetSnapshotStore = NoOpWidgetSnapshotStore,
                            watchSnapshotStore = NoOpWatchSnapshotStore,
                        )
                    }
                    single {
                        WidgetStockActionRunner(
                            authRepository = authRepo,
                            householdRepository = householdRepo,
                            inventoryRepository = NoOpInventoryRepository,
                            snapshotStore = NoOpWidgetSnapshotStore,
                        )
                    }
                },
            )
        }
        try {
            val cmd = WatchSyncCodec.encodeCommand(WatchCommand("req-2", WatchCommandType.REQUEST_REFRESH))
            val ack = WatchSyncCodec.decodeAck(WatchSyncActions.handleCommandJson(cmd, "watchos"))
            assertEquals("req-2", ack?.requestId)
            assertFalse(ack?.success ?: true)
            assertTrue(ack?.message != "Open SEMI on your phone to initialize.")

            val sub = WidgetStockActions.subtract("missing-item", "android_widget")
            assertFalse(sub.success)
            assertTrue(sub.message != "Open SEMI to initialize your kitchen.")
            assertNull(WidgetStockActions.refresh())
            WidgetStockActions.reportError(IllegalStateException("boom"), "test_init")
        } finally {
            stopKoin()
        }
    }
}

package id.aktiadi.semi.core.domain

import id.aktiadi.semi.core.model.BatchId
import id.aktiadi.semi.core.model.Household
import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.HouseholdInvite
import id.aktiadi.semi.core.model.HouseholdMember
import id.aktiadi.semi.core.model.Ingredient
import id.aktiadi.semi.core.model.IngredientId
import id.aktiadi.semi.core.model.MemberRole
import id.aktiadi.semi.core.model.ShoppingItemId
import id.aktiadi.semi.core.model.ShoppingListItem
import id.aktiadi.semi.core.model.ShoppingPriority
import id.aktiadi.semi.core.model.StapleLevel
import id.aktiadi.semi.core.model.StockEventType
import id.aktiadi.semi.core.model.Store
import id.aktiadi.semi.core.model.StoreId
import id.aktiadi.semi.core.model.StorageZone
import id.aktiadi.semi.core.model.TrackingMode
import id.aktiadi.semi.core.model.UnitType
import id.aktiadi.semi.core.model.UserId
import id.aktiadi.semi.core.model.WatchCommand
import id.aktiadi.semi.core.model.WatchCommandType
import id.aktiadi.semi.core.model.WatchSyncSnapshot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class WatchActionRunnerTest {
    private val today = LocalDate(2026, 12, 29)

    private class FakeAuthRepo(initial: UserId?) : AuthRepository {
        override val currentUserId: Flow<UserId?> = MutableStateFlow(initial)
        override suspend fun currentUserProfile() = AppResult.Success(null)
        override suspend fun signInWithEmail(email: String, password: String) = AppResult.Failure(AppError.Unknown("unused"))
        override suspend fun signUpWithEmail(email: String, password: String, displayName: String) = AppResult.Failure(AppError.Unknown("unused"))
        override suspend fun signInWithGoogleIdToken(idToken: String, rawNonce: String?) = AppResult.Failure(AppError.Unknown("unused"))
        override suspend fun signOut() = AppResult.Success(Unit)
    }

    private class FakeHouseholdRepo(role: MemberRole = MemberRole.OWNER) : HouseholdRepository {
        val homes = MutableStateFlow(listOf(Household(HouseholdId("h1"), "Our Kitchen", "JPY", memberIds = listOf("u1"))))
        val members = MutableStateFlow(listOf(HouseholdMember(UserId("u1"), "Chef", role)))
        var householdsError: AppError? = null
        override fun observeHouseholds(userId: UserId): Flow<List<Household>> = homes
        override fun observeHouseholdsResult(userId: UserId): Flow<AppResult<List<Household>>> =
            householdsError?.let { MutableStateFlow(AppResult.Failure(it)) }
                ?: super.observeHouseholdsResult(userId)
        override fun observeMembers(householdId: HouseholdId): Flow<List<HouseholdMember>> = members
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

    private class FakeInventoryRepo : InventoryRepository by NoOpInventoryRepository {
        val ingredients = MutableStateFlow(
            listOf(
                Ingredient(IngredientId("egg"), "Eggs", StorageZone.FRIDGE, TrackingMode.EXACT, UnitType.PIECE, cachedTotalQty = 4.0),
                Ingredient(IngredientId("soy"), "Soy Sauce", StorageZone.PANTRY, TrackingMode.LEVEL, UnitType.MILLILITER, stapleLevel = StapleLevel.FULL),
            ),
        )
        var failNext: AppError? = null
        val deltas = mutableListOf<Pair<IngredientId, Double>>()
        val levels = mutableListOf<Pair<IngredientId, StapleLevel>>()

        override fun observeIngredients(householdId: HouseholdId): Flow<List<Ingredient>> = ingredients
        override suspend fun adjustStock(
            householdId: HouseholdId,
            ingredientId: IngredientId,
            batchId: BatchId?,
            signedDeltaQty: Double,
            unit: UnitType,
            eventType: StockEventType,
            note: String?,
        ): AppResult<Unit> {
            failNext?.let {
                failNext = null
                return AppResult.Failure(it)
            }
            deltas.add(ingredientId to signedDeltaQty)
            return AppResult.Success(Unit)
        }
        var nextStapleResult: StapleLevelChangeResult? = null
        val restoredContainers = mutableListOf<Triple<IngredientId, BatchId, StapleLevel>>()
        override suspend fun setStapleLevel(
            householdId: HouseholdId,
            ingredientId: IngredientId,
            level: StapleLevel,
        ): AppResult<StapleLevelChangeResult> {
            failNext?.let {
                failNext = null
                return AppResult.Failure(it)
            }
            levels.add(ingredientId to level)
            val result = nextStapleResult ?: StapleLevelChangeResult(appliedLevel = level)
            nextStapleResult = null
            return AppResult.Success(result)
        }
        override suspend fun restoreStapleContainer(
            householdId: HouseholdId,
            ingredientId: IngredientId,
            batchId: BatchId,
            previousLevel: StapleLevel,
        ): AppResult<Unit> {
            restoredContainers.add(Triple(ingredientId, batchId, previousLevel))
            return AppResult.Success(Unit)
        }
    }

    private class FakeShoppingRepo : ShoppingListRepository by NoOpShoppingListRepository {
        val items = MutableStateFlow(
            listOf(
                ShoppingListItem(ShoppingItemId("s1"), label = "Milk", priority = ShoppingPriority.MUST_HAVE, suggestedStoreId = StoreId("st1")),
                ShoppingListItem(ShoppingItemId("s2"), label = "Butter", priority = ShoppingPriority.NICE_TO_HAVE),
            ),
        )
        var failNext: AppError? = null
        val toggles = mutableListOf<Pair<ShoppingItemId, Boolean>>()
        override fun observeItems(householdId: HouseholdId): Flow<List<ShoppingListItem>> = items
        override suspend fun toggleChecked(householdId: HouseholdId, itemId: ShoppingItemId, checked: Boolean): AppResult<Unit> {
            failNext?.let {
                failNext = null
                return AppResult.Failure(it)
            }
            toggles.add(itemId to checked)
            return AppResult.Success(Unit)
        }
    }

    private class FakePurchaseRepo : PurchaseRepository by NoOpPurchaseRepository {
        override fun observeStores(householdId: HouseholdId): Flow<List<Store>> =
            MutableStateFlow(listOf(Store(StoreId("st1"), "Market")))
    }

    private class InMemoryWatchStore : WatchSnapshotStore {
        var snapshot: WatchSyncSnapshot? = null
        var cleared = false
        override fun loadSnapshot(): WatchSyncSnapshot? = snapshot
        override fun saveSnapshot(snapshot: WatchSyncSnapshot?) { this.snapshot = snapshot }
        override fun clearOnSignOut() {
            cleared = true
            snapshot = null
        }
    }

    private class FakeAnalytics : AnalyticsTracker {
        val events = mutableListOf<Pair<String, Map<String, Any>>>()
        override fun logEvent(name: String, params: Map<String, Any>) { events.add(name to params) }
        override fun logScreenView(screenName: String) = Unit
        override fun setUserId(userId: String?) = Unit
        override fun setUserProperty(name: String, value: String?) = Unit
    }

    @Test
    fun guardsSignedOutAndViewerRoles() = runTest {
        val store = InMemoryWatchStore()
        val unauthRunner = WatchActionRunner(
            FakeAuthRepo(null),
            FakeHouseholdRepo(),
            FakeInventoryRepo(),
            FakeShoppingRepo(),
            FakePurchaseRepo(),
            NoOpWidgetSnapshotStore,
            store,
            todayProvider = { today },
            clockMillis = { 100L },
        )
        val unauthAck = unauthRunner.handleCommand(WatchCommand("r1", WatchCommandType.REQUEST_REFRESH), "wear_os")
        assertFalse(unauthAck.success)
        assertTrue(store.cleared)
        assertFalse(unauthAck.snapshot?.signedIn ?: true)

        val viewerRunner = WatchActionRunner(
            FakeAuthRepo(UserId("u1")),
            FakeHouseholdRepo(MemberRole.VIEWER),
            FakeInventoryRepo(),
            FakeShoppingRepo(),
            FakePurchaseRepo(),
            NoOpWidgetSnapshotStore,
            store,
            todayProvider = { today },
            clockMillis = { 200L },
        )
        assertTrue(viewerRunner.handleCommand(WatchCommand("r2", WatchCommandType.REQUEST_REFRESH), "wear_os").success)
        assertFalse(viewerRunner.handleCommand(WatchCommand("r3", WatchCommandType.SUBTRACT_STOCK, ingredientId = "egg"), "wear_os").success)
        assertFalse(viewerRunner.handleCommand(WatchCommand("r4", WatchCommandType.TOGGLE_SHOPPING_ITEM, itemId = "s1", checked = true), "wear_os").success)
    }

    @Test
    fun handlesStockSubtractUndoAndShoppingToggleWithRollbackAndZeroPii() = runTest {
        val store = InMemoryWatchStore()
        val inventory = FakeInventoryRepo()
        val shopping = FakeShoppingRepo()
        val analytics = FakeAnalytics()
        val runner = WatchActionRunner(
            FakeAuthRepo(UserId("u1")),
            FakeHouseholdRepo(),
            inventory,
            shopping,
            FakePurchaseRepo(),
            NoOpWidgetSnapshotStore,
            store,
            analyticsTracker = analytics,
            todayProvider = { today },
            clockMillis = { 500L },
        )

        val refresh = runner.handleCommand(WatchCommand("r1", WatchCommandType.REQUEST_REFRESH), "wear_os")
        assertTrue(refresh.success)
        assertEquals(2, refresh.snapshot?.stockItems?.size)
        assertEquals(2, refresh.snapshot?.shoppingItems?.size)
        assertEquals("Market", refresh.snapshot?.shoppingItems?.first { it.itemId == "s1" }?.subtitle)

        val sub = runner.handleCommand(WatchCommand("r2", WatchCommandType.SUBTRACT_STOCK, ingredientId = "egg"), "wear_os")
        assertTrue(sub.success)
        assertEquals(listOf(IngredientId("egg") to -1.0), inventory.deltas)
        assertEquals(3.0, store.snapshot?.stockItems?.first { it.ingredientId == "egg" }?.cachedTotalQty)

        val undo = runner.handleCommand(WatchCommand("r3", WatchCommandType.UNDO_LAST_STOCK), "wear_os")
        assertTrue(undo.success)
        assertEquals(IngredientId("egg") to 1.0, inventory.deltas.last())
        assertEquals(4.0, store.snapshot?.stockItems?.first { it.ingredientId == "egg" }?.cachedTotalQty)

        inventory.failNext = AppError.OfflineRequired("Offline")
        val subFail = runner.handleCommand(WatchCommand("r4", WatchCommandType.SUBTRACT_STOCK, ingredientId = "soy"), "wear_os")
        assertFalse(subFail.success)
        assertEquals(StapleLevel.FULL, store.snapshot?.stockItems?.first { it.ingredientId == "soy" }?.stapleLevel)

        val subLvl = runner.handleCommand(WatchCommand("r5", WatchCommandType.SUBTRACT_STOCK, ingredientId = "soy"), "wear_os")
        assertTrue(subLvl.success)
        assertEquals(listOf(IngredientId("soy") to StapleLevel.LOW), inventory.levels)

        val check = runner.handleCommand(
            WatchCommand("r6", WatchCommandType.TOGGLE_SHOPPING_ITEM, itemId = "s1", checked = true),
            "wear_os",
        )
        assertTrue(check.success)
        assertEquals(listOf(ShoppingItemId("s1") to true), shopping.toggles)
        assertEquals(listOf("s2", "s1"), store.snapshot?.shoppingItems?.map { it.itemId })

        shopping.failNext = AppError.OfflineRequired("Offline")
        val checkFail = runner.handleCommand(
            WatchCommand("r7", WatchCommandType.TOGGLE_SHOPPING_ITEM, itemId = "s2", checked = true),
            "wear_os",
        )
        assertFalse(checkFail.success)
        assertFalse(store.snapshot?.shoppingItems?.first { it.itemId == "s2" }?.checked ?: true)

        assertTrue(analytics.events.any { it.first == "watch_stock_subtract" })
        assertTrue(analytics.events.any { it.first == "watch_stock_undo" })
        assertTrue(analytics.events.any { it.first == "watch_shopping_toggle" })
        assertTrue(analytics.events.none { (_, p) ->
            p.values.any { it.toString().contains("Eggs") || it.toString().contains("Milk") || it.toString().contains("Kitchen") }
        })
    }

    @Test
    fun domainModuleResolvesWatchActionRunner() {
        val koinApp = org.koin.dsl.koinApplication {
            modules(
                org.koin.dsl.module {
                    single<AuthRepository> { FakeAuthRepo(null) }
                    single<HouseholdRepository> { FakeHouseholdRepo() }
                    single<InventoryRepository> { FakeInventoryRepo() }
                    single<ShoppingListRepository> { FakeShoppingRepo() }
                    single<PurchaseRepository> { FakePurchaseRepo() }
                    single<WidgetSnapshotStore> { NoOpWidgetSnapshotStore }
                    single<WatchSnapshotStore> { InMemoryWatchStore() }
                    single<AnalyticsTracker> { FakeAnalytics() }
                    single<ErrorReporter> { NoOpErrorReporter }
                },
                domainModule,
            )
        }
        try {
            assertNotNull(koinApp.koin.get<WatchActionRunner>())
        } finally {
            koinApp.close()
        }
    }

    @Test
    fun refreshEvictsFormerHouseholdWhenUserHasNoHouseholds() = runTest {
        val householdRepo = FakeHouseholdRepo()
        val store = InMemoryWatchStore()
        val runner = WatchActionRunner(
            FakeAuthRepo(UserId("u1")),
            householdRepo,
            FakeInventoryRepo(),
            FakeShoppingRepo(),
            FakePurchaseRepo(),
            NoOpWidgetSnapshotStore,
            store,
            todayProvider = { today },
            clockMillis = { 700L },
        )
        assertEquals("h1", runner.handleCommand(WatchCommand("r1", WatchCommandType.REQUEST_REFRESH), "wear_os").snapshot?.householdId)
        householdRepo.homes.value = emptyList()
        val emptyAck = runner.handleCommand(WatchCommand("r2", WatchCommandType.REQUEST_REFRESH), "wear_os")
        assertTrue(emptyAck.success)
        assertEquals("", emptyAck.snapshot?.householdId)
        assertTrue(emptyAck.snapshot?.stockItems.isNullOrEmpty())
        assertEquals("", store.snapshot?.householdId)
    }

    @Test
    fun refreshPreservesCacheWhenObserveHouseholdsFails() = runTest {
        val householdRepo = FakeHouseholdRepo()
        val store = InMemoryWatchStore()
        val runner = WatchActionRunner(
            FakeAuthRepo(UserId("u1")),
            householdRepo,
            FakeInventoryRepo(),
            FakeShoppingRepo(),
            FakePurchaseRepo(),
            NoOpWidgetSnapshotStore,
            store,
            todayProvider = { today },
            clockMillis = { 800L },
        )
        assertEquals("h1", runner.refreshFromFirestore()?.householdId)
        householdRepo.householdsError = AppError.OfflineRequired("Offline")
        val afterFailure = runner.refreshFromFirestore()
        assertEquals("h1", afterFailure?.householdId)
        assertEquals("h1", store.snapshot?.householdId)
    }

    @Test
    fun levelBackupAutoOpensAndUndoRestoresContainerOnWatch() = runTest {
        val invRepo = FakeInventoryRepo()
        invRepo.ingredients.value = listOf(
            Ingredient(
                id = IngredientId("soy"),
                name = "Soy Sauce",
                defaultZone = StorageZone.PANTRY,
                trackingMode = TrackingMode.LEVEL,
                baseUnit = UnitType.MILLILITER,
                cachedTotalQty = 1500.0,
                activeBatchCount = 3,
                stapleLevel = StapleLevel.LOW,
            ),
        )
        invRepo.nextStapleResult = StapleLevelChangeResult(
            appliedLevel = StapleLevel.FULL,
            openedNextBackup = true,
            remainingBatchCount = 2,
            remainingTotalBaseQty = 1000.0,
            consumedBatchId = BatchId("b-soy-1"),
        )
        val store = InMemoryWatchStore()
        val runner = WatchActionRunner(
            FakeAuthRepo(UserId("u1")),
            FakeHouseholdRepo(),
            invRepo,
            FakeShoppingRepo(),
            FakePurchaseRepo(),
            NoOpWidgetSnapshotStore,
            store,
            todayProvider = { today },
            clockMillis = { 900L },
        )
        val refreshed = runner.handleCommand(WatchCommand("r1", WatchCommandType.REQUEST_REFRESH), "watch_os")
        assertEquals("Low • +2 backups (1.5 L)", refreshed.snapshot?.stockItems?.single()?.formattedQty)

        val sub = runner.handleCommand(WatchCommand("c1", WatchCommandType.SUBTRACT_STOCK, ingredientId = "soy"), "wear_os")
        assertTrue(sub.success)
        assertEquals("Updated Soy Sauce → Opened backup (1 left)", sub.message)
        val updatedItem = sub.snapshot!!.stockItems.single()
        assertEquals(StapleLevel.FULL, updatedItem.stapleLevel)
        assertEquals(2, updatedItem.activeBatchCount)
        assertEquals("Full • +1 backup (1 L)", updatedItem.formattedQty)
        assertEquals("b-soy-1", sub.snapshot!!.lastStockAction?.consumedBatchId)

        val undo = runner.handleCommand(WatchCommand("c2", WatchCommandType.UNDO_LAST_STOCK), "wear_os")
        assertTrue(undo.success)
        assertEquals(listOf(Triple(IngredientId("soy"), BatchId("b-soy-1"), StapleLevel.LOW)), invRepo.restoredContainers)
        assertEquals(3, undo.snapshot!!.stockItems.single().activeBatchCount)
        assertEquals(StapleLevel.LOW, undo.snapshot!!.stockItems.single().stapleLevel)

        // Failure rollback preserves backup count and qty; Undo with null consumedBatchId falls back to setStapleLevel.
        invRepo.failNext = AppError.OfflineRequired("Offline")
        val failed = runner.handleCommand(WatchCommand("c3", WatchCommandType.SUBTRACT_STOCK, ingredientId = "soy"), "wear_os")
        assertEquals(false, failed.success)
        assertEquals(3, failed.snapshot!!.stockItems.single().activeBatchCount)
        assertEquals(StapleLevel.LOW, failed.snapshot!!.stockItems.single().stapleLevel)

        store.saveSnapshot(
            sub.snapshot!!.copy(
                lastStockAction = sub.snapshot!!.lastStockAction!!.copy(consumedBatchId = null),
            ),
        )
        val fallbackUndo = runner.handleCommand(WatchCommand("c4", WatchCommandType.UNDO_LAST_STOCK), "wear_os")
        assertTrue(fallbackUndo.success)
        assertEquals(IngredientId("soy") to StapleLevel.LOW, invRepo.levels.last())
    }
}

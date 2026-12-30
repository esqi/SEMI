package id.aktiadi.semi.core.domain

import id.aktiadi.semi.core.model.BatchId
import id.aktiadi.semi.core.model.Household
import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.HouseholdInvite
import id.aktiadi.semi.core.model.HouseholdMember
import id.aktiadi.semi.core.model.Ingredient
import id.aktiadi.semi.core.model.IngredientId
import id.aktiadi.semi.core.model.MemberRole
import id.aktiadi.semi.core.model.StapleLevel
import id.aktiadi.semi.core.model.StockEventType
import id.aktiadi.semi.core.model.StorageZone
import id.aktiadi.semi.core.model.TrackingMode
import id.aktiadi.semi.core.model.UnitType
import id.aktiadi.semi.core.model.UserId
import id.aktiadi.semi.core.model.WidgetStockSnapshot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WidgetStockActionRunnerTest {
    private val today = LocalDate(2026, 12, 27)

    private class FakeAuthRepo(initial: UserId?) : AuthRepository {
        override val currentUserId: Flow<UserId?> = MutableStateFlow(initial)
        override suspend fun currentUserProfile() = AppResult.Success(null)
        override suspend fun signInWithEmail(email: String, password: String) =
            AppResult.Failure(AppError.Unknown("unused"))
        override suspend fun signUpWithEmail(email: String, password: String, displayName: String) =
            AppResult.Failure(AppError.Unknown("unused"))
        override suspend fun signInWithGoogleIdToken(idToken: String, rawNonce: String?) =
            AppResult.Failure(AppError.Unknown("unused"))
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
        val adjustedDeltas = mutableListOf<Pair<IngredientId, Double>>()
        val stapleUpdates = mutableListOf<Pair<IngredientId, StapleLevel>>()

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
            adjustedDeltas.add(ingredientId to signedDeltaQty)
            return AppResult.Success(Unit)
        }
        override suspend fun setStapleLevel(
            householdId: HouseholdId,
            ingredientId: IngredientId,
            level: StapleLevel,
        ): AppResult<StapleLevelChangeResult> {
            failNext?.let {
                failNext = null
                return AppResult.Failure(it)
            }
            stapleUpdates.add(ingredientId to level)
            val result = nextStapleResult ?: StapleLevelChangeResult(appliedLevel = level)
            nextStapleResult = null
            return AppResult.Success(result)
        }
        var nextStapleResult: StapleLevelChangeResult? = null
        val restoredContainers = mutableListOf<Triple<IngredientId, BatchId, StapleLevel>>()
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

    private class InMemoryWidgetStore : WidgetSnapshotStore {
        private val version = MutableStateFlow(0L)
        private val pinned = mutableMapOf<HouseholdId, Set<IngredientId>>()
        var snapshot: WidgetStockSnapshot? = null
        override val pinnedVersion: StateFlow<Long> = version
        override fun getPinnedIds(householdId: HouseholdId): Set<IngredientId> = pinned[householdId].orEmpty()
        override fun togglePin(householdId: HouseholdId, ingredientId: IngredientId): Set<IngredientId> {
            val cur = pinned[householdId].orEmpty().toMutableSet()
            if (!cur.add(ingredientId)) cur.remove(ingredientId)
            pinned[householdId] = cur
            version.value++
            return cur
        }
        override fun loadSnapshot(): WidgetStockSnapshot? = snapshot
        override fun saveSnapshot(snapshot: WidgetStockSnapshot?) { this.snapshot = snapshot }
        override fun clearOnSignOut() {
            snapshot = null
            pinned.clear()
            version.value++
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
    fun guardsUnauthenticatedAndViewerRoles() = runTest {
        val store = InMemoryWidgetStore()
        val unauthRunner = WidgetStockActionRunner(
            FakeAuthRepo(null), FakeHouseholdRepo(), FakeInventoryRepo(), store, todayProvider = { today },
        )
        assertFalse(unauthRunner.subtract("egg", "android_glance").success)
        assertFalse(unauthRunner.undoLast("android_glance").success)
        assertNull(unauthRunner.refreshFromFirestore())

        val viewerRunner = WidgetStockActionRunner(
            FakeAuthRepo(UserId("u1")),
            FakeHouseholdRepo(MemberRole.VIEWER),
            FakeInventoryRepo(),
            store,
            todayProvider = { today },
        )
        assertNotNull(viewerRunner.refreshFromFirestore())
        assertFalse(viewerRunner.subtract("egg", "android_glance").success)
    }

    @Test
    fun subtractsUndoesAndRollsBackForExactAndLevelItemsWithoutPii() = runTest {
        val store = InMemoryWidgetStore()
        val inventory = FakeInventoryRepo()
        val analytics = FakeAnalytics()
        val runner = WidgetStockActionRunner(
            FakeAuthRepo(UserId("u1")),
            FakeHouseholdRepo(),
            inventory,
            store,
            analyticsTracker = analytics,
            todayProvider = { today },
        )

        // Subtract EXACT item (auto-refreshes snapshot when null)
        val exactRes = runner.subtract("egg", "android_glance")
        assertTrue(exactRes.success)
        assertEquals(listOf(IngredientId("egg") to -1.0), inventory.adjustedDeltas)
        assertEquals(3.0, store.snapshot?.items?.first { it.ingredientId == "egg" }?.cachedTotalQty)

        // Undo EXACT item
        val undoExact = runner.undoLast("android_glance")
        assertTrue(undoExact.success)
        assertEquals(IngredientId("egg") to 1.0, inventory.adjustedDeltas.last())
        assertEquals(4.0, store.snapshot?.items?.first { it.ingredientId == "egg" }?.cachedTotalQty)

        // Failure rolls back optimistic update
        inventory.failNext = AppError.OfflineRequired("Offline")
        val failRes = runner.subtract("egg", "android_glance")
        assertFalse(failRes.success)
        assertEquals(4.0, store.snapshot?.items?.first { it.ingredientId == "egg" }?.cachedTotalQty)

        // Step down LEVEL FULL -> LOW -> undo -> FULL
        val lvlRes = runner.subtract("soy", "ios_intent")
        assertTrue(lvlRes.success)
        assertEquals(listOf(IngredientId("soy") to StapleLevel.LOW), inventory.stapleUpdates)
        assertEquals(StapleLevel.LOW, store.snapshot?.items?.first { it.ingredientId == "soy" }?.stapleLevel)

        val undoLvl = runner.undoLast("ios_intent")
        assertTrue(undoLvl.success)
        assertEquals(IngredientId("soy") to StapleLevel.FULL, inventory.stapleUpdates.last())
        assertEquals(StapleLevel.FULL, store.snapshot?.items?.first { it.ingredientId == "soy" }?.stapleLevel)

        // Zero-PII check: no ingredient names or household names in analytics params
        assertTrue(analytics.events.any { it.first == "widget_quick_subtract" })
        assertTrue(analytics.events.any { it.first == "widget_quick_undo" })
        assertTrue(analytics.events.none { (_, p) ->
            p.values.any { it.toString().contains("Eggs") || it.toString().contains("Soy") || it.toString().contains("Kitchen") }
        })
    }

    @Test
    fun partialSubtractUsesActualDeltaAndDomainModuleResolvesRunner() = runTest {
        val store = InMemoryWidgetStore()
        val inventory = FakeInventoryRepo().apply {
            ingredients.value = listOf(
                Ingredient(IngredientId("flour"), "Flour", StorageZone.PANTRY, TrackingMode.EXACT, UnitType.GRAM, cachedTotalQty = 40.0),
            )
        }
        val runner = WidgetStockActionRunner(
            FakeAuthRepo(UserId("u1")),
            FakeHouseholdRepo(),
            inventory,
            store,
            todayProvider = { today },
        )
        assertTrue(runner.subtract("flour", "android_glance").success)
        assertEquals(listOf(IngredientId("flour") to -40.0), inventory.adjustedDeltas)
        assertFalse(runner.subtract("flour", "android_glance").success)
        assertTrue(runner.undoLast("android_glance").success)
        assertEquals(IngredientId("flour") to 40.0, inventory.adjustedDeltas.last())

        val koinApp = org.koin.dsl.koinApplication {
            modules(
                org.koin.dsl.module {
                    single<AuthRepository> { FakeAuthRepo(null) }
                    single<HouseholdRepository> { FakeHouseholdRepo() }
                    single<InventoryRepository> { FakeInventoryRepo() }
                    single<ShoppingListRepository> { NoOpShoppingListRepository }
                    single<PurchaseRepository> { NoOpPurchaseRepository }
                    single<WidgetSnapshotStore> { InMemoryWidgetStore() }
                    single<WatchSnapshotStore> { NoOpWatchSnapshotStore }
                    single<AnalyticsTracker> { FakeAnalytics() }
                    single<ErrorReporter> { NoOpErrorReporter }
                },
                domainModule,
            )
        }
        try {
            assertNotNull(koinApp.koin.get<WidgetStockActionRunner>())
        } finally {
            koinApp.close()
        }
    }

    @Test
    fun refreshClearsSnapshotWhenUserHasNoHouseholds() = runTest {
        val householdRepo = FakeHouseholdRepo()
        val store = InMemoryWidgetStore()
        val runner = WidgetStockActionRunner(
            FakeAuthRepo(UserId("u1")),
            householdRepo,
            FakeInventoryRepo(),
            store,
            todayProvider = { today },
        )
        assertNotNull(runner.refreshFromFirestore())
        assertNotNull(store.snapshot)
        householdRepo.homes.value = emptyList()
        assertNull(runner.refreshFromFirestore())
        assertNull(store.snapshot)
    }

    @Test
    fun refreshPreservesSnapshotWhenObserveHouseholdsFails() = runTest {
        val householdRepo = FakeHouseholdRepo()
        val store = InMemoryWidgetStore()
        val runner = WidgetStockActionRunner(
            FakeAuthRepo(UserId("u1")),
            householdRepo,
            FakeInventoryRepo(),
            store,
            todayProvider = { today },
        )
        assertEquals("h1", runner.refreshFromFirestore()?.householdId)
        householdRepo.householdsError = AppError.OfflineRequired("Offline")
        val afterFailure = runner.refreshFromFirestore()
        assertEquals("h1", afterFailure?.householdId)
        assertEquals("h1", store.snapshot?.householdId)
    }

    @Test
    fun levelAutoOpenBackupRefinesSnapshotAndUndoRestoresContainer() = runTest {
        val invRepo = FakeInventoryRepo()
        invRepo.ingredients.value = listOf(
            Ingredient(
                id = IngredientId("oil"),
                name = "Oil",
                defaultZone = StorageZone.PANTRY,
                trackingMode = TrackingMode.LEVEL,
                baseUnit = UnitType.MILLILITER,
                cachedTotalQty = 2000.0,
                activeBatchCount = 2,
                stapleLevel = StapleLevel.LOW,
            ),
        )
        invRepo.nextStapleResult = StapleLevelChangeResult(
            appliedLevel = StapleLevel.FULL,
            openedNextBackup = true,
            remainingBatchCount = 1,
            remainingTotalBaseQty = 1000.0,
            consumedBatchId = BatchId("b-oil-1"),
        )
        val store = InMemoryWidgetStore()
        val runner = WidgetStockActionRunner(
            FakeAuthRepo(UserId("u1")),
            FakeHouseholdRepo(),
            invRepo,
            store,
            todayProvider = { today },
        )
        val initial = assertNotNull(runner.refreshFromFirestore())
        val initialItem = initial.items.single()
        assertEquals("Low • +1 backup (2 L)", initialItem.formattedQty)
        assertEquals("Open next", initialItem.stepLabel)

        val sub = runner.subtract("oil", "android")
        assertTrue(sub.success)
        assertEquals("Updated Oil → Opened last backup", sub.message)
        val updatedItem = sub.snapshot!!.items.single()
        assertEquals(StapleLevel.FULL, updatedItem.stapleLevel)
        assertEquals(1, updatedItem.activeBatchCount)
        assertEquals(1000.0, updatedItem.cachedTotalQty)
        assertEquals("Full • 1 L", updatedItem.formattedQty)
        assertEquals("b-oil-1", sub.snapshot.lastAction?.consumedBatchId)

        val undo = runner.undoLast("android")
        assertTrue(undo.success)
        assertEquals(listOf(Triple(IngredientId("oil"), BatchId("b-oil-1"), StapleLevel.LOW)), invRepo.restoredContainers)
        val revertedItem = undo.snapshot!!.items.single()
        assertEquals(StapleLevel.LOW, revertedItem.stapleLevel)
        assertEquals(2, revertedItem.activeBatchCount)
        assertEquals(2000.0, revertedItem.cachedTotalQty)

        // Failure rollback preserves backup count and qty; Undo with null consumedBatchId falls back to setStapleLevel.
        invRepo.failNext = AppError.OfflineRequired("Offline")
        val failed = runner.subtract("oil", "android")
        assertEquals(false, failed.success)
        val failedSnap = assertNotNull(failed.snapshot)
        assertEquals(2, failedSnap.items.single().activeBatchCount)
        assertEquals(StapleLevel.LOW, failedSnap.items.single().stapleLevel)

        val fallbackSnap = store.snapshot!!.copy(
            items = listOf(updatedItem),
            lastAction = sub.snapshot.lastAction!!.copy(consumedBatchId = null),
        )
        store.saveSnapshot(fallbackSnap)
        val fallbackUndo = runner.undoLast("android")
        assertTrue(fallbackUndo.success)
        assertEquals(IngredientId("oil") to StapleLevel.LOW, invRepo.stapleUpdates.last())
    }
}

package id.aktiadi.semi.feature.inventory

import id.aktiadi.semi.core.domain.AnalyticsTracker
import id.aktiadi.semi.core.domain.AppError
import id.aktiadi.semi.core.domain.AppResult
import id.aktiadi.semi.core.domain.BatchInput
import id.aktiadi.semi.core.domain.CanonicalIngredientRepository
import id.aktiadi.semi.core.domain.CreateIngredientInput
import id.aktiadi.semi.core.domain.ErrorReporter
import id.aktiadi.semi.core.domain.HouseholdRepository
import id.aktiadi.semi.core.domain.InMemorySessionManager
import id.aktiadi.semi.core.domain.InventoryRepository
import id.aktiadi.semi.core.domain.NoOpCanonicalIngredientRepository
import id.aktiadi.semi.core.domain.NoOpPurchaseRepository
import id.aktiadi.semi.core.domain.NoOpWidgetSnapshotStore
import id.aktiadi.semi.core.domain.WidgetSnapshotStore
import id.aktiadi.semi.core.model.WidgetStockSnapshot
import id.aktiadi.semi.core.domain.PhotoStorage
import id.aktiadi.semi.core.domain.PurchaseRepository
import id.aktiadi.semi.core.domain.StapleLevelChangeResult
import id.aktiadi.semi.core.domain.UpdateIngredientInput
import id.aktiadi.semi.core.model.BatchId
import id.aktiadi.semi.core.model.Household
import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.HouseholdInvite
import id.aktiadi.semi.core.model.HouseholdMember
import id.aktiadi.semi.core.model.Ingredient
import id.aktiadi.semi.core.model.IngredientId
import id.aktiadi.semi.core.model.MemberRole
import id.aktiadi.semi.core.model.MergeIngredientPreview
import id.aktiadi.semi.core.model.MergeIngredientResult
import id.aktiadi.semi.core.model.PhotoId
import id.aktiadi.semi.core.model.PhotoOwnerType
import id.aktiadi.semi.core.model.StapleLevel
import id.aktiadi.semi.core.model.StockBatch
import id.aktiadi.semi.core.model.StockEventType
import id.aktiadi.semi.core.model.StorageZone
import id.aktiadi.semi.core.model.TrackingMode
import id.aktiadi.semi.core.model.UnitType
import id.aktiadi.semi.core.model.UserId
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
import kotlinx.datetime.LocalDate
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class InventoryViewModelsTest {
    private val testDispatcher = StandardTestDispatcher()
    private val today = LocalDate(2026, 12, 25)

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class FakeHouseholdRepo(role: MemberRole = MemberRole.OWNER) : HouseholdRepository {
        val membersFlow = MutableStateFlow(listOf(HouseholdMember(UserId("u1"), "Chef", role)))
        val householdsFlow = MutableStateFlow(listOf(Household(HouseholdId("h1"), "Kitchen", "JPY", memberIds = listOf("u1"))))
        override fun observeHouseholds(userId: UserId): Flow<List<Household>> = householdsFlow
        override fun observeMembers(householdId: HouseholdId): Flow<List<HouseholdMember>> = membersFlow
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

    private class FakePhotoStorage : PhotoStorage {
        var savedCount = 0
        val deletedIds = mutableListOf<PhotoId>()
        override suspend fun savePhoto(householdId: HouseholdId, ownerType: PhotoOwnerType, ownerEntityId: String, mimeType: String, bytes: ByteArray): AppResult<PhotoId> {
            savedCount++
            return AppResult.Success(PhotoId("photo-$savedCount"))
        }
        override suspend fun getPhoto(householdId: HouseholdId, photoId: PhotoId): AppResult<ByteArray> =
            AppResult.Success(byteArrayOf(1, 2, 3))
        override suspend fun deletePhoto(householdId: HouseholdId, photoId: PhotoId): AppResult<Unit> {
            deletedIds.add(photoId)
            return AppResult.Success(Unit)
        }
    }

    private class FakeInventoryRepo : InventoryRepository {
        val ingredientsFlow = MutableStateFlow<List<Ingredient>>(emptyList())
        val batchesFlow = MutableStateFlow<List<StockBatch>>(emptyList())
        var lastCreated: CreateIngredientInput? = null
        var lastAdjust: Triple<Double, UnitType, StockEventType>? = null
        var lastReconciled: Double? = null
        var deletedIngredientId: IngredientId? = null
        var lastLevel: StapleLevel? = null
        var lastUpdatedIngredient: UpdateIngredientInput? = null
        var lastUpdatedBatch: Pair<BatchId, BatchInput>? = null
        var lastDeletedBatchId: BatchId? = null
        var failCreate: AppError? = null
        var failBatch: AppError? = null
        var failUpdate: AppError? = null
        var nextMergePreview: MergeIngredientPreview? = null
        var nextMergeResult: MergeIngredientResult? = null
        var failMerge: AppError? = null
        var lastMergeRequest: Pair<IngredientId, IngredientId>? = null
        var lastAddBatchesCount: Int? = null
        var lastSplitRequest: Pair<BatchId, List<Double>>? = null
        var failSplit: AppError? = null
        var clearedIngredientId: IngredientId? = null
        var failClearAll: AppError? = null

        override fun observeIngredients(householdId: HouseholdId): Flow<List<Ingredient>> = ingredientsFlow
        override fun observeBatches(householdId: HouseholdId, ingredientId: IngredientId): Flow<List<StockBatch>> = batchesFlow
        override suspend fun createIngredient(householdId: HouseholdId, input: CreateIngredientInput): AppResult<Ingredient> {
            failCreate?.let { return AppResult.Failure(it) }
            lastCreated = input
            val ing = Ingredient(
                id = IngredientId("ing-${ingredientsFlow.value.size + 1}"),
                name = input.name.trim(),
                defaultZone = input.defaultZone,
                trackingMode = input.trackingMode,
                baseUnit = input.baseUnit,
                cachedTotalQty = input.initialBatch?.qty ?: 0.0,
                stapleLevel = input.stapleLevel,
                lowStockThreshold = input.lowStockThreshold,
                nearestExpiry = input.initialBatch?.expiryDate,
                category = input.category,
                canonicalIngredientId = input.canonicalIngredientId,
                form = input.form,
            )
            ingredientsFlow.value = ingredientsFlow.value + ing
            return AppResult.Success(ing)
        }
        override suspend fun updateIngredient(householdId: HouseholdId, ingredientId: IngredientId, input: UpdateIngredientInput): AppResult<Unit> {
            failUpdate?.let { return AppResult.Failure(it) }
            lastUpdatedIngredient = input
            return AppResult.Success(Unit)
        }
        var nextStapleResult: StapleLevelChangeResult? = null
        override suspend fun setStapleLevel(
            householdId: HouseholdId,
            ingredientId: IngredientId,
            level: StapleLevel,
        ): AppResult<StapleLevelChangeResult> {
            lastLevel = level
            val result = nextStapleResult ?: StapleLevelChangeResult(appliedLevel = level)
            nextStapleResult = null
            ingredientsFlow.value = ingredientsFlow.value.map {
                if (it.id == ingredientId) {
                    it.copy(
                        stapleLevel = result.appliedLevel,
                        activeBatchCount = result.remainingBatchCount,
                        cachedTotalQty = result.remainingTotalBaseQty,
                    )
                } else {
                    it
                }
            }
            return AppResult.Success(result)
        }
        override suspend fun softDeleteIngredient(householdId: HouseholdId, ingredientId: IngredientId): AppResult<Unit> {
            deletedIngredientId = ingredientId
            return AppResult.Success(Unit)
        }
        override suspend fun addBatch(householdId: HouseholdId, ingredientId: IngredientId, input: BatchInput): AppResult<StockBatch> {
            failBatch?.let { return AppResult.Failure(it) }
            val b = StockBatch(
                id = BatchId("b1"),
                ingredientId = ingredientId,
                zone = input.zone,
                remainingQty = input.qty,
                unit = input.unit,
                expiryDate = input.expiryDate,
                unitCostMinor = input.unitCostMinor,
                barcodePhotoId = input.barcodePhotoId,
                expiryPhotoId = input.expiryPhotoId,
            )
            batchesFlow.value = batchesFlow.value + b
            return AppResult.Success(b)
        }
        override suspend fun addBatches(
            householdId: HouseholdId,
            ingredientId: IngredientId,
            input: BatchInput,
            count: Int,
        ): AppResult<List<StockBatch>> {
            failBatch?.let { return AppResult.Failure(it) }
            lastAddBatchesCount = count
            val created = (1..count).map { idx ->
                StockBatch(
                    id = BatchId("b$idx"),
                    ingredientId = ingredientId,
                    zone = input.zone,
                    remainingQty = input.qty,
                    unit = input.unit,
                    expiryDate = input.expiryDate,
                    unitCostMinor = input.unitCostMinor,
                    barcodePhotoId = input.barcodePhotoId,
                    expiryPhotoId = input.expiryPhotoId,
                )
            }
            batchesFlow.value = batchesFlow.value + created
            return AppResult.Success(created)
        }
        override suspend fun splitBatch(
            householdId: HouseholdId,
            ingredientId: IngredientId,
            batchId: BatchId,
            partQuantities: List<Double>,
        ): AppResult<List<StockBatch>> {
            lastSplitRequest = batchId to partQuantities
            failSplit?.let { return AppResult.Failure(it) }
            return AppResult.Success(emptyList())
        }
        override suspend fun updateBatch(householdId: HouseholdId, ingredientId: IngredientId, batchId: BatchId, input: BatchInput): AppResult<Unit> {
            failBatch?.let { return AppResult.Failure(it) }
            lastUpdatedBatch = batchId to input
            return AppResult.Success(Unit)
        }
        override suspend fun adjustStock(householdId: HouseholdId, ingredientId: IngredientId, batchId: BatchId?, signedDeltaQty: Double, unit: UnitType, eventType: StockEventType, note: String?): AppResult<Unit> {
            lastAdjust = Triple(signedDeltaQty, unit, eventType)
            return AppResult.Success(Unit)
        }
        override suspend fun reconcileStock(householdId: HouseholdId, ingredientId: IngredientId, confirmedTotalBaseQty: Double): AppResult<Unit> {
            lastReconciled = confirmedTotalBaseQty
            return AppResult.Success(Unit)
        }
        override suspend fun deleteBatch(householdId: HouseholdId, ingredientId: IngredientId, batchId: BatchId): AppResult<Unit> {
            lastDeletedBatchId = batchId
            return AppResult.Success(Unit)
        }
        override suspend fun clearAllStock(
            householdId: HouseholdId,
            ingredientId: IngredientId,
            note: String?,
        ): AppResult<Unit> {
            failClearAll?.let { return AppResult.Failure(it) }
            clearedIngredientId = ingredientId
            return AppResult.Success(Unit)
        }
        override suspend fun cookRecipe(householdId: HouseholdId, input: id.aktiadi.semi.core.domain.CookRecipeInput) =
            AppResult.Success(id.aktiadi.semi.core.domain.CookRecipeResult(input.servings, 0L, 0L))
        var lastBulkLinks: Map<IngredientId, Pair<id.aktiadi.semi.core.model.CanonicalIngredientId, id.aktiadi.semi.core.model.IngredientForm>> = emptyMap()
        override suspend fun bulkLinkCanonicalIngredients(
            householdId: HouseholdId,
            links: Map<IngredientId, Pair<id.aktiadi.semi.core.model.CanonicalIngredientId, id.aktiadi.semi.core.model.IngredientForm>>,
        ): AppResult<Int> {
            lastBulkLinks = links
            ingredientsFlow.value = ingredientsFlow.value.map { ing ->
                val target = links[ing.id]
                if (target != null) ing.copy(canonicalIngredientId = target.first, form = target.second) else ing
            }
            return AppResult.Success(links.size)
        }
        override suspend fun previewMergeIngredients(
            householdId: HouseholdId,
            targetId: IngredientId,
            sourceId: IngredientId,
        ): AppResult<MergeIngredientPreview> {
            failMerge?.let { return AppResult.Failure(it) }
            val preview = nextMergePreview ?: return AppResult.Failure(AppError.Unknown("no preview configured"))
            return AppResult.Success(preview)
        }
        override suspend fun mergeIngredients(
            householdId: HouseholdId,
            targetId: IngredientId,
            sourceId: IngredientId,
        ): AppResult<MergeIngredientResult> {
            lastMergeRequest = targetId to sourceId
            failMerge?.let { return AppResult.Failure(it) }
            val result = nextMergeResult ?: return AppResult.Failure(AppError.Unknown("no result configured"))
            return AppResult.Success(result)
        }
    }

    private class FakeAnalytics : AnalyticsTracker {
        val events = mutableListOf<Pair<String, Map<String, Any>>>()
        override fun logEvent(name: String, params: Map<String, Any>) {
            events.add(name to params)
        }
        override fun logScreenView(screenName: String) = Unit
        override fun setUserId(userId: String?) = Unit
        override fun setUserProperty(name: String, value: String?) = Unit
    }

    private class FakeErrors : ErrorReporter {
        val nonFatals = mutableListOf<Pair<Throwable, Map<String, String>>>()
        override fun setUserId(userId: String?) = Unit
        override fun setCustomKey(key: String, value: String) = Unit
        override fun log(message: String) = Unit
        override fun recordNonFatal(throwable: Throwable, context: Map<String, String>) {
            nonFatals.add(throwable to context)
        }
    }

    @Test
    fun fridgeViewModelCreatesFiltersSortsAndGuardsDuplicates() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val households = FakeHouseholdRepo(MemberRole.OWNER)
        val inventory = FakeInventoryRepo()
        val photos = FakePhotoStorage()
        val analytics = FakeAnalytics()
        val errors = FakeErrors()

        inventory.ingredientsFlow.value = listOf(
            Ingredient(IngredientId("i1"), "Fresh Milk", StorageZone.FRIDGE, TrackingMode.EXACT, UnitType.MILLILITER, cachedTotalQty = 1000.0, nearestExpiry = LocalDate(2026, 12, 27)),
            Ingredient(IngredientId("i2"), "Soy Sauce", StorageZone.PANTRY, TrackingMode.LEVEL, UnitType.MILLILITER, stapleLevel = StapleLevel.LOW),
            Ingredient(IngredientId("i3"), "Chicken", StorageZone.FREEZER, TrackingMode.EXACT, UnitType.GRAM, cachedTotalQty = 500.0, needsReconciliation = true),
        )

        val vm = FridgeViewModel(session, households, inventory, photos, analytics, errors) { today }
        advanceUntilIdle()

        // Urgency-first: Needs Check -> Expiring Soon -> Low/Out
        assertEquals(listOf("i3", "i1", "i2"), vm.state.value.visibleIngredients.map { it.id.value })

        // Filter expiring soon
        vm.onIntent(FridgeIntent.ToggleStatusFilter(FridgeStatusFilter.EXPIRING_SOON))
        assertEquals(listOf("i1"), vm.state.value.visibleIngredients.map { it.id.value })
        vm.onIntent(FridgeIntent.ToggleStatusFilter(FridgeStatusFilter.EXPIRING_SOON))

        // Duplicate name guard (case-insensitive)
        vm.onIntent(
            FridgeIntent.CreateIngredient(
                name = "fresh milk",
                defaultZone = StorageZone.FRIDGE,
                trackingMode = TrackingMode.EXACT,
                baseUnit = UnitType.MILLILITER,
                stapleLevel = StapleLevel.FULL,
                lowStockThresholdText = "",
                usualPackQtyText = "",
                usualPackUnit = UnitType.LITER,
                hasInitialBatch = false,
                initialQtyText = "",
                initialUnit = UnitType.MILLILITER,
                initialExpiryText = "",
            ),
        )
        assertNotNull(vm.state.value.errorMessage)

        // Create with initial batch + photo (no PII in analytics)
        vm.onIntent(
            FridgeIntent.CreateIngredient(
                name = "Secret Truffle",
                defaultZone = StorageZone.FRIDGE,
                trackingMode = TrackingMode.EXACT,
                baseUnit = UnitType.GRAM,
                stapleLevel = StapleLevel.FULL,
                lowStockThresholdText = "50",
                usualPackQtyText = "100",
                usualPackUnit = UnitType.GRAM,
                hasInitialBatch = true,
                initialQtyText = "200",
                initialUnit = UnitType.GRAM,
                initialExpiryText = "2026-12-30",
                barcodePhotoBytes = byteArrayOf(10, 20, 30),
            ),
        )
        advanceUntilIdle()
        assertEquals(1, photos.savedCount)
        assertNotNull(inventory.lastCreated?.initialBatch?.barcodePhotoId)
        assertTrue(analytics.events.any { it.first == "ingredient_created" })
        assertTrue(analytics.events.none { (_, params) -> params.values.any { it.toString().contains("Secret Truffle") } })

        // Quick reduce down (-100 mL) and staple toggle
        vm.onIntent(FridgeIntent.QuickReduce(inventory.ingredientsFlow.value.first { it.id.value == "i1" }))
        advanceUntilIdle()
        assertEquals(Triple(-100.0, UnitType.MILLILITER, StockEventType.ADJUST), inventory.lastAdjust)

        vm.onIntent(FridgeIntent.SetStapleLevel(inventory.ingredientsFlow.value.first { it.id.value == "i2" }, StapleLevel.OUT))
        advanceUntilIdle()
        assertEquals(StapleLevel.OUT, inventory.lastLevel)
    }

    @Test
    fun cleansUpUploadedPhotoWhenCreateFails() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val households = FakeHouseholdRepo(MemberRole.OWNER)
        val inventory = FakeInventoryRepo().apply {
            failCreate = AppError.Unknown("boom", IllegalStateException("firestore"))
        }
        val photos = FakePhotoStorage()
        val errors = FakeErrors()
        val vm = FridgeViewModel(session, households, inventory, photos, errorReporter = errors) { today }
        advanceUntilIdle()

        vm.onIntent(
            FridgeIntent.CreateIngredient(
                name = "Eggs",
                defaultZone = StorageZone.FRIDGE,
                trackingMode = TrackingMode.EXACT,
                baseUnit = UnitType.PIECE,
                stapleLevel = StapleLevel.FULL,
                lowStockThresholdText = "",
                usualPackQtyText = "",
                usualPackUnit = UnitType.PIECE,
                hasInitialBatch = true,
                initialQtyText = "6",
                initialUnit = UnitType.PIECE,
                initialExpiryText = "",
                expiryPhotoBytes = byteArrayOf(1, 2, 3),
            ),
        )
        advanceUntilIdle()
        assertEquals(listOf(PhotoId("photo-1")), photos.deletedIds)
        assertEquals(1, errors.nonFatals.size)
    }

    @Test
    fun viewerRoleIsReadOnly() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val households = FakeHouseholdRepo(MemberRole.VIEWER)
        val inventory = FakeInventoryRepo()
        val milk = Ingredient(IngredientId("i1"), "Milk", StorageZone.FRIDGE, TrackingMode.EXACT, UnitType.MILLILITER, cachedTotalQty = 500.0)
        inventory.ingredientsFlow.value = listOf(milk)

        val vm = FridgeViewModel(session, households, inventory, FakePhotoStorage()) { today }
        advanceUntilIdle()
        assertFalse(vm.state.value.canEdit)
        vm.onIntent(FridgeIntent.QuickReduce(milk))
        advanceUntilIdle()
        assertEquals(null, inventory.lastAdjust)
    }

    @Test
    fun detailViewModelLogsWasteReconcilesAndDeletesIngredient() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val households = FakeHouseholdRepo(MemberRole.MEMBER)
        val inventory = FakeInventoryRepo()
        val milk = Ingredient(IngredientId("i1"), "Milk", StorageZone.FRIDGE, TrackingMode.EXACT, UnitType.MILLILITER, cachedTotalQty = 0.0, needsReconciliation = true)
        inventory.ingredientsFlow.value = listOf(milk)
        inventory.batchesFlow.value = listOf(StockBatch(BatchId("b1"), milk.id, StorageZone.FRIDGE, 200.0, UnitType.MILLILITER))
        val analytics = FakeAnalytics()

        val vm = IngredientDetailViewModel(session, households, inventory, FakePhotoStorage(), analytics) { today }
        vm.onIntent(IngredientDetailIntent.Load(milk.id))
        advanceUntilIdle()

        vm.onIntent(IngredientDetailIntent.AdjustBatch(BatchId("b1"), "150", UnitType.MILLILITER, isIncrease = false, isWaste = true, note = "Spoiled"))
        advanceUntilIdle()
        assertEquals(Triple(-150.0, UnitType.MILLILITER, StockEventType.WASTE), inventory.lastAdjust)
        assertTrue(analytics.events.any { it.first == "stock_wasted" })

        vm.onIntent(IngredientDetailIntent.ReconcileStock("50"))
        advanceUntilIdle()
        assertEquals(50.0, inventory.lastReconciled)
        assertTrue(analytics.events.any { it.first == "stock_reconciled" })

        vm.onIntent(IngredientDetailIntent.DeleteIngredient)
        advanceUntilIdle()
        assertEquals(milk.id, inventory.deletedIngredientId)
        assertTrue(analytics.events.any { it.first == "ingredient_deleted" })
    }

    @Test
    fun inventoryModuleResolvesBothViewModelsViaKoin() = runTest(testDispatcher) {
        val koinApp = org.koin.dsl.koinApplication {
            modules(
                org.koin.dsl.module {
                    single<id.aktiadi.semi.core.domain.SessionManager> { InMemorySessionManager(UserId("u1"), HouseholdId("h1")) }
                    single<HouseholdRepository> { FakeHouseholdRepo() }
                    single<InventoryRepository> { FakeInventoryRepo() }
                    single<PurchaseRepository> { NoOpPurchaseRepository }
                    single<CanonicalIngredientRepository> { NoOpCanonicalIngredientRepository }
                    single<WidgetSnapshotStore> { NoOpWidgetSnapshotStore }
                    single<PhotoStorage> { FakePhotoStorage() }
                    single<AnalyticsTracker> { FakeAnalytics() }
                    single<ErrorReporter> { FakeErrors() }
                },
                inventoryModule,
            )
        }
        try {
            assertNotNull(koinApp.koin.get<FridgeViewModel>())
            assertNotNull(koinApp.koin.get<IngredientDetailViewModel>())
        } finally {
            koinApp.close()
        }
    }

    @Test
    fun ingredientDetailObservesPriceHistoryAndStores() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val households = FakeHouseholdRepo()
        val inventory = FakeInventoryRepo()
        val milk = Ingredient(
            id = IngredientId("milk"),
            name = "Milk",
            defaultZone = StorageZone.FRIDGE,
            trackingMode = TrackingMode.EXACT,
            baseUnit = UnitType.MILLILITER,
            bestKnownStoreId = id.aktiadi.semi.core.model.StoreId("s1"),
            bestKnownUnitPriceMinor = 185L,
            latestUnitPriceMinor = 200L,
        )
        inventory.ingredientsFlow.value = listOf(milk)
        val fakePurchases = object : id.aktiadi.semi.core.domain.PurchaseRepository by id.aktiadi.semi.core.domain.NoOpPurchaseRepository {
            override fun observeStores(householdId: HouseholdId) =
                MutableStateFlow(listOf(id.aktiadi.semi.core.model.Store(id.aktiadi.semi.core.model.StoreId("s1"), "Gyomu Super")))
            override fun observePriceHistory(householdId: HouseholdId, ingredientId: IngredientId) =
                MutableStateFlow(
                    listOf(
                        id.aktiadi.semi.core.model.PriceHistoryEntry(
                            id = id.aktiadi.semi.core.model.PriceHistoryId("ph1"),
                            ingredientId = milk.id,
                            storeId = id.aktiadi.semi.core.model.StoreId("s1"),
                            unitPriceMinor = 185L,
                            packQty = 1.0,
                            unit = UnitType.LITER,
                            purchasedAtEpochMillis = 1_700_000_000_000L,
                        ),
                    ),
                )
        }

        val vm = IngredientDetailViewModel(
            sessionManager = session,
            householdRepository = households,
            inventoryRepository = inventory,
            photoStorage = FakePhotoStorage(),
            purchaseRepository = fakePurchases,
            todayProvider = { today },
        )
        vm.onIntent(IngredientDetailIntent.Load(milk.id))
        advanceUntilIdle()

        assertEquals(1, vm.state.value.priceHistory.size)
        assertEquals("Gyomu Super", vm.state.value.storesById[id.aktiadi.semi.core.model.StoreId("s1")]?.name)
    }

    @Test
    fun parseOptionalNutritionAcceptsEmptyAndRejectsNegatives() {
        val empty = id.aktiadi.semi.core.domain.InventoryValidation.parseOptionalNutrition("", "", "", "", "", "")
        assertTrue(empty is AppResult.Success && empty.data == null)

        val valid = id.aktiadi.semi.core.domain.InventoryValidation.parseOptionalNutrition("120", "4.5", "300", "", "", "")
        assertTrue(valid is AppResult.Success && valid.data?.kcal == 120.0 && valid.data?.sodiumMg == 300.0)

        val invalid = id.aktiadi.semi.core.domain.InventoryValidation.parseOptionalNutrition("-5", "", "", "", "", "")
        assertTrue(invalid is AppResult.Failure)
    }

    @Test
    fun ingredientDetailSavesUpdatesAndRollsBackBatchPhotosAndValidatesInputs() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val households = FakeHouseholdRepo(MemberRole.OWNER)
        val inventory = FakeInventoryRepo()
        val photos = FakePhotoStorage()
        val analytics = FakeAnalytics()
        val errors = FakeErrors()
        val milk = Ingredient(IngredientId("milk"), "Milk", StorageZone.FRIDGE, TrackingMode.EXACT, UnitType.MILLILITER, cachedTotalQty = 500.0)
        inventory.ingredientsFlow.value = listOf(milk)
        val existingBatch = StockBatch(BatchId("b-existing"), milk.id, StorageZone.FRIDGE, 500.0, UnitType.MILLILITER)
        inventory.batchesFlow.value = listOf(existingBatch)

        val vm = IngredientDetailViewModel(session, households, inventory, photos, analytics, errors) { today }
        vm.onIntent(IngredientDetailIntent.Load(milk.id))
        advanceUntilIdle()

        // Invalid batch qty & date format
        vm.onIntent(IngredientDetailIntent.SaveBatch(null, StorageZone.FRIDGE, "0", UnitType.MILLILITER, "", "", null, null, null, null))
        assertNotNull(vm.state.value.errorMessage)
        vm.onIntent(IngredientDetailIntent.ClearMessages)
        vm.onIntent(IngredientDetailIntent.SaveBatch(null, StorageZone.FRIDGE, "500", UnitType.MILLILITER, "2026/12/30", "", null, null, null, null))
        assertNotNull(vm.state.value.errorMessage)
        vm.onIntent(IngredientDetailIntent.ClearMessages)

        // Create new batch with both barcode + expiry photos
        vm.onIntent(
            IngredientDetailIntent.SaveBatch(
                editingBatch = null,
                zone = StorageZone.FRIDGE,
                qtyText = "1",
                unit = UnitType.LITER,
                expiryText = "2026-12-31",
                unitCostText = "250",
                keepBarcodePhotoId = null,
                keepExpiryPhotoId = null,
                newBarcodeBytes = byteArrayOf(1, 2),
                newExpiryBytes = byteArrayOf(3, 4),
            ),
        )
        advanceUntilIdle()
        assertEquals(2, photos.savedCount)
        assertTrue(analytics.events.any { it.first == "batch_added" })

        // Update existing batch
        vm.onIntent(
            IngredientDetailIntent.SaveBatch(
                editingBatch = existingBatch,
                zone = StorageZone.FREEZER,
                qtyText = "250",
                unit = UnitType.MILLILITER,
                expiryText = "2027-01-10",
                unitCostText = "120",
                keepBarcodePhotoId = null,
                keepExpiryPhotoId = null,
                newBarcodeBytes = null,
                newExpiryBytes = null,
            ),
        )
        advanceUntilIdle()
        assertEquals(existingBatch.id, inventory.lastUpdatedBatch?.first)
        assertTrue(analytics.events.any { it.first == "batch_edited" })

        // Failure rolls back newly uploaded photos
        inventory.failBatch = AppError.OfflineRequired("Offline")
        vm.onIntent(
            IngredientDetailIntent.SaveBatch(
                editingBatch = null,
                zone = StorageZone.FRIDGE,
                qtyText = "500",
                unit = UnitType.MILLILITER,
                expiryText = "",
                unitCostText = "",
                keepBarcodePhotoId = null,
                keepExpiryPhotoId = null,
                newBarcodeBytes = byteArrayOf(9, 9),
                newExpiryBytes = null,
            ),
        )
        advanceUntilIdle()
        assertEquals(listOf(PhotoId("photo-3")), photos.deletedIds)
        inventory.failBatch = null

        // Update ingredient validation & valid save with nutrition
        vm.onIntent(IngredientDetailIntent.UpdateIngredient("", StorageZone.FRIDGE, "", "", UnitType.LITER))
        assertNotNull(vm.state.value.errorMessage)
        vm.onIntent(IngredientDetailIntent.UpdateIngredient("Whole Milk", StorageZone.FRIDGE, "200", "1", UnitType.LITER, kcalText = "61", sugarText = "4.8"))
        advanceUntilIdle()
        assertEquals("Whole Milk", inventory.lastUpdatedIngredient?.name)
        assertEquals(61.0, inventory.lastUpdatedIngredient?.nutritionPer100Unit?.kcal)

        // SetStapleLevel, DeleteBatch, PhotoViewed
        vm.onIntent(IngredientDetailIntent.SetStapleLevel(StapleLevel.LOW))
        advanceUntilIdle()
        assertEquals(StapleLevel.LOW, inventory.lastLevel)
        vm.onIntent(IngredientDetailIntent.DeleteBatch(existingBatch.id))
        advanceUntilIdle()
        assertEquals(existingBatch.id, inventory.lastDeletedBatchId)
        vm.onIntent(IngredientDetailIntent.PhotoViewed("barcode"))
        assertTrue(analytics.events.any { it.first == "photo_viewed" })
    }

    @Test
    fun fridgeViewModelFiltersByZoneAndSearchAndHandlesCreateFailure() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val inventory = FakeInventoryRepo().apply {
            ingredientsFlow.value = listOf(
                Ingredient(IngredientId("i1"), "Butter", StorageZone.FRIDGE, TrackingMode.EXACT, UnitType.GRAM, cachedTotalQty = 200.0),
                Ingredient(IngredientId("i2"), "Pasta", StorageZone.PANTRY, TrackingMode.EXACT, UnitType.GRAM, cachedTotalQty = 500.0),
            )
            failCreate = AppError.OfflineRequired("Offline")
        }
        val vm = FridgeViewModel(session, FakeHouseholdRepo(MemberRole.OWNER), inventory, FakePhotoStorage()) { today }
        advanceUntilIdle()

        vm.onIntent(FridgeIntent.SelectZone(StorageZone.PANTRY))
        assertEquals(listOf("i2"), vm.state.value.visibleIngredients.map { it.id.value })
        vm.onIntent(FridgeIntent.SelectZone(null))
        vm.onIntent(FridgeIntent.SearchChanged("butt"))
        assertEquals(listOf("i1"), vm.state.value.visibleIngredients.map { it.id.value })

        vm.onIntent(
            FridgeIntent.CreateIngredient(
                name = "",
                defaultZone = StorageZone.FRIDGE,
                trackingMode = TrackingMode.EXACT,
                baseUnit = UnitType.GRAM,
                stapleLevel = StapleLevel.FULL,
                lowStockThresholdText = "",
                usualPackQtyText = "",
                usualPackUnit = UnitType.GRAM,
                hasInitialBatch = false,
                initialQtyText = "",
                initialUnit = UnitType.GRAM,
                initialExpiryText = "",
            ),
        )
        assertNotNull(vm.state.value.errorMessage)
        vm.onIntent(FridgeIntent.ClearError)
        assertEquals(null, vm.state.value.errorMessage)

        // Valid CreateIngredient triggers repository failure path
        vm.onIntent(
            FridgeIntent.CreateIngredient(
                name = "Cheese",
                defaultZone = StorageZone.FRIDGE,
                trackingMode = TrackingMode.EXACT,
                baseUnit = UnitType.GRAM,
                stapleLevel = StapleLevel.FULL,
                lowStockThresholdText = "",
                usualPackQtyText = "",
                usualPackUnit = UnitType.GRAM,
                hasInitialBatch = false,
                initialQtyText = "",
                initialUnit = UnitType.GRAM,
                initialExpiryText = "",
            ),
        )
        advanceUntilIdle()
        assertEquals("Offline", vm.state.value.errorMessage)
    }

    @Test
    fun fridgeFiltersByCategoryAndPersistsCategoryOnCreateAndUpdate() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val households = FakeHouseholdRepo()
        val inventory = FakeInventoryRepo()
        val analytics = FakeAnalytics()
        val vm = FridgeViewModel(session, households, inventory, FakePhotoStorage(), analytics) { today }
        advanceUntilIdle()

        vm.onIntent(
            FridgeIntent.CreateIngredient(
                name = "Salmon",
                defaultZone = StorageZone.FRIDGE,
                trackingMode = TrackingMode.EXACT,
                baseUnit = UnitType.GRAM,
                stapleLevel = StapleLevel.FULL,
                lowStockThresholdText = "",
                usualPackQtyText = "",
                usualPackUnit = UnitType.GRAM,
                hasInitialBatch = false,
                initialQtyText = "",
                initialUnit = UnitType.GRAM,
                initialExpiryText = "",
                category = id.aktiadi.semi.core.model.IngredientCategory.SEAFOOD,
            ),
        )
        advanceUntilIdle()
        assertEquals(id.aktiadi.semi.core.model.IngredientCategory.SEAFOOD, inventory.lastCreated?.category)
        assertTrue(analytics.events.any { it.first == "ingredient_created" && it.second["category"] == "SEAFOOD" })

        val carrot = Ingredient(
            id = IngredientId("carrot"),
            name = "Carrot",
            defaultZone = StorageZone.FRIDGE,
            trackingMode = TrackingMode.EXACT,
            baseUnit = UnitType.GRAM,
            category = id.aktiadi.semi.core.model.IngredientCategory.VEGETABLES,
        )
        inventory.ingredientsFlow.value = inventory.ingredientsFlow.value + carrot
        advanceUntilIdle()

        vm.onIntent(FridgeIntent.SelectCategory(id.aktiadi.semi.core.model.IngredientCategory.VEGETABLES))
        assertEquals(listOf("Carrot"), vm.state.value.visibleIngredients.map { it.name })
        vm.onIntent(FridgeIntent.SelectCategory(null))
        assertEquals(2, vm.state.value.visibleIngredients.size)

        val detailVm = IngredientDetailViewModel(session, households, inventory, FakePhotoStorage(), analytics) { today }
        detailVm.onIntent(IngredientDetailIntent.Load(carrot.id))
        advanceUntilIdle()
        detailVm.onIntent(
            IngredientDetailIntent.UpdateIngredient(
                name = "Baby Carrot",
                defaultZone = StorageZone.FRIDGE,
                lowStockThresholdText = "",
                usualPackQtyText = "",
                usualPackUnit = UnitType.GRAM,
                category = id.aktiadi.semi.core.model.IngredientCategory.FRUITS,
            ),
        )
        advanceUntilIdle()
        assertEquals(id.aktiadi.semi.core.model.IngredientCategory.FRUITS, inventory.lastUpdatedIngredient?.category)
    }

    @Test
    fun fridgeTogglesWidgetPinAndFiltersPinnedItemsWithoutPii() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val households = FakeHouseholdRepo(MemberRole.OWNER)
        val inventory = FakeInventoryRepo()
        val analytics = FakeAnalytics()
        val pinnedVersion = kotlinx.coroutines.flow.MutableStateFlow(0L)
        val pinnedMap = mutableMapOf<HouseholdId, Set<IngredientId>>()
        val widgetStore = object : WidgetSnapshotStore {
            override val pinnedVersion: kotlinx.coroutines.flow.StateFlow<Long> = pinnedVersion
            override fun getPinnedIds(householdId: HouseholdId): Set<IngredientId> = pinnedMap[householdId].orEmpty()
            override fun togglePin(householdId: HouseholdId, ingredientId: IngredientId): Set<IngredientId> {
                val next = pinnedMap[householdId].orEmpty().toMutableSet()
                if (!next.add(ingredientId)) next.remove(ingredientId)
                pinnedMap[householdId] = next
                pinnedVersion.value++
                return next
            }
            override fun loadSnapshot(): WidgetStockSnapshot? = null
            override fun saveSnapshot(snapshot: WidgetStockSnapshot?) = Unit
            override fun clearOnSignOut() = Unit
        }
        inventory.ingredientsFlow.value = listOf(
            Ingredient(IngredientId("egg"), "Eggs", StorageZone.FRIDGE, TrackingMode.EXACT, UnitType.PIECE, cachedTotalQty = 6.0),
            Ingredient(IngredientId("milk"), "Milk", StorageZone.FRIDGE, TrackingMode.EXACT, UnitType.MILLILITER, cachedTotalQty = 500.0),
        )
        val vm = FridgeViewModel(session, households, inventory, FakePhotoStorage(), analytics, widgetSnapshotStore = widgetStore)
        advanceUntilIdle()

        vm.onIntent(FridgeIntent.ToggleWidgetPin(IngredientId("milk")))
        advanceUntilIdle()
        assertEquals(setOf(IngredientId("milk")), vm.state.value.pinnedIngredientIds)

        vm.onIntent(FridgeIntent.ToggleStatusFilter(FridgeStatusFilter.PINNED))
        assertEquals(listOf(IngredientId("milk")), vm.state.value.visibleIngredients.map { it.id })
        assertTrue(analytics.events.any { it.first == "widget_pin_toggled" && it.second["pinned"] == "true" })
        assertTrue(analytics.events.none { (_, p) -> p.values.any { it.toString().contains("Milk") } })
    }

    @Test
    fun fridgeAutoLinksExistingItemsAndPreventsDuplicateCanonicalLink() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val households = FakeHouseholdRepo(MemberRole.OWNER)
        val inventory = FakeInventoryRepo()
        val analytics = FakeAnalytics()
        inventory.ingredientsFlow.value = listOf(
            Ingredient(
                id = IngredientId("g1"),
                name = "Bawang putih",
                defaultZone = StorageZone.PANTRY,
                trackingMode = TrackingMode.EXACT,
                baseUnit = UnitType.GRAM,
                category = id.aktiadi.semi.core.model.IngredientCategory.VEGETABLES,
            ),
            Ingredient(
                id = IngredientId("g2"),
                name = "Garlic powder",
                defaultZone = StorageZone.PANTRY,
                trackingMode = TrackingMode.EXACT,
                baseUnit = UnitType.GRAM,
                category = id.aktiadi.semi.core.model.IngredientCategory.SEASONING_SAUCE,
            ),
        )
        val vm = FridgeViewModel(session, households, inventory, FakePhotoStorage(), analytics)
        advanceUntilIdle()

        assertEquals(2, vm.state.value.autoLinkableCount)
        vm.onIntent(FridgeIntent.AutoLinkExistingIngredients)
        advanceUntilIdle()

        assertEquals(
            id.aktiadi.semi.core.model.CanonicalIngredientId("garlic__fresh_whole"),
            inventory.lastBulkLinks[IngredientId("g1")]?.first,
        )
        assertEquals(
            id.aktiadi.semi.core.model.CanonicalIngredientId("garlic__powder"),
            inventory.lastBulkLinks[IngredientId("g2")]?.first,
        )
        assertEquals(0, vm.state.value.autoLinkableCount)
        assertTrue(analytics.events.any { it.first == "ingredients_auto_linked" && it.second["count"] == "2" })

        // Trying to add "Garlic" linked to garlic__fresh_whole should be rejected
        vm.onIntent(
            FridgeIntent.CreateIngredient(
                name = "Garlic",
                defaultZone = StorageZone.PANTRY,
                trackingMode = TrackingMode.EXACT,
                baseUnit = UnitType.GRAM,
                stapleLevel = StapleLevel.FULL,
                lowStockThresholdText = "",
                usualPackQtyText = "",
                usualPackUnit = UnitType.GRAM,
                hasInitialBatch = false,
                initialQtyText = "",
                initialUnit = UnitType.GRAM,
                initialExpiryText = "",
                category = id.aktiadi.semi.core.model.IngredientCategory.VEGETABLES,
                form = id.aktiadi.semi.core.model.IngredientForm.FRESH_WHOLE,
                canonicalIngredientId = id.aktiadi.semi.core.model.CanonicalIngredientId("garlic__fresh_whole"),
            ),
        )
        advanceUntilIdle()
        assertTrue(vm.state.value.errorMessage?.contains("Bawang putih") == true)
    }

    @Test
    fun setStapleLevelAutoOpenBackupShowsInfoMessageOnFridgeAndDetail() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val inventory = FakeInventoryRepo()
        val oil = Ingredient(
            id = IngredientId("oil"),
            name = "Olive Oil",
            defaultZone = StorageZone.PANTRY,
            trackingMode = TrackingMode.LEVEL,
            baseUnit = UnitType.MILLILITER,
            cachedTotalQty = 2000.0,
            activeBatchCount = 2,
            stapleLevel = StapleLevel.LOW,
        )
        inventory.ingredientsFlow.value = listOf(oil)
        inventory.nextStapleResult = StapleLevelChangeResult(
            appliedLevel = StapleLevel.FULL,
            openedNextBackup = true,
            remainingBatchCount = 1,
            remainingTotalBaseQty = 1000.0,
            consumedBatchId = BatchId("b-1"),
        )
        val fridgeVm = FridgeViewModel(session, FakeHouseholdRepo(), inventory, FakePhotoStorage()) { today }
        advanceUntilIdle()
        fridgeVm.onIntent(FridgeIntent.SetStapleLevel(oil, StapleLevel.OUT))
        advanceUntilIdle()
        assertEquals(
            "Finished open Olive Oil — opened next backup (last container).",
            fridgeVm.state.value.infoMessage,
        )

        inventory.nextStapleResult = StapleLevelChangeResult(
            appliedLevel = StapleLevel.FULL,
            openedNextBackup = true,
            remainingBatchCount = 2,
            remainingTotalBaseQty = 1000.0,
            consumedBatchId = BatchId("b-2"),
        )
        val detailVm = IngredientDetailViewModel(session, FakeHouseholdRepo(), inventory, FakePhotoStorage()) { today }
        advanceUntilIdle()
        detailVm.onIntent(IngredientDetailIntent.Load(IngredientId("oil")))
        advanceUntilIdle()
        detailVm.onIntent(IngredientDetailIntent.SetStapleLevel(StapleLevel.OUT))
        advanceUntilIdle()
        assertEquals(
            "Finished open container — opened next backup (1 backup left).",
            detailVm.state.value.message,
        )
    }

    @Test
    fun fridgeDuplicateHintComputesPairsAndDismisses() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val inventory = FakeInventoryRepo()
        inventory.ingredientsFlow.value = listOf(
            Ingredient(IngredientId("i1"), "Tomato", StorageZone.FRIDGE, TrackingMode.EXACT, UnitType.PIECE),
            Ingredient(IngredientId("i2"), "Tomatoes", StorageZone.FRIDGE, TrackingMode.EXACT, UnitType.PIECE),
            Ingredient(IngredientId("i3"), "Milk", StorageZone.FRIDGE, TrackingMode.EXACT, UnitType.MILLILITER),
        )
        val vm = FridgeViewModel(session, FakeHouseholdRepo(), inventory, FakePhotoStorage()) { today }
        advanceUntilIdle()
        assertEquals(1, vm.state.value.duplicatePairs.size)
        assertFalse(vm.state.value.dismissedDuplicateHint)
        vm.onIntent(FridgeIntent.DismissDuplicateHint)
        assertTrue(vm.state.value.dismissedDuplicateHint)
    }

    @Test
    fun detailMergeFlowsTransferPinEmitEffectsAndHandleErrors() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val inventory = FakeInventoryRepo()
        val target = Ingredient(IngredientId("t"), "Olive Oil", StorageZone.PANTRY, TrackingMode.LEVEL, UnitType.MILLILITER, stapleLevel = StapleLevel.FULL)
        val source = Ingredient(IngredientId("s"), "Oil", StorageZone.PANTRY, TrackingMode.EXACT, UnitType.MILLILITER, cachedTotalQty = 500.0)
        val unrelated = Ingredient(IngredientId("u"), "Egg", StorageZone.FRIDGE, TrackingMode.EXACT, UnitType.PIECE)
        inventory.ingredientsFlow.value = listOf(target, source, unrelated)

        val pinned = mutableSetOf(source.id)
        val pinVersion = MutableStateFlow(0L)
        val widgetStore = object : WidgetSnapshotStore {
            override val pinnedVersion = pinVersion
            override fun getPinnedIds(householdId: HouseholdId): Set<IngredientId> = pinned.toSet()
            override fun togglePin(householdId: HouseholdId, ingredientId: IngredientId): Set<IngredientId> {
                if (!pinned.add(ingredientId)) pinned.remove(ingredientId)
                pinVersion.value++
                return pinned.toSet()
            }
            override fun loadSnapshot(): WidgetStockSnapshot? = null
            override fun saveSnapshot(snapshot: WidgetStockSnapshot?) = Unit
            override fun clearOnSignOut() = Unit
        }
        val analytics = FakeAnalytics()
        val vm = IngredientDetailViewModel(
            sessionManager = session,
            householdRepository = FakeHouseholdRepo(),
            inventoryRepository = inventory,
            photoStorage = FakePhotoStorage(),
            analyticsTracker = analytics,
            widgetSnapshotStore = widgetStore,
        ) { today }
        val effects = mutableListOf<IngredientDetailEffect>()
        val job = launch { vm.effects.collect { effects.add(it) } }
        vm.onIntent(IngredientDetailIntent.Load(source.id))
        advanceUntilIdle()

        // Only same-UnitFamily partner is mergeable
        assertEquals(listOf(target.id), vm.state.value.mergeableIngredients.map { it.id })

        // Load preview then clear
        val preview = MergeIngredientPreview(
            target = target,
            source = source,
            batchCount = 1,
            recipeCount = 2,
            priceHistoryCount = 3,
            purchaseCount = 1,
            shoppingItemCount = 1,
            mergedTotalBaseQty = 500.0,
            mergedActiveBatchCount = 1,
            trackingModeChanged = true,
        )
        inventory.nextMergePreview = preview
        vm.onIntent(IngredientDetailIntent.LoadMergePreview(target.id, source.id))
        advanceUntilIdle()
        assertEquals(preview, vm.state.value.mergePreview)

        // Merge source into target -> transfers pin, logs zero-PII event, emits MergedIntoTarget
        inventory.nextMergeResult = MergeIngredientResult(
            targetId = target.id,
            sourceId = source.id,
            movedBatches = 1,
            updatedRecipes = 2,
            movedPriceHistory = 3,
            updatedPurchases = 1,
            mergedShoppingItems = 1,
            mergedTotalBaseQty = 500.0,
            mergedActiveBatchCount = 1,
        )
        vm.onIntent(IngredientDetailIntent.MergeIngredients(target.id, source.id))
        advanceUntilIdle()

        assertEquals(target.id to source.id, inventory.lastMergeRequest)
        assertEquals(setOf(target.id), pinned)
        assertTrue(effects.contains(IngredientDetailEffect.MergedIntoTarget(target.id)))
        val event = analytics.events.firstOrNull { it.first == "ingredient_merged" }
        assertNotNull(event)
        assertEquals("true", event.second["mode_changed"])
        assertTrue(event.second.values.none { it.toString().contains("Olive Oil") })

        // Merge other into currently open ingredient -> emits MergeCompletedInPlace
        vm.onIntent(IngredientDetailIntent.Load(target.id))
        advanceUntilIdle()
        vm.onIntent(IngredientDetailIntent.MergeIngredients(target.id, source.id))
        advanceUntilIdle()
        assertTrue(effects.contains(IngredientDetailEffect.MergeCompletedInPlace))

        // Failure path surfaces error message
        inventory.failMerge = AppError.Unknown("network fail")
        vm.onIntent(IngredientDetailIntent.LoadMergePreview(target.id, source.id))
        advanceUntilIdle()
        assertEquals("network fail", vm.state.value.errorMessage)
        job.cancel()
    }

    @Test
    fun levelContainerControlsSupportMultiAddSplitAndAdjust() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val inventory = FakeInventoryRepo()
        val milk = Ingredient(
            id = IngredientId("milk"),
            name = "Milk",
            defaultZone = StorageZone.FRIDGE,
            trackingMode = TrackingMode.LEVEL,
            baseUnit = UnitType.MILLILITER,
            cachedTotalQty = 2000.0,
            activeBatchCount = 1,
            stapleLevel = StapleLevel.FULL,
            usualPackQty = 1.0,
            usualPackUnit = UnitType.LITER,
        )
        val combinedBatch = StockBatch(BatchId("b-combined"), milk.id, StorageZone.FRIDGE, 2.0, UnitType.LITER)
        inventory.ingredientsFlow.value = listOf(milk)
        inventory.batchesFlow.value = listOf(combinedBatch)

        val analytics = FakeAnalytics()
        val detailVm = IngredientDetailViewModel(session, FakeHouseholdRepo(), inventory, FakePhotoStorage(), analytics) { today }
        val effects = mutableListOf<IngredientDetailEffect>()
        val job = launch { detailVm.effects.collect { effects.add(it) } }
        detailVm.onIntent(IngredientDetailIntent.Load(milk.id))
        advanceUntilIdle()

        // Invalid container counts fail validation
        detailVm.onIntent(
            IngredientDetailIntent.SaveBatch(
                editingBatch = null,
                zone = StorageZone.FRIDGE,
                qtyText = "1",
                unit = UnitType.LITER,
                expiryText = "",
                unitCostText = "",
                keepBarcodePhotoId = null,
                keepExpiryPhotoId = null,
                newBarcodeBytes = null,
                newExpiryBytes = null,
                countText = "0",
            ),
        )
        assertNotNull(detailVm.state.value.errorMessage)

        detailVm.onIntent(
            IngredientDetailIntent.SaveBatch(
                editingBatch = null,
                zone = StorageZone.FRIDGE,
                qtyText = "1",
                unit = UnitType.LITER,
                expiryText = "",
                unitCostText = "",
                keepBarcodePhotoId = null,
                keepExpiryPhotoId = null,
                newBarcodeBytes = null,
                newExpiryBytes = null,
                countText = "21",
            ),
        )
        assertNotNull(detailVm.state.value.errorMessage)

        // Multi-container add calls addBatches with count = 2
        detailVm.onIntent(
            IngredientDetailIntent.SaveBatch(
                editingBatch = null,
                zone = StorageZone.FRIDGE,
                qtyText = "1",
                unit = UnitType.LITER,
                expiryText = "",
                unitCostText = "",
                keepBarcodePhotoId = null,
                keepExpiryPhotoId = null,
                newBarcodeBytes = null,
                newExpiryBytes = null,
                countText = "2",
            ),
        )
        advanceUntilIdle()
        assertEquals(2, inventory.lastAddBatchesCount)
        assertEquals("Added 2 containers.", detailVm.state.value.message)

        // SplitBatch succeeds, emits BatchSplit, and logs zero-PII event
        detailVm.onIntent(IngredientDetailIntent.SplitBatch(combinedBatch.id, listOf(1.0, 1.0)))
        advanceUntilIdle()
        assertEquals(combinedBatch.id to listOf(1.0, 1.0), inventory.lastSplitRequest)
        assertEquals("Split into 2 containers.", detailVm.state.value.message)
        assertTrue(effects.contains(IngredientDetailEffect.BatchSplit))
        assertTrue(analytics.events.any { it.first == "batch_split" && it.second["parts"] == "2" })
        assertTrue(analytics.events.none { (_, p) -> p.values.any { it.toString().contains("Milk") } })

        // AdjustBatch works on LEVEL-mode ingredient
        detailVm.onIntent(IngredientDetailIntent.AdjustBatch(combinedBatch.id, "1", UnitType.LITER, isIncrease = false, isWaste = false, note = "Finished 1 pack"))
        advanceUntilIdle()
        assertEquals(Triple(-1.0, UnitType.LITER, StockEventType.ADJUST), inventory.lastAdjust)

        // Split failure surfaces error
        inventory.failSplit = AppError.Unknown("split failed")
        detailVm.onIntent(IngredientDetailIntent.SplitBatch(combinedBatch.id, listOf(1.0, 1.0)))
        advanceUntilIdle()
        assertEquals("split failed", detailVm.state.value.errorMessage)
        job.cancel()
    }

    @Test
    fun fridgeCreateLevelIngredientWithMultipleContainersPassesCount() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val inventory = FakeInventoryRepo()
        val fridgeVm = FridgeViewModel(session, FakeHouseholdRepo(), inventory, FakePhotoStorage()) { today }
        advanceUntilIdle()

        fridgeVm.onIntent(
            FridgeIntent.CreateIngredient(
                name = "Oat Milk",
                defaultZone = StorageZone.FRIDGE,
                trackingMode = TrackingMode.LEVEL,
                baseUnit = UnitType.MILLILITER,
                stapleLevel = StapleLevel.FULL,
                lowStockThresholdText = "",
                usualPackQtyText = "1",
                usualPackUnit = UnitType.LITER,
                hasInitialBatch = true,
                initialQtyText = "1",
                initialUnit = UnitType.LITER,
                initialExpiryText = "",
                initialCountText = "2",
            ),
        )
        advanceUntilIdle()

        val created = assertNotNull(inventory.lastCreated)
        assertEquals(TrackingMode.LEVEL, created.trackingMode)
        assertEquals(2, created.initialBatchCount)
        assertNotNull(created.initialBatch)
        assertEquals(1.0, created.initialBatch?.qty)
        assertEquals(UnitType.LITER, created.initialBatch?.unit)
    }

    @Test
    fun fridgeBiggerStepCustomAdjustAndClearAllStockWork() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val inventory = FakeInventoryRepo()
        val analytics = FakeAnalytics()
        val flour = Ingredient(
            id = IngredientId("flour"),
            name = "Flour",
            defaultZone = StorageZone.PANTRY,
            trackingMode = TrackingMode.EXACT,
            baseUnit = UnitType.GRAM,
            cachedTotalQty = 1000.0,
        )
        inventory.ingredientsFlow.value = listOf(flour)
        val vm = FridgeViewModel(session, FakeHouseholdRepo(), inventory, FakePhotoStorage(), analytics) { today }
        val effects = mutableListOf<FridgeEffect>()
        val job = launch { vm.effects.collect { effects.add(it) } }
        advanceUntilIdle()

        // Bigger step reduction (-500 g)
        vm.onIntent(FridgeIntent.QuickReduce(flour, amountBaseQty = 500.0))
        advanceUntilIdle()
        assertEquals(Triple(-500.0, UnitType.GRAM, StockEventType.ADJUST), inventory.lastAdjust)

        // Custom reduce validation error
        vm.onIntent(FridgeIntent.CustomAdjust(flour, "0", UnitType.GRAM, isWaste = false, note = ""))
        assertNotNull(vm.state.value.errorMessage)

        // Custom reduce success emits StockAdjusted
        vm.onIntent(FridgeIntent.CustomAdjust(flour, "1", UnitType.KILOGRAM, isWaste = false, note = "Baked bread"))
        advanceUntilIdle()
        assertEquals(Triple(-1.0, UnitType.KILOGRAM, StockEventType.ADJUST), inventory.lastAdjust)
        assertTrue(effects.contains(FridgeEffect.StockAdjusted))

        // Clear all stock calls repo, logs zero-PII event, and sets infoMessage
        vm.onIntent(FridgeIntent.ClearAllStock(flour))
        advanceUntilIdle()
        assertEquals(flour.id, inventory.clearedIngredientId)
        assertEquals("Cleared all stock for Flour.", vm.state.value.infoMessage)
        val clearedEvent = analytics.events.firstOrNull { it.first == "stock_cleared" }
        assertNotNull(clearedEvent)
        assertEquals("EXACT", clearedEvent.second["mode"])
        assertTrue(clearedEvent.second.values.none { it.toString().contains("Flour") })
        job.cancel()
    }

    @Test
    fun detailQuickReduceAndClearAllStockWorkAndHandleError() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val inventory = FakeInventoryRepo()
        val analytics = FakeAnalytics()
        val rice = Ingredient(
            id = IngredientId("rice"),
            name = "Rice",
            defaultZone = StorageZone.PANTRY,
            trackingMode = TrackingMode.EXACT,
            baseUnit = UnitType.GRAM,
            cachedTotalQty = 2000.0,
        )
        inventory.ingredientsFlow.value = listOf(rice)
        val vm = IngredientDetailViewModel(session, FakeHouseholdRepo(), inventory, FakePhotoStorage(), analytics) { today }
        vm.onIntent(IngredientDetailIntent.Load(rice.id))
        advanceUntilIdle()

        vm.onIntent(IngredientDetailIntent.QuickReduce(500.0))
        advanceUntilIdle()
        assertEquals(Triple(-500.0, UnitType.GRAM, StockEventType.ADJUST), inventory.lastAdjust)
        assertEquals("Reduced 500 g.", vm.state.value.message)

        vm.onIntent(IngredientDetailIntent.ClearAllStock)
        advanceUntilIdle()
        assertEquals(rice.id, inventory.clearedIngredientId)
        assertEquals("Cleared all stock.", vm.state.value.message)
        assertTrue(analytics.events.any { it.first == "stock_cleared" && it.second["mode"] == "EXACT" })

        inventory.failClearAll = AppError.Unknown("clear failed")
        vm.onIntent(IngredientDetailIntent.ClearAllStock)
        advanceUntilIdle()
        assertEquals("clear failed", vm.state.value.errorMessage)
    }
}

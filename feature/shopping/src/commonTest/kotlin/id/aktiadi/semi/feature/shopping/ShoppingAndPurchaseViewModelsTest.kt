package id.aktiadi.semi.feature.shopping

import id.aktiadi.semi.core.domain.AnalyticsTracker
import id.aktiadi.semi.core.domain.AppError
import id.aktiadi.semi.core.domain.AppResult
import id.aktiadi.semi.core.domain.CanonicalIngredientRepository
import id.aktiadi.semi.core.domain.CreateIngredientInput
import id.aktiadi.semi.core.domain.NoOpCanonicalIngredientRepository
import id.aktiadi.semi.core.domain.CreateStoreInput
import id.aktiadi.semi.core.domain.ErrorReporter
import id.aktiadi.semi.core.domain.HouseholdRepository
import id.aktiadi.semi.core.domain.InMemorySessionManager
import id.aktiadi.semi.core.domain.InventoryRepository
import id.aktiadi.semi.core.domain.LogPurchaseInput
import id.aktiadi.semi.core.domain.LogPurchaseLineInput
import id.aktiadi.semi.core.domain.NoOpInventoryRepository
import id.aktiadi.semi.core.domain.PhotoStorage
import id.aktiadi.semi.core.domain.PurchaseRepository
import id.aktiadi.semi.core.domain.SessionManager
import id.aktiadi.semi.core.domain.ShoppingListPlannerUseCase
import id.aktiadi.semi.core.domain.ShoppingListRepository
import id.aktiadi.semi.core.model.Household
import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.HouseholdInvite
import id.aktiadi.semi.core.model.HouseholdMember
import id.aktiadi.semi.core.model.Ingredient
import id.aktiadi.semi.core.model.IngredientId
import id.aktiadi.semi.core.model.MemberRole
import id.aktiadi.semi.core.model.PhotoId
import id.aktiadi.semi.core.model.PhotoOwnerType
import id.aktiadi.semi.core.model.PriceHistoryEntry
import id.aktiadi.semi.core.model.PriceMode
import id.aktiadi.semi.core.model.Purchase
import id.aktiadi.semi.core.model.PurchaseId
import id.aktiadi.semi.core.model.PurchaseLineItem
import id.aktiadi.semi.core.model.PurchaseTaxMode
import id.aktiadi.semi.core.model.ShoppingItemId
import id.aktiadi.semi.core.model.ShoppingListConfig
import id.aktiadi.semi.core.model.ShoppingListItem
import id.aktiadi.semi.core.model.ShoppingPriority
import id.aktiadi.semi.core.model.StorageZone
import id.aktiadi.semi.core.model.Store
import id.aktiadi.semi.core.model.StoreId
import id.aktiadi.semi.core.model.TrackingMode
import id.aktiadi.semi.core.model.UnitType
import id.aktiadi.semi.core.model.UserId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ShoppingAndPurchaseViewModelsTest {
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
        val homes = MutableStateFlow(listOf(Household(HouseholdId("h1"), "Kitchen", "JPY", memberIds = listOf("u1"))))
        val members = MutableStateFlow(listOf(HouseholdMember(UserId("u1"), "Chef", role)))
        override fun observeHouseholds(userId: UserId): Flow<List<Household>> = homes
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

    private class FakePhotoStorage : PhotoStorage {
        var seq = 0
        var failOnOwnerType: PhotoOwnerType? = null
        val savedOwners = mutableListOf<PhotoOwnerType>()
        val deletedIds = mutableListOf<PhotoId>()
        override suspend fun savePhoto(householdId: HouseholdId, ownerType: PhotoOwnerType, ownerEntityId: String, mimeType: String, bytes: ByteArray): AppResult<PhotoId> {
            if (failOnOwnerType == ownerType) {
                return AppResult.Failure(AppError.OfflineRequired("Upload failed"))
            }
            seq++
            savedOwners.add(ownerType)
            return AppResult.Success(PhotoId("photo-$seq"))
        }
        override suspend fun getPhoto(householdId: HouseholdId, photoId: PhotoId) = AppResult.Success(byteArrayOf(1, 2, 3))
        override suspend fun deletePhoto(householdId: HouseholdId, photoId: PhotoId): AppResult<Unit> {
            deletedIds.add(photoId)
            return AppResult.Success(Unit)
        }
    }

    private class FakePurchaseRepo : PurchaseRepository {
        val storesFlow = MutableStateFlow<List<Store>>(emptyList())
        val purchasesFlow = MutableStateFlow<List<Purchase>>(emptyList())
        var lastLogged: LogPurchaseInput? = null
        var lastUpdated: Triple<PurchaseId, LogPurchaseInput, Boolean>? = null
        var lastDeleted: Pair<PurchaseId, Boolean>? = null
        var failLog: AppError? = null
        var failUpdate: AppError? = null

        override fun observeStores(householdId: HouseholdId): Flow<List<Store>> = storesFlow
        override suspend fun createStore(householdId: HouseholdId, input: CreateStoreInput): AppResult<Store> {
            val s = Store(StoreId("s-${storesFlow.value.size + 1}"), input.name.trim(), input.address)
            storesFlow.value = storesFlow.value + s
            return AppResult.Success(s)
        }
        override fun observePurchases(householdId: HouseholdId): Flow<List<Purchase>> = purchasesFlow
        override fun observePurchase(householdId: HouseholdId, purchaseId: PurchaseId): Flow<Purchase?> =
            purchasesFlow.map { list -> list.firstOrNull { it.id == purchaseId } }
        override fun observePriceHistory(householdId: HouseholdId, ingredientId: IngredientId): Flow<List<PriceHistoryEntry>> =
            MutableStateFlow(emptyList())
        override suspend fun logPurchase(householdId: HouseholdId, input: LogPurchaseInput): AppResult<Purchase> {
            failLog?.let { return AppResult.Failure(it) }
            lastLogged = input
            val p = Purchase(
                id = PurchaseId("p-1"),
                storeId = input.storeId,
                storeName = input.storeName,
                purchasedAtEpochMillis = input.purchasedAtEpochMillis,
                totalMinor = input.lineItems.sumOf { it.totalPriceMinor },
                currencyCode = input.currencyCode,
                receiptPhotoIds = input.receiptPhotoIds,
            )
            purchasesFlow.value = listOf(p)
            return AppResult.Success(p)
        }
        override suspend fun updatePurchase(
            householdId: HouseholdId,
            purchaseId: PurchaseId,
            input: LogPurchaseInput,
            syncLinkedBatches: Boolean,
        ): AppResult<Purchase> {
            failUpdate?.let { return AppResult.Failure(it) }
            lastUpdated = Triple(purchaseId, input, syncLinkedBatches)
            val p = Purchase(
                id = purchaseId,
                storeId = input.storeId,
                storeName = input.storeName,
                purchasedAtEpochMillis = input.purchasedAtEpochMillis,
                totalMinor = input.lineItems.sumOf { it.totalPriceMinor },
                currencyCode = input.currencyCode,
                receiptPhotoIds = input.receiptPhotoIds,
            )
            purchasesFlow.value = listOf(p)
            return AppResult.Success(p)
        }
        override suspend fun deletePurchase(householdId: HouseholdId, purchaseId: PurchaseId, removeLinkedBatches: Boolean): AppResult<Unit> {
            lastDeleted = purchaseId to removeLinkedBatches
            purchasesFlow.value = purchasesFlow.value.filterNot { it.id == purchaseId }
            return AppResult.Success(Unit)
        }
    }

    private class FakeInventoryRepo : InventoryRepository by NoOpInventoryRepository {
        val ingredientsFlow = MutableStateFlow<List<Ingredient>>(emptyList())
        var lastCreated: CreateIngredientInput? = null
        override fun observeIngredients(householdId: HouseholdId): Flow<List<Ingredient>> = ingredientsFlow
        override suspend fun createIngredient(householdId: HouseholdId, input: CreateIngredientInput): AppResult<Ingredient> {
            lastCreated = input
            val ing = Ingredient(
                id = IngredientId("ing-new"),
                name = input.name,
                defaultZone = input.defaultZone,
                trackingMode = input.trackingMode,
                baseUnit = input.baseUnit,
                category = input.category,
                canonicalIngredientId = input.canonicalIngredientId,
                form = input.form,
                lowStockThreshold = input.lowStockThreshold,
                usualPackQty = input.usualPackQty,
                usualPackUnit = input.usualPackUnit,
                nutritionPer100Unit = input.nutritionPer100Unit,
            )
            ingredientsFlow.value = ingredientsFlow.value + ing
            return AppResult.Success(ing)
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
        override fun setUserId(userId: String?) = Unit
        override fun setCustomKey(key: String, value: String) = Unit
        override fun log(message: String) = Unit
        override fun recordNonFatal(throwable: Throwable, context: Map<String, String>) = Unit
    }

    private class FakeShoppingListRepo : ShoppingListRepository {
        val configFlow = MutableStateFlow(ShoppingListConfig())
        val itemsFlow = MutableStateFlow<List<ShoppingListItem>>(emptyList())
        val deletedIds = mutableListOf<ShoppingItemId>()
        var failUpdateConfig: AppError? = null
        var failDeleteItems: AppError? = null
        private var seq = 1

        override fun observeConfig(householdId: HouseholdId): Flow<ShoppingListConfig> = configFlow
        override fun observeItems(householdId: HouseholdId): Flow<List<ShoppingListItem>> = itemsFlow
        override suspend fun getConfigOnce(householdId: HouseholdId) = AppResult.Success(configFlow.value)
        override suspend fun getItemsOnce(householdId: HouseholdId) = AppResult.Success(itemsFlow.value)
        override suspend fun updateConfig(householdId: HouseholdId, config: ShoppingListConfig): AppResult<Unit> {
            failUpdateConfig?.let { return AppResult.Failure(it) }
            configFlow.value = config
            return AppResult.Success(Unit)
        }
        override suspend fun upsertItem(householdId: HouseholdId, item: ShoppingListItem): AppResult<ShoppingListItem> {
            val saved = if (item.id.value.isBlank()) item.copy(id = ShoppingItemId("si-${seq++}")) else item
            itemsFlow.value = itemsFlow.value.filterNot { it.id == saved.id } + saved
            return AppResult.Success(saved)
        }
        override suspend fun upsertItems(householdId: HouseholdId, items: List<ShoppingListItem>): AppResult<Unit> {
            val saved = items.map { item ->
                if (item.id.value.isBlank()) item.copy(id = ShoppingItemId("si-${seq++}")) else item
            }
            val savedIds = saved.map { it.id }.toSet()
            itemsFlow.value = itemsFlow.value.filterNot { it.id in savedIds } + saved
            return AppResult.Success(Unit)
        }
        override suspend fun toggleChecked(householdId: HouseholdId, itemId: ShoppingItemId, checked: Boolean): AppResult<Unit> {
            itemsFlow.value = itemsFlow.value.map { if (it.id == itemId) it.copy(checked = checked) else it }
            return AppResult.Success(Unit)
        }
        override suspend fun uncheckItems(householdId: HouseholdId, itemIds: List<ShoppingItemId>): AppResult<Unit> {
            val ids = itemIds.toSet()
            itemsFlow.value = itemsFlow.value.map { if (it.id in ids) it.copy(checked = false) else it }
            return AppResult.Success(Unit)
        }
        override suspend fun updatePriority(householdId: HouseholdId, itemId: ShoppingItemId, priority: ShoppingPriority): AppResult<Unit> {
            itemsFlow.value = itemsFlow.value.map { if (it.id == itemId) it.copy(priority = priority) else it }
            return AppResult.Success(Unit)
        }
        override suspend fun deleteItem(householdId: HouseholdId, itemId: ShoppingItemId): AppResult<Unit> {
            deletedIds.add(itemId)
            itemsFlow.value = itemsFlow.value.filterNot { it.id == itemId }
            return AppResult.Success(Unit)
        }
        override suspend fun deleteItems(householdId: HouseholdId, itemIds: List<ShoppingItemId>): AppResult<Unit> {
            failDeleteItems?.let { return AppResult.Failure(it) }
            deletedIds.addAll(itemIds)
            val ids = itemIds.toSet()
            itemsFlow.value = itemsFlow.value.filterNot { it.id in ids }
            return AppResult.Success(Unit)
        }
    }

    @Test
    fun logPurchaseCreatesStoreInlineIngredientAndLogsWithReceipts() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val households = FakeHouseholdRepo()
        val inventory = FakeInventoryRepo()
        val purchases = FakePurchaseRepo()
        val photos = FakePhotoStorage()
        val analytics = FakeAnalytics()

        val vm = LogPurchaseViewModel(session, households, inventory, purchases, photos, analytics) { today }
        advanceUntilIdle()

        vm.onIntent(LogPurchaseIntent.CreateStoreInline("Gyomu Super", "Tokyo"))
        advanceUntilIdle()
        assertEquals("Gyomu Super", vm.state.value.selectedStore?.name)

        vm.onIntent(LogPurchaseIntent.CreateIngredientInline("Milk", StorageZone.FRIDGE, UnitType.MILLILITER, TrackingMode.EXACT))
        advanceUntilIdle()
        assertTrue(inventory.ingredientsFlow.value.any { it.name == "Milk" })

        vm.onIntent(
            LogPurchaseIntent.AddLineItem(
                LogPurchaseLineInput(
                    ingredientId = IngredientId("ing-new"),
                    ingredientName = "Milk",
                    totalPriceMinor = 420L,
                    packQty = 1.0,
                    unit = UnitType.LITER,
                    packCount = 2,
                    splitBatches = true,
                ),
            ),
        )
        vm.onIntent(LogPurchaseIntent.AddReceiptPhoto(byteArrayOf(1, 2, 3)))
        vm.onIntent(LogPurchaseIntent.SavePurchase)
        advanceUntilIdle()

        val logged = assertNotNull(purchases.lastLogged)
        assertEquals("Gyomu Super", logged.storeName)
        assertEquals(1, logged.receiptPhotoIds.size)
        assertEquals(true, logged.lineItems.first().splitBatches)
        assertTrue(analytics.events.any { it.first == "purchase_logged" })
        // Ensure zero PII (no store/ingredient name) in analytics params
        assertTrue(analytics.events.none { (_, p) -> p.values.any { it.toString().contains("Gyomu") || it.toString().contains("Milk") } })
    }

    @Test
    fun logPurchaseRollsBackUploadedPhotosOnFailure() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val purchases = FakePurchaseRepo().apply { failLog = AppError.OfflineRequired("Offline") }
        val photos = FakePhotoStorage()
        val vm = LogPurchaseViewModel(session, FakeHouseholdRepo(), FakeInventoryRepo(), purchases, photos) { today }
        advanceUntilIdle()

        vm.onIntent(
            LogPurchaseIntent.AddLineItem(
                LogPurchaseLineInput(IngredientId("i1"), "Eggs", 250L, 10.0, UnitType.PIECE),
            ),
        )
        vm.onIntent(LogPurchaseIntent.AddReceiptPhoto(byteArrayOf(4, 5, 6)))
        vm.onIntent(LogPurchaseIntent.SavePurchase)
        advanceUntilIdle()

        assertEquals(listOf(PhotoId("photo-1")), photos.deletedIds)
        assertNotNull(vm.state.value.errorMessage)
    }

    @Test
    fun logPurchaseUpdatesDraftLineAndUploadsPerItemPhotos() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val purchases = FakePurchaseRepo()
        val photos = FakePhotoStorage()
        val vm = LogPurchaseViewModel(session, FakeHouseholdRepo(), FakeInventoryRepo(), purchases, photos) { today }
        advanceUntilIdle()

        val initialLine = LogPurchaseLineInput(IngredientId("i1"), "Milk", 500L, 1.0, UnitType.LITER)
        vm.onIntent(LogPurchaseIntent.AddLineItem(initialLine))
        // Out-of-bounds update is a safe no-op
        vm.onIntent(LogPurchaseIntent.UpdateLineItem(5, initialLine.copy(totalPriceMinor = 999L)))
        assertEquals(500L, vm.state.value.draftLines.single().totalPriceMinor)

        // Update price and attach barcode + expiry photos
        val updatedLine = initialLine.copy(totalPriceMinor = 400L)
        vm.onIntent(
            LogPurchaseIntent.UpdateLineItem(
                index = 0,
                line = updatedLine,
                barcodePhotoBytes = byteArrayOf(10, 20),
                expiryPhotoBytes = byteArrayOf(30, 40),
            ),
        )
        assertEquals(400L, vm.state.value.draftLines.single().totalPriceMinor)
        assertNotNull(vm.state.value.photosForLine(0).barcodeBytes)
        assertNotNull(vm.state.value.photosForLine(0).expiryBytes)

        vm.onIntent(LogPurchaseIntent.SavePurchase)
        advanceUntilIdle()

        val logged = assertNotNull(purchases.lastLogged)
        assertEquals(400L, logged.lineItems.single().totalPriceMinor)
        assertEquals(PhotoId("photo-1"), logged.lineItems.single().barcodePhotoId)
        assertEquals(PhotoId("photo-2"), logged.lineItems.single().expiryPhotoId)
        assertEquals(listOf(PhotoOwnerType.BATCH_BARCODE, PhotoOwnerType.BATCH_EXPIRY), photos.savedOwners)
        assertTrue(logged.receiptPhotoIds.isEmpty())
        assertTrue(vm.state.value.draftLinePhotos.isEmpty())
    }

    @Test
    fun logPurchaseRollsBackReceiptAndPerItemPhotosOnFailure() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val purchases = FakePurchaseRepo().apply { failLog = AppError.OfflineRequired("Offline") }
        val photos = FakePhotoStorage()
        val vm = LogPurchaseViewModel(session, FakeHouseholdRepo(), FakeInventoryRepo(), purchases, photos) { today }
        advanceUntilIdle()

        vm.onIntent(
            LogPurchaseIntent.AddLineItem(
                line = LogPurchaseLineInput(IngredientId("i1"), "Yogurt", 300L, 400.0, UnitType.GRAM),
                barcodePhotoBytes = byteArrayOf(7, 8),
                expiryPhotoBytes = byteArrayOf(9, 10),
            ),
        )
        vm.onIntent(LogPurchaseIntent.AddReceiptPhoto(byteArrayOf(1, 2)))
        vm.onIntent(LogPurchaseIntent.SavePurchase)
        advanceUntilIdle()

        assertEquals(
            listOf(PhotoId("photo-1"), PhotoId("photo-2"), PhotoId("photo-3")),
            photos.deletedIds,
        )
        assertEquals(
            listOf(PhotoOwnerType.PURCHASE_RECEIPT, PhotoOwnerType.BATCH_BARCODE, PhotoOwnerType.BATCH_EXPIRY),
            photos.savedOwners,
        )
        assertNotNull(vm.state.value.errorMessage)
    }

    @Test
    fun logPurchaseRollsBackWhenExpiryPhotoUploadFailsAndAlignsPhotosOnRemoveAndSwitch() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val households = FakeHouseholdRepo().apply {
            homes.value = listOf(
                Household(HouseholdId("h1"), "Kitchen", "JPY", memberIds = listOf("u1")),
                Household(HouseholdId("h2"), "Cabin", "JPY", memberIds = listOf("u1")),
            )
        }
        val photos = FakePhotoStorage().apply { failOnOwnerType = PhotoOwnerType.BATCH_EXPIRY }
        val vm = LogPurchaseViewModel(session, households, FakeInventoryRepo(), FakePurchaseRepo(), photos) { today }
        advanceUntilIdle()

        vm.onIntent(
            LogPurchaseIntent.AddLineItem(
                line = LogPurchaseLineInput(IngredientId("i1"), "Butter", 350L, 200.0, UnitType.GRAM),
                barcodePhotoBytes = byteArrayOf(1),
            ),
        )
        vm.onIntent(
            LogPurchaseIntent.AddLineItem(
                line = LogPurchaseLineInput(IngredientId("i2"), "Cheese", 450L, 150.0, UnitType.GRAM),
                barcodePhotoBytes = byteArrayOf(2),
                expiryPhotoBytes = byteArrayOf(3),
            ),
        )
        // Removing item 0 shifts item 1's photos to index 0
        vm.onIntent(LogPurchaseIntent.RemoveLineItem(0))
        assertEquals("Cheese", vm.state.value.draftLines.single().ingredientName)
        assertTrue(byteArrayOf(2).contentEquals(vm.state.value.photosForLine(0).barcodeBytes))
        assertTrue(byteArrayOf(3).contentEquals(vm.state.value.photosForLine(0).expiryBytes))

        // Saving fails on expiry upload; already-uploaded barcode photo must roll back
        vm.onIntent(LogPurchaseIntent.SavePurchase)
        advanceUntilIdle()
        assertEquals(listOf(PhotoId("photo-1")), photos.deletedIds)
        assertNotNull(vm.state.value.errorMessage)

        // Switching household clears draftLines and draftLinePhotos
        session.setActiveHousehold(HouseholdId("h2"))
        advanceUntilIdle()
        assertTrue(vm.state.value.draftLines.isEmpty())
        assertTrue(vm.state.value.draftLinePhotos.isEmpty())
    }

    @Test
    fun purchaseDetailDeletesWithRemoveBatchesFlag() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val purchases = FakePurchaseRepo()
        purchases.purchasesFlow.value = listOf(Purchase(PurchaseId("p1"), storeName = "Aeon", purchasedAtEpochMillis = 1000L, totalMinor = 500L))
        val analytics = FakeAnalytics()

        val vm = PurchaseDetailViewModel(session, FakeHouseholdRepo(), purchases, analytics)
        vm.onIntent(PurchaseDetailIntent.Load(PurchaseId("p1")))
        advanceUntilIdle()

        vm.onIntent(PurchaseDetailIntent.DeletePurchase(removeLinkedBatches = false))
        advanceUntilIdle()

        assertEquals(PurchaseId("p1") to false, purchases.lastDeleted)
        assertTrue(analytics.events.any { it.first == "purchase_deleted" && it.second["removed_batches"] == "false" })
    }

    @Test
    fun logPurchaseLoadForEditPopulatesAndUpdatesPreservingExistingPhotos() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val purchases = FakePurchaseRepo()
        val store = Store(StoreId("s1"), "Aeon")
        purchases.storesFlow.value = listOf(store)
        val existingLine = PurchaseLineItem(
            ingredientId = IngredientId("i1"),
            totalPriceMinor = 420L,
            quantity = 2.0,
            unit = UnitType.LITER,
            packCount = 2,
            unitCostMinor = 210L,
            ingredientName = "Milk",
            packQty = 1.0,
            expiryDate = LocalDate(2027, 1, 5),
            zone = StorageZone.FRIDGE,
            splitBatches = true,
            barcodePhotoId = PhotoId("saved-bc"),
            expiryPhotoId = PhotoId("saved-exp"),
        )
        val existingPurchase = Purchase(
            id = PurchaseId("p-edit"),
            storeId = store.id,
            storeName = "Aeon",
            purchasedAtEpochMillis = 1_798_200_000_000L, // 2026-12-25
            totalMinor = 420L,
            currencyCode = "USD",
            lineItems = listOf(existingLine),
            receiptPhotoIds = listOf(PhotoId("saved-r1")),
        )
        purchases.purchasesFlow.value = listOf(existingPurchase)
        val photos = FakePhotoStorage()
        val analytics = FakeAnalytics()

        val vm = LogPurchaseViewModel(session, FakeHouseholdRepo(), FakeInventoryRepo(), purchases, photos, analytics) { today }
        advanceUntilIdle()
        vm.onIntent(LogPurchaseIntent.LoadForEdit(PurchaseId("p-edit")))
        advanceUntilIdle()

        val loaded = vm.state.value
        assertEquals(PurchaseId("p-edit"), loaded.editingPurchaseId)
        assertEquals("USD", loaded.currencyCode)
        assertEquals(store, loaded.selectedStore)
        assertEquals("Aeon", loaded.customStoreName)
        assertEquals(listOf(PhotoId("saved-r1")), loaded.existingReceiptPhotoIds)
        assertEquals(true, loaded.draftLines.single().splitBatches)
        assertEquals(PhotoId("saved-bc"), loaded.draftLines.single().barcodePhotoId)
        assertEquals(PhotoId("saved-exp"), loaded.draftLines.single().expiryPhotoId)

        // Defaults safely to syncLinkedBatches = false on edit
        assertEquals(false, loaded.syncLinkedBatches)

        // Update price, add one new receipt photo, replace barcode photo, keep expiry photo
        vm.onIntent(
            LogPurchaseIntent.UpdateLineItem(
                index = 0,
                line = loaded.draftLines.single().copy(totalPriceMinor = 380L, barcodePhotoId = null),
                barcodePhotoBytes = byteArrayOf(7, 8, 9),
            ),
        )
        vm.onIntent(LogPurchaseIntent.SetSyncLinkedBatches(true))
        vm.onIntent(LogPurchaseIntent.AddReceiptPhoto(byteArrayOf(1, 2, 3)))
        vm.onIntent(LogPurchaseIntent.SavePurchase)
        advanceUntilIdle()

        val (updatedId, updatedInput, syncFlag) = assertNotNull(purchases.lastUpdated)
        assertEquals(PurchaseId("p-edit"), updatedId)
        assertEquals(true, syncFlag)
        assertEquals("USD", updatedInput.currencyCode)
        assertEquals(380L, updatedInput.lineItems.single().totalPriceMinor)
        assertEquals(PhotoId("photo-2"), updatedInput.lineItems.single().barcodePhotoId)
        assertEquals(PhotoId("saved-exp"), updatedInput.lineItems.single().expiryPhotoId)
        assertEquals(listOf(PhotoId("saved-r1"), PhotoId("photo-1")), updatedInput.receiptPhotoIds)
        assertEquals(listOf(PhotoOwnerType.PURCHASE_RECEIPT, PhotoOwnerType.BATCH_BARCODE), photos.savedOwners)
        assertTrue(analytics.events.any { it.first == "purchase_updated" && it.second["sync_batches"] == "true" })
        assertTrue(analytics.events.none { (_, p) -> p.values.any { it.toString().contains("Aeon") || it.toString().contains("Milk") } })
    }

    @Test
    fun logPurchaseEditEnforcesReceiptCapAndRollsBackOnlyNewPhotosOnFailure() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val purchases = FakePurchaseRepo().apply { failUpdate = AppError.OfflineRequired("Offline") }
        purchases.purchasesFlow.value = listOf(
            Purchase(
                id = PurchaseId("p-cap"),
                storeName = "Market",
                purchasedAtEpochMillis = 1_798_200_000_000L,
                totalMinor = 500L,
                currencyCode = "JPY",
                lineItems = listOf(
                    PurchaseLineItem(
                        ingredientId = IngredientId("i1"),
                        totalPriceMinor = 500L,
                        quantity = 1.0,
                        unit = UnitType.PIECE,
                        unitCostMinor = 500L,
                        ingredientName = "Apple",
                        barcodePhotoId = PhotoId("saved-bc"),
                    ),
                ),
                receiptPhotoIds = listOf(
                    PhotoId("r1"),
                    PhotoId("r2"),
                    PhotoId("r3"),
                    PhotoId("r4"),
                    PhotoId("r5"),
                ),
            ),
        )
        val photos = FakePhotoStorage()
        val vm = LogPurchaseViewModel(session, FakeHouseholdRepo(), FakeInventoryRepo(), purchases, photos) { today }
        advanceUntilIdle()
        vm.onIntent(LogPurchaseIntent.LoadForEdit(PurchaseId("p-cap")))
        advanceUntilIdle()

        // Already at 5 saved receipt photos -> adding another must fail
        vm.onIntent(LogPurchaseIntent.AddReceiptPhoto(byteArrayOf(9)))
        assertNotNull(vm.state.value.errorMessage)
        assertEquals(0, vm.state.value.draftPhotos.size)

        // Remove 1 saved receipt photo, add 1 new receipt photo, uncheck syncLinkedBatches
        vm.onIntent(LogPurchaseIntent.RemoveExistingReceiptPhoto(PhotoId("r5")))
        vm.onIntent(LogPurchaseIntent.AddReceiptPhoto(byteArrayOf(9)))
        vm.onIntent(LogPurchaseIntent.SetSyncLinkedBatches(false))
        assertEquals(4, vm.state.value.existingReceiptPhotoIds.size)
        assertEquals(1, vm.state.value.draftPhotos.size)
        assertEquals(false, vm.state.value.syncLinkedBatches)

        vm.onIntent(LogPurchaseIntent.SavePurchase)
        advanceUntilIdle()

        // Only newly uploaded photo-1 is rolled back; pre-existing photos are untouched
        assertEquals(listOf(PhotoId("photo-1")), photos.deletedIds)
        assertNotNull(vm.state.value.errorMessage)
    }

    @Test
    fun logPurchaseLoadForEditSetsErrorWhenPurchaseMissing() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val vm = LogPurchaseViewModel(session, FakeHouseholdRepo(), FakeInventoryRepo(), FakePurchaseRepo(), FakePhotoStorage()) { today }
        advanceUntilIdle()
        vm.onIntent(LogPurchaseIntent.LoadForEdit(PurchaseId("missing")))
        advanceUntilIdle()

        assertEquals(false, vm.state.value.isLoadingPurchase)
        assertEquals(null, vm.state.value.editingPurchaseId)
        assertEquals(true, vm.state.value.editLoadFailed)
        assertEquals("Purchase not found.", vm.state.value.errorMessage)
    }

    @Test
    fun logPurchaseEditStateResetsOnHouseholdSwitch() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val households = FakeHouseholdRepo().apply {
            homes.value = listOf(
                Household(HouseholdId("h1"), "Kitchen", "JPY", memberIds = listOf("u1")),
                Household(HouseholdId("h2"), "Cabin", "USD", memberIds = listOf("u1")),
            )
        }
        val purchases = FakePurchaseRepo().apply {
            purchasesFlow.value = listOf(
                Purchase(
                    id = PurchaseId("p-h1"),
                    storeName = "Aeon",
                    purchasedAtEpochMillis = 1_798_200_000_000L,
                    totalMinor = 500L,
                    currencyCode = "JPY",
                    receiptPhotoIds = listOf(PhotoId("r1")),
                ),
            )
        }
        val vm = LogPurchaseViewModel(session, households, FakeInventoryRepo(), purchases, FakePhotoStorage()) { today }
        advanceUntilIdle()
        vm.onIntent(LogPurchaseIntent.LoadForEdit(PurchaseId("p-h1")))
        advanceUntilIdle()
        assertEquals(PurchaseId("p-h1"), vm.state.value.editingPurchaseId)
        assertEquals(listOf(PhotoId("r1")), vm.state.value.existingReceiptPhotoIds)

        vm.onIntent(LogPurchaseIntent.SetSyncLinkedBatches(true))
        session.setActiveHousehold(HouseholdId("h2"))
        advanceUntilIdle()

        assertEquals(null, vm.state.value.editingPurchaseId)
        assertEquals("USD", vm.state.value.currencyCode)
        assertTrue(vm.state.value.existingReceiptPhotoIds.isEmpty())
        assertEquals(false, vm.state.value.syncLinkedBatches)
    }

    @Test
    fun shoppingViewModelSyncsLowStockBudgetCapAndFitsToBudget() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val inventory = FakeInventoryRepo()
        val milk = Ingredient(
            id = IngredientId("milk"),
            name = "Milk",
            defaultZone = StorageZone.FRIDGE,
            trackingMode = TrackingMode.EXACT,
            baseUnit = UnitType.MILLILITER,
            cachedTotalQty = 100.0,
            lowStockThreshold = 500.0,
            usualPackQty = 1.0,
            usualPackUnit = UnitType.LITER,
            bestKnownUnitPriceMinor = 250L,
            latestUnitPriceMinor = 300L,
        )
        inventory.ingredientsFlow.value = listOf(milk)
        val shoppingRepo = FakeShoppingListRepo()
        val analytics = FakeAnalytics()

        val vm = ShoppingViewModel(
            session, FakeHouseholdRepo(), FakePurchaseRepo(), shoppingRepo, inventory,
            ShoppingListPlannerUseCase(), analytics, FakeErrors(),
        )
        advanceUntilIdle()

        vm.onIntent(ShoppingIntent.SyncLowStock)
        advanceUntilIdle()
        assertEquals(1, vm.state.value.resolvedItems.size)
        assertEquals("Milk", vm.state.value.resolvedItems.first().item.label)

        // Add an expensive nice-to-have item and check both items
        vm.onIntent(ShoppingIntent.AddManualItem(null, "Wagyu Snacks", ShoppingPriority.NICE_TO_HAVE))
        advanceUntilIdle()
        val snacks = vm.state.value.resolvedItems.first { it.item.label == "Wagyu Snacks" }.item.copy(estCostMinor = 800L, checked = true)
        val milkItem = vm.state.value.resolvedItems.first { it.item.label == "Milk" }.item.copy(checked = true)
        shoppingRepo.upsertItems(HouseholdId("h1"), listOf(snacks, milkItem))
        vm.onIntent(ShoppingIntent.UpdateBudgetCap("500"))
        vm.onIntent(ShoppingIntent.SetPriceMode(PriceMode.LOWEST))
        advanceUntilIdle()

        assertEquals(500L, vm.state.value.basketSummary.budgetCapMinor)
        assertEquals(550L, vm.state.value.basketSummary.overBudgetMinor)
        assertEquals(listOf(snacks.id), vm.state.value.fitToBudgetDeferrals.map { it.item.id })

        vm.onIntent(ShoppingIntent.ApplyFitToBudget)
        advanceUntilIdle()
        assertEquals(false, shoppingRepo.itemsFlow.value.first { it.id == snacks.id }.checked)
        assertEquals(true, shoppingRepo.itemsFlow.value.first { it.id == milkItem.id }.checked)
        assertTrue(analytics.events.any { it.first == "shopping_fit_to_budget_applied" })
    }

    @Test
    fun completeTripPreFillsCheckedItemsAndClearsThemOnSave() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val inventory = FakeInventoryRepo()
        val milk = Ingredient(IngredientId("milk"), "Milk", StorageZone.FRIDGE, TrackingMode.EXACT, UnitType.MILLILITER)
        inventory.ingredientsFlow.value = listOf(milk)
        val purchases = FakePurchaseRepo()
        val store = Store(StoreId("s1"), "Gyomu Super")
        purchases.storesFlow.value = listOf(store)
        val shoppingRepo = FakeShoppingListRepo()
        shoppingRepo.itemsFlow.value = listOf(
            ShoppingListItem(
                id = ShoppingItemId("si-milk"),
                ingredientId = milk.id,
                label = "Milk",
                suggestedPackCount = 2,
                suggestedPackQty = 1.0,
                unit = UnitType.LITER,
                estCostMinor = 400L,
                suggestedStoreId = store.id,
                suggestedStoreName = store.name,
                checked = true,
            ),
            ShoppingListItem(
                id = ShoppingItemId("si-free"),
                ingredientId = null,
                label = "Dish Soap",
                checked = true,
            ),
            ShoppingListItem(
                id = ShoppingItemId("si-uncheck"),
                ingredientId = null,
                label = "Sponges",
                checked = false,
            ),
        )
        val analytics = FakeAnalytics()

        val vm = LogPurchaseViewModel(
            session, FakeHouseholdRepo(), inventory, purchases, FakePhotoStorage(), analytics,
            shoppingListRepository = shoppingRepo, todayProvider = { today },
        )
        advanceUntilIdle()
        vm.onIntent(LogPurchaseIntent.LoadFromShoppingTrip)
        advanceUntilIdle()

        assertEquals(1, vm.state.value.draftLines.size)
        assertEquals("Milk", vm.state.value.draftLines.first().ingredientName)
        assertEquals("Gyomu Super", vm.state.value.selectedStore?.name)
        assertEquals(setOf(ShoppingItemId("si-milk"), ShoppingItemId("si-free")), vm.state.value.completedShoppingItemIds.toSet())

        vm.onIntent(LogPurchaseIntent.SavePurchase)
        advanceUntilIdle()

        assertEquals(listOf(ShoppingItemId("si-uncheck")), shoppingRepo.itemsFlow.value.map { it.id })
        assertTrue(analytics.events.any { it.first == "shopping_trip_completed" })
    }

    @Test
    fun logPurchaseClearsCompletedIdsOnHouseholdSwitchAndHandlesFreeformAndClearFailure() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val households = FakeHouseholdRepo().apply {
            homes.value = listOf(
                Household(HouseholdId("h1"), "Home A", "JPY", memberIds = listOf("u1")),
                Household(HouseholdId("h2"), "Home B", "JPY", memberIds = listOf("u1")),
            )
        }
        val shoppingRepo = FakeShoppingListRepo()
        shoppingRepo.itemsFlow.value = listOf(
            ShoppingListItem(id = ShoppingItemId("si-free"), label = "Soap", checked = true),
        )
        val purchases = FakePurchaseRepo()
        val vm = LogPurchaseViewModel(
            session, households, FakeInventoryRepo(), purchases, FakePhotoStorage(), FakeAnalytics(),
            shoppingListRepository = shoppingRepo, todayProvider = { today },
        )
        advanceUntilIdle()
        vm.onIntent(LogPurchaseIntent.LoadFromShoppingTrip)
        advanceUntilIdle()
        assertEquals(listOf(ShoppingItemId("si-free")), vm.state.value.completedShoppingItemIds)
        assertNotNull(vm.state.value.infoMessage)

        // Household switch clears completedShoppingItemIds
        session.setActiveHousehold(HouseholdId("h2"))
        advanceUntilIdle()
        assertEquals(emptyList(), vm.state.value.completedShoppingItemIds)
        assertEquals(null, vm.state.value.infoMessage)

        // Reload in h2 and clear freeform-only checked items
        vm.onIntent(LogPurchaseIntent.LoadFromShoppingTrip)
        advanceUntilIdle()
        vm.onIntent(LogPurchaseIntent.ClearCheckedShoppingItemsOnly)
        advanceUntilIdle()
        assertTrue(shoppingRepo.itemsFlow.value.isEmpty())

        // Delete failure after purchase save emits warning on PurchaseSaved effect
        shoppingRepo.itemsFlow.value = listOf(
            ShoppingListItem(
                id = ShoppingItemId("si-keep"),
                ingredientId = IngredientId("milk"),
                label = "Milk",
                unit = UnitType.LITER,
                checked = true,
            ),
        )
        val vm2 = LogPurchaseViewModel(
            InMemorySessionManager(UserId("u1"), HouseholdId("h1")),
            FakeHouseholdRepo(),
            FakeInventoryRepo(),
            FakePurchaseRepo(),
            FakePhotoStorage(),
            FakeAnalytics(),
            shoppingListRepository = shoppingRepo.apply { failDeleteItems = AppError.OfflineRequired("Offline") },
            todayProvider = { today },
        )
        advanceUntilIdle()
        vm2.onIntent(LogPurchaseIntent.LoadFromShoppingTrip)
        advanceUntilIdle()
        val effectDeferred = async { vm2.effects.first { it is LogPurchaseEffect.PurchaseSaved } }
        vm2.onIntent(LogPurchaseIntent.SavePurchase)
        advanceUntilIdle()
        val effect = effectDeferred.await() as LogPurchaseEffect.PurchaseSaved
        assertNotNull(effect.shoppingClearWarning)
    }

    @Test
    fun shoppingViewModelRollsBackConfigOnFailureAndBlocksViewerAndClearsMessagesOnSwitch() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val households = FakeHouseholdRepo(role = MemberRole.OWNER).apply {
            homes.value = listOf(
                Household(HouseholdId("h1"), "Home A", "JPY", memberIds = listOf("u1")),
                Household(HouseholdId("h2"), "Home B", "JPY", memberIds = listOf("u1")),
            )
        }
        val shoppingRepo = FakeShoppingListRepo().apply {
            failUpdateConfig = AppError.OfflineRequired("Offline")
        }
        val vm = ShoppingViewModel(
            session, households, FakePurchaseRepo(), shoppingRepo, FakeInventoryRepo(),
            ShoppingListPlannerUseCase(), FakeAnalytics(), FakeErrors(),
        )
        advanceUntilIdle()

        // Failed updateConfig rolls back optimistic priceMode change and sets errorMessage
        vm.onIntent(ShoppingIntent.SetPriceMode(PriceMode.RECENT))
        advanceUntilIdle()
        assertEquals(PriceMode.LOWEST, vm.state.value.config.priceMode)
        assertNotNull(vm.state.value.errorMessage)

        // Household switch clears stale errorMessage
        session.setActiveHousehold(HouseholdId("h2"))
        advanceUntilIdle()
        assertEquals(null, vm.state.value.errorMessage)
        assertEquals(null, vm.state.value.message)

        // VIEWER cannot mutate config
        val viewerRepo = FakeShoppingListRepo()
        val viewerVm = ShoppingViewModel(
            InMemorySessionManager(UserId("u1"), HouseholdId("h1")),
            FakeHouseholdRepo(role = MemberRole.VIEWER),
            FakePurchaseRepo(),
            viewerRepo,
            FakeInventoryRepo(),
            ShoppingListPlannerUseCase(),
            FakeAnalytics(),
            FakeErrors(),
        )
        advanceUntilIdle()
        viewerVm.onIntent(ShoppingIntent.SetPriceMode(PriceMode.RECENT))
        advanceUntilIdle()
        assertEquals(PriceMode.LOWEST, viewerVm.state.value.config.priceMode)
        assertEquals(PriceMode.LOWEST, viewerRepo.configFlow.value.priceMode)
    }

    @Test
    fun shoppingAndLogPurchaseCoverRemainingValidationAndListMutations() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val inventory = FakeInventoryRepo()
        val milk = Ingredient(
            id = IngredientId("milk"),
            name = "Milk",
            defaultZone = StorageZone.FRIDGE,
            trackingMode = TrackingMode.EXACT,
            baseUnit = UnitType.MILLILITER,
            cachedTotalQty = 1000.0,
            lowStockThreshold = 200.0,
            usualPackQty = 1.0,
            usualPackUnit = UnitType.LITER,
            bestKnownUnitPriceMinor = 200L,
        )
        inventory.ingredientsFlow.value = listOf(milk)
        val shoppingRepo = FakeShoppingListRepo()
        val vm = ShoppingViewModel(
            session, FakeHouseholdRepo(), FakePurchaseRepo(), shoppingRepo, inventory,
            ShoppingListPlannerUseCase(), FakeAnalytics(), FakeErrors(),
        )
        advanceUntilIdle()

        // SyncLowStock when all items are above threshold shows info message
        vm.onIntent(ShoppingIntent.SyncLowStock)
        advanceUntilIdle()
        assertNotNull(vm.state.value.message)
        vm.onIntent(ShoppingIntent.ClearMessages)

        // Blank manual label error
        vm.onIntent(ShoppingIntent.AddManualItem(null, "   ", ShoppingPriority.MUST_HAVE))
        assertNotNull(vm.state.value.errorMessage)

        // Add linked catalog ingredient, then re-add to merge, toggle checked/priority, group by category, delete
        vm.onIntent(ShoppingIntent.AddManualItem(milk, milk.name, ShoppingPriority.MUST_HAVE))
        advanceUntilIdle()
        val added = shoppingRepo.itemsFlow.value.single()
        assertEquals(ShoppingPriority.MUST_HAVE, added.priority)
        vm.onIntent(ShoppingIntent.AddManualItem(milk, milk.name, ShoppingPriority.NICE_TO_HAVE))
        advanceUntilIdle()
        assertEquals(1, shoppingRepo.itemsFlow.value.size)
        assertEquals(ShoppingPriority.NICE_TO_HAVE, shoppingRepo.itemsFlow.value.single().priority)

        vm.onIntent(ShoppingIntent.ToggleChecked(added.id, true))
        advanceUntilIdle()
        assertTrue(shoppingRepo.itemsFlow.value.single().checked)

        vm.onIntent(ShoppingIntent.TogglePriority(shoppingRepo.itemsFlow.value.single()))
        advanceUntilIdle()
        assertEquals(ShoppingPriority.MUST_HAVE, shoppingRepo.itemsFlow.value.single().priority)

        vm.onIntent(ShoppingIntent.SetGroupBy(id.aktiadi.semi.core.model.ShoppingGroupBy.CATEGORY))
        advanceUntilIdle()
        assertTrue(vm.state.value.groupedItems.containsKey("Other"))

        // Clear budget cap and reject negative cap
        vm.onIntent(ShoppingIntent.UpdateBudgetCap("-100"))
        assertNotNull(vm.state.value.errorMessage)
        vm.onIntent(ShoppingIntent.UpdateBudgetCap(""))
        advanceUntilIdle()
        assertEquals(null, shoppingRepo.configFlow.value.budgetCapMinor)

        vm.onIntent(ShoppingIntent.DeleteItem(added.id))
        advanceUntilIdle()
        assertTrue(shoppingRepo.itemsFlow.value.isEmpty())

        // LogPurchase validation & mutations
        val purchases = FakePurchaseRepo()
        val lpVm = LogPurchaseViewModel(session, FakeHouseholdRepo(), inventory, purchases, FakePhotoStorage(), FakeAnalytics()) { today }
        advanceUntilIdle()
        lpVm.onIntent(LogPurchaseIntent.CustomStoreNameChanged("Corner Shop"))
        lpVm.onIntent(LogPurchaseIntent.PurchaseDateChanged("bad-date"))
        lpVm.onIntent(LogPurchaseIntent.SavePurchase)
        assertNotNull(lpVm.state.value.errorMessage)

        lpVm.onIntent(LogPurchaseIntent.PurchaseDateChanged("2026-12-25"))
        repeat(6) { lpVm.onIntent(LogPurchaseIntent.AddReceiptPhoto(byteArrayOf(it.toByte()))) }
        assertEquals(5, lpVm.state.value.draftPhotos.size)
        assertNotNull(lpVm.state.value.errorMessage)
        val firstPhotoId = lpVm.state.value.draftPhotos.first().localId
        lpVm.onIntent(LogPurchaseIntent.RemoveReceiptPhoto(firstPhotoId))
        assertEquals(4, lpVm.state.value.draftPhotos.size)

        val line = LogPurchaseLineInput(milk.id, "Milk", 250L, 1.0, UnitType.LITER)
        lpVm.onIntent(LogPurchaseIntent.AddLineItem(line))
        assertEquals(1, lpVm.state.value.draftLines.size)
        lpVm.onIntent(LogPurchaseIntent.RemoveLineItem(0))
        assertTrue(lpVm.state.value.draftLines.isEmpty())

        lpVm.onIntent(LogPurchaseIntent.CreateStoreInline("Gyomu", ""))
        advanceUntilIdle()
        assertEquals("Gyomu", lpVm.state.value.selectedStore?.name)
        assertEquals(null, lpVm.state.value.errorMessage)
        lpVm.onIntent(LogPurchaseIntent.CreateStoreInline("gyomu", "")) // duplicate
        assertNotNull(lpVm.state.value.errorMessage)
        lpVm.onIntent(LogPurchaseIntent.SelectStore(null))
        lpVm.onIntent(LogPurchaseIntent.PhotoPickerError("Camera failed"))
        assertEquals("Camera failed", lpVm.state.value.errorMessage)
        lpVm.onIntent(LogPurchaseIntent.ClearError)
        assertEquals(null, lpVm.state.value.errorMessage)
    }

    @Test
    fun logPurchaseCreateIngredientInlineValidatesAndForwardsUnifiedFields() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val inventory = FakeInventoryRepo()
        val analytics = FakeAnalytics()
        val vm = LogPurchaseViewModel(session, FakeHouseholdRepo(), inventory, FakePurchaseRepo(), FakePhotoStorage(), analytics) { today }
        advanceUntilIdle()

        // Invalid low-stock threshold rejected
        vm.onIntent(
            LogPurchaseIntent.CreateIngredientInline(
                name = "Yogurt",
                defaultZone = StorageZone.FRIDGE,
                baseUnit = UnitType.GRAM,
                trackingMode = TrackingMode.EXACT,
                category = id.aktiadi.semi.core.model.IngredientCategory.DAIRY_EGGS,
                lowStockThresholdText = "-5",
            ),
        )
        assertNotNull(vm.state.value.errorMessage)
        assertEquals(null, inventory.lastCreated)

        // Valid unified fields forwarded cleanly
        vm.onIntent(
            LogPurchaseIntent.CreateIngredientInline(
                name = "Greek Yogurt",
                defaultZone = StorageZone.FRIDGE,
                baseUnit = UnitType.GRAM,
                trackingMode = TrackingMode.EXACT,
                category = id.aktiadi.semi.core.model.IngredientCategory.DAIRY_EGGS,
                lowStockThresholdText = "200",
                usualPackQtyText = "500",
                usualPackUnit = UnitType.GRAM,
                kcalText = "97",
                proteinText = "9",
            ),
        )
        advanceUntilIdle()

        val created = assertNotNull(inventory.lastCreated)
        assertEquals(id.aktiadi.semi.core.model.IngredientCategory.DAIRY_EGGS, created.category)
        assertEquals(200.0, created.lowStockThreshold)
        assertEquals(500.0, created.usualPackQty)
        assertEquals(UnitType.GRAM, created.usualPackUnit)
        assertEquals(97.0, created.nutritionPer100Unit?.kcal)
        assertEquals(9.0, created.nutritionPer100Unit?.proteinGrams)
        assertTrue(analytics.events.any { it.first == "ingredient_created" && it.second["category"] == "DAIRY_EGGS" })
    }

    @Test
    fun shoppingModuleResolvesAllViewModelsViaKoin() = runTest(testDispatcher) {
        val koinApp = koinApplication {
            modules(
                module {
                    single<SessionManager> { InMemorySessionManager(UserId("u1"), HouseholdId("h1")) }
                    single<HouseholdRepository> { FakeHouseholdRepo() }
                    single<InventoryRepository> { FakeInventoryRepo() }
                    single<PurchaseRepository> { FakePurchaseRepo() }
                    single<ShoppingListRepository> { FakeShoppingListRepo() }
                    single<CanonicalIngredientRepository> { NoOpCanonicalIngredientRepository }
                    factory { ShoppingListPlannerUseCase() }
                    single<PhotoStorage> { FakePhotoStorage() }
                    single<AnalyticsTracker> { FakeAnalytics() }
                    single<ErrorReporter> { FakeErrors() }
                },
                shoppingModule,
            )
        }
        try {
            assertNotNull(koinApp.koin.get<ShoppingViewModel>())
            assertNotNull(koinApp.koin.get<LogPurchaseViewModel>())
            assertNotNull(koinApp.koin.get<PurchaseDetailViewModel>())
        } finally {
            koinApp.close()
        }
    }

    @Test
    fun logPurchaseMatchesCheckedShoppingItemByCanonicalId() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val households = FakeHouseholdRepo()
        val inventory = FakeInventoryRepo()
        val purchases = FakePurchaseRepo()
        val shopping = FakeShoppingListRepo()
        val garlicCid = id.aktiadi.semi.core.model.CanonicalIngredientId("garlic__fresh_whole")
        inventory.ingredientsFlow.value = listOf(
            Ingredient(
                id = IngredientId("ing-bw"),
                name = "Bawang putih",
                defaultZone = StorageZone.PANTRY,
                trackingMode = TrackingMode.EXACT,
                baseUnit = UnitType.GRAM,
                canonicalIngredientId = garlicCid,
                form = id.aktiadi.semi.core.model.IngredientForm.FRESH_WHOLE,
            ),
        )
        shopping.itemsFlow.value = listOf(
            ShoppingListItem(
                id = ShoppingItemId("si-1"),
                ingredientId = null,
                canonicalIngredientId = garlicCid,
                label = "Garlic",
                suggestedPackCount = 1,
                suggestedPackQty = 200.0,
                unit = UnitType.GRAM,
                checked = true,
            ),
        )
        val vm = LogPurchaseViewModel(
            sessionManager = session,
            householdRepository = households,
            inventoryRepository = inventory,
            purchaseRepository = purchases,
            photoStorage = FakePhotoStorage(),
            shoppingListRepository = shopping,
        )
        advanceUntilIdle()
        vm.onIntent(LogPurchaseIntent.LoadFromShoppingTrip)
        advanceUntilIdle()
        assertEquals(1, vm.state.value.draftLines.size)
        assertEquals(IngredientId("ing-bw"), vm.state.value.draftLines.first().ingredientId)
        assertEquals("Bawang putih", vm.state.value.draftLines.first().ingredientName)
    }

    @Test
    fun logPurchasePercentageTaxQuickChipPreviewsRecalculatesOnSaveAndResets() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val purchases = FakePurchaseRepo()
        val analytics = FakeAnalytics()
        val vm = LogPurchaseViewModel(
            sessionManager = session,
            householdRepository = FakeHouseholdRepo(),
            inventoryRepository = FakeInventoryRepo(),
            purchaseRepository = purchases,
            photoStorage = FakePhotoStorage(),
            analyticsTracker = analytics,
        ) { today }
        advanceUntilIdle()

        vm.onIntent(LogPurchaseIntent.AddLineItem(LogPurchaseLineInput(IngredientId("i1"), "Milk", 198L, 1.0, UnitType.LITER)))
        vm.onIntent(LogPurchaseIntent.AddLineItem(LogPurchaseLineInput(IngredientId("i2"), "Eggs", 258L, 10.0, UnitType.PIECE)))
        vm.onIntent(LogPurchaseIntent.AddLineItem(LogPurchaseLineInput(IngredientId("i3"), "Bread", 158L, 1.0, UnitType.PIECE)))

        vm.onIntent(LogPurchaseIntent.SelectQuickTaxPercent(8))
        val previewState = vm.state.value
        assertEquals(PurchaseTaxMode.PERCENTAGE, previewState.taxMode)
        assertEquals("8", previewState.taxInputText)
        assertEquals(614L, previewState.subtotalMinor)
        assertEquals(49L, previewState.taxMinor)
        assertEquals(663L, previewState.totalMinor)
        assertEquals(null, previewState.taxCalculation.inputError)

        // Re-selecting same mode preserves input text.
        vm.onIntent(LogPurchaseIntent.SetTaxMode(PurchaseTaxMode.PERCENTAGE))
        assertEquals("8", vm.state.value.taxInputText)

        vm.onIntent(LogPurchaseIntent.SavePurchase)
        advanceUntilIdle()

        val saved = assertNotNull(purchases.lastLogged)
        assertEquals(listOf(214L, 278L, 171L), saved.lineItems.map { it.totalPriceMinor })
        assertEquals(663L, saved.lineItems.sumOf { it.totalPriceMinor })
        assertEquals(PurchaseTaxMode.NONE, vm.state.value.taxMode)
        assertEquals("", vm.state.value.taxInputText)
        val loggedEvent = analytics.events.lastOrNull { it.first == "purchase_logged" }
        assertNotNull(loggedEvent)
        assertEquals("PERCENTAGE", loggedEvent.second["tax_mode"])
        assertEquals("true", loggedEvent.second["has_tax"])
    }

    @Test
    fun logPurchaseFixedTaxSkipsExemptItemsAndAllocatesExactly() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val purchases = FakePurchaseRepo()
        val vm = LogPurchaseViewModel(
            sessionManager = session,
            householdRepository = FakeHouseholdRepo(),
            inventoryRepository = FakeInventoryRepo(),
            purchaseRepository = purchases,
            photoStorage = FakePhotoStorage(),
        ) { today }
        advanceUntilIdle()

        vm.onIntent(LogPurchaseIntent.AddLineItem(LogPurchaseLineInput(IngredientId("i1"), "Soap", 100L, 1.0, UnitType.PIECE)))
        vm.onIntent(LogPurchaseIntent.AddLineItem(LogPurchaseLineInput(IngredientId("i2"), "Shampoo", 100L, 1.0, UnitType.PIECE)))
        vm.onIntent(LogPurchaseIntent.AddLineItem(LogPurchaseLineInput(IngredientId("i3"), "Voucher", 500L, 1.0, UnitType.PIECE, isTaxExempt = true)))

        vm.onIntent(LogPurchaseIntent.SetTaxMode(PurchaseTaxMode.FIXED_AMOUNT))
        vm.onIntent(LogPurchaseIntent.TaxInputChanged("50"))

        assertEquals(700L, vm.state.value.subtotalMinor)
        assertEquals(50L, vm.state.value.taxMinor)
        assertEquals(750L, vm.state.value.totalMinor)

        vm.onIntent(LogPurchaseIntent.SavePurchase)
        advanceUntilIdle()

        val saved = assertNotNull(purchases.lastLogged)
        assertEquals(listOf(125L, 125L, 500L), saved.lineItems.map { it.totalPriceMinor })
        assertEquals(750L, saved.lineItems.sumOf { it.totalPriceMinor })
    }

    @Test
    fun logPurchaseBlocksInvalidTaxAndAllExemptFixedTax() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val purchases = FakePurchaseRepo()
        val vm = LogPurchaseViewModel(
            sessionManager = session,
            householdRepository = FakeHouseholdRepo(),
            inventoryRepository = FakeInventoryRepo(),
            purchaseRepository = purchases,
            photoStorage = FakePhotoStorage(),
        ) { today }
        advanceUntilIdle()

        vm.onIntent(LogPurchaseIntent.AddLineItem(LogPurchaseLineInput(IngredientId("i1"), "Item", 500L, 1.0, UnitType.PIECE, isTaxExempt = true)))

        // Out-of-range percentage
        vm.onIntent(LogPurchaseIntent.SetTaxMode(PurchaseTaxMode.PERCENTAGE))
        vm.onIntent(LogPurchaseIntent.TaxInputChanged("150"))
        assertNotNull(vm.state.value.taxCalculation.inputError)
        vm.onIntent(LogPurchaseIntent.SavePurchase)
        advanceUntilIdle()
        assertNotNull(vm.state.value.errorMessage)
        assertEquals(null, purchases.lastLogged)

        // Non-numeric percentage
        vm.onIntent(LogPurchaseIntent.TaxInputChanged("abc"))
        assertNotNull(vm.state.value.taxCalculation.inputError)
        vm.onIntent(LogPurchaseIntent.SavePurchase)
        advanceUntilIdle()
        assertNotNull(vm.state.value.errorMessage)
        assertEquals(null, purchases.lastLogged)

        // Fixed tax when all items are tax-exempt
        vm.onIntent(LogPurchaseIntent.SetTaxMode(PurchaseTaxMode.FIXED_AMOUNT))
        assertEquals("", vm.state.value.taxInputText)
        vm.onIntent(LogPurchaseIntent.TaxInputChanged("50"))
        assertEquals("Mark at least one priced item as taxable to apply fixed tax.", vm.state.value.taxCalculation.inputError)
        vm.onIntent(LogPurchaseIntent.SavePurchase)
        advanceUntilIdle()
        assertEquals("Mark at least one priced item as taxable to apply fixed tax.", vm.state.value.errorMessage)
        assertEquals(null, purchases.lastLogged)
    }

    @Test
    fun logPurchaseLoadForEditResetsTaxToAvoidDoubleTaxAndCanApplyTaxOnUpdate() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val purchases = FakePurchaseRepo()
        val analytics = FakeAnalytics()
        purchases.purchasesFlow.value = listOf(
            Purchase(
                id = PurchaseId("p-edit"),
                storeName = "Market",
                purchasedAtEpochMillis = 1_766_620_800_000L,
                totalMinor = 1000L,
                currencyCode = "JPY",
                lineItems = listOf(
                    PurchaseLineItem(
                        ingredientId = IngredientId("i1"),
                        totalPriceMinor = 1000L,
                        quantity = 1.0,
                        unit = UnitType.PIECE,
                        packCount = 1,
                        unitCostMinor = 1000L,
                        ingredientName = "Rice",
                        packQty = 1.0,
                    ),
                ),
            ),
        )
        val vm = LogPurchaseViewModel(
            sessionManager = session,
            householdRepository = FakeHouseholdRepo(),
            inventoryRepository = FakeInventoryRepo(),
            purchaseRepository = purchases,
            photoStorage = FakePhotoStorage(),
            analyticsTracker = analytics,
        ) { today }
        advanceUntilIdle()

        vm.onIntent(LogPurchaseIntent.SelectQuickTaxPercent(10))
        vm.onIntent(LogPurchaseIntent.LoadForEdit(PurchaseId("p-edit")))
        advanceUntilIdle()

        assertEquals(PurchaseTaxMode.NONE, vm.state.value.taxMode)
        assertEquals("", vm.state.value.taxInputText)
        assertEquals(1000L, vm.state.value.totalMinor)

        // Apply tax intentionally during edit.
        vm.onIntent(LogPurchaseIntent.SelectQuickTaxPercent(10))
        assertEquals(100L, vm.state.value.taxMinor)
        assertEquals(1100L, vm.state.value.totalMinor)
        vm.onIntent(LogPurchaseIntent.SavePurchase)
        advanceUntilIdle()

        val updated = assertNotNull(purchases.lastUpdated)
        assertEquals(PurchaseId("p-edit"), updated.first)
        assertEquals(listOf(1100L), updated.second.lineItems.map { it.totalPriceMinor })
        assertEquals(PurchaseTaxMode.NONE, vm.state.value.taxMode)
        val updatedEvent = analytics.events.lastOrNull { it.first == "purchase_updated" }
        assertNotNull(updatedEvent)
        assertEquals("PERCENTAGE", updatedEvent.second["tax_mode"])
        assertEquals("true", updatedEvent.second["has_tax"])
    }

    @Test
    fun logPurchaseHouseholdSwitchResetsTaxState() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val households = FakeHouseholdRepo()
        households.homes.value = listOf(
            Household(HouseholdId("h1"), "Home 1", "JPY", memberIds = listOf("u1")),
            Household(HouseholdId("h2"), "Home 2", "USD", memberIds = listOf("u1")),
        )
        val vm = LogPurchaseViewModel(
            sessionManager = session,
            householdRepository = households,
            inventoryRepository = FakeInventoryRepo(),
            purchaseRepository = FakePurchaseRepo(),
            photoStorage = FakePhotoStorage(),
        ) { today }
        advanceUntilIdle()

        vm.onIntent(LogPurchaseIntent.SelectQuickTaxPercent(10))
        assertEquals(PurchaseTaxMode.PERCENTAGE, vm.state.value.taxMode)
        assertEquals("10", vm.state.value.taxInputText)

        session.setActiveHousehold(HouseholdId("h2"))
        advanceUntilIdle()

        assertEquals(PurchaseTaxMode.NONE, vm.state.value.taxMode)
        assertEquals("", vm.state.value.taxInputText)
    }

    @Test
    fun logPurchaseFixedTaxDecimalCurrencyInvalidInputEmptyLinesAndRetrySafety() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val households = FakeHouseholdRepo()
        households.homes.value = listOf(Household(HouseholdId("h1"), "US Home", "USD", memberIds = listOf("u1")))
        val purchases = FakePurchaseRepo()
        val analytics = FakeAnalytics()
        val vm = LogPurchaseViewModel(
            sessionManager = session,
            householdRepository = households,
            inventoryRepository = FakeInventoryRepo(),
            purchaseRepository = purchases,
            photoStorage = FakePhotoStorage(),
            analyticsTracker = analytics,
        ) { today }
        advanceUntilIdle()

        // Empty lines + fixed tax suppresses preview error, savePurchase reports empty items error first.
        vm.onIntent(LogPurchaseIntent.SetTaxMode(PurchaseTaxMode.FIXED_AMOUNT))
        vm.onIntent(LogPurchaseIntent.TaxInputChanged("1.25"))
        assertEquals(null, vm.state.value.taxCalculation.inputError)
        vm.onIntent(LogPurchaseIntent.SavePurchase)
        advanceUntilIdle()
        assertEquals("Add at least one item before saving.", vm.state.value.errorMessage)

        // Add USD items and verify decimal tax parsing + invalid input handling + retry safety.
        vm.onIntent(LogPurchaseIntent.AddLineItem(LogPurchaseLineInput(IngredientId("i1"), "Coffee", 10_00L, 1.0, UnitType.PIECE)))
        vm.onIntent(LogPurchaseIntent.AddLineItem(LogPurchaseLineInput(IngredientId("i2"), "Tea", 10_00L, 1.0, UnitType.PIECE)))
        vm.onIntent(LogPurchaseIntent.TaxInputChanged("-5"))
        assertNotNull(vm.state.value.taxCalculation.inputError)
        vm.onIntent(LogPurchaseIntent.TaxInputChanged("1.25"))
        assertEquals(125L, vm.state.value.taxMinor)
        assertEquals(21_25L, vm.state.value.totalMinor)

        // Failed save must not mutate draftLines to post-tax (no double-tax on retry).
        purchases.failLog = AppError.OfflineRequired("Offline")
        vm.onIntent(LogPurchaseIntent.SavePurchase)
        advanceUntilIdle()
        assertEquals(listOf(10_00L, 10_00L), vm.state.value.draftLines.map { it.totalPriceMinor })
        assertEquals(21_25L, vm.state.value.totalMinor)

        purchases.failLog = null
        vm.onIntent(LogPurchaseIntent.SavePurchase)
        advanceUntilIdle()
        val saved = assertNotNull(purchases.lastLogged)
        assertEquals(listOf(10_63L, 10_62L), saved.lineItems.map { it.totalPriceMinor })
        assertEquals(21_25L, saved.lineItems.sumOf { it.totalPriceMinor })

        // Verify 0% tax logs has_tax = false
        vm.onIntent(LogPurchaseIntent.AddLineItem(LogPurchaseLineInput(IngredientId("i1"), "Water", 2_00L, 1.0, UnitType.PIECE)))
        vm.onIntent(LogPurchaseIntent.SetTaxMode(PurchaseTaxMode.PERCENTAGE))
        vm.onIntent(LogPurchaseIntent.TaxInputChanged("0"))
        vm.onIntent(LogPurchaseIntent.SavePurchase)
        advanceUntilIdle()
        val zeroEvent = analytics.events.lastOrNull { it.first == "purchase_logged" }
        assertNotNull(zeroEvent)
        assertEquals("PERCENTAGE", zeroEvent.second["tax_mode"])
        assertEquals("false", zeroEvent.second["has_tax"])
    }
}

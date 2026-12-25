package id.aktiadi.semi.feature.shopping

import id.aktiadi.semi.core.domain.AnalyticsTracker
import id.aktiadi.semi.core.domain.AppError
import id.aktiadi.semi.core.domain.AppResult
import id.aktiadi.semi.core.domain.CreateIngredientInput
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
import id.aktiadi.semi.core.model.Purchase
import id.aktiadi.semi.core.model.PurchaseId
import id.aktiadi.semi.core.model.StorageZone
import id.aktiadi.semi.core.model.Store
import id.aktiadi.semi.core.model.StoreId
import id.aktiadi.semi.core.model.TrackingMode
import id.aktiadi.semi.core.model.UnitType
import id.aktiadi.semi.core.model.UserId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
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
        val deletedIds = mutableListOf<PhotoId>()
        override suspend fun savePhoto(householdId: HouseholdId, ownerType: PhotoOwnerType, ownerEntityId: String, mimeType: String, bytes: ByteArray): AppResult<PhotoId> {
            seq++
            return AppResult.Success(PhotoId("receipt-$seq"))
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
        var lastDeleted: Pair<PurchaseId, Boolean>? = null
        var failLog: AppError? = null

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
        override suspend fun deletePurchase(householdId: HouseholdId, purchaseId: PurchaseId, removeLinkedBatches: Boolean): AppResult<Unit> {
            lastDeleted = purchaseId to removeLinkedBatches
            purchasesFlow.value = purchasesFlow.value.filterNot { it.id == purchaseId }
            return AppResult.Success(Unit)
        }
    }

    private class FakeInventoryRepo : InventoryRepository by NoOpInventoryRepository {
        val ingredientsFlow = MutableStateFlow<List<Ingredient>>(emptyList())
        override fun observeIngredients(householdId: HouseholdId): Flow<List<Ingredient>> = ingredientsFlow
        override suspend fun createIngredient(householdId: HouseholdId, input: CreateIngredientInput): AppResult<Ingredient> {
            val ing = Ingredient(
                id = IngredientId("ing-new"),
                name = input.name,
                defaultZone = input.defaultZone,
                trackingMode = input.trackingMode,
                baseUnit = input.baseUnit,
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

        assertEquals(listOf(PhotoId("receipt-1")), photos.deletedIds)
        assertNotNull(vm.state.value.errorMessage)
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
    fun shoppingModuleResolvesAllViewModelsViaKoin() = runTest(testDispatcher) {
        val koinApp = koinApplication {
            modules(
                module {
                    single<SessionManager> { InMemorySessionManager(UserId("u1"), HouseholdId("h1")) }
                    single<HouseholdRepository> { FakeHouseholdRepo() }
                    single<InventoryRepository> { FakeInventoryRepo() }
                    single<PurchaseRepository> { FakePurchaseRepo() }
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
}

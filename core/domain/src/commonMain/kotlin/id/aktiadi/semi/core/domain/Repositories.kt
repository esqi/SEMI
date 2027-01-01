package id.aktiadi.semi.core.domain

import id.aktiadi.semi.core.model.BatchId
import id.aktiadi.semi.core.model.CanonicalIngredient
import id.aktiadi.semi.core.model.CanonicalIngredientId
import id.aktiadi.semi.core.model.Household
import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.HouseholdInvite
import id.aktiadi.semi.core.model.HouseholdMember
import id.aktiadi.semi.core.model.Ingredient
import id.aktiadi.semi.core.model.IngredientCategory
import id.aktiadi.semi.core.model.IngredientForm
import id.aktiadi.semi.core.model.IngredientId
import id.aktiadi.semi.core.model.MemberRole
import id.aktiadi.semi.core.model.MergeIngredientPreview
import id.aktiadi.semi.core.model.MergeIngredientResult
import id.aktiadi.semi.core.model.NutritionMetrics
import id.aktiadi.semi.core.model.PhotoId
import id.aktiadi.semi.core.model.PreparedMeal
import id.aktiadi.semi.core.model.PreparedMealId
import id.aktiadi.semi.core.model.PriceHistoryEntry
import id.aktiadi.semi.core.model.Purchase
import id.aktiadi.semi.core.model.PurchaseId
import id.aktiadi.semi.core.model.Recipe
import id.aktiadi.semi.core.model.RecipeGroup
import id.aktiadi.semi.core.model.RecipeGroupId
import id.aktiadi.semi.core.model.RecipeId
import id.aktiadi.semi.core.model.ShoppingItemId
import id.aktiadi.semi.core.model.ShoppingListConfig
import id.aktiadi.semi.core.model.ShoppingListItem
import id.aktiadi.semi.core.model.ShoppingPriority
import id.aktiadi.semi.core.model.StapleLevel
import id.aktiadi.semi.core.model.StockBatch
import id.aktiadi.semi.core.model.StockEventType
import id.aktiadi.semi.core.model.StorageZone
import id.aktiadi.semi.core.model.Store
import id.aktiadi.semi.core.model.StoreId
import id.aktiadi.semi.core.model.TrackingMode
import id.aktiadi.semi.core.model.UnitType
import id.aktiadi.semi.core.model.UserId
import id.aktiadi.semi.core.model.UserProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.datetime.LocalDate

enum class AuthProviderKind {
    EMAIL_PASSWORD,
    GOOGLE,
    OTHER,
}

sealed interface ReauthCredential {
    data class EmailPassword(val password: String) : ReauthCredential
    data class GoogleIdToken(val idToken: String, val rawNonce: String? = null) : ReauthCredential
    data object None : ReauthCredential
}

data class AccountDeletionPlan(
    val soloOwnedHouseholds: List<Household>,
    val nonSoleOwnerHouseholds: List<Household>,
    val blockingSharedOwnedHouseholds: List<Household>,
) {
    val canProceed: Boolean get() = blockingSharedOwnedHouseholds.isEmpty()
}

interface AuthRepository {
    val currentUserId: Flow<UserId?>
    suspend fun currentUserProfile(): AppResult<UserProfile?>
    fun currentAuthProvider(): AuthProviderKind = AuthProviderKind.OTHER
    suspend fun signInWithEmail(email: String, password: String): AppResult<UserId>
    suspend fun signUpWithEmail(email: String, password: String, displayName: String): AppResult<UserId>
    suspend fun signInWithGoogleIdToken(idToken: String, rawNonce: String? = null): AppResult<UserId>
    suspend fun sendPasswordResetEmail(email: String): AppResult<Unit> =
        AppResult.Failure(AppError.Unknown("Password reset is not supported."))
    suspend fun reauthenticate(credential: ReauthCredential): AppResult<Unit> =
        AppResult.Failure(AppError.Unknown("Re-authentication is not supported."))
    suspend fun deleteUserDataAndAuthAccount(): AppResult<Unit> =
        AppResult.Failure(AppError.Unknown("Account deletion is not supported."))
    suspend fun signOut(): AppResult<Unit>
}

interface HouseholdRepository {
    fun observeHouseholds(userId: UserId): Flow<List<Household>>
    fun observeHouseholdsResult(userId: UserId): Flow<AppResult<List<Household>>> =
        observeHouseholds(userId).map { AppResult.Success(it) }
    fun observeMembers(householdId: HouseholdId): Flow<List<HouseholdMember>>
    fun observeInvites(householdId: HouseholdId): Flow<List<HouseholdInvite>>
    suspend fun createHousehold(
        name: String,
        currencyCode: String,
        budgetCycleStartDay: Int = 1,
        monthlyGroceryBudgetMinor: Long? = null,
    ): AppResult<Household>
    suspend fun updateHouseholdSettings(
        householdId: HouseholdId,
        name: String,
        currencyCode: String,
        budgetCycleStartDay: Int,
        monthlyGroceryBudgetMinor: Long?,
    ): AppResult<Unit>
    suspend fun createInvite(householdId: HouseholdId, role: MemberRole): AppResult<HouseholdInvite>
    suspend fun revokeInvite(householdId: HouseholdId, inviteCode: String): AppResult<Unit>
    suspend fun redeemInviteByCode(inviteCode: String): AppResult<HouseholdId>
    suspend fun removeMember(householdId: HouseholdId, memberUserId: UserId): AppResult<Unit>
    suspend fun leaveHousehold(householdId: HouseholdId): AppResult<Unit>
    suspend fun transferOwnership(householdId: HouseholdId, newOwnerId: UserId): AppResult<Unit>
    suspend fun deleteHousehold(householdId: HouseholdId): AppResult<Unit>
    suspend fun inspectAccountDeletionPlan(): AppResult<AccountDeletionPlan> =
        AppResult.Success(AccountDeletionPlan(emptyList(), emptyList(), emptyList()))
}

data class BatchInput(
    val zone: StorageZone,
    val qty: Double,
    val unit: UnitType,
    val expiryDate: LocalDate? = null,
    val unitCostMinor: Long = 0L,
    val barcodePhotoId: PhotoId? = null,
    val expiryPhotoId: PhotoId? = null,
)

data class CreateIngredientInput(
    val name: String,
    val defaultZone: StorageZone,
    val trackingMode: TrackingMode,
    val baseUnit: UnitType,
    val stapleLevel: StapleLevel? = null,
    val lowStockThreshold: Double? = null,
    val usualPackQty: Double? = null,
    val usualPackUnit: UnitType? = null,
    val initialBatch: BatchInput? = null,
    val initialBatchCount: Int = 1,
    val nutritionPer100Unit: NutritionMetrics? = null,
    val category: IngredientCategory = IngredientCategory.OTHER,
    val canonicalIngredientId: CanonicalIngredientId? = null,
    val form: IngredientForm = IngredientForm.OTHER,
)

data class UpdateIngredientInput(
    val name: String,
    val defaultZone: StorageZone,
    val lowStockThreshold: Double? = null,
    val usualPackQty: Double? = null,
    val usualPackUnit: UnitType? = null,
    val nutritionPer100Unit: NutritionMetrics? = null,
    val category: IngredientCategory = IngredientCategory.OTHER,
    val canonicalIngredientId: CanonicalIngredientId? = null,
    val form: IngredientForm = IngredientForm.OTHER,
)

data class CreateCanonicalIngredientInput(
    val canonicalName: String,
    val baseConcept: String,
    val form: IngredientForm,
    val category: IngredientCategory,
    val defaultZone: StorageZone,
    val baseUnit: UnitType,
    val aliases: List<String> = emptyList(),
    val nutritionPer100Unit: NutritionMetrics? = null,
)

interface CanonicalIngredientRepository {
    fun observeCatalog(): Flow<List<CanonicalIngredient>>
    suspend fun searchRemote(query: String, limit: Int = 25): AppResult<List<CanonicalIngredient>>
    suspend fun createOrReuse(input: CreateCanonicalIngredientInput): AppResult<CanonicalIngredient>
    suspend fun appendAlias(canonicalId: CanonicalIngredientId, alias: String): AppResult<Unit>
}

object NoOpCanonicalIngredientRepository : CanonicalIngredientRepository {
    override fun observeCatalog(): Flow<List<CanonicalIngredient>> =
        flowOf(id.aktiadi.semi.core.model.CanonicalIngredientCatalog.BUILT_IN_INGREDIENTS)

    override suspend fun searchRemote(query: String, limit: Int): AppResult<List<CanonicalIngredient>> =
        AppResult.Success(emptyList())

    override suspend fun createOrReuse(input: CreateCanonicalIngredientInput): AppResult<CanonicalIngredient> =
        AppResult.Failure(AppError.Unknown("CanonicalIngredientRepository not configured"))

    override suspend fun appendAlias(canonicalId: CanonicalIngredientId, alias: String): AppResult<Unit> =
        AppResult.Success(Unit)
}

data class CookRecipeInput(
    val recipe: Recipe,
    val servings: Int,
    val includedOptionalIds: Set<IngredientId> = emptySet(),
)

data class CookRecipeResult(
    val cookedServings: Int,
    val totalCostMinor: Long,
    val costPerServingMinor: Long,
    val nutritionPerServing: NutritionMetrics? = null,
    val reconciledIngredientNames: List<String> = emptyList(),
)

data class StapleLevelChangeResult(
    val appliedLevel: StapleLevel,
    val openedNextBackup: Boolean = false,
    val remainingBatchCount: Int = 0,
    val remainingTotalBaseQty: Double = 0.0,
    val consumedBatchId: BatchId? = null,
)

interface InventoryRepository {
    fun observeIngredients(householdId: HouseholdId): Flow<List<Ingredient>>
    fun observeBatches(householdId: HouseholdId, ingredientId: IngredientId): Flow<List<StockBatch>>
    suspend fun createIngredient(householdId: HouseholdId, input: CreateIngredientInput): AppResult<Ingredient>
    suspend fun updateIngredient(householdId: HouseholdId, ingredientId: IngredientId, input: UpdateIngredientInput): AppResult<Unit>
    suspend fun setStapleLevel(householdId: HouseholdId, ingredientId: IngredientId, level: StapleLevel): AppResult<StapleLevelChangeResult>
    suspend fun restoreStapleContainer(
        householdId: HouseholdId,
        ingredientId: IngredientId,
        batchId: BatchId,
        previousLevel: StapleLevel,
    ): AppResult<Unit> = AppResult.Success(Unit)
    suspend fun softDeleteIngredient(householdId: HouseholdId, ingredientId: IngredientId): AppResult<Unit>
    suspend fun addBatch(householdId: HouseholdId, ingredientId: IngredientId, input: BatchInput): AppResult<StockBatch>
    suspend fun addBatches(
        householdId: HouseholdId,
        ingredientId: IngredientId,
        input: BatchInput,
        count: Int,
    ): AppResult<List<StockBatch>> = if (count == 1) {
        when (val res = addBatch(householdId, ingredientId, input)) {
            is AppResult.Success -> AppResult.Success(listOf(res.data))
            is AppResult.Failure -> res
        }
    } else {
        AppResult.Failure(AppError.Unknown("Adding multiple batches is not supported."))
    }
    suspend fun splitBatch(
        householdId: HouseholdId,
        ingredientId: IngredientId,
        batchId: BatchId,
        partQuantities: List<Double>,
    ): AppResult<List<StockBatch>> =
        AppResult.Failure(AppError.Unknown("Splitting batches is not supported."))
    suspend fun updateBatch(householdId: HouseholdId, ingredientId: IngredientId, batchId: BatchId, input: BatchInput): AppResult<Unit>
    suspend fun adjustStock(
        householdId: HouseholdId,
        ingredientId: IngredientId,
        batchId: BatchId?,
        signedDeltaQty: Double,
        unit: UnitType,
        eventType: StockEventType = StockEventType.ADJUST,
        note: String? = null,
    ): AppResult<Unit>
    suspend fun reconcileStock(
        householdId: HouseholdId,
        ingredientId: IngredientId,
        confirmedTotalBaseQty: Double,
    ): AppResult<Unit>
    suspend fun deleteBatch(householdId: HouseholdId, ingredientId: IngredientId, batchId: BatchId): AppResult<Unit>
    suspend fun clearAllStock(
        householdId: HouseholdId,
        ingredientId: IngredientId,
        note: String? = null,
    ): AppResult<Unit> = AppResult.Failure(AppError.Unknown("Clearing all stock is not supported."))
    suspend fun cookRecipe(householdId: HouseholdId, input: CookRecipeInput): AppResult<CookRecipeResult>
    suspend fun bulkLinkCanonicalIngredients(
        householdId: HouseholdId,
        links: Map<IngredientId, Pair<CanonicalIngredientId, IngredientForm>>,
    ): AppResult<Int> = AppResult.Success(0)
    suspend fun previewMergeIngredients(
        householdId: HouseholdId,
        targetId: IngredientId,
        sourceId: IngredientId,
    ): AppResult<MergeIngredientPreview> =
        AppResult.Failure(AppError.Unknown("Ingredient merge is not supported."))
    suspend fun mergeIngredients(
        householdId: HouseholdId,
        targetId: IngredientId,
        sourceId: IngredientId,
    ): AppResult<MergeIngredientResult> =
        AppResult.Failure(AppError.Unknown("Ingredient merge is not supported."))
}

object NoOpInventoryRepository : InventoryRepository {
    override fun observeIngredients(householdId: HouseholdId): Flow<List<Ingredient>> = flowOf(emptyList())
    override fun observeBatches(householdId: HouseholdId, ingredientId: IngredientId): Flow<List<StockBatch>> = flowOf(emptyList())
    override suspend fun createIngredient(householdId: HouseholdId, input: CreateIngredientInput): AppResult<Ingredient> =
        AppResult.Failure(AppError.Unknown("InventoryRepository not configured"))
    override suspend fun updateIngredient(householdId: HouseholdId, ingredientId: IngredientId, input: UpdateIngredientInput): AppResult<Unit> =
        AppResult.Success(Unit)
    override suspend fun setStapleLevel(
        householdId: HouseholdId,
        ingredientId: IngredientId,
        level: StapleLevel,
    ): AppResult<StapleLevelChangeResult> =
        AppResult.Success(StapleLevelChangeResult(appliedLevel = level))
    override suspend fun softDeleteIngredient(householdId: HouseholdId, ingredientId: IngredientId): AppResult<Unit> =
        AppResult.Success(Unit)
    override suspend fun addBatch(householdId: HouseholdId, ingredientId: IngredientId, input: BatchInput): AppResult<StockBatch> =
        AppResult.Failure(AppError.Unknown("InventoryRepository not configured"))
    override suspend fun updateBatch(householdId: HouseholdId, ingredientId: IngredientId, batchId: BatchId, input: BatchInput): AppResult<Unit> =
        AppResult.Success(Unit)
    override suspend fun adjustStock(
        householdId: HouseholdId,
        ingredientId: IngredientId,
        batchId: BatchId?,
        signedDeltaQty: Double,
        unit: UnitType,
        eventType: StockEventType,
        note: String?,
    ): AppResult<Unit> = AppResult.Success(Unit)
    override suspend fun reconcileStock(householdId: HouseholdId, ingredientId: IngredientId, confirmedTotalBaseQty: Double): AppResult<Unit> =
        AppResult.Success(Unit)
    override suspend fun deleteBatch(householdId: HouseholdId, ingredientId: IngredientId, batchId: BatchId): AppResult<Unit> =
        AppResult.Success(Unit)
    override suspend fun cookRecipe(householdId: HouseholdId, input: CookRecipeInput): AppResult<CookRecipeResult> =
        AppResult.Success(CookRecipeResult(input.servings, 0L, 0L))
}

data class CreateStoreInput(
    val name: String,
    val address: String? = null,
)

data class LogPurchaseLineInput(
    val ingredientId: IngredientId,
    val ingredientName: String,
    val totalPriceMinor: Long,
    val packQty: Double,
    val unit: UnitType,
    val packCount: Int = 1,
    val splitBatches: Boolean = false,
    val expiryDate: LocalDate? = null,
    val zone: StorageZone? = null,
    val barcodePhotoId: PhotoId? = null,
    val expiryPhotoId: PhotoId? = null,
    val isTaxExempt: Boolean = false,
)

data class LogPurchaseInput(
    val storeId: StoreId? = null,
    val storeName: String,
    val purchasedAtEpochMillis: Long,
    val currencyCode: String,
    val lineItems: List<LogPurchaseLineInput>,
    val receiptPhotoIds: List<PhotoId> = emptyList(),
)

interface PurchaseRepository {
    fun observeStores(householdId: HouseholdId): Flow<List<Store>>
    suspend fun createStore(householdId: HouseholdId, input: CreateStoreInput): AppResult<Store>
    fun observePurchases(householdId: HouseholdId): Flow<List<Purchase>>
    fun observePurchase(householdId: HouseholdId, purchaseId: PurchaseId): Flow<Purchase?>
    fun observePriceHistory(householdId: HouseholdId, ingredientId: IngredientId): Flow<List<PriceHistoryEntry>>
    suspend fun logPurchase(householdId: HouseholdId, input: LogPurchaseInput): AppResult<Purchase>
    suspend fun updatePurchase(
        householdId: HouseholdId,
        purchaseId: PurchaseId,
        input: LogPurchaseInput,
        syncLinkedBatches: Boolean = true,
    ): AppResult<Purchase>
    suspend fun deletePurchase(
        householdId: HouseholdId,
        purchaseId: PurchaseId,
        removeLinkedBatches: Boolean = true,
    ): AppResult<Unit>
}

object NoOpPurchaseRepository : PurchaseRepository {
    override fun observeStores(householdId: HouseholdId): Flow<List<Store>> = flowOf(emptyList())
    override suspend fun createStore(householdId: HouseholdId, input: CreateStoreInput): AppResult<Store> =
        AppResult.Failure(AppError.Unknown("PurchaseRepository not configured"))
    override fun observePurchases(householdId: HouseholdId): Flow<List<Purchase>> = flowOf(emptyList())
    override fun observePurchase(householdId: HouseholdId, purchaseId: PurchaseId): Flow<Purchase?> = flowOf(null)
    override fun observePriceHistory(
        householdId: HouseholdId,
        ingredientId: IngredientId,
    ): Flow<List<PriceHistoryEntry>> = flowOf(emptyList())
    override suspend fun logPurchase(householdId: HouseholdId, input: LogPurchaseInput): AppResult<Purchase> =
        AppResult.Failure(AppError.Unknown("PurchaseRepository not configured"))
    override suspend fun updatePurchase(
        householdId: HouseholdId,
        purchaseId: PurchaseId,
        input: LogPurchaseInput,
        syncLinkedBatches: Boolean,
    ): AppResult<Purchase> =
        AppResult.Failure(AppError.Unknown("PurchaseRepository not configured"))
    override suspend fun deletePurchase(
        householdId: HouseholdId,
        purchaseId: PurchaseId,
        removeLinkedBatches: Boolean,
    ): AppResult<Unit> = AppResult.Success(Unit)
}

interface RecipeRepository {
    fun observeRecipes(householdId: HouseholdId): Flow<List<Recipe>>
    fun observeRecipe(householdId: HouseholdId, recipeId: RecipeId): Flow<Recipe?>
    suspend fun upsertRecipe(householdId: HouseholdId, recipe: Recipe): AppResult<Recipe>
    suspend fun deleteRecipe(householdId: HouseholdId, recipeId: RecipeId): AppResult<Unit>

    fun observeGlobalRecipes(): Flow<List<Recipe>> = flowOf(emptyList())
    fun observeRecipeGroups(): Flow<List<RecipeGroup>> = flowOf(emptyList())
    fun observeGlobalRecipe(recipeId: RecipeId): Flow<Recipe?> = flowOf(null)
    fun observeGroupVariants(groupId: RecipeGroupId): Flow<List<Recipe>> = flowOf(emptyList())
    suspend fun upsertGlobalRecipe(
        recipe: Recipe,
        targetGroupId: RecipeGroupId?,
        newGroupTitle: String?,
        newGroupAliases: List<String> = emptyList(),
    ): AppResult<Recipe> = AppResult.Failure(AppError.Unknown("Global recipes not configured"))
    suspend fun deleteGlobalRecipe(recipeId: RecipeId): AppResult<Unit> = AppResult.Success(Unit)
    suspend fun publishHouseholdRecipeToGlobal(
        householdId: HouseholdId,
        recipeId: RecipeId,
        targetGroupId: RecipeGroupId?,
        newGroupTitle: String?,
        variantLabel: String?,
        canonicalMapping: Map<IngredientId, Pair<CanonicalIngredientId, IngredientForm>> = emptyMap(),
    ): AppResult<Recipe> = AppResult.Failure(AppError.Unknown("Global recipes not configured"))
    suspend fun appendGroupAlias(groupId: RecipeGroupId, alias: String): AppResult<Unit> = AppResult.Success(Unit)
}

object NoOpRecipeRepository : RecipeRepository {
    override fun observeRecipes(householdId: HouseholdId): Flow<List<Recipe>> = flowOf(emptyList())
    override fun observeRecipe(householdId: HouseholdId, recipeId: RecipeId): Flow<Recipe?> = flowOf(null)
    override suspend fun upsertRecipe(householdId: HouseholdId, recipe: Recipe): AppResult<Recipe> =
        AppResult.Failure(AppError.Unknown("RecipeRepository not configured"))
    override suspend fun deleteRecipe(householdId: HouseholdId, recipeId: RecipeId): AppResult<Unit> =
        AppResult.Success(Unit)
}

interface PreparedMealRepository {
    fun observeAvailableMeals(householdId: HouseholdId): Flow<List<PreparedMeal>>
    suspend fun saveLeftover(householdId: HouseholdId, meal: PreparedMeal): AppResult<PreparedMeal>
    suspend fun markEaten(householdId: HouseholdId, mealId: PreparedMealId, servings: Int): AppResult<Unit>
    suspend fun discard(householdId: HouseholdId, mealId: PreparedMealId): AppResult<Unit>
}

object NoOpPreparedMealRepository : PreparedMealRepository {
    override fun observeAvailableMeals(householdId: HouseholdId): Flow<List<PreparedMeal>> = flowOf(emptyList())
    override suspend fun saveLeftover(householdId: HouseholdId, meal: PreparedMeal): AppResult<PreparedMeal> =
        AppResult.Failure(AppError.Unknown("PreparedMealRepository not configured"))
    override suspend fun markEaten(householdId: HouseholdId, mealId: PreparedMealId, servings: Int): AppResult<Unit> =
        AppResult.Success(Unit)
    override suspend fun discard(householdId: HouseholdId, mealId: PreparedMealId): AppResult<Unit> =
        AppResult.Success(Unit)
}

interface ShoppingListRepository {
    fun observeConfig(householdId: HouseholdId): Flow<ShoppingListConfig>
    fun observeItems(householdId: HouseholdId): Flow<List<ShoppingListItem>>
    suspend fun getConfigOnce(householdId: HouseholdId): AppResult<ShoppingListConfig>
    suspend fun getItemsOnce(householdId: HouseholdId): AppResult<List<ShoppingListItem>>
    suspend fun updateConfig(householdId: HouseholdId, config: ShoppingListConfig): AppResult<Unit>
    suspend fun upsertItem(householdId: HouseholdId, item: ShoppingListItem): AppResult<ShoppingListItem>
    suspend fun upsertItems(householdId: HouseholdId, items: List<ShoppingListItem>): AppResult<Unit>
    suspend fun toggleChecked(householdId: HouseholdId, itemId: ShoppingItemId, checked: Boolean): AppResult<Unit>
    suspend fun uncheckItems(householdId: HouseholdId, itemIds: List<ShoppingItemId>): AppResult<Unit>
    suspend fun updatePriority(householdId: HouseholdId, itemId: ShoppingItemId, priority: ShoppingPriority): AppResult<Unit>
    suspend fun deleteItem(householdId: HouseholdId, itemId: ShoppingItemId): AppResult<Unit>
    suspend fun deleteItems(householdId: HouseholdId, itemIds: List<ShoppingItemId>): AppResult<Unit>
}

object NoOpShoppingListRepository : ShoppingListRepository {
    override fun observeConfig(householdId: HouseholdId): Flow<ShoppingListConfig> = flowOf(ShoppingListConfig())
    override fun observeItems(householdId: HouseholdId): Flow<List<ShoppingListItem>> = flowOf(emptyList())
    override suspend fun getConfigOnce(householdId: HouseholdId): AppResult<ShoppingListConfig> =
        AppResult.Success(ShoppingListConfig())
    override suspend fun getItemsOnce(householdId: HouseholdId): AppResult<List<ShoppingListItem>> =
        AppResult.Success(emptyList())
    override suspend fun updateConfig(householdId: HouseholdId, config: ShoppingListConfig): AppResult<Unit> =
        AppResult.Success(Unit)
    override suspend fun upsertItem(householdId: HouseholdId, item: ShoppingListItem): AppResult<ShoppingListItem> =
        AppResult.Failure(AppError.Unknown("ShoppingListRepository not configured"))
    override suspend fun upsertItems(householdId: HouseholdId, items: List<ShoppingListItem>): AppResult<Unit> =
        AppResult.Success(Unit)
    override suspend fun toggleChecked(householdId: HouseholdId, itemId: ShoppingItemId, checked: Boolean): AppResult<Unit> =
        AppResult.Success(Unit)
    override suspend fun uncheckItems(householdId: HouseholdId, itemIds: List<ShoppingItemId>): AppResult<Unit> =
        AppResult.Success(Unit)
    override suspend fun updatePriority(householdId: HouseholdId, itemId: ShoppingItemId, priority: ShoppingPriority): AppResult<Unit> =
        AppResult.Success(Unit)
    override suspend fun deleteItem(householdId: HouseholdId, itemId: ShoppingItemId): AppResult<Unit> =
        AppResult.Success(Unit)
    override suspend fun deleteItems(householdId: HouseholdId, itemIds: List<ShoppingItemId>): AppResult<Unit> =
        AppResult.Success(Unit)
}

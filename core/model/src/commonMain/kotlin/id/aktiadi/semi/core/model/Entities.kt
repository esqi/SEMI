package id.aktiadi.semi.core.model

import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

@Serializable
data class Household(
    val id: HouseholdId,
    val name: String,
    val currencyCode: String,
    val monthlyGroceryBudgetMinor: Long? = null,
    val budgetCycleStartDay: Int = 1,
    val plan: PlanTier = PlanTier.FREE,
    val memberIds: List<String> = emptyList(),
)

@Serializable
data class UserProfile(
    val id: UserId,
    val displayName: String? = null,
    val email: String? = null,
    val defaultHouseholdId: HouseholdId? = null,
)

@Serializable
data class HouseholdMember(
    val userId: UserId,
    val displayName: String? = null,
    val role: MemberRole,
    val joinedAtEpochMillis: Long? = null,
)

@Serializable
data class HouseholdInvite(
    val code: String,
    val householdId: HouseholdId,
    val role: MemberRole,
    val deepLinkUrl: String,
    val expiresAtEpochMillis: Long,
    val createdBy: UserId,
)

@Serializable
data class CanonicalIngredient(
    val id: CanonicalIngredientId,
    val canonicalName: String,
    val baseConcept: String,
    val form: IngredientForm,
    val category: IngredientCategory,
    val defaultZone: StorageZone,
    val baseUnit: UnitType,
    val aliases: List<String> = emptyList(),
    val searchTokens: List<String> = emptyList(),
    val nutritionPer100Unit: NutritionMetrics? = null,
    val isBuiltIn: Boolean = false,
    val createdBy: UserId? = null,
)

@Serializable
data class Ingredient(
    val id: IngredientId,
    val name: String,
    val defaultZone: StorageZone,
    val trackingMode: TrackingMode,
    val baseUnit: UnitType,
    val category: IngredientCategory = IngredientCategory.OTHER,
    val canonicalIngredientId: CanonicalIngredientId? = null,
    val form: IngredientForm = IngredientForm.OTHER,
    val cachedTotalQty: Double = 0.0,
    val activeBatchCount: Int = 0,
    val stapleLevel: StapleLevel? = null,
    val lowStockThreshold: Double? = null,
    val nearestExpiry: LocalDate? = null,
    val bestKnownStoreId: StoreId? = null,
    val bestKnownUnitPriceMinor: Long? = null,
    val latestUnitPriceMinor: Long? = null,
    val lastPurchasedAtEpochMillis: Long? = null,
    val usualPackQty: Double? = null,
    val usualPackUnit: UnitType? = null,
    val nutritionPer100Unit: NutritionMetrics? = null,
    val needsReconciliation: Boolean = false,
)

@Serializable
data class StockBatch(
    val id: BatchId,
    val ingredientId: IngredientId,
    val zone: StorageZone,
    val remainingQty: Double,
    val unit: UnitType,
    val expiryDate: LocalDate? = null,
    val unitCostMinor: Long = 0L,
    val purchaseId: PurchaseId? = null,
    val barcodePhotoId: PhotoId? = null,
    val expiryPhotoId: PhotoId? = null,
)

@Serializable
data class StockEvent(
    val id: StockEventId,
    val ingredientId: IngredientId,
    val batchId: BatchId? = null,
    val type: StockEventType,
    val deltaQty: Double,
    val unit: UnitType,
    val createdBy: UserId,
    val createdAtEpochMillis: Long,
    val note: String? = null,
)

@Serializable
data class Store(
    val id: StoreId,
    val name: String,
    val address: String? = null,
)

@Serializable
data class PurchaseLineItem(
    val ingredientId: IngredientId,
    val totalPriceMinor: Long,
    val quantity: Double,
    val unit: UnitType,
    val packCount: Int? = null,
    val unitCostMinor: Long,
    val ingredientName: String = "",
    val packQty: Double? = null,
    val expiryDate: LocalDate? = null,
    val zone: StorageZone? = null,
    val splitBatches: Boolean = false,
    val barcodePhotoId: PhotoId? = null,
    val expiryPhotoId: PhotoId? = null,
)

@Serializable
data class PriceHistoryEntry(
    val id: PriceHistoryId,
    val ingredientId: IngredientId,
    val storeId: StoreId? = null,
    val purchaseId: PurchaseId? = null,
    val unitPriceMinor: Long,
    val packQty: Double? = null,
    val unit: UnitType? = null,
    val purchasedAtEpochMillis: Long,
)

@Serializable
data class Purchase(
    val id: PurchaseId,
    val storeId: StoreId? = null,
    val storeName: String,
    val purchasedAtEpochMillis: Long,
    val totalMinor: Long,
    val currencyCode: String? = null,
    val lineItems: List<PurchaseLineItem> = emptyList(),
    val receiptPhotoIds: List<PhotoId> = emptyList(),
    val linkedTxId: String? = null,
    val createdBy: UserId? = null,
)

@Serializable
data class RecipeIngredient(
    val ingredientId: IngredientId,
    val quantity: Double,
    val unit: UnitType,
    val isOptional: Boolean = false,
    val ingredientName: String = "",
    val canonicalIngredientId: CanonicalIngredientId? = null,
    val form: IngredientForm? = null,
)

@Serializable
data class RecipeGroup(
    val id: RecipeGroupId,
    val canonicalTitle: String,
    val aliases: List<String> = emptyList(),
    val searchTokens: List<String> = emptyList(),
    val createdBy: UserId? = null,
)

@Serializable
data class Recipe(
    val id: RecipeId,
    val title: String,
    val servings: Int,
    val source: RecipeSource = RecipeSource.USER,
    val ingredients: List<RecipeIngredient> = emptyList(),
    val steps: List<String> = emptyList(),
    val prepMinutes: Int? = null,
    val cookMinutes: Int? = null,
    val scope: RecipeScope = RecipeScope.HOUSEHOLD,
    val groupId: RecipeGroupId? = null,
    val variantLabel: String? = null,
    val createdBy: UserId? = null,
)

@Serializable
data class PreparedMeal(
    val id: PreparedMealId,
    val recipeId: RecipeId? = null,
    val title: String,
    val servingsInitial: Int,
    val servingsRemaining: Int,
    val zone: StorageZone,
    val foodCategory: FoodCategory,
    val cookedAtEpochMillis: Long,
    val recommendedEatBy: LocalDate,
    val costPerServingMinor: Long = 0L,
    val nutritionPerServing: NutritionMetrics? = null,
    val status: PreparedMealStatus = PreparedMealStatus.AVAILABLE,
)

@Serializable
data class ShoppingListConfig(
    val budgetCapMinor: Long? = null,
    val priceMode: PriceMode = PriceMode.LOWEST,
    val groupBy: ShoppingGroupBy = ShoppingGroupBy.STORE,
)

@Serializable
data class ShoppingListItem(
    val id: ShoppingItemId,
    val ingredientId: IngredientId? = null,
    val canonicalIngredientId: CanonicalIngredientId? = null,
    val label: String,
    val deficitQty: Double? = null,
    val suggestedPackCount: Int? = null,
    val suggestedPackQty: Double? = null,
    val unit: UnitType? = null,
    val estCostMinor: Long? = null,
    val suggestedStoreId: StoreId? = null,
    val suggestedStoreName: String? = null,
    val priority: ShoppingPriority = ShoppingPriority.MUST_HAVE,
    val checked: Boolean = false,
    val category: String? = null,
)

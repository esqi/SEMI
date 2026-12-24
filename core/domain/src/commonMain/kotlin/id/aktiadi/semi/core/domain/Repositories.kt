package id.aktiadi.semi.core.domain

import id.aktiadi.semi.core.model.BatchId
import id.aktiadi.semi.core.model.Household
import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.HouseholdInvite
import id.aktiadi.semi.core.model.HouseholdMember
import id.aktiadi.semi.core.model.Ingredient
import id.aktiadi.semi.core.model.IngredientId
import id.aktiadi.semi.core.model.MemberRole
import id.aktiadi.semi.core.model.PreparedMeal
import id.aktiadi.semi.core.model.PreparedMealId
import id.aktiadi.semi.core.model.Purchase
import id.aktiadi.semi.core.model.Recipe
import id.aktiadi.semi.core.model.RecipeId
import id.aktiadi.semi.core.model.ShoppingItemId
import id.aktiadi.semi.core.model.ShoppingListConfig
import id.aktiadi.semi.core.model.ShoppingListItem
import id.aktiadi.semi.core.model.StockBatch
import id.aktiadi.semi.core.model.UserId
import id.aktiadi.semi.core.model.UserProfile
import kotlinx.coroutines.flow.Flow

interface AuthRepository {
    val currentUserId: Flow<UserId?>
    suspend fun currentUserProfile(): AppResult<UserProfile?>
    suspend fun signInWithEmail(email: String, password: String): AppResult<UserId>
    suspend fun signUpWithEmail(email: String, password: String, displayName: String): AppResult<UserId>
    suspend fun signInWithGoogleIdToken(idToken: String, rawNonce: String? = null): AppResult<UserId>
    suspend fun signOut(): AppResult<Unit>
}

interface HouseholdRepository {
    fun observeHouseholds(userId: UserId): Flow<List<Household>>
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
}

interface InventoryRepository {
    fun observeIngredients(householdId: HouseholdId): Flow<List<Ingredient>>
    fun observeBatches(householdId: HouseholdId, ingredientId: IngredientId): Flow<List<StockBatch>>
    suspend fun upsertIngredient(householdId: HouseholdId, ingredient: Ingredient): AppResult<Unit>
    suspend fun adjustStock(householdId: HouseholdId, ingredientId: IngredientId, batchId: BatchId?, deltaQty: Double): AppResult<Unit>
}

interface PurchaseRepository {
    fun observePurchases(householdId: HouseholdId): Flow<List<Purchase>>
    suspend fun logPurchase(householdId: HouseholdId, purchase: Purchase): AppResult<Unit>
}

interface RecipeRepository {
    fun observeRecipes(householdId: HouseholdId): Flow<List<Recipe>>
    suspend fun upsertRecipe(householdId: HouseholdId, recipe: Recipe): AppResult<Unit>
    suspend fun deleteRecipe(householdId: HouseholdId, recipeId: RecipeId): AppResult<Unit>
}

interface PreparedMealRepository {
    fun observeAvailableMeals(householdId: HouseholdId): Flow<List<PreparedMeal>>
    suspend fun saveLeftover(householdId: HouseholdId, meal: PreparedMeal): AppResult<Unit>
    suspend fun markEaten(householdId: HouseholdId, mealId: PreparedMealId, servings: Int): AppResult<Unit>
    suspend fun discard(householdId: HouseholdId, mealId: PreparedMealId): AppResult<Unit>
}

interface ShoppingListRepository {
    fun observeConfig(householdId: HouseholdId): Flow<ShoppingListConfig>
    fun observeItems(householdId: HouseholdId): Flow<List<ShoppingListItem>>
    suspend fun updateConfig(householdId: HouseholdId, config: ShoppingListConfig): AppResult<Unit>
    suspend fun upsertItem(householdId: HouseholdId, item: ShoppingListItem): AppResult<Unit>
    suspend fun toggleChecked(householdId: HouseholdId, itemId: ShoppingItemId, checked: Boolean): AppResult<Unit>
}

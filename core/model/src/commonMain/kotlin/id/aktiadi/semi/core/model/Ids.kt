package id.aktiadi.semi.core.model

import kotlinx.serialization.Serializable
import kotlin.jvm.JvmInline

@Serializable
@JvmInline
value class HouseholdId(val value: String)

@Serializable
@JvmInline
value class UserId(val value: String)

@Serializable
@JvmInline
value class IngredientId(val value: String)

@Serializable
@JvmInline
value class BatchId(val value: String)

@Serializable
@JvmInline
value class StockEventId(val value: String)

@Serializable
@JvmInline
value class StoreId(val value: String)

@Serializable
@JvmInline
value class PurchaseId(val value: String)

@Serializable
@JvmInline
value class RecipeId(val value: String)

@Serializable
@JvmInline
value class PreparedMealId(val value: String)

@Serializable
@JvmInline
value class PhotoId(val value: String)

@Serializable
@JvmInline
value class ShoppingItemId(val value: String)

@Serializable
@JvmInline
value class PriceHistoryId(val value: String)

@Serializable
@JvmInline
value class CanonicalIngredientId(val value: String)

@Serializable
@JvmInline
value class RecipeGroupId(val value: String)

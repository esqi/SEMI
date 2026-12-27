package id.aktiadi.semi.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class MemberRole { OWNER, MEMBER, VIEWER }

@Serializable
enum class PlanTier { FREE, PRO }

@Serializable
enum class StorageZone { FRIDGE, FREEZER, PANTRY }

@Serializable
enum class TrackingMode { EXACT, LEVEL }

@Serializable
enum class StapleLevel { FULL, LOW, OUT }

@Serializable
enum class ShoppingPriority { MUST_HAVE, NICE_TO_HAVE }

@Serializable
enum class PriceMode { LOWEST, RECENT }

@Serializable
enum class StockEventType { BUY, COOK, WASTE, ADJUST }

@Serializable
enum class RecipeSource { USER, AI }

@Serializable
enum class RecipeScope { GLOBAL, HOUSEHOLD }

@Serializable
enum class FoodCategory {
    GENERAL,
    MEAT_POULTRY,
    SEAFOOD,
    RICE_PASTA,
    EGG_CREAMY_SANTAN,
    SOUP_STEW,
}

@Serializable
enum class ShoppingGroupBy { STORE, CATEGORY }

@Serializable
enum class PreparedMealStatus { AVAILABLE, EATEN, DISCARDED }

@Serializable
enum class PhotoOwnerType { PURCHASE_RECEIPT, BATCH_BARCODE, BATCH_EXPIRY }

@Serializable
enum class IngredientCategory {
    VEGETABLES,
    FRUITS,
    MEAT_POULTRY,
    SEAFOOD,
    DAIRY_EGGS,
    TOFU_SOY_PLANT,
    GRAINS_NOODLES,
    SEASONING_SAUCE,
    BEVERAGES,
    FROZEN_READY,
    SNACKS_BAKERY,
    OTHER,
}

@Serializable
enum class IngredientForm {
    FRESH_WHOLE,
    FRESH_CUT,
    GROUND_MINCED,
    DRIED,
    POWDER,
    PASTE_PUREE,
    LIQUID,
    FROZEN,
    CANNED_JARRED,
    COOKED_FRIED,
    FERMENTED,
    OTHER,
}

@Serializable
enum class ThemeMode(val displayLabel: String) {
    AUTO("Auto"),
    LIGHT("Light"),
    DARK("Dark"),
    ;

    fun resolveDarkTheme(systemInDarkTheme: Boolean): Boolean = when (this) {
        AUTO -> systemInDarkTheme
        LIGHT -> false
        DARK -> true
    }

    companion object {
        fun fromStoredName(raw: String?): ThemeMode =
            entries.firstOrNull { it.name == raw } ?: AUTO
    }
}

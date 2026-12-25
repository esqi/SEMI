package id.aktiadi.semi.core.domain

import id.aktiadi.semi.core.model.ShoppingListItem

object ShoppingValidation {
    const val MAX_LABEL_BYTES = 160
    const val MAX_CATEGORY_BYTES = 64
    const val MAX_STORE_NAME_BYTES = 120
    const val MAX_ID_BYTES = 128

    fun validateLabel(label: String): AppError.Validation? {
        val trimmed = label.trim()
        if (trimmed.isEmpty()) {
            return AppError.Validation("Item label is required.", field = "label")
        }
        if (trimmed.length > MAX_LABEL_BYTES || trimmed.encodeToByteArray().size > MAX_LABEL_BYTES) {
            return AppError.Validation(
                "Item label is too long (max $MAX_LABEL_BYTES UTF-8 bytes).",
                field = "label",
            )
        }
        return null
    }

    fun validateCategory(category: String?): AppError.Validation? {
        val trimmed = category?.trim() ?: return null
        if (trimmed.isEmpty()) return null
        if (trimmed.length > MAX_CATEGORY_BYTES || trimmed.encodeToByteArray().size > MAX_CATEGORY_BYTES) {
            return AppError.Validation(
                "Category is too long (max $MAX_CATEGORY_BYTES UTF-8 bytes).",
                field = "category",
            )
        }
        return null
    }

    fun validateBudgetCap(capMinor: Long?): AppError.Validation? {
        if (capMinor != null && capMinor < 0L) {
            return AppError.Validation("Trip budget cap cannot be negative.", field = "budgetCapMinor")
        }
        return null
    }

    fun validateItem(item: ShoppingListItem): AppError.Validation? {
        validateLabel(item.label)?.let { return it }
        validateCategory(item.category)?.let { return it }
        if (item.deficitQty != null && (!item.deficitQty!!.isFinite() || item.deficitQty!! < 0.0)) {
            return AppError.Validation("Deficit quantity must be 0 or greater.", field = "deficitQty")
        }
        if (item.suggestedPackCount != null && item.suggestedPackCount!! < 1) {
            return AppError.Validation("Suggested pack count must be at least 1.", field = "suggestedPackCount")
        }
        if (item.suggestedPackQty != null && (!item.suggestedPackQty!!.isFinite() || item.suggestedPackQty!! <= 0.0)) {
            return AppError.Validation("Suggested pack size must be greater than 0.", field = "suggestedPackQty")
        }
        if (item.estCostMinor != null && item.estCostMinor!! < 0L) {
            return AppError.Validation("Estimated cost cannot be negative.", field = "estCostMinor")
        }
        val ingId = item.ingredientId?.value
        if (!ingId.isNullOrEmpty() && (ingId.length > MAX_ID_BYTES || ingId.encodeToByteArray().size > MAX_ID_BYTES)) {
            return AppError.Validation("Ingredient ID is too long (max $MAX_ID_BYTES UTF-8 bytes).", field = "ingredientId")
        }
        val storeId = item.suggestedStoreId?.value
        if (!storeId.isNullOrEmpty() && (storeId.length > MAX_ID_BYTES || storeId.encodeToByteArray().size > MAX_ID_BYTES)) {
            return AppError.Validation("Store ID is too long (max $MAX_ID_BYTES UTF-8 bytes).", field = "suggestedStoreId")
        }
        val storeName = item.suggestedStoreName?.trim()
        if (!storeName.isNullOrEmpty() &&
            (storeName.length > MAX_STORE_NAME_BYTES || storeName.encodeToByteArray().size > MAX_STORE_NAME_BYTES)
        ) {
            return AppError.Validation("Store name is too long (max $MAX_STORE_NAME_BYTES UTF-8 bytes).", field = "suggestedStoreName")
        }
        return null
    }
}

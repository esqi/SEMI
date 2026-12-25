package id.aktiadi.semi.core.domain

import id.aktiadi.semi.core.model.StorageZone

object PreparedMealValidation {
    const val MAX_TITLE_BYTES = 120
    const val MAX_SERVINGS = 100

    fun validateTitle(title: String): AppError.Validation? {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) {
            return AppError.Validation("Meal title is required.", field = "title")
        }
        if (trimmed.length > MAX_TITLE_BYTES || trimmed.encodeToByteArray().size > MAX_TITLE_BYTES) {
            return AppError.Validation(
                "Meal title is too long (max $MAX_TITLE_BYTES UTF-8 bytes).",
                field = "title",
            )
        }
        return null
    }

    fun validateServings(initial: Int, remaining: Int): AppError.Validation? {
        if (initial !in 1..MAX_SERVINGS) {
            return AppError.Validation("Servings must be between 1 and $MAX_SERVINGS.", field = "servings")
        }
        if (remaining !in 0..initial) {
            return AppError.Validation("Remaining servings must be between 0 and $initial.", field = "servings")
        }
        return null
    }

    fun validateZone(zone: StorageZone): AppError.Validation? {
        if (zone == StorageZone.PANTRY) {
            return AppError.Validation("Leftovers must be stored in Fridge or Freezer.", field = "zone")
        }
        return null
    }

    fun validateCostPerServing(costMinor: Long): AppError.Validation? {
        if (costMinor < 0L) {
            return AppError.Validation("Cost per serving cannot be negative.", field = "costPerServingMinor")
        }
        return null
    }
}

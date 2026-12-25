package id.aktiadi.semi.core.domain

import id.aktiadi.semi.core.model.Ingredient
import id.aktiadi.semi.core.model.IngredientId
import id.aktiadi.semi.core.model.RecipeIngredient
import id.aktiadi.semi.core.model.TrackingMode
import id.aktiadi.semi.core.model.UnitConverter

object RecipeValidation {
    const val MAX_TITLE_BYTES = 160
    const val MAX_SERVINGS = 100
    const val MAX_INGREDIENTS = 100
    const val MAX_STEPS = 100
    const val MAX_STEP_BYTES = 500

    fun validateTitle(title: String): AppError.Validation? {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) {
            return AppError.Validation("Recipe title is required.", field = "title")
        }
        if (trimmed.length > MAX_TITLE_BYTES || trimmed.encodeToByteArray().size > MAX_TITLE_BYTES) {
            return AppError.Validation(
                "Recipe title is too long (max $MAX_TITLE_BYTES UTF-8 bytes).",
                field = "title",
            )
        }
        return null
    }

    fun validateServings(servings: Int): AppError.Validation? {
        if (servings !in 1..MAX_SERVINGS) {
            return AppError.Validation("Servings must be between 1 and $MAX_SERVINGS.", field = "servings")
        }
        return null
    }

    fun validateOptionalMinutes(minutes: Int?, field: String): AppError.Validation? {
        if (minutes != null && minutes < 0) {
            return AppError.Validation("Minutes cannot be negative.", field = field)
        }
        return null
    }

    fun validateIngredients(
        ingredients: List<RecipeIngredient>,
        ingredientsById: Map<IngredientId, Ingredient> = emptyMap(),
    ): AppError.Validation? {
        if (ingredients.isEmpty()) {
            return AppError.Validation("Add at least one ingredient.", field = "ingredients")
        }
        if (ingredients.size > MAX_INGREDIENTS) {
            return AppError.Validation("Too many ingredients (max $MAX_INGREDIENTS).", field = "ingredients")
        }
        for ((index, item) in ingredients.withIndex()) {
            val label = item.ingredientName.ifBlank { "Ingredient ${index + 1}" }
            if (item.ingredientId.value.isBlank()) {
                return AppError.Validation("Select an ingredient for $label.", field = "ingredients")
            }
            if (!item.quantity.isFinite() || item.quantity <= 0.0) {
                return AppError.Validation("Quantity for $label must be greater than 0.", field = "ingredients")
            }
            val linked = ingredientsById[item.ingredientId]
            if (linked != null && linked.trackingMode == TrackingMode.EXACT &&
                !UnitConverter.areCompatible(item.unit, linked.baseUnit)
            ) {
                return AppError.Validation(
                    "Unit (${item.unit.label}) for $label must match ${linked.baseUnit.family.name.lowercase()} units.",
                    field = "ingredients",
                )
            }
        }
        return null
    }

    fun validateSteps(steps: List<String>): AppError.Validation? {
        val cleaned = steps.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleaned.size > MAX_STEPS) {
            return AppError.Validation("Too many steps (max $MAX_STEPS).", field = "steps")
        }
        for ((index, step) in cleaned.withIndex()) {
            if (step.length > MAX_STEP_BYTES || step.encodeToByteArray().size > MAX_STEP_BYTES) {
                return AppError.Validation(
                    "Step ${index + 1} is too long (max $MAX_STEP_BYTES UTF-8 bytes).",
                    field = "steps",
                )
            }
        }
        return null
    }
}

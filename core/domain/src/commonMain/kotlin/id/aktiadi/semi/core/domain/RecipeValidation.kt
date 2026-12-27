package id.aktiadi.semi.core.domain

import id.aktiadi.semi.core.model.Ingredient
import id.aktiadi.semi.core.model.IngredientId
import id.aktiadi.semi.core.model.RecipeIngredient
import id.aktiadi.semi.core.model.TrackingMode
import id.aktiadi.semi.core.model.UnitConverter

object RecipeValidation {
    const val MAX_TITLE_BYTES = 160
    const val MAX_VARIANT_LABEL_BYTES = 80
    const val MAX_GROUP_ALIASES = 30
    const val MAX_SERVINGS = 100
    const val MAX_MINUTES = 1440
    const val MAX_INGREDIENTS = 100
    const val MAX_STEPS = 100
    const val MAX_STEP_BYTES = 500

    fun validateVariantLabel(label: String?): AppError.Validation? {
        val trimmed = label?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        if (trimmed.encodeToByteArray().size > MAX_VARIANT_LABEL_BYTES) {
            return AppError.Validation(
                "Variant label is too long (max $MAX_VARIANT_LABEL_BYTES UTF-8 bytes).",
                field = "variantLabel",
            )
        }
        return null
    }

    fun validateGroupTitle(title: String): AppError.Validation? {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) {
            return AppError.Validation("Dish group title is required.", field = "groupTitle")
        }
        if (trimmed.encodeToByteArray().size > MAX_TITLE_BYTES) {
            return AppError.Validation(
                "Dish group title is too long (max $MAX_TITLE_BYTES UTF-8 bytes).",
                field = "groupTitle",
            )
        }
        return null
    }

    fun validateGroupAliases(aliases: List<String>): AppError.Validation? {
        if (aliases.size > MAX_GROUP_ALIASES) {
            return AppError.Validation(
                "Too many dish aliases (max $MAX_GROUP_ALIASES).",
                field = "aliases",
            )
        }
        for (alias in aliases) {
            val trimmed = alias.trim()
            if (trimmed.isEmpty() || trimmed.encodeToByteArray().size > MAX_TITLE_BYTES) {
                return AppError.Validation(
                    "Dish alias must be 1..$MAX_TITLE_BYTES UTF-8 bytes.",
                    field = "aliases",
                )
            }
        }
        return null
    }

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
        if (minutes != null && minutes !in 0..MAX_MINUTES) {
            return AppError.Validation("Minutes must be between 0 and $MAX_MINUTES.", field = field)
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
            val hasLocalId = item.ingredientId.value.isNotBlank()
            val hasCanonicalId = item.canonicalIngredientId?.value?.isNotBlank() == true
            if (!hasLocalId && !hasCanonicalId) {
                return AppError.Validation("Select an ingredient for $label.", field = "ingredients")
            }
            if (!item.quantity.isFinite() || item.quantity <= 0.0) {
                return AppError.Validation("Quantity for $label must be greater than 0.", field = "ingredients")
            }
            val linked = if (hasLocalId) ingredientsById[item.ingredientId] else null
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

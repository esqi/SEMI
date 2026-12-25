package id.aktiadi.semi.core.domain

import id.aktiadi.semi.core.model.NutritionMetrics
import id.aktiadi.semi.core.model.UnitConverter
import id.aktiadi.semi.core.model.UnitType
import kotlinx.datetime.LocalDate

object InventoryValidation {
    const val MAX_NAME_LENGTH = 120
    const val MAX_NOTE_LENGTH = 300

    fun normalizeName(raw: String): String =
        raw.trim().split(Regex("\\s+")).joinToString(" ").lowercase()

    fun validateIngredientName(
        name: String,
        existingActiveNames: Set<String> = emptySet(),
        excludeNormalized: String? = null,
    ): AppError.Validation? {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            return AppError.Validation("Ingredient name is required.", field = "name")
        }
        if (trimmed.length > MAX_NAME_LENGTH || trimmed.encodeToByteArray().size > MAX_NAME_LENGTH) {
            return AppError.Validation("Ingredient name is too long (max $MAX_NAME_LENGTH UTF-8 bytes).", field = "name")
        }
        val normalized = normalizeName(trimmed)
        if (normalized != excludeNormalized && existingActiveNames.any { normalizeName(it) == normalized }) {
            return AppError.Validation("\"$trimmed\" is already in your fridge catalog.", field = "name")
        }
        return null
    }

    fun validateLowStockThreshold(threshold: Double?): AppError.Validation? {
        if (threshold == null) return null
        if (!threshold.isFinite() || threshold < 0.0) {
            return AppError.Validation("Low-stock threshold must be 0 or greater.", field = "lowStockThreshold")
        }
        return null
    }

    fun validateUsualPack(
        qty: Double?,
        unit: UnitType?,
        baseUnit: UnitType,
    ): AppError.Validation? {
        if (qty == null && unit == null) return null
        if (qty == null || unit == null) {
            return AppError.Validation("Enter both pack quantity and unit, or leave both blank.", field = "usualPack")
        }
        if (!qty.isFinite() || qty <= 0.0) {
            return AppError.Validation("Pack size must be greater than 0.", field = "usualPack")
        }
        if (!UnitConverter.areCompatible(unit, baseUnit)) {
            return AppError.Validation(
                "Pack unit (${unit.label}) must match ${baseUnit.family.name.lowercase()} units.",
                field = "usualPack",
            )
        }
        return null
    }

    fun validateBatchQty(qty: Double, allowZero: Boolean = false): AppError.Validation? {
        if (!qty.isFinite() || (if (allowZero) qty < 0.0 else qty <= 0.0)) {
            val msg = if (allowZero) "Quantity must be 0 or greater." else "Quantity must be greater than 0."
            return AppError.Validation(msg, field = "qty")
        }
        return null
    }

    fun validateUnitCompatible(unit: UnitType, baseUnit: UnitType): AppError.Validation? {
        if (!UnitConverter.areCompatible(unit, baseUnit)) {
            return AppError.Validation(
                "Unit (${unit.label}) must be compatible with ${baseUnit.label}.",
                field = "unit",
            )
        }
        return null
    }

    fun validateDeltaQty(deltaQty: Double): AppError.Validation? {
        if (!deltaQty.isFinite() || deltaQty <= 0.0) {
            return AppError.Validation("Amount must be greater than 0.", field = "deltaQty")
        }
        return null
    }

    fun validateUnitCostMinor(costMinor: Long): AppError.Validation? {
        if (costMinor < 0L) {
            return AppError.Validation("Unit cost cannot be negative.", field = "unitCostMinor")
        }
        return null
    }

    fun validateNote(note: String?): AppError.Validation? {
        if (note != null && (note.length > MAX_NOTE_LENGTH || note.encodeToByteArray().size > MAX_NOTE_LENGTH)) {
            return AppError.Validation("Note is too long (max $MAX_NOTE_LENGTH UTF-8 bytes).", field = "note")
        }
        return null
    }

    const val MAX_KCAL = 100_000.0
    const val MAX_MACRO_GRAMS = 10_000.0
    const val MAX_SODIUM_MG = 1_000_000.0

    fun validateNutrition(metrics: NutritionMetrics?): AppError.Validation? {
        if (metrics == null) return null
        val fields = listOf(
            Triple("Calories", metrics.kcal, MAX_KCAL),
            Triple("Sugar", metrics.sugarGrams, MAX_MACRO_GRAMS),
            Triple("Sodium", metrics.sodiumMg, MAX_SODIUM_MG),
            Triple("Fat", metrics.fatGrams, MAX_MACRO_GRAMS),
            Triple("Protein", metrics.proteinGrams, MAX_MACRO_GRAMS),
            Triple("Carbs", metrics.carbsGrams, MAX_MACRO_GRAMS),
        )
        for ((label, value, maxVal) in fields) {
            if (value != null && (!value.isFinite() || value < 0.0 || value > maxVal)) {
                return AppError.Validation("$label must be between 0 and ${maxVal.toLong()}.", field = "nutrition")
            }
        }
        return null
    }

    fun parseOptionalLocalDate(raw: String): AppResult<LocalDate?> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return AppResult.Success(null)
        return try {
            AppResult.Success(LocalDate.parse(trimmed))
        } catch (_: Exception) {
            AppResult.Failure(AppError.Validation("Use YYYY-MM-DD format for expiry date.", field = "expiryDate"))
        }
    }

    fun parseOptionalPositiveDouble(raw: String, field: String = "qty"): AppResult<Double?> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return AppResult.Success(null)
        val parsed = trimmed.replace(',', '.').toDoubleOrNull()
            ?: return AppResult.Failure(AppError.Validation("Enter a valid number.", field = field))
        if (!parsed.isFinite() || parsed < 0.0) {
            return AppResult.Failure(AppError.Validation("Enter a non-negative number.", field = field))
        }
        return AppResult.Success(parsed)
    }

    fun parseOptionalNutrition(
        kcalText: String,
        sugarText: String,
        sodiumText: String,
        fatText: String,
        proteinText: String,
        carbsText: String,
    ): AppResult<NutritionMetrics?> {
        val kcal = when (val r = parseOptionalPositiveDouble(kcalText, "kcal")) {
            is AppResult.Success -> r.data
            is AppResult.Failure -> return r
        }
        val sugar = when (val r = parseOptionalPositiveDouble(sugarText, "sugar")) {
            is AppResult.Success -> r.data
            is AppResult.Failure -> return r
        }
        val sodium = when (val r = parseOptionalPositiveDouble(sodiumText, "sodium")) {
            is AppResult.Success -> r.data
            is AppResult.Failure -> return r
        }
        val fat = when (val r = parseOptionalPositiveDouble(fatText, "fat")) {
            is AppResult.Success -> r.data
            is AppResult.Failure -> return r
        }
        val protein = when (val r = parseOptionalPositiveDouble(proteinText, "protein")) {
            is AppResult.Success -> r.data
            is AppResult.Failure -> return r
        }
        val carbs = when (val r = parseOptionalPositiveDouble(carbsText, "carbs")) {
            is AppResult.Success -> r.data
            is AppResult.Failure -> return r
        }
        val metrics = NutritionMetrics(
            kcal = kcal,
            sugarGrams = sugar,
            sodiumMg = sodium,
            fatGrams = fat,
            proteinGrams = protein,
            carbsGrams = carbs,
        )
        validateNutrition(metrics)?.let { return AppResult.Failure(it) }
        return AppResult.Success(metrics.takeIf { it.hasAnyMetric })
    }
}

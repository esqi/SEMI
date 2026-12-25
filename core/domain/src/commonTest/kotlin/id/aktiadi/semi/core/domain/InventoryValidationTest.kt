package id.aktiadi.semi.core.domain

import id.aktiadi.semi.core.model.UnitType
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class InventoryValidationTest {

    @Test
    fun validatesNamesAndCaseInsensitiveDuplicates() {
        assertNotNull(InventoryValidation.validateIngredientName("   "))
        assertNotNull(InventoryValidation.validateIngredientName("a".repeat(121)))
        assertNotNull(InventoryValidation.validateIngredientName("fresh  milk", setOf("Fresh Milk")))
        assertNull(
            InventoryValidation.validateIngredientName(
                "Fresh Milk",
                setOf("fresh milk"),
                excludeNormalized = "fresh milk",
            ),
        )
        assertNull(InventoryValidation.validateIngredientName("Garlic", setOf("Fresh Milk")))
    }

    @Test
    fun validatesThresholdsPacksQuantitiesAndDates() {
        assertNull(InventoryValidation.validateLowStockThreshold(null))
        assertNull(InventoryValidation.validateLowStockThreshold(0.0))
        assertNotNull(InventoryValidation.validateLowStockThreshold(-1.0))

        assertNull(InventoryValidation.validateUsualPack(null, null, UnitType.GRAM))
        assertNotNull(InventoryValidation.validateUsualPack(1.0, null, UnitType.GRAM))
        assertNotNull(InventoryValidation.validateUsualPack(1.0, UnitType.LITER, UnitType.GRAM))
        assertNull(InventoryValidation.validateUsualPack(1.0, UnitType.KILOGRAM, UnitType.GRAM))

        assertNotNull(InventoryValidation.validateBatchQty(0.0, allowZero = false))
        assertNull(InventoryValidation.validateBatchQty(0.0, allowZero = true))
        assertNotNull(InventoryValidation.validateDeltaQty(0.0))
        assertNotNull(InventoryValidation.validateNote("x".repeat(301)))

        val parsedDate = InventoryValidation.parseOptionalLocalDate("2026-12-30")
        assertTrue(parsedDate is AppResult.Success && parsedDate.data == LocalDate(2026, 12, 30))
        assertTrue(InventoryValidation.parseOptionalLocalDate("30-12-2026") is AppResult.Failure)
        val blankDate = InventoryValidation.parseOptionalLocalDate("")
        assertTrue(blankDate is AppResult.Success && blankDate.data == null)
    }

    @Test
    fun validatesUtf8CapsNutritionUnitCostAndOptionalDoubles() {
        // Multi-byte UTF-8: 41 * 3 bytes = 123 > 120
        assertNotNull(InventoryValidation.validateIngredientName("牛".repeat(41)))
        assertNull(InventoryValidation.validateIngredientName("牛".repeat(40)))
        assertNotNull(InventoryValidation.validateNote("あ".repeat(101))) // 303 > 300
        assertNull(InventoryValidation.validateNote(null))

        assertNotNull(InventoryValidation.validateLowStockThreshold(Double.NaN))
        assertNotNull(InventoryValidation.validateUsualPack(-1.0, UnitType.GRAM, UnitType.GRAM))
        assertNotNull(InventoryValidation.validateBatchQty(Double.POSITIVE_INFINITY, allowZero = true))
        assertNull(InventoryValidation.validateUnitCompatible(UnitType.KILOGRAM, UnitType.GRAM))
        assertNotNull(InventoryValidation.validateUnitCompatible(UnitType.LITER, UnitType.GRAM))
        assertNotNull(InventoryValidation.validateDeltaQty(Double.NaN))
        assertNull(InventoryValidation.validateDeltaQty(1.5))
        assertNull(InventoryValidation.validateUnitCostMinor(0L))
        assertNotNull(InventoryValidation.validateUnitCostMinor(-5L))

        assertNull(InventoryValidation.validateNutrition(null))
        assertNull(
            InventoryValidation.validateNutrition(
                id.aktiadi.semi.core.model.NutritionMetrics(
                    kcal = 250.0,
                    sugarGrams = 10.0,
                    sodiumMg = 400.0,
                    fatGrams = 8.0,
                    proteinGrams = 12.0,
                    carbsGrams = 30.0,
                ),
            ),
        )
        assertNotNull(
            InventoryValidation.validateNutrition(
                id.aktiadi.semi.core.model.NutritionMetrics(kcal = InventoryValidation.MAX_KCAL + 1.0),
            ),
        )
        assertNotNull(
            InventoryValidation.validateNutrition(
                id.aktiadi.semi.core.model.NutritionMetrics(sodiumMg = -1.0),
            ),
        )
        assertNotNull(
            InventoryValidation.validateNutrition(
                id.aktiadi.semi.core.model.NutritionMetrics(sugarGrams = Double.NaN),
            ),
        )

        val emptyNum = InventoryValidation.parseOptionalPositiveDouble("  ")
        assertTrue(emptyNum is AppResult.Success && emptyNum.data == null)
        val commaNum = InventoryValidation.parseOptionalPositiveDouble("12,5")
        assertTrue(commaNum is AppResult.Success && commaNum.data == 12.5)
        assertTrue(InventoryValidation.parseOptionalPositiveDouble("abc") is AppResult.Failure)
        assertTrue(InventoryValidation.parseOptionalPositiveDouble("-3") is AppResult.Failure)
    }
}

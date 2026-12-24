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
}

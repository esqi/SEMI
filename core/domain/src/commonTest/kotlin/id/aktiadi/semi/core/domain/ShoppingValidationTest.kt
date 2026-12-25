package id.aktiadi.semi.core.domain

import id.aktiadi.semi.core.model.ShoppingItemId
import id.aktiadi.semi.core.model.ShoppingListItem
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ShoppingValidationTest {

    @Test
    fun validateLabelRejectsBlankAndOversizedUtf8() {
        assertNotNull(ShoppingValidation.validateLabel(""))
        assertNotNull(ShoppingValidation.validateLabel("   "))
        assertNull(ShoppingValidation.validateLabel("Susu UHT 1L"))
        // 54 3-byte Japanese chars = 162 UTF-8 bytes > 160
        assertNotNull(ShoppingValidation.validateLabel("牛".repeat(54)))
        assertNull(ShoppingValidation.validateLabel("牛".repeat(53)))
    }

    @Test
    fun validateCategoryAndBudgetCapCheckBounds() {
        assertNull(ShoppingValidation.validateCategory(null))
        assertNull(ShoppingValidation.validateCategory("  "))
        assertNull(ShoppingValidation.validateCategory("Fridge"))
        assertNotNull(ShoppingValidation.validateCategory("あ".repeat(22))) // 66 bytes > 64

        assertNull(ShoppingValidation.validateBudgetCap(null))
        assertNull(ShoppingValidation.validateBudgetCap(0L))
        assertNull(ShoppingValidation.validateBudgetCap(100_000L))
        assertNotNull(ShoppingValidation.validateBudgetCap(-1L))
    }

    @Test
    fun validateItemChecksNumericAndStoreBounds() {
        val valid = ShoppingListItem(
            id = ShoppingItemId("1"),
            label = "Milk",
            deficitQty = 350.0,
            suggestedPackCount = 1,
            suggestedPackQty = 1.0,
            estCostMinor = 250L,
            suggestedStoreName = "Gyomu Super",
            category = "Fridge",
        )
        assertNull(ShoppingValidation.validateItem(valid))
        assertNotNull(ShoppingValidation.validateItem(valid.copy(deficitQty = -5.0)))
        assertNotNull(ShoppingValidation.validateItem(valid.copy(suggestedPackCount = 0)))
        assertNotNull(ShoppingValidation.validateItem(valid.copy(suggestedPackQty = 0.0)))
        assertNotNull(ShoppingValidation.validateItem(valid.copy(suggestedPackQty = Double.NaN)))
        assertNotNull(ShoppingValidation.validateItem(valid.copy(estCostMinor = -10L)))
        assertNotNull(ShoppingValidation.validateItem(valid.copy(suggestedStoreName = "店".repeat(41))))
    }
}

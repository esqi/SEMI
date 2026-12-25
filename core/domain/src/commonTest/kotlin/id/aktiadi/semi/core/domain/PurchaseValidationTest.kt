package id.aktiadi.semi.core.domain

import id.aktiadi.semi.core.model.IngredientId
import id.aktiadi.semi.core.model.PhotoId
import id.aktiadi.semi.core.model.UnitType
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class PurchaseValidationTest {
    @Test
    fun validatesStoreNameUtf8AndDuplicates() {
        assertNotNull(PurchaseValidation.validateStoreName("   "))
        assertNull(PurchaseValidation.validateStoreName("Gyomu Super"))
        assertNotNull(PurchaseValidation.validateStoreName("gyomu super", setOf("Gyomu Super")))
        // 41 CJK chars × 3 bytes = 123 UTF-8 bytes > 120
        assertNotNull(PurchaseValidation.validateStoreName("あ".repeat(41)))
        assertNull(PurchaseValidation.validateStoreName("あ".repeat(40)))
    }

    @Test
    fun validatesStoreAddressUtf8() {
        assertNull(PurchaseValidation.validateStoreAddress(null))
        assertNull(PurchaseValidation.validateStoreAddress(""))
        assertNotNull(PurchaseValidation.validateStoreAddress("あ".repeat(101)))
    }

    @Test
    fun validatesPurchaseLinesAndReceiptLimit() {
        assertNotNull(PurchaseValidation.validatePurchaseLines(emptyList()))
        val valid = LogPurchaseLineInput(
            ingredientId = IngredientId("i1"),
            ingredientName = "Milk",
            totalPriceMinor = 250L,
            packQty = 1.0,
            unit = UnitType.LITER,
            packCount = 2,
        )
        assertNull(PurchaseValidation.validatePurchaseLines(listOf(valid)))
        assertNotNull(PurchaseValidation.validatePurchaseLines(listOf(valid.copy(totalPriceMinor = -1L))))
        assertNotNull(PurchaseValidation.validatePurchaseLines(listOf(valid.copy(packQty = 0.0))))
        assertNotNull(PurchaseValidation.validatePurchaseLines(listOf(valid.copy(packCount = 21))))

        assertNull(PurchaseValidation.validateReceiptPhotos((1..5).map { PhotoId("p$it") }))
        assertNotNull(PurchaseValidation.validateReceiptPhotos((1..6).map { PhotoId("p$it") }))
    }

    @Test
    fun rejectsPurchasesExceedingAtomicBatchOpCap() {
        val splitHeavyLine = (1..25).map { idx ->
            LogPurchaseLineInput(
                ingredientId = IngredientId("i$idx"),
                ingredientName = "Item $idx",
                totalPriceMinor = 100L,
                packQty = 1.0,
                unit = UnitType.PIECE,
                packCount = 20,
                splitBatches = true,
            )
        }
        assertNotNull(PurchaseValidation.validatePurchaseLines(splitHeavyLine))
    }
}

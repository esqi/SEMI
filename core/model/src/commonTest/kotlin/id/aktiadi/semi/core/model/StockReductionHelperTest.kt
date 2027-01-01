package id.aktiadi.semi.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StockReductionHelperTest {

    private fun ingredient(
        baseUnit: UnitType = UnitType.GRAM,
        qty: Double = 1000.0,
        mode: TrackingMode = TrackingMode.EXACT,
        usualPackQty: Double? = null,
        usualPackUnit: UnitType? = null,
    ) = Ingredient(
        id = IngredientId("i1"),
        name = "Item",
        defaultZone = StorageZone.FRIDGE,
        trackingMode = mode,
        baseUnit = baseUnit,
        cachedTotalQty = qty,
        usualPackQty = usualPackQty,
        usualPackUnit = usualPackUnit,
    )

    @Test
    fun quickReductionOptions_massVolumeAndCountRespectStockBounds() {
        val oneKg = ingredient(UnitType.GRAM, 1000.0)
        assertEquals(listOf(250.0, 500.0), StockReductionHelper.quickReductionOptions(oneKg).map { it.amountBaseQty })

        val twoPointFiveKg = ingredient(UnitType.GRAM, 2500.0)
        assertEquals(
            listOf("- 250 g", "- 500 g", "- 1 kg"),
            StockReductionHelper.quickReductionOptions(twoPointFiveKg).map { it.label },
        )

        val fiftyGrams = ingredient(UnitType.GRAM, 50.0)
        assertTrue(StockReductionHelper.quickReductionOptions(fiftyGrams).isEmpty())

        val twoLiters = ingredient(UnitType.MILLILITER, 2000.0)
        assertEquals(listOf(250.0, 500.0, 1000.0), StockReductionHelper.quickReductionOptions(twoLiters).map { it.amountBaseQty })

        val twelveEggs = ingredient(UnitType.PIECE, 12.0)
        assertEquals(listOf(2.0, 5.0, 10.0), StockReductionHelper.quickReductionOptions(twelveEggs).map { it.amountBaseQty })

        val oneEgg = ingredient(UnitType.PIECE, 1.0)
        assertTrue(StockReductionHelper.quickReductionOptions(oneEgg).isEmpty())
    }

    @Test
    fun quickReductionOptions_includesAndDeduplicatesUsualPack_andSkipsLevel() {
        val withPack = ingredient(UnitType.GRAM, 2000.0, usualPackQty = 0.5, usualPackUnit = UnitType.KILOGRAM)
        val opts = StockReductionHelper.quickReductionOptions(withPack)
        assertEquals("- 1 pack (500 g)", opts.first().label)
        assertEquals(500.0, opts.first().amountBaseQty)
        assertEquals(1, opts.count { it.amountBaseQty == 500.0 })

        val level = ingredient(UnitType.MILLILITER, 2000.0, mode = TrackingMode.LEVEL)
        assertTrue(StockReductionHelper.quickReductionOptions(level).isEmpty())
    }

    @Test
    fun dialogPresetChips_buildsPackStepsHalfAndAll() {
        val chips = StockReductionHelper.dialogPresetChips(
            currentStockBaseQty = 1000.0,
            baseUnit = UnitType.GRAM,
            usualPackQty = 250.0,
            usualPackUnit = UnitType.GRAM,
        )
        assertEquals("1 pack", chips.first().label)
        assertEquals("All", chips.last().label)
        assertEquals(Quantity(1.0, UnitType.KILOGRAM), chips.last().quantity)
        assertTrue(chips.any { it.label == "100 g" })
        assertTrue(chips.any { it.label == "500 g" })
        // Half (500 g) duplicates the 500 g step, so it should not appear twice
        assertTrue(chips.none { it.label == "Half" })

        val oddMass = StockReductionHelper.dialogPresetChips(700.0, UnitType.GRAM)
        assertTrue(oddMass.any { it.label == "Half" && it.quantity == Quantity(350.0, UnitType.GRAM) })
        assertEquals(Quantity(700.0, UnitType.GRAM), oddMass.last().quantity)

        val eggs = StockReductionHelper.dialogPresetChips(7.0, UnitType.PIECE)
        assertTrue(eggs.any { it.label == "Half" && it.quantity == Quantity(3.0, UnitType.PIECE) })
        assertEquals(Quantity(7.0, UnitType.PIECE), eggs.last().quantity)

        assertTrue(StockReductionHelper.dialogPresetChips(0.0, UnitType.GRAM).isEmpty())

        // Exact precision preserved for non-hundredth kg values and fractional pack sizes
        val oddKg = StockReductionHelper.dialogPresetChips(
            currentStockBaseQty = 1234.0,
            baseUnit = UnitType.GRAM,
            usualPackQty = 0.375,
            usualPackUnit = UnitType.KILOGRAM,
        )
        assertEquals(Quantity(375.0, UnitType.GRAM), oddKg.first { it.label == "1 pack" }.quantity)
        assertEquals(Quantity(1234.0, UnitType.GRAM), oddKg.last { it.label == "All" }.quantity)

        val overDeductRisk = StockReductionHelper.dialogPresetChips(1555.0, UnitType.GRAM)
        assertEquals(Quantity(1555.0, UnitType.GRAM), overDeductRisk.last { it.label == "All" }.quantity)
    }
}

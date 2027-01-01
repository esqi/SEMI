package id.aktiadi.semi.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ContainerSplitHelperTest {

    private fun milkIngredient(
        mode: TrackingMode = TrackingMode.LEVEL,
        usualPackQty: Double? = 1.0,
        usualPackUnit: UnitType? = UnitType.LITER,
        cachedTotalQty: Double = 2000.0,
        activeBatchCount: Int = 1,
        stapleLevel: StapleLevel? = StapleLevel.FULL,
    ) = Ingredient(
        id = IngredientId("milk"),
        name = "Milk",
        defaultZone = StorageZone.FRIDGE,
        trackingMode = mode,
        baseUnit = UnitType.MILLILITER,
        cachedTotalQty = cachedTotalQty,
        activeBatchCount = activeBatchCount,
        stapleLevel = stapleLevel,
        usualPackQty = usualPackQty,
        usualPackUnit = usualPackUnit,
    )

    private fun batch(qty: Double, unit: UnitType = UnitType.LITER) = StockBatch(
        id = BatchId("b1"),
        ingredientId = IngredientId("milk"),
        zone = StorageZone.FRIDGE,
        remainingQty = qty,
        unit = unit,
    )

    @Test
    fun splitEqual_exactAndRoundedRemainderPreserveSum() {
        assertEquals(listOf(1.0, 1.0), ContainerSplitHelper.splitEqual(2.0, 2))
        val thirds = ContainerSplitHelper.splitEqual(1.0, 3)
        assertEquals(3, thirds.size)
        assertEquals(1.0, thirds.sum(), 1e-9)
        assertTrue(thirds.all { it > 0.0 })

        val maxParts = ContainerSplitHelper.splitEqual(20.0, 20)
        assertEquals(20, maxParts.size)
        assertEquals(20.0, maxParts.sum(), 1e-9)
    }

    @Test
    fun splitEqual_rejectsInvalidInputs() {
        assertFailsWith<IllegalArgumentException> { ContainerSplitHelper.splitEqual(0.0, 2) }
        assertFailsWith<IllegalArgumentException> { ContainerSplitHelper.splitEqual(2.0, 1) }
        assertFailsWith<IllegalArgumentException> { ContainerSplitHelper.splitEqual(2.0, 21) }
    }

    @Test
    fun splitByContainerSize_handlesExactAndRemainderAndRejectsOversized() {
        assertEquals(listOf(1.0, 1.0), ContainerSplitHelper.splitByContainerSize(2.0, 1.0))
        val withRem = ContainerSplitHelper.splitByContainerSize(2.5, 1.0)
        assertEquals(listOf(1.0, 1.0, 0.5), withRem)
        assertEquals(2.5, withRem.sum(), 1e-9)

        assertFailsWith<IllegalArgumentException> { ContainerSplitHelper.splitByContainerSize(1.0, 1.0) }
        assertFailsWith<IllegalArgumentException> { ContainerSplitHelper.splitByContainerSize(1.0, 2.0) }
        assertFailsWith<IllegalArgumentException> { ContainerSplitHelper.splitByContainerSize(25.0, 1.0) }
        assertFailsWith<IllegalArgumentException> { ContainerSplitHelper.splitByContainerSize(2.0, 0.0) }

        val tiny = ContainerSplitHelper.splitByContainerSize(0.00005, 0.00002)
        assertTrue(tiny.all { it > 0.0 })
        assertEquals(0.00005, tiny.sum(), 1e-9)
    }

    @Test
    fun defaultSplitCountAndSize_convertUnitsAndFallback() {
        val milk = milkIngredient(usualPackQty = 1000.0, usualPackUnit = UnitType.MILLILITER)
        assertEquals(1.0, ContainerSplitHelper.defaultContainerSizeInBatchUnit(batch(2.0, UnitType.LITER), milk))
        assertEquals(2, ContainerSplitHelper.defaultSplitCount(batch(2.0, UnitType.LITER), milk))
        assertEquals(3, ContainerSplitHelper.defaultSplitCount(batch(2.5, UnitType.LITER), milk))

        val noPack = milkIngredient(usualPackQty = null, usualPackUnit = null)
        assertNull(ContainerSplitHelper.defaultContainerSizeInBatchUnit(batch(2.0), noPack))
        assertEquals(2, ContainerSplitHelper.defaultSplitCount(batch(2.0), noPack))

        val incompatible = milkIngredient(usualPackQty = 1.0, usualPackUnit = UnitType.GRAM)
        assertNull(ContainerSplitHelper.defaultContainerSizeInBatchUnit(batch(2.0), incompatible))
    }

    @Test
    fun oversizedChecks_respectModeCountLevelAndTolerance() {
        val milk = milkIngredient(usualPackQty = 1.0, usualPackUnit = UnitType.LITER)
        assertTrue(ContainerSplitHelper.isOversizedContainer(batch(2.0, UnitType.LITER), milk))
        assertTrue(ContainerSplitHelper.isOversizedContainer(batch(2000.0, UnitType.MILLILITER), milk))
        assertFalse(ContainerSplitHelper.isOversizedContainer(batch(1.0, UnitType.LITER), milk))
        assertFalse(ContainerSplitHelper.isOversizedContainer(batch(1.04, UnitType.LITER), milk))
        assertFalse(ContainerSplitHelper.isOversizedContainer(batch(2.0), milk.copy(trackingMode = TrackingMode.EXACT)))

        assertTrue(ContainerSplitHelper.isOversizedSingleContainer(milk))
        assertFalse(ContainerSplitHelper.isOversizedSingleContainer(milk.copy(activeBatchCount = 2)))
        assertFalse(ContainerSplitHelper.isOversizedSingleContainer(milk.copy(stapleLevel = StapleLevel.OUT)))
        assertFalse(ContainerSplitHelper.isOversizedSingleContainer(milk.copy(cachedTotalQty = 1000.0)))
        assertFalse(ContainerSplitHelper.isOversizedSingleContainer(milk.copy(trackingMode = TrackingMode.EXACT)))
    }
}

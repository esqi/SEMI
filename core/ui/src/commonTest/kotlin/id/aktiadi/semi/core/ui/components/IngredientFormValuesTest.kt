package id.aktiadi.semi.core.ui.components

import id.aktiadi.semi.core.model.IngredientCategory
import id.aktiadi.semi.core.model.StorageZone
import id.aktiadi.semi.core.model.TrackingMode
import id.aktiadi.semi.core.model.UnitType
import kotlin.test.Test
import kotlin.test.assertEquals

class IngredientFormValuesTest {

    @Test
    fun autoSuggestAndCategoryDefaultsRespectManualOverrides() {
        // Typing "Susu" auto-suggests DAIRY_EGGS -> FRIDGE / EXACT / MILLILITER
        val milk = IngredientFormValues().withName("Susu")
        assertEquals(IngredientCategory.DAIRY_EGGS, milk.category)
        assertEquals(StorageZone.FRIDGE, milk.defaultZone)
        assertEquals(TrackingMode.EXACT, milk.trackingMode)
        assertEquals(UnitType.MILLILITER, milk.baseUnit)

        // Manual zone override survives later category change
        val withFreezer = milk.withZone(StorageZone.FREEZER)
            .withCategory(IngredientCategory.SEASONING_SAUCE)
        assertEquals(IngredientCategory.SEASONING_SAUCE, withFreezer.category)
        assertEquals(StorageZone.FREEZER, withFreezer.defaultZone)
        assertEquals(TrackingMode.LEVEL, withFreezer.trackingMode)

        // Manual usualPackUnit survives category change; explicit baseUnit change resets it
        val withKgPack = IngredientFormValues()
            .withName("Chicken")
            .withUsualPackUnit(UnitType.KILOGRAM)
            .withCategory(IngredientCategory.VEGETABLES)
        assertEquals(UnitType.KILOGRAM, withKgPack.usualPackUnit)
        assertEquals(UnitType.GRAM, withKgPack.baseUnit)
        val switchedBase = withKgPack.withBaseUnit(UnitType.PIECE)
        assertEquals(UnitType.PIECE, switchedBase.baseUnit)
        assertEquals(UnitType.PIECE, switchedBase.usualPackUnit)
    }
}

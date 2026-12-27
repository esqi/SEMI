package id.aktiadi.semi.core.ui.components

import id.aktiadi.semi.core.model.CanonicalIngredientCatalog
import id.aktiadi.semi.core.model.CanonicalIngredientId
import id.aktiadi.semi.core.model.IngredientCategory
import id.aktiadi.semi.core.model.IngredientForm
import id.aktiadi.semi.core.model.StorageZone
import id.aktiadi.semi.core.model.TrackingMode
import id.aktiadi.semi.core.model.UnitType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class IngredientFormValuesTest {

    @Test
    fun autoSuggestAndCategoryDefaultsRespectManualOverrides() {
        // Typing "Susu" auto-suggests DAIRY_EGGS -> FRIDGE / EXACT / MILLILITER and LIQUID form
        val milk = IngredientFormValues().withName("Susu")
        assertEquals(IngredientCategory.DAIRY_EGGS, milk.category)
        assertEquals(IngredientForm.LIQUID, milk.form)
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

    @Test
    fun canonicalLinkingPreservesLocalNameAndUnlinksOnFormChange() {
        val garlicSeed = CanonicalIngredientCatalog.findById(CanonicalIngredientId("garlic__fresh_whole"))!!
        val linked = IngredientFormValues()
            .withName("Bawang putih")
            .withZone(StorageZone.FRIDGE)
            .withCanonical(garlicSeed)

        assertEquals("Bawang putih", linked.name)
        assertEquals(CanonicalIngredientId("garlic__fresh_whole"), linked.canonicalIngredientId)
        assertEquals(IngredientForm.FRESH_WHOLE, linked.form)
        // Manual zone override preserved
        assertEquals(StorageZone.FRIDGE, linked.defaultZone)

        // Changing form away from linked canonical unlinks it cleanly
        val changedForm = linked.withForm(IngredientForm.POWDER)
        assertEquals(IngredientForm.POWDER, changedForm.form)
        assertNull(changedForm.canonicalIngredientId)
        assertNull(changedForm.canonicalLabel)

        // Clearing name clears canonical link
        val cleared = linked.withName("")
        assertNull(cleared.canonicalIngredientId)

        // Editing name away from linked item unlinks stale canonical ID
        val renamed = linked.withName("Salmon fillet")
        assertNull(renamed.canonicalIngredientId)
        assertNull(renamed.canonicalLabel)

        // Deleting form keyword reverts auto-detected form to OTHER when user hasn't picked form manually
        val autoPowder = IngredientFormValues().withName("Garlic powder")
        assertEquals(IngredientForm.POWDER, autoPowder.form)
        val reverted = autoPowder.withName("Garlic")
        assertEquals(IngredientForm.OTHER, reverted.form)
    }
}

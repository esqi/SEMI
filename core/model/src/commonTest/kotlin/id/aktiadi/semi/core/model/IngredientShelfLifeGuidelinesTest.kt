package id.aktiadi.semi.core.model

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class IngredientShelfLifeGuidelinesTest {

    @Test
    fun displayLabelAndDefaultsCoverAllCategories() {
        for (category in IngredientCategory.entries) {
            assertTrue(category.displayLabel.isNotBlank())
            val defaults = IngredientShelfLifeGuidelines.defaultsFor(category)
            assertNotNull(defaults.defaultZone)
        }
        assertEquals(StorageZone.PANTRY, IngredientShelfLifeGuidelines.defaultsFor(IngredientCategory.SEASONING_SAUCE).defaultZone)
        assertEquals(TrackingMode.LEVEL, IngredientShelfLifeGuidelines.defaultsFor(IngredientCategory.SEASONING_SAUCE).trackingMode)
        assertEquals(StorageZone.FREEZER, IngredientShelfLifeGuidelines.defaultsFor(IngredientCategory.FROZEN_READY).defaultZone)
        assertEquals(UnitType.MILLILITER, IngredientShelfLifeGuidelines.defaultsFor(IngredientCategory.DAIRY_EGGS).baseUnit)
        assertEquals(UnitType.MILLILITER, IngredientShelfLifeGuidelines.defaultsFor(IngredientCategory.BEVERAGES).baseUnit)
    }

    @Test
    fun suggestedShelfLifeDaysRespectsZoneSafetyAndCalculatesDate() {
        val base = LocalDate(2026, 12, 27)
        assertEquals(2, IngredientShelfLifeGuidelines.suggestedShelfLifeDays(IngredientCategory.MEAT_POULTRY, StorageZone.FRIDGE))
        assertEquals(90, IngredientShelfLifeGuidelines.suggestedShelfLifeDays(IngredientCategory.MEAT_POULTRY, StorageZone.FREEZER))
        assertNull(IngredientShelfLifeGuidelines.suggestedShelfLifeDays(IngredientCategory.MEAT_POULTRY, StorageZone.PANTRY))
        assertNull(IngredientShelfLifeGuidelines.suggestedShelfLifeDays(IngredientCategory.SEAFOOD, StorageZone.PANTRY))
        assertNull(IngredientShelfLifeGuidelines.suggestedShelfLifeDays(IngredientCategory.DAIRY_EGGS, StorageZone.PANTRY))
        assertNull(IngredientShelfLifeGuidelines.suggestedShelfLifeDays(IngredientCategory.TOFU_SOY_PLANT, StorageZone.PANTRY))
        assertNull(IngredientShelfLifeGuidelines.suggestedShelfLifeDays(IngredientCategory.SEASONING_SAUCE, StorageZone.FREEZER))
        assertNull(IngredientShelfLifeGuidelines.suggestedShelfLifeDays(IngredientCategory.BEVERAGES, StorageZone.FREEZER))
        assertNull(IngredientShelfLifeGuidelines.suggestedShelfLifeDays(IngredientCategory.FROZEN_READY, StorageZone.PANTRY))
        assertNull(IngredientShelfLifeGuidelines.suggestedShelfLifeDays(IngredientCategory.OTHER, StorageZone.FRIDGE))

        assertEquals(
            LocalDate(2026, 12, 29),
            IngredientShelfLifeGuidelines.suggestedExpiryDate(base, IngredientCategory.MEAT_POULTRY, StorageZone.FRIDGE),
        )
        assertEquals(
            LocalDate(2027, 1, 3),
            IngredientShelfLifeGuidelines.suggestedExpiryDate(base, IngredientCategory.VEGETABLES, StorageZone.FRIDGE),
        )
        assertNull(
            IngredientShelfLifeGuidelines.suggestedExpiryDate(base, IngredientCategory.OTHER, StorageZone.PANTRY),
        )
    }

    @Test
    fun suggestCategoryFromNameHandlesMultilingualKeywordsAndDisambiguation() {
        assertNull(IngredientShelfLifeGuidelines.suggestCategoryFromName(""))
        assertNull(IngredientShelfLifeGuidelines.suggestCategoryFromName("   "))
        assertNull(IngredientShelfLifeGuidelines.suggestCategoryFromName("Mystery Ingredient XYZ"))

        // English
        assertEquals(IngredientCategory.MEAT_POULTRY, IngredientShelfLifeGuidelines.suggestCategoryFromName("Chicken breast"))
        assertEquals(IngredientCategory.MEAT_POULTRY, IngredientShelfLifeGuidelines.suggestCategoryFromName("Ribeye steak"))
        assertEquals(IngredientCategory.SEAFOOD, IngredientShelfLifeGuidelines.suggestCategoryFromName("Salmon fillet"))
        assertEquals(IngredientCategory.DAIRY_EGGS, IngredientShelfLifeGuidelines.suggestCategoryFromName("Fresh Milk"))
        assertEquals(IngredientCategory.VEGETABLES, IngredientShelfLifeGuidelines.suggestCategoryFromName("Garlic"))
        assertEquals(IngredientCategory.FRUITS, IngredientShelfLifeGuidelines.suggestCategoryFromName("Green apple"))
        assertEquals(IngredientCategory.TOFU_SOY_PLANT, IngredientShelfLifeGuidelines.suggestCategoryFromName("Silken tofu"))
        assertEquals(IngredientCategory.GRAINS_NOODLES, IngredientShelfLifeGuidelines.suggestCategoryFromName("Jasmine rice"))
        assertEquals(IngredientCategory.BEVERAGES, IngredientShelfLifeGuidelines.suggestCategoryFromName("Green tea"))
        assertEquals(IngredientCategory.SNACKS_BAKERY, IngredientShelfLifeGuidelines.suggestCategoryFromName("Sourdough bread"))

        // Disambiguation (modifiers & food-safety priority before generic nouns)
        assertEquals(IngredientCategory.FROZEN_READY, IngredientShelfLifeGuidelines.suggestCategoryFromName("Frozen chicken nuggets"))
        assertEquals(IngredientCategory.SEASONING_SAUCE, IngredientShelfLifeGuidelines.suggestCategoryFromName("Garlic powder"))
        assertEquals(IngredientCategory.SEASONING_SAUCE, IngredientShelfLifeGuidelines.suggestCategoryFromName("Soy sauce"))
        assertEquals(IngredientCategory.SEASONING_SAUCE, IngredientShelfLifeGuidelines.suggestCategoryFromName("Condensed milk"))
        assertEquals(IngredientCategory.SEASONING_SAUCE, IngredientShelfLifeGuidelines.suggestCategoryFromName("Coconut milk"))
        assertEquals(IngredientCategory.SEASONING_SAUCE, IngredientShelfLifeGuidelines.suggestCategoryFromName("Santan"))
        assertEquals(IngredientCategory.BEVERAGES, IngredientShelfLifeGuidelines.suggestCategoryFromName("Soy milk"))
        assertEquals(IngredientCategory.VEGETABLES, IngredientShelfLifeGuidelines.suggestCategoryFromName("Red bell pepper"))
        assertEquals(IngredientCategory.VEGETABLES, IngredientShelfLifeGuidelines.suggestCategoryFromName("Sugar snap peas"))
        assertEquals(IngredientCategory.VEGETABLES, IngredientShelfLifeGuidelines.suggestCategoryFromName("Ginger"))
        assertEquals(IngredientCategory.VEGETABLES, IngredientShelfLifeGuidelines.suggestCategoryFromName("Jahe"))
        assertEquals(IngredientCategory.MEAT_POULTRY, IngredientShelfLifeGuidelines.suggestCategoryFromName("Honey glazed ham"))
        assertEquals(IngredientCategory.MEAT_POULTRY, IngredientShelfLifeGuidelines.suggestCategoryFromName("Soy sauce chicken"))

        // Indonesian
        assertEquals(IngredientCategory.DAIRY_EGGS, IngredientShelfLifeGuidelines.suggestCategoryFromName("Susu UHT"))
        assertEquals(IngredientCategory.MEAT_POULTRY, IngredientShelfLifeGuidelines.suggestCategoryFromName("Daging ayam"))
        assertEquals(IngredientCategory.SEAFOOD, IngredientShelfLifeGuidelines.suggestCategoryFromName("Ikan salmon"))
        assertEquals(IngredientCategory.SEASONING_SAUCE, IngredientShelfLifeGuidelines.suggestCategoryFromName("Kecap manis"))
        assertEquals(IngredientCategory.VEGETABLES, IngredientShelfLifeGuidelines.suggestCategoryFromName("Bawang putih"))
        assertEquals(IngredientCategory.TOFU_SOY_PLANT, IngredientShelfLifeGuidelines.suggestCategoryFromName("Tempe"))

        // Japanese (including false-positive & salted-protein regressions)
        assertEquals(IngredientCategory.TOFU_SOY_PLANT, IngredientShelfLifeGuidelines.suggestCategoryFromName("木綿豆腐"))
        assertEquals(IngredientCategory.TOFU_SOY_PLANT, IngredientShelfLifeGuidelines.suggestCategoryFromName("油揚げ"))
        assertEquals(IngredientCategory.SEASONING_SAUCE, IngredientShelfLifeGuidelines.suggestCategoryFromName("醤油"))
        assertEquals(IngredientCategory.DAIRY_EGGS, IngredientShelfLifeGuidelines.suggestCategoryFromName("牛乳"))
        assertEquals(IngredientCategory.SEAFOOD, IngredientShelfLifeGuidelines.suggestCategoryFromName("塩鮭"))
        assertEquals(IngredientCategory.MEAT_POULTRY, IngredientShelfLifeGuidelines.suggestCategoryFromName("塩豚"))
        assertEquals(IngredientCategory.FRUITS, IngredientShelfLifeGuidelines.suggestCategoryFromName("すいか"))
        assertEquals(IngredientCategory.VEGETABLES, IngredientShelfLifeGuidelines.suggestCategoryFromName("水菜"))
        assertEquals(IngredientCategory.VEGETABLES, IngredientShelfLifeGuidelines.suggestCategoryFromName("貝割れ大根"))
        assertEquals(IngredientCategory.FROZEN_READY, IngredientShelfLifeGuidelines.suggestCategoryFromName("水餃子"))
        assertEquals(IngredientCategory.FROZEN_READY, IngredientShelfLifeGuidelines.suggestCategoryFromName("冷凍餃子"))
        assertEquals(IngredientCategory.VEGETABLES, IngredientShelfLifeGuidelines.suggestCategoryFromName("キャベツ"))
    }
}

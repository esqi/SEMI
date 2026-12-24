package id.aktiadi.semi.core.model

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class FoodSafetyGuidelinesTest {
    @Test
    fun computesDefaultSafeStorageDates() {
        val cooked = LocalDate(2026, 12, 24)
        assertEquals(LocalDate(2026, 12, 26), FoodSafetyGuidelines.recommendedEatBy(cooked, FoodCategory.SEAFOOD, StorageZone.FRIDGE))
        assertEquals(LocalDate(2026, 12, 26), FoodSafetyGuidelines.recommendedEatBy(cooked, FoodCategory.RICE_PASTA, StorageZone.FRIDGE))
        assertEquals(LocalDate(2026, 12, 26), FoodSafetyGuidelines.recommendedEatBy(cooked, FoodCategory.EGG_CREAMY_SANTAN, StorageZone.FRIDGE))
        assertEquals(LocalDate(2026, 12, 27), FoodSafetyGuidelines.recommendedEatBy(cooked, FoodCategory.GENERAL, StorageZone.FRIDGE))
        assertEquals(LocalDate(2027, 2, 22), FoodSafetyGuidelines.recommendedEatBy(cooked, FoodCategory.MEAT_POULTRY, StorageZone.FREEZER))
    }

    @Test
    fun rejectsPantryForPreparedMeals() {
        assertFailsWith<IllegalArgumentException> {
            FoodSafetyGuidelines.defaultDays(FoodCategory.MEAT_POULTRY, StorageZone.PANTRY)
        }
    }

    @Test
    fun classifiesFreshnessStatus() {
        val eatBy = LocalDate(2026, 12, 26)
        assertEquals(FreshnessStatus.SAFE, FoodSafetyGuidelines.freshnessStatus(LocalDate(2026, 12, 25), eatBy))
        assertEquals(FreshnessStatus.EAT_TODAY, FoodSafetyGuidelines.freshnessStatus(LocalDate(2026, 12, 26), eatBy))
        assertEquals(FreshnessStatus.PAST_SAFE_WINDOW, FoodSafetyGuidelines.freshnessStatus(LocalDate(2026, 12, 27), eatBy))
    }
}

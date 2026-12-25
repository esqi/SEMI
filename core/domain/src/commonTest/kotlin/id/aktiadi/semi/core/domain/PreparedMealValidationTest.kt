package id.aktiadi.semi.core.domain

import id.aktiadi.semi.core.model.NutritionMetrics
import id.aktiadi.semi.core.model.StorageZone
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class PreparedMealValidationTest {
    @Test
    fun validatesMealTitleServingsZoneAndCost() {
        assertNotNull(PreparedMealValidation.validateTitle("  "))
        assertNull(PreparedMealValidation.validateTitle("Chicken Curry"))
        assertNotNull(PreparedMealValidation.validateTitle("あ".repeat(41)))

        assertNotNull(PreparedMealValidation.validateServings(0, 0))
        assertNotNull(PreparedMealValidation.validateServings(2, 3))
        assertNull(PreparedMealValidation.validateServings(4, 2))

        assertNotNull(PreparedMealValidation.validateZone(StorageZone.PANTRY))
        assertNull(PreparedMealValidation.validateZone(StorageZone.FRIDGE))
        assertNull(PreparedMealValidation.validateZone(StorageZone.FREEZER))

        assertNotNull(PreparedMealValidation.validateCostPerServing(-1L))
        assertNull(PreparedMealValidation.validateCostPerServing(0L))
    }

    @Test
    fun validatesOptionalNutritionMetrics() {
        assertNull(InventoryValidation.validateNutrition(null))
        assertNull(InventoryValidation.validateNutrition(NutritionMetrics(kcal = 120.0, sodiumMg = 500.0)))
        assertNotNull(InventoryValidation.validateNutrition(NutritionMetrics(sugarGrams = -1.0)))
        assertNotNull(InventoryValidation.validateNutrition(NutritionMetrics(kcal = Double.NaN)))
        assertNotNull(InventoryValidation.validateNutrition(NutritionMetrics(kcal = 100_001.0)))
        assertNotNull(InventoryValidation.validateNutrition(NutritionMetrics(sodiumMg = 1_000_001.0)))
    }
}

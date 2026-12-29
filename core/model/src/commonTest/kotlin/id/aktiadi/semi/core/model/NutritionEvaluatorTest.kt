package id.aktiadi.semi.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NutritionEvaluatorTest {
    @Test
    fun computesPerServingAndFlagsHighSodiumRed() {
        val estimate = NutritionEvaluator.calculatePerServing(
            ingredients = listOf(
                200.0 to NutritionMetrics(kcal = 165.0, sugarGrams = 0.0, sodiumMg = 70.0),
                20.0 to NutritionMetrics(kcal = 60.0, sugarGrams = 30.0, sodiumMg = 4000.0),
                10.0 to null,
            ),
            servings = 1,
        )
        assertEquals(2, estimate.coveredIngredients)
        assertEquals(3, estimate.totalIngredients)
        assertTrue(estimate.isPartial)
        assertEquals(342.0, estimate.metrics.kcal)
        assertEquals(940.0, estimate.metrics.sodiumMg)
        assertEquals(GglBadge.RED, estimate.badge)
    }

    @Test
    fun returnsNullBadgeWhenNoNutritionDataOrAllEmptyMetrics() {
        val estimate = NutritionEvaluator.calculatePerServing(
            ingredients = listOf(100.0 to null, 50.0 to NutritionMetrics()),
            servings = 2,
        )
        assertEquals(0, estimate.coveredIngredients)
        assertNull(estimate.badge)
        assertNull(NutritionEvaluator.evaluateBadge(NutritionMetrics(kcal = 200.0)))
    }

    @Test
    fun classifiesGreenWhenWithinSafeShare() {
        val badge = NutritionEvaluator.evaluateBadge(NutritionMetrics(sugarGrams = 4.0, sodiumMg = 200.0, fatGrams = 5.0))
        assertEquals(GglBadge.GREEN, badge)
    }

    @Test
    fun evaluatesFatShareInGglBadge() {
        assertEquals(GglBadge.RED, NutritionEvaluator.evaluateBadge(NutritionMetrics(fatGrams = 25.0)))
        assertEquals(GglBadge.YELLOW, NutritionEvaluator.evaluateBadge(NutritionMetrics(fatGrams = 12.0)))
        assertEquals(GglBadge.GREEN, NutritionEvaluator.evaluateBadge(NutritionMetrics(fatGrams = 5.0)))
    }

    @Test
    fun scalesPieceBasedNutritionPerSinglePiece() {
        val estimate = NutritionEvaluator.calculatePerServingForUnits(
            ingredients = listOf(
                NutritionIngredientInput(
                    baseQty = 2.0,
                    baseUnit = UnitType.PIECE,
                    metrics = NutritionMetrics(kcal = 70.0, fatGrams = 5.0, proteinGrams = 6.0),
                ),
            ),
            servings = 1,
        )
        assertEquals(140.0, estimate.metrics.kcal)
        assertEquals(10.0, estimate.metrics.fatGrams)
        assertEquals(12.0, estimate.metrics.proteinGrams)
        assertEquals(GglBadge.GREEN, estimate.badge)
    }
}

package id.aktiadi.semi.core.domain

import id.aktiadi.semi.core.model.BatchId
import id.aktiadi.semi.core.model.Ingredient
import id.aktiadi.semi.core.model.IngredientId
import id.aktiadi.semi.core.model.Recipe
import id.aktiadi.semi.core.model.RecipeId
import id.aktiadi.semi.core.model.RecipeIngredient
import id.aktiadi.semi.core.model.StapleLevel
import id.aktiadi.semi.core.model.StockBatch
import id.aktiadi.semi.core.model.StorageZone
import id.aktiadi.semi.core.model.TrackingMode
import id.aktiadi.semi.core.model.UnitType
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UseCasesTest {
    private val matchUseCase = CalculateRecipeMatchUseCase()
    private val fefoUseCase = ComputeFefoDeductionUseCase()

    @Test
    fun aggregatesDuplicateIngredientsBeforeCheckingStock() {
        val butterId = IngredientId("butter")
        val butter = Ingredient(
            id = butterId,
            name = "Butter",
            defaultZone = StorageZone.FRIDGE,
            trackingMode = TrackingMode.EXACT,
            baseUnit = UnitType.GRAM,
            cachedTotalQty = 100.0,
        )
        val recipe = Recipe(
            id = RecipeId("cake"),
            title = "Cake",
            servings = 4,
            ingredients = listOf(
                RecipeIngredient(butterId, 70.0, UnitType.GRAM),
                RecipeIngredient(butterId, 60.0, UnitType.GRAM),
            ),
        )
        val result = matchUseCase(recipe, mapOf(butterId to butter))
        assertEquals(RecipeMatchBucket.ALMOST_READY, result.bucket)
        assertEquals(30.0, result.missingDeficits[butterId])
    }

    @Test
    fun flagsIncompatibleUnitFamilyInsteadOfReadyToCook() {
        val eggId = IngredientId("egg")
        val egg = Ingredient(
            id = eggId,
            name = "Egg",
            defaultZone = StorageZone.FRIDGE,
            trackingMode = TrackingMode.EXACT,
            baseUnit = UnitType.PIECE,
            cachedTotalQty = 10.0,
        )
        val recipe = Recipe(
            id = RecipeId("omelette"),
            title = "Omelette",
            servings = 1,
            ingredients = listOf(RecipeIngredient(eggId, 100.0, UnitType.GRAM)),
        )
        val result = matchUseCase(recipe, mapOf(eggId to egg))
        assertEquals(RecipeMatchBucket.ALMOST_READY, result.bucket)
        assertTrue(eggId in result.incompatibleIngredients)
    }

    @Test
    fun levelModeLowSatisfiesRecipeWhileOutDoesNot() {
        val oilId = IngredientId("oil")
        val saltId = IngredientId("salt")
        val map = mapOf(
            oilId to Ingredient(oilId, "Oil", StorageZone.PANTRY, TrackingMode.LEVEL, UnitType.MILLILITER, stapleLevel = StapleLevel.LOW),
            saltId to Ingredient(saltId, "Salt", StorageZone.PANTRY, TrackingMode.LEVEL, UnitType.GRAM, stapleLevel = StapleLevel.OUT),
        )
        val recipe = Recipe(
            id = RecipeId("stirfry"),
            title = "Stir Fry",
            servings = 2,
            ingredients = listOf(
                RecipeIngredient(oilId, 1.0, UnitType.TABLESPOON),
                RecipeIngredient(saltId, 1.0, UnitType.TEASPOON),
            ),
        )
        val result = matchUseCase(recipe, map)
        assertFalse(oilId in result.missingDeficits)
        assertTrue(saltId in result.missingDeficits)
        assertEquals(RecipeMatchBucket.ALMOST_READY, result.bucket)
    }

    @Test
    fun fefoConvertsBatchUnitsAndOrdersDatedBeforeUndated() {
        val milkId = IngredientId("milk")
        val batches = listOf(
            StockBatch(BatchId("undated"), milkId, StorageZone.FRIDGE, remainingQty = 1.0, unit = UnitType.LITER, expiryDate = null),
            StockBatch(BatchId("later"), milkId, StorageZone.FRIDGE, remainingQty = 0.5, unit = UnitType.LITER, expiryDate = LocalDate(2026, 12, 30)),
            StockBatch(BatchId("soon"), milkId, StorageZone.FRIDGE, remainingQty = 200.0, unit = UnitType.MILLILITER, expiryDate = LocalDate(2026, 12, 26)),
        )
        val plan = fefoUseCase(batches, deductBaseQty = 600.0)
        assertEquals(2, plan.steps.size)
        assertEquals(BatchId("soon"), plan.steps[0].batch.id)
        assertEquals(200.0, plan.steps[0].deductQty)
        assertEquals(BatchId("later"), plan.steps[1].batch.id)
        assertEquals(0.4, plan.steps[1].deductQty, absoluteTolerance = 1e-9)
        assertEquals(400.0, plan.steps[1].deductBaseQty, absoluteTolerance = 1e-9)
        assertFalse(plan.needsReconciliation)
    }

    @Test
    fun fefoReportsShortfallWhenInsufficientStock() {
        val milkId = IngredientId("milk")
        val batches = listOf(
            StockBatch(BatchId("only"), milkId, StorageZone.FRIDGE, remainingQty = 0.25, unit = UnitType.LITER, expiryDate = null),
        )
        val plan = fefoUseCase(batches, deductBaseQty = 500.0)
        assertTrue(plan.needsReconciliation)
        assertEquals(250.0, plan.remainingShortfallBaseQty, absoluteTolerance = 1e-9)
    }
}

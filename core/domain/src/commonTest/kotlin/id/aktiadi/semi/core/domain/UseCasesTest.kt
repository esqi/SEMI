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
import id.aktiadi.semi.core.model.Store
import id.aktiadi.semi.core.model.StoreId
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

    @Test
    fun ranksReadyExpiringFirstAndComputesDeficitEstimates() {
        val today = LocalDate(2026, 12, 25)
        val milkId = IngredientId("milk")
        val eggId = IngredientId("egg")
        val gyomu = Store(StoreId("s1"), "Gyomu Super")
        val byId = mapOf(
            milkId to Ingredient(
                id = milkId,
                name = "Milk",
                defaultZone = StorageZone.FRIDGE,
                trackingMode = TrackingMode.EXACT,
                baseUnit = UnitType.MILLILITER,
                cachedTotalQty = 150.0,
                nearestExpiry = LocalDate(2026, 12, 26),
                bestKnownStoreId = gyomu.id,
                bestKnownUnitPriceMinor = 200L,
                usualPackQty = 1.0,
                usualPackUnit = UnitType.LITER,
            ),
            eggId to Ingredient(
                id = eggId,
                name = "Egg",
                defaultZone = StorageZone.FRIDGE,
                trackingMode = TrackingMode.EXACT,
                baseUnit = UnitType.PIECE,
                cachedTotalQty = 6.0,
                nearestExpiry = LocalDate(2027, 1, 15),
            ),
        )
        val freshReady = Recipe(RecipeId("r1"), "Boiled Eggs", 2, ingredients = listOf(RecipeIngredient(eggId, 2.0, UnitType.PIECE)))
        val expiringReady = Recipe(RecipeId("r2"), "Egg Milk Toast", 1, ingredients = listOf(RecipeIngredient(eggId, 1.0, UnitType.PIECE), RecipeIngredient(milkId, 100.0, UnitType.MILLILITER)))
        val almostReady = Recipe(RecipeId("r3"), "Milk Pudding", 2, ingredients = listOf(RecipeIngredient(milkId, 500.0, UnitType.MILLILITER, ingredientName = "Milk")))

        val ranked = matchUseCase.rankMatches(
            listOf(
                matchUseCase(freshReady, byId, today),
                matchUseCase(almostReady, byId, today),
                matchUseCase(expiringReady, byId, today),
            ),
        )
        assertEquals(listOf(RecipeId("r2"), RecipeId("r1"), RecipeId("r3")), ranked.map { it.recipe.id })
        assertEquals(1, ranked.first().usesExpiringSoonCount)

        // Deficit: 500 - 150 = 350 mL -> pack rounds up to 1 × 1 L (1000 mL) -> ¥200 at Gyomu Super
        val estimates = matchUseCase.computeDeficitEstimates(ranked.last(), byId, mapOf(gyomu.id to gyomu))
        assertEquals(1, estimates.size)
        val est = estimates.first()
        assertEquals(350.0, est.missingBaseQty, absoluteTolerance = 1e-9)
        assertEquals(200L, est.estimatedCostMinor)
        assertEquals("Gyomu Super", est.suggestedStoreName)

        // Scaling 2x: 1000 - 150 = 850 mL missing
        val scaled = matchUseCase(almostReady, byId, today, servingMultiplier = 2.0)
        assertEquals(850.0, scaled.missingDeficits[milkId]!!, absoluteTolerance = 1e-9)
    }

    @Test
    fun deduplicatesIssueCountAndGuardsMixedFamilyLevelStaples() {
        val flourId = IngredientId("flour")
        val saltId = IngredientId("salt")
        val byId = mapOf(
            flourId to Ingredient(flourId, "Flour", StorageZone.PANTRY, TrackingMode.EXACT, UnitType.GRAM, cachedTotalQty = 50.0),
            saltId to Ingredient(
                id = saltId,
                name = "Salt",
                defaultZone = StorageZone.PANTRY,
                trackingMode = TrackingMode.LEVEL,
                baseUnit = UnitType.GRAM,
                stapleLevel = StapleLevel.OUT,
                bestKnownUnitPriceMinor = 300L,
            ),
        )
        val recipe = Recipe(
            id = RecipeId("mixed"),
            title = "Mixed Units",
            servings = 1,
            ingredients = listOf(
                RecipeIngredient(flourId, 100.0, UnitType.GRAM),
                RecipeIngredient(flourId, 1.0, UnitType.CUP),
                RecipeIngredient(saltId, 1.0, UnitType.TEASPOON),
            ),
        )
        val result = matchUseCase(recipe, byId)
        // flour is in BOTH missingDeficits and incompatibleIngredients, so issueCount must be 2 (not 3).
        assertEquals(2, result.issueCount)
        // salt is LEVEL with baseUnit=GRAM but requested in TEASPOON (VOLUME), so no mismatched price estimate.
        val estimates = matchUseCase.computeDeficitEstimates(result, byId)
        val saltEst = estimates.first { it.ingredientId == saltId }
        assertEquals(null, saltEst.estimatedCostMinor)
    }

    @Test
    fun computeRecipeNutritionIncludesQuantifiedLevelSeasoningsAndOptionalSelection() {
        val riceId = IngredientId("rice")
        val soyId = IngredientId("soy")
        val sugarId = IngredientId("sugar")
        val byId = mapOf(
            riceId to Ingredient(
                riceId, "Rice", StorageZone.PANTRY, TrackingMode.EXACT, UnitType.GRAM,
                nutritionPer100Unit = id.aktiadi.semi.core.model.NutritionMetrics(kcal = 130.0, carbsGrams = 28.0),
            ),
            soyId to Ingredient(
                soyId, "Soy Sauce", StorageZone.PANTRY, TrackingMode.LEVEL, UnitType.MILLILITER,
                stapleLevel = StapleLevel.FULL,
                nutritionPer100Unit = id.aktiadi.semi.core.model.NutritionMetrics(sodiumMg = 5000.0),
            ),
            sugarId to Ingredient(
                sugarId, "Sugar", StorageZone.PANTRY, TrackingMode.LEVEL, UnitType.GRAM,
                stapleLevel = StapleLevel.FULL,
                nutritionPer100Unit = id.aktiadi.semi.core.model.NutritionMetrics(kcal = 400.0, sugarGrams = 100.0),
            ),
        )
        val recipe = Recipe(
            id = RecipeId("r-soy"),
            title = "Soy Rice",
            servings = 2,
            ingredients = listOf(
                RecipeIngredient(riceId, 200.0, UnitType.GRAM),
                RecipeIngredient(soyId, 1.0, UnitType.TABLESPOON), // 15 mL -> 750 mg total -> 375 mg/srv
                RecipeIngredient(sugarId, 10.0, UnitType.GRAM, isOptional = true),
            ),
        )
        val useCase = ComputeRecipeNutritionUseCase()
        val baseEst = useCase(recipe, byId, servings = 2, includedOptionalIds = emptySet())
        assertEquals(2, baseEst.coveredIngredients)
        assertEquals(2, baseEst.totalIngredients)
        assertEquals(375.0, baseEst.metrics.sodiumMg!!, absoluteTolerance = 1e-6)
        assertEquals(id.aktiadi.semi.core.model.GglBadge.YELLOW, baseEst.badge)

        val withOpt = useCase(recipe, byId, servings = 2, includedOptionalIds = setOf(sugarId))
        assertEquals(3, withOpt.coveredIngredients)
        assertEquals(5.0, withOpt.metrics.sugarGrams!!, absoluteTolerance = 1e-6)

        // Mismatched UnitFamily (VOLUME tbsp for MASS g ingredient) must be excluded from covered count.
        val mismatched = Recipe(
            id = RecipeId("r-mismatch"),
            title = "Mismatched",
            servings = 1,
            ingredients = listOf(RecipeIngredient(riceId, 1.0, UnitType.TABLESPOON)),
        )
        val mismatchEst = useCase(mismatched, byId, servings = 1)
        assertEquals(0, mismatchEst.coveredIngredients)
        assertTrue(mismatchEst.isPartial)
    }

    @Test
    fun recipeMatcherTreatsLevelStapleWithUnopenedBackupAsAvailableAndOutAsMissing() {
        val soyId = IngredientId("soy-backup")
        val soyLowWithBackup = Ingredient(
            id = soyId,
            name = "Soy Sauce",
            defaultZone = StorageZone.PANTRY,
            trackingMode = TrackingMode.LEVEL,
            baseUnit = UnitType.MILLILITER,
            stapleLevel = StapleLevel.LOW,
            activeBatchCount = 2,
        )
        val recipe = Recipe(
            id = RecipeId("r-backup"),
            title = "Fried Rice",
            servings = 1,
            ingredients = listOf(RecipeIngredient(soyId, 1.0, UnitType.TABLESPOON)),
        )
        val matchLow = CalculateRecipeMatchUseCase()(recipe, mapOf(soyId to soyLowWithBackup), LocalDate(2026, 12, 25))
        assertEquals(RecipeMatchBucket.READY_TO_COOK, matchLow.bucket)
        assertTrue(matchLow.missingDeficits.isEmpty())

        val soyOut = soyLowWithBackup.copy(stapleLevel = StapleLevel.OUT)
        val matchOut = CalculateRecipeMatchUseCase()(recipe, mapOf(soyId to soyOut), LocalDate(2026, 12, 25))
        assertEquals(RecipeMatchBucket.ALMOST_READY, matchOut.bucket)
        assertTrue(matchOut.missingDeficits.containsKey(soyId))
    }
}

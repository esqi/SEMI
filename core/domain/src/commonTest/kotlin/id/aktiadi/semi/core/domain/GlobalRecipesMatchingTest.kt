package id.aktiadi.semi.core.domain

import id.aktiadi.semi.core.model.CanonicalIngredientId
import id.aktiadi.semi.core.model.Ingredient
import id.aktiadi.semi.core.model.IngredientCategory
import id.aktiadi.semi.core.model.IngredientForm
import id.aktiadi.semi.core.model.IngredientId
import id.aktiadi.semi.core.model.PriceMode
import id.aktiadi.semi.core.model.Recipe
import id.aktiadi.semi.core.model.RecipeGroup
import id.aktiadi.semi.core.model.RecipeGroupId
import id.aktiadi.semi.core.model.RecipeId
import id.aktiadi.semi.core.model.RecipeIngredient
import id.aktiadi.semi.core.model.RecipeScope
import id.aktiadi.semi.core.model.StorageZone
import id.aktiadi.semi.core.model.TrackingMode
import id.aktiadi.semi.core.model.UnitType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GlobalRecipesMatchingTest {

    private val matcher = CalculateRecipeMatchUseCase()
    private val nutrition = ComputeRecipeNutritionUseCase()
    private val planner = ShoppingListPlannerUseCase()

    @Test
    fun matchesCrossLanguageByCanonicalIdAndSeparatesFormsStrictly() {
        val bawangPutih = Ingredient(
            id = IngredientId("id-bawang"),
            name = "Bawang putih",
            defaultZone = StorageZone.PANTRY,
            trackingMode = TrackingMode.EXACT,
            baseUnit = UnitType.GRAM,
            category = IngredientCategory.VEGETABLES,
            canonicalIngredientId = CanonicalIngredientId("garlic__fresh_whole"),
            form = IngredientForm.FRESH_WHOLE,
            cachedTotalQty = 100.0,
        )
        val freshGarlicRecipe = Recipe(
            id = RecipeId("g-1"),
            title = "Garlic Oil",
            servings = 2,
            scope = RecipeScope.GLOBAL,
            ingredients = listOf(
                RecipeIngredient(
                    ingredientId = IngredientId(""),
                    ingredientName = "Garlic",
                    quantity = 50.0,
                    unit = UnitType.GRAM,
                    canonicalIngredientId = CanonicalIngredientId("garlic__fresh_whole"),
                    form = IngredientForm.FRESH_WHOLE,
                ),
            ),
        )
        val garlicPowderRecipe = Recipe(
            id = RecipeId("g-2"),
            title = "Garlic Rub",
            servings = 2,
            scope = RecipeScope.GLOBAL,
            ingredients = listOf(
                RecipeIngredient(
                    ingredientId = IngredientId(""),
                    ingredientName = "Garlic Powder",
                    quantity = 20.0,
                    unit = UnitType.GRAM,
                    canonicalIngredientId = CanonicalIngredientId("garlic__powder"),
                    form = IngredientForm.POWDER,
                ),
            ),
        )
        val byId = mapOf(bawangPutih.id to bawangPutih)

        val freshMatch = matcher(freshGarlicRecipe, byId)
        assertEquals(RecipeMatchBucket.READY_TO_COOK, freshMatch.bucket)
        assertTrue(freshMatch.missingDeficits.isEmpty())

        val powderMatch = matcher(garlicPowderRecipe, byId)
        assertEquals(RecipeMatchBucket.ALMOST_READY, powderMatch.bucket)
        assertEquals(1, powderMatch.issueCount)

        // Unowned canonical deficit resolves category from built-in catalog & leaves ingredientId null
        val estimates = matcher.computeDeficitEstimates(powderMatch, byId)
        assertEquals(CanonicalIngredientId("garlic__powder"), estimates.single().canonicalIngredientId)
        val upserts = planner.buildRecipeDeficitUpserts(estimates, byId, emptyList(), PriceMode.LOWEST)
        assertNull(upserts.single().ingredientId)
        assertEquals(CanonicalIngredientId("garlic__powder"), upserts.single().canonicalIngredientId)
        assertEquals("Seasoning & Sauces", upserts.single().category)
    }

    @Test
    fun groupAndRankMatchesCollapsesVariantsAndKeepsPrivateStandalone() {
        val group = RecipeGroup(
            id = RecipeGroupId("grp-nasgor"),
            canonicalTitle = "Nasi Goreng",
            aliases = listOf("Fried Rice"),
        )
        val rice = Ingredient(
            id = IngredientId("ing-rice"),
            name = "Nasi",
            defaultZone = StorageZone.FRIDGE,
            trackingMode = TrackingMode.EXACT,
            baseUnit = UnitType.GRAM,
            canonicalIngredientId = CanonicalIngredientId("rice_white__cooked_fried"),
            form = IngredientForm.COOKED_FRIED,
            cachedTotalQty = 500.0,
        )
        val vReady = Recipe(
            id = RecipeId("r1"),
            title = "Nasi Goreng Basic",
            servings = 2,
            scope = RecipeScope.GLOBAL,
            groupId = group.id,
            ingredients = listOf(
                RecipeIngredient(IngredientId(""), 300.0, UnitType.GRAM, canonicalIngredientId = CanonicalIngredientId("rice_white__cooked_fried")),
            ),
        )
        val vMissing = Recipe(
            id = RecipeId("r2"),
            title = "Nasi Goreng Shrimp",
            servings = 2,
            scope = RecipeScope.GLOBAL,
            groupId = group.id,
            ingredients = listOf(
                RecipeIngredient(IngredientId(""), 300.0, UnitType.GRAM, canonicalIngredientId = CanonicalIngredientId("rice_white__cooked_fried")),
                RecipeIngredient(IngredientId(""), 100.0, UnitType.GRAM, canonicalIngredientId = CanonicalIngredientId("shrimp__fresh_whole")),
            ),
        )
        val privateRecipe = Recipe(
            id = RecipeId("p1"),
            title = "Mom's Secret Soup",
            servings = 2,
            scope = RecipeScope.HOUSEHOLD,
            ingredients = listOf(
                RecipeIngredient(IngredientId("ing-missing"), 100.0, UnitType.GRAM, ingredientName = "Broth"),
            ),
        )
        val byId = mapOf(rice.id to rice)
        val raw = listOf(vMissing, privateRecipe, vReady).map { matcher(it, byId) }
        val grouped = matcher.groupAndRankMatches(raw, mapOf(group.id to group))

        assertEquals(2, grouped.size)
        assertEquals("Nasi Goreng", grouped[0].dishTitle)
        assertEquals(RecipeMatchBucket.READY_TO_COOK, grouped[0].bestMatch.bucket)
        assertEquals(2, grouped[0].variants.size)
        assertEquals(vReady.id, grouped[0].bestMatch.recipe.id)
        assertTrue(grouped[1].isPrivate)
        assertEquals("Mom's Secret Soup", grouped[1].dishTitle)
    }

    @Test
    fun nutritionAndValidationHandleCanonicalOnlyIngredients() {
        val garlic = Ingredient(
            id = IngredientId("ing-bw"),
            name = "Bawang putih",
            defaultZone = StorageZone.PANTRY,
            trackingMode = TrackingMode.EXACT,
            baseUnit = UnitType.GRAM,
            canonicalIngredientId = CanonicalIngredientId("garlic__fresh_whole"),
            form = IngredientForm.FRESH_WHOLE,
            nutritionPer100Unit = id.aktiadi.semi.core.model.NutritionMetrics(kcal = 150.0),
        )
        val req = RecipeIngredient(
            ingredientId = IngredientId(""),
            quantity = 100.0,
            unit = UnitType.GRAM,
            isOptional = true,
            canonicalIngredientId = CanonicalIngredientId("garlic__fresh_whole"),
        )
        val recipe = Recipe(RecipeId("g-n"), "Garlic Toast", 2, scope = RecipeScope.GLOBAL, ingredients = listOf(req))
        assertNull(RecipeValidation.validateIngredients(recipe.ingredients))
        assertNotNull(RecipeValidation.validateVariantLabel("a".repeat(81)))
        assertNotNull(RecipeValidation.validateGroupTitle(""))
        assertNotNull(RecipeValidation.validateGroupAliases(List(31) { "a$it" }))

        val included = nutrition(recipe, mapOf(garlic.id to garlic), servings = 2, includedOptionalIds = setOf(IngredientId("canonical:garlic__fresh_whole")))
        assertEquals(1, included.coveredIngredients)
        assertEquals(75.0, included.metrics.kcal!!, 0.01)
    }
}

package id.aktiadi.semi.core.domain

import id.aktiadi.semi.core.model.Ingredient
import id.aktiadi.semi.core.model.IngredientId
import id.aktiadi.semi.core.model.RecipeIngredient
import id.aktiadi.semi.core.model.StorageZone
import id.aktiadi.semi.core.model.TrackingMode
import id.aktiadi.semi.core.model.UnitType
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class RecipeValidationTest {
    @Test
    fun validatesTitleServingsAndMinutes() {
        assertNotNull(RecipeValidation.validateTitle("  "))
        assertNull(RecipeValidation.validateTitle("Nasi Goreng"))
        // 54 CJK chars × 3 bytes = 162 bytes > 160
        assertNotNull(RecipeValidation.validateTitle("あ".repeat(54)))
        assertNull(RecipeValidation.validateTitle("あ".repeat(53)))

        assertNotNull(RecipeValidation.validateServings(0))
        assertNull(RecipeValidation.validateServings(4))
        assertNotNull(RecipeValidation.validateServings(101))

        assertNull(RecipeValidation.validateOptionalMinutes(null, "prepMinutes"))
        assertNull(RecipeValidation.validateOptionalMinutes(0, "prepMinutes"))
        assertNotNull(RecipeValidation.validateOptionalMinutes(-5, "prepMinutes"))
    }

    @Test
    fun validatesIngredientsAndUnitFamilyCompatibility() {
        assertNotNull(RecipeValidation.validateIngredients(emptyList()))
        val milkId = IngredientId("milk")
        val milk = Ingredient(milkId, "Milk", StorageZone.FRIDGE, TrackingMode.EXACT, UnitType.MILLILITER)
        val byId = mapOf(milkId to milk)

        assertNull(
            RecipeValidation.validateIngredients(
                listOf(RecipeIngredient(milkId, 250.0, UnitType.MILLILITER, ingredientName = "Milk")),
                byId,
            ),
        )
        assertNotNull(
            RecipeValidation.validateIngredients(
                listOf(RecipeIngredient(milkId, 100.0, UnitType.GRAM, ingredientName = "Milk")),
                byId,
            ),
        )
        assertNotNull(
            RecipeValidation.validateIngredients(
                listOf(RecipeIngredient(milkId, 0.0, UnitType.MILLILITER, ingredientName = "Milk")),
                byId,
            ),
        )
    }

    @Test
    fun validatesStepsUtf8AndCountCap() {
        assertNull(RecipeValidation.validateSteps(listOf("Heat oil", "Add garlic")))
        assertNotNull(RecipeValidation.validateSteps(List(101) { "Step $it" }))
        assertNotNull(RecipeValidation.validateSteps(listOf("あ".repeat(167))))
    }
}

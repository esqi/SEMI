package id.aktiadi.semi.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RecipeSimilarityMatcherTest {

    private val nasiGorengGroup = RecipeGroup(
        id = RecipeGroupId("grp-nasgor"),
        canonicalTitle = "Nasi Goreng",
        aliases = listOf("Indonesian Fried Rice", "ナシゴレン"),
    )
    private val misoSoupGroup = RecipeGroup(
        id = RecipeGroupId("grp-miso"),
        canonicalTitle = "Miso Soup",
        aliases = listOf("味噌汁"),
    )

    private val nasiGorengVariant = Recipe(
        id = RecipeId("r-nasgor-1"),
        title = "Nasi Goreng Kampung",
        servings = 2,
        scope = RecipeScope.GLOBAL,
        groupId = nasiGorengGroup.id,
        ingredients = listOf(
            RecipeIngredient(IngredientId(""), 300.0, UnitType.GRAM, canonicalIngredientId = CanonicalIngredientId("rice_white__cooked_fried")),
            RecipeIngredient(IngredientId(""), 2.0, UnitType.PIECE, canonicalIngredientId = CanonicalIngredientId("egg__fresh_whole")),
            RecipeIngredient(IngredientId(""), 15.0, UnitType.MILLILITER, canonicalIngredientId = CanonicalIngredientId("sweet_soy_sauce__liquid")),
            RecipeIngredient(IngredientId(""), 15.0, UnitType.GRAM, canonicalIngredientId = CanonicalIngredientId("garlic__fresh_whole")),
        ),
    )

    @Test
    fun matchesByTitleAndMultilingualAliases() {
        val byTitle = RecipeSimilarityMatcher.findSimilarGroups(
            title = "Nasi Goreng Seafood",
            canonicalIngredientIds = emptySet(),
            groups = listOf(nasiGorengGroup, misoSoupGroup),
            recipesByGroupId = mapOf(nasiGorengGroup.id to listOf(nasiGorengVariant)),
        )
        assertEquals(nasiGorengGroup.id, byTitle.first().group.id)
        assertTrue(byTitle.first().matchedByTitle)

        val byJpAlias = RecipeSimilarityMatcher.findSimilarGroups(
            title = "ナシゴレン",
            canonicalIngredientIds = emptySet(),
            groups = listOf(nasiGorengGroup, misoSoupGroup),
            recipesByGroupId = mapOf(nasiGorengGroup.id to listOf(nasiGorengVariant)),
        )
        assertEquals(nasiGorengGroup.id, byJpAlias.first().group.id)

        val byPartialJpAlias = RecipeSimilarityMatcher.findSimilarGroups(
            title = "ナシゴレン シーフード",
            canonicalIngredientIds = emptySet(),
            groups = listOf(nasiGorengGroup, misoSoupGroup),
            recipesByGroupId = mapOf(nasiGorengGroup.id to listOf(nasiGorengVariant)),
        )
        assertEquals(nasiGorengGroup.id, byPartialJpAlias.first().group.id)
    }

    @Test
    fun matchesByCanonicalIngredientOverlapEvenWithDifferentTitle() {
        val result = RecipeSimilarityMatcher.findSimilarGroups(
            title = "Quick Pantry Dinner",
            canonicalIngredientIds = setOf(
                CanonicalIngredientId("rice_white__cooked_fried"),
                CanonicalIngredientId("egg__fresh_whole"),
                CanonicalIngredientId("sweet_soy_sauce__liquid"),
            ),
            groups = listOf(nasiGorengGroup, misoSoupGroup),
            recipesByGroupId = mapOf(nasiGorengGroup.id to listOf(nasiGorengVariant)),
        )
        assertEquals(1, result.size)
        assertEquals(nasiGorengGroup.id, result.single().group.id)
        assertTrue(result.single().matchedByIngredients)
    }

    @Test
    fun excludesTargetGroupAndUnrelatedDishes() {
        val excluded = RecipeSimilarityMatcher.findSimilarGroups(
            title = "Nasi Goreng",
            canonicalIngredientIds = emptySet(),
            groups = listOf(nasiGorengGroup),
            recipesByGroupId = mapOf(nasiGorengGroup.id to listOf(nasiGorengVariant)),
            excludeGroupId = nasiGorengGroup.id,
        )
        assertTrue(excluded.isEmpty())

        val unrelated = RecipeSimilarityMatcher.findSimilarGroups(
            title = "Strawberry Smoothie",
            canonicalIngredientIds = setOf(CanonicalIngredientId("strawberry__fresh_whole")),
            groups = listOf(nasiGorengGroup, misoSoupGroup),
            recipesByGroupId = mapOf(nasiGorengGroup.id to listOf(nasiGorengVariant)),
        )
        assertTrue(unrelated.isEmpty())
    }
}

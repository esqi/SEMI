package id.aktiadi.semi.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CanonicalIngredientCatalogTest {

    @Test
    fun builtInCatalogHasUniqueValidSlugsAndRichCoverage() {
        val items = CanonicalIngredientCatalog.BUILT_IN_INGREDIENTS
        assertTrue(items.size >= 150, "Expected >= 150 built-in ingredients, got ${items.size}")

        val ids = items.map { it.id }
        assertEquals(ids.size, ids.toSet().size, "Duplicate CanonicalIngredientId found in built-in catalog")

        for (item in items) {
            assertTrue(item.id.value.isNotBlank())
            assertTrue(item.id.value.length <= CanonicalIngredientCatalog.MAX_SLUG_LENGTH)
            assertTrue(item.aliases.isNotEmpty(), "Missing aliases for ${item.id}")
            assertTrue(item.aliases.size <= CanonicalIngredientCatalog.MAX_ALIASES)
            assertTrue(item.searchTokens.isNotEmpty(), "Missing tokens for ${item.id}")
            assertTrue(item.searchTokens.size <= CanonicalIngredientCatalog.MAX_SEARCH_TOKENS)
            assertTrue(item.isBuiltIn)
        }
    }

    @Test
    fun crossLanguageNamesMergeToSameCanonicalId() {
        val garlicEn = CanonicalIngredientCatalog.findBestAutoLink("Garlic")
        val garlicId = CanonicalIngredientCatalog.findBestAutoLink("Bawang putih")
        val garlicJp = CanonicalIngredientCatalog.findBestAutoLink("にんにく")
        assertNotNull(garlicEn)
        assertEquals(CanonicalIngredientId("garlic__fresh_whole"), garlicEn.id)
        assertEquals(garlicEn.id, garlicId?.id)
        assertEquals(garlicEn.id, garlicJp?.id)

        val chickenEn = CanonicalIngredientCatalog.findBestAutoLink("Chicken breast")
        val chickenId = CanonicalIngredientCatalog.findBestAutoLink("Dada ayam")
        val chickenJp = CanonicalIngredientCatalog.findBestAutoLink("鶏むね肉")
        assertNotNull(chickenEn)
        assertEquals(CanonicalIngredientId("chicken_breast__fresh_cut"), chickenEn.id)
        assertEquals(chickenEn.id, chickenId?.id)
        assertEquals(chickenEn.id, chickenJp?.id)

        val kecap = CanonicalIngredientCatalog.findBestAutoLink("Kecap manis")
        val sweetSoy = CanonicalIngredientCatalog.findBestAutoLink("Sweet soy sauce")
        assertNotNull(kecap)
        assertEquals(kecap.id, sweetSoy?.id)
    }

    @Test
    fun differentFormsStayStrictlyDistinct() {
        val freshGarlic = CanonicalIngredientCatalog.findBestAutoLink("Bawang putih")
        val powderGarlic = CanonicalIngredientCatalog.findBestAutoLink("Bawang putih bubuk")
        val friedGarlic = CanonicalIngredientCatalog.findBestAutoLink("Bawang putih goreng")
        val mincedGarlic = CanonicalIngredientCatalog.findBestAutoLink("Bawang putih cincang")

        assertEquals(CanonicalIngredientId("garlic__fresh_whole"), freshGarlic?.id)
        assertEquals(CanonicalIngredientId("garlic__powder"), powderGarlic?.id)
        assertEquals(CanonicalIngredientId("garlic__cooked_fried"), friedGarlic?.id)
        assertEquals(CanonicalIngredientId("garlic__ground_minced"), mincedGarlic?.id)
        assertNotEquals(freshGarlic?.id, powderGarlic?.id)
        assertNotEquals(freshGarlic?.id, friedGarlic?.id)

        assertEquals(CanonicalIngredientId("shallot__fresh_whole"), CanonicalIngredientCatalog.findBestAutoLink("Bawang merah")?.id)
        assertEquals(CanonicalIngredientId("shallot__cooked_fried"), CanonicalIngredientCatalog.findBestAutoLink("Bawang goreng")?.id)
        assertEquals(CanonicalIngredientId("chicken__ground_minced"), CanonicalIngredientCatalog.findBestAutoLink("Daging ayam cincang")?.id)
        assertEquals(CanonicalIngredientId("chicken__ground_minced"), CanonicalIngredientCatalog.findBestAutoLink("Ground chicken")?.id)
        assertEquals(CanonicalIngredientId("coconut__liquid"), CanonicalIngredientCatalog.findBestAutoLink("Santan")?.id)
        assertEquals(CanonicalIngredientId("coconut__powder"), CanonicalIngredientCatalog.findBestAutoLink("Santan bubuk")?.id)
        assertEquals(CanonicalIngredientId("milk__liquid"), CanonicalIngredientCatalog.findBestAutoLink("Milk")?.id)
        assertEquals(CanonicalIngredientId("milk__powder"), CanonicalIngredientCatalog.findBestAutoLink("Susu bubuk")?.id)
        assertEquals(CanonicalIngredientId("condensed_milk__canned_jarred"), CanonicalIngredientCatalog.findBestAutoLink("Susu kental manis")?.id)
    }

    @Test
    fun detectFormFromNameHandlesEnIdJpPrecedence() {
        assertEquals(IngredientForm.POWDER, CanonicalIngredientCatalog.detectFormFromName("Garlic powder"))
        assertEquals(IngredientForm.POWDER, CanonicalIngredientCatalog.detectFormFromName("Bawang putih bubuk"))
        assertEquals(IngredientForm.POWDER, CanonicalIngredientCatalog.detectFormFromName("ガーリックパウダー"))
        assertEquals(IngredientForm.GROUND_MINCED, CanonicalIngredientCatalog.detectFormFromName("Ground beef"))
        assertEquals(IngredientForm.GROUND_MINCED, CanonicalIngredientCatalog.detectFormFromName("Ayam cincang"))
        assertEquals(IngredientForm.GROUND_MINCED, CanonicalIngredientCatalog.detectFormFromName("鶏ひき肉"))
        assertEquals(IngredientForm.COOKED_FRIED, CanonicalIngredientCatalog.detectFormFromName("Bawang goreng"))
        assertEquals(IngredientForm.FROZEN, CanonicalIngredientCatalog.detectFormFromName("Frozen broccoli"))
        assertEquals(IngredientForm.FROZEN, CanonicalIngredientCatalog.detectFormFromName("冷凍枝豆"))
        assertEquals(IngredientForm.CANNED_JARRED, CanonicalIngredientCatalog.detectFormFromName("Tuna kaleng"))
        assertEquals(IngredientForm.PASTE_PUREE, CanonicalIngredientCatalog.detectFormFromName("Tomato paste"))
        assertEquals(IngredientForm.FERMENTED, CanonicalIngredientCatalog.detectFormFromName("Tempe"))
        assertEquals(IngredientForm.DRIED, CanonicalIngredientCatalog.detectFormFromName("Dried shiitake"))
        assertEquals(IngredientForm.LIQUID, CanonicalIngredientCatalog.detectFormFromName("Soy sauce"))
        assertEquals(IngredientForm.FRESH_CUT, CanonicalIngredientCatalog.detectFormFromName("Dada ayam"))
        assertNull(CanonicalIngredientCatalog.detectFormFromName("   "))
    }

    @Test
    fun findMatchesFlagsCrossFormMatchesExplicitly() {
        val matches = CanonicalIngredientCatalog.findMatches(
            query = "Garlic",
            preferredForm = IngredientForm.POWDER,
        )
        assertTrue(matches.isNotEmpty())
        val freshMatch = matches.firstOrNull { it.canonical.id == CanonicalIngredientId("garlic__fresh_whole") }
        assertNotNull(freshMatch)
        assertFalse(freshMatch.formMatches)
    }

    @Test
    fun mergeCatalogUnionsOverlayAliasesWithoutDroppingBuiltIns() {
        val overlay = listOf(
            CanonicalIngredient(
                id = CanonicalIngredientId("garlic__fresh_whole"),
                canonicalName = "Garlic",
                baseConcept = "garlic",
                form = IngredientForm.FRESH_WHOLE,
                category = IngredientCategory.VEGETABLES,
                defaultZone = StorageZone.PANTRY,
                baseUnit = UnitType.GRAM,
                aliases = listOf("Bawang bodas"),
                searchTokens = CanonicalIngredientCatalog.tokenize("Bawang bodas"),
            ),
        )
        val merged = CanonicalIngredientCatalog.findById(CanonicalIngredientId("garlic__fresh_whole"), overlay)
        assertNotNull(merged)
        assertTrue(merged.aliases.contains("Bawang bodas"))
        assertTrue(merged.aliases.contains("Bawang putih"))
        assertEquals(merged.id, CanonicalIngredientCatalog.findBestAutoLink("Bawang bodas", overlay = overlay)?.id)
    }

    @Test
    fun formDisplayLabelsAndSlugBuilderWork() {
        assertEquals(12, IngredientForm.entries.size)
        for (form in IngredientForm.entries) {
            assertTrue(form.displayLabel.isNotBlank())
        }
        assertEquals(
            CanonicalIngredientId("garlic__fresh_whole"),
            CanonicalIngredientCatalog.buildCanonicalSlug("Garlic!", IngredientForm.FRESH_WHOLE),
        )
        assertNull(CanonicalIngredientCatalog.findBestAutoLink("x"))
    }

    @Test
    fun nonAsciiCustomNamesDoNotCollideOnSharedSlug() {
        val myoga = CanonicalIngredientCatalog.buildCanonicalSlug("みょうが", IngredientForm.FRESH_WHOLE)
        val gobo = CanonicalIngredientCatalog.buildCanonicalSlug("ごぼう", IngredientForm.FRESH_WHOLE)
        assertNotEquals(myoga, gobo)
        assertTrue(myoga.value.startsWith("u_"))
        assertTrue(gobo.value.startsWith("u_"))
    }

    @Test
    fun everyBuiltInAliasResolvesBackToItsOwnCanonicalId() {
        val failures = mutableListOf<String>()
        for (item in CanonicalIngredientCatalog.BUILT_IN_INGREDIENTS) {
            for (alias in item.aliases) {
                val match = CanonicalIngredientCatalog.findBestAutoLink(alias, category = item.category)
                if (match == null || match.id != item.id) {
                    failures.add("$alias -> expected ${item.id.value}, got ${match?.id?.value}")
                }
            }
        }
        assertTrue(failures.isEmpty(), "Built-in alias mismatches:\n${failures.joinToString("\n")}")
    }

    @Test
    fun findMatchesDoesNotMatchShortAsciiSubstringsInsideUnrelatedWords() {
        val eggplantMatches = CanonicalIngredientCatalog.findMatches("eggplant")
        assertTrue(eggplantMatches.none { it.canonical.id == CanonicalIngredientId("egg__fresh_whole") })
        val brokoliMatches = CanonicalIngredientCatalog.findMatches("brokoli")
        assertTrue(brokoliMatches.none { it.canonical.id == CanonicalIngredientId("cabbage__fresh_whole") })
    }
}

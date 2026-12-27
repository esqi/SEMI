package id.aktiadi.semi.core.domain

import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class CanonicalIngredientValidationTest {

    @Test
    fun validatesCanonicalNameUtf8Bytes() {
        assertNull(CanonicalIngredientValidation.validateCanonicalName("Garlic"))
        assertNotNull(CanonicalIngredientValidation.validateCanonicalName("   "))
        assertNotNull(CanonicalIngredientValidation.validateCanonicalName("あ".repeat(41))) // 123 UTF-8 bytes
        assertNull(CanonicalIngredientValidation.validateCanonicalName("あ".repeat(40))) // 120 UTF-8 bytes
    }

    @Test
    fun validatesBaseConceptFormat() {
        assertNull(CanonicalIngredientValidation.validateBaseConcept("garlic_clove"))
        assertNotNull(CanonicalIngredientValidation.validateBaseConcept(""))
        assertNotNull(CanonicalIngredientValidation.validateBaseConcept("Garlic"))
        assertNotNull(CanonicalIngredientValidation.validateBaseConcept("garlic-clove"))
        assertNotNull(CanonicalIngredientValidation.validateBaseConcept("a".repeat(81)))
    }

    @Test
    fun validatesAliasesAndTokensCaps() {
        assertNull(CanonicalIngredientValidation.validateAliases(listOf("Garlic", "Bawang putih", "にんにく")))
        assertNotNull(CanonicalIngredientValidation.validateAliases(listOf("")))
        assertNotNull(CanonicalIngredientValidation.validateAliases(List(31) { "alias_$it" }))
        assertNotNull(CanonicalIngredientValidation.validateAlias("あ".repeat(41)))

        assertNull(CanonicalIngredientValidation.validateSearchTokens(listOf("garlic", "bawang")))
        assertNotNull(CanonicalIngredientValidation.validateSearchTokens(listOf("")))
        assertNotNull(CanonicalIngredientValidation.validateSearchTokens(listOf("x".repeat(65))))
        assertNotNull(CanonicalIngredientValidation.validateSearchTokens(List(61) { "t$it" }))
    }
}

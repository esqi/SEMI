package id.aktiadi.semi.core.model

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class InviteCodeGeneratorTest {
    @Test
    fun generatesSixCharacterUnambiguousCodes() {
        val rng = Random(42)
        val ambiguous = setOf('0', 'O', '1', 'I', 'L')
        repeat(50) {
            val code = InviteCodeGenerator.generate(random = rng)
            assertEquals(6, code.length)
            assertTrue(code.all { it in InviteCodeGenerator.ALPHABET })
            assertTrue(code.none { it in ambiguous })
        }
    }

    @Test
    fun buildsInviteUrlAndShareMessageUsingSemiAktiadiDomain() {
        assertEquals(
            "https://semi.aktiadi.id/join/K7P9M2",
            InviteCodeGenerator.buildInviteUrl("  k7p9m2 "),
        )
        assertEquals(
            "Join \"Our Kitchen\" on SEMI! Open https://semi.aktiadi.id/join/K7P9M2 (or enter code K7P9M2 in the app).",
            InviteCodeGenerator.buildShareMessage("Our Kitchen", "k7p9m2"),
        )
    }
}

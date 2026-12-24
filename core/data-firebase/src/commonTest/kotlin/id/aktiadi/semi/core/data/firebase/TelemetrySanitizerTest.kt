package id.aktiadi.semi.core.data.firebase

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TelemetrySanitizerTest {

    @Test
    fun sanitizeKeyHandlesEmptyDigitsPunctuationAndTruncation() {
        assertEquals("e_unnamed", TelemetrySanitizer.sanitizeKey(""))
        assertEquals("e_unnamed", TelemetrySanitizer.sanitizeKey("!!!---..."))
        assertEquals("e_123_abc", TelemetrySanitizer.sanitizeKey("123-abc"))
        assertEquals("my_event_name", TelemetrySanitizer.sanitizeKey("My Event.Name"))

        val longKey = "a".repeat(60)
        assertEquals(TelemetrySanitizer.MAX_NAME_LENGTH, TelemetrySanitizer.sanitizeKey(longKey).length)
        assertEquals(
            TelemetrySanitizer.MAX_USER_PROPERTY_NAME_LENGTH,
            TelemetrySanitizer.sanitizeKey(longKey, TelemetrySanitizer.MAX_USER_PROPERTY_NAME_LENGTH).length,
        )
    }

    @Test
    fun sanitizeKeyPrefixesReservedGa4Names() {
        assertEquals("app_firebase_screen", TelemetrySanitizer.sanitizeKey("firebase_screen"))
        assertEquals("app_google_signin", TelemetrySanitizer.sanitizeKey("google_signin"))
        assertEquals("app_ga_custom", TelemetrySanitizer.sanitizeKey("ga_custom"))
    }

    @Test
    fun sanitizeParamsOmitsNonFiniteNumbersCapsCountAndTruncatesStrings() {
        val raw = linkedMapOf<String, Any>(
            "str" to "x".repeat(150),
            "flag" to true,
            "int" to 42,
            "nan" to Double.NaN,
            "inf" to Double.POSITIVE_INFINITY,
            "finf" to Float.NEGATIVE_INFINITY,
        )
        repeat(30) { i -> raw["k_$i"] = i }

        val sanitized = TelemetrySanitizer.sanitizeParams(raw)
        assertEquals(TelemetrySanitizer.MAX_PARAMS, sanitized.size)
        assertEquals(TelemetrySanitizer.MAX_PARAM_VALUE_LENGTH, (sanitized["str"] as String).length)
        assertEquals("true", sanitized["flag"])
        assertEquals(42L, sanitized["int"])
        assertFalse(sanitized.containsKey("nan"))
        assertFalse(sanitized.containsKey("inf"))
        assertFalse(sanitized.containsKey("finf"))
    }

    @Test
    fun sanitizeStringMapEnforcesLimits() {
        val raw = (1..30).associate { "firebase_key_$it" to "v".repeat(120) }
        val sanitized = TelemetrySanitizer.sanitizeStringMap(raw)
        assertEquals(TelemetrySanitizer.MAX_PARAMS, sanitized.size)
        assertTrue(sanitized.keys.all { it.startsWith("app_firebase_key_") })
        assertTrue(sanitized.values.all { it.length == TelemetrySanitizer.MAX_PARAM_VALUE_LENGTH })
    }
}

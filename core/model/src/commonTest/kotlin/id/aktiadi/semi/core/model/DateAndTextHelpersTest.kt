package id.aktiadi.semi.core.model

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DateAndTextHelpersTest {

    @Test
    fun formatEpochMillisDateReturnsIsoDate() {
        // 2026-12-25T12:00:00Z
        assertEquals("2026-12-25", formatEpochMillisDate(1_798_200_000_000L, kotlinx.datetime.TimeZone.UTC))
        assertTrue(Regex("""\d{4}-\d{2}-\d{2}""").matches(formatEpochMillisDate(1_798_200_000_000L)))
    }

    @Test
    fun utcPickerMillisUsesExactUtcMidnightAndValidatesInput() {
        val fallback = LocalDate(2026, 6, 15)
        // Verify exact UTC epoch millis contract (independent of local timezone)
        assertEquals(0L, isoDateToUtcPickerMillis("1970-01-01", fallback))
        assertEquals("1970-01-01", utcPickerMillisToIsoDate(0L))
        assertEquals(-86_400_000L, isoDateToUtcPickerMillis("1969-12-31", fallback))
        assertEquals("1969-12-31", utcPickerMillisToIsoDate(-86_400_000L))

        assertEquals("2026-12-31", utcPickerMillisToIsoDate(isoDateToUtcPickerMillis("2026-12-31", fallback)))
        assertEquals("2028-02-29", utcPickerMillisToIsoDate(isoDateToUtcPickerMillis("2028-02-29", fallback)))
        assertEquals("2027-01-15", utcPickerMillisToIsoDate(isoDateToUtcPickerMillis(" 2027-01-15 ", fallback)))

        // Blank, whitespace, invalid, non-leap, and out-of-range years fall back safely
        assertEquals("2026-06-15", utcPickerMillisToIsoDate(isoDateToUtcPickerMillis("", fallback)))
        assertEquals("2026-06-15", utcPickerMillisToIsoDate(isoDateToUtcPickerMillis("   ", fallback)))
        assertEquals("2026-06-15", utcPickerMillisToIsoDate(isoDateToUtcPickerMillis("not-a-date", fallback)))
        assertEquals("2026-06-15", utcPickerMillisToIsoDate(isoDateToUtcPickerMillis("2026-02-29", fallback)))
        assertEquals("2026-06-15", utcPickerMillisToIsoDate(isoDateToUtcPickerMillis("1899-12-31", fallback)))
        assertEquals("2026-06-15", utcPickerMillisToIsoDate(isoDateToUtcPickerMillis("2101-01-01", fallback)))
    }

    @Test
    fun truncateUtf8RespectsByteBoundariesWithoutSplittingChars() {
        assertEquals("hello", truncateUtf8("hello", 10))
        assertEquals("he", truncateUtf8("hello", 2))
        assertEquals("", truncateUtf8("hello", 0))
        // Each '牛' is 3 UTF-8 bytes -> max 7 bytes yields 2 chars (6 bytes)
        assertEquals("牛牛", truncateUtf8("牛牛牛", 7))
        assertEquals("牛", truncateUtf8("牛牛", 5))
        // Each emoji is a 2-unit UTF-16 surrogate pair (4 UTF-8 bytes) -> never split mid-pair
        assertEquals("🍝", truncateUtf8("🍝🍕", 5))
        assertEquals("🍝🍕", truncateUtf8("🍝🍕", 8))
        assertEquals("", truncateUtf8("🍝", 3))
        assertEquals("a🍝", truncateUtf8("a🍝b", 5))
    }

    @Test
    fun ingredientIsLowOrOutChecksLevelAndExactModes() {
        val levelLow = Ingredient(IngredientId("1"), "Salt", StorageZone.PANTRY, TrackingMode.LEVEL, UnitType.GRAM, stapleLevel = StapleLevel.LOW)
        val levelOut = levelLow.copy(stapleLevel = StapleLevel.OUT)
        val levelNull = levelLow.copy(stapleLevel = null)
        val levelFull = levelLow.copy(stapleLevel = StapleLevel.FULL)
        assertTrue(levelLow.isLowOrOut())
        assertTrue(levelOut.isLowOrOut())
        assertTrue(levelNull.isLowOrOut())
        assertFalse(levelFull.isLowOrOut())

        val exactNoThreshZero = Ingredient(IngredientId("2"), "Milk", StorageZone.FRIDGE, TrackingMode.EXACT, UnitType.MILLILITER, cachedTotalQty = 0.0)
        val exactNoThreshPos = exactNoThreshZero.copy(cachedTotalQty = 100.0)
        val exactAtThresh = exactNoThreshZero.copy(cachedTotalQty = 200.0, lowStockThreshold = 200.0)
        val exactAboveThresh = exactNoThreshZero.copy(cachedTotalQty = 250.0, lowStockThreshold = 200.0)
        assertTrue(exactNoThreshZero.isLowOrOut())
        assertFalse(exactNoThreshPos.isLowOrOut())
        assertTrue(exactAtThresh.isLowOrOut())
        assertFalse(exactAboveThresh.isLowOrOut())
    }
}

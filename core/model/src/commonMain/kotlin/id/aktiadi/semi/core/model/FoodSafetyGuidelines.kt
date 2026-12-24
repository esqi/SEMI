package id.aktiadi.semi.core.model

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import kotlinx.serialization.Serializable

@Serializable
enum class FreshnessStatus { SAFE, EAT_TODAY, PAST_SAFE_WINDOW }

object FoodSafetyGuidelines {
    /**
     * Default safe storage offsets (USDA / FoodSafety.gov, Fridge <= 4°C, Freezer quality window).
     * Prepared meals must be stored in [StorageZone.FRIDGE] or [StorageZone.FREEZER] (never PANTRY).
     */
    fun defaultDays(category: FoodCategory, zone: StorageZone): Int = when (zone) {
        StorageZone.FREEZER -> 60 // 2–3 months quality window
        StorageZone.FRIDGE -> when (category) {
            FoodCategory.SEAFOOD -> 2            // 1–2 days
            FoodCategory.EGG_CREAMY_SANTAN -> 2  // 2–3 days
            FoodCategory.RICE_PASTA -> 2         // 1–3 days
            FoodCategory.MEAT_POULTRY,
            FoodCategory.SOUP_STEW,
            FoodCategory.GENERAL,
            -> 3                                 // 3–4 days
        }
        StorageZone.PANTRY -> throw IllegalArgumentException(
            "Prepared meals must be stored in FRIDGE or FREEZER, not PANTRY",
        )
    }

    fun recommendedEatBy(
        cookedDate: LocalDate,
        category: FoodCategory,
        zone: StorageZone,
    ): LocalDate = cookedDate.plus(DatePeriod(days = defaultDays(category, zone)))

    fun freshnessStatus(today: LocalDate, recommendedEatBy: LocalDate): FreshnessStatus {
        val remainingDays = today.daysUntil(recommendedEatBy)
        return when {
            remainingDays < 0 -> FreshnessStatus.PAST_SAFE_WINDOW
            remainingDays == 0 -> FreshnessStatus.EAT_TODAY
            else -> FreshnessStatus.SAFE
        }
    }
}

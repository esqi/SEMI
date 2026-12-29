package id.aktiadi.semi.core.model

import kotlinx.serialization.Serializable

@Serializable
data class NutritionMetrics(
    val kcal: Double? = null,
    val sugarGrams: Double? = null,
    val sodiumMg: Double? = null,
    val fatGrams: Double? = null,
    val proteinGrams: Double? = null,
    val carbsGrams: Double? = null,
) {
    val hasAnyMetric: Boolean
        get() = kcal != null || sugarGrams != null || sodiumMg != null ||
            fatGrams != null || proteinGrams != null || carbsGrams != null
}

@Serializable
enum class GglBadge { GREEN, YELLOW, RED }

@Serializable
data class ServingNutritionEstimate(
    val metrics: NutritionMetrics,
    val coveredIngredients: Int,
    val totalIngredients: Int,
    val badge: GglBadge?,
) {
    val isPartial: Boolean get() = coveredIngredients < totalIngredients
}

data class NutritionIngredientInput(
    val baseQty: Double,
    val baseUnit: UnitType,
    val metrics: NutritionMetrics?,
)

/**
 * Kemenkes RI G4-G1-L5 & WHO daily limits:
 * - Calories (AKG): 2,000 kcal baseline
 * - Sugar (G4): max 50 g/day (WHO stricter target < 25 g)
 * - Salt / Sodium (G1): max 5 g salt = 2,000 mg sodium/day
 * - Total Fat (L5): max 67 g/day
 */
object NutritionEvaluator {
    const val DAILY_KCAL_LIMIT = 2000.0
    const val DAILY_SUGAR_GRAMS_LIMIT = 50.0
    const val DAILY_SODIUM_MG_LIMIT = 2000.0
    const val DAILY_FAT_GRAMS_LIMIT = 67.0

    const val HIGH_SHARE_THRESHOLD = 0.30
    const val MODERATE_SHARE_THRESHOLD = 0.15

    fun evaluateBadge(perServing: NutritionMetrics): GglBadge? {
        if (perServing.sugarGrams == null && perServing.sodiumMg == null && perServing.fatGrams == null) {
            return null
        }
        val sugarShare = (perServing.sugarGrams ?: 0.0) / DAILY_SUGAR_GRAMS_LIMIT
        val sodiumShare = (perServing.sodiumMg ?: 0.0) / DAILY_SODIUM_MG_LIMIT
        val fatShare = (perServing.fatGrams ?: 0.0) / DAILY_FAT_GRAMS_LIMIT
        val maxShare = maxOf(sugarShare, sodiumShare, fatShare)
        return when {
            maxShare > HIGH_SHARE_THRESHOLD -> GglBadge.RED
            maxShare > MODERATE_SHARE_THRESHOLD -> GglBadge.YELLOW
            else -> GglBadge.GREEN
        }
    }

    fun calculatePerServing(
        ingredients: List<Pair<Double, NutritionMetrics?>>,
        servings: Int,
    ): ServingNutritionEstimate = calculatePerServingForUnits(
        ingredients = ingredients.map { (baseQty, metrics) ->
            NutritionIngredientInput(baseQty = baseQty, baseUnit = UnitType.GRAM, metrics = metrics)
        },
        servings = servings,
    )

    fun calculatePerServingForUnits(
        ingredients: List<NutritionIngredientInput>,
        servings: Int,
    ): ServingNutritionEstimate {
        val safeServings = servings.coerceAtLeast(1)
        var kcalSum = 0.0
        var hasKcal = false
        var sugarSum = 0.0
        var hasSugar = false
        var sodiumSum = 0.0
        var hasSodium = false
        var fatSum = 0.0
        var hasFat = false
        var proteinSum = 0.0
        var hasProtein = false
        var carbsSum = 0.0
        var hasCarbs = false
        var covered = 0

        for (item in ingredients) {
            val metrics = item.metrics
            if (metrics == null || !metrics.hasAnyMetric) continue
            covered++
            // Piece-based ingredients store nutrition per 1 piece; mass/volume store per 100 base units.
            val factor = if (item.baseUnit == UnitType.PIECE) item.baseQty else item.baseQty / 100.0
            metrics.kcal?.let { kcalSum += it * factor; hasKcal = true }
            metrics.sugarGrams?.let { sugarSum += it * factor; hasSugar = true }
            metrics.sodiumMg?.let { sodiumSum += it * factor; hasSodium = true }
            metrics.fatGrams?.let { fatSum += it * factor; hasFat = true }
            metrics.proteinGrams?.let { proteinSum += it * factor; hasProtein = true }
            metrics.carbsGrams?.let { carbsSum += it * factor; hasCarbs = true }
        }

        val perServing = NutritionMetrics(
            kcal = if (hasKcal) kcalSum / safeServings else null,
            sugarGrams = if (hasSugar) sugarSum / safeServings else null,
            sodiumMg = if (hasSodium) sodiumSum / safeServings else null,
            fatGrams = if (hasFat) fatSum / safeServings else null,
            proteinGrams = if (hasProtein) proteinSum / safeServings else null,
            carbsGrams = if (hasCarbs) carbsSum / safeServings else null,
        )

        return ServingNutritionEstimate(
            metrics = perServing,
            coveredIngredients = covered,
            totalIngredients = ingredients.size,
            badge = if (covered == 0) null else evaluateBadge(perServing),
        )
    }
}

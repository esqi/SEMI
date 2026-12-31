package id.aktiadi.semi.core.model

import kotlin.math.min

data class IngredientDuplicatePair(
    val first: Ingredient,
    val second: Ingredient,
    val reason: String,
    val score: Double,
)

data class MergeIngredientPreview(
    val target: Ingredient,
    val source: Ingredient,
    val batchCount: Int,
    val recipeCount: Int,
    val priceHistoryCount: Int,
    val purchaseCount: Int,
    val shoppingItemCount: Int,
    val mergedTotalBaseQty: Double,
    val mergedActiveBatchCount: Int,
    val trackingModeChanged: Boolean,
)

data class MergeIngredientResult(
    val targetId: IngredientId,
    val sourceId: IngredientId,
    val movedBatches: Int,
    val updatedRecipes: Int,
    val movedPriceHistory: Int,
    val updatedPurchases: Int,
    val mergedShoppingItems: Int,
    val mergedTotalBaseQty: Double,
    val mergedActiveBatchCount: Int,
)

data class ShoppingItemMergePlan(
    val targetItem: ShoppingListItem,
    val deleteIds: List<ShoppingItemId>,
)

object IngredientMergeHelper {

    fun canMerge(target: Ingredient, source: Ingredient): Boolean =
        target.id != source.id && target.baseUnit.family == source.baseUnit.family

    fun findDuplicatePairs(
        ingredients: List<Ingredient>,
        limit: Int = 5,
    ): List<IngredientDuplicatePair> {
        if (ingredients.size < 2 || limit <= 0) return emptyList()
        val pairs = mutableListOf<IngredientDuplicatePair>()
        for (i in 0 until ingredients.size) {
            val a = ingredients[i]
            val normA = CanonicalIngredientCatalog.normalizeText(a.name)
            val singularA = singularizeEnglish(normA)
            val tokensA = extractTokens(normA)
            for (j in i + 1 until ingredients.size) {
                val b = ingredients[j]
                if (!canMerge(a, b)) continue
                val normB = CanonicalIngredientCatalog.normalizeText(b.name)
                val singularB = singularizeEnglish(normB)
                val tokensB = extractTokens(normB)
                val match = scorePair(a, b, normA, normB, singularA, singularB, tokensA, tokensB)
                    ?: continue
                pairs.add(
                    IngredientDuplicatePair(
                        first = a,
                        second = b,
                        reason = match.first,
                        score = match.second,
                    ),
                )
            }
        }
        return pairs
            .sortedWith(
                compareByDescending<IngredientDuplicatePair> { it.score }
                    .thenBy { it.first.name.lowercase() }
                    .thenBy { it.second.name.lowercase() },
            )
            .take(limit)
    }

    fun mergeRecipeIngredients(
        ingredients: List<RecipeIngredient>,
        sourceId: IngredientId,
        target: Ingredient,
    ): List<RecipeIngredient> {
        if (ingredients.none { it.ingredientId == sourceId }) return ingredients
        val merged = mutableListOf<RecipeIngredient>()
        val targetIndexByPos = mutableMapOf<IngredientId, Int>()
        for (entry in ingredients) {
            val remapped = if (entry.ingredientId == sourceId) {
                entry.copy(
                    ingredientId = target.id,
                    ingredientName = target.name,
                    canonicalIngredientId = target.canonicalIngredientId,
                    form = target.form,
                )
            } else {
                entry
            }
            if (remapped.ingredientId == target.id) {
                val existingIdx = targetIndexByPos[target.id]
                if (existingIdx != null) {
                    val existing = merged[existingIdx]
                    if (UnitConverter.areCompatible(existing.unit, remapped.unit)) {
                        val addedQty = UnitConverter.convert(remapped.quantity, remapped.unit, existing.unit)
                        merged[existingIdx] = existing.copy(
                            quantity = (existing.quantity + addedQty).coerceIn(0.0, MAX_RULE_QTY),
                            isOptional = existing.isOptional && remapped.isOptional,
                            ingredientName = target.name,
                            canonicalIngredientId = target.canonicalIngredientId,
                            form = target.form,
                        )
                        continue
                    }
                } else {
                    targetIndexByPos[target.id] = merged.size
                }
            }
            merged.add(remapped)
        }
        return merged
    }

    fun mergePurchaseLineItems(
        lineItems: List<PurchaseLineItem>,
        sourceId: IngredientId,
        target: Ingredient,
    ): List<PurchaseLineItem> {
        if (lineItems.none { it.ingredientId == sourceId }) return lineItems
        return lineItems.map { item ->
            if (item.ingredientId == sourceId) {
                item.copy(
                    ingredientId = target.id,
                    ingredientName = target.name,
                )
            } else {
                item
            }
        }
    }

    fun computeMergedStapleLevel(
        target: Ingredient,
        source: Ingredient,
        mergedActiveBatchCount: Int,
    ): StapleLevel? {
        if (target.trackingMode != TrackingMode.LEVEL) return null
        val targetRank = stapleRank(target.stapleLevel)
        return if (source.trackingMode == TrackingMode.LEVEL) {
            val sourceRank = stapleRank(source.stapleLevel)
            val bestRank = maxOf(targetRank, sourceRank)
            when {
                bestRank > 0 -> rankToStaple(bestRank)
                mergedActiveBatchCount > 0 -> StapleLevel.FULL
                else -> StapleLevel.OUT
            }
        } else {
            val sourceHasStock = source.cachedTotalQty > 1e-9 && source.cachedTotalQty.isFinite()
            when {
                target.stapleLevel == StapleLevel.FULL -> StapleLevel.FULL
                (target.stapleLevel == null || target.stapleLevel == StapleLevel.OUT) && sourceHasStock ->
                    StapleLevel.FULL
                target.stapleLevel == StapleLevel.LOW -> StapleLevel.LOW
                mergedActiveBatchCount > 0 -> StapleLevel.FULL
                else -> StapleLevel.OUT
            }
        }
    }

    fun planShoppingItemMerge(
        targetItem: ShoppingListItem?,
        sourceItems: List<ShoppingListItem>,
        target: Ingredient,
    ): ShoppingItemMergePlan? {
        if (sourceItems.isEmpty()) return null
        val orderedSources = sourceItems.sortedBy { it.checked }
        val baseItem = targetItem ?: orderedSources.first()
        val others = if (targetItem != null) orderedSources else orderedSources.drop(1)
        val all = listOf(baseItem) + others
        val anyMustHave = all.any { it.priority == ShoppingPriority.MUST_HAVE }
        val anyUnchecked = all.any { !it.checked }
        val mergedUnit = baseItem.unit ?: target.usualPackUnit ?: target.baseUnit

        val mergedDeficit: Double? = if (anyUnchecked) {
            var sum = 0.0
            var hasAny = false
            for (item in all) {
                if (item.checked) continue
                val d = item.deficitQty ?: continue
                if (!d.isFinite() || d < 0.0) continue
                val fromUnit = item.unit ?: mergedUnit
                if (UnitConverter.areCompatible(fromUnit, mergedUnit)) {
                    sum += UnitConverter.convert(d, fromUnit, mergedUnit)
                    hasAny = true
                }
            }
            if (hasAny) sum.coerceIn(0.0, MAX_RULE_QTY) else baseItem.deficitQty
        } else {
            baseItem.deficitQty
        }

        val mergedPackCount: Int? = if (anyUnchecked) {
            var sum = 0
            var hasAny = false
            for (item in all) {
                if (item.checked) continue
                val c = item.suggestedPackCount ?: continue
                if (c > 0) {
                    sum += c
                    hasAny = true
                }
            }
            if (hasAny) sum else baseItem.suggestedPackCount
        } else {
            baseItem.suggestedPackCount
        }

        val mergedChecked = if (targetItem != null) {
            targetItem.checked && others.all { it.checked }
        } else {
            baseItem.checked
        }

        val updated = baseItem.copy(
            ingredientId = target.id,
            canonicalIngredientId = target.canonicalIngredientId,
            label = target.name,
            priority = if (anyMustHave) ShoppingPriority.MUST_HAVE else ShoppingPriority.NICE_TO_HAVE,
            checked = mergedChecked,
            deficitQty = mergedDeficit,
            suggestedPackCount = mergedPackCount,
            unit = if (mergedDeficit != null || mergedPackCount != null) mergedUnit else baseItem.unit,
        )
        return ShoppingItemMergePlan(
            targetItem = updated,
            deleteIds = others.map { it.id },
        )
    }

    private fun stapleRank(level: StapleLevel?): Int = when (level) {
        StapleLevel.FULL -> 3
        StapleLevel.LOW -> 2
        StapleLevel.OUT -> 1
        null -> 0
    }

    private fun rankToStaple(rank: Int): StapleLevel = when (rank) {
        3 -> StapleLevel.FULL
        2 -> StapleLevel.LOW
        else -> StapleLevel.OUT
    }

    private fun scorePair(
        a: Ingredient,
        b: Ingredient,
        normA: String,
        normB: String,
        singularA: String,
        singularB: String,
        tokensA: Set<String>,
        tokensB: Set<String>,
    ): Pair<String, Double>? {
        if (a.canonicalIngredientId != null && a.canonicalIngredientId == b.canonicalIngredientId) {
            return "Same catalog ingredient" to 1.0
        }
        if (normA.isNotEmpty() && normA == normB) {
            return "Same name" to 0.98
        }
        if (singularA.isNotEmpty() && singularA == singularB) {
            return "Plural match" to 0.93
        }
        if (isCloseTypo(singularA, singularB)) {
            return "Similar spelling" to 0.85
        }
        if (tokensA.isNotEmpty() && tokensB.isNotEmpty()) {
            val intersection = tokensA.count { it in tokensB }
            if (intersection > 0) {
                val union = tokensA.size + tokensB.size - intersection
                val jaccard = intersection.toDouble() / union.toDouble()
                val minSize = min(tokensA.size, tokensB.size)
                val subsetMatch = intersection == minSize && intersection >= 1
                if (jaccard >= 0.50 || subsetMatch) {
                    val score = if (jaccard >= 0.50) {
                        0.60 + (jaccard * 0.20)
                    } else {
                        0.58
                    }
                    return "Similar name" to score
                }
            }
        }
        return null
    }

    private fun isCloseTypo(a: String, b: String): Boolean {
        val maxLen = maxOf(a.length, b.length)
        val minLen = min(a.length, b.length)
        if (minLen < 4 || maxLen - minLen > 2) return false
        val maxDist = if (minLen <= 6) 1 else 2
        val dist = levenshtein(a, b, maxDist)
        if (dist <= 0 || dist > maxDist) return false
        val similarity = 1.0 - (dist.toDouble() / maxLen.toDouble())
        return similarity >= 0.75
    }

    private fun levenshtein(a: String, b: String, limit: Int): Int {
        val n = a.length
        val m = b.length
        if (kotlin.math.abs(n - m) > limit) return limit + 1
        var prevPrev = IntArray(m + 1)
        var prev = IntArray(m + 1) { it }
        var curr = IntArray(m + 1)
        for (i in 1..n) {
            curr[0] = i
            var rowMin = curr[0]
            val chA = a[i - 1]
            for (j in 1..m) {
                val cost = if (chA == b[j - 1]) 0 else 1
                var v = min(min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
                if (i > 1 && j > 1 && chA == b[j - 2] && a[i - 2] == b[j - 1]) {
                    v = min(v, prevPrev[j - 2] + 1)
                }
                curr[j] = v
                if (v < rowMin) rowMin = v
            }
            if (rowMin > limit) return limit + 1
            val tmp = prevPrev
            prevPrev = prev
            prev = curr
            curr = tmp
        }
        return prev[m]
    }

    private fun singularizeEnglish(normalized: String): String {
        if (normalized.isEmpty()) return normalized
        return normalized.split(' ').joinToString(" ") { word ->
            when {
                word.length > 4 && word.endsWith("ies") -> word.dropLast(3) + "y"
                word.length > 3 && word.endsWith("es") &&
                    (word.endsWith("oes") || word.endsWith("ches") || word.endsWith("shes") || word.endsWith("xes")) ->
                    word.dropLast(2)
                word.length > 3 && word.endsWith("s") && !word.endsWith("ss") -> word.dropLast(1)
                else -> word
            }
        }
    }

    private const val MAX_RULE_QTY = 1_000_000_000.0

    private val asciiWordRegex = Regex("""[a-z0-9]+""")

    private fun extractTokens(normalized: String): Set<String> {
        if (normalized.isEmpty()) return emptySet()
        val tokens = LinkedHashSet<String>()
        for (m in asciiWordRegex.findAll(normalized)) {
            if (m.value.length >= 2) tokens.add(singularizeEnglish(m.value))
        }
        val buf = StringBuilder()
        fun flushCjk() {
            val run = buf.toString()
            buf.clear()
            if (run.isEmpty()) return
            tokens.add(run)
            if (run.length in 3..12) {
                for (i in 0..run.length - 2) {
                    tokens.add(run.substring(i, i + 2))
                }
            }
        }
        for (ch in normalized) {
            if (isCjkOrKanaChar(ch)) buf.append(ch) else flushCjk()
        }
        flushCjk()
        return tokens
    }

    private fun isCjkOrKanaChar(ch: Char): Boolean = ch in '\u3040'..'\u309F' ||
        ch in '\u30A0'..'\u30FF' ||
        ch in '\u3400'..'\u4DBF' ||
        ch in '\u4E00'..'\u9FFF' ||
        ch in '\uAC00'..'\uD7AF'
}

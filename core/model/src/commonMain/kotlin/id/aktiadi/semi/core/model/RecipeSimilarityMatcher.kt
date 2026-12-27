package id.aktiadi.semi.core.model

data class SimilarDishCandidate(
    val group: RecipeGroup,
    val score: Double,
    val matchedByTitle: Boolean,
    val matchedByIngredients: Boolean,
)

object RecipeSimilarityMatcher {
    const val TITLE_THRESHOLD = 0.50
    const val INGREDIENT_THRESHOLD = 0.55
    const val COMBINED_THRESHOLD = 0.50

    fun findSimilarGroups(
        title: String,
        canonicalIngredientIds: Set<CanonicalIngredientId>,
        groups: List<RecipeGroup>,
        recipesByGroupId: Map<RecipeGroupId, List<Recipe>>,
        excludeGroupId: RecipeGroupId? = null,
        limit: Int = 3,
    ): List<SimilarDishCandidate> {
        val normalizedQuery = CanonicalIngredientCatalog.normalizeText(title)
        val candidateTitleTokens = extractSimilarityTokens(normalizedQuery)
        if (normalizedQuery.isEmpty() && canonicalIngredientIds.isEmpty()) return emptyList()

        val candidates = mutableListOf<SimilarDishCandidate>()
        for (group in groups) {
            if (group.id == excludeGroupId) continue

            val titleScore = bestTitleSimilarity(normalizedQuery, candidateTitleTokens, group)
            val variants = recipesByGroupId[group.id].orEmpty()
            val ingredientScore = bestIngredientSimilarity(canonicalIngredientIds, variants)

            val matchedByTitle = titleScore >= TITLE_THRESHOLD
            val matchedByIngredients = ingredientScore >= INGREDIENT_THRESHOLD
            val combined = when {
                candidateTitleTokens.isNotEmpty() && canonicalIngredientIds.isNotEmpty() ->
                    0.45 * titleScore + 0.55 * ingredientScore
                candidateTitleTokens.isNotEmpty() -> titleScore
                else -> ingredientScore
            }

            if (matchedByTitle || matchedByIngredients || combined >= COMBINED_THRESHOLD) {
                candidates.add(
                    SimilarDishCandidate(
                        group = group,
                        score = maxOf(combined, titleScore, ingredientScore),
                        matchedByTitle = matchedByTitle,
                        matchedByIngredients = matchedByIngredients,
                    ),
                )
            }
        }

        return candidates
            .sortedWith(
                compareByDescending<SimilarDishCandidate> { it.score }
                    .thenBy { it.group.canonicalTitle.lowercase() },
            )
            .take(limit)
    }

    private fun bestTitleSimilarity(
        normalizedQuery: String,
        queryTokens: Set<String>,
        group: RecipeGroup,
    ): Double {
        if (normalizedQuery.isEmpty() && queryTokens.isEmpty()) return 0.0
        val names = listOf(group.canonicalTitle) + group.aliases
        var best = 0.0
        for (name in names) {
            val normalizedTarget = CanonicalIngredientCatalog.normalizeText(name)
            if (normalizedTarget.isEmpty()) continue
            if (normalizedQuery == normalizedTarget) return 1.0
            val targetTokens = extractSimilarityTokens(normalizedTarget)
            if (targetTokens.isEmpty()) continue
            val score = jaccard(queryTokens, targetTokens)
            if (score > best) best = score
        }
        return best
    }

    private val asciiWordRegex = Regex("""[a-z0-9]+""")

    private fun extractSimilarityTokens(normalized: String): Set<String> {
        if (normalized.isEmpty()) return emptySet()
        val tokens = LinkedHashSet<String>()
        for (m in asciiWordRegex.findAll(normalized)) {
            if (m.value.length >= 2) tokens.add(m.value)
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

    private fun bestIngredientSimilarity(
        candidateIds: Set<CanonicalIngredientId>,
        variants: List<Recipe>,
    ): Double {
        if (candidateIds.isEmpty() || variants.isEmpty()) return 0.0
        var best = 0.0
        for (variant in variants) {
            val variantIds = variant.ingredients.mapNotNull { it.canonicalIngredientId }.toSet()
            if (variantIds.isEmpty()) continue
            val score = jaccard(candidateIds, variantIds)
            if (score > best) best = score
        }
        return best
    }

    private fun <T> jaccard(a: Set<T>, b: Set<T>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val intersection = a.count { it in b }
        if (intersection == 0) return 0.0
        val union = a.size + b.size - intersection
        return intersection.toDouble() / union.toDouble()
    }
}

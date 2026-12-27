package id.aktiadi.semi.core.domain

import id.aktiadi.semi.core.model.CanonicalIngredientCatalog

object CanonicalIngredientValidation {
    const val MAX_CANONICAL_NAME_BYTES = 120
    const val MAX_BASE_CONCEPT_BYTES = 80
    const val MAX_ALIAS_BYTES = 120
    const val MAX_TOKEN_BYTES = 64
    private val conceptRegex = Regex("^[a-z0-9_]+$")

    fun validateCanonicalName(name: String): AppError.Validation? {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            return AppError.Validation("Canonical name is required.", field = "canonicalName")
        }
        if (trimmed.encodeToByteArray().size > MAX_CANONICAL_NAME_BYTES) {
            return AppError.Validation(
                "Canonical name is too long (max $MAX_CANONICAL_NAME_BYTES UTF-8 bytes).",
                field = "canonicalName",
            )
        }
        return null
    }

    fun validateBaseConcept(baseConcept: String): AppError.Validation? {
        val trimmed = baseConcept.trim()
        if (trimmed.isEmpty() || trimmed.encodeToByteArray().size > MAX_BASE_CONCEPT_BYTES || !conceptRegex.matches(trimmed)) {
            return AppError.Validation(
                "Base concept must use lowercase letters, digits, or underscores (max $MAX_BASE_CONCEPT_BYTES bytes).",
                field = "baseConcept",
            )
        }
        return null
    }

    fun validateAlias(alias: String): AppError.Validation? {
        val trimmed = alias.trim()
        if (trimmed.isEmpty()) {
            return AppError.Validation("Alias cannot be blank.", field = "aliases")
        }
        if (trimmed.encodeToByteArray().size > MAX_ALIAS_BYTES) {
            return AppError.Validation(
                "Alias is too long (max $MAX_ALIAS_BYTES UTF-8 bytes).",
                field = "aliases",
            )
        }
        return null
    }

    fun validateAliases(aliases: List<String>): AppError.Validation? {
        if (aliases.size > CanonicalIngredientCatalog.MAX_ALIASES) {
            return AppError.Validation(
                "Too many aliases (max ${CanonicalIngredientCatalog.MAX_ALIASES}).",
                field = "aliases",
            )
        }
        for (alias in aliases) {
            validateAlias(alias)?.let { return it }
        }
        return null
    }

    fun validateSearchTokens(tokens: List<String>): AppError.Validation? {
        if (tokens.size > CanonicalIngredientCatalog.MAX_SEARCH_TOKENS) {
            return AppError.Validation(
                "Too many search tokens (max ${CanonicalIngredientCatalog.MAX_SEARCH_TOKENS}).",
                field = "searchTokens",
            )
        }
        for (token in tokens) {
            if (token.isEmpty() || token.encodeToByteArray().size > MAX_TOKEN_BYTES) {
                return AppError.Validation(
                    "Invalid search token length (max $MAX_TOKEN_BYTES UTF-8 bytes).",
                    field = "searchTokens",
                )
            }
        }
        return null
    }
}

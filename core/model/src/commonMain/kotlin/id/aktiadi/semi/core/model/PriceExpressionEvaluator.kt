package id.aktiadi.semi.core.model

import kotlin.math.round

/**
 * Safe arithmetic evaluator for purchase item price inputs (e.g. `398*2`, `500-100`,
 * `15.000-5.000`, `450*0.8`, `298*1.08`, `(200+150)*2`). Delegates plain numbers directly to
 * [CurrencySpec.parseMajorToMinor] to preserve locale grouping/decimal semantics.
 */
object PriceExpressionEvaluator {
    private const val MAX_MAJOR_VALUE = 1_000_000_000_000.0
    private const val MAX_DEPTH = 32
    private val OPERATOR_CHARS = setOf('+', '-', '*', '/', '×', '÷', '(', ')')
    private val DOT_GROUPED_REGEX = Regex("""^\d{1,3}(?:\.\d{3})+$""")
    private val COMMA_GROUPED_REGEX = Regex("""^\d{1,3}(?:,\d{3})+$""")

    fun hasOperator(raw: String): Boolean = raw.any { it in OPERATOR_CHARS }

    fun evaluateToMinor(raw: String, spec: CurrencySpec): Long? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        if (!hasOperator(trimmed)) return spec.parseMajorToMinor(trimmed)

        val normalized = trimmed
            .replace(" ", "")
            .replace('×', '*')
            .replace('÷', '/')

        val parser = Parser(normalized, spec)
        val result = parser.parseExpression(depth = 0)
        if (!parser.isAtEnd()) {
            throw IllegalArgumentException("Invalid price calculation.")
        }
        if (!result.isFinite() || result > MAX_MAJOR_VALUE) {
            throw IllegalArgumentException("Invalid price calculation.")
        }
        if (result < 0.0) {
            throw IllegalArgumentException("Price cannot be negative.")
        }
        return round(result * pow10(spec.minorDigits)).toLong()
    }

    fun applyPercentAdjustment(currentMinor: Long, percentDelta: Int): Long {
        val factor = (100L + percentDelta.toLong()).toDouble() / 100.0
        val adjusted = currentMinor.toDouble() * factor
        if (!adjusted.isFinite() || adjusted <= 0.0) return 0L
        return if (adjusted >= Long.MAX_VALUE.toDouble()) Long.MAX_VALUE else round(adjusted).toLong()
    }

    private fun pow10(exp: Int): Double {
        var result = 1.0
        repeat(exp) { result *= 10.0 }
        return result
    }

    private fun normalizeNumericToken(token: String, spec: CurrencySpec): String {
        if (token.isEmpty() || token == "." || token == ",") {
            throw IllegalArgumentException("Invalid price calculation.")
        }
        if (spec.minorDigits == 0) {
            return when {
                DOT_GROUPED_REGEX.matches(token) -> token.replace(".", "")
                COMMA_GROUPED_REGEX.matches(token) -> token.replace(",", "")
                token.count { it == '.' || it == ',' } > 1 ->
                    throw IllegalArgumentException("Invalid price calculation.")
                else -> token.replace(',', '.')
            }
        }
        return when {
            token.contains('.') && token.contains(',') -> {
                if (token.lastIndexOf(',') > token.lastIndexOf('.')) {
                    token.replace(".", "").replace(',', '.')
                } else {
                    token.replace(",", "")
                }
            }
            token.contains(spec.thousandsSeparator) && !token.contains(spec.decimalSeparator) -> {
                val sepRegex = Regex("^\\d{1,3}(${Regex.escape(spec.thousandsSeparator.toString())}\\d{3})+$")
                if (sepRegex.matches(token)) {
                    token.replace(spec.thousandsSeparator.toString(), "")
                } else {
                    token.replace(spec.thousandsSeparator, '.')
                }
            }
            token.contains(spec.decimalSeparator) -> token.replace(spec.decimalSeparator, '.')
            token.contains(',') -> token.replace(',', '.')
            else -> token
        }
    }

    private class Parser(
        private val input: String,
        private val spec: CurrencySpec,
    ) {
        private var pos = 0

        fun isAtEnd(): Boolean = pos >= input.length

        // expr -> term (('+' | '-') term)*
        fun parseExpression(depth: Int): Double {
            if (depth > MAX_DEPTH) {
                throw IllegalArgumentException("Invalid price calculation.")
            }
            var value = parseTerm(depth)
            while (pos < input.length) {
                val op = input[pos]
                if (op != '+' && op != '-') break
                pos++
                val rhs = parseTerm(depth)
                value = if (op == '+') value + rhs else value - rhs
            }
            return value
        }

        // term -> factor (('*' | '/') factor)*
        private fun parseTerm(depth: Int): Double {
            var value = parseFactor(depth)
            while (pos < input.length) {
                val op = input[pos]
                if (op != '*' && op != '/') break
                pos++
                val rhs = parseFactor(depth)
                value = if (op == '*') {
                    value * rhs
                } else {
                    if (rhs == 0.0 || !rhs.isFinite()) {
                        throw IllegalArgumentException("Invalid price calculation.")
                    }
                    value / rhs
                }
            }
            return value
        }

        // factor -> '(' expr ')' | number
        private fun parseFactor(depth: Int): Double {
            if (pos >= input.length) {
                throw IllegalArgumentException("Invalid price calculation.")
            }
            if (input[pos] == '(') {
                pos++
                val value = parseExpression(depth + 1)
                if (pos >= input.length || input[pos] != ')') {
                    throw IllegalArgumentException("Invalid price calculation.")
                }
                pos++
                return value
            }
            return parseNumber()
        }

        private fun parseNumber(): Double {
            val start = pos
            while (pos < input.length) {
                val ch = input[pos]
                if (ch in '0'..'9' || ch == '.' || ch == ',') {
                    pos++
                } else {
                    break
                }
            }
            if (pos == start) {
                throw IllegalArgumentException("Invalid price calculation.")
            }
            val rawToken = input.substring(start, pos)
            val normalizedToken = normalizeNumericToken(rawToken, spec)
            if (normalizedToken.count { it == '.' } > 1) {
                throw IllegalArgumentException("Invalid price calculation.")
            }
            return normalizedToken.toDoubleOrNull()
                ?: throw IllegalArgumentException("Invalid price calculation.")
        }
    }
}

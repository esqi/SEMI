package id.aktiadi.semi.core.model

import kotlinx.serialization.Serializable

@Serializable
data class CurrencySpec(
    val code: String,
    val symbol: String,
    val minorDigits: Int,
    val thousandsSeparator: Char = ',',
    val decimalSeparator: Char = '.',
) {
    companion object {
        val IDR = CurrencySpec(code = "IDR", symbol = "Rp", minorDigits = 0, thousandsSeparator = '.', decimalSeparator = ',')
        val JPY = CurrencySpec(code = "JPY", symbol = "¥", minorDigits = 0)
        val KRW = CurrencySpec(code = "KRW", symbol = "₩", minorDigits = 0)
        val USD = CurrencySpec(code = "USD", symbol = "$", minorDigits = 2)
        val EUR = CurrencySpec(code = "EUR", symbol = "€", minorDigits = 2, thousandsSeparator = '.', decimalSeparator = ',')
        val SGD = CurrencySpec(code = "SGD", symbol = "S$", minorDigits = 2)
        val GBP = CurrencySpec(code = "GBP", symbol = "£", minorDigits = 2)

        val supported: List<CurrencySpec> = listOf(IDR, JPY, KRW, USD, EUR, SGD, GBP)

        private val byCode: Map<String, CurrencySpec> = supported.associateBy { it.code }

        fun fromCode(code: String): CurrencySpec =
            byCode[code.uppercase()] ?: CurrencySpec(code = code.uppercase(), symbol = code.uppercase(), minorDigits = 2)
    }

    /**
     * Parses a user-entered major-unit amount string (e.g. "500", "12.50", "12,50")
     * into exact integer minor units, returning `null` for blank input or throwing
     * [IllegalArgumentException] on invalid syntax or overflow.
     */
    fun parseMajorToMinor(raw: String): Long? {
        val trimmed = raw.trim().replace(" ", "")
        if (trimmed.isEmpty()) return null
        if (minorDigits == 0) {
            val dotGrouped = Regex("""^\d{1,3}(?:\.\d{3})*$""")
            val commaGrouped = Regex("""^\d{1,3}(?:,\d{3})*$""")
            val plainWhole = Regex("""^\d+$""")
            if (!plainWhole.matches(trimmed) && !dotGrouped.matches(trimmed) && !commaGrouped.matches(trimmed)) {
                throw IllegalArgumentException("Enter a valid whole number amount for $code.")
            }
            val digitsOnly = trimmed.replace(".", "").replace(",", "")
            return digitsOnly.toLongOrNull()
                ?: throw IllegalArgumentException("Amount is too large.")
        }

        val normalized = when {
            trimmed.contains('.') && trimmed.contains(',') -> {
                if (trimmed.lastIndexOf(',') > trimmed.lastIndexOf('.')) {
                    trimmed.replace(".", "").replace(',', '.')
                } else {
                    trimmed.replace(",", "")
                }
            }
            trimmed.contains(thousandsSeparator) && !trimmed.contains(decimalSeparator) -> {
                val sepRegex = Regex("^\\d{1,3}(${Regex.escape(thousandsSeparator.toString())}\\d{3})+$")
                if (sepRegex.matches(trimmed)) {
                    trimmed.replace(thousandsSeparator.toString(), "")
                } else {
                    trimmed.replace(thousandsSeparator, '.')
                }
            }
            trimmed.contains(decimalSeparator) -> trimmed.replace(decimalSeparator, '.')
            trimmed.contains(',') -> trimmed.replace(',', '.')
            else -> trimmed
        }
        val parts = normalized.split('.')
        if (parts.size > 2) throw IllegalArgumentException("Enter a valid amount.")
        val wholePart = parts[0]
        val fracPart = parts.getOrElse(1) { "" }
        if (wholePart.isEmpty() && fracPart.isEmpty()) throw IllegalArgumentException("Enter a valid amount.")
        if (!wholePart.all { it in '0'..'9' } || !fracPart.all { it in '0'..'9' }) {
            throw IllegalArgumentException("Enter a valid amount.")
        }
        if (fracPart.length > minorDigits) {
            throw IllegalArgumentException("Use at most $minorDigits decimal places for $code.")
        }
        val paddedFrac = fracPart.padEnd(minorDigits, '0')
        val combined = (wholePart.ifEmpty { "0" }) + paddedFrac
        return combined.toLongOrNull()
            ?: throw IllegalArgumentException("Amount is too large.")
    }

    /** Formats minor units into an editable major-unit input string (no currency symbol or grouping). */
    fun formatMinorForInput(amountMinor: Long): String {
        if (minorDigits == 0) return amountMinor.toString()
        val isNegative = amountMinor < 0L
        val absolute: ULong = if (isNegative) (amountMinor.toULong().inv() + 1uL) else amountMinor.toULong()
        var divisor = 1uL
        repeat(minorDigits) { divisor *= 10uL }
        val whole = absolute / divisor
        val frac = absolute % divisor
        val body = if (frac == 0uL) {
            whole.toString()
        } else {
            val fracStr = frac.toString().padStart(minorDigits, '0').trimEnd('0')
            "$whole.$fracStr"
        }
        return if (isNegative) "-$body" else body
    }
}

@Serializable
data class Money(
    val amountMinor: Long,
    val currencyCode: String,
) {
    val spec: CurrencySpec get() = CurrencySpec.fromCode(currencyCode)

    fun format(): String {
        val s = spec
        val isNegative = amountMinor < 0L
        // Use ULong so Long.MIN_VALUE does not overflow during negation.
        val absolute: ULong = if (isNegative) (amountMinor.toULong().inv() + 1uL) else amountMinor.toULong()
        val divisor = pow10(s.minorDigits)
        val whole = absolute / divisor
        val frac = absolute % divisor

        val wholeStr = groupDigits(whole.toString(), s.thousandsSeparator)
        val numberStr = if (s.minorDigits == 0) {
            wholeStr
        } else {
            val fracStr = frac.toString().padStart(s.minorDigits, '0')
            "$wholeStr${s.decimalSeparator}$fracStr"
        }
        return if (isNegative) "-${s.symbol}$numberStr" else "${s.symbol}$numberStr"
    }

    private fun pow10(exp: Int): ULong {
        var result = 1uL
        repeat(exp) { result *= 10uL }
        return result
    }

    private fun groupDigits(digits: String, separator: Char): String {
        val sb = StringBuilder()
        val len = digits.length
        for (i in 0 until len) {
            if (i > 0 && (len - i) % 3 == 0) sb.append(separator)
            sb.append(digits[i])
        }
        return sb.toString()
    }
}

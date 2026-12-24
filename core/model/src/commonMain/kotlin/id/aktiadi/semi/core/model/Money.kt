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

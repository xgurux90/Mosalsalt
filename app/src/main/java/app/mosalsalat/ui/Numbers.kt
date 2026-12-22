package app.mosalsalat.ui

import androidx.compose.runtime.Composable
import java.text.DecimalFormatSymbols
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

private val zeroDigits = ConcurrentHashMap<Locale, Char>()

/** The digit 0 as [locale] writes it ('٠' in Arabic): the same digits as in counted phrases ("٤٥ حلقة"). */
fun zeroDigit(locale: Locale): Char = zeroDigits.getOrPut(locale) { DecimalFormatSymbols.getInstance(locale).zeroDigit }

/** [text] with its Latin digits written with the digits that start at [zero]. */
fun withDigits(text: String, zero: Char): String =
    if (zero == '0') text
    else buildString(text.length) { text.forEach { append(if (it in '0'..'9') zero + (it - '0') else it) } }

/** A whole number (a year, a count) in the app language's digits, without a thousands mark. */
@Composable
fun localNumber(n: Number): String = withDigits(n.toString(), zeroDigit(currentLocale()))

/** "8.4", or "٨٫٤" in Arabic. */
@Composable
fun localDecimal(value: Double): String = oneDecimal(value, zeroDigit(currentLocale()))

/** [value] with one decimal, which is left out when it is 0 ("5", not "5.0") if [short]. */
fun oneDecimal(value: Double, zero: Char, short: Boolean = false): String {
    val latin = String.format(Locale.ROOT, "%.1f", value).let { if (short) it.removeSuffix(".0") else it }
    return withDigits(if (zero == '\u0660') latin.replace('.', '\u066B') else latin, zero)
}

/** What a big count is counted in. */
enum class CountUnit(val size: Long) { ONE(1), THOUSAND(1_000), MILLION(1_000_000), BILLION(1_000_000_000) }

/** 1,234,567 -> 1.2 millions; 4,990,200,000 -> 5 billions; 12,345 -> 12 thousands. */
fun compactCount(n: Long, zero: Char): Pair<String, CountUnit> {
    val unit = when {
        // From 999,950,000 the millions would round to "1000".
        n >= 999_950_000 -> CountUnit.BILLION
        n >= 1_000_000 -> CountUnit.MILLION
        n >= 1_000 -> CountUnit.THOUSAND
        else -> CountUnit.ONE
    }
    val text = when (unit) {
        CountUnit.ONE, CountUnit.THOUSAND -> withDigits((n / unit.size).toString(), zero)
        else -> oneDecimal(n.toDouble() / unit.size, zero, short = true)
    }
    return text to unit
}

/** How many episodes a list like "12-15, 20" stands for. */
fun missingCount(list: String?): Int = list.orEmpty().split(',').sumOf { part ->
    val ends = part.split('-', '–').mapNotNull { it.trim().toIntOrNull() }
    if (ends.isEmpty()) 0 else (ends.last() - ends.first() + 1).coerceAtLeast(1)
}

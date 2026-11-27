package app.mosalsalat.core

/**
 * Text helpers for Arabic-aware search.
 *
 * [normalize] makes spelling variants compare equal (أ/إ/آ/ا, ة/ه, ى/ي, diacritics …).
 * [skeleton] reduces Arabic *and* Latin (incl. Arabizi like "3" for ع) to a shared
 * consonant skeleton so "bab al hara" finds "باب الحارة".
 */
object ArabicText {

    private val letterMap = mapOf(
        'أ' to 'ا', 'إ' to 'ا', 'آ' to 'ا', 'ٱ' to 'ا',
        'ى' to 'ي', 'ئ' to 'ي', 'ؤ' to 'و', 'ة' to 'ه',
    )

    private fun isDiacritic(c: Char): Boolean =
        c in 'ؐ'..'ؚ' || c in 'ً'..'ٟ' || c == 'ٰ' ||
            c in 'ۖ'..'ۭ' || c == 'ـ'

    private fun westernDigit(c: Char): Char = when (c) {
        in '٠'..'٩' -> '0' + (c - '٠')
        in '۰'..'۹' -> '0' + (c - '۰')
        else -> c
    }

    fun isArabic(c: Char): Boolean = c in '؀'..'ۿ'

    fun hasArabic(s: String): Boolean = s.any(::isArabic)

    /** Loose comparable form: no diacritics, unified letters, lower case, single spaces. */
    fun normalize(input: String): String {
        val sb = StringBuilder(input.length)
        var lastSpace = true
        for (raw in input) {
            if (isDiacritic(raw)) continue
            var c = westernDigit(letterMap[raw] ?: raw)
            c = c.lowercaseChar()
            if (c.isLetterOrDigit()) {
                sb.append(c)
                lastSpace = false
            } else if (!lastSpace) {
                sb.append(' ')
                lastSpace = true
            }
        }
        return sb.toString().trim()
    }

    // Consonant classes shared by both scripts. Vowels / weak letters map to "".
    private val arabicSkeleton = mapOf(
        'ب' to "b", 'پ' to "b", 'ت' to "t", 'ث' to "t", 'ط' to "t", 'ج' to "j", 'چ' to "j",
        'ح' to "h", 'ه' to "h", 'خ' to "x", 'د' to "d", 'ض' to "d", 'ذ' to "z", 'ز' to "z",
        'ظ' to "z", 'ر' to "r", 'س' to "s", 'ص' to "s", 'ش' to "$", 'غ' to "g", 'گ' to "g",
        'ف' to "f", 'ڤ' to "f", 'ق' to "k", 'ك' to "k", 'ل' to "l", 'م' to "m", 'ن' to "n",
    )
    private val latinDigraphs = mapOf(
        "kh" to "x", "sh" to "$", "ch" to "$", "gh" to "g", "th" to "t", "dh" to "z", "ph" to "f",
    )
    private val latinSingle = mapOf(
        'b' to "b", 'p' to "b", 't' to "t", 'j' to "j", 'g' to "j", 'h' to "h", 'd' to "d",
        'z' to "z", 'r' to "r", 's' to "s", 'f' to "f", 'v' to "f", 'q' to "k", 'k' to "k",
        'c' to "k", 'l' to "l", 'm' to "m", 'n' to "n", 'x' to "ks",
    )
    private val arabizi = mapOf('7' to "h", '5' to "x", '6' to "t", '9' to "k", '8' to "g")

    /** Consonant skeleton of a whole string (words concatenated, no spaces). */
    fun skeleton(input: String): String =
        normalize(input).split(' ').filter { it.isNotEmpty() }.joinToString("") { wordSkeleton(it) }

    /** Skeleton per word, useful for prefix matching. */
    fun skeletonWords(input: String): List<String> =
        normalize(input).split(' ').filter { it.isNotEmpty() }.map { wordSkeleton(it) }.filter { it.isNotEmpty() }

    private fun wordSkeleton(word: String): String {
        val hasLetters = word.any { it.isLetter() }
        val sb = StringBuilder()
        var i = 0
        while (i < word.length) {
            val c = word[i]
            if (i + 1 < word.length) {
                val di = latinDigraphs[word.substring(i, i + 2)]
                if (di != null) {
                    sb.append(di); i += 2; continue
                }
            }
            val mapped = when {
                isArabic(c) -> arabicSkeleton[c] ?: ""
                c.isDigit() -> if (hasLetters) arabizi[c] ?: "" else c.toString()
                else -> latinSingle[c] ?: ""
            }
            sb.append(mapped)
            i++
        }
        // A word-final "h" is usually ة / a vowel ending ("hara" vs "حارة").
        if (sb.length > 1 && sb.last() == 'h') sb.setLength(sb.length - 1)
        // collapse doubled consonants ("hassan" vs "حسن")
        val out = StringBuilder()
        for (ch in sb) if (out.isEmpty() || out.last() != ch) out.append(ch)
        return out.toString()
    }

    /** Levenshtein distance, capped for speed. */
    fun editDistance(a: String, b: String, max: Int = 2): Int {
        if (kotlin.math.abs(a.length - b.length) > max) return max + 1
        var prev = IntArray(b.length + 1) { it }
        var cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            var rowMin = cur[0]
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
                rowMin = minOf(rowMin, cur[j])
            }
            if (rowMin > max) return max + 1
            val t = prev; prev = cur; cur = t
        }
        return prev[b.length]
    }
}

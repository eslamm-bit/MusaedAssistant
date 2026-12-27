package com.musaed.assistant.brain

import java.util.Locale
import kotlin.math.max
import kotlin.math.min

object ArabicTextUtils {

    private val DIACRITICS_REGEX = Regex("[\\u064B-\\u065F\\u0670\\u0640]")
    private val PUNCTUATION_REGEX = Regex("[^\\p{L}\\p{N}\\s]+")
    private val MULTI_SPACE_REGEX = Regex("\\s+")

    fun normalize(input: String): String {
        if (input.isBlank()) return ""
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when (ch) {
                'أ', 'إ', 'آ', 'ٱ' -> sb.append('ا')
                'ى' -> sb.append('ي')
                'ة' -> sb.append('ه')
                'ؤ' -> sb.append('و')
                'ئ' -> sb.append('ي')
                '٠' -> sb.append('0')
                '١' -> sb.append('1')
                '٢' -> sb.append('2')
                '٣' -> sb.append('3')
                '٤' -> sb.append('4')
                '٥' -> sb.append('5')
                '٦' -> sb.append('6')
                '٧' -> sb.append('7')
                '٨' -> sb.append('8')
                '٩' -> sb.append('9')
                else -> sb.append(ch.lowercaseChar())
            }
        }
        return sb.toString()
            .replace(DIACRITICS_REGEX, "")
            .replace(PUNCTUATION_REGEX, " ")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
    }

    fun tokenize(input: String): List<String> {
        val norm = normalize(input)
        if (norm.isEmpty()) return emptyList()
        return norm.split(' ').filter { it.isNotBlank() }
    }

    fun stripArabicDefiniteArticle(token: String): String {
        if (token.length > 3 && token.startsWith("ال")) {
            return token.substring(2)
        }
        if (token.length > 4 && (token.startsWith("وال") || token.startsWith("بال") || token.startsWith("عال") || token.startsWith("فال") || token.startsWith("لل"))) {
            return if (token.startsWith("لل")) token.substring(2) else token.substring(3)
        }
        return token
    }

    fun stripCommonPrefixes(token: String): String {
        val noAl = stripArabicDefiniteArticle(token)
        if (noAl.length > 3 && (noAl.startsWith("و") || noAl.startsWith("ب") || noAl.startsWith("ل"))) {
            // Avoid stripping essential first letters from known short words unless needed;
            // callers should test both raw and stripped forms.
            return noAl.substring(1)
        }
        return noAl
    }

    fun levenshteinDistance(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length

        val prev = IntArray(b.length + 1) { it }
        val curr = IntArray(b.length + 1)

        for (i in 1..a.length) {
            curr[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = min(
                    min(curr[j - 1] + 1, prev[j] + 1),
                    prev[j - 1] + cost
                )
            }
            System.arraycopy(curr, 0, prev, 0, prev.size)
        }
        return prev[b.length]
    }

    fun levenshteinSimilarity(a: String, b: String): Double {
        if (a.isEmpty() && b.isEmpty()) return 1.0
        val maxLen = max(a.length, b.length)
        if (maxLen == 0) return 1.0
        return 1.0 - (levenshteinDistance(a, b).toDouble() / maxLen.toDouble())
    }

    fun containsArabic(text: String): Boolean =
        text.any { it in '\u0600'..'\u06FF' || it in '\u0750'..'\u077F' }

    fun formatDuration(durationMs: Long): String {
        if (durationMs <= 0L) return "0:00"
        val totalSeconds = durationMs / 1000L
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        return String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
}

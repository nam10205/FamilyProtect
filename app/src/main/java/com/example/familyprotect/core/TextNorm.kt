package com.example.familyprotect.core

import java.text.Normalizer
import java.util.Locale

object TextNorm {
    /** Lowercases, removes Vietnamese diacritics (`đ` -> `d`), and normalizes whitespace. */
    fun fold(s: String): String {
        if (s.isEmpty()) return ""
        val lower = s.lowercase(Locale.ROOT).replace('đ', 'd')
        val normalized = Normalizer.normalize(lower, Normalizer.Form.NFD)
        val out = StringBuilder(normalized.length)
        var prevSpace = true
        for (ch in normalized) {
            val type = Character.getType(ch)
            if (type == Character.NON_SPACING_MARK.toInt() ||
                type == Character.COMBINING_SPACING_MARK.toInt() ||
                type == Character.ENCLOSING_MARK.toInt()
            ) {
                continue
            }
            if (ch.isLetterOrDigit()) {
                out.append(ch)
                prevSpace = false
            } else if (!prevSpace) {
                out.append(' ')
                prevSpace = true
            }
        }
        if (out.isNotEmpty() && out[out.length - 1] == ' ') {
            out.setLength(out.length - 1)
        }
        return out.toString()
    }

    /** Computes Levenshtein edit distance between two strings. */
    fun editDistance(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        val (short, long) = if (a.length <= b.length) a to b else b to a
        var prev = IntArray(short.length + 1) { it }
        var curr = IntArray(short.length + 1)
        for (i in 1..long.length) {
            curr[0] = i
            val lc = long[i - 1]
            for (j in 1..short.length) {
                val cost = if (lc == short[j - 1]) 0 else 1
                curr[j] = minOf(
                    curr[j - 1] + 1,
                    prev[j] + 1,
                    prev[j - 1] + cost,
                )
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[short.length]
    }

    /** Returns true when folded names match or differ within the typo threshold. */
    fun similarName(a: String, b: String): Boolean {
        val fa = fold(a)
        val fb = fold(b)
        if (fa.isEmpty() || fb.isEmpty()) return false
        if (fa == fb) return true
        if (fa.length < 4 || fb.length < 4) return false
        val threshold = if (maxOf(fa.length, fb.length) <= 8) 1 else 2
        return editDistance(fa, fb) <= threshold
    }

    /** Returns true when all words of folded [name] appear contiguously in folded [haystack]. */
    fun containsName(haystack: String, name: String): Boolean {
        val fn = fold(name)
        if (fn.length < 3) return false
        val fh = fold(haystack)
        if (fh.isEmpty()) return false
        val hayWords = fh.split(' ')
        val nameWords = fn.split(' ')
        if (nameWords.size > hayWords.size) return false
        for (i in 0..(hayWords.size - nameWords.size)) {
            if (hayWords.subList(i, i + nameWords.size) == nameWords) return true
        }
        return false
    }
}

package com.example.familyprotect.shield

import com.example.familyprotect.core.FamilyContact
import com.example.familyprotect.core.TextNorm

/**
 * Extracts sender names from Zalo friend-request notifications and matches them against family contacts.
 */
object FriendRequest {
    val MARKERS: List<String> = listOf(
        "da gui loi moi ket ban",
        "muon ket ban",
        "loi moi ket ban",
        "sent you a friend request",
        "wants to be friends",
        "friend request",
    )

    private val MARKER_WORDS: List<Pair<String, List<String>>> = MARKERS.map { marker ->
        marker to marker.split(' ').filter { it.isNotEmpty() }
    }

    private val WHITESPACE = Regex("\\s+")

    /** Returns the requester's display name if the notification looks like a friend request, or null. */
    fun parseName(title: String, text: String): String? {
        val combinedWords = foldedWords("$title $text")
        if (combinedWords.isEmpty()) return null
        val matchedMarkerWords = MARKER_WORDS.firstOrNull { (_, words) ->
            findWordSequence(combinedWords, words) >= 0
        }?.second ?: return null

        val cleanTitle = title.trim()
        if (cleanTitle.isNotEmpty()) {
            val titleWords = foldedWords(cleanTitle)
            val titleHasMarker = MARKER_WORDS.any { (_, words) ->
                findWordSequence(titleWords, words) >= 0
            }
            if (!titleHasMarker && TextNorm.fold(cleanTitle) != "zalo") {
                // A person's name in the title is also how an ordinary chat message looks, so only
                // treat it as a request when the text itself opens with the marker.
                val textWords = foldedWords(text)
                return cleanTitle.takeIf { findWordSequence(textWords, matchedMarkerWords) == 0 }
            }
        }

        return extractNameBeforeMarker(text, matchedMarkerWords)
    }

    /** Returns the first family contact whose name is similar to or contained in [name]. */
    fun matchFamily(name: String, contacts: List<FamilyContact>): FamilyContact? =
        contacts.firstOrNull { c ->
            TextNorm.similarName(name, c.name) || TextNorm.containsName(name, c.name)
        }

    private fun extractNameBeforeMarker(text: String, markerWords: List<String>): String? {
        val rawTokens = text.trim().split(WHITESPACE).filter { it.isNotEmpty() }
        if (rawTokens.isEmpty()) return null
        val indexedWords = buildList {
            rawTokens.forEachIndexed { rawIndex, token ->
                val folded = TextNorm.fold(token)
                if (folded.isNotEmpty()) {
                    folded.split(' ').forEach { w ->
                        if (w.isNotEmpty()) add(w to rawIndex)
                    }
                }
            }
        }
        val words = indexedWords.map { it.first }
        val matchPos = findWordSequence(words, markerWords)
        if (matchPos <= 0) return null
        val rawCutoff = indexedWords[matchPos].second
        return rawTokens.subList(0, rawCutoff).joinToString(" ").trim().takeIf { it.isNotEmpty() }
    }

    private fun foldedWords(s: String): List<String> =
        TextNorm.fold(s).split(' ').filter { it.isNotEmpty() }

    private fun findWordSequence(haystack: List<String>, needle: List<String>): Int {
        if (needle.isEmpty() || needle.size > haystack.size) return -1
        for (i in 0..(haystack.size - needle.size)) {
            if (haystack.subList(i, i + needle.size) == needle) return i
        }
        return -1
    }
}

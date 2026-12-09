package com.example.familyprotect.shield

import com.example.familyprotect.core.Risk
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.text.Normalizer

/**
 * Evaluates Vietnamese scam keywords and URL heuristics loaded from `rules_vn.json`.
 */
class RuleEngine(jsonText: String) {
    @Serializable
    private data class RuleConfig(
        val version: Int = 1,
        val threshold: Int = 60,
        val rules: List<RuleDef> = emptyList(),
    )

    @Serializable
    private data class RuleDef(
        val id: String,
        val type: String,
        val patterns: List<String> = emptyList(),
        @SerialName("except_suffix") val exceptSuffix: List<String> = emptyList(),
        val score: Int = 0,
    )

    private val config = jsonFormat.decodeFromString<RuleConfig>(jsonText)

    companion object {
        private val jsonFormat = Json { ignoreUnknownKeys = true }
    }

    val version: Int = config.version
    val threshold: Int = config.threshold

    fun score(text: String, isBlocked: (String) -> Boolean): Risk {
        val urls = Domains.extractUrls(text)
        val domains = urls.mapNotNull { Domains.fromUrl(it) }
        val normalizedText = normalizeText(text)

        var totalScore = 0
        val matched = mutableListOf<String>()

        for (rule in config.rules) {
            if (matchesRule(rule, normalizedText, urls, domains, isBlocked)) {
                matched += rule.id
                totalScore += rule.score
            }
        }

        return Risk(score = totalScore, matched = matched, urls = urls)
    }

    private fun matchesRule(
        rule: RuleDef,
        normalizedText: String,
        urls: List<String>,
        domains: List<String>,
        isBlocked: (String) -> Boolean,
    ): Boolean = when (rule.type) {
        "keyword" -> rule.patterns.any { pattern ->
            val p = normalizeText(pattern)
            p.isNotEmpty() && normalizedText.contains(p)
        }
        "url_suffix" -> urls.any { url ->
            val withoutQuery = url.substringBefore('?').substringBefore('#').lowercase()
            rule.patterns.any { suffix -> withoutQuery.endsWith(suffix.lowercase()) }
        }
        "domain_contains" -> domains.any { domain ->
            val exempt = rule.exceptSuffix.any { suffix ->
                val clean = suffix.lowercase()
                domain.endsWith(clean) || domain == clean.removePrefix(".")
            }
            if (exempt) {
                false
            } else {
                val labels = domain.split('.')
                labels.any { label ->
                    rule.patterns.any { pattern -> label.contains(pattern.lowercase()) }
                }
            }
        }
        "punycode" -> domains.any { Domains.isPunycode(it) }
        "blocklist" -> domains.any { isBlocked(it) }
        else -> false
    }

    private fun normalizeText(raw: String): String {
        val decomposed = Normalizer.normalize(raw, Normalizer.Form.NFD)
        val sb = StringBuilder(decomposed.length)
        for (ch in decomposed) {
            if (Character.getType(ch) == Character.NON_SPACING_MARK.toInt()) continue
            sb.append(
                when (ch) {
                    'đ', 'Đ' -> 'd'
                    else -> ch.lowercaseChar()
                },
            )
        }
        return sb.toString()
    }
}

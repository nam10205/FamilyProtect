package com.example.familyprotect.shield

/**
 * Pure domain and URL helpers used by the VPN filter, blocklist, and rule engine.
 */
object Domains {
    private val BARE_TLDS = setOf(
        "com", "net", "org", "vn", "xyz", "top", "info", "site", "online", "click",
    )
    private val HTTP_URL_REGEX = Regex("""https?://[^\s<>"'\[\]]+""", RegexOption.IGNORE_CASE)
    private val BARE_DOMAIN_REGEX = Regex(
        """(?<![a-zA-Z0-9._/@-])((?:[a-zA-Z0-9-]+\.)+(?:[a-zA-Z]{2,}|xn--[a-zA-Z0-9-]+))(/[^\s<>"'\[\]]*)?""",
    )
    private val LABEL_REGEX = Regex("""^[a-z0-9]([a-z0-9-]*[a-z0-9])?$""")
    private val TRAILING_PUNCT = charArrayOf('.', ',', ';', ':', '!', '?', ')')

    /** Normalizes a domain to lowercase without trailing dots or a leading `www.`. */
    fun normalize(d: String): String =
        d.trim().lowercase().trimEnd('.').removePrefix("www.")

    /** Extracts and normalizes the host domain from a URL or bare host/path, or returns null. */
    fun fromUrl(url: String): String? {
        val cleaned = url.trim().trimEnd(*TRAILING_PUNCT)
        if (cleaned.isEmpty() || cleaned.any { it.isWhitespace() }) return null

        val schemeIdx = cleaned.indexOf("://")
        val afterScheme = if (schemeIdx >= 0) {
            val scheme = cleaned.substring(0, schemeIdx).lowercase()
            if (scheme != "http" && scheme != "https") return null
            cleaned.substring(schemeIdx + 3)
        } else {
            cleaned
        }

        val authority = afterScheme.substringBefore('/').substringBefore('?').substringBefore('#')
        val hostPart = authority.substringAfterLast('@').substringBefore(':')
        val domain = normalize(hostPart)
        return domain.takeIf(::isValidDomain)
    }

    /** Returns true if [domain] or any of its parent domains is present in [set]. */
    fun matches(domain: String, set: Set<String>): Boolean {
        var cur = normalize(domain)
        if (cur.isEmpty() || set.isEmpty()) return false
        while (cur.isNotEmpty()) {
            if (cur in set) return true
            val dot = cur.indexOf('.')
            if (dot < 0) return false
            cur = cur.substring(dot + 1)
        }
        return false
    }

    /** Extracts HTTP(S) URLs, bare domains with paths, and bare domains with known scam/common TLDs. */
    fun extractUrls(text: String): List<String> {
        if (text.isBlank()) return emptyList()
        val hits = mutableListOf<Pair<Int, String>>()
        val occupied = mutableListOf<IntRange>()

        for (m in HTTP_URL_REGEX.findAll(text)) {
            val cleaned = m.value.trimEnd(*TRAILING_PUNCT)
            if (fromUrl(cleaned) != null) {
                hits += m.range.first to cleaned
                occupied += m.range
            }
        }

        for (m in BARE_DOMAIN_REGEX.findAll(text)) {
            if (occupied.any { it.first <= m.range.last && m.range.first <= it.last }) continue
            val cleaned = m.value.trimEnd(*TRAILING_PUNCT)
            val hasPath = '/' in cleaned
            val host = cleaned.substringBefore('/')
            val tld = host.substringAfterLast('.').lowercase()
            if (hasPath || tld in BARE_TLDS) {
                hits += m.range.first to cleaned
            }
        }

        return hits.sortedBy { it.first }.map { it.second }.distinct()
    }

    /** Returns true if any label in [domain] uses punycode (`xn--`). */
    fun isPunycode(domain: String): Boolean =
        normalize(domain).split('.').any { it.startsWith("xn--") }

    private fun isValidDomain(domain: String): Boolean {
        if ('.' !in domain) return false
        val labels = domain.split('.')
        if (labels.any { !LABEL_REGEX.matches(it) }) return false
        val tld = labels.last()
        return tld.length >= 2 && tld.any { it in 'a'..'z' }
    }
}

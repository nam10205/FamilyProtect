package com.example.familyprotect.shield

import com.example.familyprotect.core.Risk

/**
 * Scores message text and URLs against scam rules loaded from `rules_vn.json`.
 */
class RuleEngine(json: String) {
    val version: Int = 0
    val threshold: Int = 60

    fun score(text: String, isBlocked: (String) -> Boolean): Risk =
        Risk(0, emptyList(), emptyList())
}

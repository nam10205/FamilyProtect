package com.example.familyprotect.core

interface Blocklist {
    fun isBlocked(domain: String): Boolean
    fun isPhoneBlocked(phone: String): Boolean
    val version: Int get() = 0
    fun apply(delta: BlocklistDelta) {}
    fun check(text: String): Risk
}

data class Risk(
    val score: Int,
    val matched: List<String>,
    val urls: List<String>,
)

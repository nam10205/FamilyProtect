package com.example.familyprotect.core

object Phones {
    fun normalize(raw: String): String {
        val cleaned = raw.filter { it.isDigit() || it == '+' }
        return when {
            cleaned.startsWith("+84") -> {
                val rest = cleaned.substring(3)
                if (rest.length in 9..10 && rest.all { it.isDigit() }) "0$rest" else cleaned
            }
            cleaned.startsWith("84") -> {
                val rest = cleaned.substring(2)
                if (rest.length in 9..10 && rest.all { it.isDigit() }) "0$rest" else cleaned
            }
            else -> cleaned
        }
    }
}

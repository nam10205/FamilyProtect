package com.example.familyprotect.shield

/**
 * Suppresses repeated reports for the same key within [windowMs].
 */
class Deduper(val windowMs: Long = 60_000) {
    private val lastReported = HashMap<String, Long>()

    @Synchronized
    fun shouldReport(key: String, now: Long = System.currentTimeMillis()): Boolean {
        val last = lastReported[key]
        if (last != null && now - last < windowMs) return false
        lastReported[key] = now
        return true
    }
}

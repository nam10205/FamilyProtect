package com.example.familyprotect.call

import com.example.familyprotect.core.Phones

/**
 * Detects repeated calls from the same unknown number within a sliding time window.
 */
class BurstRule(
    val windowMs: Long = 10 * 60_000L,
    val threshold: Int = 3,
) {
    private val callsByPhone = HashMap<String, ArrayDeque<Long>>()
    private val reportedAt = HashMap<String, Long>()

    @Synchronized
    fun onIncoming(phone: String?, now: Long): Boolean {
        val norm = phone?.let(Phones::normalize).orEmpty()
        if (norm.isEmpty()) return false

        val timestamps = callsByPhone.getOrPut(norm) { ArrayDeque() }
        while (timestamps.isNotEmpty() && now - timestamps.first() > windowMs) {
            timestamps.removeFirst()
        }
        timestamps.addLast(now)

        val lastReported = reportedAt[norm]
        if (lastReported != null) {
            if (now - lastReported <= windowMs) {
                return false
            }
            reportedAt.remove(norm)
        }

        if (timestamps.size >= threshold) {
            reportedAt[norm] = now
            return true
        }
        return false
    }
}

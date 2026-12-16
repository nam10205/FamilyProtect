package com.example.familyprotect.shield

import com.example.familyprotect.core.TextNorm

/** [official] is the impersonated app, or null when the app is simply signed with a known bad certificate. */
data class Impersonation(val official: String?, val reason: String)

/**
 * Evaluates whether a newly installed package poses sideloading or impersonation risks.
 */
object ApkRisk {
    private const val PLAY_STORE_PKG = "com.android.vending"
    private val SMS_PERMS = setOf("RECEIVE_SMS", "READ_SMS", "SEND_SMS")

    fun impersonation(
        label: String,
        pkg: String,
        installer: String?,
        certs: List<String>,
        official: List<OfficialApp>,
        badCerts: Set<String>,
    ): Impersonation? {
        val normCerts = certs.map(OfficialApps::normalizeCert).filter { it.isNotEmpty() }
        val normBadCerts = badCerts.map(OfficialApps::normalizeCert).toSet()
        if (normCerts.any { it in normBadCerts }) {
            return Impersonation(null, "chứng chỉ ký nằm trong danh sách độc hại")
        }

        for (app in official) {
            if (pkg in app.pkgs && app.certs.isNotEmpty()) {
                val expectedCerts = app.certs.map(OfficialApps::normalizeCert).toSet()
                if (normCerts.none { it in expectedCerts }) {
                    return Impersonation(app.name, "chữ ký khác bản thật của ${app.name}")
                }
            }
        }

        val isKnownOfficialPkg = official.any { pkg in it.pkgs }
        if (!isKnownOfficialPkg && installer != PLAY_STORE_PKG) {
            for (app in official) {
                val candidates = listOf(app.name) + app.aliases
                if (candidates.any { matchesName(label, it) }) {
                    return Impersonation(app.name, "tên giống ${app.name} nhưng không phải bản chính thức")
                }
            }
        }

        return null
    }

    private fun matchesName(label: String, candidate: String): Boolean {
        if (TextNorm.similarName(label, candidate)) return true
        return TextNorm.fold(candidate).length >= 4 && TextNorm.containsName(label, candidate)
    }

    fun dangerousReasons(
        installer: String?,
        requested: List<String>,
        servicePerms: List<String>,
        receiverPerms: List<String>,
        enabled: Boolean = true,
    ): List<String> {
        if (!enabled) return emptyList()
        if (installer == PLAY_STORE_PKG) return emptyList()

        val reasons = mutableListOf<String>()
        val reqNames = requested.map { it.substringAfterLast('.') }
        if (reqNames.any { it in SMS_PERMS }) {
            reasons += "SMS"
        }
        if ("SYSTEM_ALERT_WINDOW" in reqNames) {
            reasons += "hiển thị đè"
        }
        if (servicePerms.any { it.substringAfterLast('.') == "BIND_ACCESSIBILITY_SERVICE" }) {
            reasons += "trợ năng"
        }
        if (receiverPerms.any { it.substringAfterLast('.') == "BIND_DEVICE_ADMIN" }) {
            reasons += "quản trị thiết bị"
        }
        return reasons
    }
}

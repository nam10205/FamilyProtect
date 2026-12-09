package com.example.familyprotect.shield

/**
 * Evaluates whether a newly installed package poses sideloading risks based on its installer and permissions.
 */
object ApkRisk {
    private const val PLAY_STORE_PKG = "com.android.vending"
    private val SMS_PERMS = setOf("RECEIVE_SMS", "READ_SMS", "SEND_SMS")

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

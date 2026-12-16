package com.example.familyprotect.core

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
data class Event(
    val id: String,
    val time: Long,
    val type: EventType,
    val severity: Severity,
    val title: String,
    val detail: String = "",
    val phone: String? = null,
    val url: String? = null,
    val pkg: String? = null,
)

enum class EventType {
    CALL_BLOCKED,
    CALL_SOS,
    CALL_BURST,
    COMBO_RISK,
    LINK_BLOCKED,
    QR_RISK,
    MSG_SCAM,
    FAKE_FRIEND,
    APK_RISK,
    A11Y_ENABLED,
    HEARTBEAT_LOST,
    MONEY_LOST,
    PROTECTION_OFF,
    TEST,
}

enum class Severity { INFO, WARN, DANGER }

fun event(
    type: EventType,
    severity: Severity,
    title: String,
    detail: String = "",
    phone: String? = null,
    url: String? = null,
    pkg: String? = null,
): Event = Event(
    id = UUID.randomUUID().toString(),
    time = System.currentTimeMillis(),
    type = type,
    severity = severity,
    title = title,
    detail = detail,
    phone = phone,
    url = url,
    pkg = pkg,
)

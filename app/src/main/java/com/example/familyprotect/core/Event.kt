package com.example.familyprotect.core

import kotlinx.serialization.Serializable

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
    MSG_SCAM,
    APK_RISK,
    A11Y_ENABLED,
    HEARTBEAT_LOST,
    TEST,
}

enum class Severity { INFO, WARN, DANGER }

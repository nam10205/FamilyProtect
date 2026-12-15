package com.example.familyprotect.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Coordinates in-app Supporter Mode state: linked parents and incoming assistance requests
 * synced exclusively via consent-scoped backend endpoints.
 */
object SupporterInboxStore {
    private val _parents = MutableStateFlow<List<SupporterParentLinkDto>>(emptyList())
    val parentsFlow: StateFlow<List<SupporterParentLinkDto>> = _parents.asStateFlow()

    private val _inbox = MutableStateFlow<List<SupporterInboxItemDto>>(emptyList())
    val inboxFlow: StateFlow<List<SupporterInboxItemDto>> = _inbox.asStateFlow()

    private val _syncing = MutableStateFlow(false)
    val syncingFlow: StateFlow<Boolean> = _syncing.asStateFlow()

    suspend fun syncFromBackend(): Boolean {
        _syncing.value = true
        val parents = Backend.listSupporterParents()
        val requests = Backend.listSupporterInbox()
        if (parents != null) _parents.value = parents
        if (requests != null) _inbox.value = requests
        _syncing.value = false
        return parents != null || requests != null
    }

    suspend fun claimCode(code: String, supporterName: String): SupporterParentLinkDto? {
        val claimed = Backend.claimSupporterPairCode(code.trim(), supporterName.trim().ifBlank { "Người hỗ trợ" })
        if (claimed != null) {
            _parents.value = listOf(claimed) + _parents.value.filterNot { it.parentDeviceId == claimed.parentDeviceId }
            syncFromBackend()
        }
        return claimed
    }

    suspend fun respond(requestId: String, responseCode: String, note: String? = null): Boolean {
        val updated = Backend.respondAsSupporter(requestId, responseCode, note) ?: return false
        _inbox.value = _inbox.value.map { item ->
            if (item.id == requestId) {
                item.copy(
                    status = updated.status,
                    supporterResponseCode = updated.supporterResponseCode,
                    supporterRespondedAt = updated.supporterRespondedAt,
                    supporterNote = updated.supporterNote,
                )
            } else {
                item
            }
        }
        return true
    }

    fun demoParents(vi: Boolean): List<SupporterParentLinkDto> = listOf(
        SupporterParentLinkDto(
            linkId = "demo-parent-1",
            parentDeviceId = "parent-hoa",
            parentName = if (vi) "Mẹ Hoa" else "Mom Hoa",
            status = "ACTIVE",
        ),
    )

    fun demoInbox(vi: Boolean, nowMs: Long = System.currentTimeMillis()): List<SupporterInboxItemDto> = listOf(
        SupporterInboxItemDto(
            id = "demo-sup-1",
            parentDeviceId = "parent-hoa",
            parentName = if (vi) "Mẹ Hoa" else "Mom Hoa",
            situation = if (vi) "Mẹ Hoa nhận yêu cầu chuyển 15 triệu từ người tự xưng là Minh. Mẹ chưa gọi được Minh." else "Mom Hoa received a 15M transfer request from someone claiming to be Minh.",
            reasons = if (vi) {
                listOf("Dùng số điện thoại mới", "Nhắn giục chuyển tiền ngay")
            } else {
                listOf("Using an unfamiliar number", "Pushed to transfer immediately")
            },
            status = "SENT",
            createdAt = nowMs - 2 * 60_000L,
            expiresAt = nowMs + 600_000L,
            requestKind = CollaborativeVerification.KIND_CROSS_VERIFICATION,
        ),
        SupporterInboxItemDto(
            id = "demo-sup-0",
            parentDeviceId = "parent-hoa",
            parentName = if (vi) "Mẹ Hoa" else "Mom Hoa",
            situation = if (vi) "Link giả mạo cập nhật sinh trắc học ngân hàng" else "Fake bank biometric link",
            reasons = emptyList(),
            status = "ACKNOWLEDGED",
            createdAt = nowMs - 3 * 3600_000L,
            expiresAt = nowMs + 300_000L,
            supporterResponseCode = CollaborativeVerification.RESP_CONFIRMED_FAKE,
            supporterRespondedAt = nowMs - 175 * 60_000L,
        ),
    )
}

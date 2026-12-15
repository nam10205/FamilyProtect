package com.example.familyprotect.core

import kotlinx.serialization.Serializable

/**
 * Explicit identity, device, contact, pairing, and consent domain contracts
 * preventing conflation between local contacts, device tokens, and verified family links.
 */
@Serializable
data class UserIdentity(
    val authStatus: AuthStatus,
    val authMethod: AuthMethod,
    val verifiedIdentifier: String,
    val verifiedAt: Long? = null,
)

@Serializable
data class DeviceRecord(
    val deviceId: String,
    val displayName: String,
    val registeredAt: Long? = null,
)

@Serializable
data class TrustedContact(
    val contactId: String,
    val name: String,
    val normalizedPhone: String,
    val relation: String,
    val isPriority: Boolean = false,
)

@Serializable
data class SupporterIdentity(
    val chatId: Long? = null,
    val channel: String = "telegram",
    val displayName: String,
    val pairedAt: Long? = null,
)

@Serializable
data class PairingInvite(
    val code: String,
    val deviceId: String,
    val createdAt: Long,
    val expiresAt: Long,
    val consumedAt: Long? = null,
)

@Serializable
enum class LinkState {
    PENDING_CONFIRM,
    ACTIVE,
    REVOKED,
}

@Serializable
data class FamilyLink(
    val deviceId: String,
    val supporter: SupporterIdentity,
    val state: LinkState,
)

@Serializable
data class SharingConsent(
    val shareAlertsEnabled: Boolean = true,
    val shareHelpRequestsEnabled: Boolean = true,
    val updatedAt: Long? = null,
)

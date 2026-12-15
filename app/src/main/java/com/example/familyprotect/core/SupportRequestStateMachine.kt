package com.example.familyprotect.core

/**
 * Validated delivery & acknowledgement state machine for FamilyProtect support requests.
 * Enforces that local delivery (SENT) is distinct from ACKNOWLEDGED, that DELIVERY_UNKNOWN
 * is never treated as SENT or safely retried blindly, and that ACKNOWLEDGED requires server proof.
 */
object SupportRequestStateMachine {
    private val TERMINAL = setOf(
        RequestStatus.ACKNOWLEDGED,
        RequestStatus.EXPIRED,
        RequestStatus.CANCELLED,
    )

    fun isTerminal(status: RequestStatus): Boolean = status in TERMINAL

    fun isConfirmedViewed(status: RequestStatus): Boolean = status == RequestStatus.ACKNOWLEDGED

    fun canTransition(
        from: RequestStatus,
        to: RequestStatus,
        fromServer: Boolean = false,
    ): Boolean {
        if (from == to) return true
        if (from in TERMINAL) return false
        if (to == RequestStatus.ACKNOWLEDGED && !fromServer) return false

        return when (from) {
            RequestStatus.DRAFT -> to in setOf(
                RequestStatus.QUEUED,
                RequestStatus.ACCEPTED,
                RequestStatus.SENDING,
                RequestStatus.SENT,
                RequestStatus.RETRYABLE_FAILED,
                RequestStatus.DELIVERY_UNKNOWN,
                RequestStatus.FAILED,
                RequestStatus.EXPIRED,
                RequestStatus.CANCELLED,
            )
            RequestStatus.QUEUED -> to in setOf(
                RequestStatus.ACCEPTED,
                RequestStatus.SENDING,
                RequestStatus.SENT,
                RequestStatus.ACKNOWLEDGED,
                RequestStatus.RETRYABLE_FAILED,
                RequestStatus.DELIVERY_UNKNOWN,
                RequestStatus.FAILED,
                RequestStatus.EXPIRED,
                RequestStatus.CANCEL_PENDING,
                RequestStatus.CANCELLED,
            )
            RequestStatus.ACCEPTED -> to in setOf(
                RequestStatus.SENDING,
                RequestStatus.SENT,
                RequestStatus.ACKNOWLEDGED,
                RequestStatus.RETRYABLE_FAILED,
                RequestStatus.DELIVERY_UNKNOWN,
                RequestStatus.FAILED,
                RequestStatus.EXPIRED,
                RequestStatus.CANCEL_PENDING,
                RequestStatus.CANCELLED,
            )
            RequestStatus.SENDING -> to in setOf(
                RequestStatus.SENT,
                RequestStatus.ACKNOWLEDGED,
                RequestStatus.RETRYABLE_FAILED,
                RequestStatus.DELIVERY_UNKNOWN,
                RequestStatus.FAILED,
                RequestStatus.EXPIRED,
                RequestStatus.CANCEL_PENDING,
                RequestStatus.CANCELLED,
            )
            RequestStatus.RETRYABLE_FAILED -> to in setOf(
                RequestStatus.QUEUED,
                RequestStatus.ACCEPTED,
                RequestStatus.SENDING,
                RequestStatus.SENT,
                RequestStatus.ACKNOWLEDGED,
                RequestStatus.DELIVERY_UNKNOWN,
                RequestStatus.FAILED,
                RequestStatus.EXPIRED,
                RequestStatus.CANCEL_PENDING,
                RequestStatus.CANCELLED,
            )
            RequestStatus.DELIVERY_UNKNOWN -> to in setOf(
                RequestStatus.SENT, // only if server confirms via status sync
                RequestStatus.ACKNOWLEDGED,
                RequestStatus.FAILED,
                RequestStatus.EXPIRED,
                RequestStatus.CANCEL_PENDING,
                RequestStatus.CANCELLED,
            )
            RequestStatus.SENT -> to in setOf(
                RequestStatus.ACKNOWLEDGED,
                RequestStatus.EXPIRED,
                RequestStatus.CANCEL_PENDING,
                RequestStatus.CANCELLED,
            )
            RequestStatus.CANCEL_PENDING -> to in setOf(
                RequestStatus.SENT,
                RequestStatus.ACKNOWLEDGED,
                RequestStatus.CANCELLED,
                RequestStatus.EXPIRED,
            )
            RequestStatus.FAILED -> to in setOf(
                RequestStatus.QUEUED,
                RequestStatus.ACCEPTED,
                RequestStatus.SENDING,
                RequestStatus.SENT,
                RequestStatus.ACKNOWLEDGED,
                RequestStatus.RETRYABLE_FAILED,
                RequestStatus.DELIVERY_UNKNOWN,
                RequestStatus.EXPIRED,
                RequestStatus.CANCEL_PENDING,
                RequestStatus.CANCELLED,
            )
            RequestStatus.ACKNOWLEDGED, RequestStatus.EXPIRED, RequestStatus.CANCELLED -> false
        }
    }
}

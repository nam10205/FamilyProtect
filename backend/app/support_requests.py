import inspect
import json
import sqlite3
import time
import uuid
from datetime import datetime, timedelta, timezone

from app import privacy
from app.models import (
    CreateSupportRequestReq,
    EscalateSupportRequestReq,
    SupporterInboxItemDto,
    SupporterResponseCode,
    SupportRequestDto,
    SupportRequestKind,
    SupportRequestStatus,
)
from app.notifier import DeliveryOutcome, DeliveryResult, Notifier, TelegramNotifier

VN_TZ = timezone(timedelta(hours=7))

_ALLOWED_DIMENSIONS = frozenset({
    "IDENTITY",
    "INTENT",
    "RECIPIENT",
    "OFFICIAL_CHANNEL",
    "CROSS_VERIFICATION",
})

_DIMENSION_LABELS_VI = {
    "IDENTITY": "Danh tính người yêu cầu",
    "INTENT": "Mục đích / lý do yêu cầu",
    "RECIPIENT": "Tài khoản / người nhận tiền",
    "OFFICIAL_CHANNEL": "Kênh chính thức của tổ chức",
    "CROSS_VERIFICATION": "Hỏi chéo thành viên khác",
}

_CALLBACK_SHORT_TO_CODE = {
    "HOLD": SupporterResponseCode.HOLD_CALLING_NOW,
    "FAKE": SupporterResponseCode.CONFIRMED_FAKE,
    "WAIT": SupporterResponseCode.COULD_NOT_VERIFY_WAIT,
    "OFFICIAL": SupporterResponseCode.CALL_OFFICIAL_CHANNEL,
}

_RESPONSE_TOASTS = {
    SupporterResponseCode.HOLD_CALLING_NOW: "Đã báo bố/mẹ dừng lại để chờ bạn gọi xác minh.",
    SupporterResponseCode.CONFIRMED_FAKE: "Đã ghi nhận xác nhận GIẢ MẠO và cảnh báo ngay trên máy bố/mẹ.",
    SupporterResponseCode.COULD_NOT_VERIFY_WAIT: "Đã ghi nhận: chưa kiểm chứng được — nhắc bố/mẹ tiếp tục chờ.",
    SupporterResponseCode.CALL_OFFICIAL_CHANNEL: "Đã nhắc bố/mẹ gọi tổng đài chính thức hoặc ra quầy giao dịch.",
}

_NON_TERMINAL = frozenset({
    SupportRequestStatus.DRAFT.value,
    SupportRequestStatus.QUEUED.value,
    SupportRequestStatus.ACCEPTED.value,
    SupportRequestStatus.SENDING.value,
    SupportRequestStatus.SENT.value,
    SupportRequestStatus.RETRYABLE_FAILED.value,
    SupportRequestStatus.DELIVERY_UNKNOWN.value,
    SupportRequestStatus.CANCEL_PENDING.value,
    SupportRequestStatus.FAILED.value,
})


def _sanitize_dimensions(raw_dims: list[str] | None) -> list[str]:
    clean: list[str] = []
    seen: set[str] = set()
    for item in raw_dims or []:
        norm = item.strip().upper()
        if norm in _ALLOWED_DIMENSIONS and norm not in seen:
            seen.add(norm)
            clean.append(norm)
            if len(clean) >= 5:
                break
    return clean


def _parse_request_kind(raw: str | None) -> SupportRequestKind:
    if raw:
        try:
            return SupportRequestKind(raw.strip().upper())
        except ValueError:
            pass
    return SupportRequestKind.ALERT_SUMMARY


def _parse_response_code(raw: str | None) -> SupporterResponseCode | None:
    if not raw:
        return None
    norm = raw.strip().upper()
    if norm in _CALLBACK_SHORT_TO_CODE:
        return _CALLBACK_SHORT_TO_CODE[norm]
    try:
        return SupporterResponseCode(norm)
    except ValueError:
        return None


def _row_to_dto(row: sqlite3.Row) -> SupportRequestDto:
    reasons = json.loads(row["reasons_json"] or "[]")
    keys = set(row.keys())
    dims_raw = json.loads((row["verification_dimensions_json"] or "[]") if "verification_dimensions_json" in keys else "[]")
    req_kind = _parse_request_kind(row["request_kind"] if "request_kind" in keys else None)
    resp_code = _parse_response_code(row["supporter_response_code"] if "supporter_response_code" in keys else None)
    return SupportRequestDto(
        id=row["id"],
        idempotencyKey=row["idempotency_key"],
        recipientName=row["recipient_name"],
        recipientLinkId=row["recipient_link_id"] if "recipient_link_id" in keys else None,
        situation=row["situation"],
        reasons=reasons,
        status=SupportRequestStatus(row["status"]),
        createdAt=row["created_at"],
        expiresAt=row["expires_at"],
        sentAt=row["sent_at"],
        acknowledgedAt=row["acknowledged_at"],
        acknowledgedByName=row["acknowledged_by_name"],
        lastAttemptId=row["last_attempt_id"] if "last_attempt_id" in keys else None,
        providerMessageId=row["provider_message_id"] if "provider_message_id" in keys else None,
        attemptCount=int(row["attempt_count"] or 0) if "attempt_count" in keys else 0,
        lastError=row["last_error"] if "last_error" in keys else None,
        deliveryExpiresAt=row["delivery_expires_at"] if "delivery_expires_at" in keys else None,
        requestKind=req_kind,
        verificationDimensions=_sanitize_dimensions(dims_raw),
        supporterResponseCode=resp_code,
        supporterRespondedAt=row["supporter_responded_at"] if "supporter_responded_at" in keys else None,
        supporterNote=row["supporter_note"] if "supporter_note" in keys else None,
        fallbackLinkId=row["fallback_link_id"] if "fallback_link_id" in keys else None,
        escalatedFromRequestId=row["escalated_from_request_id"] if "escalated_from_request_id" in keys else None,
    )


def _expire_stale(conn: sqlite3.Connection, device_id: str | None, ts_ms: int) -> None:
    if device_id is not None:
        conn.execute(
            """
            UPDATE support_requests
            SET status = ?
            WHERE device_id = ?
              AND status IN ('DRAFT', 'QUEUED', 'ACCEPTED', 'SENT', 'RETRYABLE_FAILED', 'DELIVERY_UNKNOWN', 'FAILED')
              AND expires_at < ?
            """,
            (SupportRequestStatus.EXPIRED.value, device_id, ts_ms),
        )
    else:
        conn.execute(
            """
            UPDATE support_requests
            SET status = ?
            WHERE status IN ('DRAFT', 'QUEUED', 'ACCEPTED', 'SENT', 'RETRYABLE_FAILED', 'DELIVERY_UNKNOWN', 'FAILED')
              AND expires_at < ?
            """,
            (SupportRequestStatus.EXPIRED.value, ts_ms),
        )
    conn.commit()


def _format_support_card(dto: SupportRequestDto) -> str:
    dt = datetime.fromtimestamp(dto.createdAt / 1000, tz=VN_TZ)
    heading = (
        f"🛡️ Nhờ xác minh chéo cho người thân: {dto.situation}"
        if dto.requestKind == SupportRequestKind.CROSS_VERIFICATION
        else f"🆘 Yêu cầu người thân xem giúp: {dto.situation}"
    )
    lines = [
        heading,
        f"🕒 {dt.strftime('%H:%M %d/%m')}",
    ]
    if dto.verificationDimensions:
        lines.append("Cần kiểm chứng thêm:")
        for dim in dto.verificationDimensions[:5]:
            lines.append(f"• {_DIMENSION_LABELS_VI.get(dim, dim)}")
    if dto.reasons:
        lines.append("Dấu hiệu ghi nhận:")
        for idx, reason in enumerate(dto.reasons[:3], start=1):
            lines.append(f"{idx}. {reason}")
    lines.append("👉 Chọn 1 phản hồi bên dưới rồi gọi lại trực tiếp cho người thân qua số quen thuộc.")
    return "\n".join(lines)


def _resolve_target_link(
    conn: sqlite3.Connection,
    device_id: str,
    recipient_link_id: str | None,
    recipient_name: str | None,
) -> tuple[str, int, str]:
    """
    Strictly resolve ONE intended ACTIVE link matching preview selection.
    Never broadcasts to all linked chats and rejects mismatched/missing/multi-ambiguous recipients.
    """
    clean_link_id = recipient_link_id.strip() if recipient_link_id and recipient_link_id.strip() else None
    clean_name = recipient_name.strip() if recipient_name and recipient_name.strip() else None

    if clean_link_id is not None:
        row = conn.execute(
            """
            SELECT COALESCE(link_id, 'lnk_' || device_id || '_' || chat_id) AS lid, chat_id, child_name
            FROM links
            WHERE device_id = ?
              AND COALESCE(link_id, 'lnk_' || device_id || '_' || chat_id) = ?
              AND COALESCE(status, 'ACTIVE') = 'ACTIVE'
            """,
            (device_id, clean_link_id),
        ).fetchone()
        if row is None:
            raise PermissionError("RECIPIENT_LINK_INVALID_OR_REVOKED")
        linked_name = (row["child_name"] or "").strip()
        if clean_name and linked_name and clean_name.lower() != linked_name.lower():
            raise ValueError("RECIPIENT_MISMATCH_AFTER_PREVIEW")
        return str(row["lid"]), int(row["chat_id"]), linked_name or clean_name or "Người hỗ trợ"

    rows = conn.execute(
        """
        SELECT COALESCE(link_id, 'lnk_' || device_id || '_' || chat_id) AS lid, chat_id, child_name
        FROM links
        WHERE device_id = ? AND COALESCE(status, 'ACTIVE') = 'ACTIVE'
        ORDER BY rowid ASC
        """,
        (device_id,),
    ).fetchall()
    if not rows:
        raise PermissionError("Device has no active supporter link")
    if len(rows) > 1:
        # Match unambiguously if recipientName identifies a unique active supporter; otherwise reject broadcast
        if clean_name:
            name_matches = [r for r in rows if (r["child_name"] or "").strip().lower() == clean_name.lower()]
            if len(name_matches) == 1:
                chosen = name_matches[0]
                return str(chosen["lid"]), int(chosen["chat_id"]), (chosen["child_name"] or clean_name)
        raise ValueError("RECIPIENT_LINK_ID_REQUIRED")

    row = rows[0]
    linked_name = (row["child_name"] or "").strip()
    if clean_name and linked_name and clean_name.lower() != linked_name.lower():
        raise ValueError("RECIPIENT_MISMATCH_AFTER_PREVIEW")
    return str(row["lid"]), int(row["chat_id"]), linked_name or clean_name or "Người hỗ trợ"


async def _invoke_notifier(
    notifier: Notifier | None,
    chat_id: int,
    text: str,
    reply_markup: dict,
    attempt_id: str,
) -> DeliveryResult:
    if notifier is None:
        return DeliveryResult(
            outcome=DeliveryOutcome.MISCONFIGURED,
            target_chat_id=chat_id,
            error_code="NO_NOTIFIER",
            error_detail="Notifier instance is not configured",
        )
    try:
        sig = inspect.signature(notifier.send)
        accepts_markup = "reply_markup" in sig.parameters or any(
            p.kind == inspect.Parameter.VAR_KEYWORD for p in sig.parameters.values()
        )
        if accepts_markup:
            res = await notifier.send(chat_id, text, reply_markup=reply_markup)  # type: ignore[call-arg]
        else:
            res = await notifier.send(chat_id, text)

        if isinstance(res, DeliveryResult):
            return res
        if isinstance(notifier, TelegramNotifier):
            return DeliveryResult(
                outcome=DeliveryOutcome.PERMANENT_ERROR,
                target_chat_id=chat_id,
                error_code="INVALID_PROVIDER_RESPONSE",
            )
        if res is False:
            return DeliveryResult(
                outcome=DeliveryOutcome.RETRYABLE_ERROR,
                target_chat_id=chat_id,
                error_code="NOTIFIER_RETURNED_FALSE",
            )
        return DeliveryResult(
            outcome=DeliveryOutcome.DELIVERED,
            target_chat_id=chat_id,
            provider_message_id=f"mock-{attempt_id[:8]}",
        )
    except Exception as exc:
        return DeliveryResult(
            outcome=DeliveryOutcome.RETRYABLE_ERROR,
            target_chat_id=chat_id,
            error_code="NOTIFIER_EXCEPTION",
            error_detail=type(exc).__name__,
        )


async def _execute_delivery_attempt(
    conn: sqlite3.Connection,
    notifier: Notifier | None,
    req_id: str,
    target_chat_id: int,
    now_ms: int | None = None,
) -> SupportRequestDto:
    start_ms = int(time.time() * 1000) if now_ms is None else int(now_ms)
    attempt_id = str(uuid.uuid4())

    if not conn.in_transaction:
        conn.execute("BEGIN IMMEDIATE")

    row = conn.execute("SELECT * FROM support_requests WHERE id = ?", (req_id,)).fetchone()
    if row is None:
        conn.rollback()
        raise LookupError("SUPPORT_REQUEST_NOT_FOUND")

    cur_status = row["status"]
    if cur_status not in (
        SupportRequestStatus.ACCEPTED.value,
        SupportRequestStatus.RETRYABLE_FAILED.value,
    ):
        conn.commit()
        return _row_to_dto(row)

    if start_ms > int(row["expires_at"]):
        conn.execute(
            "UPDATE support_requests SET status = ?, last_error = ? WHERE id = ?",
            (SupportRequestStatus.EXPIRED.value, "EXPIRED_BEFORE_SEND", req_id),
        )
        conn.commit()
        return _row_to_dto(conn.execute("SELECT * FROM support_requests WHERE id = ?", (req_id,)).fetchone())

    attempt_no = int(row["attempt_count"] or 0) + 1
    conn.execute(
        """
        UPDATE support_requests
        SET status = ?, last_attempt_id = ?, attempt_count = ?
        WHERE id = ? AND status IN ('ACCEPTED', 'RETRYABLE_FAILED')
        """,
        (SupportRequestStatus.SENDING.value, attempt_id, attempt_no, req_id),
    )
    conn.execute(
        """
        INSERT INTO support_request_attempts (attempt_id, request_id, attempt_no, started_at, outcome)
        VALUES (?, ?, ?, ?, 'IN_FLIGHT')
        """,
        (attempt_id, req_id, attempt_no, start_ms),
    )
    conn.commit()

    dto = _row_to_dto(conn.execute("SELECT * FROM support_requests WHERE id = ?", (req_id,)).fetchone())
    text = _format_support_card(dto)
    markup = {
        "inline_keyboard": [
            [{"text": "✅ Đã xem (Đang kiểm tra)", "callback_data": f"ack:{req_id}"}],
            [
                {"text": "📞 Dừng lại, con gọi ngay", "callback_data": f"resp:{req_id}:HOLD"},
                {"text": "🚫 Xác nhận giả mạo", "callback_data": f"resp:{req_id}:FAKE"},
            ],
            [
                {"text": "⏳ Chưa kiểm chứng được", "callback_data": f"resp:{req_id}:WAIT"},
                {"text": "🏛️ Gọi tổng đài chính thức", "callback_data": f"resp:{req_id}:OFFICIAL"},
            ],
        ]
    }
    if target_chat_id < 0:
        res = DeliveryResult(
            outcome=DeliveryOutcome.DELIVERED,
            target_chat_id=target_chat_id,
            provider_message_id=f"app:{req_id}",
        )
    else:
        res = await _invoke_notifier(notifier, target_chat_id, text, markup, attempt_id)
    finish_ms = int(time.time() * 1000) if now_ms is None else int(now_ms)

    if not conn.in_transaction:
        conn.execute("BEGIN IMMEDIATE")

    latest = conn.execute("SELECT * FROM support_requests WHERE id = ?", (req_id,)).fetchone()
    latest_status = latest["status"] if latest is not None else cur_status

    conn.execute(
        """
        UPDATE support_request_attempts
        SET finished_at = ?, outcome = ?, provider_message_id = ?, error_code = ?, error_detail = ?
        WHERE attempt_id = ?
        """,
        (finish_ms, res.outcome.value, res.provider_message_id, res.error_code, res.error_detail, attempt_id),
    )

    cancel_requested = latest_status == SupportRequestStatus.CANCEL_PENDING.value

    if res.outcome == DeliveryOutcome.DELIVERED:
        next_status = SupportRequestStatus.SENT.value
        sent_at = finish_ms
        # Telegram messages already accepted by Bot API cannot be recalled; reflect honestly even if cancel arrived mid-flight
        last_err = "DELIVERED_BEFORE_CANCEL" if cancel_requested else None
    elif res.outcome == DeliveryOutcome.TIMEOUT_UNKNOWN:
        next_status = SupportRequestStatus.DELIVERY_UNKNOWN.value
        sent_at = None
        last_err = res.error_code or "PROVIDER_TIMEOUT"
    elif res.outcome == DeliveryOutcome.RETRYABLE_ERROR:
        next_status = SupportRequestStatus.CANCELLED.value if cancel_requested else SupportRequestStatus.RETRYABLE_FAILED.value
        sent_at = None
        last_err = "CANCELLED_IN_FLIGHT" if cancel_requested else (res.error_code or "RETRYABLE_ERROR")
    else:
        next_status = SupportRequestStatus.CANCELLED.value if cancel_requested else SupportRequestStatus.FAILED.value
        sent_at = None
        last_err = "CANCELLED_IN_FLIGHT" if cancel_requested else (res.error_code or "PERMANENT_ERROR")

    # Never downgrade ACKNOWLEDGED/EXPIRED/CANCELLED if DB transitioned externally
    conn.execute(
        """
        UPDATE support_requests
        SET status = ?,
            sent_at = COALESCE(?, sent_at),
            provider_message_id = COALESCE(?, provider_message_id),
            last_error = ?
        WHERE id = ? AND status IN ('SENDING', 'CANCEL_PENDING')
        """,
        (next_status, sent_at, res.provider_message_id, last_err, req_id),
    )
    conn.commit()
    return _row_to_dto(conn.execute("SELECT * FROM support_requests WHERE id = ?", (req_id,)).fetchone())


async def create_support_request(
    conn: sqlite3.Connection,
    notifier: Notifier | None,
    device_id: str,
    req: CreateSupportRequestReq,
    now_ms: int | None = None,
) -> SupportRequestDto:
    """Create or idempotently return a support request delivered to ONE verified ACTIVE link."""
    if not privacy.has_active_link(conn, device_id):
        raise PermissionError("Device has no active supporter link")
    _, share_help, server_cv = privacy.get_device_consent_state(conn, device_id)
    if not share_help:
        raise PermissionError("Help request sharing is disabled by user privacy settings")
    if req.consentVersion is not None and int(req.consentVersion) < server_cv:
        raise PermissionError("CONSENT_VERSION_STALE")

    ts_ms = int(time.time() * 1000) if now_ms is None else int(now_ms)
    _expire_stale(conn, device_id, ts_ms)

    existing = conn.execute(
        "SELECT * FROM support_requests WHERE device_id = ? AND idempotency_key = ?",
        (device_id, req.idempotencyKey),
    ).fetchone()
    if existing is not None:
        return _row_to_dto(existing)

    link_id, chat_id, resolved_name = _resolve_target_link(
        conn, device_id, req.recipientLinkId, req.recipientName
    )

    clean_situation = privacy.redact_sensitive_text(req.situation, max_len=120) or "Yêu cầu kiểm tra"
    clean_reasons = [
        cleaned
        for r in req.reasons
        if (cleaned := privacy.redact_sensitive_text(r, max_len=120))
    ][:3]
    clean_dims = _sanitize_dimensions(req.verificationDimensions)
    clean_fallback_link_id = req.fallbackLinkId.strip() if req.fallbackLinkId and req.fallbackLinkId.strip() else None
    if clean_fallback_link_id is not None:
        if clean_fallback_link_id == link_id:
            raise ValueError("FALLBACK_SAME_AS_PRIMARY")
        fb_row = conn.execute(
            """
            SELECT 1 FROM links
            WHERE device_id = ?
              AND COALESCE(link_id, 'lnk_' || device_id || '_' || chat_id) = ?
              AND COALESCE(status, 'ACTIVE') = 'ACTIVE'
            """,
            (device_id, clean_fallback_link_id),
        ).fetchone()
        if fb_row is None:
            raise PermissionError("FALLBACK_LINK_INVALID_OR_REVOKED")
    clean_escalated_from = req.escalatedFromRequestId.strip() if req.escalatedFromRequestId and req.escalatedFromRequestId.strip() else None

    req_id = str(uuid.uuid4())
    expires_at = ts_ms + int(req.ttlSeconds) * 1000
    delivery_expires_at = min(expires_at, ts_ms + 300_000)

    conn.execute(
        """
        INSERT INTO support_requests
            (id, device_id, idempotency_key, recipient_name, recipient_link_id, recipient_chat_id,
             situation, reasons_json, status, created_at, expires_at, delivery_expires_at,
             request_kind, verification_dimensions_json, fallback_link_id, escalated_from_request_id)
        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
        """,
        (
            req_id,
            device_id,
            req.idempotencyKey,
            resolved_name,
            link_id,
            chat_id,
            clean_situation,
            json.dumps(clean_reasons, ensure_ascii=False),
            SupportRequestStatus.ACCEPTED.value,
            ts_ms,
            expires_at,
            delivery_expires_at,
            req.requestKind.value,
            json.dumps(clean_dims, ensure_ascii=False),
            clean_fallback_link_id,
            clean_escalated_from,
        ),
    )
    conn.commit()
    return await _execute_delivery_attempt(conn, notifier, req_id, chat_id, now_ms=now_ms)


async def escalate_support_request(
    conn: sqlite3.Connection,
    notifier: Notifier | None,
    device_id: str,
    original_request_id: str,
    req: EscalateSupportRequestReq,
    now_ms: int | None = None,
) -> SupportRequestDto | None:
    """Escalate an existing support request explicitly to ONE chosen ACTIVE fallback supporter."""
    if not privacy.has_active_link(conn, device_id):
        raise PermissionError("Device has no active supporter link")
    _, share_help, server_cv = privacy.get_device_consent_state(conn, device_id)
    if not share_help:
        raise PermissionError("Help request sharing is disabled by user privacy settings")
    if req.consentVersion is not None and int(req.consentVersion) < server_cv:
        raise PermissionError("CONSENT_VERSION_STALE")

    ts_ms = int(time.time() * 1000) if now_ms is None else int(now_ms)
    _expire_stale(conn, device_id, ts_ms)

    existing = conn.execute(
        "SELECT * FROM support_requests WHERE device_id = ? AND idempotency_key = ?",
        (device_id, req.idempotencyKey),
    ).fetchone()
    if existing is not None:
        return _row_to_dto(existing)

    orig = conn.execute(
        "SELECT * FROM support_requests WHERE id = ? AND device_id = ?",
        (original_request_id, device_id),
    ).fetchone()
    if orig is None:
        return None

    clean_fb_link_id = req.fallbackLinkId.strip()
    orig_link_id = (orig["recipient_link_id"] or "").strip() if "recipient_link_id" in set(orig.keys()) else ""
    if orig_link_id and clean_fb_link_id == orig_link_id:
        raise ValueError("FALLBACK_SAME_AS_PRIMARY")

    fb_link_id, fb_chat_id, fb_name = _resolve_target_link(
        conn, device_id, clean_fb_link_id, req.fallbackRecipientName
    )
    if orig["recipient_chat_id"] is not None and int(orig["recipient_chat_id"]) == fb_chat_id:
        raise ValueError("FALLBACK_SAME_AS_PRIMARY")

    orig_keys = set(orig.keys())
    dims_raw = json.loads((orig["verification_dimensions_json"] or "[]") if "verification_dimensions_json" in orig_keys else "[]")
    clean_dims = _sanitize_dimensions(dims_raw)
    if "CROSS_VERIFICATION" not in clean_dims and len(clean_dims) < 5:
        clean_dims.append("CROSS_VERIFICATION")

    req_id = str(uuid.uuid4())
    expires_at = ts_ms + int(req.ttlSeconds) * 1000
    delivery_expires_at = min(expires_at, ts_ms + 300_000)

    conn.execute(
        """
        INSERT INTO support_requests
            (id, device_id, idempotency_key, recipient_name, recipient_link_id, recipient_chat_id,
             situation, reasons_json, status, created_at, expires_at, delivery_expires_at,
             request_kind, verification_dimensions_json, escalated_from_request_id)
        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
        """,
        (
            req_id,
            device_id,
            req.idempotencyKey,
            fb_name,
            fb_link_id,
            fb_chat_id,
            orig["situation"],
            orig["reasons_json"],
            SupportRequestStatus.ACCEPTED.value,
            ts_ms,
            expires_at,
            delivery_expires_at,
            SupportRequestKind.CROSS_VERIFICATION.value,
            json.dumps(clean_dims, ensure_ascii=False),
            original_request_id,
        ),
    )
    conn.commit()
    return await _execute_delivery_attempt(conn, notifier, req_id, fb_chat_id, now_ms=now_ms)


async def retry_support_request(
    conn: sqlite3.Connection,
    notifier: Notifier | None,
    device_id: str,
    request_id: str,
    now_ms: int | None = None,
) -> SupportRequestDto | None:
    """Retry delivery strictly for RETRYABLE_FAILED/ACCEPTED requests using a new attemptId under same requestId."""
    ts_ms = int(time.time() * 1000) if now_ms is None else int(now_ms)
    _expire_stale(conn, device_id, ts_ms)

    row = conn.execute(
        "SELECT * FROM support_requests WHERE id = ? AND device_id = ?",
        (request_id, device_id),
    ).fetchone()
    if row is None:
        return None

    status = row["status"]
    if status == SupportRequestStatus.DELIVERY_UNKNOWN.value:
        raise ValueError("CANNOT_BLIND_RETRY_DELIVERY_UNKNOWN")
    if status not in (SupportRequestStatus.RETRYABLE_FAILED.value, SupportRequestStatus.ACCEPTED.value):
        raise ValueError(f"RETRY_NOT_ALLOWED_FROM_{status}")

    _, share_help = privacy.get_device_consent(conn, device_id)
    if not share_help:
        raise PermissionError("Help request sharing is disabled by user privacy settings")

    keys = set(row.keys())
    link_id = row["recipient_link_id"] if "recipient_link_id" in keys else None
    resolved_link_id, chat_id, _ = _resolve_target_link(conn, device_id, link_id, row["recipient_name"])
    conn.execute(
        "UPDATE support_requests SET recipient_link_id = ?, recipient_chat_id = ? WHERE id = ?",
        (resolved_link_id, chat_id, request_id),
    )
    conn.commit()
    return await _execute_delivery_attempt(conn, notifier, request_id, chat_id, now_ms=now_ms)


def list_support_requests(
    conn: sqlite3.Connection,
    device_id: str,
    now_ms: int | None = None,
) -> list[SupportRequestDto]:
    ts_ms = int(time.time() * 1000) if now_ms is None else int(now_ms)
    _expire_stale(conn, device_id, ts_ms)
    rows = conn.execute(
        "SELECT * FROM support_requests WHERE device_id = ? ORDER BY created_at DESC LIMIT 50",
        (device_id,),
    ).fetchall()
    return [_row_to_dto(r) for r in rows]


def get_support_request(
    conn: sqlite3.Connection,
    device_id: str,
    request_id: str,
    now_ms: int | None = None,
) -> SupportRequestDto | None:
    ts_ms = int(time.time() * 1000) if now_ms is None else int(now_ms)
    _expire_stale(conn, device_id, ts_ms)
    row = conn.execute(
        "SELECT * FROM support_requests WHERE id = ? AND device_id = ?",
        (request_id, device_id),
    ).fetchone()
    return _row_to_dto(row) if row is not None else None


def cancel_support_request(
    conn: sqlite3.Connection,
    device_id: str,
    request_id: str,
    now_ms: int | None = None,
) -> SupportRequestDto | None:
    """Safely transition cancellation: SENDING -> CANCEL_PENDING; other non-terminal -> CANCELLED."""
    ts_ms = int(time.time() * 1000) if now_ms is None else int(now_ms)
    _expire_stale(conn, device_id, ts_ms)

    if not conn.in_transaction:
        conn.execute("BEGIN IMMEDIATE")

    row = conn.execute(
        "SELECT * FROM support_requests WHERE id = ? AND device_id = ?",
        (request_id, device_id),
    ).fetchone()
    if row is None:
        conn.commit()
        return None

    status = row["status"]
    if status == SupportRequestStatus.SENDING.value:
        conn.execute(
            """
            UPDATE support_requests
            SET status = ?, cancel_requested_at = ?, last_error = ?
            WHERE id = ? AND status = 'SENDING'
            """,
            (SupportRequestStatus.CANCEL_PENDING.value, ts_ms, "CANCEL_REQUESTED_WHILE_SENDING", request_id),
        )
    elif status == SupportRequestStatus.SENT.value:
        conn.execute(
            """
            UPDATE support_requests
            SET status = ?, cancel_requested_at = ?, last_error = ?
            WHERE id = ? AND status = 'SENT'
            """,
            (SupportRequestStatus.CANCELLED.value, ts_ms, "CANNOT_RECALL_TELEGRAM_MESSAGE", request_id),
        )
    elif status in _NON_TERMINAL and status != SupportRequestStatus.CANCEL_PENDING.value:
        conn.execute(
            """
            UPDATE support_requests
            SET status = ?, cancel_requested_at = ?
            WHERE id = ? AND status IN ('DRAFT', 'QUEUED', 'ACCEPTED', 'RETRYABLE_FAILED', 'DELIVERY_UNKNOWN', 'FAILED')
            """,
            (SupportRequestStatus.CANCELLED.value, ts_ms, request_id),
        )
    conn.commit()
    row = conn.execute("SELECT * FROM support_requests WHERE id = ?", (request_id,)).fetchone()
    return _row_to_dto(row)


def delete_support_history(conn: sqlite3.Connection, device_id: str) -> int:
    """Delete server-stored support requests & attempts belonging strictly to device_id."""
    conn.execute(
        "DELETE FROM support_request_attempts WHERE request_id IN (SELECT id FROM support_requests WHERE device_id = ?)",
        (device_id,),
    )
    cur = conn.execute("DELETE FROM support_requests WHERE device_id = ?", (device_id,))
    conn.commit()
    return int(cur.rowcount)


def _validate_telegram_supporter_action(
    conn: sqlite3.Connection,
    chat_id: int,
    request_id: str,
    now_ms: int | None = None,
) -> tuple[sqlite3.Row | None, sqlite3.Row | None, int, tuple[bool, str] | None]:
    ts_ms = int(time.time() * 1000) if now_ms is None else int(now_ms)
    row = conn.execute("SELECT * FROM support_requests WHERE id = ?", (request_id,)).fetchone()
    if row is None:
        return None, None, ts_ms, (False, "Không tìm thấy yêu cầu hỗ trợ.")

    device_id: str = row["device_id"]
    link = conn.execute(
        "SELECT child_name FROM links WHERE device_id = ? AND chat_id = ? AND COALESCE(status, 'ACTIVE') = 'ACTIVE'",
        (device_id, chat_id),
    ).fetchone()
    if link is None:
        return None, None, ts_ms, (False, "Bạn không có quyền xác nhận hoặc liên kết đã bị thu hồi.")

    keys = set(row.keys())
    intended_chat = row["recipient_chat_id"] if "recipient_chat_id" in keys else None
    if intended_chat is not None and int(intended_chat) != int(chat_id):
        return None, None, ts_ms, (False, "Yêu cầu này được gửi riêng cho một người hỗ trợ khác trong gia đình.")

    _, share_help = privacy.get_device_consent(conn, device_id)
    if not share_help:
        return None, None, ts_ms, (False, "Thiết bị đã tắt chia sẻ yêu cầu hỗ trợ.")

    status = row["status"]
    if status in (SupportRequestStatus.CANCELLED.value, SupportRequestStatus.CANCEL_PENDING.value):
        return None, None, ts_ms, (False, "Yêu cầu này đã bị hủy trước đó.")
    if status == SupportRequestStatus.EXPIRED.value or ts_ms > row["expires_at"]:
        if status in _NON_TERMINAL:
            conn.execute(
                "UPDATE support_requests SET status = ? WHERE id = ?",
                (SupportRequestStatus.EXPIRED.value, request_id),
            )
            conn.commit()
        return None, None, ts_ms, (False, "Yêu cầu đã hết hạn.")
    if status in (
        SupportRequestStatus.FAILED.value,
        SupportRequestStatus.RETRYABLE_FAILED.value,
        SupportRequestStatus.DELIVERY_UNKNOWN.value,
    ):
        return None, None, ts_ms, (False, "Yêu cầu chưa được giao hợp lệ nên không thể xác nhận.")
    return row, link, ts_ms, None


def acknowledge_from_telegram(
    conn: sqlite3.Connection,
    chat_id: int,
    actor_name: str,
    request_id: str,
    now_ms: int | None = None,
) -> tuple[bool, str]:
    """Validate exact target supporter identity, request delivery status & expiry before ACKNOWLEDGED."""
    row, link, ts_ms, err = _validate_telegram_supporter_action(conn, chat_id, request_id, now_ms=now_ms)
    if err is not None or row is None or link is None:
        return err or (False, "Không hợp lệ.")

    if row["status"] == SupportRequestStatus.ACKNOWLEDGED.value:
        return True, "Yêu cầu đã được xác nhận trước đó."

    clean_actor = actor_name.strip() or link["child_name"] or "Người hỗ trợ"
    conn.execute(
        """
        UPDATE support_requests
        SET status = ?, acknowledged_at = ?, acknowledged_by_chat_id = ?, acknowledged_by_name = ?
        WHERE id = ?
        """,
        (SupportRequestStatus.ACKNOWLEDGED.value, ts_ms, chat_id, clean_actor, request_id),
    )
    conn.commit()
    return True, f"Đã xác nhận đã xem ({clean_actor}). Hãy gọi lại cho người thân qua số quen thuộc để kiểm tra."


def record_supporter_response_from_telegram(
    conn: sqlite3.Connection,
    chat_id: int,
    actor_name: str,
    request_id: str,
    raw_code: str,
    note: str | None = None,
    now_ms: int | None = None,
) -> tuple[bool, str]:
    """Record structured supporter verification feedback from Telegram (never approves payments)."""
    code = _parse_response_code(raw_code)
    if code is None:
        return False, "Mã phản hồi không hợp lệ."

    row, link, ts_ms, err = _validate_telegram_supporter_action(conn, chat_id, request_id, now_ms=now_ms)
    if err is not None or row is None or link is None:
        return err or (False, "Không hợp lệ.")

    clean_actor = actor_name.strip() or link["child_name"] or "Người hỗ trợ"
    clean_note = privacy.redact_sensitive_text(note, max_len=140) if note else None

    conn.execute(
        """
        UPDATE support_requests
        SET status = ?,
            acknowledged_at = COALESCE(acknowledged_at, ?),
            acknowledged_by_chat_id = ?,
            acknowledged_by_name = ?,
            supporter_response_code = ?,
            supporter_responded_at = ?,
            supporter_note = COALESCE(?, supporter_note)
        WHERE id = ?
        """,
        (
            SupportRequestStatus.ACKNOWLEDGED.value,
            ts_ms,
            chat_id,
            clean_actor,
            code.value,
            ts_ms,
            clean_note,
            request_id,
        ),
    )
    conn.commit()
    return True, f"{clean_actor}: {_RESPONSE_TOASTS[code]}"


def list_supporter_inbox(conn: sqlite3.Connection, supporter_device_id: str) -> list[SupporterInboxItemDto]:
    """List minimized help requests targeted exclusively at an active in-app supporter link."""
    rows = conn.execute(
        """
        SELECT sr.*,
               COALESCE(NULLIF(d.parent_name, ''), 'Người thân') AS parent_name
        FROM support_requests sr
        JOIN links l
          ON l.device_id = sr.device_id
         AND COALESCE(l.status, 'ACTIVE') = 'ACTIVE'
         AND l.supporter_device_id = ?
        LEFT JOIN devices d ON d.id = sr.device_id
        WHERE COALESCE(d.share_help_requests, 1) = 1
          AND (
                sr.recipient_link_id = COALESCE(l.link_id, 'lnk_' || l.device_id || '_' || l.chat_id)
                OR (sr.recipient_link_id IS NULL AND sr.recipient_chat_id = l.chat_id)
              )
        ORDER BY sr.created_at DESC
        LIMIT 40
        """,
        (supporter_device_id,),
    ).fetchall()
    out: list[SupporterInboxItemDto] = []
    for r in rows:
        reasons = json.loads(r["reasons_json"] or "[]")
        dims = json.loads(r["verification_dimensions_json"] or "[]")
        out.append(
            SupporterInboxItemDto(
                id=str(r["id"]),
                parentDeviceId=str(r["device_id"]),
                parentName=str(r["parent_name"] or "Người thân"),
                situation=str(r["situation"]),
                reasons=[str(x) for x in reasons],
                status=str(r["status"]),
                createdAt=int(r["created_at"]),
                expiresAt=int(r["expires_at"]),
                requestKind=str(r["request_kind"] or "ALERT_SUMMARY"),
                verificationDimensions=[str(x) for x in dims],
                supporterResponseCode=r["supporter_response_code"],
                supporterRespondedAt=r["supporter_responded_at"],
                supporterNote=r["supporter_note"],
            )
        )
    return out


def respond_from_supporter_device(
    conn: sqlite3.Connection,
    supporter_device_id: str,
    request_id: str,
    response_code: SupporterResponseCode,
    note: str | None = None,
    now_ms: int | None = None,
) -> tuple[int, str, SupportRequestDto | None]:
    """Validate linked supporter device and persist structured verification response."""
    ts_ms = int(time.time() * 1000) if now_ms is None else int(now_ms)
    row = conn.execute("SELECT * FROM support_requests WHERE id = ?", (request_id,)).fetchone()
    if row is None:
        return 404, "Support request not found", None

    device_id: str = row["device_id"]
    link = conn.execute(
        """
        SELECT COALESCE(link_id, 'lnk_' || device_id || '_' || chat_id) AS lid, chat_id, child_name
        FROM links
        WHERE device_id = ?
          AND supporter_device_id = ?
          AND COALESCE(status, 'ACTIVE') = 'ACTIVE'
        """,
        (device_id, supporter_device_id),
    ).fetchone()
    if link is None:
        return 403, "Supporter device is not actively linked", None

    intended_link = row["recipient_link_id"]
    intended_chat = row["recipient_chat_id"]
    if (intended_link and intended_link != link["lid"]) or (intended_chat is not None and int(intended_chat) != int(link["chat_id"])):
        return 403, "Support request belongs to a different supporter", None

    _, share_help = privacy.get_device_consent(conn, device_id)
    if not share_help:
        return 403, "Parent disabled sharing help requests", None

    status = row["status"]
    if status in (SupportRequestStatus.CANCELLED.value, SupportRequestStatus.CANCEL_PENDING.value):
        return 409, "Support request was cancelled", None
    if status == SupportRequestStatus.EXPIRED.value or ts_ms > int(row["expires_at"]):
        if status in _NON_TERMINAL:
            conn.execute(
                "UPDATE support_requests SET status = ? WHERE id = ?",
                (SupportRequestStatus.EXPIRED.value, request_id),
            )
            conn.commit()
        return 409, "Support request has expired", None
    if status in (
        SupportRequestStatus.FAILED.value,
        SupportRequestStatus.RETRYABLE_FAILED.value,
        SupportRequestStatus.DELIVERY_UNKNOWN.value,
    ):
        return 409, "Support request was not delivered validly", None

    clean_actor = (link["child_name"] or "").strip() or "Người hỗ trợ"
    clean_note = privacy.redact_sensitive_text(note, max_len=140) if note else None

    conn.execute(
        """
        UPDATE support_requests
        SET status = ?,
            acknowledged_at = COALESCE(acknowledged_at, ?),
            acknowledged_by_chat_id = ?,
            acknowledged_by_name = ?,
            supporter_response_code = ?,
            supporter_responded_at = ?,
            supporter_note = COALESCE(?, supporter_note)
        WHERE id = ?
        """,
        (
            SupportRequestStatus.ACKNOWLEDGED.value,
            ts_ms,
            int(link["chat_id"]),
            clean_actor,
            response_code.value,
            ts_ms,
            clean_note,
            request_id,
        ),
    )
    conn.commit()
    updated = conn.execute("SELECT * FROM support_requests WHERE id = ?", (request_id,)).fetchone()
    return 200, _RESPONSE_TOASTS[response_code], _row_to_dto(updated)

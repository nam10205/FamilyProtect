import re
import sqlite3
from urllib.parse import urlparse

from app.models import Event, EventType

_URL_IN_TEXT_RE = re.compile(r"https?://[^\s<>\"'\[\]]+", re.IGNORECASE)
_OTP_CONTEXT_RE = re.compile(
    r"\b(?:m[aã]\s*(?:xác\s*thực|xac\s*thuc|xác\s*nhận|xac\s*nhan|otp|code)?|otp|passcode|pin)\b\s*(?:là|la|:|=|is)?\s*\d{4,8}\b",
    re.IGNORECASE,
)
_BANK_OR_CARD_RE = re.compile(r"(?<!\d)\d{10,19}(?!\d)")
_STANDALONE_OTP_RE = re.compile(r"(?<!\d)\d{6}(?!\d)")
_WHITESPACE_RE = re.compile(r"\s+")

_CALL_PHONE_EVENTS = frozenset({
    EventType.CALL_SOS,
    EventType.CALL_BURST,
    EventType.CALL_BLOCKED,
    EventType.COMBO_RISK,
})


def domain_only(raw_url: str | None) -> str | None:
    """Extract lowercase hostname without scheme, userinfo, port, path, query, or fragment."""
    if raw_url is None:
        return None
    raw = raw_url.strip().rstrip(".,;:!?)")
    if not raw or any(ch.isspace() for ch in raw):
        return None
    candidate = raw if "://" in raw else f"http://{raw}"
    parsed = urlparse(candidate)
    if parsed.scheme.lower() not in ("http", "https"):
        return None
    host = (parsed.hostname or "").lower().rstrip(".")
    if host.startswith("www."):
        host = host[4:]
    if "." not in host:
        return None
    return host


def redact_sensitive_text(raw: str, max_len: int = 160) -> str:
    """Strip full URL paths/queries to domain-only and redact OTPs and bank/card numbers."""
    trimmed = raw.strip()
    if not trimmed:
        return ""
    out = _URL_IN_TEXT_RE.sub(lambda m: domain_only(m.group(0)) or "[link]", trimmed)
    out = _OTP_CONTEXT_RE.sub("[OTP]", out)
    out = _BANK_OR_CARD_RE.sub("[STK]", out)
    out = _STANDALONE_OTP_RE.sub("[OTP]", out)
    out = _WHITESPACE_RE.sub(" ", out).strip()
    if len(out) <= max_len:
        return out
    return out[: max_len - 1].rstrip() + "…"


def sanitize_event(event: Event) -> Event:
    """Sanitize incoming event before storage or Telegram forwarding."""
    safe_phone = (
        event.phone.strip()
        if event.type in _CALL_PHONE_EVENTS and event.phone and event.phone.strip()
        else None
    )
    return event.model_copy(
        update={
            "title": redact_sensitive_text(event.title, max_len=120),
            "detail": redact_sensitive_text(event.detail, max_len=160),
            "url": domain_only(event.url),
            "phone": safe_phone,
        }
    )


def get_device_consent_state(conn: sqlite3.Connection, device_id: str) -> tuple[bool, bool, int]:
    """Return (share_alerts_enabled, share_help_requests_enabled, consent_version) for a device."""
    row = conn.execute(
        """
        SELECT COALESCE(share_alerts, 1) AS sa,
               COALESCE(share_help_requests, 1) AS sh,
               COALESCE(consent_version, 0) AS cv
        FROM devices WHERE id = ?
        """,
        (device_id,),
    ).fetchone()
    if row is None:
        return True, True, 0
    return bool(row["sa"]), bool(row["sh"]), int(row["cv"] or 0)


def get_device_consent(conn: sqlite3.Connection, device_id: str) -> tuple[bool, bool]:
    """Return (share_alerts_enabled, share_help_requests_enabled) for a device."""
    sa, sh, _ = get_device_consent_state(conn, device_id)
    return sa, sh


def set_device_consent(
    conn: sqlite3.Connection,
    device_id: str,
    share_alerts: bool,
    share_help_requests: bool,
    consent_version: int | None = None,
) -> tuple[bool, bool, int, bool]:
    """
    Persist sharing consent preferences with monotonic version protection.
    Returns (share_alerts, share_help_requests, authoritative_version, accepted).
    Stale older versions are ignored cleanly so offline toggles never get overwritten by older requests.
    """
    cur_sa, cur_sh, cur_cv = get_device_consent_state(conn, device_id)
    if consent_version is not None:
        if int(consent_version) < cur_cv:
            return cur_sa, cur_sh, cur_cv, False
        next_cv = max(cur_cv + 1, int(consent_version)) if int(consent_version) == cur_cv else int(consent_version)
    else:
        next_cv = cur_cv + 1

    conn.execute(
        """
        INSERT INTO devices (id, share_alerts, share_help_requests, consent_version)
        VALUES (?, ?, ?, ?)
        ON CONFLICT(id) DO UPDATE SET
            share_alerts = excluded.share_alerts,
            share_help_requests = excluded.share_help_requests,
            consent_version = excluded.consent_version
        """,
        (device_id, 1 if share_alerts else 0, 1 if share_help_requests else 0, next_cv),
    )
    conn.commit()
    return bool(share_alerts), bool(share_help_requests), next_cv, True


def has_active_link(conn: sqlite3.Connection, device_id: str) -> bool:
    """Return True if at least one ACTIVE Telegram chat is linked to device_id."""
    row = conn.execute(
        "SELECT 1 FROM links WHERE device_id = ? AND COALESCE(status, 'ACTIVE') = 'ACTIVE' LIMIT 1",
        (device_id,),
    ).fetchone()
    return row is not None

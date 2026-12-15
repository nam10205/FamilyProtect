import sqlite3
import time
import uuid
import zlib

from app.models import PairStatus, SupporterLinkDto, SupporterParentLinkDto

PAIR_CODE_TTL_SEC = 600
MAX_PAIR_ATTEMPTS = 5
ATTEMPT_WINDOW_SEC = 600


def register_code(
    conn: sqlite3.Connection,
    device_id: str,
    code: str,
    now: int | None = None,
    owner_name: str | None = None,
) -> int:
    """Register a single-use 6-digit pairing invite with a fixed 10-minute TTL."""
    ts = int(time.time()) if now is None else int(now)
    expires_at = ts + PAIR_CODE_TTL_SEC

    if not conn.in_transaction:
        conn.execute("BEGIN IMMEDIATE")
    conn.execute(
        "UPDATE pairing_invites SET consumed_at = ? WHERE device_id = ? AND consumed_at IS NULL",
        (ts, device_id),
    )
    conn.execute(
        "DELETE FROM pairing_invites WHERE code = ?",
        (code,),
    )
    conn.execute(
        """
        INSERT INTO pairing_invites (code, device_id, created_at, expires_at)
        VALUES (?, ?, ?, ?)
        """,
        (code, device_id, ts, expires_at),
    )
    conn.execute(
        "UPDATE devices SET pair_code = NULL, pair_code_at = NULL WHERE pair_code = ? AND id != ?",
        (code, device_id),
    )
    clean_owner = owner_name.strip()[:64] if owner_name and owner_name.strip() else None
    conn.execute(
        """
        INSERT INTO devices (id, pair_code, pair_code_at, parent_name) VALUES (?, ?, ?, ?)
        ON CONFLICT(id) DO UPDATE SET
            pair_code = excluded.pair_code,
            pair_code_at = excluded.pair_code_at,
            parent_name = COALESCE(excluded.parent_name, devices.parent_name)
        """,
        (device_id, code, ts, clean_owner),
    )
    conn.commit()
    return expires_at


def is_rate_limited(conn: sqlite3.Connection, chat_id: int, now: int | None = None) -> bool:
    """Return True if chat_id exceeded MAX_PAIR_ATTEMPTS failed tries within ATTEMPT_WINDOW_SEC."""
    ts = int(time.time()) if now is None else int(now)
    cutoff = ts - ATTEMPT_WINDOW_SEC
    row = conn.execute(
        """
        SELECT COUNT(*) AS cnt
        FROM pair_attempts
        WHERE chat_id = ? AND success = 0 AND attempted_at >= ?
        """,
        (chat_id, cutoff),
    ).fetchone()
    return (row["cnt"] if row is not None else 0) >= MAX_PAIR_ATTEMPTS


def _record_attempt(conn: sqlite3.Connection, chat_id: int, ts: int, success: bool) -> None:
    conn.execute(
        "INSERT INTO pair_attempts (chat_id, attempted_at, success) VALUES (?, ?, ?)",
        (chat_id, ts, 1 if success else 0),
    )


def link_chat(
    conn: sqlite3.Connection,
    code: str,
    chat_id: int,
    child_name: str,
    now: int | None = None,
    require_parent_confirm: bool = False,
) -> str | None:
    """Atomically consume an unexpired single-use pairing code and link chat_id to the device."""
    ts = int(time.time()) if now is None else int(now)
    if is_rate_limited(conn, chat_id, ts):
        return None

    if not conn.in_transaction:
        conn.execute("BEGIN IMMEDIATE")

    cur = conn.execute(
        """
        UPDATE pairing_invites
        SET consumed_at = ?, claimed_by_chat_id = ?, claimed_by_name = ?
        WHERE code = ? AND consumed_at IS NULL AND expires_at >= ?
        """,
        (ts, chat_id, child_name, code, ts),
    )
    if cur.rowcount != 1:
        _record_attempt(conn, chat_id, ts, success=False)
        conn.commit()
        return None

    row = conn.execute(
        "SELECT device_id FROM pairing_invites WHERE code = ?",
        (code,),
    ).fetchone()
    if row is None:
        _record_attempt(conn, chat_id, ts, success=False)
        conn.commit()
        return None

    device_id: str = row["device_id"]
    link_status = "PENDING_CONFIRM" if require_parent_confirm else "ACTIVE"
    existing_link = conn.execute(
        "SELECT link_id FROM links WHERE device_id = ? AND chat_id = ?",
        (device_id, chat_id),
    ).fetchone()
    link_id = (
        existing_link["link_id"]
        if existing_link is not None and existing_link["link_id"]
        else f"lnk_{uuid.uuid4().hex[:12]}"
    )
    conn.execute(
        """
        INSERT INTO links (device_id, chat_id, child_name, status, created_at, link_id, revoked_at)
        VALUES (?, ?, ?, ?, ?, ?, NULL)
        ON CONFLICT(device_id, chat_id) DO UPDATE SET
            child_name = excluded.child_name,
            status = excluded.status,
            created_at = excluded.created_at,
            link_id = COALESCE(links.link_id, excluded.link_id),
            revoked_at = NULL
        """,
        (device_id, chat_id, child_name, link_status, ts, link_id),
    )
    conn.execute(
        "UPDATE devices SET pair_code = NULL, pair_code_at = NULL WHERE id = ?",
        (device_id,),
    )
    _record_attempt(conn, chat_id, ts, success=True)
    conn.commit()
    return device_id


def confirm_pending_link(
    conn: sqlite3.Connection,
    device_id: str,
    chat_id: int | None = None,
) -> str | None:
    """Promote a pending supporter link to ACTIVE upon parent confirmation."""
    if chat_id is not None:
        row = conn.execute(
            "SELECT chat_id, child_name FROM links WHERE device_id = ? AND chat_id = ? AND status = 'PENDING_CONFIRM'",
            (device_id, chat_id),
        ).fetchone()
    else:
        row = conn.execute(
            "SELECT chat_id, child_name FROM links WHERE device_id = ? AND status = 'PENDING_CONFIRM' ORDER BY rowid DESC LIMIT 1",
            (device_id,),
        ).fetchone()
    if row is None:
        return None
    conn.execute(
        "UPDATE links SET status = 'ACTIVE' WHERE device_id = ? AND chat_id = ?",
        (device_id, row["chat_id"]),
    )
    conn.commit()
    return row["child_name"]


def reject_pending_link(
    conn: sqlite3.Connection,
    device_id: str,
    chat_id: int | None = None,
) -> int:
    """Reject and delete pending supporter confirmation(s) for device_id."""
    if chat_id is not None:
        cur = conn.execute(
            "DELETE FROM links WHERE device_id = ? AND chat_id = ? AND status = 'PENDING_CONFIRM'",
            (device_id, chat_id),
        )
    else:
        cur = conn.execute(
            "DELETE FROM links WHERE device_id = ? AND status = 'PENDING_CONFIRM'",
            (device_id,),
        )
    conn.commit()
    return cur.rowcount if cur.rowcount is not None and cur.rowcount >= 0 else 0


def _synthetic_app_chat_id(supporter_device_id: str) -> int:
    """Deterministic negative chat_id so native in-app supporter links never collide with Telegram chat IDs."""
    return -(zlib.crc32(supporter_device_id.encode("utf-8")) & 0x7FFFFFFF) - 1


def claim_code_for_supporter_device(
    conn: sqlite3.Connection,
    code: str,
    supporter_device_id: str,
    supporter_name: str,
    now: int | None = None,
) -> SupporterParentLinkDto | None:
    """Atomically claim a 6-digit invite code from an in-app supporter device."""
    ts = int(time.time()) if now is None else int(now)
    synthetic_chat_id = _synthetic_app_chat_id(supporter_device_id)
    if is_rate_limited(conn, synthetic_chat_id, ts):
        return None

    clean_name = supporter_name.strip()[:64] or "Người hỗ trợ"
    if not conn.in_transaction:
        conn.execute("BEGIN IMMEDIATE")

    cur = conn.execute(
        """
        UPDATE pairing_invites
        SET consumed_at = ?, claimed_by_chat_id = ?, claimed_by_name = ?
        WHERE code = ? AND consumed_at IS NULL AND expires_at >= ?
        """,
        (ts, synthetic_chat_id, clean_name, code, ts),
    )
    if cur.rowcount != 1:
        _record_attempt(conn, synthetic_chat_id, ts, success=False)
        conn.commit()
        return None

    row = conn.execute(
        "SELECT device_id FROM pairing_invites WHERE code = ?",
        (code,),
    ).fetchone()
    if row is None:
        _record_attempt(conn, synthetic_chat_id, ts, success=False)
        conn.commit()
        return None

    parent_device_id: str = row["device_id"]
    if parent_device_id == supporter_device_id:
        conn.rollback()
        return None

    existing_link = conn.execute(
        "SELECT link_id FROM links WHERE device_id = ? AND supporter_device_id = ?",
        (parent_device_id, supporter_device_id),
    ).fetchone()
    link_id = (
        existing_link["link_id"]
        if existing_link is not None and existing_link["link_id"]
        else f"lnk_{uuid.uuid4().hex[:12]}"
    )
    conn.execute(
        """
        INSERT INTO links (device_id, chat_id, child_name, status, created_at, link_id, revoked_at, supporter_device_id, channel)
        VALUES (?, ?, ?, 'ACTIVE', ?, ?, NULL, ?, 'APP')
        ON CONFLICT(device_id, chat_id) DO UPDATE SET
            child_name = excluded.child_name,
            status = 'ACTIVE',
            created_at = excluded.created_at,
            link_id = COALESCE(links.link_id, excluded.link_id),
            revoked_at = NULL,
            supporter_device_id = excluded.supporter_device_id,
            channel = 'APP'
        """,
        (parent_device_id, synthetic_chat_id, clean_name, ts, link_id, supporter_device_id),
    )
    conn.execute(
        "UPDATE devices SET pair_code = NULL, pair_code_at = NULL WHERE id = ?",
        (parent_device_id,),
    )
    _record_attempt(conn, synthetic_chat_id, ts, success=True)
    dev_row = conn.execute("SELECT parent_name FROM devices WHERE id = ?", (parent_device_id,)).fetchone()
    conn.commit()
    return SupporterParentLinkDto(
        linkId=link_id,
        parentDeviceId=parent_device_id,
        parentName=(dev_row["parent_name"] if dev_row is not None and dev_row["parent_name"] else "") or "Người thân",
        status="ACTIVE",
        createdAt=ts,
    )


def list_supporter_parents(conn: sqlite3.Connection, supporter_device_id: str) -> list[SupporterParentLinkDto]:
    """List parents currently connected to this in-app supporter device."""
    rows = conn.execute(
        """
        SELECT COALESCE(l.link_id, 'lnk_' || l.device_id || '_' || l.chat_id) AS lid,
               l.device_id AS parent_device_id,
               COALESCE(NULLIF(d.parent_name, ''), 'Người thân') AS parent_name,
               COALESCE(l.status, 'ACTIVE') AS status,
               l.created_at AS created_at
        FROM links l
        LEFT JOIN devices d ON d.id = l.device_id
        WHERE l.supporter_device_id = ? AND COALESCE(l.status, 'ACTIVE') = 'ACTIVE'
        ORDER BY l.rowid DESC
        """,
        (supporter_device_id,),
    ).fetchall()
    return [
        SupporterParentLinkDto(
            linkId=str(r["lid"]),
            parentDeviceId=str(r["parent_device_id"]),
            parentName=str(r["parent_name"] or "Người thân"),
            status=str(r["status"]),
            createdAt=r["created_at"],
        )
        for r in rows
    ]


def list_links(conn: sqlite3.Connection, device_id: str) -> list[SupporterLinkDto]:
    """Return active linked supporters with stable linkId identifiers."""
    rows = conn.execute(
        """
        SELECT COALESCE(link_id, 'lnk_' || device_id || '_' || chat_id) AS lid,
               chat_id,
               child_name,
               COALESCE(status, 'ACTIVE') AS status,
               created_at,
               COALESCE(channel, 'TELEGRAM') AS channel,
               supporter_device_id
        FROM links
        WHERE device_id = ? AND COALESCE(status, 'ACTIVE') = 'ACTIVE'
        ORDER BY rowid ASC
        """,
        (device_id,),
    ).fetchall()
    return [
        SupporterLinkDto(
            linkId=str(r["lid"]),
            chatId=int(r["chat_id"]),
            childName=r["child_name"] or "",
            status=str(r["status"]),
            createdAt=r["created_at"],
            channel=str(r["channel"] or "TELEGRAM"),
            supporterDeviceId=r["supporter_device_id"],
        )
        for r in rows
    ]


def pair_status(conn: sqlite3.Connection, device_id: str, now: int | None = None) -> PairStatus:
    """Return active/pending pairing state without extending pairing invite TTL."""
    ts = int(time.time()) if now is None else int(now)

    active_links = list_links(conn, device_id)
    if active_links:
        return PairStatus(paired=True, childName=active_links[0].childName, activeLinks=active_links)

    pending = conn.execute(
        "SELECT chat_id, child_name FROM links WHERE device_id = ? AND status = 'PENDING_CONFIRM' ORDER BY rowid DESC LIMIT 1",
        (device_id,),
    ).fetchone()
    if pending is not None:
        return PairStatus(
            paired=False,
            childName=None,
            pendingConfirm=True,
            pendingSupporterName=pending["child_name"],
            pendingChatId=pending["chat_id"],
        )

    invite = conn.execute(
        """
        SELECT expires_at
        FROM pairing_invites
        WHERE device_id = ? AND consumed_at IS NULL AND expires_at >= ?
        ORDER BY created_at DESC LIMIT 1
        """,
        (device_id, ts),
    ).fetchone()
    return PairStatus(
        paired=False,
        childName=None,
        expiresAt=invite["expires_at"] if invite is not None else None,
    )


def revoke_device_links(conn: sqlite3.Connection, device_id: str, now: int | None = None) -> int:
    """Revoke all links, invalidate pending invites, and cancel open support requests for device_id."""
    ts = int(time.time()) if now is None else int(now)
    cur = conn.execute("DELETE FROM links WHERE device_id = ?", (device_id,))
    revoked = cur.rowcount if cur.rowcount is not None and cur.rowcount >= 0 else 0
    conn.execute(
        "UPDATE pairing_invites SET consumed_at = ? WHERE device_id = ? AND consumed_at IS NULL",
        (ts, device_id),
    )
    conn.execute(
        "UPDATE devices SET pair_code = NULL, pair_code_at = NULL, lost_notified = 0 WHERE id = ?",
        (device_id,),
    )
    conn.execute(
        "UPDATE support_requests SET status = 'CANCEL_PENDING', cancel_requested_at = ? WHERE device_id = ? AND status = 'SENDING'",
        (ts, device_id),
    )
    conn.execute(
        "UPDATE support_requests SET status = 'CANCELLED', cancel_requested_at = ? WHERE device_id = ? AND status IN ('DRAFT', 'QUEUED', 'ACCEPTED', 'SENT', 'RETRYABLE_FAILED', 'DELIVERY_UNKNOWN', 'FAILED')",
        (ts, device_id),
    )
    conn.commit()
    return revoked

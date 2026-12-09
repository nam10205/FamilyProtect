import sqlite3
import time

from app.models import PairStatus

PAIR_CODE_TTL_SEC = 1800


def register_code(
    conn: sqlite3.Connection,
    device_id: str,
    code: str,
    now: int | None = None,
) -> None:
    """Register or overwrite the 6-digit pairing code and timestamp for a parent device."""
    ts = int(time.time()) if now is None else int(now)
    conn.execute(
        "UPDATE devices SET pair_code = NULL, pair_code_at = NULL WHERE pair_code = ? AND id != ?",
        (code, device_id),
    )
    conn.execute(
        """
        INSERT INTO devices (id, pair_code, pair_code_at) VALUES (?, ?, ?)
        ON CONFLICT(id) DO UPDATE SET pair_code = excluded.pair_code, pair_code_at = excluded.pair_code_at
        """,
        (device_id, code, ts),
    )
    conn.commit()


def link_chat(
    conn: sqlite3.Connection,
    code: str,
    chat_id: int,
    child_name: str,
    now: int | None = None,
) -> str | None:
    """Link a Telegram chat to the device matching an unexpired 6-digit code."""
    ts = int(time.time()) if now is None else int(now)
    row = conn.execute(
        "SELECT id, pair_code_at FROM devices WHERE pair_code = ?",
        (code,),
    ).fetchone()
    if row is None:
        return None
    pair_code_at = row["pair_code_at"]
    if pair_code_at is None or ts - pair_code_at > PAIR_CODE_TTL_SEC:
        return None
    device_id: str = row["id"]
    conn.execute(
        """
        INSERT INTO links (device_id, chat_id, child_name) VALUES (?, ?, ?)
        ON CONFLICT(device_id, chat_id) DO UPDATE SET child_name = excluded.child_name
        """,
        (device_id, chat_id, child_name),
    )
    conn.commit()
    return device_id


def pair_status(conn: sqlite3.Connection, device_id: str, now: int | None = None) -> PairStatus:
    """Return whether the device has at least one linked Telegram chat.

    While the device is still unpaired, each poll refreshes its code's timestamp: the app
    keeps showing the same code for as long as the pairing screen stays open.
    """
    row = conn.execute(
        "SELECT child_name FROM links WHERE device_id = ? ORDER BY rowid ASC LIMIT 1",
        (device_id,),
    ).fetchone()
    if row is None:
        ts = int(time.time()) if now is None else int(now)
        conn.execute(
            "UPDATE devices SET pair_code_at = ? WHERE id = ? AND pair_code IS NOT NULL",
            (ts, device_id),
        )
        conn.commit()
        return PairStatus(paired=False, childName=None)
    return PairStatus(paired=True, childName=row["child_name"])

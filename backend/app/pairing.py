import sqlite3

from app.models import PairStatus


def register_code(conn: sqlite3.Connection, device_id: str, code: str) -> None:
    """Register or overwrite the 6-digit pairing code for a parent device."""
    conn.execute(
        """
        INSERT INTO devices (id, pair_code) VALUES (?, ?)
        ON CONFLICT(id) DO UPDATE SET pair_code = excluded.pair_code
        """,
        (device_id, code),
    )
    conn.commit()


def link_chat(conn: sqlite3.Connection, code: str, chat_id: int, child_name: str) -> str | None:
    """Link a Telegram chat to the device matching the 6-digit code."""
    row = conn.execute("SELECT id FROM devices WHERE pair_code = ?", (code,)).fetchone()
    if row is None:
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


def pair_status(conn: sqlite3.Connection, device_id: str) -> PairStatus:
    """Return whether the device has at least one linked Telegram chat."""
    row = conn.execute(
        "SELECT child_name FROM links WHERE device_id = ? ORDER BY rowid ASC LIMIT 1",
        (device_id,),
    ).fetchone()
    if row is None:
        return PairStatus(paired=False, childName=None)
    return PairStatus(paired=True, childName=row["child_name"])

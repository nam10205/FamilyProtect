import sqlite3

from app.models import WeeklyReport

CALL_TYPES = ("CALL_BLOCKED", "CALL_SOS", "CALL_BURST", "COMBO_RISK")


def weekly(conn: sqlite3.Connection, device_id: str, now: int) -> WeeklyReport:
    """Aggregate event counts for the last 7 days (now in epoch seconds) for one device."""
    cutoff_ms = (now - 7 * 86400) * 1000
    rows = conn.execute(
        "SELECT type, COUNT(*) AS cnt FROM events WHERE device_id = ? AND time >= ? GROUP BY type",
        (device_id, cutoff_ms),
    ).fetchall()
    counts = {r["type"]: int(r["cnt"]) for r in rows}

    return WeeklyReport(
        linksBlocked=counts.get("LINK_BLOCKED", 0),
        callsFiltered=sum(counts.get(t, 0) for t in CALL_TYPES),
        messagesFlagged=counts.get("MSG_SCAM", 0),
        sos=counts.get("CALL_SOS", 0),
    )

import asyncio
import logging
import sqlite3
import time
import uuid

from app.models import Event, EventType, Severity
from app.notifier import Notifier, notify_device

logger = logging.getLogger(__name__)

HEARTBEAT_LOST_TITLE = "Máy của bố/mẹ mất kết nối, có thể app đã bị gỡ hoặc tắt"


def touch(conn: sqlite3.Connection, device_id: str, now: int) -> None:
    """Update last_seen timestamp (epoch seconds) and reset lost_notified flag."""
    conn.execute(
        """
        INSERT INTO devices (id, last_seen, lost_notified) VALUES (?, ?, 0)
        ON CONFLICT(id) DO UPDATE SET last_seen = excluded.last_seen, lost_notified = 0
        """,
        (device_id, now),
    )
    conn.commit()


async def check_lost(
    conn: sqlite3.Connection,
    notifier: Notifier | None,
    now: int,
    timeout_sec: int,
) -> list[str]:
    """Detect paired devices silent longer than timeout_sec and send a one-time alert."""
    cutoff = now - timeout_sec
    rows = conn.execute(
        """
        SELECT d.id
        FROM devices d
        WHERE d.last_seen IS NOT NULL
          AND d.last_seen < ?
          AND d.lost_notified = 0
          AND COALESCE(d.share_alerts, 1) = 1
          AND EXISTS (SELECT 1 FROM links l WHERE l.device_id = d.id AND COALESCE(l.status, 'ACTIVE') = 'ACTIVE')
        """,
        (cutoff,),
    ).fetchall()

    reported: list[str] = []
    for row in rows:
        dev_id: str = row["id"]
        ev = Event(
            id=str(uuid.uuid4()),
            time=now * 1000,
            type=EventType.HEARTBEAT_LOST,
            severity=Severity.WARN,
            title=HEARTBEAT_LOST_TITLE,
        )
        conn.execute(
            """
            INSERT INTO events (id, device_id, time, type, severity, title, detail, phone, url, pkg)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """,
            (
                ev.id,
                dev_id,
                ev.time,
                ev.type.value,
                ev.severity.value,
                ev.title,
                ev.detail,
                ev.phone,
                ev.url,
                ev.pkg,
            ),
        )
        conn.execute("UPDATE devices SET lost_notified = 1 WHERE id = ?", (dev_id,))
        conn.commit()
        await notify_device(conn, notifier, dev_id, ev)
        reported.append(dev_id)

    return reported


async def run_heartbeat_loop(
    conn: sqlite3.Connection,
    notifier: Notifier | None,
    timeout_sec: int,
    interval_sec: int = 30,
) -> None:
    """Periodically check for devices that missed heartbeats until cancelled."""
    while True:
        await asyncio.sleep(interval_sec)
        try:
            await check_lost(conn, notifier, int(time.time()), timeout_sec)
        except Exception as exc:
            logger.warning("Heartbeat check loop error: %s", exc)

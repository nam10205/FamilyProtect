import sqlite3
from pathlib import Path

from app.models import BlocklistDelta

DEFAULT_SEED_PATH = Path(__file__).resolve().parent.parent / "data" / "seed.txt"


def normalize(domain: str) -> str | None:
    """Normalize a domain string or return None if invalid/comment/localhost."""
    d = domain.strip().lower()
    if not d or d.startswith("#") or " " in d or "/" in d:
        return None
    if d.startswith("www."):
        d = d[4:]
    d = d.rstrip(".")
    if not d or "." not in d:
        return None
    return d


def add_domains(conn: sqlite3.Connection, domains: list[str], version: int) -> int:
    """Insert or re-activate normalized domains at the given version; return count of changes."""
    added = 0
    for raw in domains:
        d = normalize(raw)
        if not d:
            continue
        cur = conn.execute(
            "UPDATE blocklist SET version = ?, removed = 0 WHERE domain = ? AND removed = 1",
            (version, d),
        )
        if cur.rowcount == 0:
            cur = conn.execute(
                "INSERT OR IGNORE INTO blocklist (domain, version, removed) VALUES (?, ?, 0)",
                (d, version),
            )
        added += cur.rowcount
    conn.commit()
    return added


def remove_domains(conn: sqlite3.Connection, domains: list[str], version: int) -> int:
    """Mark normalized domains as removed at the given version."""
    removed = 0
    for raw in domains:
        d = normalize(raw)
        if not d:
            continue
        cur = conn.execute(
            """
            INSERT INTO blocklist (domain, version, removed) VALUES (?, ?, 1)
            ON CONFLICT(domain) DO UPDATE SET version = excluded.version, removed = 1
            """,
            (d, version),
        )
        removed += cur.rowcount
    conn.commit()
    return removed


def current_version(conn: sqlite3.Connection) -> int:
    """Return the highest version present in blocklist, or 0 if empty."""
    row = conn.execute("SELECT COALESCE(MAX(version), 0) AS v FROM blocklist").fetchone()
    return int(row["v"])


def delta(conn: sqlite3.Connection, since: int) -> BlocklistDelta:
    """Compute added and removed domains since a client version."""
    ver = current_version(conn)
    add_rows = conn.execute(
        "SELECT domain FROM blocklist WHERE removed = 0 AND version > ? ORDER BY domain ASC",
        (since,),
    ).fetchall()
    add = [r["domain"] for r in add_rows]

    if since <= 0:
        remove: list[str] = []
    else:
        rem_rows = conn.execute(
            "SELECT domain FROM blocklist WHERE removed = 1 AND version > ? ORDER BY domain ASC",
            (since,),
        ).fetchall()
        remove = [r["domain"] for r in rem_rows]

    return BlocklistDelta(version=ver, add=add, remove=remove)


def load_seed_if_empty(conn: sqlite3.Connection, seed_path: Path = DEFAULT_SEED_PATH) -> int:
    """Load seed domains at version 1 if the blocklist table is empty."""
    count = conn.execute("SELECT COUNT(*) FROM blocklist").fetchone()[0]
    if count > 0 or not seed_path.exists():
        return 0
    lines = seed_path.read_text(encoding="utf-8").splitlines()
    return add_domains(conn, lines, version=1)

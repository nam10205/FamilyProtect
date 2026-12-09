import sqlite3


def normalize(domain: str) -> str | None:
    """Normalize a domain string or return None if invalid/comment/localhost."""
    d = domain.strip().lower()
    if not d or d.startswith("#"):
        return None
    if d.startswith("www."):
        d = d[4:]
    d = d.rstrip(".")
    if not d or "." not in d:
        return None
    return d


def add_domains(conn: sqlite3.Connection, domains: list[str], version: int) -> int:
    """Insert or re-activate normalized domains at the given blocklist version."""
    added = 0
    for raw in domains:
        d = normalize(raw)
        if not d:
            continue
        cur = conn.execute(
            """
            INSERT INTO blocklist (domain, version, removed) VALUES (?, ?, 0)
            ON CONFLICT(domain) DO UPDATE SET
                version = CASE WHEN blocklist.removed = 1 THEN excluded.version ELSE blocklist.version END,
                removed = 0
            """,
            (d, version),
        )
        added += cur.rowcount
    conn.commit()
    return added

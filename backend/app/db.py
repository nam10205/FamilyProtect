import sqlite3


def connect(path: str) -> sqlite3.Connection:
    """Open a SQLite connection configured for concurrent FastAPI access."""
    conn = sqlite3.connect(path, check_same_thread=False)
    conn.row_factory = sqlite3.Row
    return conn


def init(conn: sqlite3.Connection) -> None:
    """Create all required tables if they do not yet exist."""
    conn.executescript(
        """
        CREATE TABLE IF NOT EXISTS devices (
            id TEXT PRIMARY KEY,
            pair_code TEXT,
            pair_code_at INTEGER,
            last_seen INTEGER,
            lost_notified INTEGER DEFAULT 0
        );
        CREATE TABLE IF NOT EXISTS links (
            device_id TEXT,
            chat_id INTEGER,
            child_name TEXT,
            PRIMARY KEY (device_id, chat_id)
        );
        CREATE TABLE IF NOT EXISTS events (
            id TEXT PRIMARY KEY,
            device_id TEXT,
            time INTEGER,
            type TEXT,
            severity TEXT,
            title TEXT,
            detail TEXT,
            phone TEXT,
            url TEXT,
            pkg TEXT
        );
        CREATE TABLE IF NOT EXISTS blocklist (
            domain TEXT PRIMARY KEY,
            version INTEGER,
            removed INTEGER DEFAULT 0
        );
        """
    )
    cols = {row[1] for row in conn.execute("PRAGMA table_info(devices)").fetchall()}
    if "pair_code_at" not in cols:
        conn.execute("ALTER TABLE devices ADD COLUMN pair_code_at INTEGER")
    conn.commit()

import sqlite3


def connect(path: str) -> sqlite3.Connection:
    """Open a SQLite connection configured for concurrent FastAPI access."""
    conn = sqlite3.connect(path, check_same_thread=False, timeout=10.0)
    conn.row_factory = sqlite3.Row
    conn.execute("PRAGMA busy_timeout=5000")
    return conn


def init(conn: sqlite3.Connection) -> None:
    """Create all required tables and idempotent schema migrations."""
    conn.executescript(
        """
        CREATE TABLE IF NOT EXISTS devices (
            id TEXT PRIMARY KEY,
            pair_code TEXT,
            pair_code_at INTEGER,
            last_seen INTEGER,
            lost_notified INTEGER DEFAULT 0,
            share_alerts INTEGER DEFAULT 1,
            share_help_requests INTEGER DEFAULT 1,
            consent_version INTEGER DEFAULT 0,
            device_secret_hash TEXT,
            token_version INTEGER DEFAULT 1,
            user_id TEXT
        );
        CREATE TABLE IF NOT EXISTS links (
            device_id TEXT,
            chat_id INTEGER,
            child_name TEXT,
            status TEXT DEFAULT 'ACTIVE',
            created_at INTEGER,
            link_id TEXT,
            revoked_at INTEGER,
            PRIMARY KEY (device_id, chat_id)
        );
        CREATE TABLE IF NOT EXISTS pairing_invites (
            code TEXT PRIMARY KEY,
            device_id TEXT NOT NULL,
            created_at INTEGER NOT NULL,
            expires_at INTEGER NOT NULL,
            consumed_at INTEGER,
            claimed_by_chat_id INTEGER,
            claimed_by_name TEXT
        );
        CREATE TABLE IF NOT EXISTS pair_attempts (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            chat_id INTEGER NOT NULL,
            attempted_at INTEGER NOT NULL,
            success INTEGER NOT NULL
        );
        CREATE TABLE IF NOT EXISTS support_requests (
            id TEXT PRIMARY KEY,
            device_id TEXT NOT NULL,
            idempotency_key TEXT NOT NULL,
            recipient_name TEXT,
            recipient_link_id TEXT,
            recipient_chat_id INTEGER,
            situation TEXT NOT NULL,
            reasons_json TEXT NOT NULL,
            status TEXT NOT NULL,
            created_at INTEGER NOT NULL,
            expires_at INTEGER NOT NULL,
            sent_at INTEGER,
            acknowledged_at INTEGER,
            acknowledged_by_chat_id INTEGER,
            acknowledged_by_name TEXT,
            last_attempt_id TEXT,
            provider_message_id TEXT,
            attempt_count INTEGER DEFAULT 0,
            last_error TEXT,
            delivery_expires_at INTEGER,
            cancel_requested_at INTEGER,
            request_kind TEXT DEFAULT 'ALERT_SUMMARY',
            verification_dimensions_json TEXT DEFAULT '[]',
            supporter_response_code TEXT,
            supporter_responded_at INTEGER,
            supporter_note TEXT,
            fallback_link_id TEXT,
            escalated_from_request_id TEXT,
            UNIQUE(device_id, idempotency_key)
        );
        CREATE TABLE IF NOT EXISTS support_request_attempts (
            attempt_id TEXT PRIMARY KEY,
            request_id TEXT NOT NULL,
            attempt_no INTEGER NOT NULL,
            started_at INTEGER NOT NULL,
            finished_at INTEGER,
            outcome TEXT NOT NULL,
            provider_message_id TEXT,
            error_code TEXT,
            error_detail TEXT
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
    dev_cols = {row[1] for row in conn.execute("PRAGMA table_info(devices)").fetchall()}
    if "pair_code_at" not in dev_cols:
        conn.execute("ALTER TABLE devices ADD COLUMN pair_code_at INTEGER")
    if "parent_name" not in dev_cols:
        conn.execute("ALTER TABLE devices ADD COLUMN parent_name TEXT")
    if "share_alerts" not in dev_cols:
        conn.execute("ALTER TABLE devices ADD COLUMN share_alerts INTEGER DEFAULT 1")
    if "share_help_requests" not in dev_cols:
        conn.execute("ALTER TABLE devices ADD COLUMN share_help_requests INTEGER DEFAULT 1")
    if "consent_version" not in dev_cols:
        conn.execute("ALTER TABLE devices ADD COLUMN consent_version INTEGER DEFAULT 0")
    if "device_secret_hash" not in dev_cols:
        conn.execute("ALTER TABLE devices ADD COLUMN device_secret_hash TEXT")
    if "token_version" not in dev_cols:
        conn.execute("ALTER TABLE devices ADD COLUMN token_version INTEGER DEFAULT 1")
    if "user_id" not in dev_cols:
        conn.execute("ALTER TABLE devices ADD COLUMN user_id TEXT")

    link_cols = {row[1] for row in conn.execute("PRAGMA table_info(links)").fetchall()}
    if "status" not in link_cols:
        conn.execute("ALTER TABLE links ADD COLUMN status TEXT DEFAULT 'ACTIVE'")
    if "created_at" not in link_cols:
        conn.execute("ALTER TABLE links ADD COLUMN created_at INTEGER")
    if "link_id" not in link_cols:
        conn.execute("ALTER TABLE links ADD COLUMN link_id TEXT")
    if "revoked_at" not in link_cols:
        conn.execute("ALTER TABLE links ADD COLUMN revoked_at INTEGER")
    if "supporter_device_id" not in link_cols:
        conn.execute("ALTER TABLE links ADD COLUMN supporter_device_id TEXT")
    if "channel" not in link_cols:
        conn.execute("ALTER TABLE links ADD COLUMN channel TEXT DEFAULT 'TELEGRAM'")

    sr_cols = {row[1] for row in conn.execute("PRAGMA table_info(support_requests)").fetchall()}
    for col_name, col_def in (
        ("recipient_link_id", "TEXT"),
        ("recipient_chat_id", "INTEGER"),
        ("last_attempt_id", "TEXT"),
        ("provider_message_id", "TEXT"),
        ("attempt_count", "INTEGER DEFAULT 0"),
        ("last_error", "TEXT"),
        ("delivery_expires_at", "INTEGER"),
        ("cancel_requested_at", "INTEGER"),
        ("request_kind", "TEXT DEFAULT 'ALERT_SUMMARY'"),
        ("verification_dimensions_json", "TEXT DEFAULT '[]'"),
        ("supporter_response_code", "TEXT"),
        ("supporter_responded_at", "INTEGER"),
        ("supporter_note", "TEXT"),
        ("fallback_link_id", "TEXT"),
        ("escalated_from_request_id", "TEXT"),
    ):
        if col_name not in sr_cols:
            conn.execute(f"ALTER TABLE support_requests ADD COLUMN {col_name} {col_def}")

    # Deterministic backfill of link_id for any legacy pre-migration rows
    conn.execute(
        "UPDATE links SET link_id = 'lnk_' || device_id || '_' || chat_id WHERE link_id IS NULL OR link_id = ''"
    )
    conn.commit()

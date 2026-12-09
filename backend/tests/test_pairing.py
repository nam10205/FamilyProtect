import time

from app import db
from app.bot import handle_start
from app.pairing import PAIR_CODE_TTL_SEC, link_chat, pair_status, register_code


def test_pair_flow(client, conn):
    h = {"X-Device-Id": "dev-1"}
    assert client.post("/pair", json={"code": "123456"}, headers=h).json() == {"ok": True}
    assert client.get("/pair/status", headers=h).json() == {"paired": False, "childName": None}
    assert link_chat(conn, "123456", 999, "Lan") == "dev-1"
    assert client.get("/pair/status", headers=h).json() == {"paired": True, "childName": "Lan"}


def test_code_must_be_six_digits(client):
    assert client.post("/pair", json={"code": "12ab"}, headers={"X-Device-Id": "d"}).status_code == 422


async def test_start_with_bad_code(conn):
    assert "Mã không đúng" in await handle_start(conn, 1, "Lan", ["000000"])
    assert "Mã không đúng" in await handle_start(conn, 1, "Lan", [])


async def test_start_links_chat(conn):
    register_code(conn, "dev-2", "654321")
    assert "Đã kết nối" in await handle_start(conn, 7, "Minh", ["654321"])


def test_re_register_code_overwrites_and_allows_multiple_chats(conn):
    register_code(conn, "dev-3", "111111")
    register_code(conn, "dev-3", "222222")
    assert link_chat(conn, "111111", 10, "A") is None
    assert link_chat(conn, "222222", 10, "A") == "dev-3"
    assert link_chat(conn, "222222", 20, "B") == "dev-3"


def test_pair_code_expires_after_30_minutes(conn):
    assert PAIR_CODE_TTL_SEC == 1800
    register_code(conn, "dev-ttl", "334455", now=1_000_000)
    assert link_chat(conn, "334455", 10, "Lan", now=1_000_000 + PAIR_CODE_TTL_SEC) == "dev-ttl"
    assert link_chat(conn, "334455", 20, "Minh", now=1_000_000 + PAIR_CODE_TTL_SEC) == "dev-ttl"
    assert link_chat(conn, "334455", 30, "An", now=1_000_000 + PAIR_CODE_TTL_SEC + 1) is None


async def test_start_rejects_expired_code(conn):
    register_code(conn, "dev-exp", "445566", now=int(time.time()) - PAIR_CODE_TTL_SEC - 1)
    assert "Mã không đúng" in await handle_start(conn, 99, "Guest", ["445566"])


def test_db_init_migrates_pair_code_at(tmp_path):
    legacy_conn = db.connect(str(tmp_path / "legacy.db"))
    try:
        legacy_conn.executescript(
            """
            CREATE TABLE devices (
                id TEXT PRIMARY KEY,
                pair_code TEXT,
                last_seen INTEGER,
                lost_notified INTEGER DEFAULT 0
            );
            INSERT INTO devices (id, pair_code) VALUES ('old-dev', '998877');
            """
        )
        legacy_conn.commit()
        db.init(legacy_conn)
        cols = {row[1] for row in legacy_conn.execute("PRAGMA table_info(devices)").fetchall()}
        assert "pair_code_at" in cols
        assert link_chat(legacy_conn, "998877", 1, "Child") is None
        register_code(legacy_conn, "old-dev", "998877")
        assert link_chat(legacy_conn, "998877", 1, "Child") == "old-dev"
    finally:
        legacy_conn.close()


def test_duplicate_code_transfers_to_latest_device(conn):
    register_code(conn, "dev-first", "777888")
    register_code(conn, "dev-second", "777888")
    row = conn.execute(
        "SELECT pair_code, pair_code_at FROM devices WHERE id = ?",
        ("dev-first",),
    ).fetchone()
    assert row["pair_code"] is None and row["pair_code_at"] is None
    assert link_chat(conn, "777888", 42, "Lan") == "dev-second"


def test_polling_status_keeps_unpaired_code_alive(conn):
    # The app shows the code and polls /pair/status every 3 s; a parent may leave
    # that screen open longer than the TTL while waiting for the child.
    register_code(conn, "dev-poll", "777888", now=0)
    pair_status(conn, "dev-poll", now=PAIR_CODE_TTL_SEC - 10)
    assert link_chat(conn, "777888", 5, "Lan", now=PAIR_CODE_TTL_SEC + 600) == "dev-poll"


def test_polling_after_pairing_does_not_revive_code(conn):
    register_code(conn, "dev-p2", "999000", now=0)
    assert link_chat(conn, "999000", 5, "Lan", now=10) == "dev-p2"
    pair_status(conn, "dev-p2", now=PAIR_CODE_TTL_SEC - 10)
    assert link_chat(conn, "999000", 6, "Kẻ gian", now=PAIR_CODE_TTL_SEC + 600) is None

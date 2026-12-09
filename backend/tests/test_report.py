from app.bot import handle_report
from app.pairing import link_chat, register_code
from app.report import weekly


def test_weekly_counts_last_7_days(conn):
    NOW = 1_765_084_800
    now_ms = NOW * 1000
    eight_days_ago_ms = (NOW - 8 * 86400) * 1000
    rows = [
        ("r1", "dev-1", now_ms - 1000, "LINK_BLOCKED", "WARN", "Link 1"),
        ("r2", "dev-1", now_ms - 2000, "LINK_BLOCKED", "WARN", "Link 2"),
        ("r3", "dev-1", now_ms - 3000, "CALL_SOS", "DANGER", "SOS"),
        ("r4", "dev-1", now_ms - 4000, "CALL_BLOCKED", "INFO", "Blocked"),
        ("r5", "dev-1", now_ms - 5000, "MSG_SCAM", "WARN", "Scam"),
        ("r6", "dev-1", eight_days_ago_ms, "LINK_BLOCKED", "WARN", "Old link"),
    ]
    conn.executemany(
        "INSERT INTO events (id, device_id, time, type, severity, title, detail) VALUES (?, ?, ?, ?, ?, ?, '')",
        rows,
    )
    conn.commit()
    assert weekly(conn, "dev-1", now=NOW).model_dump() == {
        "linksBlocked": 2,
        "callsFiltered": 2,
        "messagesFlagged": 1,
        "sos": 1,
    }


def test_weekly_endpoint(client, conn):
    r = client.get("/report/weekly", headers={"X-Device-Id": "dev-1"})
    assert r.status_code == 200
    assert r.json() == {"linksBlocked": 0, "callsFiltered": 0, "messagesFlagged": 0, "sos": 0}


async def test_baocao_unpaired_and_paired(conn):
    assert "chưa kết nối" in await handle_report(conn, 555)
    register_code(conn, "dev-1", "123456")
    link_chat(conn, "123456", 555, "Lan")
    msg = await handle_report(conn, 555)
    assert "Tuần này FamilyProtect đã" in msg and "Chặn 0 trang lừa đảo" in msg

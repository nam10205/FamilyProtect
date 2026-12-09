from app.heartbeat import check_lost, touch
from app.pairing import link_chat, register_code


async def test_lost_reported_once_then_again_after_recovery(conn, notifier):
    register_code(conn, "dev-1", "123456")
    link_chat(conn, "123456", 999, "Lan")
    touch(conn, "dev-1", now=0)
    assert await check_lost(conn, notifier, now=100, timeout_sec=180) == []
    assert await check_lost(conn, notifier, now=200, timeout_sec=180) == ["dev-1"]
    assert await check_lost(conn, notifier, now=230, timeout_sec=180) == []
    touch(conn, "dev-1", now=300)
    assert await check_lost(conn, notifier, now=500, timeout_sec=180) == ["dev-1"]
    assert len(notifier.sent) == 2 and "mất kết nối" in notifier.sent[0][1]


async def test_unpaired_device_never_reported(conn, notifier):
    touch(conn, "dev-x", now=0)
    assert await check_lost(conn, notifier, now=10_000, timeout_sec=180) == []


def test_heartbeat_endpoint_updates_last_seen(client, conn):
    r = client.post("/heartbeat", json={}, headers={"X-Device-Id": "dev-hb"})
    assert r.status_code == 200 and r.json() == {"ok": True}
    row = conn.execute("SELECT last_seen, lost_notified FROM devices WHERE id = ?", ("dev-hb",)).fetchone()
    assert row is not None and row["last_seen"] is not None and row["lost_notified"] == 0

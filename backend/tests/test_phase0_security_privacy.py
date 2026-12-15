import asyncio

from app import bot, heartbeat
from app.models import Event, EventType, Severity
from app.pairing import link_chat, register_code
from app.privacy import sanitize_event


EV = {
    "id": "e-sec-1",
    "time": 1765084800000,
    "type": "MSG_SCAM",
    "severity": "DANGER",
    "title": "Tin nhắn yêu cầu OTP là 998877",
    "detail": "Nhấn https://evil-bank.xyz/auth?token=secret123 cho STK 19001234567890",
    "phone": "0911222333",
    "url": "https://user:pw@www.evil-bank.xyz:8443/steal?otp=998877",
    "pkg": None,
}


def test_revoke_endpoint_deletes_links_stops_notifications_and_report(client, conn, notifier):
    register_code(conn, "dev-1", "123456")
    link_chat(conn, "123456", 999, "Lan")

    r = client.post("/pair/revoke", headers={"X-Device-Id": "dev-1"})
    assert r.status_code == 200
    assert r.json() == {"ok": True, "revoked": 1}

    status = client.get("/pair/status", headers={"X-Device-Id": "dev-1"}).json()
    assert status["paired"] is False
    assert status["childName"] is None
    assert status["pendingConfirm"] is False

    client.post("/events", json=EV, headers={"X-Device-Id": "dev-1"})
    assert notifier.sent == []

    # Heartbeat lost check must ignore revoked devices
    heartbeat.touch(conn, "dev-1", now=100)
    reported = asyncio.run(heartbeat.check_lost(conn, notifier, now=500, timeout_sec=60))
    assert reported == []
    assert notifier.sent == []

    # Telegram /baocao must reject revoked chat
    rep_msg = asyncio.run(bot.handle_report(conn, 999))
    assert rep_msg == bot.UNPAIRED_REPORT_MSG


def test_delete_pair_endpoint_also_revokes(client, conn):
    register_code(conn, "dev-1", "654321")
    link_chat(conn, "654321", 888, "Minh")

    r = client.delete("/pair", headers={"X-Device-Id": "dev-1"})
    assert r.status_code == 200
    assert r.json() == {"ok": True, "revoked": 1}
    assert client.get("/pair/status", headers={"X-Device-Id": "dev-1"}).json()["paired"] is False


def test_consent_disabled_blocks_event_ingestion_heartbeat_and_telegram_report(client, conn, notifier):
    register_code(conn, "dev-1", "123456")
    link_chat(conn, "123456", 999, "Lan")

    rc = client.post(
        "/consent",
        json={"shareAlertsEnabled": False, "shareHelpRequestsEnabled": False},
        headers={"X-Device-Id": "dev-1"},
    )
    assert rc.status_code == 200

    re = client.post("/events", json=EV, headers={"X-Device-Id": "dev-1"})
    assert re.status_code == 200
    assert notifier.sent == []
    assert conn.execute("SELECT COUNT(*) FROM events WHERE device_id = ?", ("dev-1",)).fetchone()[0] == 0

    heartbeat.touch(conn, "dev-1", now=100)
    reported = asyncio.run(heartbeat.check_lost(conn, notifier, now=500, timeout_sec=60))
    assert reported == []
    assert notifier.sent == []

    rep_msg = asyncio.run(bot.handle_report(conn, 999))
    assert rep_msg == bot.UNPAIRED_REPORT_MSG


def test_backend_sanitizes_full_url_otp_and_bank_account_in_events_and_telegram(client, conn, notifier):
    register_code(conn, "dev-1", "123456")
    link_chat(conn, "123456", 999, "Lan")

    r = client.post("/events", json=EV, headers={"X-Device-Id": "dev-1"})
    assert r.status_code == 200
    assert len(notifier.sent) == 1

    _, msg = notifier.sent[0]
    assert "evil-bank.xyz" in msg
    assert "token=secret123" not in msg
    assert "998877" not in msg
    assert "19001234567890" not in msg
    assert "0911222333" not in msg  # MSG_SCAM strips phone number outside call alerts

    row = conn.execute("SELECT title, detail, url, phone FROM events WHERE id = ?", ("e-sec-1",)).fetchone()
    assert row["url"] == "evil-bank.xyz"
    assert row["phone"] is None
    assert "998877" not in row["title"]
    assert "token=secret123" not in row["detail"]


def test_sanitize_event_keeps_phone_for_call_sos():
    e = Event(
        id="c1",
        time=1765084800000,
        type=EventType.CALL_SOS,
        severity=Severity.DANGER,
        title="Bố/mẹ gọi con",
        phone="0912345678",
    )
    sanitized = sanitize_event(e)
    assert sanitized.phone == "0912345678"

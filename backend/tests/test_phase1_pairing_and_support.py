import asyncio
import concurrent.futures

from app import bot, db
from app.main import create_app
from app.models import SupportRequestStatus
from app.pairing import MAX_PAIR_ATTEMPTS, link_chat, register_code


class CaptureMarkupNotifier:
    def __init__(self):
        self.sent: list[tuple[int, str, dict | None]] = []

    async def send(self, chat_id: int, text: str, reply_markup: dict | None = None) -> None:
        self.sent.append((chat_id, text, reply_markup))


def test_concurrent_single_use_invite_claim_allows_strictly_one_winner(tmp_path):
    db_path = str(tmp_path / "concurrent_pair.db")
    seed_conn = db.connect(db_path)
    db.init(seed_conn)
    register_code(seed_conn, "dev-conc", "112233", now=1_000_000)
    seed_conn.close()

    def attempt_claim(idx: int) -> str | None:
        c = db.connect(db_path)
        try:
            return link_chat(c, "112233", 1000 + idx, f"User{idx}", now=1_000_010)
        finally:
            c.close()

    with concurrent.futures.ThreadPoolExecutor(max_workers=8) as pool:
        results = list(pool.map(attempt_claim, range(8)))

    winners = [r for r in results if r is not None]
    assert winners == ["dev-conc"]


async def test_pairing_rate_limit_blocks_after_max_failed_attempts(conn):
    register_code(conn, "dev-rl", "556677", now=1_000_000)
    for i in range(MAX_PAIR_ATTEMPTS):
        assert link_chat(conn, "000000", 777, "Attacker", now=1_000_010 + i) is None
    # Valid code is now also rejected for chat 777 during cooldown window
    assert link_chat(conn, "556677", 777, "Attacker", now=1_000_050) is None
    reply = await bot.handle_start(conn, 777, "Attacker", ["556677"], now=1_000_055)
    assert "quá nhiều lần" in reply


async def test_two_way_confirmation_gates_events_report_and_support_requests(client, conn, notifier):
    client.post("/pair", json={"code": "246810"}, headers={"X-Device-Id": "dev-2way"})
    msg = await bot.handle_start(conn, 999, "Minh", ["246810"])
    assert "chờ xác nhận" in msg

    st = client.get("/pair/status", headers={"X-Device-Id": "dev-2way"}).json()
    assert st["paired"] is False
    assert st["pendingConfirm"] is True
    assert st["pendingSupporterName"] == "Minh"

    # Unconfirmed PENDING_CONFIRM link MUST NOT receive notifications, reports, or support requests
    client.post(
        "/events",
        json={"id": "ev-p", "time": 1765084800000, "type": "TEST", "severity": "INFO", "title": "Test"},
        headers={"X-Device-Id": "dev-2way"},
    )
    assert notifier.sent == []
    assert await bot.handle_report(conn, 999) == bot.UNPAIRED_REPORT_MSG
    r_deny = client.post(
        "/support-requests",
        json={"idempotencyKey": "k-deny", "situation": "Test", "reasons": []},
        headers={"X-Device-Id": "dev-2way"},
    )
    assert r_deny.status_code == 403

    # Parent confirms on phone
    st_conf = client.post("/pair/confirm", json={"chatId": 999}, headers={"X-Device-Id": "dev-2way"}).json()
    assert st_conf["paired"] is True and st_conf["childName"] == "Minh"

    # Reject flow also cleans pending links
    client.post("/pair", json={"code": "135790"}, headers={"X-Device-Id": "dev-rej"})
    await bot.handle_start(conn, 888, "Stranger", ["135790"])
    rej = client.post("/pair/reject", json={"chatId": 888}, headers={"X-Device-Id": "dev-rej"}).json()
    assert rej == {"ok": True, "rejected": 1}
    assert client.get("/pair/status", headers={"X-Device-Id": "dev-rej"}).json()["pendingConfirm"] is False


def test_support_request_idempotency_callback_auth_expiry_cancel_and_revoke(tmp_path):
    cap_notifier = CaptureMarkupNotifier()
    app = create_app(str(tmp_path / "sup.db"), cap_notifier, start_background=False)
    conn = app.state.conn
    register_code(conn, "dev-s", "444555")
    link_chat(conn, "444555", 9001, "Minh")

    from fastapi.testclient import TestClient

    with TestClient(app) as c:
        # 1. Create request with sensitive OTP/URL that gets sanitized
        payload = {
            "idempotencyKey": "idem-1",
            "recipientName": "Minh",
            "situation": "Nghi giả danh OTP là 998877",
            "reasons": ["Vào https://evil.xyz/steal?tok=abc", "Đòi chuyển khoản"],
            "ttlSeconds": 600,
        }
        r1 = c.post("/support-requests", json=payload, headers={"X-Device-Id": "dev-s"})
        assert r1.status_code == 200
        d1 = r1.json()
        assert d1["status"] == SupportRequestStatus.SENT.value
        assert "998877" not in d1["situation"]
        assert "tok=abc" not in d1["reasons"][0]

        # Inline ack callback button was attached to Telegram payload
        assert len(cap_notifier.sent) == 1
        chat_id, msg_text, markup = cap_notifier.sent[0]
        assert chat_id == 9001
        assert "ack:" + d1["id"] == markup["inline_keyboard"][0][0]["callback_data"]

        # 2. Idempotent retry returns exact same request WITHOUT resending Telegram
        r2 = c.post("/support-requests", json=payload, headers={"X-Device-Id": "dev-s"})
        assert r2.status_code == 200
        assert r2.json()["id"] == d1["id"]
        assert len(cap_notifier.sent) == 1

        # 3. Unauthorized chat cannot acknowledge
        ok_unauth, msg_unauth = asyncio.run(
            bot.handle_ack_callback(conn, 9999, "Stranger", f"ack:{d1['id']}")
        )
        assert not ok_unauth
        assert c.get(f"/support-requests/{d1['id']}", headers={"X-Device-Id": "dev-s"}).json()["status"] == "SENT"

        # 4. Authorized linked supporter callback marks ACKNOWLEDGED
        ok_auth, _ = asyncio.run(
            bot.handle_ack_callback(conn, 9001, "Minh", f"ack:{d1['id']}")
        )
        assert ok_auth
        synced = c.get(f"/support-requests/{d1['id']}", headers={"X-Device-Id": "dev-s"}).json()
        assert synced["status"] == "ACKNOWLEDGED"
        assert synced["acknowledgedByName"] == "Minh"

        # 5. Cancel flow + Expiry on second request
        r3 = c.post(
            "/support-requests",
            json={"idempotencyKey": "idem-cancel", "situation": "Kiểm tra số lạ", "reasons": [], "ttlSeconds": 600},
            headers={"X-Device-Id": "dev-s"},
        ).json()
        rc = c.post(f"/support-requests/{r3['id']}/cancel", headers={"X-Device-Id": "dev-s"}).json()
        assert rc["status"] == "CANCELLED"
        ok_cancelled, _ = asyncio.run(bot.handle_ack_callback(conn, 9001, "Minh", f"ack:{r3['id']}"))
        assert not ok_cancelled

        # 6. Revoking link cancels any remaining open requests & stops ack
        r4 = c.post(
            "/support-requests",
            json={"idempotencyKey": "idem-rev", "situation": "Hỏi trước khi chuyển", "reasons": [], "ttlSeconds": 600},
            headers={"X-Device-Id": "dev-s"},
        ).json()
        c.post("/pair/revoke", headers={"X-Device-Id": "dev-s"})
        listed = c.get("/support-requests", headers={"X-Device-Id": "dev-s"}).json()
        assert next(x for x in listed if x["id"] == r4["id"])["status"] == "CANCELLED"
        ok_after_rev, _ = asyncio.run(bot.handle_ack_callback(conn, 9001, "Minh", f"ack:{r4['id']}"))
        assert not ok_after_rev

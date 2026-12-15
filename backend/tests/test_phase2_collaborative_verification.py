import json
from types import SimpleNamespace

import httpx
from fastapi.testclient import TestClient

from app import bot
from app.main import create_app
from app.notifier import TelegramNotifier


async def test_phase2_collaborative_verification_e2e_responses_and_fallback_escalation(tmp_path):
    sent_telegram_calls: list[dict] = []

    def telegram_transport(request: httpx.Request) -> httpx.Response:
        payload = json.loads(request.content.decode("utf-8"))
        sent_telegram_calls.append(payload)
        return httpx.Response(
            200,
            json={
                "ok": True,
                "result": {
                    "message_id": 8100 + len(sent_telegram_calls),
                    "chat": {"id": payload["chat_id"]},
                },
            },
        )

    tg_client = httpx.AsyncClient(transport=httpx.MockTransport(telegram_transport))
    notifier = TelegramNotifier("123456:PHASE2_BOT_TOKEN", http_client=tg_client)
    app = create_app(
        str(tmp_path / "phase2_collab.db"),
        notifier=notifier,
        start_background=False,
        require_auth=True,
        signing_secret="phase2-signing-secret-0123456789",
    )
    conn = app.state.conn
    tg_app = bot.build_bot("123456:PHASE2_BOT_TOKEN", conn)
    cmd_handlers = {
        cmd: h
        for h in tg_app.handlers[0]
        if hasattr(h, "commands")
        for cmd in h.commands
    }
    cb_handlers = [h for h in tg_app.handlers[0] if not hasattr(h, "commands") and hasattr(h, "pattern")]
    assert len(cb_handlers) >= 1

    cb_answers: list[str] = []

    class _FakeMsg:
        async def reply_text(self, text: str):
            return None

    class _FakeCallbackQuery:
        def __init__(self, data: str):
            self.data = data

        async def answer(self, text: str = "", show_alert: bool = False):
            cb_answers.append(text)

    with TestClient(app) as client:
        reg = client.post(
            "/auth/device/register",
            json={"deviceSecret": "phase2-device-secret-0123456789"},
            headers={"X-Device-Id": "dev-mom-phase2"},
        )
        assert reg.status_code == 200
        headers = {
            "X-Device-Id": "dev-mom-phase2",
            "Authorization": f"Bearer {reg.json()['accessToken']}",
        }

        # Pair Supporter 1 (Minh -> chat 77001) & Supporter 2 (Lan -> chat 77002)
        for code, chat_id, name in (("112233", 77001, "Minh"), ("445566", 77002, "Lan")):
            assert client.post("/pair", json={"code": code}, headers=headers).status_code == 200
            u = SimpleNamespace(
                effective_chat=SimpleNamespace(id=chat_id),
                effective_user=SimpleNamespace(first_name=name),
                message=_FakeMsg(),
            )
            await cmd_handlers["start"].callback(u, SimpleNamespace(args=[code]))
            assert client.post("/pair/confirm", json={"chatId": chat_id}, headers=headers).status_code == 200

        links = {item["childName"]: item for item in client.get("/pair/links", headers=headers).json()}
        link_minh = links["Minh"]["linkId"]
        link_lan = links["Lan"]["linkId"]

        # 1. Create CROSS_VERIFICATION request strictly to Minh with backup Lan
        r1 = client.post(
            "/support-requests",
            json={
                "idempotencyKey": "p2-cross-1",
                "recipientLinkId": link_minh,
                "recipientName": "Minh",
                "situation": "Nghi gia danh nguoi than doi chuyen khoan",
                "reasons": ["Chua xac nhan muc dich", "Doi chuyen qua STK ben thu 3"],
                "requestKind": "CROSS_VERIFICATION",
                "verificationDimensions": ["IDENTITY", "RECIPIENT"],
                "fallbackLinkId": link_lan,
            },
            headers=headers,
        )
        assert r1.status_code == 200
        d1 = r1.json()
        assert d1["requestKind"] == "CROSS_VERIFICATION"
        assert d1["verificationDimensions"] == ["IDENTITY", "RECIPIENT"]
        assert d1["fallbackLinkId"] == link_lan
        assert d1["status"] == "SENT"

        # Verify zero broadcast: only Minh (77001) received Telegram message
        assert len(sent_telegram_calls) == 1
        assert sent_telegram_calls[0]["chat_id"] == 77001
        assert "xác minh chéo" in sent_telegram_calls[0]["text"]
        assert "Danh tính người yêu cầu" in sent_telegram_calls[0]["text"]

        keyboard = sent_telegram_calls[0]["reply_markup"]["inline_keyboard"]
        assert keyboard[0][0]["callback_data"] == f"ack:{d1['id']}"
        all_callbacks = [btn["callback_data"] for row in keyboard for btn in row]
        assert f"resp:{d1['id']}:HOLD" in all_callbacks
        assert f"resp:{d1['id']}:FAKE" in all_callbacks
        assert f"resp:{d1['id']}:WAIT" in all_callbacks
        assert f"resp:{d1['id']}:OFFICIAL" in all_callbacks
        assert all("SAFE_TO_PAY" not in cb and "APPROVE" not in cb for cb in all_callbacks)

        # 2. Wrong supporter (Lan) cannot submit callback response on Minh's request
        await cb_handlers[0].callback(
            SimpleNamespace(
                effective_chat=SimpleNamespace(id=77002),
                effective_user=SimpleNamespace(first_name="Lan"),
                callback_query=_FakeCallbackQuery(f"resp:{d1['id']}:FAKE"),
            ),
            SimpleNamespace(),
        )
        assert "riêng cho một người hỗ trợ khác" in cb_answers[-1]
        assert client.get(f"/support-requests/{d1['id']}", headers=headers).json()["supporterResponseCode"] is None

        # 3. Forbidden / unsupported code like SAFE_TO_PAY must be rejected
        await cb_handlers[0].callback(
            SimpleNamespace(
                effective_chat=SimpleNamespace(id=77001),
                effective_user=SimpleNamespace(first_name="Minh"),
                callback_query=_FakeCallbackQuery(f"resp:{d1['id']}:SAFE_TO_PAY"),
            ),
            SimpleNamespace(),
        )
        assert "không hợp lệ" in cb_answers[-1]
        assert client.get(f"/support-requests/{d1['id']}", headers=headers).json()["supporterResponseCode"] is None

        # 4. Minh taps ack first, then records structured response WAIT (COULD_NOT_VERIFY_WAIT)
        await cb_handlers[0].callback(
            SimpleNamespace(
                effective_chat=SimpleNamespace(id=77001),
                effective_user=SimpleNamespace(first_name="Minh"),
                callback_query=_FakeCallbackQuery(f"ack:{d1['id']}"),
            ),
            SimpleNamespace(),
        )
        await cb_handlers[0].callback(
            SimpleNamespace(
                effective_chat=SimpleNamespace(id=77001),
                effective_user=SimpleNamespace(first_name="Minh"),
                callback_query=_FakeCallbackQuery(f"resp:{d1['id']}:WAIT"),
            ),
            SimpleNamespace(),
        )
        d1_after = client.get(f"/support-requests/{d1['id']}", headers=headers).json()
        assert d1_after["status"] == "ACKNOWLEDGED"
        assert d1_after["supporterResponseCode"] == "COULD_NOT_VERIFY_WAIT"
        assert d1_after["supporterRespondedAt"] is not None
        assert d1_after["acknowledgedByName"] == "Minh"

        # 5. Escalation guards: reject same primary link (409) and invalid link (403)
        same_esc = client.post(
            f"/support-requests/{d1['id']}/escalate",
            json={"idempotencyKey": "p2-esc-same", "fallbackLinkId": link_minh},
            headers=headers,
        )
        assert same_esc.status_code == 409

        bad_esc = client.post(
            f"/support-requests/{d1['id']}/escalate",
            json={"idempotencyKey": "p2-esc-bad", "fallbackLinkId": "lnk_unknown_999"},
            headers=headers,
        )
        assert bad_esc.status_code == 403

        # 6. Escalate explicitly to Lan (backup supporter) -> strictly 1 Telegram message to Lan
        esc = client.post(
            f"/support-requests/{d1['id']}/escalate",
            json={
                "idempotencyKey": "p2-esc-lan-1",
                "fallbackLinkId": link_lan,
                "fallbackRecipientName": "Lan",
            },
            headers=headers,
        )
        assert esc.status_code == 200
        d2 = esc.json()
        assert d2["id"] != d1["id"]
        assert d2["escalatedFromRequestId"] == d1["id"]
        assert d2["recipientLinkId"] == link_lan
        assert d2["requestKind"] == "CROSS_VERIFICATION"
        assert "CROSS_VERIFICATION" in d2["verificationDimensions"]
        assert len(sent_telegram_calls) == 2
        assert sent_telegram_calls[1]["chat_id"] == 77002

        # Idempotent repeat of escalate must not resend
        esc_dup = client.post(
            f"/support-requests/{d1['id']}/escalate",
            json={"idempotencyKey": "p2-esc-lan-1", "fallbackLinkId": link_lan},
            headers=headers,
        )
        assert esc_dup.status_code == 200
        assert esc_dup.json()["id"] == d2["id"]
        assert len(sent_telegram_calls) == 2

        # 7. Lan responds CONFIRMED_FAKE -> recorded cleanly on escalated request
        await cb_handlers[0].callback(
            SimpleNamespace(
                effective_chat=SimpleNamespace(id=77002),
                effective_user=SimpleNamespace(first_name="Lan"),
                callback_query=_FakeCallbackQuery(f"resp:{d2['id']}:FAKE"),
            ),
            SimpleNamespace(),
        )
        d2_after = client.get(f"/support-requests/{d2['id']}", headers=headers).json()
        assert d2_after["status"] == "ACKNOWLEDGED"
        assert d2_after["supporterResponseCode"] == "CONFIRMED_FAKE"
        assert d2_after["acknowledgedByName"] == "Lan"

        # 8. Disabling consent blocks both further escalations and Telegram callbacks
        client.put(
            "/privacy/consent",
            json={"shareAlertsEnabled": True, "shareHelpRequestsEnabled": False, "consentVersion": 2},
            headers=headers,
        )
        esc_blocked = client.post(
            f"/support-requests/{d1['id']}/escalate",
            json={"idempotencyKey": "p2-esc-blocked", "fallbackLinkId": link_lan},
            headers=headers,
        )
        assert esc_blocked.status_code == 403

        await cb_handlers[0].callback(
            SimpleNamespace(
                effective_chat=SimpleNamespace(id=77002),
                effective_user=SimpleNamespace(first_name="Lan"),
                callback_query=_FakeCallbackQuery(f"resp:{d2['id']}:HOLD"),
            ),
            SimpleNamespace(),
        )
        assert "đã tắt chia sẻ" in cb_answers[-1]
        assert client.get(f"/support-requests/{d2['id']}", headers=headers).json()["supporterResponseCode"] == "CONFIRMED_FAKE"

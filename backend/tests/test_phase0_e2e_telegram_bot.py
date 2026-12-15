import json
from types import SimpleNamespace

import httpx
from fastapi.testclient import TestClient

from app import bot, pairing
from app.main import create_app
from app.notifier import TelegramNotifier


async def test_phase0_full_e2e_auth_pair_telegram_bot_callback_and_signout(tmp_path):
    sent_telegram_calls: list[dict] = []

    def telegram_transport(request: httpx.Request) -> httpx.Response:
        payload = json.loads(request.content.decode("utf-8"))
        sent_telegram_calls.append(payload)
        return httpx.Response(
            200,
            json={
                "ok": True,
                "result": {
                    "message_id": 9000 + len(sent_telegram_calls),
                    "chat": {"id": payload["chat_id"]},
                },
            },
        )

    tg_client = httpx.AsyncClient(transport=httpx.MockTransport(telegram_transport))
    notifier = TelegramNotifier("123456:E2E_BOT_TOKEN", http_client=tg_client)
    app = create_app(
        str(tmp_path / "phase0_e2e.db"),
        notifier=notifier,
        start_background=False,
        require_auth=True,
        signing_secret="phase0-e2e-signing-secret-xyz",
    )
    conn = app.state.conn

    # Verify real python-telegram-bot Application builds cleanly with real handlers
    tg_app = bot.build_bot("123456:E2E_BOT_TOKEN", conn)
    cmd_handlers = {
        cmd: h
        for h in tg_app.handlers[0]
        if hasattr(h, "commands")
        for cmd in h.commands
    }
    cb_handlers = [h for h in tg_app.handlers[0] if not hasattr(h, "commands") and hasattr(h, "pattern")]
    assert {"start", "baocao"}.issubset(cmd_handlers)
    assert len(cb_handlers) >= 1

    with TestClient(app) as client:
        # 1. Cryptographic Device-Key Registration + GET /auth/session verification
        reg = client.post(
            "/auth/device/register",
            json={"deviceSecret": "phase0-device-secret-0123456789"},
            headers={"X-Device-Id": "dev-e2e-mom"},
        )
        assert reg.status_code == 200
        tok = reg.json()["accessToken"]
        headers = {"X-Device-Id": "dev-e2e-mom", "Authorization": f"Bearer {tok}"}

        sess = client.get("/auth/session", headers=headers)
        assert sess.status_code == 200
        assert sess.json()["deviceId"] == "dev-e2e-mom"
        assert sess.json()["tokenVersion"] == 1

        # 2. Register 6-digit code & invoke real Telegram /start handler callback
        pair_resp = client.post("/pair", json={"code": "654321"}, headers=headers)
        assert pair_resp.status_code == 200

        replies: list[str] = []

        class _FakeMsg:
            async def reply_text(self, text: str):
                replies.append(text)

        fake_update_start = SimpleNamespace(
            effective_chat=SimpleNamespace(id=77001),
            effective_user=SimpleNamespace(first_name="Minh"),
            message=_FakeMsg(),
        )
        fake_ctx = SimpleNamespace(args=["654321"])
        await cmd_handlers["start"].callback(fake_update_start, fake_ctx)
        assert len(replies) == 1 and "chờ xác nhận" in replies[0]

        # Confirm two-way link on parent's phone and get exact linkId
        conf = client.post("/pair/confirm", json={"chatId": 77001}, headers=headers)
        assert conf.status_code == 200 and conf.json()["paired"] is True
        links = client.get("/pair/links", headers=headers).json()
        assert len(links) == 1
        link_minh = links[0]["linkId"]

        # 3. Submit Support Request -> dispatches real Bot API HTTP payload -> SENT with providerMessageId
        req_resp = client.post(
            "/support-requests",
            json={
                "idempotencyKey": "e2e-req-1",
                "recipientLinkId": link_minh,
                "recipientName": "Minh",
                "situation": "Co nguoi xưng con doi chuyen 10 trieu",
                "reasons": ["Thuc giuc chuyen gap"],
            },
            headers=headers,
        )
        assert req_resp.status_code == 200
        dto = req_resp.json()
        assert dto["status"] == "SENT"
        assert dto["providerMessageId"] == "9001"
        assert len(sent_telegram_calls) == 1
        cb_data = sent_telegram_calls[0]["reply_markup"]["inline_keyboard"][0][0]["callback_data"]
        assert cb_data == f"ack:{dto['id']}"

        # 4. Invoke real Telegram CallbackQueryHandler: wrong supporter rejected, intended supporter ACK succeeds
        cb_answers: list[str] = []

        class _FakeCallbackQuery:
            def __init__(self, data: str):
                self.data = data

            async def answer(self, text: str, show_alert: bool = False):
                cb_answers.append(text)

        await cb_handlers[0].callback(
            SimpleNamespace(
                callback_query=_FakeCallbackQuery(cb_data),
                effective_chat=SimpleNamespace(id=99999),
                effective_user=SimpleNamespace(first_name="Stranger"),
            ),
            SimpleNamespace(),
        )
        assert client.get(f"/support-requests/{dto['id']}", headers=headers).json()["status"] == "SENT"

        await cb_handlers[0].callback(
            SimpleNamespace(
                callback_query=_FakeCallbackQuery(cb_data),
                effective_chat=SimpleNamespace(id=77001),
                effective_user=SimpleNamespace(first_name="Minh"),
            ),
            SimpleNamespace(),
        )
        final_dto = client.get(f"/support-requests/{dto['id']}", headers=headers).json()
        assert final_dto["status"] == "ACKNOWLEDGED"
        assert final_dto["acknowledgedByName"] == "Minh"

        # Also test /baocao wired handler
        pairing.list_links(conn, "dev-e2e-mom")
        await cmd_handlers["baocao"].callback(fake_update_start, SimpleNamespace(args=[]))
        assert "Tuần này FamilyProtect đã" in replies[-1]

        # 5. Sign out rotates token_version -> old Bearer immediately fails GET /auth/session with 401
        so = client.post("/auth/device/sign-out", headers=headers)
        assert so.status_code == 200
        assert so.json()["tokenVersion"] == 2
        assert client.get("/auth/session", headers=headers).status_code == 401

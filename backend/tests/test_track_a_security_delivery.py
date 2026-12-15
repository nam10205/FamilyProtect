import asyncio
import json

import httpx
from fastapi.testclient import TestClient

from app import auth, db, pairing, support_requests
from app.main import create_app
from app.models import SupportRequestStatus
from app.notifier import DeliveryOutcome, DeliveryResult, TelegramNotifier


def _register_and_headers(client: TestClient, device_id: str, secret: str) -> dict[str, str]:
    resp = client.post(
        "/auth/device/register",
        json={"deviceSecret": secret},
        headers={"X-Device-Id": device_id},
    )
    assert resp.status_code == 200
    tok = resp.json()["accessToken"]
    return {"X-Device-Id": device_id, "Authorization": f"Bearer {tok}"}


def test_bearer_auth_enforced_and_anti_spoofing_revocation_migration(tmp_path):
    app = create_app(
        str(tmp_path / "auth.db"),
        notifier=TelegramNotifier(""),
        start_background=False,
        require_auth=True,
        signing_secret="track-a-secret",
    )
    conn = app.state.conn

    # Seed legacy pre-auth device without secret_hash
    conn.execute("INSERT INTO devices (id, last_seen) VALUES (?, ?)", ("dev-legacy", 1000))
    conn.commit()

    with TestClient(app) as client:
        # 1. Unauthenticated caller rejected when require_auth=True
        assert client.get("/pair/status", headers={"X-Device-Id": "dev-a"}).status_code == 401

        # 2. Register device A with secret
        headers_a = _register_and_headers(client, "dev-a", "secret-alpha-0123456789")
        assert client.get("/pair/status", headers=headers_a).status_code == 200

        # 3. Spoofing X-Device-Id with another device's Bearer token -> 403
        spoof_headers = {
            "X-Device-Id": "dev-victim",
            "Authorization": headers_a["Authorization"],
        }
        assert client.get("/pair/status", headers=spoof_headers).status_code == 403

        # 4. Device takeover with wrong secret -> 403
        takeover = client.post(
            "/auth/device/register",
            json={"deviceSecret": "wrong-secret-0123456789"},
            headers={"X-Device-Id": "dev-a"},
        )
        assert takeover.status_code == 403

        # 5. Legacy null-hash device migrates once, then rejects wrong secret
        headers_legacy = _register_and_headers(client, "dev-legacy", "legacy-migrated-secret-1234")
        assert client.get("/pair/status", headers=headers_legacy).status_code == 200
        takeover_legacy = client.post(
            "/auth/device/register",
            json={"deviceSecret": "other-secret-0123456789"},
            headers={"X-Device-Id": "dev-legacy"},
        )
        assert takeover_legacy.status_code == 403

        # 6. Expired token -> 401
        expired_tok, _ = auth.issue_bearer_token("dev-a", 1, "track-a-secret", ttl_sec=10, now=100)
        assert client.get(
            "/pair/status",
            headers={"X-Device-Id": "dev-a", "Authorization": f"Bearer {expired_tok}"},
        ).status_code == 401

        # 7. Token revocation invalidates existing Bearer immediately
        rev = client.post("/auth/device/revoke-tokens", headers=headers_a)
        assert rev.status_code == 200
        assert rev.json()["tokenVersion"] == 2
        assert client.get("/pair/status", headers=headers_a).status_code == 401

        # Re-registering with genuine secret issues new token v2
        headers_a_v2 = _register_and_headers(client, "dev-a", "secret-alpha-0123456789")
        assert client.get("/pair/status", headers=headers_a_v2).status_code == 200


def test_recipient_integrity_two_supporters_zero_broadcast_and_ack_ownership(tmp_path):
    sent_calls: list[tuple[int, dict]] = []

    def handler(request: httpx.Request) -> httpx.Response:
        body = json.loads(request.content.decode())
        sent_calls.append((int(body["chat_id"]), body))
        return httpx.Response(200, json={"ok": True, "result": {"message_id": 500 + len(sent_calls)}})

    tg_client = httpx.AsyncClient(transport=httpx.MockTransport(handler))
    notifier = TelegramNotifier("bot-token-valid", http_client=tg_client)
    app = create_app(
        str(tmp_path / "rec.db"),
        notifier=notifier,
        start_background=False,
        require_auth=True,
        signing_secret="rec-secret",
    )
    conn = app.state.conn
    pairing.register_code(conn, "dev-mom", "111222")
    pairing.link_chat(conn, "111222", 101, "Minh")
    pairing.register_code(conn, "dev-mom", "333444")
    pairing.link_chat(conn, "333444", 202, "Lan")

    # Seed another device's link to test forged cross-device recipientLinkId
    pairing.register_code(conn, "dev-other", "555666")
    pairing.link_chat(conn, "555666", 303, "Other")
    other_link_id = pairing.list_links(conn, "dev-other")[0].linkId

    with TestClient(app) as client:
        headers_mom = _register_and_headers(client, "dev-mom", "mom-secret-0123456789")
        links = client.get("/pair/links", headers=headers_mom).json()
        assert len(links) == 2
        link_minh = next(l for l in links if l["childName"] == "Minh")

        # 1. Ambiguous create without recipientLinkId/unique match when 2 active supporters exist -> 409 (NO broadcast)
        ambig = client.post(
            "/support-requests",
            json={"idempotencyKey": "k-ambig", "situation": "Can xem giup", "reasons": []},
            headers=headers_mom,
        )
        assert ambig.status_code == 409
        assert len(sent_calls) == 0

        # 2. Forged other-device recipientLinkId -> 403
        forged = client.post(
            "/support-requests",
            json={
                "idempotencyKey": "k-forged",
                "recipientLinkId": other_link_id,
                "situation": "Can xem giup",
                "reasons": [],
            },
            headers=headers_mom,
        )
        assert forged.status_code == 403
        assert len(sent_calls) == 0

        # 3. Preview recipient name mismatch -> 409
        mismatch = client.post(
            "/support-requests",
            json={
                "idempotencyKey": "k-mismatch",
                "recipientLinkId": link_minh["linkId"],
                "recipientName": "Lan",
                "situation": "Can xem giup",
                "reasons": [],
            },
            headers=headers_mom,
        )
        assert mismatch.status_code == 409
        assert len(sent_calls) == 0

        # 4. Exact recipientLinkId sends strictly ONE message to Minh (chat_id=101), never Lan (202)
        ok_resp = client.post(
            "/support-requests",
            json={
                "idempotencyKey": "k-minh",
                "recipientLinkId": link_minh["linkId"],
                "recipientName": "Minh",
                "situation": "Co nguoi doi chuyen khoan",
                "reasons": ["Thuc giuc chuyen gap"],
            },
            headers=headers_mom,
        )
        assert ok_resp.status_code == 200
        dto = ok_resp.json()
        assert dto["status"] == "SENT"
        assert dto["recipientLinkId"] == link_minh["linkId"]
        assert dto["providerMessageId"] == "501"
        assert [c[0] for c in sent_calls] == [101]

        # 5. Wrong supporter (Lan, chat_id=202) attempting Telegram ACK callback -> REJECTED
        wrong_ok, _ = support_requests.acknowledge_from_telegram(conn, 202, "Lan", dto["id"])
        assert wrong_ok is False
        cur_after_wrong = client.get(f"/support-requests/{dto['id']}", headers=headers_mom).json()
        assert cur_after_wrong["status"] == "SENT"

        # 6. Intended supporter (Minh, chat_id=101) ACK succeeds
        good_ok, _ = support_requests.acknowledge_from_telegram(conn, 101, "Minh", dto["id"])
        assert good_ok is True
        cur_after_good = client.get(f"/support-requests/{dto['id']}", headers=headers_mom).json()
        assert cur_after_good["status"] == SupportRequestStatus.ACKNOWLEDGED.value


def test_delivery_state_machine_missing_token_retry_timeout_and_cancel_race(tmp_path):
    # A. Missing token NEVER marks SENT
    app_no_tok = create_app(
        str(tmp_path / "notok.db"),
        notifier=TelegramNotifier(""),
        start_background=False,
        require_auth=True,
        signing_secret="s1",
    )
    pairing.register_code(app_no_tok.state.conn, "dev-1", "101010")
    pairing.link_chat(app_no_tok.state.conn, "101010", 5001, "Minh")

    with TestClient(app_no_tok) as client:
        h = _register_and_headers(client, "dev-1", "dev-1-secret-0123456789")
        r = client.post(
            "/support-requests",
            json={"idempotencyKey": "k-notok", "situation": "Test", "reasons": []},
            headers=h,
        )
        assert r.status_code == 200
        d = r.json()
        assert d["status"] == "FAILED"
        assert d["lastError"] == "MISSING_BOT_TOKEN"
        assert d["providerMessageId"] is None

    # B. Transient 503 -> RETRYABLE_FAILED -> genuine retry with new attemptId & same requestId -> SENT
    attempts_mode = {"step": 0}

    def retry_handler(request: httpx.Request) -> httpx.Response:
        attempts_mode["step"] += 1
        if attempts_mode["step"] == 1:
            return httpx.Response(503, text="upstream down")
        if attempts_mode["step"] == 2:
            return httpx.Response(200, json={"ok": True, "result": {"message_id": 777}})
        raise httpx.ReadTimeout("provider slow", request=request)

    tg_client = httpx.AsyncClient(transport=httpx.MockTransport(retry_handler))
    notifier = TelegramNotifier("valid-tok", http_client=tg_client)
    app_retry = create_app(
        str(tmp_path / "retry.db"),
        notifier=notifier,
        start_background=False,
        require_auth=True,
        signing_secret="s2",
    )
    pairing.register_code(app_retry.state.conn, "dev-2", "202020")
    pairing.link_chat(app_retry.state.conn, "202020", 6001, "Minh")

    with TestClient(app_retry) as client:
        h = _register_and_headers(client, "dev-2", "dev-2-secret-0123456789")
        first = client.post(
            "/support-requests",
            json={"idempotencyKey": "k-retry", "situation": "Test retry", "reasons": []},
            headers=h,
        ).json()
        assert first["status"] == "RETRYABLE_FAILED"
        assert first["attemptCount"] == 1
        first_attempt = first["lastAttemptId"]

        retried = client.post(f"/support-requests/{first['id']}/retry", headers=h).json()
        assert retried["id"] == first["id"]
        assert retried["status"] == "SENT"
        assert retried["attemptCount"] == 2
        assert retried["lastAttemptId"] != first_attempt
        assert retried["providerMessageId"] == "777"

        # Cancelling an already SENT request marks CANCELLED with honest CANNOT_RECALL_TELEGRAM_MESSAGE note
        cancelled = client.post(f"/support-requests/{first['id']}/cancel", headers=h).json()
        assert cancelled["status"] == "CANCELLED"
        assert cancelled["lastError"] == "CANNOT_RECALL_TELEGRAM_MESSAGE"

        # C. Timeout -> DELIVERY_UNKNOWN and refuses blind retry
        timed_out = client.post(
            "/support-requests",
            json={"idempotencyKey": "k-to", "situation": "Test timeout", "reasons": []},
            headers=h,
        ).json()
        assert timed_out["status"] == "DELIVERY_UNKNOWN"
        blind_retry = client.post(f"/support-requests/{timed_out['id']}/retry", headers=h)
        assert blind_retry.status_code == 409


async def test_cancel_during_in_flight_sending_sets_cancel_pending_deterministically(tmp_path):
    conn = db.connect(str(tmp_path / "race.db"))
    db.init(conn)
    pairing.register_code(conn, "dev-race", "909090")
    pairing.link_chat(conn, "909090", 8080, "Minh")

    class MidFlightCancelNotifier:
        async def send(self, chat_id: int, text: str, reply_markup: dict | None = None) -> DeliveryResult:
            # While provider call is in flight (SENDING), caller requests cancel -> CANCEL_PENDING
            row = conn.execute("SELECT id FROM support_requests WHERE device_id = 'dev-race'").fetchone()
            dto = support_requests.cancel_support_request(conn, "dev-race", row["id"])
            assert dto is not None
            assert dto.status == SupportRequestStatus.CANCEL_PENDING
            return DeliveryResult(outcome=DeliveryOutcome.RETRYABLE_ERROR, target_chat_id=chat_id, error_code="HTTP_502")

    created = await support_requests.create_support_request(
        conn,
        MidFlightCancelNotifier(),
        "dev-race",
        support_requests.CreateSupportRequestReq(idempotencyKey="k-race", situation="Race", reasons=[]),
    )
    assert created.status == SupportRequestStatus.CANCELLED
    assert created.lastError == "CANCELLED_IN_FLIGHT"
    conn.close()

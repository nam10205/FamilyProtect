import asyncio
import inspect

import httpx
from fastapi.routing import APIRoute

from app.main import create_app
from app.models import Event
from app.notifier import format_event
from app.pairing import link_chat, register_code

EV = {
    "id": "e1",
    "time": 1765084800000,
    "type": "CALL_SOS",
    "severity": "DANGER",
    "title": "Bố/mẹ vừa bấm gọi con",
    "detail": "",
    "phone": "0911222333",
    "url": None,
    "pkg": None,
    "extra": 1,
}


def test_event_sent_to_linked_children(client, conn, notifier):
    register_code(conn, "dev-1", "123456")
    link_chat(conn, "123456", 999, "Lan")
    assert client.post("/events", json=EV, headers={"X-Device-Id": "dev-1"}).json() == {"ok": True}
    chat, text = notifier.sent[0]
    assert (
        chat == 999
        and text.startswith("🔴 Bố/mẹ vừa bấm gọi con")
        and "📞 0911222333" in text
        and "🔗" not in text
    )


def test_unpaired_device_is_stored_not_sent(client, conn, notifier):
    client.post("/events", json=EV, headers={"X-Device-Id": "dev-x"})
    assert notifier.sent == [] and conn.execute("select count(*) from events").fetchone()[0] == 1


def test_notifier_failure_still_ok(client, conn, failing_notifier_client):
    r = failing_notifier_client.post("/events", json=EV, headers={"X-Device-Id": "dev-1"})
    assert r.status_code == 200


def test_duplicate_event_id_is_ignored(client, conn, notifier):
    register_code(conn, "dev-1", "123456")
    link_chat(conn, "123456", 999, "Lan")
    for _ in range(2):
        client.post("/events", json=EV, headers={"X-Device-Id": "dev-1"})
    assert len(notifier.sent) == 1


def test_format_time_is_vietnam():
    assert "🕒 12:20 07/12" in format_event(Event(**{**EV, "time": 1765084800000}))


def test_event_sent_to_multiple_linked_chats(client, conn, notifier):
    register_code(conn, "dev-1", "123456")
    link_chat(conn, "123456", 101, "Lan")
    register_code(conn, "dev-1", "654321")
    link_chat(conn, "654321", 102, "Minh")
    r = client.post("/events", json=EV, headers={"X-Device-Id": "dev-1"})
    assert r.status_code == 200
    assert [c for c, _ in notifier.sent] == [101, 102]


def test_money_lost_event_sends_urgent_telegram_line(client, conn, notifier):
    register_code(conn, "dev-1", "123456")
    link_chat(conn, "123456", 999, "Lan")
    ev = {
        **EV,
        "id": "e-money-lost",
        "type": "MONEY_LOST",
        "severity": "DANGER",
        "title": "Bố/mẹ báo đã lỡ chuyển tiền",
        "phone": None,
    }
    r = client.post("/events", json=ev, headers={"X-Device-Id": "dev-1"})
    assert r.status_code == 200 and r.json() == {"ok": True}
    chat, text = notifier.sent[0]
    assert chat == 999
    assert "⚠️ Bố/mẹ báo đã lỡ chuyển tiền. Hãy gọi ngay." in text


def test_protection_off_event_sends_check_in_advice_line(client, conn, notifier):
    register_code(conn, "dev-1", "123456")
    link_chat(conn, "123456", 999, "Lan")
    ev = {
        **EV,
        "id": "e-protection-off",
        "type": "PROTECTION_OFF",
        "severity": "WARN",
        "title": "Bố/mẹ đã tắt: Lọc cuộc gọi lạ",
        "phone": None,
    }
    r = client.post("/events", json=ev, headers={"X-Device-Id": "dev-1"})
    assert r.status_code == 200 and r.json() == {"ok": True}
    chat, text = notifier.sent[0]
    assert chat == 999
    assert text.startswith("🟠 Bố/mẹ đã tắt: Lọc cuộc gọi lạ")
    assert "👉 Gọi hỏi bố/mẹ xem có ai bảo tắt bảo vệ không." in text


def test_all_routes_are_async(tmp_path):
    app = create_app(str(tmp_path / "routes.db"), start_background=False)
    try:
        api_routes = [r for r in app.routes if isinstance(r, APIRoute)]
        sync_routes = [r.path for r in api_routes if not inspect.iscoroutinefunction(r.endpoint)]
        assert sync_routes == []
    finally:
        app.state.conn.close()


async def test_concurrent_events_and_heartbeat(tmp_path):
    app = create_app(str(tmp_path / "concurrent.db"), start_background=False)
    async with app.router.lifespan_context(app):
        async with httpx.AsyncClient(
            transport=httpx.ASGITransport(app=app), base_url="http://test"
        ) as ac:
            reqs = []
            for i in range(50):
                ev = {**EV, "id": f"ev-{i}"}
                reqs.append(ac.post("/events", json=ev, headers={"X-Device-Id": f"dev-{i}"}))
                reqs.append(ac.post("/heartbeat", json={}, headers={"X-Device-Id": f"dev-{i}"}))
            responses = await asyncio.gather(*reqs)
        assert all(r.status_code == 200 for r in responses)
        count = app.state.conn.execute("SELECT COUNT(*) FROM events").fetchone()[0]
        assert count == 50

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
    link_chat(conn, "123456", 102, "Minh")
    r = client.post("/events", json=EV, headers={"X-Device-Id": "dev-1"})
    assert r.status_code == 200
    assert [c for c, _ in notifier.sent] == [101, 102]

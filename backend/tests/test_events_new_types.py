from app.models import Event, EventType, Severity
from app.notifier import format_event


BASE_EVENT = {
    "time": 1765084800000,
    "severity": "DANGER",
    "title": "Cảnh báo thử nghiệm",
    "detail": "Chi tiết",
    "phone": None,
    "url": None,
    "pkg": None,
}


def test_post_events_accepts_qr_risk_and_fake_friend(client):
    for i, event_type in enumerate(("QR_RISK", "FAKE_FRIEND")):
        payload = {**BASE_EVENT, "id": f"new-{i}", "type": event_type}
        resp = client.post("/events", json=payload, headers={"X-Device-Id": "dev-1"})
        assert resp.status_code == 200
        assert resp.json() == {"ok": True}


def test_format_event_supports_qr_risk_and_fake_friend():
    for event_type in (EventType.QR_RISK, EventType.FAKE_FRIEND):
        ev = Event(
            id=f"fmt-{event_type.value}",
            time=1765084800000,
            type=event_type,
            severity=Severity.WARN,
            title=f"Title {event_type.value}",
        )
        formatted = format_event(ev)
        assert formatted.strip() != ""
        assert f"Title {event_type.value}" in formatted

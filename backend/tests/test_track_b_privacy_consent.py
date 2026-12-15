from fastapi.testclient import TestClient

from app import pairing
from app.main import create_app
from app.notifier import TelegramNotifier


def _register(client: TestClient, dev_id: str, secret: str) -> dict[str, str]:
    resp = client.post(
        "/auth/device/register",
        json={"deviceSecret": secret},
        headers={"X-Device-Id": dev_id},
    )
    assert resp.status_code == 200
    tok = resp.json()["accessToken"]
    return {"X-Device-Id": dev_id, "Authorization": f"Bearer {tok}"}


def test_consent_version_monotonic_stale_rejection_and_history_delete(tmp_path):
    app = create_app(
        str(tmp_path / "consent.db"),
        notifier=TelegramNotifier(""),
        start_background=False,
        require_auth=True,
        signing_secret="track-b-secret",
    )
    conn = app.state.conn
    pairing.register_code(conn, "dev-b", "112233")
    pairing.link_chat(conn, "112233", 701, "Minh")

    with TestClient(app) as client:
        h = _register(client, "dev-b", "secret-bravo-0123456789")

        # 1. PUT /privacy/consent v1 disables sharing
        c1 = client.put(
            "/privacy/consent",
            json={"shareAlertsEnabled": False, "shareHelpRequestsEnabled": False, "consentVersion": 1},
            headers=h,
        )
        assert c1.status_code == 200
        d1 = c1.json()
        assert d1["accepted"] is True
        assert d1["consentVersion"] == 1
        assert d1["shareAlertsEnabled"] is False
        assert d1["shareHelpRequestsEnabled"] is False

        # 2. Skip to version 3 enabling again
        c3 = client.put(
            "/privacy/consent",
            json={"shareAlertsEnabled": True, "shareHelpRequestsEnabled": True, "consentVersion": 3},
            headers=h,
        )
        assert c3.status_code == 200
        assert c3.json()["consentVersion"] == 3
        assert c3.json()["accepted"] is True

        # 3. Stale version 2 attempting to overwrite v3 MUST be ignored (accepted=False, v3 preserved)
        stale = client.put(
            "/privacy/consent",
            json={"shareAlertsEnabled": False, "shareHelpRequestsEnabled": False, "consentVersion": 2},
            headers=h,
        )
        assert stale.status_code == 200
        ds = stale.json()
        assert ds["accepted"] is False
        assert ds["consentVersion"] == 3
        assert ds["shareAlertsEnabled"] is True
        assert ds["shareHelpRequestsEnabled"] is True

        # 4. Create request then disable consent v4 -> subsequent create MUST 403
        created = client.post(
            "/support-requests",
            json={"idempotencyKey": "k-b1", "situation": "Can xem", "reasons": [], "consentVersion": 3},
            headers=h,
        )
        assert created.status_code == 200

        c4 = client.put(
            "/privacy/consent",
            json={"shareAlertsEnabled": False, "shareHelpRequestsEnabled": False, "consentVersion": 4},
            headers=h,
        )
        assert c4.status_code == 200 and c4.json()["consentVersion"] == 4

        blocked = client.post(
            "/support-requests",
            json={"idempotencyKey": "k-b2", "situation": "Should block", "reasons": [], "consentVersion": 3},
            headers=h,
        )
        assert blocked.status_code == 403

        # 5. Server history deletion deletes stored requests only for dev-b
        deleted = client.delete("/support-requests/history", headers=h)
        assert deleted.status_code == 200
        assert deleted.json()["deleted"] == 1
        assert client.get("/support-requests", headers=h).json() == []

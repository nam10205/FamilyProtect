import tempfile
from pathlib import Path

from fastapi.testclient import TestClient

from app.main import create_app


def _make_client():
    tmp = tempfile.TemporaryDirectory()
    db_path = str(Path(tmp.name) / "fp-supporter-test.db")
    app = create_app(db_path=db_path, notifier=None, start_background=False)
    client = TestClient(app)
    return tmp, client


def test_in_app_supporter_pairing_and_closed_loop_response():
    tmp, client = _make_client()
    try:
        parent_hdr = {"X-Device-Id": "parent-dev-1"}
        child_hdr = {"X-Device-Id": "child-dev-1"}
        other_hdr = {"X-Device-Id": "stranger-dev-2"}

        # 1. Parent registers a 6-digit code with display name
        r = client.post("/pair", json={"code": "482910", "ownerName": "Mẹ Hoa"}, headers=parent_hdr)
        assert r.status_code == 200 and r.json()["ok"] is True

        # 2. Supporter claims the code from their own FamilyProtect app
        r = client.post(
            "/supporter/pair/claim",
            json={"code": "482910", "supporterName": "Minh"},
            headers=child_hdr,
        )
        assert r.status_code == 200
        claimed = r.json()
        assert claimed["parentDeviceId"] == "parent-dev-1"
        assert claimed["parentName"] == "Mẹ Hoa"
        assert claimed["status"] == "ACTIVE"

        # 3. Parent lists links and sees channel=APP link without Telegram
        r = client.get("/pair/links", headers=parent_hdr)
        assert r.status_code == 200
        links = r.json()
        assert len(links) == 1
        assert links[0]["channel"] == "APP"
        assert links[0]["supporterDeviceId"] == "child-dev-1"
        link_id = links[0]["linkId"]

        # 4. Parent submits support request -> immediately SENT (no Telegram notifier needed)
        r = client.post(
            "/support-requests",
            json={
                "idempotencyKey": "req-app-1",
                "recipientName": "Minh",
                "recipientLinkId": link_id,
                "situation": "Người tự xưng Minh dùng số mới nhờ chuyển 15 triệu",
                "reasons": ["Số mới chưa lưu", "Giục chuyển gấp"],
                "requestKind": "CROSS_VERIFICATION",
                "verificationDimensions": ["IDENTITY", "RECIPIENT"],
            },
            headers=parent_hdr,
        )
        assert r.status_code == 200
        created = r.json()
        assert created["status"] == "SENT"

        # 5. Unauthorized device gets empty inbox and 403 on respond
        r_stranger = client.get("/supporter/requests", headers=other_hdr)
        assert r_stranger.status_code == 200
        assert r_stranger.json() == []

        r_forbidden = client.post(
            f"/supporter/requests/{created['id']}/respond",
            json={"responseCode": "CONFIRMED_FAKE"},
            headers=other_hdr,
        )
        assert r_forbidden.status_code == 403

        # 6. Linked child fetches parent list & inbox
        r_parents = client.get("/supporter/parents", headers=child_hdr)
        assert r_parents.status_code == 200
        assert len(r_parents.json()) == 1
        assert r_parents.json()[0]["parentName"] == "Mẹ Hoa"

        r_inbox = client.get("/supporter/requests", headers=child_hdr)
        assert r_inbox.status_code == 200
        inbox = r_inbox.json()
        assert len(inbox) == 1
        assert inbox[0]["id"] == created["id"]
        assert inbox[0]["parentName"] == "Mẹ Hoa"

        # 7. Supporter responds with CONFIRMED_FAKE + note
        r_resp = client.post(
            f"/supporter/requests/{created['id']}/respond",
            json={
                "responseCode": "CONFIRMED_FAKE",
                "note": "Con đang đi làm, không hề nhắn vay tiền OTP 123456 đâu mẹ!",
            },
            headers=child_hdr,
        )
        assert r_resp.status_code == 200
        updated = r_resp.json()
        assert updated["status"] == "ACKNOWLEDGED"
        assert updated["supporterResponseCode"] == "CONFIRMED_FAKE"
        assert updated["acknowledgedByName"] == "Minh"

        # 8. Parent sees response immediately via GET /support-requests
        r_parent_list = client.get("/support-requests", headers=parent_hdr)
        assert r_parent_list.status_code == 200
        parent_reqs = r_parent_list.json()
        assert len(parent_reqs) == 1
        assert parent_reqs[0]["status"] == "ACKNOWLEDGED"
        assert parent_reqs[0]["supporterResponseCode"] == "CONFIRMED_FAKE"
    finally:
        client.close()
        tmp.cleanup()


def test_supporter_claim_invalid_and_self_claim_rejected():
    tmp, client = _make_client()
    try:
        parent_hdr = {"X-Device-Id": "parent-dev-1"}
        client.post("/pair", json={"code": "111222"}, headers=parent_hdr)

        # Cannot claim own code
        r_self = client.post(
            "/supporter/pair/claim",
            json={"code": "111222", "supporterName": "Self"},
            headers=parent_hdr,
        )
        assert r_self.status_code == 404

        # Wrong code fails
        r_bad = client.post(
            "/supporter/pair/claim",
            json={"code": "999999", "supporterName": "Lan"},
            headers={"X-Device-Id": "child-dev-2"},
        )
        assert r_bad.status_code == 404
    finally:
        client.close()
        tmp.cleanup()

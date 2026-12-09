def test_health(client):
    assert client.get("/health").json() == {"ok": True}


def test_missing_device_header_is_400(client):
    assert client.post("/heartbeat", json={}).status_code == 400

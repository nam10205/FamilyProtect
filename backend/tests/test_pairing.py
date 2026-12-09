from app.bot import handle_start
from app.pairing import link_chat, register_code


def test_pair_flow(client, conn):
    h = {"X-Device-Id": "dev-1"}
    assert client.post("/pair", json={"code": "123456"}, headers=h).json() == {"ok": True}
    assert client.get("/pair/status", headers=h).json() == {"paired": False, "childName": None}
    assert link_chat(conn, "123456", 999, "Lan") == "dev-1"
    assert client.get("/pair/status", headers=h).json() == {"paired": True, "childName": "Lan"}


def test_code_must_be_six_digits(client):
    assert client.post("/pair", json={"code": "12ab"}, headers={"X-Device-Id": "d"}).status_code == 422


async def test_start_with_bad_code(conn):
    assert "Mã không đúng" in await handle_start(conn, 1, "Lan", ["000000"])
    assert "Mã không đúng" in await handle_start(conn, 1, "Lan", [])


async def test_start_links_chat(conn):
    register_code(conn, "dev-2", "654321")
    assert "Đã kết nối" in await handle_start(conn, 7, "Minh", ["654321"])


def test_re_register_code_overwrites_and_allows_multiple_chats(conn):
    register_code(conn, "dev-3", "111111")
    register_code(conn, "dev-3", "222222")
    assert link_chat(conn, "111111", 10, "A") is None
    assert link_chat(conn, "222222", 10, "A") == "dev-3"
    assert link_chat(conn, "222222", 20, "B") == "dev-3"

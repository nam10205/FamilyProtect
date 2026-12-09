import pytest
from fastapi.testclient import TestClient

from app.main import create_app
from app.pairing import link_chat, register_code


class FakeNotifier:
    def __init__(self):
        self.sent: list[tuple[int, str]] = []

    async def send(self, chat_id: int, text: str) -> None:
        self.sent.append((chat_id, text))


class FailingNotifier:
    async def send(self, chat_id: int, text: str) -> None:
        raise RuntimeError("telegram error")


@pytest.fixture
def notifier():
    return FakeNotifier()


@pytest.fixture
def client(tmp_path, notifier):
    app = create_app(str(tmp_path / "t.db"), notifier, start_background=False)
    with TestClient(app) as c:
        yield c


@pytest.fixture
def failing_notifier_client(tmp_path):
    app = create_app(str(tmp_path / "fail.db"), FailingNotifier(), start_background=False)
    register_code(app.state.conn, "dev-1", "123456")
    link_chat(app.state.conn, "123456", 999, "Lan")
    with TestClient(app) as c:
        yield c


@pytest.fixture
def conn(client):
    return client.app.state.conn

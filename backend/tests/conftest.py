import pytest
from fastapi.testclient import TestClient

from app.main import create_app


class FakeNotifier:
    def __init__(self):
        self.sent: list[tuple[int, str]] = []

    async def send(self, chat_id: int, text: str) -> None:
        self.sent.append((chat_id, text))


@pytest.fixture
def notifier():
    return FakeNotifier()


@pytest.fixture
def client(tmp_path, notifier):
    app = create_app(str(tmp_path / "t.db"), notifier, start_background=False)
    with TestClient(app) as c:
        yield c


@pytest.fixture
def conn(client):
    return client.app.state.conn

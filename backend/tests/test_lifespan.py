import logging

from fastapi.testclient import TestClient

from app.bot import build_bot
from app.main import create_app


def test_start_background_without_token_logs_warning_and_runs(tmp_path, caplog):
    caplog.set_level(logging.WARNING)
    app = create_app(str(tmp_path / "bg.db"), start_background=True, bot_token="")
    with TestClient(app) as tc:
        assert tc.get("/health").json() == {"ok": True}
    assert any("TELEGRAM_BOT_TOKEN" in rec.message for rec in caplog.records)


def test_build_bot_registers_handlers(conn):
    tg_app = build_bot("123456:TESTTOKEN", conn)
    commands = {
        cmd
        for handler in tg_app.handlers[0]
        if hasattr(handler, "commands")
        for cmd in handler.commands
    }
    assert {"start", "baocao"}.issubset(commands)

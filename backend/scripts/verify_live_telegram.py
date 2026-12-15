"""
Pre-flight verification script for deploying FamilyProtect Connected Mode.
Checks DB initialization, Device-Key Auth (/auth/device/register -> /auth/session -> /auth/device/sign-out),
and optionally verifies live TELEGRAM_BOT_TOKEN via Telegram Bot API `getMe`.
"""

import asyncio
import os
import sys
import tempfile
from pathlib import Path

import httpx
from fastapi.testclient import TestClient

ROOT = Path(__file__).resolve().parents[1]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from app import bot, config  # noqa: E402
from app.main import create_app  # noqa: E402


async def _check_live_bot(token: str) -> bool:
    url = f"https://api.telegram.org/bot{token}/getMe"
    async with httpx.AsyncClient(timeout=8.0) as client:
        resp = await client.get(url)
        data = resp.json()
        if resp.status_code == 200 and data.get("ok"):
            me = data["result"]
            print(f"[OK] Live Telegram Bot verified: @{me.get('username')} (id={me.get('id')})")
            return True
        print(f"[FAIL] Telegram getMe returned HTTP {resp.status_code}: {data}")
        return False


def main() -> int:
    token = os.environ.get("TELEGRAM_BOT_TOKEN", "").strip()
    secret = os.environ.get("AUTH_SIGNING_SECRET", config.AUTH_SIGNING_SECRET).strip()
    print(f"Checking local backend wiring with require_auth=True, token_present={bool(token)}")

    with tempfile.TemporaryDirectory() as tmpdir:
        db_path = str(Path(tmpdir) / "preflight.db")
        app = create_app(
            db_path=db_path,
            start_background=False,
            require_auth=True,
            signing_secret=secret,
        )
        if token:
            bot.build_bot(token, app.state.conn)
            print("[OK] python-telegram-bot Application handlers built cleanly.")

        with TestClient(app) as client:
            assert client.get("/health").json() == {"ok": True}
            reg = client.post(
                "/auth/device/register",
                json={"deviceSecret": "preflight-device-secret-0123456789"},
                headers={"X-Device-Id": "preflight-dev"},
            )
            assert reg.status_code == 200, reg.text
            tok = reg.json()["accessToken"]
            hdrs = {"X-Device-Id": "preflight-dev", "Authorization": f"Bearer {tok}"}
            sess = client.get("/auth/session", headers=hdrs)
            assert sess.status_code == 200, sess.text
            signout = client.post("/auth/device/sign-out", headers=hdrs)
            assert signout.status_code == 200, signout.text
            assert client.get("/auth/session", headers=hdrs).status_code == 401
            print("[OK] /auth/device/register -> /auth/session -> /auth/device/sign-out cycle verified.")

    if not token:
        print("[WARN] TELEGRAM_BOT_TOKEN is unset; live Bot API getMe skipped.")
        return 0

    ok = asyncio.run(_check_live_bot(token))
    return 0 if ok else 2


if __name__ == "__main__":
    raise SystemExit(main())

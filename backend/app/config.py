import os
import secrets

from dotenv import load_dotenv

load_dotenv()

BOT_TOKEN: str = (os.getenv("TELEGRAM_BOT_TOKEN") or os.getenv("BOT_TOKEN") or "").strip()
HEARTBEAT_TIMEOUT_SEC: int = int(os.getenv("HEARTBEAT_TIMEOUT_SEC", "180"))
DB_PATH: str = os.getenv("DB_PATH", "fp.db")
AUTH_SIGNING_SECRET: str = (os.getenv("AUTH_SIGNING_SECRET") or "").strip() or secrets.token_hex(32)
AUTH_TOKEN_TTL_SEC: int = int(os.getenv("AUTH_TOKEN_TTL_SEC", "86400"))
REQUIRE_AUTH_TOKEN: bool = (os.getenv("REQUIRE_AUTH_TOKEN", "1").strip() not in {"0", "false", "no"})

AI_PROVIDER: str = (os.getenv("AI_PROVIDER") or "gemini").strip().lower()
GEMINI_API_KEY: str = (os.getenv("GEMINI_API_KEY") or "").strip()
GEMINI_MODEL: str = (os.getenv("GEMINI_MODEL") or "gemini-2.5-flash").strip()
AI_TIMEOUT_SEC: float = float(os.getenv("AI_TIMEOUT_SEC", "6.0"))
AI_RATE_LIMIT_PER_MIN: int = int(os.getenv("AI_RATE_LIMIT_PER_MIN", "20"))

import os

from dotenv import load_dotenv

load_dotenv()

BOT_TOKEN: str = (os.getenv("TELEGRAM_BOT_TOKEN") or os.getenv("BOT_TOKEN") or "").strip()
HEARTBEAT_TIMEOUT_SEC: int = int(os.getenv("HEARTBEAT_TIMEOUT_SEC", "180"))
DB_PATH: str = os.getenv("DB_PATH", "fp.db")

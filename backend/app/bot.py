import sqlite3

from app.pairing import link_chat

START_SUCCESS_MSG = "Đã kết nối với máy của bố/mẹ. Từ giờ bạn sẽ nhận cảnh báo tại đây."
START_INVALID_MSG = (
    "Mã không đúng. Mở app FamilyProtect trên máy bố/mẹ, xem mã 6 số rồi nhắn: /start 123456"
)


async def handle_start(conn: sqlite3.Connection, chat_id: int, name: str, args: list[str]) -> str:
    """Handle Telegram /start <code> command."""
    if not args:
        return START_INVALID_MSG
    code = args[0].strip()
    if not code:
        return START_INVALID_MSG
    device_id = link_chat(conn, code, chat_id, name or "Con")
    if device_id is None:
        return START_INVALID_MSG
    return START_SUCCESS_MSG

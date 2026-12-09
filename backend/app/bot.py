import sqlite3
import time

from telegram import Update
from telegram.ext import Application, CommandHandler, ContextTypes

from app.pairing import link_chat
from app.report import weekly

START_SUCCESS_MSG = "Đã kết nối với máy của bố/mẹ. Từ giờ bạn sẽ nhận cảnh báo tại đây."
START_INVALID_MSG = (
    "Mã không đúng. Mở app FamilyProtect trên máy bố/mẹ, xem mã 6 số rồi nhắn: /start 123456"
)
UNPAIRED_REPORT_MSG = "Bạn chưa kết nối máy nào. Nhắn /start <mã 6 số> trước."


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


async def handle_report(conn: sqlite3.Connection, chat_id: int) -> str:
    """Handle Telegram /baocao command."""
    rows = conn.execute("SELECT device_id FROM links WHERE chat_id = ?", (chat_id,)).fetchall()
    if not rows:
        return UNPAIRED_REPORT_MSG

    now = int(time.time())
    links_blocked = 0
    calls_filtered = 0
    messages_flagged = 0
    sos = 0
    for row in rows:
        rep = weekly(conn, row["device_id"], now)
        links_blocked += rep.linksBlocked
        calls_filtered += rep.callsFiltered
        messages_flagged += rep.messagesFlagged
        sos += rep.sos

    return (
        "📊 Tuần này FamilyProtect đã:\n"
        f"• Chặn {links_blocked} trang lừa đảo\n"
        f"• Lọc {calls_filtered} cuộc gọi lạ\n"
        f"• Cảnh báo {messages_flagged} tin nhắn lừa đảo\n"
        f"• {sos} lần bố/mẹ bấm gọi con"
    )


def build_bot(token: str, conn: sqlite3.Connection) -> Application:
    """Build the Telegram polling bot application wired to SQLite."""

    async def _start(update: Update, context: ContextTypes.DEFAULT_TYPE) -> None:
        if update.effective_chat is None or update.message is None:
            return
        name = (update.effective_user.first_name if update.effective_user else "") or "Con"
        reply = await handle_start(conn, update.effective_chat.id, name, list(context.args or []))
        await update.message.reply_text(reply)

    async def _report(update: Update, context: ContextTypes.DEFAULT_TYPE) -> None:
        if update.effective_chat is None or update.message is None:
            return
        reply = await handle_report(conn, update.effective_chat.id)
        await update.message.reply_text(reply)

    tg_app = Application.builder().token(token).build()
    tg_app.add_handler(CommandHandler("start", _start))
    tg_app.add_handler(CommandHandler("baocao", _report))
    return tg_app

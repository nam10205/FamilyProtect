import sqlite3
import time
from typing import TYPE_CHECKING, Any

if TYPE_CHECKING:
    from telegram import Update
    from telegram.ext import Application, ContextTypes

from app import support_requests
from app.pairing import is_rate_limited, link_chat
from app.report import weekly

START_PENDING_MSG = (
    "Đã kết nối chờ xác nhận trên máy bố/mẹ. Hãy nhờ bố/mẹ mở app FamilyProtect và bấm Xác nhận liên kết."
)
START_INVALID_MSG = (
    "Mã không đúng hoặc đã hết hạn 10 phút. Mở app FamilyProtect trên máy bố/mẹ để lấy mã 6 số rồi nhắn: /start 123456"
)
START_RATE_LIMIT_MSG = (
    "Bạn đã nhập sai mã quá nhiều lần. Vui lòng chờ 10 phút trước khi thử lại."
)
UNPAIRED_REPORT_MSG = "Bạn chưa kết nối máy nào. Nhắn /start <mã 6 số> trước."


async def handle_start(
    conn: sqlite3.Connection,
    chat_id: int,
    name: str,
    args: list[str],
    now: int | None = None,
) -> str:
    """Handle Telegram /start <code> command with single-use verification & rate limit."""
    if is_rate_limited(conn, chat_id, now=now):
        return START_RATE_LIMIT_MSG
    if not args:
        return START_INVALID_MSG
    code = args[0].strip()
    if not code:
        return START_INVALID_MSG
    device_id = link_chat(conn, code, chat_id, name or "Con", now=now, require_parent_confirm=True)
    if device_id is None:
        return START_RATE_LIMIT_MSG if is_rate_limited(conn, chat_id, now=now) else START_INVALID_MSG
    return START_PENDING_MSG


async def handle_report(conn: sqlite3.Connection, chat_id: int) -> str:
    """Handle Telegram /baocao command for ACTIVE, consenting device links."""
    rows = conn.execute(
        """
        SELECT l.device_id
        FROM links l
        LEFT JOIN devices d ON d.id = l.device_id
        WHERE l.chat_id = ?
          AND COALESCE(l.status, 'ACTIVE') = 'ACTIVE'
          AND COALESCE(d.share_alerts, 1) = 1
        """,
        (chat_id,),
    ).fetchall()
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


async def handle_support_callback(
    conn: sqlite3.Connection,
    chat_id: int,
    actor_name: str,
    callback_data: str,
    now_ms: int | None = None,
) -> tuple[bool, str]:
    """Handle Telegram inline callbacks `ack:<req_id>` and `resp:<req_id>:<code>`."""
    if callback_data.startswith("ack:"):
        req_id = callback_data.removeprefix("ack:").strip()
        if not req_id:
            return False, "Thiếu mã yêu cầu."
        return support_requests.acknowledge_from_telegram(conn, chat_id, actor_name, req_id, now_ms=now_ms)
    if callback_data.startswith("resp:"):
        parts = callback_data.split(":", 2)
        if len(parts) != 3 or not parts[1].strip() or not parts[2].strip():
            return False, "Thiếu mã phản hồi."
        return support_requests.record_supporter_response_from_telegram(
            conn,
            chat_id,
            actor_name,
            parts[1].strip(),
            parts[2].strip(),
            now_ms=now_ms,
        )
    return False, "Thao tác không hợp lệ."


async def handle_ack_callback(
    conn: sqlite3.Connection,
    chat_id: int,
    actor_name: str,
    callback_data: str,
    now_ms: int | None = None,
) -> tuple[bool, str]:
    """Backward-compatible wrapper around [handle_support_callback]."""
    return await handle_support_callback(conn, chat_id, actor_name, callback_data, now_ms=now_ms)


def build_bot(token: str, conn: sqlite3.Connection) -> Any:
    """Build the Telegram polling bot application wired to SQLite."""
    from telegram import Update
    from telegram.ext import Application, CallbackQueryHandler, CommandHandler, ContextTypes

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

    async def _callback(update: Update, context: ContextTypes.DEFAULT_TYPE) -> None:
        query = update.callback_query
        if query is None or update.effective_chat is None:
            return
        name = (update.effective_user.first_name if update.effective_user else "") or "Con"
        _, reply = await handle_support_callback(conn, update.effective_chat.id, name, query.data or "")
        await query.answer(reply, show_alert=False)

    tg_app = Application.builder().token(token).build()
    tg_app.add_handler(CommandHandler("start", _start))
    tg_app.add_handler(CommandHandler("baocao", _report))
    tg_app.add_handler(CallbackQueryHandler(_callback, pattern="^(ack|resp):"))
    return tg_app

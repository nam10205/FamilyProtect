import logging
import sqlite3
from datetime import datetime, timedelta, timezone
from typing import Protocol

import httpx

from app.models import Event, EventType, Severity

logger = logging.getLogger(__name__)

VN_TZ = timezone(timedelta(hours=7))

SEVERITY_ICON = {
    Severity.DANGER: "🔴",
    Severity.WARN: "🟠",
    Severity.INFO: "🔵",
}

EVENT_ADVICE = {
    EventType.CALL_SOS: "Gọi ngay cho bố/mẹ, dặn không chuyển tiền và không cài app theo lời người lạ.",
    EventType.CALL_BURST: "Gọi ngay cho bố/mẹ, dặn không chuyển tiền và không cài app theo lời người lạ.",
    EventType.COMBO_RISK: "Gọi ngay cho bố/mẹ, dặn không chuyển tiền và không cài app theo lời người lạ.",
    EventType.CALL_BLOCKED: "Không cần làm gì, cuộc gọi đã bị chặn.",
    EventType.LINK_BLOCKED: "Nhắc bố/mẹ không bấm link và không nhập mã OTP.",
    EventType.QR_RISK: "Nhắc bố/mẹ không quét mã này và không chuyển tiền.",
    EventType.MSG_SCAM: "Nhắc bố/mẹ không bấm link và không nhập mã OTP.",
    EventType.FAKE_FRIEND: "Gọi số đã lưu của người thân để hỏi, dặn bố/mẹ không đồng ý kết bạn hay chuyển tiền.",
    EventType.APK_RISK: "Gọi bố/mẹ gỡ ứng dụng này ngay.",
    EventType.A11Y_ENABLED: "Gọi bố/mẹ gỡ ứng dụng này ngay.",
    EventType.HEARTBEAT_LOST: "Gọi hỏi bố/mẹ xem có ai bảo gỡ app không.",
    EventType.MONEY_LOST: "⚠️ Bố/mẹ báo đã lỡ chuyển tiền. Hãy gọi ngay.",
    EventType.PROTECTION_OFF: "Gọi hỏi bố/mẹ xem có ai bảo tắt bảo vệ không.",
    EventType.TEST: "Đây là tin thử, mọi thứ đang hoạt động.",
}


class Notifier(Protocol):
    async def send(self, chat_id: int, text: str) -> None:
        ...


class TelegramNotifier:
    """Send alert messages to Telegram chats via Bot API."""

    def __init__(self, token: str):
        self.token = token.strip()

    async def send(self, chat_id: int, text: str) -> None:
        if not self.token:
            logger.warning("TELEGRAM_BOT_TOKEN is empty; skipping Telegram send to chat_id=%s", chat_id)
            return
        url = f"https://api.telegram.org/bot{self.token}/sendMessage"
        try:
            async with httpx.AsyncClient(timeout=5) as client:
                resp = await client.post(url, json={"chat_id": chat_id, "text": text})
                resp.raise_for_status()
        except Exception as exc:
            logger.warning("Failed to send Telegram message to chat_id=%s: %s", chat_id, exc)


def format_event(e: Event) -> str:
    """Format an event into a short Vietnamese Telegram message."""
    icon = SEVERITY_ICON[e.severity]
    dt = datetime.fromtimestamp(e.time / 1000, tz=VN_TZ)
    lines = [
        f"{icon} {e.title}",
        f"🕒 {dt.strftime('%H:%M %d/%m')}",
    ]
    if e.phone:
        lines.append(f"📞 {e.phone}")
    if e.url:
        lines.append(f"🔗 {e.url}")
    if e.pkg:
        lines.append(f"📱 {e.pkg}")
    if e.detail:
        lines.append(e.detail)
    advice = EVENT_ADVICE[e.type]
    lines.append(f"👉 {advice}")
    return "\n".join(lines)


async def notify_device(
    conn: sqlite3.Connection,
    notifier: Notifier | None,
    device_id: str,
    event: Event,
) -> None:
    """Forward an event to every Telegram chat linked to the device."""
    if notifier is None:
        return
    rows = conn.execute("SELECT chat_id FROM links WHERE device_id = ?", (device_id,)).fetchall()
    if not rows:
        return
    text = format_event(event)
    for row in rows:
        chat_id = row["chat_id"]
        try:
            await notifier.send(chat_id, text)
        except Exception as exc:
            logger.warning("Notifier error for chat_id=%s: %s", chat_id, exc)

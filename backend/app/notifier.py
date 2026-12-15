import logging
import sqlite3
from dataclasses import dataclass
from datetime import datetime, timedelta, timezone
from enum import Enum
from typing import Protocol

import httpx

from app import privacy
from app.models import Event, EventType, Severity

logger = logging.getLogger(__name__)

VN_TZ = timezone(timedelta(hours=7))


class DeliveryOutcome(str, Enum):
    DELIVERED = "DELIVERED"
    RETRYABLE_ERROR = "RETRYABLE_ERROR"
    PERMANENT_ERROR = "PERMANENT_ERROR"
    TIMEOUT_UNKNOWN = "TIMEOUT_UNKNOWN"
    MISCONFIGURED = "MISCONFIGURED"


@dataclass(frozen=True)
class DeliveryResult:
    outcome: DeliveryOutcome
    target_chat_id: int
    provider_message_id: str | None = None
    error_code: str | None = None
    error_detail: str | None = None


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
    EventType.MSG_SCAM: "Nhắc bố/mẹ không bấm link và không nhập mã OTP.",
    EventType.APK_RISK: "Gọi bố/mẹ gỡ ứng dụng này ngay.",
    EventType.A11Y_ENABLED: "Gọi bố/mẹ gỡ ứng dụng này ngay.",
    EventType.HEARTBEAT_LOST: "Gọi hỏi bố/mẹ xem có ai bảo gỡ app không.",
    EventType.MONEY_LOST: "⚠️ Bố/mẹ báo đã lỡ chuyển tiền. Hãy gọi ngay.",
    EventType.PROTECTION_OFF: "Gọi hỏi bố/mẹ xem có ai bảo tắt bảo vệ không.",
    EventType.TEST: "Đây là tin thử, mọi thứ đang hoạt động.",
}


class Notifier(Protocol):
    async def send(
        self,
        chat_id: int,
        text: str,
        reply_markup: dict | None = None,
    ) -> DeliveryResult | bool | None:
        ...


class TelegramNotifier:
    """Send alert messages to Telegram chats via Bot API with structured delivery verification."""

    def __init__(self, token: str, http_client: httpx.AsyncClient | None = None):
        self.token = token.strip()
        self._http_client = http_client

    async def send(
        self,
        chat_id: int,
        text: str,
        reply_markup: dict | None = None,
    ) -> DeliveryResult:
        if not self.token:
            logger.warning("TELEGRAM_BOT_TOKEN is empty; skipping Telegram send to chat_id=%s", chat_id)
            return DeliveryResult(
                outcome=DeliveryOutcome.MISCONFIGURED,
                target_chat_id=chat_id,
                error_code="MISSING_BOT_TOKEN",
                error_detail="TELEGRAM_BOT_TOKEN is not configured",
            )
        url = f"https://api.telegram.org/bot{self.token}/sendMessage"
        payload: dict[str, object] = {"chat_id": chat_id, "text": text}
        if reply_markup is not None:
            payload["reply_markup"] = reply_markup
        try:
            if self._http_client is not None:
                resp = await self._http_client.post(url, json=payload)
            else:
                async with httpx.AsyncClient(timeout=5) as client:
                    resp = await client.post(url, json=payload)

            if resp.status_code == 200:
                body = resp.json()
                if body.get("ok") is True and isinstance(body.get("result"), dict) and "message_id" in body["result"]:
                    return DeliveryResult(
                        outcome=DeliveryOutcome.DELIVERED,
                        target_chat_id=chat_id,
                        provider_message_id=str(body["result"]["message_id"]),
                    )
                return DeliveryResult(
                    outcome=DeliveryOutcome.PERMANENT_ERROR,
                    target_chat_id=chat_id,
                    error_code="TELEGRAM_NOT_OK",
                    error_detail=str(body.get("description") or "Telegram returned ok=false"),
                )

            if resp.status_code == 429 or 500 <= resp.status_code < 600:
                return DeliveryResult(
                    outcome=DeliveryOutcome.RETRYABLE_ERROR,
                    target_chat_id=chat_id,
                    error_code=f"HTTP_{resp.status_code}",
                    error_detail=f"Telegram transient HTTP {resp.status_code}",
                )

            return DeliveryResult(
                outcome=DeliveryOutcome.PERMANENT_ERROR,
                target_chat_id=chat_id,
                error_code=f"HTTP_{resp.status_code}",
                error_detail=f"Telegram rejected request HTTP {resp.status_code}",
            )
        except httpx.TimeoutException as exc:
            logger.warning("Telegram timeout sending to chat_id=%s: %s", chat_id, exc)
            return DeliveryResult(
                outcome=DeliveryOutcome.TIMEOUT_UNKNOWN,
                target_chat_id=chat_id,
                error_code="PROVIDER_TIMEOUT",
                error_detail="Timed out waiting for Telegram confirmation; message status unknown",
            )
        except (httpx.ConnectError, httpx.NetworkError) as exc:
            logger.warning("Telegram network error for chat_id=%s: %s", chat_id, exc)
            return DeliveryResult(
                outcome=DeliveryOutcome.RETRYABLE_ERROR,
                target_chat_id=chat_id,
                error_code="NETWORK_ERROR",
                error_detail=type(exc).__name__,
            )
        except Exception as exc:
            logger.warning("Unexpected error sending Telegram to chat_id=%s: %s", chat_id, exc)
            return DeliveryResult(
                outcome=DeliveryOutcome.PERMANENT_ERROR,
                target_chat_id=chat_id,
                error_code="SEND_EXCEPTION",
                error_detail=type(exc).__name__,
            )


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
) -> list[DeliveryResult]:
    """Forward a sanitized event to linked Telegram chats when sharing consent is enabled."""
    if notifier is None:
        return []
    share_alerts, _ = privacy.get_device_consent(conn, device_id)
    if not share_alerts:
        return []
    rows = conn.execute(
        "SELECT chat_id FROM links WHERE device_id = ? AND COALESCE(status, 'ACTIVE') = 'ACTIVE'",
        (device_id,),
    ).fetchall()
    if not rows:
        return []
    text = format_event(privacy.sanitize_event(event))
    results: list[DeliveryResult] = []
    for row in rows:
        chat_id = int(row["chat_id"])
        try:
            res = await notifier.send(chat_id, text)
            if isinstance(res, DeliveryResult):
                results.append(res)
        except Exception as exc:
            logger.warning("Notifier error for chat_id=%s: %s", chat_id, exc)
    return results

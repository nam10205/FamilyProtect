# FamilyProtect Backend HTTP Contract (Release-Hardened v2)

Định dạng: JSON, UTF-8.

## Xác thực & Header bắt buộc

- Trừ `GET /health` và `POST /auth/device/register`, khi `REQUIRE_AUTH_TOKEN=1` (mặc định production), mọi endpoint yêu cầu:
  - `Authorization: Bearer <accessToken>` (token ký HS256 gắn với `sub=deviceId` và `tokenVersion`)
  - `X-Device-Id: <deviceId>` (bắt buộc khớp `sub` trong token; lệch sẽ bị từ chối `403 DEVICE_ID_TOKEN_MISMATCH`)
- Token hết hạn hoặc đã thu hồi (`/auth/device/revoke-tokens`) trả về `401`.

| Method, path | Body / Params | Trả về / Ghi chú |
|---|---|---|
| `GET /health` | | `{"ok": true}` |
| `POST /auth/device/register` | `{"deviceSecret":"<>=16 chars>","userId":null}` (kèm `X-Device-Id`) | `{"accessToken","tokenType":"Bearer","deviceId","expiresAt","tokenVersion"}`. Reject `403` nếu sai secret với thiết bị đã đăng ký |
| `POST /auth/device/revoke-tokens` | `{}` | `{"ok":true,"tokenVersion":2}` (vô hiệu hóa mọi Bearer token cũ) |
| `POST /pair` | `{"code":"123456"}` | `{"ok":true}`. Mã 6 số dùng 1 lần, **hết hạn cố định sau 10 phút**, rate-limit theo `chat_id` |
| `GET /pair/status` | | `{"paired","childName","pendingConfirm","pendingSupporterName","pendingChatId","expiresAt","activeLinks":[SupporterLinkDto]}` (không tự gia hạn TTL) |
| `GET /pair/links` | | Danh sách `SupporterLinkDto` đang `ACTIVE` (`linkId`, `chatId`, `childName`, `status`, `createdAt`) |
| `POST /pair/confirm` | `{"chatId":999}` | `PairStatus` sau khi thiết bị xác nhận 2 chiều |
| `POST /pair/reject` | `{"chatId":999}` | `{"ok":true,"rejected":1}` |
| `POST /pair/revoke` / `DELETE /pair` | | `{"ok":true,"revoked":1}` (thu hồi `ACTIVE`/`PENDING_CONFIRM` links, `SENDING`→`CANCEL_PENDING`, các open requests→`CANCELLED`) |
| `GET /privacy/consent` | | `{"consentVersion","shareAlertsEnabled","shareHelpRequestsEnabled","accepted":true}` |
| `PUT /privacy/consent` | `{"shareAlertsEnabled","shareHelpRequestsEnabled","consentVersion"}` | Đồng bộ quyền riêng tư đơn điệu (từ chối ghi đè nếu `consentVersion` cũ hơn server -> `accepted:false`) |
| `POST /consent` | `ConsentReq` | `{"ok":true,"consentVersion","accepted"}` (tương thích ngược) |
| `POST /support-requests` | `{"idempotencyKey","recipientLinkId","recipientName","situation","reasons","ttlSeconds":600,"consentVersion","requestKind","verificationDimensions","fallbackLinkId","escalatedFromRequestId"}` | Gửi **duy nhất 1** `recipientLinkId` đã chọn (cấm broadcast). Hỗ trợ `ALERT_SUMMARY` \| `CROSS_VERIFICATION` & chiều cần kiểm chứng. Reject `403` nếu chưa link / tắt consent / `fallbackLinkId` không hợp lệ, `409` nếu thiếu `recipientLinkId` khi có >=2 người hỗ trợ hoặc `fallbackLinkId` trùng người chính |
| `POST /support-requests/{id}/escalate` | `{"idempotencyKey","fallbackLinkId","fallbackRecipientName","ttlSeconds":600,"consentVersion"}` | Chuyển tiếp hỏi chéo rõ ràng tới **duy nhất 1** `fallbackLinkId` `ACTIVE` khác với người nhận ban đầu; tạo yêu cầu `CROSS_VERIFICATION` gắn `escalatedFromRequestId`. Telegram inline callback hỗ trợ `ack:<id>` và `resp:<id>:HOLD\|FAKE\|WAIT\|OFFICIAL` |
| `POST /support-requests/{id}/retry` | `{}` | Thử gửi lại cho `RETRYABLE_FAILED`/`ACCEPTED` với `attemptId` mới; reject `409` nếu `DELIVERY_UNKNOWN` |
| `POST /support-requests/{id}/cancel` | `{}` | `SENDING`→`CANCEL_PENDING`; `SENT`→`CANCELLED` kèm `lastError="CANNOT_RECALL_TELEGRAM_MESSAGE"` |
| `GET /support-requests` | | Danh sách tối đa 50 `SupportRequestDto` |
| `DELETE /support-requests/history` | | `{"ok":true,"deleted":N}` |
| `POST /events` | `Event` (sanitized) | `{"ok":true}` (server bỏ qua và không lưu/không gửi Telegram nếu `share_alerts=0`) |
| `POST /check-url` | `{"url":"https://..."}` | `UrlVerdict` v2 (`analysisStatus`, `checksPerformed`, `checksUnavailable`, `redirectStatus`, `evidence`, `riskLevel`) |
| `GET /blocklist?since=0` | | `{"version","add","remove"}` |
| `POST /heartbeat` | `{}` | `{"ok":true}` |
| `GET /report/weekly` | | `{"linksBlocked","callsFiltered","messagesFlagged","sos"}` |

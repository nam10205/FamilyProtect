# FamilyProtect — Release Hardening Architecture & Deployment Reference

## 1. Support Request Delivery State Machine (12 States)

```text
DRAFT ──► QUEUED ──► ACCEPTED ──► SENDING ──┬──(HTTP 200 ok + message_id)──► SENT ──► ACKNOWLEDGED (Server TG ACK only)
                        │            │      ├──(429/5xx/network)───────────► RETRYABLE_FAILED ──(/retry)──► SENDING
                        │            │      ├──(Timeout)───────────────────► DELIVERY_UNKNOWN (sync only, no blind retry)
                        │            │      └──(Missing token/4xx)─────────► FAILED
                        │            │
                        │            └──(Cancel mid-flight)────────────────► CANCEL_PENDING ──► CANCELLED / SENT
                        └──(Offline cancel / revoke)───────────────────────► CANCELLED / EXPIRED
```

- **Request ID vs Attempt ID vs Provider Message ID:** `requestId` ổn định xuyên suốt vòng đời; mỗi lần gọi Telegram qua `POST /support-requests` hoặc `/retry` sinh một `attemptId` mới lưu trong `support_request_attempts`, chỉ ghi `providerMessageId` và chuyển `SENT` khi Bot API trả `200 OK`, `ok=true` và có `result.message_id`.
- **Không thu hồi tin Telegram:** Khi hủy yêu cầu đã ở trạng thái `SENT`, trạng thái chuyển `CANCELLED` với `lastError = "CANNOT_RECALL_TELEGRAM_MESSAGE"` để hiển thị trung thực cho người dùng.

## 2. SQLite Schema Summary (`backend/app/db.py`)

- `devices`: `id`, `pair_code`, `pair_code_at`, `last_seen`, `lost_notified`, `share_alerts`, `share_help_requests`, `consent_version`, `device_secret_hash`, `token_version`, `user_id`
- `links`: `(device_id, chat_id)`, `link_id`, `child_name`, `status` (`PENDING_CONFIRM | ACTIVE | REVOKED`), `created_at`, `revoked_at`
- `pairing_invites`: `code`, `device_id`, `created_at`, `expires_at` (fixed 10m), `consumed_at`, `claimed_by_chat_id`, `claimed_by_name`
- `pair_attempts`: `id`, `chat_id`, `attempted_at`, `success`
- `support_requests`: `id`, `device_id`, `idempotency_key`, `recipient_name`, `recipient_link_id`, `recipient_chat_id`, `situation`, `reasons_json`, `status`, `created_at`, `expires_at`, `sent_at`, `acknowledged_at`, `acknowledged_by_chat_id`, `acknowledged_by_name`, `last_attempt_id`, `provider_message_id`, `attempt_count`, `last_error`, `delivery_expires_at`, `cancel_requested_at`
- `support_request_attempts`: `attempt_id`, `request_id`, `attempt_no`, `started_at`, `finished_at`, `outcome`, `provider_message_id`, `error_code`, `error_detail`
- `events` & `blocklist`

## 3. Build Types & Production Configuration (`app/build.gradle.kts`)

| Build Type | `BACKEND_URL` Default | Cleartext HTTP | Simulated OTP | Demo Controls | Signing |
|---|---|---|---|---|---|
| `debug` | `http://10.0.2.2:8000` | `true` | `true` | `true` | Debug key |
| `staging` | `-PstagingBackendUrl` (`https://staging.familyprotect.invalid`) | `false` | `false` | `true` | Debug init fallback |
| `release` | `-PreleaseBackendUrl` (HTTPS required, `http://` fails build) | `false` | `false` | `false` | Release keystore properties (`FP_KEYSTORE_*`), or unsigned (`null`) |

## 4. Backend Environment Variables

- `TELEGRAM_BOT_TOKEN`: Token Telegram Bot (rỗng → notifier trả `MISCONFIGURED` và yêu cầu chuyển `FAILED`, không bao giờ báo `SENT`).
- `AUTH_SIGNING_SECRET`: Khóa ký HS256 cho Bearer token thiết bị (bắt buộc đổi bằng giá trị bí mật 32+ byte khi deploy thật).
- `REQUIRE_AUTH_TOKEN`: Mặc định `1` ở runtime thực tế (`0`/`false` chỉ dành cho legacy test fixtures).
- `SAFE_BROWSING_API_KEY`: Tùy chọn cho `urlcheck.py`; nếu bỏ trống, `checkedSources`/`checksPerformed` không báo `google_safe_browsing`.

## 5. Android Sensitive Permissions & Play Policy Notes

- `READ_PHONE_STATE`, `ANSWER_PHONE_CALLS`, `CALL_PHONE`: Cần giải trình Default Call Screening / Anti-scam Caller Protection; người dùng có thể từ chối mà app vẫn chạy được chế độ kiểm tra nội dung & xác minh số tin cậy cục bộ qua `ACTION_DIAL`.
- `BIND_NOTIFICATION_LISTENER_SERVICE` (`NotifScanner`): Chỉ dùng xử lý cục bộ trên thiết bị, đi qua `PrivacyPolicyEngine` (lọc OTP/URL đầy đủ/STK).
- `BIND_VPN_SERVICE` (`DnsVpnService`): Chặn tên miền lừa đảo cục bộ dựa trên `blocklist`, không chuyển hướng toàn bộ lưu lượng qua proxy ngoài.
- `PACKAGE_USAGE_STATS`, `SYSTEM_ALERT_WINDOW`, `QUERY_ALL_PACKAGES`: Các quyền nhạy cảm cần Privacy Policy + Prominence Disclosure + Google Play Declaration hợp lệ trước khi phát hành Public trên Google Play Store.

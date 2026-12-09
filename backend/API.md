# FamilyProtect Backend HTTP Contract

Định dạng: JSON, UTF-8.
Mọi request từ app Android phải gửi kèm header `X-Device-Id` (trừ `GET /health`). Thiếu header trả về `400`.

## Danh sách endpoint

| Method, path | Body | Trả về |
|---|---|---|
| `GET /health` | | `{"ok": true}` |
| `POST /pair` | `{"code":"123456"}` | `{"ok":true}`. Mã chờ con nhắn `/start 123456` cho bot (hết hạn 30 phút sau lần cuối app hỏi `/pair/status` khi chưa ghép). App hỏi lại `GET /pair/status` |
| `GET /pair/status` | | `{"paired":true,"childName":"Lan"}` |
| `POST /events` | `Event` (xem bên dưới) | `{"ok":true}`. Gửi tin Telegram cho mọi `chat_id` đã ghép với máy |
| `POST /check-url` | `{"url":"https://bit.ly/x"}` | `{"finalUrl":"...","domain":"...","blocked":false,"reason":null}` |
| `POST /heartbeat` | `{}` | `{"ok":true}` |
| `GET /blocklist?since=0` | | `{"version":1,"add":[...],"remove":[...]}` |
| `GET /report/weekly` | | `{"linksBlocked":3,"callsFiltered":5,"messagesFlagged":2,"sos":1}` |

## Định dạng `Event`

```json
{
  "id": "uuid",
  "time": 1765084800000,
  "type": "CALL_SOS",
  "severity": "DANGER",
  "title": "Bố/mẹ vừa bấm gọi con",
  "detail": "",
  "phone": "0911222333",
  "url": null,
  "pkg": null
}
```

- `type`: `CALL_BLOCKED | CALL_SOS | CALL_BURST | COMBO_RISK | LINK_BLOCKED | MSG_SCAM | APK_RISK | A11Y_ENABLED | HEARTBEAT_LOST | MONEY_LOST | PROTECTION_OFF | TEST`
- `severity`: `INFO | WARN | DANGER`
- `time`: epoch milliseconds (UTC).

## Lệnh curl mẫu

```bash
# Kiểm tra server sống
curl -s http://localhost:8000/health

# Đăng ký mã ghép cặp 6 số
curl -s -X POST http://localhost:8000/pair \
  -H 'X-Device-Id: dev-demo' -H 'Content-Type: application/json' \
  -d '{"code":"111222"}'

# Kiểm tra trạng thái ghép cặp
curl -s http://localhost:8000/pair/status \
  -H 'X-Device-Id: dev-demo'

# Gửi sự kiện
curl -s -X POST http://localhost:8000/events \
  -H 'X-Device-Id: dev-demo' -H 'Content-Type: application/json' \
  -d '{"id":"t1","time":1765084800000,"type":"TEST","severity":"INFO","title":"Sự kiện thử"}'

# Kiểm tra link rút gọn
curl -s -X POST http://localhost:8000/check-url \
  -H 'X-Device-Id: dev-demo' -H 'Content-Type: application/json' \
  -d '{"url":"https://bit.ly/x"}'

# Gửi heartbeat
curl -s -X POST http://localhost:8000/heartbeat \
  -H 'X-Device-Id: dev-demo' -H 'Content-Type: application/json' \
  -d '{}'

# Tải danh sách đen cập nhật từ version 0
curl -s 'http://localhost:8000/blocklist?since=0' \
  -H 'X-Device-Id: dev-demo'

# Xem báo cáo tuần
curl -s http://localhost:8000/report/weekly \
  -H 'X-Device-Id: dev-demo'
```

# FamilyProtect Backend

FastAPI backend + Telegram polling bot cho FamilyProtect MVP.

## 1. Tạo Telegram Bot

1. Mở Telegram, nhắn cho **@BotFather**: `/newbot`.
2. Đặt tên hiển thị **FamilyProtect** và username kết thúc bằng `bot` (ví dụ `familyprotect_demo_bot`).
3. Sao chép bot token nhận được.

## 2. Cấu hình và cài đặt

```bash
cd backend
cp .env.example .env
# Điền TELEGRAM_BOT_TOKEN vào .env (HEARTBEAT_TIMEOUT_SEC mặc định 180)

uv venv --python 3.11 .venv
uv pip install --python .venv/bin/python -r requirements.txt
```

(Hoặc dùng Python 3.11 chuẩn: `python3.11 -m venv .venv && . .venv/bin/activate && pip install -r requirements.txt`.)

## 3. Chạy server

```bash
.venv/bin/uvicorn app.main:app --host 0.0.0.0 --port 8000
```

- **Trên máy ảo Android**: app gọi `http://10.0.2.2:8000`.
- **Trên máy thật**: mở tunnel ra ngoài rồi đổi `BACKEND_URL` sang URL tunnel:
  ```bash
  cloudflared tunnel --url http://localhost:8000
  ```
- Nếu để trống `TELEGRAM_BOT_TOKEN`, server vẫn chạy bình thường (ghi cảnh báo trong log, bỏ qua polling và gửi Telegram).

## 4. Cập nhật danh sách đen từ nguồn mở

```bash
.venv/bin/python scripts/fetch_blocklist.py --db fp.db --limit 5000
```

## 5. Chạy test

```bash
.venv/bin/pytest -q
```

## 6. Lệnh curl mẫu

Xem chi tiết hợp đồng tại [API.md](API.md).

```bash
curl -s http://localhost:8000/health

curl -s -X POST http://localhost:8000/pair \
  -H 'X-Device-Id: dev-demo' -H 'Content-Type: application/json' \
  -d '{"code":"111222"}'

# Trên Telegram nhắn bot: /start 111222 (mã có hiệu lực 30 phút)
curl -s http://localhost:8000/pair/status -H 'X-Device-Id: dev-demo'

curl -s -X POST http://localhost:8000/events \
  -H 'X-Device-Id: dev-demo' -H 'Content-Type: application/json' \
  -d '{"id":"t1","time":1765084800000,"type":"TEST","severity":"INFO","title":"Sự kiện thử"}'

curl -s -X POST http://localhost:8000/heartbeat \
  -H 'X-Device-Id: dev-demo' -H 'Content-Type: application/json' -d '{}'

curl -s -X POST http://localhost:8000/check-url \
  -H 'X-Device-Id: dev-demo' -H 'Content-Type: application/json' \
  -d '{"url":"https://vneid-gov.com/x"}'

curl -s 'http://localhost:8000/blocklist?since=0' -H 'X-Device-Id: dev-demo'

curl -s http://localhost:8000/report/weekly -H 'X-Device-Id: dev-demo'
```

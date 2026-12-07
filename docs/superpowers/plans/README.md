# Plan cho team 4 người

Spec chung: `docs/superpowers/specs/2026-12-07-familyprotect-mvp-team-design.md`. Ai cũng đọc spec trước, rồi mới đọc plan của mình.

| Người | Plan | Nhánh | Bắt đầu khi |
|---|---|---|---|
| 1 (Nam) | `2026-12-07-p1-core-ui.md` | `feat/core-ui` | Ngay. Task 1-4 (khung chung) push thẳng lên `main` |
| 2 | `2026-12-07-p2-call-sos.md` | `feat/call-sos` | Khi `main` có commit "khung chung" |
| 3 | `2026-12-07-p3-shield.md` | `feat/shield` | Khi `main` có commit "khung chung" |
| 4 | `2026-12-07-p4-backend.md` | `feat/backend` | Ngay |

## Cách giao cho AI

Mở repo trong Claude Code (hoặc AI khác), rồi gửi:

> Đọc `docs/superpowers/specs/2026-12-07-familyprotect-mvp-team-design.md` và `docs/superpowers/plans/<plan của bạn>.md`. Làm lần lượt từng task trong plan, đúng thứ tự, đánh dấu checkbox khi xong. Chỉ sửa file trong phạm vi plan cho phép. Gặp chỗ cần sửa `core/`, gradle hoặc manifest thì dừng lại và báo tôi.

Nếu AI có skill `superpowers:executing-plans` thì nó sẽ tự dùng.

## Quy tắc chung

- Không sửa file ngoài phạm vi của mình (bảng ở mục 2 của spec). Cần sửa `core/`, gradle, manifest thì nhắn Nam.
- Commit nhỏ, mỗi task ít nhất một commit. Push nhánh thường xuyên.
- Trước khi mở PR: `git fetch && git rebase origin/main`, build qua, unit test qua, chạy hết mục "Xong khi" của mình.
- Build Android trên macOS: `JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" ./gradlew :app:assembleDebug`
- Backend chạy ở cổng 8000 trên máy tính. Máy ảo gọi tới bằng `http://10.0.2.2:8000`.
- Máy ảo Android 17 (API 37) chặn app gọi tới `10.0.2.2` nếu chưa có quyền `ACCESS_LOCAL_NETWORK`. Cài app bằng `adb install -r -g app/build/outputs/apk/debug/app-debug.apk` (cờ `-g` cấp sẵn quyền chạy).
- Cổng 8000 bận thì chạy backend ở cổng khác và build với `-PbackendUrl=http://10.0.2.2:<cổng>`.
- Bot Telegram dùng chung: Người 4 tạo bot, gửi token cho cả team qua tin nhắn riêng, không commit token.

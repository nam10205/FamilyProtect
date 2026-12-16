# FamilyProtect

Ứng dụng Android hỗ trợ phát hiện tín hiệu lừa đảo trên điện thoại và gửi cảnh báo cho người thân qua Telegram.

## Tính năng

- Chặn cuộc gọi trong danh sách lừa đảo, cảnh báo số lạ và quét đường link, tin nhắn, thông báo đáng ngờ.
- Quét và phân loại mã QR (đường link, chuyển khoản VietQR, mã đăng nhập hoặc mời vào nhóm Zalo) trước khi mở hay chuyển tiền.
- Hiển thị đồng hồ đếm thời gian cuộc gọi lạ trên bong bóng nổi sau 10 phút cho cả cuộc gọi điện thoại và Zalo.
- Tự động ẩn lớp phủ bong bóng khi ứng dụng ngân hàng đang mở ở màn hình trước.
- Cảnh báo ứng dụng cài mới giả mạo tên, khác chứng chỉ ký của ứng dụng chính thức hoặc mang chứng chỉ độc hại.
- Cảnh báo lời mời kết bạn Zalo có tên trùng hoặc gần giống người thân trong danh bạ.

## Build và kiểm thử

- Build và chạy unit test ứng dụng Android:
  `JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" ./gradlew :app:testDebugUnitTest :app:assembleDebug`
- Chạy test backend và thiết lập Telegram bot: xem [backend/README.md](backend/README.md).
- Kiểm thử cài ứng dụng giả mạo mẫu: xem [tools/scam-apk/README.md](tools/scam-apk/README.md).

# FamilyProtect

Ứng dụng Android hỗ trợ kiểm tra yêu cầu đáng ngờ, xác minh qua người thân và nhận cảnh báo theo ngữ cảnh.

## Build APK debug

Mở thư mục gốc của repo trong Android Studio. Cài **Android SDK Platform 17 (API 37.0)** và để Gradle dùng **JDK 25** theo cấu hình trong `gradle/gradle-daemon-jvm.properties`. Nếu build từ dòng lệnh, đặt `ANDROID_HOME` tới thư mục Android SDK. Lần chạy Gradle đầu tiên cần Internet để tải các dependency.

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest
```

Trên Windows, dùng `gradlew.bat :app:assembleDebug :app:testDebugUnitTest`. APK nằm tại `app/build/outputs/apk/debug/app-debug.apk` và được ký bằng khóa debug cục bộ.

## Chạy với máy chủ

Các luồng kiểm tra tại máy chạy được trước khi cấu hình backend. Để thử kết nối và phản hồi của người hỗ trợ, khởi động [backend FastAPI](backend/README.md) bằng Python 3.11. Bản debug mặc định gọi máy chủ ở `http://10.0.2.2:8000` từ Android Emulator.

Để thử từ điện thoại thật, build với địa chỉ máy chủ thử nghiệm mà điện thoại truy cập được:

```sh
./gradlew :app:assembleDebug -PbackendUrl=https://your-test-server.example
```

Chạy kiểm thử backend sau khi cài các gói trong `backend/requirements.txt`:

```sh
cd backend
python -m pytest -q
```

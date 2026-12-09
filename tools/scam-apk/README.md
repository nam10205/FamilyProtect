# APK thử cho luồng cảnh báo cài ứng dụng

Project Android riêng, không nằm trong build của app chính. Tạo app "VNeID" (package `com.demo.fakevneid`) xin quyền `RECEIVE_SMS` và `SYSTEM_ALERT_WINDOW` để thử `ApkWatcher`.

Build (chạy từ thư mục gốc repo):

```bash
cp local.properties tools/scam-apk/   # cần sdk.dir, file này không được commit
JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" ./gradlew -p tools/scam-apk :app:assembleDebug
adb install tools/scam-apk/app/build/outputs/apk/debug/app-debug.apk
```

Kết quả mong đợi: màn "Cảnh báo ứng dụng" hiện 2 quyền SMS và hiển thị đè, backend nhận sự kiện `APK_RISK` với `detail` là `SMS, hiển thị đè`. Gỡ bằng `adb uninstall com.demo.fakevneid` để thử lại.
